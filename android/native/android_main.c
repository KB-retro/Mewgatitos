/*
 * android_main.c - SDL3 entry on Android. SDLActivity calls SDL_main on its SDLThread with
 * the arguments MewActivity.getArguments() returns: <game dir> <user dir>.
 *
 * Debug switches come from the system property debug.mew.env ("W64_TRACE=1;W64_GLCHECK=1").
 */
#define _GNU_SOURCE
#include "w64.h"
#include <SDL3/SDL.h>
#include <android/log.h>
#include <pthread.h>
#include <sched.h>
#include <errno.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <unistd.h>

extern int w64_gles, w64_glcheck;

void w64_shutdown(int code)
{
    w64_log("[android] exit %d", code);
    _exit(code);
}

static void env_from_property(void)
{
    char v[PROP_VALUE_MAX] = "";
    __system_property_get("debug.mew.env", v);
    if (!v[0]) return;
    char *save = NULL;
    for (char *t = strtok_r(v, ";", &save); t; t = strtok_r(NULL, ";", &save)) {
        char *eq = strchr(t, '=');
        if (!eq) continue;
        *eq = 0;
        setenv(t, eq + 1, 1);
        __android_log_print(ANDROID_LOG_INFO, "mew", "env %s=%s", t, eq + 1);
    }
}

/* W64_BIGCORES=1 (launcher option "núcleos de alto rendimiento"): keep the game thread - and
 * the worker threads it starts, which inherit the mask - on the fastest CPU cluster(s). The lifted
 * game logic is single-thread bound; on big.LITTLE SoCs (e.g. Dimensity 8300: 1+3 A715, 4 A510)
 * the scheduler sometimes parks it on a little core, which shows up as stutter. */
static void pin_big_cores(void)
{
    const char *e = getenv("W64_BIGCORES");
    if (!e || atoi(e) == 0) return;
    long fmax[64] = { 0 }, top = 0;
    int n = 0;
    for (; n < 64; n++) {
        char p[128];
        snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", n);
        FILE *f = fopen(p, "r");
        if (!f) break;
        if (fscanf(f, "%ld", &fmax[n]) != 1) fmax[n] = 0;
        fclose(f);
        if (fmax[n] > top) top = fmax[n];
    }
    if (!n || !top) return;
    cpu_set_t set;
    CPU_ZERO(&set);
    int k = 0;
    for (int i = 0; i < n; i++) if (fmax[i] * 100 >= top * 75) { CPU_SET(i, &set); k++; }
    if (k == n) return;                                  /* all cores alike: nothing to do */
    int r = sched_setaffinity(0, sizeof set, &set);
    w64_log("[android] game thread on %d of %d cores (>= 75 %% of %ld kHz): %s", k, n, top, r ? strerror(errno) : "ok");
}

static char g_exe[1100];
static int g_rc;
static void *game_thread(void *arg)
{
    (void)arg;
    pin_big_cores();
    if (w64_load(g_exe)) { w64_log("[android] cannot load %s", g_exe); g_rc = 2; return NULL; }
    g_rc = w64_run_entry();
    return NULL;
}

__attribute__((visibility("default"))) int SDL_main(int argc, char *argv[])
{
    env_from_property();
    snprintf(w64_gamedir, sizeof w64_gamedir, "%s", argc > 1 ? argv[1] : "/sdcard/Android/data/ch.plum.mewgenics/files/game");
    snprintf(w64_userdir, sizeof w64_userdir, "%s", argc > 2 ? argv[2] : "/sdcard/Android/data/ch.plum.mewgenics/files/user");
    mkdir(w64_userdir, 0777);
    char logp[1200];
    snprintf(logp, sizeof logp, "%s/runtime.log", w64_userdir);
    unlink(logp);
    setenv("W64_LOGFILE", logp, 0);
    if (getenv("W64_TRACE")) w64_trace = atoi(getenv("W64_TRACE"));
    if (getenv("W64_GLCHECK")) w64_glcheck = 1;
    w64_gles = 1;
    if (chdir(w64_gamedir)) {}
    snprintf(g_exe, sizeof g_exe, "%s/Mewgenics.exe", w64_gamedir);
    w64_log("[android] game %s user %s", w64_gamedir, w64_userdir);
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    /* the lifted code keeps every guest call as a host frame: big stack */
    pthread_attr_t at;
    pthread_attr_init(&at);
    pthread_attr_setstacksize(&at, 256u << 20);
    pthread_t th;
    if (pthread_create(&th, &at, game_thread, NULL)) { w64_log("[android] pthread_create failed"); return 1; }
    pthread_join(th, NULL);
    w64_log("[android] game returned %d", g_rc);
    return g_rc;
}

