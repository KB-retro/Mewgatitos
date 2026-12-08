/*
 * sdl_bridge.c - the SDL3 boundary.
 *
 * Mewgenics links SDL 3.2.12 statically, with SDL's dynamic API compiled in:
 * every public SDL function is a stub that jumps through a table, and the
 * first call fills that table - from a library named by SDL3_DYNAMIC_API if it
 * exports SDL_DYNAPI_entry. The runtime sets SDL3_DYNAMIC_API=w64sdl.dll,
 * answers LoadLibraryA/GetProcAddress for it, and SDL_DYNAPI_entry below fills
 * the guest's table with host functions that call the host's real SDL3.
 * SDL's own Win32 code in the image therefore never runs.
 */
#define _GNU_SOURCE
#include "sdl_bridge.h"
#include <SDL3/SDL.h>
#include <sys/stat.h>
#include <math.h>
#include <unistd.h>
#ifdef __ANDROID__
#include <android/native_window.h>
#endif

uint64_t w64_load_library(const char *name);
uint64_t w64_get_proc(uint64_t h, const char *name);

const char *w64_current_hostfn(void);
static void miss_generic(CPU *c);

static void SDL_DYNAPI_entry_(CPU *c)
{
    uint32_t ver = AU(0), size = AU(2);
    uint64_t tab = A(1);
    unsigned n = size / 8;
    w64_log("[sdl] SDL_DYNAPI_entry(api %u, table %#llx, %u slots; host has %u)", ver, (unsigned long long)tab, n, sdl_proc_count);
    if (n > sdl_proc_count) n = sdl_proc_count;
    int manual = 0, autos = 0, missing = 0;
    for (unsigned i = 0; i < n; i++) {
        const char *name = sdl_procs[i].name;
        w64_fn f = w64_find("w64sdl.dll", name);
        if (f) manual++;
        else if ((f = sdl_procs[i].fn)) autos++;
        else { f = miss_generic; missing++; }
        wr64(tab + 8 * (uint64_t)i, w64_hostfn(name, f));
    }
    w64_log("[sdl] jump table: %d manual, %d automatic, %d without thunk", manual, autos, missing);
    RET(0);
}

static void miss_generic(CPU *c)
{
    w64_fatal(c, "SDL function without a thunk: %s", w64_current_hostfn());
}

/* ------------------------------------------------------------------ app entry */
static void SDL_RunApp_(CPU *c)
{
    int argc = AI(0);
    uint64_t argv = A(1), mainf = A(2);
    static char *args[2];
    if (!argv) {
        args[0] = strdup("C:\\Game\\Mewgenics.exe");
        args[1] = NULL;
        argc = 1;
        argv = (uint64_t)(uintptr_t)args;
    }
    w64_log("[sdl] SDL_RunApp -> main %#llx (argc %d)", (unsigned long long)mainf, argc);
    uint64_t r = w64_call(c, mainf, 2, (uint64_t)argc, argv);
    w64_log("[sdl] main returned %d", (int)r);
    RET((uint32_t)r);
}

/* ------------------------------------------------------------------ audio callback */
typedef struct { uint64_t fn, ud; } gcb_t;
static void SDLCALL audio_cb(void *ud, SDL_AudioStream *s, int add, int total)
{
    gcb_t *g = ud;
    static uint64_t n;
    if (++n == 1 || n % 2000 == 0) w64_log("[audio] callback #%llu (add %d total %d)", (unsigned long long)n, add, total);
    w64_call(w64_cpu(), g->fn, 4, g->ud, (uint64_t)(uintptr_t)s, (uint64_t)(uint32_t)add, (uint64_t)(uint32_t)total);
}
static SDL_AudioStream *g_astreams[8];
/* quick-menu pause: silence the game's streams */
void w64_audio_pause(int on)
{
    for (int i = 0; i < 8; i++) if (g_astreams[i]) {
        if (on) SDL_PauseAudioStreamDevice(g_astreams[i]); else SDL_ResumeAudioStreamDevice(g_astreams[i]);
    }
}
static void SDL_OpenAudioDeviceStream_(CPU *c)
{
    SDL_AudioDeviceID dev = (SDL_AudioDeviceID)A(0);
    const SDL_AudioSpec *spec = AP(1);
    uint64_t fn = A(2), ud = A(3);
    if (spec) w64_log("[sdl] OpenAudioDeviceStream dev %u fmt %#x ch %d rate %d cb %#llx", dev, spec->format, spec->channels, spec->freq, (unsigned long long)fn);
    SDL_AudioStream *s;
    if (fn) {
        gcb_t *g = malloc(sizeof *g);
        g->fn = fn; g->ud = ud;
        s = SDL_OpenAudioDeviceStream(dev, spec, audio_cb, g);
    } else {
        s = SDL_OpenAudioDeviceStream(dev, spec, NULL, NULL);
    }
    if (!s) w64_log("[sdl] OpenAudioDeviceStream failed: %s", SDL_GetError());
    else { for (int i = 0; i < 8; i++) if (!g_astreams[i]) { g_astreams[i] = s; break; } }
    RET((uintptr_t)s);
}

/* Haptics from sound: Mewgenics never rumbles a controller, so hits and explosions are found in
 * what it plays. A low-passed energy envelope is compared with its slow average; a loud sudden jump
 * (a hit, an explosion, a heavy thud) vibrates the device for a few tens of ms, at most every 200 ms.
 * Sustained music raises the slow average too, so it rarely triggers. W64_RUMBLE=0 turns it off. */
void w64_device_rumble(int amp, int ms);
static int g_haptic_hits;
static void haptic_from_audio(const float *f, int n, int ch)
{
    static int on = -1;
    if (on < 0) { const char *e = getenv("W64_HAPTIC_AUDIO"); on = e ? atoi(e) != 0 : 0; }   /* off: it follows the music beat */
    if (!on || ch <= 0 || n < ch) return;
    static float lp, slow = 0.002f;
    static uint64_t last;
    double e2 = 0;
    int frames = n / ch;
    for (int i = 0; i < frames; i++) {
        float m = 0;
        for (int k = 0; k < ch; k++) m += f[i * ch + k];
        m /= (float)ch;
        lp += 0.08f * (m - lp);                                  /* ~ 560 Hz low-pass at 44.1 kHz: body of the hit */
        e2 += (double)lp * lp;
    }
    float fast = (float)(e2 / frames);
    uint64_t now = SDL_GetTicksNS();
    float ratio = fast / (slow + 1e-6f);
    if (ratio > 8.0f && fast > 0.002f && now - last > 200000000ull) {
        g_haptic_hits++;
        last = now;
        float r = sqrtf(fast);
        int amp = (int)(r * 900.0f);
        if (amp > 255) amp = 255;
        int ms = 25 + (int)(r * 250.0f);
        if (ms > 90) ms = 90;
        static int k;
        if (k++ < 12 || getenv("W64_HAPTIC_LOG")) w64_log("[haptic] hit: energy %.4f (x%.1f the average) -> %d / %d ms", fast, ratio, amp, ms);
        w64_device_rumble(amp, ms);
    }
    slow += (fast > slow ? 0.05f : 0.02f) * (fast - slow);
}

/* Combat sounds: 0x140034ED0(ability, std::string event) plays the sound event of an ability (attacks,
 * spells, hits; reached from Ability::QueueSoundEvent and one direct caller, dispatch kept in
 * config/keep_dispatch.txt). Every such event gives a short device vibration; the event name picks
 * the strength (heavier for hits / explosions / deaths). W64_RUMBLE=0 turns it off. */
