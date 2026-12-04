/*
 * postfx.c - image filters and frame-rate limit at the end of every frame (OpenGL ES only).
 *
 * W64_POSTFX=<mode>[:<strength 0..100>]  1 sharpen (contrast adaptive), 2 FXAA, 3 CRT scanlines,
 *                                        4 vivid colours, 5 warm (night), 6 sharpen + vivid
 * W64_FPS_LIMIT=<fps>                    frame pacing at the swap (0 = off)
 *
 * With a filter the game's default framebuffer is redirected to an offscreen FBO of the window
 * size: glBindFramebuffer(x, 0) binds it, binding queries report 0 for it, GL_BACK draw/read
 * buffers become COLOR_ATTACHMENT0. At the swap one full-screen pass draws the FBO through the
 * filter shader into the real window surface; the game's GL state is saved and restored around it.
 */
#include "sdl_bridge.h"
#include <SDL3/SDL.h>
#include <time.h>
#include <stdio.h>
#include <string.h>

void *gl_host_proc(const char *name);
#define HOST(var, name, type) static __typeof__(type) var; if (!var) var = (__typeof__(type))gl_host_proc(name)

static volatile int g_mode = -1, g_strength = 50, g_fps = -1;
static uint32_t g_fbo, g_tex, g_rb, g_prog, g_vao;
static int32_t g_w, g_h;
static int g_failed;
static volatile int g_dirty;      /* filter changed from the quick menu */

static void cfg(void)
{
    if (g_mode >= 0) return;
    g_mode = 0;
    const char *e = getenv("W64_POSTFX");
    if (e && w64_gles) {
        g_mode = atoi(e);
        const char *s = strchr(e, ':');
        if (s) g_strength = atoi(s + 1);
        if (g_strength < 0) g_strength = 0;
        if (g_strength > 100) g_strength = 100;
        if (g_mode < 0 || g_mode > 8) g_mode = 0;
    }
    e = getenv("W64_FPS_LIMIT");
    g_fps = e ? atoi(e) : 0;
    if (g_fps < 0 || g_fps > 240) g_fps = 0;
    w64_log("[postfx] filter %d strength %d, fps limit %d", g_mode, g_strength, g_fps);
}
int w64_postfx_fbo(void) { return (int)g_fbo; }

/* live changes from the in-game quick menu (Android UI thread); the GL thread picks them up at the
 * next frame. Once the offscreen framebuffer exists it stays: filter 0 is then a plain copy. */
void w64_postfx_set(int mode, int strength)
{
    cfg();
    if (!w64_gles) return;
    if (mode < 0 || mode > 8) mode = 0;
    if (strength < 0) strength = 0;
    if (strength > 100) strength = 100;
    g_strength = strength;
    g_mode = mode;
    g_dirty = 1;
    w64_log("[postfx] filter %d strength %d (quick menu)", mode, strength);
}
void w64_postfx_set_fps(int fps)
{
    cfg();
    if (fps < 0 || fps > 240) fps = 0;
    g_fps = fps;
    w64_log("[postfx] fps limit %d (quick menu)", fps);
}

/* ---------------------------------------------------------------- shader */
static const char *VS =
    "#version 300 es\n"
    "out vec2 uv;\n"
    "void main() {\n"
    "  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n"
    "  uv = p;\n"
    "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
    "}\n";