/* ---- in-game quick menu (MewActivity): live changes and the FPS counter ---- */
#include <jni.h>
void w64_postfx_set(int mode, int strength);
void w64_postfx_set_fps(int fps);
uint64_t w64_frame_count(void);

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeSetFilter(JNIEnv *env, jclass cls, jint mode, jint strength)
{
    (void)env; (void)cls;
    w64_postfx_set(mode, strength);
}
__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeSetFpsLimit(JNIEnv *env, jclass cls, jint fps)
{
    (void)env; (void)cls;
    w64_postfx_set_fps(fps);
}
__attribute__((visibility("default"))) JNIEXPORT jlong JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeFrames(JNIEnv *env, jclass cls)
{
    (void)env; (void)cls;
    return (jlong)w64_frame_count();
}

/* device vibrator for the game's controller rumble: MewActivity.rumble(amp, ms) on the UI side */
#include <jni.h>
/* The activity registers itself on the UI thread (nativeSetRumbler): a global reference and the
 * method id, so the audio thread that detects hits needs no class lookup. */
static JavaVM *g_vm;
static jobject g_rumbler;
static jmethodID g_rumble_m;
__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeSetRumbler(JNIEnv *env, jclass cls, jobject act)
{
    (void)cls;
    (*env)->GetJavaVM(env, &g_vm);
    jobject old = g_rumbler;
    jclass c = (*env)->GetObjectClass(env, act);
    g_rumble_m = (*env)->GetMethodID(env, c, "rumble", "(II)V");
    g_rumbler = (*env)->NewGlobalRef(env, act);
    if (old) (*env)->DeleteGlobalRef(env, old);
    (*env)->DeleteLocalRef(env, c);
    w64_log("[haptic] vibrator registered (method %s)", g_rumble_m ? "found" : "MISSING");
}
int w64_haptic_calls, w64_haptic_fail;
void w64_device_rumble(int amp, int ms)
{
    if (!g_vm || !g_rumbler || !g_rumble_m) { if (w64_haptic_fail++ < 3) w64_log("[haptic] no vibrator registered"); return; }
    JNIEnv *env = NULL;
    if ((*g_vm)->GetEnv(g_vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) != JNI_OK || !env) {   /* stays attached: audio thread */
            if (w64_haptic_fail++ < 3) w64_log("[haptic] cannot attach the audio thread to Java");
            return;
        }
    }
    (*env)->CallVoidMethod(env, g_rumbler, g_rumble_m, (jint)amp, (jint)ms);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        if (w64_haptic_fail++ < 3) w64_log("[haptic] rumble() threw");
        return;
    }
    w64_haptic_calls++;
}

/* next achievement unlocked since the last call (for the in-game banner), or null */
int w64_steam_pop_unlock(char *out, int cap);
__attribute__((visibility("default"))) JNIEXPORT jstring JNICALL
Java_ch_plum_mewgenics_MewActivity_nativePopAchievement(JNIEnv *env, jclass cls)
{
    (void)cls;
    char n[128];
    if (!w64_steam_pop_unlock(n, sizeof n)) return NULL;
    return (*env)->NewStringUTF(env, n);
}

void w64_touch_arm_right(void);
__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeArmRightClick(JNIEnv *env, jclass cls)
{
    (void)env; (void)cls;
    w64_touch_arm_right();
}

void w64_set_paused(int on);
__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeSetPaused(JNIEnv *env, jclass cls, jboolean on)
{
    (void)env; (void)cls;
    w64_set_paused(on ? 1 : 0);
}

/* cheats menu (runtime/src/trucos.c): run a command of the game's developer console; list what the
 * current scene registered (' '-separated) */
void w64_truco(const char *line);
unsigned w64_trucos_names(char *out, size_t n);
__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeTruco(JNIEnv *env, jclass cls, jstring cmd)
{
    (void)cls;
    if (!cmd) return;
    const char *s = (*env)->GetStringUTFChars(env, cmd, NULL);
    if (s) { w64_truco(s); (*env)->ReleaseStringUTFChars(env, cmd, s); }
}
__attribute__((visibility("default"))) JNIEXPORT jstring JNICALL
Java_ch_plum_mewgenics_MewActivity_nativeTrucos(JNIEnv *env, jclass cls)
{
    (void)cls;
    static char buf[4096];
    w64_trucos_names(buf, sizeof buf);
    return (*env)->NewStringUTF(env, buf);
}
