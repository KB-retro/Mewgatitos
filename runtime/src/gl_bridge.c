/*
 * gl_bridge.c - OpenGL boundary: opengl32 imports, wglGetProcAddress, the few
 * GL entry points that need more than argument marshaling, and frame capture.
 *
 * The game renders with desktop GL 3.2 core (GLSL 150) through GLEW. On a
 * desktop host the calls go straight to the host driver. On OpenGL ES hosts
 * (Android) gl_es.c rewrites shaders and the desktop-only calls.
 */
#define _GNU_SOURCE
#include "sdl_bridge.h"
#include <SDL3/SDL.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>
#include <time.h>

typedef struct { const char *name; w64_fn fn; } gl_thunk_t;
extern const gl_thunk_t gl_thunks[];
extern const unsigned gl_thunk_count;

const char *w64_current_hostfn(void);
void *gl_host_proc(const char *name)
{
    void *p = (void *)SDL_GL_GetProcAddress(name);
    return p;
}

static w64_fn gl_thunk(const char *name)
{
    int lo = 0, hi = (int)gl_thunk_count - 1;
    while (lo <= hi) {
        int m = (lo + hi) / 2, r = strcmp(name, gl_thunks[m].name);
        if (!r) return gl_thunks[m].fn;
        if (r < 0) hi = m - 1; else lo = m + 1;
    }
    return NULL;
}

uint64_t w64_gl_proc(const char *name)
{
    uint64_t r = w64_hostfn_named("OPENGL32.dll", name);     /* hand-written first */
    if (r) return r;
    w64_fn f = gl_thunk(name);
    if (!f || !gl_host_proc(name)) {
        if (w64_trace >= 2) w64_log("[gl] no entry point %s", name);
        return 0;
    }
    return w64_hostfn(name, f);
}

int w64_glcheck;
void gl_check(const char *n)
{
    static uint32_t (*ge)(void);
    static const char *seen[256];
    static int ns;
    if (!ge) ge = (uint32_t (*)(void))gl_host_proc("glGetError");
    uint32_t e = ge();
    if (!e) return;
    for (int i = 0; i < ns; i++) if (seen[i] == n) return;
    if (ns < 256) seen[ns++] = n;
    w64_log("[gl-err] %s -> %#x", n, e);
}

static void wglGetProcAddress_(CPU *c) { RET(w64_gl_proc(AS(0))); }
static void wglGetCurrentDC_(CPU *c) { RET(0x1234); }

/* ------------------------------------------------------------------ strings */
typedef const uint8_t *(*PFN_glGetString)(uint32_t);
typedef const uint8_t *(*PFN_glGetStringi)(uint32_t, uint32_t);
static void glGetString_(CPU *c)
{
    static PFN_glGetString p;
    if (!p) p = (PFN_glGetString)gl_host_proc("glGetString");
    uint32_t name = AU(0);
    if (w64_gles) {
        if (name == 0x1F02) RET((uintptr_t)"3.3.0 (W64 on OpenGL ES)");          /* GL_VERSION */
        if (name == 0x8B8C) RET((uintptr_t)"3.30");                              /* GL_SHADING_LANGUAGE_VERSION */
    }
    const uint8_t *s = p(name);
    if (w64_trace) w64_log("[gl] glGetString(%#x) = %s", name, s ? (const char *)s : "(null)");
    RET((uintptr_t)s);
}
/* Extensions the guest must not see: W64_HIDE_EXT (comma list) plus, on ES hosts, nothing
 * extra - an ES driver reports ES extension names the desktop game does not look for. */
static int ext_hidden(const char *e)
{
    const char *h = getenv("W64_HIDE_EXT");
    if (!h || !e) return 0;
    size_t n = strlen(e);
    for (const char *p = h; (p = strstr(p, e)); p += n)
        if ((p == h || p[-1] == ',') && (p[n] == 0 || p[n] == ',')) return 1;
    return 0;
}
static void glGetStringi_(CPU *c)
{
    static PFN_glGetStringi p;
    if (!p) p = (PFN_glGetStringi)gl_host_proc("glGetStringi");
    const uint8_t *s = p(AU(0), AU(1));
    if (AU(0) == 0x1F03 /* GL_EXTENSIONS */ && ext_hidden((const char *)s)) {
        if (w64_trace) w64_log("[gl] hiding %s", s);
        s = (const uint8_t *)"GL_W64_hidden_extension";
    }
    RET((uintptr_t)s);
}