void L_000140034ED0(CPU *c);
void w64_add_override(uint64_t va, w64_fn fn, const char *name);
static int g_ability_sounds;
__attribute__((weak)) int w64_haptic_calls, w64_haptic_fail;   /* real ones in android_main.c */
static void ovr_ability_sound(CPU *c)
{
    char nm[96] = "";
    uint64_t sp = c->rdx;
    if (sp) {
        uint64_t len = rd64(sp + 0x10), cap = rd64(sp + 0x18), p = cap > 15 ? rd64(sp) : sp;
        if (len < sizeof nm && p) { memcpy(nm, (const void *)(uintptr_t)p, (size_t)len); nm[len] = 0; }
    }
    static int on = -1;
    if (on < 0) { const char *e = getenv("W64_RUMBLE"); on = e ? atoi(e) != 0 : 0; }
    g_ability_sounds++;
    /* the ability's GON node [rcx+0x28] has its name (std::string) at +0x88: DefaultMove, BasicJump, BasicMelee ... */
    char ab[64] = "";
    uint64_t node = c->rcx ? rd64(c->rcx + 0x28) : 0;
    if (node >= 0x10000 && !(node >> 47)) {
        uint64_t s = node + 0x88, len = rd64(s + 0x10), cap = rd64(s + 0x18);
        uint64_t p = cap > 15 ? rd64(s) : s;
        if (len < sizeof ab && cap >= len && cap < 4096 && p >= 0x10000 && !(p >> 47)) {
            memcpy(ab, (const void *)(uintptr_t)p, (size_t)len); ab[len] = 0;
            for (size_t i = 0; i < len; i++) if (ab[i] < 32 || ab[i] > 126) { ab[0] = 0; break; }
        }
    }
    /* moving a cat is an ability too (DefaultMove / BasicJump ...): no vibration for it */
    int move = strstr(ab, "Move") || strstr(ab, "move") || !strcmp(ab, "BasicJump");
    static int k;
    if (k++ < 40 || getenv("W64_HAPTIC_LOG")) w64_log("[haptic] ability '%s' sound '%s'%s", ab, nm, move ? " (move, no rumble)" : "");
    if (move) { L_000140034ED0(c); return; }
    if (on) {
        char lo[96];
        size_t i = 0;
        for (; nm[i] && i < sizeof lo - 1; i++) lo[i] = (char)((nm[i] >= 'A' && nm[i] <= 'Z') ? nm[i] + 32 : nm[i]);
        lo[i] = 0;
        int amp = 150, ms = 70;
        if (strstr(lo, "hit") || strstr(lo, "impact") || strstr(lo, "explo") || strstr(lo, "death") || strstr(lo, "die")
            || strstr(lo, "crit") || strstr(lo, "smash") || strstr(lo, "slam") || strstr(lo, "punch") || strstr(lo, "boom"))
            { amp = 230; ms = 110; }
        w64_device_rumble(amp, ms);
    }
    L_000140034ED0(c);
}
__attribute__((constructor)) static void haptic_init(void)
{
    w64_add_override(0x140034ED0ull, ovr_ability_sound, "Ability sound event (haptics)");
}

/* Audio level probe: peak/RMS of what the game feeds its stream, logged every 10 s, so a
 * device run shows real (non-silent) audio without anyone listening. */
static void SDL_PutAudioStreamData_(CPU *c)
{
    SDL_AudioStream *s = AP(0);
    const void *buf = AP(1);
    int len = AI(2);
    static uint64_t last_ns, frames;
    static double sum2;
    static float peak;
    SDL_AudioSpec in;
    if (buf && len > 0 && SDL_GetAudioStreamFormat(s, &in, NULL) && in.format == SDL_AUDIO_F32) {
        const float *f = buf;
        int n = len / 4;
        for (int i = 0; i < n; i++) { float a = f[i] < 0 ? -f[i] : f[i]; if (a > peak) peak = a; sum2 += (double)f[i] * f[i]; }
        frames += (uint64_t)n;
        haptic_from_audio(f, n, in.channels);
        { static FILE *dump; static int tried;                                   /* debug: raw f32 to a file */
          if (!tried) { tried = 1; const char *p = getenv("W64_AUDIO_DUMP"); if (p) dump = fopen(p, "wb"); }
          if (dump) fwrite(f, 4, (size_t)n, dump); }
    }
    uint64_t now = SDL_GetTicksNS();
    if (now - last_ns > 10000000000ull && frames) {
        w64_log("[audio] level: peak %.3f rms %.4f over %llu samples, haptic hits %d, ability sounds %d, rumbles %d (failed %d)", peak, frames ? sqrt(sum2 / (double)frames) : 0.0, (unsigned long long)frames, g_haptic_hits, g_ability_sounds, w64_haptic_calls, w64_haptic_fail);
        last_ns = now; peak = 0; sum2 = 0; frames = 0;
    }
    RET(SDL_PutAudioStreamData(s, buf, len));
}

/* ------------------------------------------------------------------ shared objects */
static void SDL_LoadObject_(CPU *c) { RET(w64_load_library(AS(0))); }
static void SDL_LoadFunction_(CPU *c) { RET(w64_get_proc(A(0), AS(1))); }
static void SDL_UnloadObject_(CPU *c) { RETV(); }

/* ------------------------------------------------------------------ paths */
static void SDL_GetBasePath_(CPU *c)
{
    static char *p;
    if (!p) { size_t n = strlen(w64_gamedir) + 2; p = malloc(n); snprintf(p, n, "%s/", w64_gamedir); }
    RET((uintptr_t)p);
}
static void mkdir_p(const char *path)
{
    char t[1024];
    snprintf(t, sizeof t, "%s", path);
    for (char *q = t + 1; *q; q++) if (*q == '/') { *q = 0; mkdir(t, 0777); *q = '/'; }
    mkdir(t, 0777);
}
static void SDL_GetPrefPath_(CPU *c)
{
    const char *org = A(0) ? AS(0) : "", *app = A(1) ? AS(1) : "";
    char p[1024];
    snprintf(p, sizeof p, "%s/pref/%s%s%s/", w64_userdir, org, *org ? "/" : "", app);
    mkdir_p(p);
    w64_log("[sdl] SDL_GetPrefPath(%s, %s) -> %s", org, app, p);
    RET((uintptr_t)SDL_strdup(p));
}
static void SDL_IOFromFile_(CPU *c)
{
    const char *f = AS(0), *mode = AS(1);
    char p[1024];
    w64_host_path(f, p, sizeof p);
    SDL_IOStream *io = SDL_IOFromFile(p, mode);
    if (w64_trace || !io) w64_log("[sdl] SDL_IOFromFile(%s, %s) -> %s%s", f, mode, io ? "ok" : "failed: ", io ? "" : SDL_GetError());
    RET((uintptr_t)io);
}

/* ------------------------------------------------------------------ window */
/* On Android the game window is always fullscreen (immersive, no system bars); the game's own
 * windowed/borderless settings would otherwise leave the status and navigation bars visible. */
static int force_fullscreen(void)
{
#ifdef __ANDROID__
    return 1;
#else
    return getenv("W64_FULLSCREEN") != NULL;
#endif
}
/* Reduced render size on Android (W64_RENDER_SIZE from MewActivity, which also fixed the
 * SurfaceView size so the compositor scales it up): SDL resets the buffer geometry to the
 * window size whenever it (re)creates the EGL surface, so it is set again here - after the
 * window is created and, checked every 60 frames, after a surface was recreated (resume). */
void w64_apply_render_size(SDL_Window *w)
{
#ifdef __ANDROID__
    static int rw = -1, rh;
    if (rw < 0) { const char *rs = getenv("W64_RENDER_SIZE"); rw = 0; if (rs && sscanf(rs, "%dx%d", &rw, &rh) != 2) rw = 0; }
    if (rw <= 0 || !w) return;
    ANativeWindow *nw = (ANativeWindow *)SDL_GetPointerProperty(SDL_GetWindowProperties(w), SDL_PROP_WINDOW_ANDROID_WINDOW_POINTER, NULL);
    if (!nw) return;
    /* ANativeWindow_getWidth reports the SurfaceView's fixed size even while SDL's (0, 0)
     * geometry makes EGL allocate display-sized buffers, so apply once per native window */
    static ANativeWindow *done;
    if (nw == done) return;
    done = nw;
    int cw = ANativeWindow_getWidth(nw), ch = ANativeWindow_getHeight(nw);
    int r = ANativeWindow_setBuffersGeometry(nw, rw, rh, 0);
    w64_log("[sdl] surface buffers %dx%d -> %dx%d (%d)", cw, ch, rw, rh, r);
#else
    (void)w;
#endif
}

static void SDL_CreateWindow_(CPU *c)
{
    SDL_WindowFlags fl = (SDL_WindowFlags)A(3);
    if (force_fullscreen()) fl |= SDL_WINDOW_FULLSCREEN;
    SDL_Window *w = SDL_CreateWindow(AS(0), AI(1), AI(2), fl);
    w64_log("[sdl] CreateWindow %dx%d flags %#llx -> %p", AI(1), AI(2), (unsigned long long)fl, (void *)w);
    w64_apply_render_size(w);
    RET((uintptr_t)w);
}
static void SDL_SetWindowFullscreen_(CPU *c)
{
    bool on = (bool)(uint8_t)A(1);
    if (force_fullscreen()) on = true;
    RET(SDL_SetWindowFullscreen(AP(0), on));
}

