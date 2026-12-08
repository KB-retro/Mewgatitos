/*
 * gl_es.c - desktop GL 3.2 core on an OpenGL ES 3.1+ context.
 *
 * Every function here is registered for both modes and falls through to the
 * plain thunk on a desktop context. On ES:
 *  - shaders: GLSL 150 -> ESSL 3.10 (glsl_xlate.cpp), type from glCreateShader
 *  - calls ES lacks: glPolygonMode/glPointSize/glBindFragDataLocation (no-op),
 *    glClearDepth/glDepthRange (float variants), glDrawBuffer -> glDrawBuffers,
 *    glMapBuffer -> glMapBufferRange, caps ES rejects in glEnable/glDisable
 *  - texture formats: unsized/BGRA/desktop-only combinations -> ES ones
 */
#include "sdl_bridge.h"
#include <pthread.h>
#define BCDEC_IMPLEMENTATION
#include "../../third_party/stb/bcdec.h"

void *gl_host_proc(const char *name);
char *w64_glsl_to_essl(const char *src, int gl_type, int es_version);
typedef struct { const char *name; w64_fn fn; } gl_thunk_t;
extern const gl_thunk_t gl_thunks[];
extern const unsigned gl_thunk_count;

static w64_fn thunk(const char *name)
{
    int lo = 0, hi = (int)gl_thunk_count - 1;
    while (lo <= hi) {
        int m = (lo + hi) / 2, r = strcmp(name, gl_thunks[m].name);
        if (!r) return gl_thunks[m].fn;
        if (r < 0) hi = m - 1; else lo = m + 1;
    }
    return NULL;
}
#define DESKTOP(name) do { static w64_fn f_; if (!f_) f_ = thunk(name); f_(c); return; } while (0)
#define HOST(var, name, type) static __typeof__(type) var; if (!var) var = (__typeof__(type))gl_host_proc(name)
static void vplog(const char *what, int32_t a, int32_t b, int32_t c2, int32_t d);
static void vp_backtrace(CPU *c, const char *what, int32_t w, int32_t h);

/* ---------------------------------------------------------------- shaders */
#define MAX_SH 65536
static uint16_t g_sh_type[MAX_SH];
static void es_glCreateShader(CPU *c)
{
    HOST(p, "glCreateShader", uint32_t (*)(uint32_t));
    uint32_t t = AU(0), id = p(t);
    if (id < MAX_SH) g_sh_type[id] = (uint16_t)t;
    RET(id);
}
/* ESSL 3.20 on ES 3.2 contexts: texture buffers etc. are core there, no GL_EXT_* needed (some
 * drivers name them OES_ only). W64_ESSL=310 forces the old target. */
static int es_glsl_version(void)
{
    static int v;
    if (v) return v;
    const char *e = getenv("W64_ESSL");
    if (e && atoi(e) >= 300) return v = atoi(e);
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    int32_t ma = 0, mi = 0;
    gi(0x821B /* MAJOR_VERSION */, &ma);
    gi(0x821C /* MINOR_VERSION */, &mi);
    v = (ma > 3 || (ma == 3 && mi >= 2)) ? 320 : 310;
    w64_log("[gl-es] context ES %d.%d: shaders translated to ESSL %d", ma, mi, v);
    return v;
}
/* compile / link results: failures always go to the log (device diagnostics) */
static void es_glCompileShader(CPU *c)
{
    HOST(p, "glCompileShader", void (*)(uint32_t));
    uint32_t sh = AU(0);
    p(sh);
    if (!w64_gles) RETV();
    HOST(gs, "glGetShaderiv", void (*)(uint32_t, uint32_t, int32_t *));
    HOST(gl, "glGetShaderInfoLog", void (*)(uint32_t, int32_t, int32_t *, char *));
    int32_t ok = 1;
    gs(sh, 0x8B81 /* COMPILE_STATUS */, &ok);
    static int n;
    if (!ok && n++ < 20) {
        char log[2048] = "";
        gl(sh, sizeof log, NULL, log);
        w64_log("[gl-es] shader %u (type %#x) failed to compile: %s", sh, sh < MAX_SH ? g_sh_type[sh] : 0, log);
    }
    RETV();
}
static void es_glLinkProgram(CPU *c)
{
    HOST(p, "glLinkProgram", void (*)(uint32_t));
    uint32_t pr = AU(0);
    p(pr);
    if (!w64_gles) RETV();
    HOST(gp, "glGetProgramiv", void (*)(uint32_t, uint32_t, int32_t *));
    HOST(gl, "glGetProgramInfoLog", void (*)(uint32_t, int32_t, int32_t *, char *));
    int32_t ok = 1;
    gp(pr, 0x8B82 /* LINK_STATUS */, &ok);
    static int n;
    if (!ok && n++ < 20) {
        char log[2048] = "";
        gl(pr, sizeof log, NULL, log);
        w64_log("[gl-es] program %u failed to link: %s", pr, log);
    }
    RETV();
}
char *w64_gl_translate_shader(const char *src, uint32_t shader)
{
    int type = shader < MAX_SH ? g_sh_type[shader] : 0;
    char *r = w64_glsl_to_essl(src, type ? type : 0x8B31, es_glsl_version());
    if (!r) {
        w64_log("[gl-es] shader %u (type %#x) not translated; source follows\n%s", shader, type, src);
        return NULL;
    }
    if (getenv("W64_SHADER_DUMP")) {
        static int n;
        char fn[1024];
        snprintf(fn, sizeof fn, "%s/es_%03d_%u.glsl", getenv("W64_SHADER_DUMP"), n++, shader);
        FILE *f = fopen(fn, "w"); if (f) { fputs(r, f); fclose(f); }
    }
    return r;
}