/* ------------------------------------------------------------------ shaders */
typedef void (*PFN_glShaderSource)(uint32_t, int32_t, const char *const *, const int32_t *);
char *w64_gl_translate_shader(const char *src, uint32_t shader);   /* gl_es.c; NULL = unchanged */
static void glShaderSource_(CPU *c)
{
    static PFN_glShaderSource p;
    if (!p) p = (PFN_glShaderSource)gl_host_proc("glShaderSource");
    uint32_t sh = AU(0);
    int32_t n = AI(1);
    const char *const *strs = AP(2);
    const int32_t *lens = AP(3);
    size_t tot = 1;
    for (int i = 0; i < n; i++) tot += lens && lens[i] >= 0 ? (size_t)lens[i] : strlen(strs[i]);
    char *all = malloc(tot), *q = all;
    for (int i = 0; i < n; i++) {
        size_t l = lens && lens[i] >= 0 ? (size_t)lens[i] : strlen(strs[i]);
        memcpy(q, strs[i], l); q += l;
    }
    *q = 0;
    static int dumped;
    const char *dd = getenv("W64_SHADER_DUMP");
    if (dd && dumped < 400) {
        char fn[1024];
        snprintf(fn, sizeof fn, "%s/shader_%03d_%u.glsl", dd, dumped++, sh);
        FILE *f = fopen(fn, "w"); if (f) { fputs(all, f); fclose(f); }
    }
    char *t = w64_gles ? w64_gl_translate_shader(all, sh) : NULL;
    const char *src = t ? t : all;
    p(sh, 1, &src, NULL);
    free(t);
    free(all);
    RETV();
}

/* ------------------------------------------------------------------ debug callback */
typedef void (*GLDEBUGPROC_h)(uint32_t, uint32_t, uint32_t, uint32_t, int32_t, const char *, const void *);
typedef void (*PFN_glDebugMessageCallback)(GLDEBUGPROC_h, const void *);
static uint64_t g_dbg_fn, g_dbg_ud;
static void dbg_tramp(uint32_t src, uint32_t type, uint32_t id, uint32_t sev, int32_t len, const char *msg, const void *ud)
{
    (void)ud;
    if (w64_trace) w64_log("[gl-debug] %s", msg);
    if (g_dbg_fn) {
        uint64_t a[7] = { src, type, id, sev, (uint64_t)(uint32_t)len, (uint64_t)(uintptr_t)msg, g_dbg_ud };
        w64_callv(w64_cpu(), g_dbg_fn, 7, a, 0);
    }
}
static void glDebugMessageCallback_(CPU *c)
{
    const char *nm = w64_current_hostfn();
    PFN_glDebugMessageCallback p = (PFN_glDebugMessageCallback)gl_host_proc(nm);
    g_dbg_fn = A(0); g_dbg_ud = A(1);
    if (p) p(g_dbg_fn ? dbg_tramp : NULL, NULL);
    RETV();
}

/* ------------------------------------------------------------------ frame capture + swap */
typedef void (*PFN_glReadPixels)(int32_t, int32_t, int32_t, int32_t, uint32_t, uint32_t, void *);
typedef void (*PFN_glGetIntegerv)(uint32_t, int32_t *);
typedef void (*PFN_glBindFramebuffer)(uint32_t, uint32_t);
static uint64_t g_frames, g_last_shot_ns, g_t0;
uint64_t w64_frame_count(void) { return g_frames; }
void w64_gl_frame_check(void);