/* ------------------------------------------------------------------ display modes */
/* The game derives its fixed update rate from the display refresh rate. Xvfb reports 0 Hz
 * (update rate 0 -> no game updates at all) and phones run at 90/120 Hz (twice the CPU for the
 * lifted game logic), so the guest always sees 60 Hz. */
static __thread SDL_DisplayMode t_mode[2];
static const SDL_DisplayMode *fix_mode(const SDL_DisplayMode *m, int k)
{
    if (!m) return NULL;
    t_mode[k] = *m;
    /* Android with a reduced render surface (MewActivity sets W64_RENDER_SIZE): the display
     * "is" that size for the game, like the window it gets */
    static int rw = -1, rh;
    if (rw < 0) { const char *rs = getenv("W64_RENDER_SIZE"); rw = 0; if (rs && sscanf(rs, "%dx%d", &rw, &rh) != 2) rw = 0;
                  if (rw) w64_log("[sdl] render size %dx%d (display %dx%d)", rw, rh, m->w, m->h); }
    if (rw > 0) { t_mode[k].w = rw; t_mode[k].h = rh; t_mode[k].pixel_density = 1.0f; }
    if (t_mode[k].refresh_rate != 60.0f) {
        static int once;
        if (!once++) w64_log("[sdl] display refresh %.2f Hz reported to the game as 60 Hz", m->refresh_rate);
        t_mode[k].refresh_rate = 60.0f;
        t_mode[k].refresh_rate_numerator = 60;
        t_mode[k].refresh_rate_denominator = 1;
    }
    return &t_mode[k];
}
static void SDL_GetCurrentDisplayMode_(CPU *c) { RET((uintptr_t)fix_mode(SDL_GetCurrentDisplayMode((SDL_DisplayID)A(0)), 0)); }
static void SDL_GetDesktopDisplayMode_(CPU *c) { RET((uintptr_t)fix_mode(SDL_GetDesktopDisplayMode((SDL_DisplayID)A(0)), 1)); }

/* ------------------------------------------------------------------ events */
/* Touch (W64_TOUCH=1, always on Android): SDL turns the first finger into the left mouse
 * button. A second finger landing within TAP_MS of the first turns the gesture into a RIGHT
 * click instead (the left press is held back that long so it can be withdrawn). The Android
 * back key becomes Escape (the game's pause menu). */
#define TAP_MS 140
static int g_touch = -1;
/* Queue of synthesized events, each with a not-before time: a tap's press is held until the
 * pointer has hovered its target for a while, and its release comes a few frames after the
 * press, so the game sees hover -> press -> release in separate frames as with a mouse. */
#define HOVER_NS   0ull         /* no hover delay: first tap on a tile previews, second confirms (the game's own behaviour) */
#define PRESS_NS   (60ull * 1000000ull)
static SDL_Event g_q[16];
static uint64_t g_q_at[16];
static int g_qn;
static SDL_Event g_pending;
static float g_mx, g_my;
static int g_has_pending, g_right, g_fingers, g_swallow_left_up;
static uint64_t g_pending_ns, g_last_motion_ns, g_q_last_at;
static void q_push_at(const SDL_Event *e, uint64_t at)
{
    if (g_qn >= 16) return;
    if (at < g_q_last_at) at = g_q_last_at;          /* keep order */
    g_q[g_qn] = *e; g_q_at[g_qn] = at; g_qn++; g_q_last_at = at;
}
static void q_push(const SDL_Event *e) { q_push_at(e, 0); }
static int q_pop(SDL_Event *e)
{
    if (!g_qn || SDL_GetTicksNS() < g_q_at[0]) return 0;
    *e = g_q[0];
    memmove(g_q, g_q + 1, sizeof g_q[0] * (size_t)(g_qn - 1));
    memmove(g_q_at, g_q_at + 1, sizeof g_q_at[0] * (size_t)(g_qn - 1));
    g_qn--;
    if (!g_qn) g_q_last_at = 0;
    if ((e->type == SDL_EVENT_MOUSE_BUTTON_DOWN || e->type == SDL_EVENT_MOUSE_BUTTON_UP) && e->button.which == SDL_TOUCH_MOUSEID) e->button.which = 1;
    return 1;
}

/* Precision for tile games (launcher options, all in render-surface pixels / ms):
 *  W64_TOUCH_SLOP_PX       dead zone: a finger that stays inside it is a tap at the touch-down
 *                          point (motion is dropped, the release lands where the press did);
 *                          default 2 % of the window width
 *  W64_TOUCH_SNAP_PX       confirm assist: a tap this close to the previous tap (within
 *                          W64_TOUCH_SNAP_MS, default 1500) lands exactly on it, so preview ->
 *                          confirm hits the same tile; 0 = off
 *  W64_TOUCH_LONGPRESS_MS  holding still this long = right click; 0 = off (default) */
static float g_slop = -1, g_snap_px, g_down_x, g_down_y, g_tap_x, g_tap_y;
static int g_snap_ms = 1500, g_long_ms, g_lock, g_snapped;
static uint64_t g_tap_ns;
static void touch_cfg(const SDL_Event *e)
{
    if (g_slop >= 0) return;
    const char *v = getenv("W64_TOUCH_SLOP_PX");
    if (v) g_slop = (float)atof(v);
    else {
        int ww = 1280, wh = 720;
        SDL_Window *w = SDL_GetWindowFromID(e->button.windowID);
        if (w) SDL_GetWindowSize(w, &ww, &wh);
        g_slop = (float)ww * 0.02f;
    }
    if ((v = getenv("W64_TOUCH_SNAP_PX"))) g_snap_px = (float)atof(v);
    if ((v = getenv("W64_TOUCH_SNAP_MS"))) g_snap_ms = atoi(v);
    if ((v = getenv("W64_TOUCH_LONGPRESS_MS"))) g_long_ms = atoi(v);
    w64_log("[touch] dead zone %.0f px, confirm assist %.0f px / %d ms, long press %d ms", g_slop, g_snap_px, g_snap_ms, g_long_ms);
}
static float dist2(float x0, float y0, float x1, float y1) { return (x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0); }
static void q_motion_at(float x, float y, SDL_WindowID win, uint64_t at)
{
    SDL_Event m;
    memset(&m, 0, sizeof m);
    m.type = SDL_EVENT_MOUSE_MOTION;
    m.motion.timestamp = SDL_GetTicksNS();
    m.motion.windowID = win;
    m.motion.which = 1;
    m.motion.x = x; m.motion.y = y;
    q_push_at(&m, at);
}
/* the held-back press goes out at `at` (with a hover move first when it was snapped) */
static void release_pending(uint64_t at)
{
    if (g_snapped) q_motion_at(g_pending.button.x, g_pending.button.y, g_pending.button.windowID, at);
    q_push_at(&g_pending, at);
    g_has_pending = 0;
}


/* ---- two-finger gestures: pinch = mouse wheel (the game's zoom), drag = camera (right stick of a
 * virtual pad, W64_TOUCH_PAN=1), both still = right click; W64_TOUCH_ZOOM=0 turns pinch off */