static const char *FS =
    "#version 300 es\n"
    "precision highp float;\n"
    "in vec2 uv;\n"
    "out vec4 o;\n"
    "uniform sampler2D t;\n"
    "uniform vec2 px;\n"          /* 1 / size */
    "uniform int mode;\n"
    "uniform float k;\n"          /* strength 0..1 */
    "uniform float tm;\n"         /* seconds, for animated filters */
    "float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }\n"
    "vec3 sharpen(vec3 c) {\n"
    "  vec3 n = texture(t, uv + vec2(0.0, px.y)).rgb, s = texture(t, uv - vec2(0.0, px.y)).rgb;\n"
    "  vec3 e = texture(t, uv + vec2(px.x, 0.0)).rgb, w = texture(t, uv - vec2(px.x, 0.0)).rgb;\n"
    "  vec3 mn = min(c, min(min(n, s), min(e, w))), mx = max(c, max(max(n, s), max(e, w)));\n"
    "  vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, 1e-4), 0.0, 1.0));\n"
    "  vec3 wt = -amp * mix(0.125, 0.2, k);\n"
    "  return clamp((c + (n + s + e + w) * wt) / (1.0 + 4.0 * wt), 0.0, 1.0);\n"
    "}\n"
    "vec3 vivid(vec3 c) {\n"
    "  float l = luma(c);\n"
    "  c = mix(vec3(l), c, 1.0 + 0.6 * k);\n"
    "  c = (c - 0.5) * (1.0 + 0.15 * k) + 0.5;\n"
    "  return clamp(c, 0.0, 1.0);\n"
    "}\n"
    "vec3 fxaa(vec3 c) {\n"
    "  vec3 nw = texture(t, uv + vec2(-px.x, px.y)).rgb, ne = texture(t, uv + px).rgb;\n"
    "  vec3 sw = texture(t, uv - px).rgb, se = texture(t, uv + vec2(px.x, -px.y)).rgb;\n"
    "  float lnw = luma(nw), lne = luma(ne), lsw = luma(sw), lse = luma(se), lm = luma(c);\n"
    "  float lmin = min(lm, min(min(lnw, lne), min(lsw, lse))), lmax = max(lm, max(max(lnw, lne), max(lsw, lse)));\n"
    "  vec2 dir = vec2(-((lnw + lne) - (lsw + lse)), (lnw + lsw) - (lne + lse));\n"
    "  float red = max((lnw + lne + lsw + lse) * 0.03125, 1.0 / 128.0);\n"
    "  float rcp = 1.0 / (min(abs(dir.x), abs(dir.y)) + red);\n"
    "  dir = clamp(dir * rcp, -8.0, 8.0) * px;\n"
    "  vec3 a = 0.5 * (texture(t, uv + dir * (1.0 / 3.0 - 0.5)).rgb + texture(t, uv + dir * (2.0 / 3.0 - 0.5)).rgb);\n"
    "  vec3 b = a * 0.5 + 0.25 * (texture(t, uv - dir * 0.5).rgb + texture(t, uv + dir * 0.5).rgb);\n"
    "  float lb = luma(b);\n"
    "  vec3 r = (lb < lmin || lb > lmax) ? a : b;\n"
    "  return mix(c, r, 0.5 + 0.5 * k);\n"
    "}\n"
    "vec3 crt(vec3 c) {\n"
    /* ~270 scanlines over the picture (at least 3 render pixels each), smooth profile: they survive
     * the compositor scaling the render buffer up to the screen, which blurs 1-px rows away */
    "  float n = min(270.0, 1.0 / (px.y * 3.0));\n"
    "  float line = 0.5 + 0.5 * cos(uv.y * n * 6.2831853);\n"
    "  c *= 1.0 - 0.55 * k * line;\n"
    "  c *= 1.0 + 0.12 * k;\n"
    "  vec2 d = uv - 0.5;\n"
    "  c *= 1.0 - 0.6 * k * dot(d, d);\n"                                 /* vignette */
    "  return clamp(c, 0.0, 1.0);\n"
    "}\n"
    "vec3 warm(vec3 c) { return c * vec3(1.0, 1.0 - 0.12 * k, 1.0 - 0.35 * k); }\n"
    /* LCD: the picture as a grid of square cells, each split into R, G, B stripes with dark gaps */
    "vec3 lcd() {\n"
    "  float nx = min(400.0, 1.0 / (px.x * 3.0));\n"
    "  vec2 cell = vec2(nx, nx * px.x / px.y);\n"
    "  vec2 g = uv * cell;\n"
    "  vec3 c = texture(t, (floor(g) + 0.5) / cell).rgb;\n"
    "  vec2 f = fract(g);\n"
    "  float sub = floor(f.x * 3.0);\n"
    "  vec3 m = sub < 1.0 ? vec3(1.0, 0.3, 0.3) : sub < 2.0 ? vec3(0.3, 1.0, 0.3) : vec3(0.3, 0.3, 1.0);\n"
    "  m = mix(vec3(1.0), m, 0.6 * k);\n"
    "  float grid = smoothstep(0.0, 0.12, f.y) * smoothstep(1.0, 0.88, f.y);\n"
    "  c *= m * mix(1.0, 0.45 + 0.55 * grid, k);\n"
    "  return clamp(c * (1.0 + 0.45 * k), 0.0, 1.0);\n"
    "}\n"
    /* retro TV: slightly curved glass, scanlines, light shadow mask, rounded dark corners. Kept sharp:
     * little bend (every resample blurs), a sub-pixel colour fringe and a sharpen of the source. */
    "vec3 tv() {\n"
    "  vec2 cc = uv * 2.0 - 1.0;\n"
    "  float bend = 0.02 + 0.04 * k;\n"
    "  cc *= 1.0 + bend * dot(cc, cc) * vec2(0.6, 0.9);\n"
    "  cc /= 1.0 + bend * 0.75;\n"
    "  vec2 q = cc * 0.5 + 0.5;\n"
    "  if (q.x < 0.0 || q.x > 1.0 || q.y < 0.0 || q.y > 1.0) return vec3(0.0);\n"
    "  vec3 c = texture(t, q).rgb;\n"
    "  vec3 nb = texture(t, q + vec2(px.x, 0.0)).rgb + texture(t, q - vec2(px.x, 0.0)).rgb\n"
    "          + texture(t, q + vec2(0.0, px.y)).rgb + texture(t, q - vec2(0.0, px.y)).rgb;\n"
    "  c = clamp(c + (c - 0.25 * nb) * (0.4 + 0.4 * k), 0.0, 1.0);\n"
    "  float ca = 0.5 * k * px.x;\n"
    "  c.r = mix(c.r, texture(t, q + vec2(ca, 0.0)).r, 0.5);\n"
    "  c.b = mix(c.b, texture(t, q - vec2(ca, 0.0)).b, 0.5);\n"
    "  float n = min(360.0, 1.0 / (px.y * 3.0));\n"
    "  c *= 1.0 - 0.30 * k * (0.5 + 0.5 * cos(q.y * n * 6.2831853));\n"
    "  c *= 1.0 + 0.16 * k;\n"
    "  vec2 e = abs(q * 2.0 - 1.0);\n"
    "  float r = length(max(e - 0.94, 0.0)) * 16.0;\n"
    "  c *= smoothstep(1.0, 0.85, r);\n"
    "  c *= 1.0 - 0.25 * dot(cc, cc) * k;\n"
    "  return clamp(c, 0.0, 1.0);\n"
    "}\n"
    "void main() {\n"
    "  if (mode == 7) { o = vec4(lcd(), 1.0); return; }\n"
    "  if (mode == 8) { o = vec4(tv(), 1.0); return; }\n"
    "  vec3 c = texture(t, uv).rgb;\n"
    "  if (mode == 1) c = sharpen(c);\n"
    "  else if (mode == 2) c = fxaa(c);\n"
    "  else if (mode == 3) c = crt(c);\n"
    "  else if (mode == 4) c = vivid(c);\n"
    "  else if (mode == 5) c = warm(c);\n"
    "  else if (mode == 6) c = vivid(sharpen(c));\n"
    "  o = vec4(c, 1.0);\n"
    "}\n";