static void capture_scaled(SDL_Window *w, const char *path, int sc);
static uint32_t g_capture_fb;          /* framebuffer capture_scaled() reads (0 = window) */
static void capture(SDL_Window *w, const char *path) { capture_scaled(w, path, 1); }
static void capture_scaled(SDL_Window *w, const char *path, int sc)
{
    static PFN_glReadPixels rp;
    static PFN_glGetIntegerv gi;
    static PFN_glBindFramebuffer bf;
    if (!rp) { rp = (PFN_glReadPixels)gl_host_proc("glReadPixels"); gi = (PFN_glGetIntegerv)gl_host_proc("glGetIntegerv"); bf = (PFN_glBindFramebuffer)gl_host_proc("glBindFramebuffer"); }
    int pw = 0, ph = 0;
    SDL_GetWindowSizeInPixels(w, &pw, &ph);
    if (pw <= 0 || ph <= 0) return;
    int32_t fbo = 0, pack = 0;
    gi(0x8CAA /* GL_READ_FRAMEBUFFER_BINDING */, &fbo);
    gi(0x88ED /* GL_PIXEL_PACK_BUFFER_BINDING */, &pack);
    typedef void (*PFN_bb)(uint32_t, uint32_t);
    static PFN_bb bb;
    if (!bb) bb = (PFN_bb)gl_host_proc("glBindBuffer");
    if (pack) bb(0x88EB /* PIXEL_PACK_BUFFER */, 0);
    bf(0x8CA8 /* GL_READ_FRAMEBUFFER */, g_capture_fb);
    uint8_t *px = malloc((size_t)pw * ph * 4);
    rp(0, 0, pw, ph, 0x1908 /* GL_RGBA */, 0x1401, px);
    bf(0x8CA8, (uint32_t)fbo);
    if (pack) bb(0x88EB, (uint32_t)pack);
    FILE *f = fopen(path, "wb");
    if (f) {
        if (sc < 1) sc = 1;
        int ow = pw / sc, oh = ph / sc;
        fprintf(f, "P6\n%d %d\n255\n", ow, oh);
        uint8_t *row = malloc((size_t)ow * 3);
        for (int y = oh - 1; y >= 0; y--) {
            for (int x = 0; x < ow; x++) memcpy(row + 3 * x, px + 4 * ((size_t)y * sc * pw + (size_t)x * sc), 3);
            fwrite(row, 3, (size_t)ow, f);
        }
        free(row);
        fclose(f);
    }
    free(px);
}

void w64_input_tick(SDL_Window *w, uint64_t frame, double secs);   /* host input script */

/* ---- quick-menu pause (Android: MewActivity.nativeSetPaused) ----
 * The game thread stops at the end of the frame, its audio streams are paused and the time it
 * sees (QueryPerformanceCounter, GetTickCount, SDL ticks) excludes the paused span, so it neither
 * runs nor catches up afterwards. Filter changes made meanwhile redraw the frozen frame. */