static int g_two, g_gest, g_panned, g_arm_right, g_armed, g_three;
static float g_rx, g_ry, g_d0, g_dlast, g_mx0, g_my0;
static struct { SDL_FingerID id; float x, y; int on; } g_f[2];
static void finger_set(const SDL_Event *e, int down)
{
    int k = -1;
    for (int i = 0; i < 2; i++) if (g_f[i].on && g_f[i].id == e->tfinger.fingerID) k = i;
    if (k < 0 && down) for (int i = 0; i < 2; i++) if (!g_f[i].on) { k = i; break; }
    if (k < 0) return;
    if (!down) { g_f[k].on = 0; return; }
    g_f[k].id = e->tfinger.fingerID; g_f[k].x = e->tfinger.x; g_f[k].y = e->tfinger.y; g_f[k].on = 1;
}
static void two_measure(SDL_WindowID win, float *d, float *mx, float *my)
{
    int ww = 1280, wh = 720;
    SDL_Window *w = SDL_GetWindowFromID(win);
    if (w) SDL_GetWindowSize(w, &ww, &wh);
    float x0 = g_f[0].x * ww, y0 = g_f[0].y * wh, x1 = g_f[1].x * ww, y1 = g_f[1].y * wh;
    *d = sqrtf((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0));
    *mx = (x0 + x1) * 0.5f; *my = (y0 + y1) * 0.5f;
}
static int env_on(const char *n, int def) { const char *v = getenv(n); return v ? atoi(v) != 0 : def; }
static void two_motion(SDL_WindowID win)
{
    if (!g_f[0].on || !g_f[1].on || g_three) return;          /* three fingers: no zoom / camera */
    float d, mx, my;
    two_measure(win, &d, &mx, &my);
    int ww = 1280, wh = 720;
    SDL_Window *w = SDL_GetWindowFromID(win);
    if (w) SDL_GetWindowSize(w, &ww, &wh);
    float slop = g_slop > 0 ? g_slop : ww * 0.02f;
    static int zoom = -1, pan = -1;
    if (zoom < 0) { zoom = env_on("W64_TOUCH_ZOOM", 1); pan = env_on("W64_TOUCH_PAN", 0); }
    /* the gesture is either a pinch (zoom) or a drag (camera), decided once by what moved first:
     * a pinch also shifts its midpoint a little and a drag changes the spacing a little, and doing
     * both made the camera slide while zooming */
    if (!g_gest) {
        float dz = fabsf(d - g_d0), dm = sqrtf(dist2(mx, my, g_mx0, g_my0));
        if (dz > slop * 1.5f && (dz > dm || !pan)) g_gest = 1;
        else if (dm > slop * 1.5f && (pan || !zoom)) g_gest = 2;
        else if (dz > slop * 1.5f) g_gest = 1;
        else return;
        g_dlast = d;
        if (g_gest == 2) { g_mx0 = mx; g_my0 = my; }          /* the camera starts from here, no jump */
        w64_log("[touch] two-finger %s", g_gest == 1 ? "pinch (zoom)" : "drag (camera)");
    }
    int do_zoom = zoom && g_gest == 1, do_pan = pan && g_gest == 2;
    float step = ww * 0.07f;
    while (do_zoom && fabsf(d - g_dlast) >= step) {
        float dir = d > g_dlast ? 1.0f : -1.0f;
        g_dlast += dir * step;
        SDL_Event m;
        memset(&m, 0, sizeof m);
        m.type = SDL_EVENT_MOUSE_WHEEL;
        m.wheel.timestamp = SDL_GetTicksNS();
        m.wheel.windowID = win;
        m.wheel.which = 1;
        m.wheel.y = dir; m.wheel.integer_y = (Sint32)dir;
        m.wheel.mouse_x = mx; m.wheel.mouse_y = my;
        q_motion_at(mx, my, win, 0);
        q_push(&m);
    }
    if (do_pan) {
        void w64_vpad_stick(float, float);
        float r = ww * 0.12f;
        w64_vpad_stick(-(mx - g_mx0) / r, -(my - g_my0) / r);
        g_panned = 1;
    }
}
/* "next tap is a right click" (on-screen button) */
void w64_touch_arm_right(void) { g_arm_right = 1; }

/* last player input (any touch, mouse, key or controller event), for the idle frame-rate limit */
static volatile uint64_t g_input_ns;
uint64_t w64_last_input_ns(void) { return g_input_ns; }

static int touch_filter_inner(SDL_Event *e);
static int touch_filter(SDL_Event *e)      /* 1 = deliver e, 0 = swallow */
{
    int r = touch_filter_inner(e);
    /* the game may skip mouse events tagged as touch-emulated: present them as a plain mouse */
    if (r && (e->type == SDL_EVENT_MOUSE_MOTION) && e->motion.which == SDL_TOUCH_MOUSEID) e->motion.which = 1;
    if (r && (e->type == SDL_EVENT_MOUSE_BUTTON_DOWN || e->type == SDL_EVENT_MOUSE_BUTTON_UP) && e->button.which == SDL_TOUCH_MOUSEID) e->button.which = 1;
    return r;
}
static int touch_filter_inner(SDL_Event *e)
{
    switch (e->type) {
    case SDL_EVENT_FINGER_DOWN: {
        /* SDL sends the emulated mouse press before the finger event. A lost finger-up (a view drawn
         * over the game took the rest of the touch) left the count high: then pinch and two-finger tap
         * stopped working. When SDL sees only this finger, start the count over. */
        int n = 0;
        SDL_Finger **fl = SDL_GetTouchFingers(e->tfinger.touchID, &n);
        if (fl) SDL_free(fl);
        if (n == 1 && (g_fingers || g_two)) {
            w64_log("[touch] finger count resync (%d stale)", g_fingers);
            if (g_three) {                                      /* never leave the tactical view stuck on */
                SDL_Event m;
                memset(&m, 0, sizeof m);
                m.type = SDL_EVENT_MOUSE_BUTTON_UP;
                m.button.timestamp = SDL_GetTicksNS();
                m.button.windowID = e->tfinger.windowID;
                m.button.which = 1;
                m.button.button = SDL_BUTTON_MIDDLE;
                q_push(&m);
            }
            g_fingers = 0; g_two = 0; g_gest = 0; g_three = 0;
            memset(g_f, 0, sizeof g_f);
            if (g_panned) { void w64_vpad_stick(float, float); w64_vpad_stick(0, 0); g_panned = 0; }
        }
        g_fingers++;
        finger_set(e, 1);
        if (g_two && g_fingers == 3 && !g_gest && !g_three) {
            /* three fingers down: the game's tactical view (middle button) while they stay down */
            g_three = 1;
            SDL_Event m;
            memset(&m, 0, sizeof m);
            m.type = SDL_EVENT_MOUSE_BUTTON_DOWN;
            m.button.timestamp = SDL_GetTicksNS();
            m.button.windowID = e->tfinger.windowID;
            m.button.which = 1;
            m.button.button = SDL_BUTTON_MIDDLE;
            m.button.down = true;
            m.button.clicks = 1;
            m.button.x = g_rx; m.button.y = g_ry;
            q_push(&m);
            w64_log("[touch] three fingers -> tactical view (middle button held)");
        }
        if (g_fingers == 2 && g_has_pending) {
            /* two fingers: a right click if they lift without moving, otherwise pinch / pan */
            g_has_pending = 0; g_swallow_left_up = 1; g_lock = 0;
            g_two = 1; g_gest = 0; g_rx = g_down_x; g_ry = g_down_y;
            two_measure(e->tfinger.windowID, &g_d0, &g_mx0, &g_my0);
            g_dlast = g_d0;
        }
        return 1;
    }
    case SDL_EVENT_FINGER_MOTION:
        finger_set(e, 1);
        if (g_two && g_fingers >= 2) two_motion(e->tfinger.windowID);
        return 1;
    case SDL_EVENT_FINGER_UP:
    case SDL_EVENT_FINGER_CANCELED:
        if (g_fingers > 0) g_fingers--;
        finger_set(e, 0);
        if (g_two && g_fingers == 0) {
            if (g_three) {                                      /* tactical view off */
                SDL_Event m;
                memset(&m, 0, sizeof m);
                m.type = SDL_EVENT_MOUSE_BUTTON_UP;
                m.button.timestamp = SDL_GetTicksNS();
                m.button.windowID = e->tfinger.windowID;
                m.button.which = 1;
                m.button.button = SDL_BUTTON_MIDDLE;
                m.button.x = g_rx; m.button.y = g_ry;
                q_push(&m);
            } else if (!g_gest) {
                SDL_Event r;
                memset(&r, 0, sizeof r);
                r.type = SDL_EVENT_MOUSE_BUTTON_DOWN;
                r.button.timestamp = SDL_GetTicksNS();
                r.button.windowID = e->tfinger.windowID;
                r.button.which = 1;
                r.button.button = SDL_BUTTON_RIGHT;
                r.button.down = true;
                r.button.clicks = 1;
                r.button.x = g_rx; r.button.y = g_ry;
                uint64_t now = SDL_GetTicksNS();
                q_motion_at(g_rx, g_ry, r.button.windowID, now);
                q_push_at(&r, now);
                r.type = SDL_EVENT_MOUSE_BUTTON_UP; r.button.down = false;
                q_push_at(&r, now + PRESS_NS);
                w64_log("[touch] two-finger tap -> right click at %.0f,%.0f", g_rx, g_ry);
            } else if (g_panned) {
                void w64_vpad_stick(float, float);
                w64_vpad_stick(0, 0);
            }
            g_two = 0; g_gest = 0; g_panned = 0; g_three = 0;
        }
        return 1;
    case SDL_EVENT_MOUSE_BUTTON_DOWN:
        if (e->button.which == SDL_TOUCH_MOUSEID && e->button.button == SDL_BUTTON_LEFT) {
            if (g_two) return 0;
            touch_cfg(e);
            /* a new press means the previous finger is up: a release still waiting to be swallowed
             * (its up event was lost) would eat this tap's release and leave the button held */
            g_swallow_left_up = 0; g_armed = 0;
            uint64_t now = SDL_GetTicksNS();
            g_down_x = e->button.x; g_down_y = e->button.y;
            g_snapped = 0;
            if (g_snap_px > 0 && g_tap_ns && now - g_tap_ns < (uint64_t)g_snap_ms * 1000000ull &&
                dist2(e->button.x, e->button.y, g_tap_x, g_tap_y) <= g_snap_px * g_snap_px) {
                e->button.x = g_tap_x; e->button.y = g_tap_y; g_snapped = 1;
            }
            if (g_arm_right) { g_arm_right = 0; g_armed = 1; e->button.button = SDL_BUTTON_RIGHT; w64_log("[touch] armed: this tap is a right click"); }
            g_pending = *e; g_has_pending = 1; g_pending_ns = now; g_lock = 1;
            return 0;
        }
        return 1;
    case SDL_EVENT_MOUSE_BUTTON_UP:
        if (e->button.which == SDL_TOUCH_MOUSEID && e->button.button == SDL_BUTTON_LEFT) {
            if (g_swallow_left_up) { g_swallow_left_up = 0; g_lock = 0; return 0; }
            if (g_armed) { e->button.button = SDL_BUTTON_RIGHT; g_armed = 0; }
            uint64_t now = SDL_GetTicksNS();
            if (g_lock) {
                /* a tap (finger never left the dead zone): release where the press was */
                e->button.x = g_pending.button.x; e->button.y = g_pending.button.y;
                g_tap_x = e->button.x; g_tap_y = e->button.y; g_tap_ns = now;
                g_lock = 0;
            }
            if (g_has_pending) {
                uint64_t at = g_last_motion_ns + HOVER_NS > now ? g_last_motion_ns + HOVER_NS : now;
                release_pending(at);
                q_push_at(e, at + PRESS_NS);
                return 0;
            }
            if (g_qn) { q_push_at(e, g_q_last_at + PRESS_NS); return 0; }   /* press still queued */
        }
        return 1;
    case SDL_EVENT_MOUSE_MOTION:
        if (e->motion.which == SDL_TOUCH_MOUSEID) {
            if (g_two) return 0;
            g_last_motion_ns = SDL_GetTicksNS();
            if (g_lock) {
                if (g_slop < 0) touch_cfg(e);
                /* finger still inside the dead zone around the touch-down point: jitter, dropped */
                if (dist2(e->motion.x, e->motion.y, g_down_x, g_down_y) <= g_slop * g_slop) return 0;
                g_lock = 0;                     /* left it: a drag from here on */
                if (g_has_pending) {
                    /* the press goes out now at the touch-down point (never snapped: a drag
                     * starts where the finger landed), the first drag motion one frame later */
                    uint64_t now = SDL_GetTicksNS();
                    g_pending.button.x = g_down_x; g_pending.button.y = g_down_y; g_snapped = 0;
                    release_pending(now);
                    q_push_at(e, now + 4000000ull);
                    return 0;
                }
            }
        }
        if (g_qn) { q_push(e); return 0; }      /* keep motion behind queued presses */
        return 1;
    case SDL_EVENT_KEY_DOWN:
    case SDL_EVENT_KEY_UP:
        if (e->key.key == SDLK_AC_BACK) { e->key.key = SDLK_ESCAPE; e->key.scancode = SDL_SCANCODE_ESCAPE; }
        return 1;
    }
    return 1;
}