static uint32_t compile(uint32_t type, const char *src)
{
    HOST(cs, "glCreateShader", uint32_t (*)(uint32_t));
    HOST(ss, "glShaderSource", void (*)(uint32_t, int32_t, const char *const *, const int32_t *));
    HOST(cp, "glCompileShader", void (*)(uint32_t));
    HOST(gs, "glGetShaderiv", void (*)(uint32_t, uint32_t, int32_t *));
    HOST(gl, "glGetShaderInfoLog", void (*)(uint32_t, int32_t, int32_t *, char *));
    uint32_t s = cs(type);
    ss(s, 1, &src, NULL);
    cp(s);
    int32_t ok = 0;
    gs(s, 0x8B81 /* COMPILE_STATUS */, &ok);
    if (!ok) { char log[1024] = ""; gl(s, sizeof log, NULL, log); w64_log("[postfx] shader error: %s", log); return 0; }
    return s;
}

static int setup_program(void)
{
    if (g_prog) return 1;
    HOST(cp, "glCreateProgram", uint32_t (*)(void));
    HOST(at, "glAttachShader", void (*)(uint32_t, uint32_t));
    HOST(lk, "glLinkProgram", void (*)(uint32_t));
    HOST(gp, "glGetProgramiv", void (*)(uint32_t, uint32_t, int32_t *));
    HOST(gv, "glGenVertexArrays", void (*)(int32_t, uint32_t *));
    uint32_t v = compile(0x8B31, VS), f = compile(0x8B30, FS);
    if (!v || !f) return 0;
    uint32_t p = cp();
    at(p, v); at(p, f); lk(p);
    int32_t ok = 0;
    gp(p, 0x8B82 /* LINK_STATUS */, &ok);
    if (!ok) { w64_log("[postfx] link failed"); return 0; }
    g_prog = p;
    gv(1, &g_vao);
    return 1;
}