/* ---------------------------------------------------------------- no-ops and float variants */
static void es_glPolygonMode(CPU *c) { if (!w64_gles) DESKTOP("glPolygonMode"); RETV(); }
static void es_glPointSize(CPU *c) { if (!w64_gles) DESKTOP("glPointSize"); RETV(); }
static void es_glBindFragDataLocation(CPU *c) { if (!w64_gles) DESKTOP("glBindFragDataLocation"); RETV(); }
static void es_glClearDepth(CPU *c)
{
    if (!w64_gles) DESKTOP("glClearDepth");
    HOST(p, "glClearDepthf", void (*)(float));
    p((float)AD(0));
    RETV();
}
static void es_glDepthRange(CPU *c)
{
    if (!w64_gles) DESKTOP("glDepthRange");
    HOST(p, "glDepthRangef", void (*)(float, float));
    p((float)AD(0), (float)AD(1));
    RETV();
}
static void es_glDrawBuffer(CPU *c)
{
    if (!w64_gles) DESKTOP("glDrawBuffer");
    HOST(p, "glDrawBuffers", void (*)(int32_t, const uint32_t *));
    uint32_t m = AU(0);
    if (m == 0x0404 /* GL_FRONT */ || m == 0x0408 /* FRONT_AND_BACK */) m = 0x0405;   /* GL_BACK */
    void w64_postfx_drawbuffer(uint32_t *);
    w64_postfx_drawbuffer(&m);          /* GL_BACK on the filter framebuffer -> COLOR_ATTACHMENT0 */
    p(1, &m);
    RETV();
}
static void es_glMapBuffer(CPU *c)
{
    if (!w64_gles) DESKTOP("glMapBuffer");
    HOST(sz, "glGetBufferParameteri64v", void (*)(uint32_t, uint32_t, int64_t *));
    HOST(mr, "glMapBufferRange", void *(*)(uint32_t, intptr_t, intptr_t, uint32_t));
    uint32_t t = AU(0), acc = AU(1);
    int64_t n = 0;
    sz(t, 0x8764 /* GL_BUFFER_SIZE */, &n);
    uint32_t bits = acc == 0x88B8 ? 0x1 : acc == 0x88B9 ? 0x2 : 0x3;   /* READ_ONLY / WRITE_ONLY / READ_WRITE */
    RET((uintptr_t)mr(t, 0, (intptr_t)n, bits));
}
static int es_cap_ok(uint32_t cap)
{
    switch (cap) {
    case 0x8642: /* PROGRAM_POINT_SIZE */ case 0x8DB9: /* FRAMEBUFFER_SRGB */ case 0x0B20: /* LINE_SMOOTH */
    case 0x0B41: /* POLYGON_SMOOTH */ case 0x809D: /* MULTISAMPLE */ case 0x884F: /* TEXTURE_CUBE_MAP_SEAMLESS */
    case 0x864F: /* DEPTH_CLAMP */ case 0x8861: /* POINT_SPRITE */ case 0x0B10: /* POINT_SMOOTH */
    case 0x2A02: /* POLYGON_OFFSET_LINE */ case 0x2A01: /* POLYGON_OFFSET_POINT */ case 0x0BF2: /* COLOR_LOGIC_OP */
        return 0;
    }
    return 1;
}
static uint32_t es_cap(uint32_t cap) { return cap == 0x8F9D /* PRIMITIVE_RESTART */ ? 0x8D69 : cap; }
static void es_glEnable(CPU *c)
{
    if (!w64_gles) DESKTOP("glEnable");
    HOST(p, "glEnable", void (*)(uint32_t));
    if (es_cap_ok(AU(0))) p(es_cap(AU(0)));
    RETV();
}
static void es_glDisable(CPU *c)
{
    if (!w64_gles) DESKTOP("glDisable");
    HOST(p, "glDisable", void (*)(uint32_t));
    if (es_cap_ok(AU(0))) p(es_cap(AU(0)));
    RETV();
}

/* ---------------------------------------------------------------- S3TC fallback */
/* The game compresses its texture atlases to DXT5 itself and creates them the desktop way:
 * glTexImage3D with a compressed internal format and no data, then glCompressedTexSubImage3D.
 * OpenGL ES does not allow compressed formats in glTexImage*, so even on drivers that expose
 * S3TC (Adreno 840 in the Galaxy Z Fold8) the atlas gets no storage and the battle floor and
 * scenery are missing. On ES the textures are therefore always stored as RGBA8 and the blocks
 * decoded on upload (verified on Adreno 730 and 840). W64_S3TC=1 tries the driver's S3TC. */
static int g_s3tc = -1;
static int has_s3tc(void)
{
    if (g_s3tc >= 0) return g_s3tc;
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    HOST(gs, "glGetStringi", const char *(*)(uint32_t, uint32_t));
    int32_t n = 0;
    gi(0x821D /* GL_NUM_EXTENSIONS */, &n);
    g_s3tc = 0;
    for (int32_t i = 0; i < n; i++) {
        const char *e = gs(0x1F03, (uint32_t)i);
        if (e && (!strcmp(e, "GL_EXT_texture_compression_s3tc") || !strcmp(e, "GL_NV_texture_compression_s3tc"))) g_s3tc = 1;
    }
    int drv = g_s3tc;
    if (!getenv("W64_S3TC") || getenv("W64_NO_S3TC")) g_s3tc = 0;
    w64_log("[gl-es] S3TC %s by the driver; DXT textures %s", drv ? "supported" : "not supported",
            g_s3tc ? "passed through (W64_S3TC)" : "decoded to RGBA8");
    return g_s3tc;
}
static int is_dxt(uint32_t f) { return (f >= 0x83F0 && f <= 0x83F3) || (f >= 0x8C4C && f <= 0x8C4F); }
static int dxt_bytes(uint32_t f) { return (f == 0x83F0 || f == 0x83F1 || f == 0x8C4C || f == 0x8C4D) ? 8 : 16; }
static uint32_t pbo_bound(void)
{
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    int32_t b = 0;
    gi(0x88EF /* GL_PIXEL_UNPACK_BUFFER_BINDING */, &b);
    return (uint32_t)b;
}
/* Source bytes of an upload: client memory, or mapped from the bound unpack buffer. Returns a
 * pointer valid until unmap_src(). */
static const uint8_t *map_src(const void *data, size_t n, uint32_t *pbo)
{
    *pbo = pbo_bound();
    if (!*pbo) return data;
    HOST(mr, "glMapBufferRange", void *(*)(uint32_t, intptr_t, intptr_t, uint32_t));
    return mr(0x88EC /* GL_PIXEL_UNPACK_BUFFER */, (intptr_t)(uintptr_t)data, (intptr_t)n, 0x1 /* MAP_READ */);
}
static void unmap_src(uint32_t pbo)
{
    if (!pbo) return;
    HOST(um, "glUnmapBuffer", uint8_t (*)(uint32_t));
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));
    um(0x88EC);
    bb(0x88EC, 0);
}
static void rebind_pbo(uint32_t pbo)
{
    if (!pbo) return;
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));
    bb(0x88EC, pbo);
}
/* Memory of the textures that arrive DXT-compressed and are stored decompressed. W64_TEX16=1
 * (launcher "ahorrar memoria de texturas") stores them as RGBA4 - half the memory of RGBA8; ES
 * converts the RGBA8 uploads itself. */
static uint64_t g_texmem;
static uint32_t dxt_store_fmt(void)
{
    static int t16 = -1;
    if (t16 < 0) { const char *e = getenv("W64_TEX16"); t16 = e && atoi(e) != 0; if (t16) w64_log("[gl-es] DXT textures stored as RGBA4 (half memory)"); }
    return t16 ? 0x8056 /* RGBA4 */ : 0x8058 /* RGBA8 */;
}
static void texmem_add(int64_t w, int64_t h, int64_t d, int levels)
{
    uint64_t px = 0;
    for (int l = 0; l < (levels > 0 ? levels : 1); l++) { px += (uint64_t)(w > 0 ? w : 1) * (uint64_t)(h > 0 ? h : 1) * (uint64_t)(d > 0 ? d : 1); w >>= 1; h >>= 1; }
    g_texmem += px * (dxt_store_fmt() == 0x8056 ? 2 : 4);
    static uint64_t last;
    if (g_texmem - last >= 64ull << 20) { last = g_texmem; w64_log("[gl-es] decompressed DXT textures: %llu MB", (unsigned long long)(g_texmem >> 20)); }
}