/* ------------------------------------------------------------------ controller sticks */
/* The game moves its cursor with the left stick and the camera with the right one, at a fixed
 * speed. Launcher options scale what it reads (W64_STICK_SENS / W64_CAM_SENS in percent, 100 =
 * unchanged; above 100 the top speed is reached with less deflection) and add a dead zone
 * (W64_STICK_DEADZONE, percent of the travel) against drifting sticks. Triggers are untouched. */
static int g_sens[2] = { -1, -1 }, g_dead = -1;
static Sint16 stick_axis(int axis, Sint16 v)
{
    if (g_dead < 0) {
        const char *e;
        g_sens[0] = (e = getenv("W64_STICK_SENS")) ? atoi(e) : 100;
        g_sens[1] = (e = getenv("W64_CAM_SENS")) ? atoi(e) : 100;
        g_dead = (e = getenv("W64_STICK_DEADZONE")) ? atoi(e) : 0;
        if (g_dead < 0 || g_dead > 60) g_dead = 0;
        if (g_sens[0] != 100 || g_sens[1] != 100 || g_dead) w64_log("[pad] stick sensitivity %d %%, camera %d %%, dead zone %d %%", g_sens[0], g_sens[1], g_dead);
    }
    if (axis < 0 || axis > 3) return v;
    int s = g_sens[axis >= 2];
    if (s == 100 && !g_dead) return v;
    float n = v / 32767.0f, a = n < 0 ? -n : n, dz = g_dead / 100.0f;
    if (a <= dz) return 0;
    a = (a - dz) / (1.0f - dz) * (float)s / 100.0f;
    if (a > 1.0f) a = 1.0f;
    return (Sint16)((n < 0 ? -a : a) * 32767.0f);
}
/* Rumble: the game shakes the controller (hits, explosions). Handhelds and phones have the motor in
 * the device, not in the built-in controller, so the request is also sent to the device vibrator
 * (W64_RUMBLE=0 turns it off; the app scales it by its own live option). */
void w64_device_rumble(int amp, int ms) __attribute__((weak));
void w64_device_rumble(int amp, int ms) { (void)amp; (void)ms; }
static void rumble_device(unsigned lo, unsigned hi, unsigned ms)
{
    static int lvl = -1;
    if (lvl < 0) { const char *e = getenv("W64_RUMBLE"); lvl = e ? atoi(e) : 1; }
    static int k;
    if (k++ < 10) w64_log("[sdl] rumble %u/%u %u ms (device level %d)", lo, hi, ms, lvl);
    if (lvl <= 0 || ms == 0) return;
    unsigned m = lo > hi ? lo : hi;
    int amp = (int)(m * 255u / 65535u);
    if (amp < 4) return;
    w64_device_rumble(amp, ms > 1500 ? 1500 : (int)ms);
}
static void SDL_RumbleGamepad_(CPU *c)
{
    bool r = SDL_RumbleGamepad((SDL_Gamepad *)(uintptr_t)A(0), (Uint16)A(1), (Uint16)A(2), (Uint32)A(3));
    rumble_device((Uint16)A(1), (Uint16)A(2), (Uint32)A(3));
    RET(1);
    (void)r;
}
static void SDL_RumbleJoystick_(CPU *c)
{
    bool r = SDL_RumbleJoystick((SDL_Joystick *)(uintptr_t)A(0), (Uint16)A(1), (Uint16)A(2), (Uint32)A(3));
    rumble_device((Uint16)A(1), (Uint16)A(2), (Uint32)A(3));
    RET(1);
    (void)r;
}
static void SDL_GetGamepadAxis_(CPU *c)
{
    Sint16 r = SDL_GetGamepadAxis((SDL_Gamepad *)(uintptr_t)A(0), (SDL_GamepadAxis)A(1));
    RET((uint64_t)(int64_t)stick_axis((int)AI(1), r));
}
static void SDL_GetJoystickAxis_(CPU *c)
{
    Sint16 r = SDL_GetJoystickAxis((SDL_Joystick *)(uintptr_t)A(0), (int)A(1));
    RET((uint64_t)(int64_t)stick_axis((int)AI(1), r));
}


/* ------------------------------------------------------------------ touch camera (virtual pad) */
/* The game moves the battle/map camera only with a controller's right stick. Dragging with two
 * fingers feeds a virtual gamepad that has nothing but that stick (attached on first use). */
static SDL_Joystick *g_vpad;
void w64_vpad_stick(float x, float y)
{
    if (!g_vpad) {
        static int tried;
        if (tried++) return;
        SDL_VirtualJoystickDesc d;
        SDL_INIT_INTERFACE(&d);
        d.type = SDL_JOYSTICK_TYPE_GAMEPAD;
        d.naxes = 2;
        d.axis_mask = (1u << SDL_GAMEPAD_AXIS_RIGHTX) | (1u << SDL_GAMEPAD_AXIS_RIGHTY);
        d.name = "Mewgatitos touch camera";
        SDL_InitSubSystem(SDL_INIT_GAMEPAD);
        SDL_JoystickID id = SDL_AttachVirtualJoystick(&d);
        if (id) g_vpad = SDL_OpenJoystick(id);
        w64_log("[touch] virtual camera stick %s", g_vpad ? "attached" : SDL_GetError());
        if (!g_vpad) return;
    }
    if (x < -1) x = -1; if (x > 1) x = 1; if (y < -1) y = -1; if (y > 1) y = 1;
    SDL_SetJoystickVirtualAxis(g_vpad, 0, (Sint16)(x * 32767.0f));
    SDL_SetJoystickVirtualAxis(g_vpad, 1, (Sint16)(y * 32767.0f));
}