/* (re)allocate the offscreen framebuffer at w x h; leaves the bindings as they were */
static int setup_fbo(int32_t w, int32_t h)
{
    if (g_fbo && w == g_w && h == g_h) return 1;
    if (w <= 0 || h <= 0) return 0;
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    HOST(gf, "glGenFramebuffers", void (*)(int32_t, uint32_t *));
    HOST(gt, "glGenTextures", void (*)(int32_t, uint32_t *));
    HOST(gr, "glGenRenderbuffers", void (*)(int32_t, uint32_t *));
    HOST(bt, "glBindTexture", void (*)(uint32_t, uint32_t));
    HOST(ti, "glTexImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    HOST(tp, "glTexParameteri", void (*)(uint32_t, uint32_t, int32_t));
    HOST(br, "glBindRenderbuffer", void (*)(uint32_t, uint32_t));
    HOST(rs, "glRenderbufferStorage", void (*)(uint32_t, uint32_t, int32_t, int32_t));
    HOST(bf, "glBindFramebuffer", void (*)(uint32_t, uint32_t));
    HOST(ft, "glFramebufferTexture2D", void (*)(uint32_t, uint32_t, uint32_t, uint32_t, int32_t));
    HOST(fr, "glFramebufferRenderbuffer", void (*)(uint32_t, uint32_t, uint32_t, uint32_t));
    HOST(cs, "glCheckFramebufferStatus", uint32_t (*)(uint32_t));
    HOST(at, "glActiveTexture", void (*)(uint32_t));
    int32_t otex = 0, orb = 0, odraw = 0, oread = 0, oact = 0, ounpack = 0;
    gi(0x84E0 /* ACTIVE_TEXTURE */, &oact);
    at(0x84C0);
    gi(0x8069 /* TEXTURE_BINDING_2D */, &otex);
    gi(0x8CA7 /* RENDERBUFFER_BINDING */, &orb);
    gi(0x8CA6, &odraw);
    gi(0x8CAA, &oread);
    gi(0x88EF /* PIXEL_UNPACK_BUFFER_BINDING */, &ounpack);
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));
    if (ounpack) bb(0x88EF, 0);
    if (!g_fbo) { gf(1, &g_fbo); gt(1, &g_tex); gr(1, &g_rb); }
    bt(0x0DE1, g_tex);
    ti(0x0DE1, 0, 0x8058 /* RGBA8 */, w, h, 0, 0x1908, 0x1401, NULL);
    tp(0x0DE1, 0x2801, 0x2601);          /* LINEAR: FXAA samples between texels */
    tp(0x0DE1, 0x2800, 0x2601);
    tp(0x0DE1, 0x2802, 0x812F);
    tp(0x0DE1, 0x2803, 0x812F);
    br(0x8D41, g_rb);
    rs(0x8D41, 0x88F0 /* DEPTH24_STENCIL8 */, w, h);
    bf(0x8D40, g_fbo);
    ft(0x8D40, 0x8CE0, 0x0DE1, g_tex, 0);
    fr(0x8D40, 0x821A /* DEPTH_STENCIL_ATTACHMENT */, 0x8D41, g_rb);
    uint32_t st = cs(0x8D40);
    bt(0x0DE1, (uint32_t)otex);
    at((uint32_t)oact);
    br(0x8D41, (uint32_t)orb);
    if (ounpack) bb(0x88EF, (uint32_t)ounpack);
    bf(0x8CA9, (uint32_t)(odraw == 0 && g_w == 0 ? g_fbo : (uint32_t)odraw));
    bf(0x8CA8, (uint32_t)(oread == 0 && g_w == 0 ? g_fbo : (uint32_t)oread));
    if (st != 0x8CD5) {
        w64_log("[postfx] framebuffer incomplete %#x - filters off", st);
        g_failed = 1;
        /* the game's "0" must be the real window again, or it would draw where nothing is shown */
        int32_t d = 0, r = 0;
        gi(0x8CA6, &d); gi(0x8CAA, &r);
        if ((uint32_t)d == g_fbo) bf(0x8CA9, 0);
        if ((uint32_t)r == g_fbo) bf(0x8CA8, 0);
        g_fbo = 0; g_w = g_h = 0;
        return 0;
    }
    w64_log("[postfx] offscreen framebuffer %dx%d", w, h);
    g_w = w; g_h = h;
    return 1;
}