volatile int w64_pause_req;
static volatile uint64_t g_paused_acc, g_pause_since;
uint64_t w64_paused_ns(void)
{
    uint64_t since = g_pause_since;
    return g_paused_acc + (since ? w64_now_ns() - since : 0);
}
void w64_set_paused(int on) { w64_pause_req = on; }
static void pause_loop(SDL_Window *w)
{
    /* host test: W64_PAUSE_TEST="<at s>:<for s>" */
    static double pt_at = -2, pt_for;
    static uint64_t pt_t0;
    if (pt_at == -2) { const char *e = getenv("W64_PAUSE_TEST"); pt_at = -1; if (e && sscanf(e, "%lf:%lf", &pt_at, &pt_for) != 2) pt_at = -1; pt_t0 = w64_now_ns(); }
    if (pt_at >= 0 && (double)(w64_now_ns() - pt_t0) / 1e9 >= pt_at) { pt_at = -1; w64_pause_req = 1; }
    uint64_t test_end = pt_for > 0 && w64_pause_req ? w64_now_ns() + (uint64_t)(pt_for * 1e9) : 0;
    if (!w64_pause_req) return;
    void w64_audio_pause(int on);
    int w64_postfx_redraw(SDL_Window *);
    g_pause_since = w64_now_ns();
    w64_audio_pause(1);
    w64_log("[pause] game paused (quick menu)");
    while (w64_pause_req) {
        if (test_end && w64_now_ns() >= test_end) { w64_pause_req = 0; pt_for = 0; break; }
        if (w64_postfx_redraw(w)) SDL_GL_SwapWindow(w);
        struct timespec ts = { 0, 25000000 };
        nanosleep(&ts, NULL);
    }
    uint64_t now = w64_now_ns();
    g_paused_acc += now - g_pause_since;
    g_pause_since = 0;
    w64_audio_pause(0);
    w64_log("[pause] resumed");
}
static void SDL_GL_SwapWindow_(CPU *c)
{
    SDL_Window *w = AP(0);
    uint64_t now = w64_now_ns();
    if (!g_t0) g_t0 = now;
    g_frames++;
    void w64_postfx_before_swap(SDL_Window *), w64_postfx_after_swap(void);
    /* W64_NOLETTERBOX=1: the engine fits its canvas to a fixed 16:9 design size when the byte at
     * +0xD9F of its global object (pointer at 0x1413C4A30, read by 0x1409B5DC0) is set; cleared,
     * the canvas takes the window's own shape - no bars, nothing stretched */
    {
        static int nlb = -1;
        if (nlb < 0) { const char *e = getenv("W64_NOLETTERBOX"); nlb = e && atoi(e) != 0; if (nlb) w64_log("[aspect] engine letterbox off"); }
        if (nlb) {
            uint64_t g = rd64(0x1413C4A30ull);
            if (g && rd8(g + 0xD9F)) {
                static int sets;
                if (sets++ < 20) w64_log("[aspect] game set 16:9 fit again (frame %llu)", (unsigned long long)g_frames);
                wr8(g + 0xD9F, 0);
            }
        }
    }
    w64_postfx_before_swap(w);          /* image filter pass into the window surface */
    /* device diagnostics: atlas state and a small screenshot (user dir, "registro técnico") */
    if (w64_gles && (g_frames == 600 || g_frames == 1800 || g_frames == 3600) && !getenv("W64_NO_DIAG")) {
        void w64_gl_atlas_diag(void);
        w64_gl_atlas_diag();
        char p[1200];
        snprintf(p, sizeof p, "%s/diag_%llu.ppm", w64_userdir, (unsigned long long)g_frames);
        capture_scaled(w, p, 3);
        w64_log("[diag] screenshot %s", p);
        /* the game's frame before it is painted to the window (read-back of the window surface is
         * not reliable on ANGLE) */
        int w64_postfx_fbo(void);
        if (w64_postfx_fbo()) {
            g_capture_fb = (uint32_t)w64_postfx_fbo();
            snprintf(p, sizeof p, "%s/diag_%llu_juego.ppm", w64_userdir, (unsigned long long)g_frames);
            capture_scaled(w, p, 3);
            g_capture_fb = 0;
            w64_log("[diag] screenshot %s", p);
        }
    }
    const char *dir = getenv("W64_SHOT_DIR");
    if (dir) {
        double every = getenv("W64_SHOT_EVERY") ? atof(getenv("W64_SHOT_EVERY")) : 5.0;
        if (!g_last_shot_ns || (double)(now - g_last_shot_ns) / 1e9 >= every) {
            char p[1024];
            snprintf(p, sizeof p, "%s/f%06llu_%05.1fs.ppm", dir, (unsigned long long)g_frames, (double)(now - g_t0) / 1e9);
            mkdir(dir, 0777);
            capture(w, p);
            g_last_shot_ns = now;
            w64_log("[shot] %s", p);
        }
    }
    /* on-demand capture: create $W64_SHOT_DIR/req, get $W64_SHOT_DIR/req.ppm */
    if (dir && (g_frames % 10) == 0) {
        char rq[1024], out[1024];
        snprintf(rq, sizeof rq, "%s/req", dir);
        if (access(rq, F_OK) == 0) {
            snprintf(out, sizeof out, "%s/req.ppm.tmp", dir);
            capture(w, out);
            char fin[1024];
            snprintf(fin, sizeof fin, "%s/req.ppm", dir);
            rename(out, fin);
            unlink(rq);
        }
    }
    static uint64_t fps_t, fps_n;
    fps_n++;
    if (!fps_t) fps_t = now;
    if (now - fps_t >= 5000000000ull) { w64_log("[fps] %.1f (frame %llu)", fps_n * 1e9 / (double)(now - fps_t), (unsigned long long)g_frames); fps_t = now; fps_n = 0; }
    { void w64_slotstat_report(uint64_t); static uint64_t f0; if (g_frames - f0 >= 300) { w64_slotstat_report(g_frames - f0); f0 = g_frames; } }
    { void w64_apply_render_size(SDL_Window *); if ((g_frames % 60) == 1) w64_apply_render_size(w); }
    w64_input_tick(w, g_frames, (double)(now - g_t0) / 1e9);
    { void w64_skip_intro_tick(SDL_Window *); w64_skip_intro_tick(w); }
    { void w64_trucos_tick(void); w64_trucos_tick(); }
    w64_gl_frame_check();
    bool ok = SDL_GL_SwapWindow(w);
    w64_postfx_after_swap();            /* frame-rate limit */
    pause_loop(w);
    RET(ok);
}