static uint64_t g_polls, g_events;
uint64_t w64_frame_count(void);

/* With touch, SDL's own mouse state runs ahead of the events the game has received (presses
 * are held back and reordered above). The game also polls SDL_GetMouseState, so it gets the
 * position and buttons of the mouse events it was actually given. */
static int g_mtrack;
static SDL_MouseButtonFlags g_mbtn;
static void track_mouse(const SDL_Event *e)
{
    switch (e->type) {
    case SDL_EVENT_MOUSE_MOTION: g_mx = e->motion.x; g_my = e->motion.y; g_mtrack = 1; break;
    case SDL_EVENT_MOUSE_BUTTON_DOWN: g_mx = e->button.x; g_my = e->button.y; g_mbtn |= SDL_BUTTON_MASK(e->button.button); g_mtrack = 1; break;
    case SDL_EVENT_MOUSE_BUTTON_UP: g_mx = e->button.x; g_my = e->button.y; g_mbtn &= ~SDL_BUTTON_MASK(e->button.button); g_mtrack = 1; break;
    }
}
static void SDL_GetMouseState_(CPU *c)
{
    float *x = AP(0), *y = AP(1);
    if (!g_touch || !g_mtrack) RET(SDL_GetMouseState(x, y));
    if (x) *x = g_mx;
    if (y) *y = g_my;
    RET(g_mbtn);
}
static void SDL_PollEvent_(CPU *c)
{
    SDL_Event *e = AP(0), tmp;
    if (!e) e = &tmp;
    if (g_touch < 0) {
#ifdef __ANDROID__
        g_touch = 1;
#else
        g_touch = getenv("W64_TOUCH") != NULL;
#endif
    }
    bool r = false;
    uint64_t held = g_has_pending ? SDL_GetTicksNS() - g_pending_ns : 0;
    if (q_pop(e)) r = true;
    else if (g_has_pending && g_long_ms > 0 && held > (uint64_t)g_long_ms * 1000000ull) {
        /* held still: right click at the touch-down point, the finger's release is swallowed */
        SDL_Event rc = g_pending;
        rc.button.button = SDL_BUTTON_RIGHT; rc.button.x = g_down_x; rc.button.y = g_down_y;
        g_has_pending = 0; g_lock = 0; g_swallow_left_up = 1;
        uint64_t now = SDL_GetTicksNS();
        q_motion_at(g_down_x, g_down_y, rc.button.windowID, now);
        q_push_at(&rc, now);
        rc.type = SDL_EVENT_MOUSE_BUTTON_UP; rc.button.down = false;
        q_push_at(&rc, now + PRESS_NS);
        w64_log("[touch] long press -> right click at %.0f,%.0f", g_down_x, g_down_y);
        r = q_pop(e);
    } else if (g_has_pending && g_long_ms <= 0 && held > (uint64_t)TAP_MS * 1000000ull) {
        release_pending(SDL_GetTicksNS());                /* finger held: a press (drag) after TAP_MS */
        r = q_pop(e);
    } else {
        while (SDL_PollEvent(e)) {
            if (!g_touch || touch_filter(e)) { r = true; break; }
            if (q_pop(e)) { r = true; break; }
        }
    }
    g_polls++;
    if (r) {
        g_events++;
        if ((e->type >= SDL_EVENT_KEY_DOWN && e->type <= SDL_EVENT_KEY_UP) || (e->type >= SDL_EVENT_MOUSE_MOTION && e->type <= SDL_EVENT_MOUSE_WHEEL) ||
            (e->type >= SDL_EVENT_JOYSTICK_AXIS_MOTION && e->type <= SDL_EVENT_GAMEPAD_BUTTON_UP) || (e->type >= SDL_EVENT_FINGER_DOWN && e->type <= SDL_EVENT_FINGER_CANCELED))
            g_input_ns = w64_now_ns();
        if (e->type == SDL_EVENT_GAMEPAD_AXIS_MOTION) e->gaxis.value = stick_axis(e->gaxis.axis, e->gaxis.value);
        else if (e->type == SDL_EVENT_JOYSTICK_AXIS_MOTION) e->jaxis.value = stick_axis(e->jaxis.axis, e->jaxis.value);
        if (g_touch) track_mouse(e);
        if (w64_trace) w64_log("[ev] type %#x", e->type);
        if (e->type >= SDL_EVENT_TERMINATING && e->type <= SDL_EVENT_DID_ENTER_FOREGROUND) w64_log("[ev] app lifecycle event %#x", e->type);
        if (e->type == SDL_EVENT_MOUSE_BUTTON_DOWN && e->button.button == SDL_BUTTON_RIGHT) w64_log("[ev] right button down at %.0f,%.0f", e->button.x, e->button.y);
        static int evlog = -1;
        if (evlog < 0) evlog = getenv("W64_EVLOG") != NULL;
        if (evlog && (e->type == SDL_EVENT_MOUSE_MOTION || e->type == SDL_EVENT_MOUSE_BUTTON_DOWN || e->type == SDL_EVENT_MOUSE_BUTTON_UP))
            w64_log("[evlog] frame %llu t %.3f type %#x %.0f,%.0f btn %d",
                    (unsigned long long)w64_frame_count(), SDL_GetTicksNS() / 1e9, e->type,
                    e->type == SDL_EVENT_MOUSE_MOTION ? e->motion.x : e->button.x,
                    e->type == SDL_EVENT_MOUSE_MOTION ? e->motion.y : e->button.y,
                    e->type == SDL_EVENT_MOUSE_MOTION ? 0 : e->button.button);
        if (e->type == SDL_EVENT_KEY_DOWN && e->key.key == SDLK_ESCAPE) w64_log("[ev] escape key");
    }
    if (g_polls == 1) w64_log("[ev] first SDL_PollEvent (touch mapping %s)", g_touch ? "on" : "off");
    RET(r);
}

/* ------------------------------------------------------------------ time */
/* Windows-shaped performance counter (10 MHz, small values): host counters in
 * nanoseconds since boot overflow `counter * 1000000 / freq` style code. */
uint64_t w64_qpc(void);
static void SDL_GetPerformanceCounter_(CPU *c) { RET(w64_qpc()); }
uint64_t w64_paused_ns(void);
static void SDL_GetTicks_(CPU *c) { RET((SDL_GetTicksNS() - w64_paused_ns()) / 1000000ull); }
static void SDL_GetTicksNS_(CPU *c) { RET(SDL_GetTicksNS() - w64_paused_ns()); }
static void SDL_GetPerformanceFrequency_(CPU *c) { RET(10000000ull); }

/* ------------------------------------------------------------------ CPU / platform */
static void ret_true(CPU *c) { RET(1); }
static void ret_false(CPU *c) { RET(0); }
static void SDL_GetPlatform_(CPU *c) { RET((uintptr_t)"Windows"); }
static void SDL_GetCPUCacheLineSize_(CPU *c) { RET(64); }
static void SDL_GetSIMDAlignment_(CPU *c) { RET(16); }

/* ------------------------------------------------------------------ GL */
int w64_gles;
static void SDL_GL_SetAttribute_(CPU *c)
{
    SDL_GLAttr a = (SDL_GLAttr)A(0);
    int v = AI(1);
    if (w64_gles) {
        if (a == SDL_GL_CONTEXT_PROFILE_MASK) v = SDL_GL_CONTEXT_PROFILE_ES;
        else if (a == SDL_GL_CONTEXT_MAJOR_VERSION) v = 3;
        else if (a == SDL_GL_CONTEXT_MINOR_VERSION) v = 2;
        else if (a == SDL_GL_CONTEXT_FLAGS) v &= ~SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG;
    }
    w64_log("[sdl] GL_SetAttribute(%d, %d -> %d)", (int)a, AI(1), v);
    RET(SDL_GL_SetAttribute(a, v));
}
static void SDL_GL_CreateContext_(CPU *c)
{
    SDL_Window *w = AP(0);
    SDL_GLContext ctx = SDL_GL_CreateContext(w);
    if (!ctx && w64_gles) {
        SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 0);
        ctx = SDL_GL_CreateContext(w);
    }
    w64_log("[sdl] GL_CreateContext -> %p %s", (void *)ctx, ctx ? "" : SDL_GetError());
    if (ctx) w64_gl_on_context();
    RET((uintptr_t)ctx);
}
static void SDL_GL_MakeCurrent_(CPU *c)
{
    bool r = SDL_GL_MakeCurrent(AP(0), (SDL_GLContext)AP(1));
    if (r && A(1)) w64_gl_on_context();
    RET(r);
}
static void SDL_GL_GetProcAddress_(CPU *c) { RET(w64_gl_proc(AS(0))); }
static void SDL_EGL_GetProcAddress_(CPU *c) { RET(w64_gl_proc(AS(0))); }