/* a new GL context (Android may recreate it): our objects belonged to the old one */
static void check_context(void)
{
    static void *ctx;
    void *cur = (void *)SDL_GL_GetCurrentContext();
    if (cur == ctx || !cur) return;
    void *old = ctx;
    ctx = cur;
    if (!old) return;                       /* first look: just remember it */
    if (g_fbo || g_prog) w64_log("[postfx] new GL context - filter objects recreated");
    g_fbo = g_tex = g_rb = g_prog = g_vao = 0;
    g_w = g_h = 0;
    g_failed = 0;
}

/* Present through the offscreen framebuffer even without a filter (plain copy pass), so the game's
 * glBlitFramebuffer never targets the window surface. On by default on ANGLE (Pixel 10/11: ANGLE on
 * PowerVR Vulkan drew the blit to the window scrambled); W64_PRESENT_QUAD=0/1 forces it. */
static int present_quad(void)
{
    static int on = -1;
    if (on >= 0) return on;
    const char *e = getenv("W64_PRESENT_QUAD");
    if (e) on = atoi(e) != 0;
    else {
        HOST(gs, "glGetString", const char *(*)(uint32_t));
        const char *r = gs ? gs(0x1F01 /* RENDERER */) : NULL;
        on = r && strstr(r, "ANGLE") != NULL;
    }
    w64_log("[postfx] present through a copy pass: %s", on ? "yes" : "no");
    return on;
}
static int active(void)
{
    cfg();
    return (g_mode > 0 || g_fbo || (w64_gles && present_quad())) && !g_failed;
}
static void ensure(void)
{
    if (g_fbo || !active()) return;
    SDL_Window *w = SDL_GL_GetCurrentWindow();
    int pw = 0, ph = 0;
    if (w) SDL_GetWindowSizeInPixels(w, &pw, &ph);
    if (pw > 0 && ph > 0 && setup_program()) setup_fbo(pw, ph);
    else if (pw > 0) g_failed = 1;
}