/* ------------------------------------------------------------------ opengl32 imports */
static const char *g_gl11[] = {
    "glDisable", "glCopyTexSubImage2D", "glGetIntegerv", "glStencilMask", "glClearColor", "glClear", "glLineWidth",
    "glPointSize", "glTexParameteri", "glBindTexture", "glDeleteTextures", "glEnable", "glPixelStorei", "glTexImage2D",
    "glViewport", "glBlendFunc", "glDrawArrays", "glPolygonMode", "glColorMask", "glDepthMask", "glStencilFunc",
    "glStencilOp", "glScissor", "glGenTextures", NULL
};
static w64_export_t g_gl_exports[64];

static const w64_export_t gl_manual[] = {
    { "OPENGL32.dll", "wglGetProcAddress", wglGetProcAddress_ },
    { "OPENGL32.dll", "wglGetCurrentDC", wglGetCurrentDC_ },
    { "OPENGL32.dll", "glGetString", glGetString_ },
    { "OPENGL32.dll", "glGetStringi", glGetStringi_ },
    { "OPENGL32.dll", "glShaderSource", glShaderSource_ },
    { "OPENGL32.dll", "glDebugMessageCallback", glDebugMessageCallback_ },
    { "OPENGL32.dll", "glDebugMessageCallbackARB", glDebugMessageCallback_ },
    { "OPENGL32.dll", "glDebugMessageCallbackKHR", glDebugMessageCallback_ },
    { "w64sdl.dll", "SDL_GL_SwapWindow", SDL_GL_SwapWindow_ },
    { 0 }
};



__attribute__((constructor)) static void gl_bridge_init(void)
{
    w64_register(gl_manual);
    int k = 0;
    for (int i = 0; g_gl11[i]; i++) {
        w64_fn f = gl_thunk(g_gl11[i]);
        if (f) { g_gl_exports[k].dll = "OPENGL32.dll"; g_gl_exports[k].name = g_gl11[i]; g_gl_exports[k].fn = f; k++; }
    }
    g_gl_exports[k].name = NULL;
    w64_register(g_gl_exports);
}