/* ------------------------------------------------------------------ message boxes */
static void SDL_ShowSimpleMessageBox_(CPU *c)
{
    w64_log("[msgbox] %s: %s", A(1) ? AS(1) : "", A(2) ? AS(2) : "");
    RET(1);
}
static void SDL_ShowMessageBox_(CPU *c)
{
    const SDL_MessageBoxData *d = AP(0);
    int id = 0;
    w64_log("[msgbox] %s: %s", d->title ? d->title : "", d->message ? d->message : "");
    for (int i = 0; i < d->numbuttons; i++) {
        w64_log("[msgbox]   button %d '%s'%s", d->buttons[i].buttonID, d->buttons[i].text,
                (d->buttons[i].flags & SDL_MESSAGEBOX_BUTTON_RETURNKEY_DEFAULT) ? " (default)" : "");
        if (i == 0 || (d->buttons[i].flags & SDL_MESSAGEBOX_BUTTON_RETURNKEY_DEFAULT)) id = d->buttons[i].buttonID;
    }
    if (A(1)) wr32(A(1), (uint32_t)id);
    RET(1);
}

/* ------------------------------------------------------------------ varargs / va_list */
static void SDL_LogMessageV_(CPU *c)
{
    char buf[4096];
    w64_va v = { NULL, 0, A(3) };
    w64_vformat(buf, sizeof buf, AS(2), &v);
    w64_log("[sdl-log %d/%d] %s", AI(0), AI(1), buf);
    RETV();
}
static void SDL_LogMessage_(CPU *c)
{
    char buf[4096];
    w64_va v = { c, 3, 0 };
    w64_vformat(buf, sizeof buf, AS(2), &v);
    w64_log("[sdl-log %d/%d] %s", AI(0), AI(1), buf);
    RETV();
}
static void SDL_Log_(CPU *c)
{
    char buf[4096];
    w64_va v = { c, 1, 0 };
    w64_vformat(buf, sizeof buf, AS(0), &v);
    w64_log("[sdl-log] %s", buf);
    RETV();
}
static void SDL_vsnprintf_(CPU *c)
{
    w64_va v = { NULL, 0, A(3) };
    RET((uint32_t)w64_vformat((char *)AP(0), (size_t)A(1), AS(2), &v));
}
static void SDL_snprintf_(CPU *c)
{
    w64_va v = { c, 3, 0 };
    RET((uint32_t)w64_vformat((char *)AP(0), (size_t)A(1), AS(2), &v));
}
static void SDL_vasprintf_(CPU *c)
{
    w64_va v = { NULL, 0, A(2) }, v2 = v;
    int n = w64_vformat(NULL, 0, AS(1), &v);
    char *s = SDL_malloc((size_t)n + 1);
    w64_vformat(s, (size_t)n + 1, AS(1), &v2);
    wr64(A(0), (uint64_t)(uintptr_t)s);
    RET((uint32_t)n);
}
static void SDL_asprintf_(CPU *c)
{
    w64_va v = { c, 2, 0 }, v2 = v;
    int n = w64_vformat(NULL, 0, AS(1), &v);
    char *s = SDL_malloc((size_t)n + 1);
    w64_vformat(s, (size_t)n + 1, AS(1), &v2);
    wr64(A(0), (uint64_t)(uintptr_t)s);
    RET((uint32_t)n);
}
static void SDL_SetError_(CPU *c)
{
    char buf[1024];
    w64_va v = { c, 1, 0 };
    w64_vformat(buf, sizeof buf, AS(0), &v);
    SDL_SetError("%s", buf);
    RET(0);
}
static void SDL_SetErrorV_(CPU *c)
{
    char buf[1024];
    w64_va v = { NULL, 0, A(1) };
    w64_vformat(buf, sizeof buf, AS(0), &v);
    SDL_SetError("%s", buf);
    RET(0);
}

/* ------------------------------------------------------------------ long (32-bit on Win64) */
static void SDL_strtol_(CPU *c)
{
    long long v = SDL_strtoll(AS(0), (char **)AP(1), AI(2));
    if (v > 0x7FFFFFFFLL) v = 0x7FFFFFFFLL;
    if (v < -0x80000000LL) v = -0x80000000LL;
    RET((uint32_t)(int32_t)v);
}
static void SDL_strtoul_(CPU *c)
{
    unsigned long long v = SDL_strtoull(AS(0), (char **)AP(1), AI(2));
    if (v > 0xFFFFFFFFull) v = 0xFFFFFFFFull;
    RET((uint32_t)v);
}
static void SDL_ltoa_(CPU *c) { RET((uintptr_t)SDL_lltoa((long long)AI(0), (char *)AP(1), AI(2))); }
static void SDL_ultoa_(CPU *c) { RET((uintptr_t)SDL_ulltoa((unsigned long long)AU(0), (char *)AP(1), AI(2))); }

/* ------------------------------------------------------------------ wchar_t (16-bit on Win64) */
static size_t w_len(const uint16_t *s) { return w16len(s); }
static void SDL_wcslen_(CPU *c) { RET(w_len(AW(0))); }
static void SDL_wcsnlen_(CPU *c) { const uint16_t *s = AW(0); size_t m = (size_t)A(1), n = 0; while (n < m && s[n]) n++; RET(n); }
static void SDL_wcslcpy_(CPU *c)
{
    uint16_t *d = AP(0); const uint16_t *s = AW(1); size_t m = (size_t)A(2), n = w_len(s);
    if (m) { size_t k = n < m - 1 ? n : m - 1; memcpy(d, s, k * 2); d[k] = 0; }
    RET(n);
}
static void SDL_wcslcat_(CPU *c)
{
    uint16_t *d = AP(0); const uint16_t *s = AW(1); size_t m = (size_t)A(2), dl = w_len(d), sl = w_len(s);
    if (dl < m) { size_t k = sl < m - dl - 1 ? sl : m - dl - 1; memcpy(d + dl, s, k * 2); d[dl + k] = 0; }
    RET(dl + sl);
}
static void SDL_wcsdup_(CPU *c) { const uint16_t *s = AW(0); size_t n = w_len(s); uint16_t *d = SDL_malloc((n + 1) * 2); memcpy(d, s, (n + 1) * 2); RET((uintptr_t)d); }
static int w_cmp(const uint16_t *a, const uint16_t *b, size_t m, int ci)
{
    for (size_t i = 0; i < m; i++) {
        uint16_t x = a[i], y = b[i];
        if (ci) { if (x >= 'A' && x <= 'Z') x += 32; if (y >= 'A' && y <= 'Z') y += 32; }
        if (x != y) return x < y ? -1 : 1;
        if (!x) return 0;
    }
    return 0;
}
static void SDL_wcscmp_(CPU *c) { RET((uint32_t)w_cmp(AW(0), AW(1), (size_t)-1, 0)); }
static void SDL_wcsncmp_(CPU *c) { RET((uint32_t)w_cmp(AW(0), AW(1), (size_t)A(2), 0)); }
static void SDL_wcscasecmp_(CPU *c) { RET((uint32_t)w_cmp(AW(0), AW(1), (size_t)-1, 1)); }
static void SDL_wcsncasecmp_(CPU *c) { RET((uint32_t)w_cmp(AW(0), AW(1), (size_t)A(2), 1)); }
static void SDL_wcsstr_(CPU *c)
{
    const uint16_t *h = AW(0), *nd = AW(1);
    size_t nl = w_len(nd);
    for (; *h; h++) if (!w_cmp(h, nd, nl, 0)) RET((uintptr_t)h);
    RET(nl ? 0 : A(0));
}