/* ---------------------------------------------------------------- guest overrides */
static uint32_t map_fb(uint32_t fb) { return fb == 0 && g_fbo ? g_fbo : fb; }
static void pf_glBindFramebuffer(CPU *c)
{
    HOST(p, "glBindFramebuffer", void (*)(uint32_t, uint32_t));
    uint32_t fb = AU(1);
    if (fb == 0) { check_context(); ensure(); }
    p(AU(0), map_fb(fb));
    RETV();
}
static void pf_glGetIntegerv(CPU *c)
{
    HOST(p, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    uint32_t pn = AU(0);
    int32_t *v = AP(1);
    p(pn, v);
    if (g_fbo && v && (pn == 0x8CA6 || pn == 0x8CAA) && (uint32_t)*v == g_fbo) *v = 0;
    RETV();
}
static int on_ours(uint32_t which)
{
    if (!g_fbo) return 0;
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    int32_t b = 0;
    gi(which, &b);
    return (uint32_t)b == g_fbo;
}
static uint32_t map_buf(uint32_t m) { return (m == 0x0405 || m == 0x0404 || m == 0x0408 || m == 0x0402) ? 0x8CE0 : m; }
static void pf_glDrawBuffers(CPU *c)
{
    HOST(p, "glDrawBuffers", void (*)(int32_t, const uint32_t *));
    int32_t n = AI(0);
    const uint32_t *b = AP(1);
    if (on_ours(0x8CA6) && n > 0 && n <= 8 && b) {
        uint32_t t[8];
        for (int i = 0; i < n; i++) t[i] = i == 0 ? map_buf(b[i]) : 0;
        p(n, t);
    } else p(n, b);
    RETV();
}
static void pf_glReadBuffer(CPU *c)
{
    HOST(p, "glReadBuffer", void (*)(uint32_t));
    uint32_t m = AU(0);
    if (on_ours(0x8CAA)) m = map_buf(m);
    p(m);
    RETV();
}
/* glDrawBuffer (desktop) arrives through gl_es.c's glDrawBuffers mapping */
void w64_postfx_drawbuffer(uint32_t *m) { if (on_ours(0x8CA6)) *m = map_buf(*m); }

static const w64_export_t pf_exports[] = {
    { "OPENGL32.dll", "glBindFramebuffer", pf_glBindFramebuffer },
    { "OPENGL32.dll", "glBindFramebufferEXT", pf_glBindFramebuffer },
    { "OPENGL32.dll", "glGetIntegerv", pf_glGetIntegerv },
    { "OPENGL32.dll", "glDrawBuffers", pf_glDrawBuffers },
    { "OPENGL32.dll", "glReadBuffer", pf_glReadBuffer },
    { 0 }
};
__attribute__((constructor(100))) static void postfx_init(void) { w64_register(pf_exports); }

/* ---------------------------------------------------------------- present */
static void present(SDL_Window *win)
{
    check_context();
    if (!active()) return;
    if (!g_fbo) { ensure(); return; }             /* first frame went to the window directly */
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    HOST(ie, "glIsEnabled", uint8_t (*)(uint32_t));
    HOST(en, "glEnable", void (*)(uint32_t));
    HOST(di, "glDisable", void (*)(uint32_t));
    HOST(bf, "glBindFramebuffer", void (*)(uint32_t, uint32_t));
    HOST(up, "glUseProgram", void (*)(uint32_t));
    HOST(bv, "glBindVertexArray", void (*)(uint32_t));
    HOST(at, "glActiveTexture", void (*)(uint32_t));
    HOST(bt, "glBindTexture", void (*)(uint32_t, uint32_t));
    HOST(bs, "glBindSampler", void (*)(uint32_t, uint32_t));
    HOST(vp, "glViewport", void (*)(int32_t, int32_t, int32_t, int32_t));
    HOST(cm, "glColorMask", void (*)(uint8_t, uint8_t, uint8_t, uint8_t));
    HOST(da, "glDrawArrays", void (*)(uint32_t, int32_t, int32_t));
    HOST(ul, "glGetUniformLocation", int32_t (*)(uint32_t, const char *));
    HOST(u1i, "glUniform1i", void (*)(int32_t, int32_t));
    HOST(u1f, "glUniform1f", void (*)(int32_t, float));
    HOST(u2f, "glUniform2f", void (*)(int32_t, float, float));
    HOST(inv, "glInvalidateFramebuffer", void (*)(uint32_t, int32_t, const uint32_t *));
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));

    int32_t prog, vao, act, tex, smp, draw, read, vpt[4], cmask[4], arr;
    gi(0x8B8D, &prog); gi(0x85B5, &vao); gi(0x84E0, &act);
    at(0x84C0);
    gi(0x8069, &tex); gi(0x8919 /* SAMPLER_BINDING */, &smp);
    gi(0x8CA6, &draw); gi(0x8CAA, &read); gi(0x0BA2, vpt); gi(0x0C23, cmask); gi(0x8894, &arr);
    static const uint32_t caps[] = { 0x0C11 /* SCISSOR */, 0x0BE2 /* BLEND */, 0x0B71 /* DEPTH */, 0x0B90 /* STENCIL */,
                                     0x0B44 /* CULL */, 0x809E /* A2C */, 0x8C89 /* RASTERIZER_DISCARD */ };
    uint8_t was[7];
    for (int i = 0; i < 7; i++) { was[i] = ie(caps[i]); if (was[i]) di(caps[i]); }

    /* depth/stencil of the offscreen frame are not needed any more (saves bandwidth on tilers) */
    bf(0x8CA9, g_fbo);
    static const uint32_t ds[] = { 0x821A };
    inv(0x8CA9, 1, ds);

    bf(0x8CA9, 0);
    vp(0, 0, g_w, g_h);
    cm(1, 1, 1, 1);
    up(g_prog);
    static int32_t lt = -2, lpx, lmode, lk, ltm;
    static uint32_t lprog;
    if (lprog != g_prog) { lt = -2; lprog = g_prog; }
    if (lt == -2) { lt = ul(g_prog, "t"); lpx = ul(g_prog, "px"); lmode = ul(g_prog, "mode"); lk = ul(g_prog, "k"); ltm = ul(g_prog, "tm"); }
    u1i(lt, 0); u2f(lpx, 1.0f / (float)g_w, 1.0f / (float)g_h); u1i(lmode, g_mode); u1f(lk, (float)g_strength / 100.0f);
    u1f(ltm, (float)((w64_now_ns() / 1000000ull) % 3600000ull) / 1000.0f);
    bv(g_vao);
    bt(0x0DE1, g_tex);
    bs(0, 0);
    da(0x0004 /* TRIANGLES */, 0, 3);

    /* restore */
    bt(0x0DE1, (uint32_t)tex);
    bs(0, (uint32_t)smp);
    at((uint32_t)act);
    bv((uint32_t)vao);
    bb(0x8892, (uint32_t)arr);
    up((uint32_t)prog);
    vp(vpt[0], vpt[1], vpt[2], vpt[3]);
    cm((uint8_t)cmask[0], (uint8_t)cmask[1], (uint8_t)cmask[2], (uint8_t)cmask[3]);
    for (int i = 0; i < 7; i++) if (was[i]) en(caps[i]);
    bf(0x8CA9, (uint32_t)draw);
    bf(0x8CA8, (uint32_t)read);

    /* window resized (resume, rotation): reallocate for the next frame */
    int pw = 0, ph = 0;
    SDL_GetWindowSizeInPixels(win, &pw, &ph);
    if ((pw != g_w || ph != g_h) && pw > 0 && ph > 0) setup_fbo(pw, ph);
}