/* decode w x h (x d) of DXT blocks into a tightly packed RGBA8 buffer */
static uint8_t *dxt_decode(uint32_t fmt, const uint8_t *src, int w, int h, int d)
{
    int bw = (w + 3) / 4, bh = (h + 3) / 4, pw = bw * 4, ph = bh * 4, bs = dxt_bytes(fmt);
    uint8_t *tmp = malloc((size_t)pw * ph * 4);
    uint8_t *out = malloc((size_t)w * h * 4 * (size_t)(d > 0 ? d : 1));
    for (int z = 0; z < (d > 0 ? d : 1); z++) {
        for (int by = 0; by < bh; by++)
            for (int bx = 0; bx < bw; bx++) {
                const uint8_t *b = src + ((size_t)z * bw * bh + (size_t)by * bw + bx) * bs;
                uint8_t *dst = tmp + ((size_t)by * 4 * pw + (size_t)bx * 4) * 4;
                if (bs == 8) bcdec_bc1(b, dst, pw * 4);
                else if (fmt == 0x83F2 || fmt == 0x8C4E) bcdec_bc2(b, dst, pw * 4);
                else bcdec_bc3(b, dst, pw * 4);
            }
        for (int y = 0; y < h; y++)
            memcpy(out + ((size_t)z * h + y) * w * 4, tmp + (size_t)y * pw * 4, (size_t)w * 4);
    }
    free(tmp);
    return out;
}
static void es_glCompressedTexSubImage3D(CPU *c)
{
    if (!w64_gles || has_s3tc() || !is_dxt(AU(8))) DESKTOP("glCompressedTexSubImage3D");
    HOST(p, "glTexSubImage3D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(8);
    int32_t lvl = AI(1), x = AI(2), y = AI(3), z = AI(4), w = AI(5), h = AI(6), d = AI(7), size = AI(9);
    uint32_t pbo;
    const uint8_t *src = map_src(AP(10), (size_t)size, &pbo);
    if (!src) { w64_log("[gl-es] compressed upload: cannot read source"); rebind_pbo(pbo); RETV(); }
    uint8_t *rgba = dxt_decode(fmt, src, w, h, d);
    unmap_src(pbo);
    { static int k; if (k++ < 12) w64_log("[gl-es] DXT upload level %d at %d,%d,%d %dx%dx%d pbo %u", lvl, x, y, z, w, h, d, pbo); }
    p(tgt, lvl, x, y, z, w, h, d, 0x1908, 0x1401, rgba);
    rebind_pbo(pbo);
    free(rgba);
    RETV();
}
static void es_glCompressedTexSubImage2D(CPU *c)
{
    if (!w64_gles || has_s3tc() || !is_dxt(AU(6))) DESKTOP("glCompressedTexSubImage2D");
    HOST(p, "glTexSubImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(6);
    int32_t lvl = AI(1), x = AI(2), y = AI(3), w = AI(4), h = AI(5), size = AI(7);
    uint32_t pbo;
    const uint8_t *src = map_src(AP(8), (size_t)size, &pbo);
    if (!src) { rebind_pbo(pbo); RETV(); }
    uint8_t *rgba = dxt_decode(fmt, src, w, h, 1);
    unmap_src(pbo);
    p(tgt, lvl, x, y, w, h, 0x1908, 0x1401, rgba);
    rebind_pbo(pbo);
    free(rgba);
    RETV();
}
static void es_glCompressedTexImage2D(CPU *c)
{
    if (!w64_gles || has_s3tc() || !is_dxt(AU(2))) DESKTOP("glCompressedTexImage2D");
    HOST(p, "glTexImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(2);
    int32_t lvl = AI(1), w = AI(3), h = AI(4), size = AI(6);
    uint32_t pbo;
    const uint8_t *src = AP(7) || pbo_bound() ? map_src(AP(7), (size_t)size, &pbo) : NULL;
    uint8_t *rgba = src ? dxt_decode(fmt, src, w, h, 1) : NULL;
    if (src) unmap_src(pbo);
    texmem_add(w, h, 1, 1);
    p(tgt, lvl, (int32_t)dxt_store_fmt(), w, h, 0, 0x1908, 0x1401, rgba);
    if (src) rebind_pbo(pbo);
    free(rgba);
    RETV();
}
static void es_glCompressedTexImage3D(CPU *c)
{
    if (!w64_gles || has_s3tc() || !is_dxt(AU(2))) DESKTOP("glCompressedTexImage3D");
    HOST(p, "glTexImage3D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(2);
    int32_t lvl = AI(1), w = AI(3), h = AI(4), d = AI(5), size = AI(7);
    uint32_t pbo;
    const uint8_t *src = AP(8) || pbo_bound() ? map_src(AP(8), (size_t)size, &pbo) : NULL;
    uint8_t *rgba = src ? dxt_decode(fmt, src, w, h, d) : NULL;
    if (src) unmap_src(pbo);
    texmem_add(w, h, d, 1);
    p(tgt, lvl, (int32_t)dxt_store_fmt(), w, h, d, 0, 0x1908, 0x1401, rgba);
    if (src) rebind_pbo(pbo);
    free(rgba);
    RETV();
}
static void es_glTexStorage3D(CPU *c)
{
    if (!w64_gles || has_s3tc() || !is_dxt(AU(2))) DESKTOP("glTexStorage3D");
    HOST(p, "glTexStorage3D", void (*)(uint32_t, int32_t, uint32_t, int32_t, int32_t, int32_t));
    w64_log("[gl-es] glTexStorage3D DXT %#x %dx%dx%d levels %d", AU(2), AI(3), AI(4), AI(5), AI(1));
    texmem_add(AI(3), AI(4), AI(5), AI(1));
    p(AU(0), AI(1), dxt_store_fmt(), AI(3), AI(4), AI(5));
    RETV();
}
static void es_glTexStorage2D(CPU *c)
{
    vp_backtrace(c, "glTexStorage2D", AI(3), AI(4));
    if (!w64_gles || has_s3tc() || !is_dxt(AU(2))) DESKTOP("glTexStorage2D");
    HOST(p, "glTexStorage2D", void (*)(uint32_t, int32_t, uint32_t, int32_t, int32_t));
    texmem_add(AI(3), AI(4), 1, AI(1));
    p(AU(0), AI(1), dxt_store_fmt(), AI(3), AI(4));
    RETV();
}

/* ---------------------------------------------------------------- blits */
/* ES rejects depth/stencil bits in a blit whose buffers differ in format (the window surface
 * usually has none) where desktop GL ignores them; log the rest once. */
/* Source framebuffers already checked for the multisampled case: 1 = plain, 2 = multisampled. Cleared
 * when a multisampled renderbuffer is made (the game's antialiasing option). */
static struct { int32_t fb; int st; } g_blit_ok[32];
static int blit_state(int32_t fb) { for (int i = 0; i < 32; i++) if (g_blit_ok[i].st && g_blit_ok[i].fb == fb) return g_blit_ok[i].st; return 0; }
static void blit_mark(int32_t fb, int st)
{
    static int next;
    for (int i = 0; i < 32; i++) if (g_blit_ok[i].st && g_blit_ok[i].fb == fb) { g_blit_ok[i].st = st; return; }
    g_blit_ok[next].fb = fb; g_blit_ok[next].st = st; next = (next + 1) % 32;
}
static void es_glBlitFramebuffer(CPU *c)
{
    if (!w64_gles) DESKTOP("glBlitFramebuffer");
    HOST(p, "glBlitFramebuffer", void (*)(int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t));
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    HOST(ge, "glGetError", uint32_t (*)(void));
    uint32_t mask = AU(8), filter = AU(9);
    vplog("blit-src", AI(0), AI(1), AI(2), AI(3));
    vplog("blit-dst", AI(4), AI(5), AI(6), AI(7));
    int32_t drawfb = 0, readfb = 0;
    gi(0x8CA6 /* DRAW_FRAMEBUFFER_BINDING */, &drawfb);
    gi(0x8CAA /* READ_FRAMEBUFFER_BINDING */, &readfb);
    int w64_postfx_fbo(void);
    int pfb = w64_postfx_fbo();
    if (drawfb == 0 || readfb == 0 || (pfb && (drawfb == pfb || readfb == pfb))) mask &= 0x4000;          /* default framebuffer: colour only */
    if (filter == 0x2601 && (mask & 0x500)) filter = 0x2600; /* LINEAR not allowed for depth/stencil */
    /* glGetError makes the driver wait for the GPU: only needed to catch the multisampled-source case
     * below: each source framebuffer is checked on its first blit, the plain ones (no antialiasing, the
     * usual setting on Android) then go straight through (as in the original port 0.2.3; rain and
     * battles blit every frame) */
    int chk = mask == 0x4000 && blit_state(readfb) != 1;
    if (chk) ge();
    p(AI(0), AI(1), AI(2), AI(3), AI(4), AI(5), AI(6), AI(7), mask, filter);
    uint32_t e = chk ? ge() : 0;
    if (chk) blit_mark(readfb, e == 0x502 ? 2 : 1);
    if (e == 0x502 && mask == 0x4000) {
        /* multisampled source: ES resolves only between identical rectangles. Resolve into a
         * single-sample colour buffer first, then copy with offset/scale from there. */
        HOST(gf, "glGenFramebuffers", void (*)(int32_t, uint32_t *));
        HOST(gr, "glGenRenderbuffers", void (*)(int32_t, uint32_t *));
        HOST(br, "glBindRenderbuffer", void (*)(uint32_t, uint32_t));
        HOST(rs, "glRenderbufferStorage", void (*)(uint32_t, uint32_t, int32_t, int32_t));
        HOST(bf, "glBindFramebuffer", void (*)(uint32_t, uint32_t));
        HOST(fr, "glFramebufferRenderbuffer", void (*)(uint32_t, uint32_t, uint32_t, uint32_t));
        static uint32_t tfb, trb;
        static int32_t tw, th;
        int32_t x1 = AI(0) > AI(2) ? AI(0) : AI(2), y1 = AI(1) > AI(3) ? AI(1) : AI(3);
        if (!tfb) { gf(1, &tfb); gr(1, &trb); }
        if (x1 > tw || y1 > th) {
            tw = x1 > tw ? x1 : tw; th = y1 > th ? y1 : th;
            br(0x8D41, trb);
            rs(0x8D41, 0x8058 /* RGBA8 */, tw, th);
            bf(0x8CA9, tfb);
            fr(0x8CA9, 0x8CE0, 0x8D41, trb);
        }
        bf(0x8CA9 /* DRAW_FRAMEBUFFER */, tfb);
        p(AI(0), AI(1), AI(2), AI(3), AI(0), AI(1), AI(2), AI(3), 0x4000, 0x2600);
        bf(0x8CA8 /* READ_FRAMEBUFFER */, tfb);
        bf(0x8CA9, (uint32_t)drawfb);
        p(AI(0), AI(1), AI(2), AI(3), AI(4), AI(5), AI(6), AI(7), 0x4000, filter);
        bf(0x8CA8, (uint32_t)readfb);
        e = ge();
    }
    static int logged;
    if (e && logged++ < 5)
        w64_log("[gl-es] glBlitFramebuffer read %d draw %d src %d,%d-%d,%d dst %d,%d-%d,%d mask %#x filter %#x -> %#x",
                readfb, drawfb, AI(0), AI(1), AI(2), AI(3), AI(4), AI(5), AI(6), AI(7), mask, filter, e);
    RETV();
}

/* ---------------------------------------------------------------- textures */
static void swap_rb(uint8_t *p, size_t npx) { for (size_t i = 0; i < npx; i++) { uint8_t t = p[4 * i]; p[4 * i] = p[4 * i + 2]; p[4 * i + 2] = t; } }

/* internalformat/format/type -> ES-valid; returns 1 if BGRA data must be swizzled */
static int es_tex_fix(int32_t *ifmt, uint32_t *fmt, uint32_t *type)
{
    int sw = 0;
    if (is_dxt((uint32_t)*ifmt) && !has_s3tc()) { *ifmt = (int32_t)dxt_store_fmt(); *fmt = 0x1908; *type = 0x1401; }
    if (*fmt == 0x80E1 /* BGRA */) { *fmt = 0x1908; sw = 1; }
    if (*type == 0x8367 /* UNSIGNED_INT_8_8_8_8_REV */) *type = 0x1401;
    switch (*ifmt) {
    case 0x1903: /* RED */ *ifmt = *type == 0x1406 ? 0x822E /* R32F */ : 0x8229; /* R8 */ break;
    case 0x8227: /* RG */ *ifmt = *type == 0x1406 ? 0x8230 : 0x822B; break;
    case 0x1907: /* RGB */ if (*type == 0x1406) *ifmt = 0x8815; /* RGB32F */ break;
    case 0x1908: /* RGBA */ if (*type == 0x1406) *ifmt = 0x8814; /* RGBA32F */ else if (*type == 0x140B) *ifmt = 0x881A; break;
    case 0x1902: /* DEPTH_COMPONENT */ *ifmt = *type == 0x1406 ? 0x8CAC /* DEPTH32F */ : 0x81A6; /* DEPTH24 */
                 if (*type == 0x1401) *type = 0x1405; break;
    case 0x81A5: /* DEPTH_COMPONENT16 */ if (*type == 0x1406) *ifmt = 0x8CAC; break;
    case 0x81A7: /* DEPTH_COMPONENT32 */ *ifmt = 0x8CAC; *type = 0x1406; break;
    case 0x84F9: /* DEPTH_STENCIL */ *ifmt = 0x88F0; /* DEPTH24_STENCIL8 */ *type = 0x84FA; break;
    case 0x8058: /* RGBA8 */ case 0x8056: /* RGBA4 (DXT stored small) */ if (*type != 0x1401) *type = 0x1401; break;
    case 0x8051: /* RGB8 */ break;
    case 0x8C41: /* SRGB8 */ case 0x8C43: /* SRGB8_ALPHA8 */ break;
    }
    if (*ifmt == 0x88F0) { *fmt = 0x84F9; *type = 0x84FA; }
    if (*ifmt == 0x81A6 || *ifmt == 0x81A5 || *ifmt == 0x8CAC) *fmt = 0x1902;
    return sw;
}
static void log_tex_once(const char *fn, int32_t ifmt, uint32_t fmt, uint32_t type)
{
    static uint64_t seen[64];
    static int n;
    uint64_t k = ((uint64_t)(uint32_t)ifmt << 32) ^ ((uint64_t)fmt << 16) ^ type;
    for (int i = 0; i < n; i++) if (seen[i] == k) return;
    if (n < 64) seen[n++] = k;
    w64_log("[gl-es] %s internal %#x format %#x type %#x", fn, ifmt, fmt, type);
}
/* Float colour formats (RGBA16F etc.) with 8-bit data: desktop GL converts, ES only takes
 * HALF_FLOAT/FLOAT data for them (GL_INVALID_OPERATION otherwise, leaving the texture without
 * storage - the game makes an RGBA16F target this way when a battle starts). Returns a buffer of
 * floats to upload instead of the bytes (caller frees), or NULL; *type is fixed either way. */
static int is_float_ifmt(int32_t f)
{
    switch (f) {
    case 0x881A: case 0x881B: case 0x822F: case 0x822D:   /* RGBA16F RGB16F RG16F R16F */
    case 0x8814: case 0x8815: case 0x8230: case 0x822E:   /* RGBA32F RGB32F RG32F R32F */
    case 0x8C3A:                                          /* R11F_G11F_B10F */
        return 1;
    }
    return 0;
}
static int fmt_comps(uint32_t fmt)
{
    switch (fmt) { case 0x1903: return 1; case 0x8227: return 2; case 0x1907: return 3; default: return 4; }
}
static float *es_float_fix(int32_t ifmt, uint32_t fmt, uint32_t *type, const void *data, int32_t w, int32_t h)
{
    if (!is_float_ifmt(ifmt) || (*type != 0x1401 && *type != 0x1400)) return NULL;
    static int off = -1;
    if (off < 0) off = getenv("W64_NO_FLOATFIX") != NULL;
    if (off) return NULL;
    uint32_t was = *type;
    *type = (ifmt == 0x881A || ifmt == 0x881B || ifmt == 0x822F || ifmt == 0x822D || ifmt == 0x8C3A) && !data ? 0x140B /* HALF_FLOAT */ : 0x1406 /* FLOAT */;
    static int once;
    if (!once++) w64_log("[gl-es] float texture %#x with 8-bit data: uploaded as %s", (unsigned)ifmt, data ? "FLOAT" : "HALF_FLOAT");
    if (!data || pbo_bound() || w <= 0 || h <= 0) return NULL;
    size_t n = (size_t)w * (size_t)h * (size_t)fmt_comps(fmt);
    float *f = malloc(n * sizeof *f);
    if (!f) return NULL;
    const uint8_t *b = data;
    for (size_t i = 0; i < n; i++) f[i] = was == 0x1400 ? (float)(int8_t)b[i] / 127.0f : b[i] / 255.0f;
    return f;
}

static void es_glTexImage2D(CPU *c)
{
    vp_backtrace(c, "glTexImage2D", AI(3), AI(4));
    if (!w64_gles) DESKTOP("glTexImage2D");
    HOST(p, "glTexImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(6), type = AU(7);
    int32_t lvl = AI(1), ifmt = AI(2), w = AI(3), h = AI(4), b = AI(5);
    const void *data = AP(8);
    log_tex_once("glTexImage2D", ifmt, fmt, type);
    if (is_dxt((uint32_t)ifmt) && !has_s3tc() && lvl == 0) texmem_add(w, h, 1, 1);
    int sw = es_tex_fix(&ifmt, &fmt, &type);
    float *fl = es_float_fix(ifmt, fmt, &type, data, w, h);
    if (fl) { p(tgt, lvl, ifmt, w, h, b, fmt, type, fl); free(fl); RETV(); }
    if (sw && data && type == 0x1401 && !pbo_bound()) {
        size_t n = (size_t)w * (size_t)h;
        uint8_t *t = malloc(n * 4);
        memcpy(t, data, n * 4);
        swap_rb(t, n);
        p(tgt, lvl, ifmt, w, h, b, fmt, type, t);
        free(t);
    } else p(tgt, lvl, ifmt, w, h, b, fmt, type, data);
    RETV();
}
static void es_glTexSubImage2D(CPU *c)
{
    if (!w64_gles) DESKTOP("glTexSubImage2D");
    HOST(p, "glTexSubImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(6), type = AU(7);
    int32_t lvl = AI(1), x = AI(2), y = AI(3), w = AI(4), h = AI(5), dummy = 0;
    const void *data = AP(8);
    int sw = es_tex_fix(&dummy, &fmt, &type);
    if (sw && data && type == 0x1401 && !pbo_bound()) {
        size_t n = (size_t)w * (size_t)h;
        uint8_t *t = malloc(n * 4);
        memcpy(t, data, n * 4);
        swap_rb(t, n);
        p(tgt, lvl, x, y, w, h, fmt, type, t);
        free(t);
    } else p(tgt, lvl, x, y, w, h, fmt, type, data);
    RETV();
}
static void es_glTexImage3D(CPU *c)
{
    if (!w64_gles) DESKTOP("glTexImage3D");
    HOST(p, "glTexImage3D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(7), type = AU(8);
    int32_t lvl = AI(1), ifmt = AI(2), w = AI(3), h = AI(4), d = AI(5), b = AI(6);
    const void *data = AP(9);
    log_tex_once("glTexImage3D", ifmt, fmt, type);
    { static int k; if (k++ < 40 || getenv("W64_TEXLOG")) w64_log("[gl-es] glTexImage3D target %#x level %d %dx%dx%d internal %#x data %d", tgt, lvl, w, h, d, ifmt, data != NULL); }
    if (is_dxt((uint32_t)ifmt) && !has_s3tc() && lvl == 0) texmem_add(w, h, d, 1);
    int sw = es_tex_fix(&ifmt, &fmt, &type);
    if (sw && data && type == 0x1401 && !pbo_bound()) {
        size_t n = (size_t)w * (size_t)h * (size_t)d;
        uint8_t *t = malloc(n * 4);
        memcpy(t, data, n * 4);
        swap_rb(t, n);
        p(tgt, lvl, ifmt, w, h, d, b, fmt, type, t);
        free(t);
    } else p(tgt, lvl, ifmt, w, h, d, b, fmt, type, data);
    RETV();
}
static void es_glTexSubImage3D(CPU *c)
{
    if (!w64_gles) DESKTOP("glTexSubImage3D");
    HOST(p, "glTexSubImage3D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, const void *));
    uint32_t tgt = AU(0), fmt = AU(8), type = AU(9);
    int32_t lvl = AI(1), x = AI(2), y = AI(3), z = AI(4), w = AI(5), h = AI(6), d = AI(7), dummy = 0;
    const void *data = AP(10);
    int sw = es_tex_fix(&dummy, &fmt, &type);
    if (sw && data && type == 0x1401 && !pbo_bound()) {
        size_t n = (size_t)w * (size_t)h * (size_t)d;
        uint8_t *t = malloc(n * 4);
        memcpy(t, data, n * 4);
        swap_rb(t, n);
        p(tgt, lvl, x, y, z, w, h, d, fmt, type, t);
        free(t);
    } else p(tgt, lvl, x, y, z, w, h, d, fmt, type, data);
    RETV();
}
static void es_glTexParameteri(CPU *c)
{
    if (!w64_gles) DESKTOP("glTexParameteri");
    HOST(p, "glTexParameteri", void (*)(uint32_t, uint32_t, int32_t));
    uint32_t pn = AU(1);
    int32_t v = AI(2);
    if (v == 0x2900 /* GL_CLAMP */) v = 0x812F;
    if (pn == 0x8501 /* TEXTURE_LOD_BIAS */) RETV();
    { static int k; if (AU(0) == 0x8C1A && k++ < 40) w64_log("[gl-es] glTexParameteri 2D_ARRAY %#x = %#x", pn, (unsigned)v); }
    p(AU(0), pn, v);
    RETV();
}

/* W64_GLSTAT=1: glCopyTexSubImage2D calls and copied pixels per frame (5 s averages) */
uint64_t w64_frame_count(void);
static void es_glCopyTexSubImage2D(CPU *c)
{
    HOST(p, "glCopyTexSubImage2D", void (*)(uint32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t, int32_t));
    static int stat = -1;
    if (stat < 0) stat = getenv("W64_GLSTAT") != NULL;
    int32_t w = AI(6), h = AI(7);
    if (stat) {
        static uint64_t n, px, f0, maxw, maxh;
        uint64_t f = w64_frame_count();
        if (!f0) f0 = f;
        n++; px += (uint64_t)w * (uint64_t)h;
        if ((uint64_t)w * h > maxw * maxh) { maxw = (uint64_t)w; maxh = (uint64_t)h; }
        if (f - f0 >= 300) {
            w64_log("[glstat] glCopyTexSubImage2D %.1f calls/frame, %.2f Mpx/frame, largest %llux%llu",
                    (double)n / (double)(f - f0), (double)px / 1e6 / (double)(f - f0), (unsigned long long)maxw, (unsigned long long)maxh);
            n = px = maxw = maxh = 0; f0 = f;
        }
    }
    p(AU(0), AI(1), AI(2), AI(3), AI(4), AI(5), w, h);
    RETV();
}

/* debug: W64_VPLOG=1 logs the first distinct glViewport / glScissor / blit rectangles */
static void vplog(const char *what, int32_t a, int32_t b, int32_t c2, int32_t d)
{
    static int on = -1, n;
    static int32_t seen[64][5];
    if (on < 0) on = getenv("W64_VPLOG") != NULL;
    if (!on || n >= 64) return;
    int32_t k = what[2];
    for (int i = 0; i < n; i++) if (seen[i][0] == k && seen[i][1] == a && seen[i][2] == b && seen[i][3] == c2 && seen[i][4] == d) return;
    seen[n][0] = k; seen[n][1] = a; seen[n][2] = b; seen[n][3] = c2; seen[n][4] = d; n++;
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    int32_t fb = 0; gi(0x8CA6, &fb);
    w64_log("[vp] %s %d %d %d %d (draw fb %d, frame %llu)", what, a, b, c2, d, fb, (unsigned long long)w64_frame_count());
}
/* debug (W64_VPLOG): guest return addresses on the stack when a 16:9 surface of h >= 600 is made */
static void vp_backtrace(CPU *c, const char *what, int32_t w, int32_t h)
{
    static int on = -1, n;
    if (on < 0) on = getenv("W64_VPLOG") != NULL;
    if (!on || n >= 6 || h < 600 || (int64_t)w * 9 != (int64_t)h * 16) return;
    n++;
    char buf[1024]; size_t o = 0;
    for (int i = 0; i < 96 && o < sizeof buf - 24; i++) {
        uint64_t v = rd64(c->rsp + 8ull * (uint64_t)i);
        if (v >= 0x140001000ull && v < 0x140E00000ull) o += (size_t)snprintf(buf + o, sizeof buf - o, " %llx", (unsigned long long)v);
    }
    w64_log("[vp] %s %dx%d from%s", what, w, h, buf);
}
static void es_glViewport(CPU *c)
{
    HOST(p, "glViewport", void (*)(int32_t, int32_t, int32_t, int32_t));
    vplog("glViewport", AI(0), AI(1), AI(2), AI(3));
    p(AI(0), AI(1), AI(2), AI(3));
    RETV();
}
static void es_glScissor(CPU *c)
{
    HOST(p, "glScissor", void (*)(int32_t, int32_t, int32_t, int32_t));
    vplog("glScissor", AI(0), AI(1), AI(2), AI(3));
    p(AI(0), AI(1), AI(2), AI(3));
    RETV();
}

static void es_glRenderbufferStorage(CPU *c)
{
    HOST(p, "glRenderbufferStorage", void (*)(uint32_t, uint32_t, int32_t, int32_t));
    vp_backtrace(c, "glRenderbufferStorage", AI(2), AI(3));
    p(AU(0), AU(1), AI(2), AI(3));
    RETV();
}
static void es_glRenderbufferStorageMultisample(CPU *c)
{
    HOST(p, "glRenderbufferStorageMultisample", void (*)(uint32_t, int32_t, uint32_t, int32_t, int32_t));
    if (AI(1) > 0) memset(g_blit_ok, 0, sizeof g_blit_ok);
    vp_backtrace(c, "glRenderbufferStorageMultisample", AI(3), AI(4));
    p(AU(0), AI(1), AU(2), AI(3), AI(4));
    RETV();
}

/* ---------------------------------------------------------------- texture units
 * See glsl_xlate.cpp: the 2D-array and buffer textures the game binds to unit 0 are also bound to
 * units 13 and 14, which the translated array / buffer samplers read. */
#define UNIT_ARRAY 13
#define UNIT_BUFFER 14
static uint32_t g_active = 0x84C0;            /* the game's active unit (GL_TEXTURE0 + n) */
static uint32_t g_arr_tex, g_2d_tex0, g_buf_tex;         /* last 2D array texture bound; 2D texture on unit 0 */
static void es_glActiveTexture(CPU *c)
{
    HOST(p, "glActiveTexture", void (*)(uint32_t));
    g_active = AU(0);
    p(g_active);
    RETV();
}
static void es_glBindTexture(CPU *c)
{
    HOST(p, "glBindTexture", void (*)(uint32_t, uint32_t));
    HOST(at, "glActiveTexture", void (*)(uint32_t));
    uint32_t tgt = AU(0), tex = AU(1);
    p(tgt, tex);
    if (tgt == 0x8C1A && tex) g_arr_tex = tex;
    if (tgt == 0x8C2A) g_buf_tex = tex;
    if (tgt == 0x0DE1 && g_active == 0x84C0 && tex) g_2d_tex0 = tex;
    static int off = -1;
    if (off < 0) off = getenv("W64_NO_UNITMIRROR") != NULL;     /* debug: shows what Mali / ANGLE got */
    if (w64_gles && !off && g_active == 0x84C0 && (tgt == 0x8C1A /* 2D_ARRAY */ || tgt == 0x8C2A /* BUFFER */)) {
        at(0x84C0 + (tgt == 0x8C1A ? UNIT_ARRAY : UNIT_BUFFER));
        p(tgt, tex);
        at(g_active);
    }
    RETV();
}
/* ---------------------------------------------------------------- buffer textures
 * The sprite atlas info (UV rects of every bitmap) is a buffer texture the vertex shader reads with
 * texelFetch. When the game rewrites that buffer (glBufferData / SubData / Map+Unmap), some drivers
 * (suspected: Mali) keep reading the storage the view was created on: bitmaps then sample one texel
 * and backgrounds come out flat white. After every write to that buffer the view is re-created
 * (W64_TBO_REATTACH=0/1 overrides; default on everywhere on ES). */
static uint32_t g_tbo_buf, g_tbo_fmt, g_tbo_tex;
static uint32_t g_bound_array, g_bound_elem, g_bound_tbo, g_bound_copyw, g_bound_unpack;
static int g_tbo_writes;
static uint32_t *bound_slot(uint32_t t)
{
    switch (t) {
    case 0x8892: return &g_bound_array; case 0x8893: return &g_bound_elem; case 0x8C2A: return &g_bound_tbo;
    case 0x8F37: return &g_bound_copyw; case 0x88EC: return &g_bound_unpack;
    }
    return NULL;
}
static int tbo_reattach_on(void)
{
    static int on = -1;
    if (on < 0) { const char *e = getenv("W64_TBO_REATTACH"); on = e ? atoi(e) != 0 : w64_gles; }
    return on;
}
static void tbo_reattach(uint32_t target)
{
    uint32_t *sl = bound_slot(target);
    if (!sl || !*sl || *sl != g_tbo_buf || !g_tbo_tex || !tbo_reattach_on()) return;
    HOST(at, "glActiveTexture", void (*)(uint32_t));
    HOST(bt, "glBindTexture", void (*)(uint32_t, uint32_t));
    HOST(tb, "glTexBuffer", void (*)(uint32_t, uint32_t, uint32_t));
    at(0x84C0 + 15);
    bt(0x8C2A, g_tbo_tex);
    tb(0x8C2A, g_tbo_fmt, g_tbo_buf);
    bt(0x8C2A, 0);
    at(g_active);
    if (g_tbo_writes++ < 6) w64_log("[gl-es] buffer texture %u re-attached to buffer %u after a write", g_tbo_tex, g_tbo_buf);
}
static void es_glBindBuffer(CPU *c)
{
    HOST(p, "glBindBuffer", void (*)(uint32_t, uint32_t));
    uint32_t *sl = bound_slot(AU(0));
    if (sl) *sl = AU(1);
    p(AU(0), AU(1));
    RETV();
}
static void es_glTexBuffer(CPU *c)
{
    HOST(p, "glTexBuffer", void (*)(uint32_t, uint32_t, uint32_t));
    uint32_t t = AU(0), fmt = AU(1), buf = AU(2);
    p(t, fmt, buf);
    if (t == 0x8C2A) { g_tbo_tex = g_buf_tex; g_tbo_fmt = fmt; g_tbo_buf = buf; }
    static int k;
    if (k++ < 10) w64_log("[gl-es] glTexBuffer texture %u format %#x buffer %u", g_buf_tex, fmt, buf);
    RETV();
}
static void es_glBufferData(CPU *c)
{
    HOST(p, "glBufferData", void (*)(uint32_t, intptr_t, const void *, uint32_t));
    p(AU(0), (intptr_t)w64_arg(c, 1), AP(2), AU(3));
    tbo_reattach(AU(0));
    RETV();
}
static void es_glBufferSubData(CPU *c)
{
    HOST(p, "glBufferSubData", void (*)(uint32_t, intptr_t, intptr_t, const void *));
    p(AU(0), (intptr_t)w64_arg(c, 1), (intptr_t)w64_arg(c, 2), AP(3));
    tbo_reattach(AU(0));
    RETV();
}
static void es_glUnmapBuffer(CPU *c)
{
    HOST(p, "glUnmapBuffer", uint8_t (*)(uint32_t));
    uint8_t r = p(AU(0));
    tbo_reattach(AU(0));
    RET(r);
}
/* diag: what the atlas-info buffer holds (first entries: u0 v0 u1 v1 layer) */
static void tbo_diag(void)
{
    if (!g_tbo_buf) { w64_log("[diag] buffer texture: none"); return; }
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));
    HOST(sz, "glGetBufferParameteri64v", void (*)(uint32_t, uint32_t, int64_t *));
    HOST(mr, "glMapBufferRange", void *(*)(uint32_t, intptr_t, intptr_t, uint32_t));
    HOST(um, "glUnmapBuffer", uint8_t (*)(uint32_t));
    HOST(ge, "glGetError", uint32_t (*)(void));
    bb(0x8F36 /* COPY_READ */, g_tbo_buf);
    int64_t n = 0;
    sz(0x8F36, 0x8764, &n);
    char line[600]; size_t o = 0; line[0] = 0;
    const float *f = n > 0 ? mr(0x8F36, 0, (intptr_t)n, 0x1) : NULL;
    int nz = 0, shown = 0;
    if (f) {
        for (int64_t i = 0; i < n / 4; i++) {
            if (f[i] == 0) continue;
            nz++;
            if (shown++ < 30) o += (size_t)snprintf(line + o, sizeof line - o, " [%lld]%.4g", (long long)i, f[i]);
        }
        um(0x8F36);
    }
    o += (size_t)snprintf(line + o, sizeof line - o, " | %d non-zero", nz);
    bb(0x8F36, 0);
    w64_log("[diag] buffer texture %u format %#x buffer %u size %lld writes %d:%s (err %#x)", g_tbo_tex, g_tbo_fmt,
            g_tbo_buf, (long long)n, g_tbo_writes, line, ge());
}

/* Device diagnostics (called a few times from SDL_GL_SwapWindow): is the sprite atlas complete and does
 * it hold data? Logs its parameters, its levels and the mean colour of a few blocks of each layer. */
void w64_gl_atlas_diag(void)
{
    HOST(gi, "glGetIntegerv", void (*)(uint32_t, int32_t *));
    HOST(at, "glActiveTexture", void (*)(uint32_t));
    HOST(bt, "glBindTexture", void (*)(uint32_t, uint32_t));
    HOST(gtp, "glGetTexParameteriv", void (*)(uint32_t, uint32_t, int32_t *));
    HOST(gtl, "glGetTexLevelParameteriv", void (*)(uint32_t, int32_t, uint32_t, int32_t *));
    HOST(gf, "glGenFramebuffers", void (*)(int32_t, uint32_t *));
    HOST(df, "glDeleteFramebuffers", void (*)(int32_t, const uint32_t *));
    HOST(bf, "glBindFramebuffer", void (*)(uint32_t, uint32_t));
    HOST(ftl, "glFramebufferTextureLayer", void (*)(uint32_t, uint32_t, uint32_t, int32_t, int32_t));
    HOST(ft2, "glFramebufferTexture2D", void (*)(uint32_t, uint32_t, uint32_t, uint32_t, int32_t));
    HOST(cs, "glCheckFramebufferStatus", uint32_t (*)(uint32_t));
    HOST(rp, "glReadPixels", void (*)(int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, void *));
    HOST(bb, "glBindBuffer", void (*)(uint32_t, uint32_t));
    HOST(ge, "glGetError", uint32_t (*)(void));
    while (ge()) {}
    tbo_diag();
    int32_t act = 0, old = 0, rfb = 0, pack = 0;
    gi(0x84E0, &act);
    gi(0x8CAA, &rfb);
    gi(0x88ED, &pack);
    if (pack) bb(0x88EB, 0);
    uint32_t fb = 0;
    gf(1, &fb);
    bf(0x8CA8, fb);
    at(0x84C0 + 15);
    for (int which = 0; which < 2; which++) {
        uint32_t tgt = which ? 0x0DE1 : 0x8C1A, tex = which ? g_2d_tex0 : g_arr_tex;
        const char *nm = which ? "2D(unit0)" : "2D_ARRAY";
        if (!tex) { w64_log("[diag] %s: none bound", nm); continue; }
        gi(which ? 0x8069 : 0x8C1D, &old);
        bt(tgt, tex);
        int32_t mn = 0, mg = 0, bl = 0, ml = 0, imm = 0;
        gtp(tgt, 0x2801, &mn); gtp(tgt, 0x2800, &mg); gtp(tgt, 0x813C, &bl); gtp(tgt, 0x813D, &ml); gtp(tgt, 0x912F, &imm);
        char lv[512]; size_t o = 0; lv[0] = 0;
        int32_t w0 = 0, h0 = 0, d0 = 0;
        for (int l = 0; l < 14; l++) {
            int32_t w = 0, h = 0, d = 0, f = 0;
            gtl(tgt, l, 0x1000, &w); gtl(tgt, l, 0x1001, &h); gtl(tgt, l, 0x8071, &d); gtl(tgt, l, 0x1003, &f);
            if (!l) { w0 = w; h0 = h; d0 = d; }
            if (w) o += (size_t)snprintf(lv + o, sizeof lv - o, " L%d=%dx%dx%d/%#x", l, w, h, d, (unsigned)f);
        }
        w64_log("[diag] %s tex %u min %#x mag %#x base %d max %d immutable %d levels:%s (err %#x)", nm, tex, (unsigned)mn, (unsigned)mg, bl, ml, imm, lv, ge());
        int layers = which ? 1 : (d0 < 4 ? d0 : 4);
        for (int z = 0; z < layers; z++) {
            if (which) ft2(0x8CA8, 0x8CE0, 0x0DE1, tex, 0); else ftl(0x8CA8, 0x8CE0, tex, 0, z);
            uint32_t st = cs(0x8CA8);
            if (st != 0x8CD5) { w64_log("[diag] %s layer %d: framebuffer status %#x", nm, z, st); continue; }
            double sum[4] = { 0, 0, 0, 0 };
            int nz = 0, n = 0;
            static uint8_t px[16 * 16 * 4];
            for (int gy = 0; gy < 4; gy++)
                for (int gx = 0; gx < 4; gx++) {
                    int x = (int)((gx + 0.5) * w0 / 4) - 8, y = (int)((gy + 0.5) * h0 / 4) - 8;
                    if (x < 0) x = 0;
                    if (y < 0) y = 0;
                    rp(x, y, 16, 16, 0x1908, 0x1401, px);
                    for (int i = 0; i < 256; i++) {
                        for (int k = 0; k < 4; k++) sum[k] += px[i * 4 + k];
                        if (px[i * 4] | px[i * 4 + 1] | px[i * 4 + 2] | px[i * 4 + 3]) nz++;
                        n++;
                    }
                }
            w64_log("[diag] %s layer %d: mean %.0f %.0f %.0f %.0f, %d/%d texels non-zero (err %#x)", nm, z,
                    sum[0] / n, sum[1] / n, sum[2] / n, sum[3] / n, nz, n, ge());
        }
        bt(tgt, (uint32_t)old);
    }
    at((uint32_t)act);
    bf(0x8CA8, (uint32_t)rfb);
    df(1, &fb);
    if (pack) bb(0x88EB, (uint32_t)pack);
}

static const w64_export_t es_exports[] = {
    { "OPENGL32.dll", "glActiveTexture", es_glActiveTexture },
    { "OPENGL32.dll", "glBindTexture", es_glBindTexture },
    { "OPENGL32.dll", "glCompileShader", es_glCompileShader },
    { "OPENGL32.dll", "glLinkProgram", es_glLinkProgram },
    { "OPENGL32.dll", "glRenderbufferStorage", es_glRenderbufferStorage },
    { "OPENGL32.dll", "glRenderbufferStorageMultisample", es_glRenderbufferStorageMultisample },
    { "OPENGL32.dll", "glViewport", es_glViewport },
    { "OPENGL32.dll", "glScissor", es_glScissor },
    { "OPENGL32.dll", "glCopyTexSubImage2D", es_glCopyTexSubImage2D },
    { "OPENGL32.dll", "glCreateShader", es_glCreateShader },
    { "OPENGL32.dll", "glPolygonMode", es_glPolygonMode },
    { "OPENGL32.dll", "glPointSize", es_glPointSize },
    { "OPENGL32.dll", "glBindFragDataLocation", es_glBindFragDataLocation },
    { "OPENGL32.dll", "glClearDepth", es_glClearDepth },
    { "OPENGL32.dll", "glDepthRange", es_glDepthRange },
    { "OPENGL32.dll", "glDrawBuffer", es_glDrawBuffer },
    { "OPENGL32.dll", "glMapBuffer", es_glMapBuffer },
    { "OPENGL32.dll", "glBindBuffer", es_glBindBuffer },
    { "OPENGL32.dll", "glTexBuffer", es_glTexBuffer },
    { "OPENGL32.dll", "glBufferData", es_glBufferData },
    { "OPENGL32.dll", "glBufferSubData", es_glBufferSubData },
    { "OPENGL32.dll", "glUnmapBuffer", es_glUnmapBuffer },
    { "OPENGL32.dll", "glEnable", es_glEnable },
    { "OPENGL32.dll", "glDisable", es_glDisable },
    { "OPENGL32.dll", "glTexImage2D", es_glTexImage2D },
    { "OPENGL32.dll", "glTexSubImage2D", es_glTexSubImage2D },
    { "OPENGL32.dll", "glTexImage3D", es_glTexImage3D },
    { "OPENGL32.dll", "glTexSubImage3D", es_glTexSubImage3D },
    { "OPENGL32.dll", "glTexParameteri", es_glTexParameteri },
    { "OPENGL32.dll", "glCompressedTexSubImage3D", es_glCompressedTexSubImage3D },
    { "OPENGL32.dll", "glCompressedTexSubImage2D", es_glCompressedTexSubImage2D },
    { "OPENGL32.dll", "glCompressedTexImage2D", es_glCompressedTexImage2D },
    { "OPENGL32.dll", "glCompressedTexImage3D", es_glCompressedTexImage3D },
    { "OPENGL32.dll", "glTexStorage3D", es_glTexStorage3D },
    { "OPENGL32.dll", "glTexStorage2D", es_glTexStorage2D },
    { "OPENGL32.dll", "glBlitFramebuffer", es_glBlitFramebuffer },
    { 0 }
};

/* registered before gl_bridge's import table so these win in w64_find */
__attribute__((constructor(101))) static void gl_es_init(void) { w64_register(es_exports); }