/* ------------------------------------------------------------------ qsort / bsearch with guest comparators */
static __thread uint64_t t_cmp_fn, t_cmp_ud;
static __thread int t_cmp_r;
static int SDLCALL cmp_tramp(const void *a, const void *b)
{
    return (int)(int32_t)w64_call(w64_cpu(), t_cmp_fn, 2, (uint64_t)(uintptr_t)a, (uint64_t)(uintptr_t)b);
}
static int SDLCALL cmp_tramp_r(void *ud, const void *a, const void *b)
{
    (void)ud;
    return (int)(int32_t)w64_call(w64_cpu(), t_cmp_fn, 3, t_cmp_ud, (uint64_t)(uintptr_t)a, (uint64_t)(uintptr_t)b);
}
static void SDL_qsort_(CPU *c)
{
    uint64_t sv = t_cmp_fn; t_cmp_fn = A(3);
    SDL_qsort(AP(0), (size_t)A(1), (size_t)A(2), cmp_tramp);
    t_cmp_fn = sv;
    RETV();
}
static void SDL_qsort_r_(CPU *c)
{
    uint64_t sv = t_cmp_fn, su = t_cmp_ud; t_cmp_fn = A(3); t_cmp_ud = A(4);
    SDL_qsort_r(AP(0), (size_t)A(1), (size_t)A(2), cmp_tramp_r, NULL);
    t_cmp_fn = sv; t_cmp_ud = su;
    RETV();
}
static void SDL_bsearch_(CPU *c)
{
    uint64_t sv = t_cmp_fn; t_cmp_fn = A(4);
    void *r = SDL_bsearch(AP(0), AP(1), (size_t)A(2), (size_t)A(3), cmp_tramp);
    t_cmp_fn = sv;
    RET((uintptr_t)r);
}

static const w64_export_t sdl_exports[] = {
    { "w64sdl.dll", "SDL_DYNAPI_entry", SDL_DYNAPI_entry_ },
    { "w64sdl.dll", "SDL_RunApp", SDL_RunApp_ },
    { "w64sdl.dll", "SDL_OpenAudioDeviceStream", SDL_OpenAudioDeviceStream_ },
    { "w64sdl.dll", "SDL_PutAudioStreamData", SDL_PutAudioStreamData_ },
    { "w64sdl.dll", "SDL_LoadObject", SDL_LoadObject_ },
    { "w64sdl.dll", "SDL_LoadFunction", SDL_LoadFunction_ },
    { "w64sdl.dll", "SDL_UnloadObject", SDL_UnloadObject_ },
    { "w64sdl.dll", "SDL_GetBasePath", SDL_GetBasePath_ },
    { "w64sdl.dll", "SDL_GetPrefPath", SDL_GetPrefPath_ },
    { "w64sdl.dll", "SDL_IOFromFile", SDL_IOFromFile_ },
    { "w64sdl.dll", "SDL_GetPlatform", SDL_GetPlatform_ },
    { "w64sdl.dll", "SDL_PollEvent", SDL_PollEvent_ },
    { "w64sdl.dll", "SDL_GetMouseState", SDL_GetMouseState_ },
    { "w64sdl.dll", "SDL_CreateWindow", SDL_CreateWindow_ },
    { "w64sdl.dll", "SDL_SetWindowFullscreen", SDL_SetWindowFullscreen_ },
    { "w64sdl.dll", "SDL_GetCurrentDisplayMode", SDL_GetCurrentDisplayMode_ },
    { "w64sdl.dll", "SDL_GetDesktopDisplayMode", SDL_GetDesktopDisplayMode_ },
    { "w64sdl.dll", "SDL_GetPerformanceCounter", SDL_GetPerformanceCounter_ },
    { "w64sdl.dll", "SDL_GetTicks", SDL_GetTicks_ },
    { "w64sdl.dll", "SDL_GetTicksNS", SDL_GetTicksNS_ },
    { "w64sdl.dll", "SDL_GetPerformanceFrequency", SDL_GetPerformanceFrequency_ },
    { "w64sdl.dll", "SDL_HasMMX", ret_true },
    { "w64sdl.dll", "SDL_HasSSE", ret_true },
    { "w64sdl.dll", "SDL_HasSSE2", ret_true },
    { "w64sdl.dll", "SDL_HasSSE3", ret_false },
    { "w64sdl.dll", "SDL_HasSSE41", ret_false },
    { "w64sdl.dll", "SDL_HasSSE42", ret_false },
    { "w64sdl.dll", "SDL_HasAVX", ret_false },
    { "w64sdl.dll", "SDL_HasAVX2", ret_false },
    { "w64sdl.dll", "SDL_HasAVX512F", ret_false },
    { "w64sdl.dll", "SDL_HasAltiVec", ret_false },
    { "w64sdl.dll", "SDL_HasARMSIMD", ret_false },
    { "w64sdl.dll", "SDL_HasNEON", ret_false },
    { "w64sdl.dll", "SDL_HasLSX", ret_false },
    { "w64sdl.dll", "SDL_HasLASX", ret_false },
    { "w64sdl.dll", "SDL_GetCPUCacheLineSize", SDL_GetCPUCacheLineSize_ },
    { "w64sdl.dll", "SDL_GetSIMDAlignment", SDL_GetSIMDAlignment_ },
    { "w64sdl.dll", "SDL_GL_SetAttribute", SDL_GL_SetAttribute_ },
    { "w64sdl.dll", "SDL_GetGamepadAxis", SDL_GetGamepadAxis_ },
    { "w64sdl.dll", "SDL_RumbleGamepad", SDL_RumbleGamepad_ },
    { "w64sdl.dll", "SDL_RumbleJoystick", SDL_RumbleJoystick_ },
    { "w64sdl.dll", "SDL_GetJoystickAxis", SDL_GetJoystickAxis_ },
    { "w64sdl.dll", "SDL_GL_CreateContext", SDL_GL_CreateContext_ },
    { "w64sdl.dll", "SDL_GL_MakeCurrent", SDL_GL_MakeCurrent_ },
    { "w64sdl.dll", "SDL_GL_GetProcAddress", SDL_GL_GetProcAddress_ },
    { "w64sdl.dll", "SDL_EGL_GetProcAddress", SDL_EGL_GetProcAddress_ },
    { "w64sdl.dll", "SDL_ShowSimpleMessageBox", SDL_ShowSimpleMessageBox_ },
    { "w64sdl.dll", "SDL_ShowMessageBox", SDL_ShowMessageBox_ },
    { "w64sdl.dll", "SDL_LogMessageV", SDL_LogMessageV_ },
    { "w64sdl.dll", "SDL_LogMessage", SDL_LogMessage_ },
    { "w64sdl.dll", "SDL_Log", SDL_Log_ },
    { "w64sdl.dll", "SDL_vsnprintf", SDL_vsnprintf_ },
    { "w64sdl.dll", "SDL_snprintf", SDL_snprintf_ },
    { "w64sdl.dll", "SDL_vasprintf", SDL_vasprintf_ },
    { "w64sdl.dll", "SDL_asprintf", SDL_asprintf_ },
    { "w64sdl.dll", "SDL_SetError", SDL_SetError_ },
    { "w64sdl.dll", "SDL_SetErrorV", SDL_SetErrorV_ },
    { "w64sdl.dll", "SDL_strtol", SDL_strtol_ },
    { "w64sdl.dll", "SDL_strtoul", SDL_strtoul_ },
    { "w64sdl.dll", "SDL_ltoa", SDL_ltoa_ },
    { "w64sdl.dll", "SDL_ultoa", SDL_ultoa_ },
    { "w64sdl.dll", "SDL_wcslen", SDL_wcslen_ },
    { "w64sdl.dll", "SDL_wcsnlen", SDL_wcsnlen_ },
    { "w64sdl.dll", "SDL_wcslcpy", SDL_wcslcpy_ },
    { "w64sdl.dll", "SDL_wcslcat", SDL_wcslcat_ },
    { "w64sdl.dll", "SDL_wcsdup", SDL_wcsdup_ },
    { "w64sdl.dll", "SDL_wcscmp", SDL_wcscmp_ },
    { "w64sdl.dll", "SDL_wcsncmp", SDL_wcsncmp_ },
    { "w64sdl.dll", "SDL_wcscasecmp", SDL_wcscasecmp_ },
    { "w64sdl.dll", "SDL_wcsncasecmp", SDL_wcsncasecmp_ },
    { "w64sdl.dll", "SDL_wcsstr", SDL_wcsstr_ },
    { "w64sdl.dll", "SDL_qsort", SDL_qsort_ },
    { "w64sdl.dll", "SDL_qsort_r", SDL_qsort_r_ },
    { "w64sdl.dll", "SDL_bsearch", SDL_bsearch_ },
    { 0 }
};

__attribute__((constructor)) static void sdl_bridge_init(void) { w64_register(sdl_exports); }