/* paused game: draw the frozen frame again with a changed filter (only once the offscreen frame
 * exists - it still holds the last picture). Returns 1 when something was drawn. */
int w64_postfx_redraw(SDL_Window *w)
{
    if (!g_dirty) return 0;
    g_dirty = 0;
    if (!g_fbo || g_failed) return 0;
    present(w);
    return 1;
}

/* called by SDL_GL_SwapWindow before the frame captures (they then read the filtered image) */
void w64_postfx_before_swap(SDL_Window *w)
{
    /* host test of a live change: W64_POSTFX_AT="<frame>:<mode>:<strength>" */
    static int at = -2, am, as;
    if (at == -2) { const char *e = getenv("W64_POSTFX_AT"); at = -1; if (e && sscanf(e, "%d:%d:%d", &at, &am, &as) != 3) at = -1; }
    uint64_t w64_frame_count(void);
    if (at >= 0 && w64_frame_count() == (uint64_t)at) w64_postfx_set(am, as);
    /* host test: W64_POSTFX_CYCLE=<start s>:<every s> steps through every filter at 60 % */
    static double cs = -2, ce;
    if (cs == -2) { const char *e = getenv("W64_POSTFX_CYCLE"); cs = -1; if (e && sscanf(e, "%lf:%lf", &cs, &ce) != 2) cs = -1; }
    if (cs >= 0) {
        static uint64_t t0; uint64_t now = w64_now_ns(); if (!t0) t0 = now;
        double el = (double)(now - t0) / 1e9;
        static int last = -1;
        int m = el < cs ? 0 : (int)((el - cs) / ce) % 9;
        if (m != last) { last = m; w64_postfx_set(m, 60); }
    }
    present(w);
}

/* frame pacing after the swap: sleep up to the next 1/fps deadline */
void w64_postfx_after_swap(void)
{
    cfg();
    /* battery saver (W64_FPS_IDLE=<fps>): that rate after W64_IDLE_SECS (default 4) without input */
    static int idle = -1, idle_s;
    if (idle < 0) { const char *e = getenv("W64_FPS_IDLE"); idle = e ? atoi(e) : 0; e = getenv("W64_IDLE_SECS"); idle_s = e ? atoi(e) : 4; if (idle_s < 1) idle_s = 4;
                    if (idle > 0) w64_log("[postfx] battery saver: %d fps after %d s without input", idle, idle_s); }
    int fps = g_fps;
    uint64_t now = w64_now_ns();
    if (idle > 0) {
        uint64_t w64_last_input_ns(void);
        uint64_t li = w64_last_input_ns();
        if (now > li + (uint64_t)idle_s * 1000000000ull && (fps <= 0 || idle < fps)) fps = idle;
    }
    if (fps <= 0) return;
    static uint64_t next;
    uint64_t period = 1000000000ull / (uint64_t)fps;
    if (!next || now > next + period) next = now;       /* first frame or far behind: resync */
    else if (now < next) {
        struct timespec ts = { (time_t)((next - now) / 1000000000ull), (long)((next - now) % 1000000000ull) };
        nanosleep(&ts, NULL);
    }
    next += period;
}