void w64_gl_on_context(void)
{
    static int once;
    if (once++) return;
    PFN_glGetString p = (PFN_glGetString)gl_host_proc("glGetString");
    if (p) w64_log("[gl] context: %s | %s | %s | GLSL %s", p(0x1F00), p(0x1F01), p(0x1F02), p(0x8B8C));
    /* limits and extensions, for reports from devices */
    typedef void (*PFN_gi)(uint32_t, int32_t *);
    PFN_gi gi = (PFN_gi)gl_host_proc("glGetIntegerv");
    PFN_glGetStringi gs = (PFN_glGetStringi)gl_host_proc("glGetStringi");
    if (gi) {
        static const struct { uint32_t e; const char *n; } L[] = {
            { 0x0D33, "max_texture_size" }, { 0x88FF, "max_array_layers" }, { 0x8C2B, "max_texture_buffer" },
            { 0x8872, "max_frag_units" }, { 0x8B4C, "max_vert_units" }, { 0x8DFC, "max_varying_vectors" },
            { 0x84E8, "max_renderbuffer" }, { 0x8D57, "max_samples" },
        };
        char b[512]; size_t o = 0;
        for (size_t i = 0; i < sizeof L / sizeof L[0]; i++) {
            int32_t v = -1;
            gi(L[i].e, &v);
            o += (size_t)snprintf(b + o, sizeof b - o, " %s=%d", L[i].n, v);
        }
        w64_log("[gl] limits:%s", b);
        typedef uint32_t (*PFN_ge)(void);
        PFN_ge ge = (PFN_ge)gl_host_proc("glGetError");
        while (ge && ge()) {}
    }
    if (gi && gs) {
        int32_t n = 0;
        gi(0x821D /* NUM_EXTENSIONS */, &n);
        char b[8192]; size_t o = 0;
        b[0] = 0;
        for (int32_t i = 0; i < n && o + 80 < sizeof b; i++) {
            const char *e = (const char *)gs(0x1F03, (uint32_t)i);
            if (e) o += (size_t)snprintf(b + o, sizeof b - o, " %s", e);
        }
        w64_log("[gl] %d extensions:%s", n, b);
    }
}

/* once per frame: the first GL errors with their frame number (device diagnostics) */
void w64_gl_frame_check(void)
{
    static int n;
    if (n >= 30 || !w64_gles) return;
    typedef uint32_t (*PFN_ge)(void);
    static PFN_ge ge;
    if (!ge) ge = (PFN_ge)gl_host_proc("glGetError");
    uint32_t e = ge ? ge() : 0;
    if (e) { n++; w64_log("[gl] error %#x during frame %llu", e, (unsigned long long)w64_frame_count()); }
}

/* ---- skip the opening cutscene (W64_SKIP_INTRO=1, launcher option) ----
 * The first cutscene the game reads after start is the intro; it is skipped by holding the
 * "skip" input (left mouse button) for a moment, as a player would - pressed where nothing else is. */
static volatile int g_skip_state;       /* 0 idle, 1 intro seen: press, 2 holding, 3 done */
static uint64_t g_skip_t;
void w64_gpak_read_hook(const char *name)
{
    static int on = -1;
    if (on < 0) { const char *e = getenv("W64_SKIP_INTRO"); on = e && atoi(e) != 0; }
    if (!on || g_skip_state) return;
    /* the cutscene's music is read when it starts playing (the swf is loaded much earlier) */
    if (!strncmp(name, "audio/cutscenes/", 16)) {
        g_skip_state = 1;
        w64_log("[intro] %s: skipping", name);
    }
}
void w64_skip_intro_tick(SDL_Window *w)
{
    if (g_skip_state != 1 && g_skip_state != 2) return;
    uint64_t now = w64_now_ns();
    int ww = 0, wh = 0;
    SDL_GetWindowSize(w, &ww, &wh);
    SDL_Event e;
    memset(&e, 0, sizeof e);
    e.button.windowID = SDL_GetWindowID(w);
    e.button.which = 1;
    e.button.button = SDL_BUTTON_LEFT;
    e.button.x = ww * 0.5f; e.button.y = wh * 0.5f;
    if (g_skip_state == 1) {
        if (!g_skip_t) { g_skip_t = now; return; }
        if (now - g_skip_t < 300000000ull) return;          /* let the cutscene start */
        e.type = SDL_EVENT_MOUSE_BUTTON_DOWN; e.button.down = true; e.button.timestamp = SDL_GetTicksNS();
        SDL_PushEvent(&e);
        g_skip_state = 2; g_skip_t = now;
    } else if (now - g_skip_t > 4000000000ull) {
        e.type = SDL_EVENT_MOUSE_BUTTON_UP; e.button.down = false; e.button.timestamp = SDL_GetTicksNS();
        SDL_PushEvent(&e);
        g_skip_state = 3;
        w64_log("[intro] skip released");
    }
}
