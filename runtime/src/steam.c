/*
 * steam.c - steam_api64.dll. No Steam client exists on the target.
 *
 * W64_STEAM=fail : SteamAPI init reports "no Steam client" (the game decides).
 * W64_STEAM=fake (default): init succeeds and every interface is a fake object
 *   whose virtual methods log once and return 0, with a few methods answered
 *   with plausible values (logged-on user, persona name, app id, language).
 */
#include "w64.h"
#include <pthread.h>
#include <time.h>

/* Game language as Steam reports it (W64_STEAM_LANG, set by the launcher; Steam API names such as
 * "spanish", "french", "brazilian", "schinese"). The game follows it in its own settings. */
static const char *steam_lang(void)
{
    const char *l = getenv("W64_STEAM_LANG");
    return l && *l ? l : "english";
}

const char *w64_current_hostfn(void);

static int steam_fake(void)
{
    const char *m = getenv("W64_STEAM");
    return !m || strcmp(m, "fail");
}

static void SteamAPI_RestartAppIfNecessary_(CPU *c) { RET(0); }
static void SteamInternal_SteamAPI_Init_(CPU *c)
{
    char vers[1024] = "";
    if (A(0)) {
        size_t o = 0;
        for (const char *p = AS(0); *p && o < sizeof vers - 80; p += strlen(p) + 1)
            o += (size_t)snprintf(vers + o, sizeof vers - o, "%s ", p);
    }
    w64_log("[steam] SteamInternal_SteamAPI_Init(%s) -> %s", vers, steam_fake() ? "ok (fake)" : "no client");
    if (steam_fake()) RET(0);                       /* k_ESteamAPIInitResult_OK */
    if (A(1)) {
        static char msg[1024] = "Steam is not available on this device";
        memcpy(AP(1), msg, strlen(msg) + 1);
    }
    RET(2);                                         /* NoSteamClient */
}
static void SteamAPI_GetHSteamUser_(CPU *c) { RET(1); }
static void SteamAPI_RunCallbacks_(CPU *c) { RETV(); }
static void SteamAPI_Shutdown_(CPU *c) { RETV(); }

/* CSteamAPIContext init data: { void (*pFn)(void *ctx); uintp counter; ctx... } */
static void SteamInternal_ContextInit_(CPU *c)
{
    uint64_t d = A(0);
    if (rd64(d + 8) != 1) {
        wr64(d + 8, 1);
        w64_call(c, rd64(d), 1, d + 16);
    }
    RET(d + 16);
}

/* ---- fake interfaces ---- */
#define NMETH 160
typedef struct { char ver[64]; uint64_t vtbl[NMETH]; uint64_t self_vptr; } iface_t;
static iface_t *g_if[64];
static int g_nif;
static pthread_mutex_t g_mu = PTHREAD_MUTEX_INITIALIZER;

static uint64_t g_seen[1024];
static int g_nseen;


/* ---- achievements and stats (ISteamUserStats013) ----
 * There is no Steam on the device: achievements the game unlocks and the stats it keeps (some
 * achievements count over many runs) are stored in <user dir>/logros.txt, one per line:
 *   A <api name> <unix time>      unlocked achievement
 *   S <api name> <hex 32-bit>     stat (int32 or float bits, the game reads them as it wrote them)
 * The launcher and the in-game quick menu read this file; new unlocks are also queued for the
 * in-game banner (w64_steam_pop_unlock). */
#define MAX_ACH 512
typedef struct { char name[96]; uint32_t v; int kind; } ach_t;   /* kind 'A' / 'S' */
static ach_t g_ach[MAX_ACH];
static int g_nach = -1;
static char g_newq[8][96];
static int g_newn, g_dirty;
static time_t g_saved;
static pthread_mutex_t g_ach_mu = PTHREAD_MUTEX_INITIALIZER;

static void ach_path(char *p, size_t n) { snprintf(p, n, "%s/logros.txt", w64_userdir); }
static void ach_load(void)
{
    if (g_nach >= 0) return;
    g_nach = 0;
    char p[1200];
    ach_path(p, sizeof p);
    FILE *f = fopen(p, "r");
    if (!f) return;
    char kind, name[96];
    unsigned long long v;
    while (g_nach < MAX_ACH && fscanf(f, " %c %95s %llx", &kind, name, &v) == 3) {
        if (kind != 'A' && kind != 'S') continue;
        g_ach[g_nach].kind = kind;
        snprintf(g_ach[g_nach].name, sizeof g_ach[g_nach].name, "%s", name);
        g_ach[g_nach].v = (uint32_t)v;
        g_nach++;
    }
    fclose(f);
}
static void ach_save(void)
{
    char p[1200], t[1210];
    ach_path(p, sizeof p);
    snprintf(t, sizeof t, "%s.tmp", p);
    FILE *f = fopen(t, "w");
    if (!f) return;
    for (int i = 0; i < g_nach; i++)
        fprintf(f, "%c %s %x\n", g_ach[i].kind, g_ach[i].name, (unsigned)g_ach[i].v);
    fclose(f);
    rename(t, p);
}
static ach_t *ach_find(int kind, const char *name)
{
    for (int i = 0; i < g_nach; i++) if (g_ach[i].kind == kind && !strcmp(g_ach[i].name, name)) return &g_ach[i];
    return NULL;
}
static int ach_name_ok(const char *n) { return n && *n && strlen(n) < 96 && !strpbrk(n, " \t\r\n"); }

/* the in-game banner: next achievement unlocked since the last call, "" if none */
int w64_steam_pop_unlock(char *out, int cap)
{
    pthread_mutex_lock(&g_ach_mu);
    int r = 0;
    if (g_newn > 0) {
        snprintf(out, (size_t)cap, "%s", g_newq[0]);
        memmove(g_newq, g_newq + 1, sizeof g_newq[0] * (size_t)(g_newn - 1));
        g_newn--;
        r = 1;
    } else if (cap > 0) out[0] = 0;
    pthread_mutex_unlock(&g_ach_mu);
    return r;
}

/* vtable (MSVC lists overloads in reverse): 0 GetStat(float*) 1 GetStat(int32*) 2 SetStat(float)
 * 3 SetStat(int32) 4 UpdateAvgRateStat 5 GetAchievement 6 SetAchievement 7 ClearAchievement
 * 8 GetAchievementAndUnlockTime 9 StoreStats 10 GetAchievementIcon 11 GetAchievementDisplayAttribute
 * 12 IndicateAchievementProgress 13 GetNumAchievements 14 GetAchievementName */
static int userstats(CPU *c, int k, uint64_t *r)
{
    const char *name = c->rdx ? (const char *)(uintptr_t)c->rdx : NULL;
    if (k > 12 || k == 10 || k == 11) return 0;
    if (k == 9) {                                                     /* StoreStats: write changed stats */
        pthread_mutex_lock(&g_ach_mu);
        if (g_dirty) { ach_save(); g_dirty = 0; g_saved = time(NULL); }
        pthread_mutex_unlock(&g_ach_mu);
        *r = 1;
        return 1;
    }
    if (k == 4 || k == 12) { *r = 1; return 1; }                      /* UpdateAvgRateStat, progress */
    if (!ach_name_ok(name)) { *r = 0; return 1; }
    pthread_mutex_lock(&g_ach_mu);
    ach_load();
    ach_t *a;
    switch (k) {
    case 0: case 1:                                                   /* GetStat: unknown stats read as 0 */
        a = ach_find('S', name);
        if (c->r8) wr32(c->r8, a ? a->v : 0);
        *r = 1;
        break;
    case 2: case 3: {                                                 /* SetStat */
        uint32_t v = k == 2 ? c->xmm[2].u32[0] : (uint32_t)c->r8;
        a = ach_find('S', name);
        if (!a && g_nach < MAX_ACH) { a = &g_ach[g_nach++]; a->kind = 'S'; snprintf(a->name, sizeof a->name, "%s", name); a->v = ~v; }
        if (a && a->v != v) { a->v = v; g_dirty = 1; }   /* written at StoreStats (or below) */
        *r = 1;
        break;
    }
    case 5:                                                           /* GetAchievement(name, bool*) */
        if (c->r8) wr8(c->r8, ach_find('A', name) ? 1 : 0);
        *r = 1;
        break;
    case 8:                                                           /* ...AndUnlockTime(name, bool*, uint32*) */
        a = ach_find('A', name);
        if (c->r8) wr8(c->r8, a ? 1 : 0);
        if (c->r9) wr32(c->r9, a ? a->v : 0);
        *r = 1;
        break;
    case 6:                                                           /* SetAchievement */
        if (!ach_find('A', name) && g_nach < MAX_ACH) {
            a = &g_ach[g_nach++];
            a->kind = 'A';
            snprintf(a->name, sizeof a->name, "%s", name);
            a->v = (uint32_t)time(NULL);
            ach_save(); g_dirty = 0;
            if (g_newn < 8) snprintf(g_newq[g_newn++], sizeof g_newq[0], "%s", name);
            w64_log("[steam] achievement unlocked: %s", name);
        }
        *r = 1;
        break;
    case 7:                                                           /* ClearAchievement */
        a = ach_find('A', name);
        if (a) { *a = g_ach[--g_nach]; ach_save(); }
        *r = 1;
        break;
    default:
        pthread_mutex_unlock(&g_ach_mu);
        return 0;
    }
    if (g_dirty && time(NULL) - g_saved >= 60) { ach_save(); g_dirty = 0; g_saved = time(NULL); }
    pthread_mutex_unlock(&g_ach_mu);
    return 1;
}

static void method(CPU *c)
{
    const char *n = w64_current_hostfn();       /* "SteamUser023#5" */
    uint64_t key = (uint64_t)(uintptr_t)n;
    int dup = 0;
    pthread_mutex_lock(&g_mu);
    for (int i = 0; i < g_nseen; i++) if (g_seen[i] == key) { dup = 1; break; }
    if (!dup && g_nseen < 1024) g_seen[g_nseen++] = key;
    pthread_mutex_unlock(&g_mu);
    const char *h = strchr(n, '#');
    int k = h ? atoi(h + 1) : -1;
    size_t pl = h ? (size_t)(h - n) : strlen(n);
    char ifn[64];
    snprintf(ifn, sizeof ifn, "%.*s", (int)pl, n);
    /* answers by interface + vtable index (Steamworks SDK 1.5x layouts) */
    const uint64_t steamid = 0x0110000100000001ull;
    uint64_t r = 0;
    int sret = 0;                         /* method returns CSteamID through the hidden pointer in rdx */
    if (!strncmp(ifn, "SteamUser", 9)) {
        if (k == 0 || k == 1) r = 1;                          /* GetHSteamUser, BLoggedOn */
        else if (k == 2) sret = 1;                            /* GetSteamID */
        else if (k == 18) r = 0;                              /* UserHasLicenseForApp: k_EUserHasLicenseResultHasLicense */
        else if (k == 24 || k == 23) r = 1;
    } else if (!strncmp(ifn, "SteamFriends", 12)) {
        /* SteamFriends018: #0 GetPersonaName, #1 GetPersonaState, #2 GetFriendCount, #3 GetFriendByIndex,
         * #6 GetFriendPersonaName, #8 GetFriendPersonaNameHistory. #2 used to answer 1 (one friend) and
         * the friend's name came back NULL: the game crashed as soon as it listed friends (fix from the
         * original port, zwaetschge/mewgenics-android 0.2.4) */
        if (k == 0) r = (uintptr_t)"Player";                  /* GetPersonaName */
        else if (k == 1) r = 1;                               /* GetPersonaState: online */
        else if (k == 2) r = 0;                               /* GetFriendCount: no friends */
        else if (k == 3) sret = 2;                            /* GetFriendByIndex: k_steamIDNil */
        else if (k == 6 || k == 8) r = (uintptr_t)"";         /* never NULL */
    } else if (!strncmp(ifn, "SteamUtils", 10)) {
        if (k == 2) r = 1;                                    /* GetConnectedUniverse: public */
        else if (k == 3) r = (uint64_t)time(NULL);            /* GetServerRealTime */
        else if (k == 4) r = (uintptr_t)"US";                 /* GetIPCountry */
        else if (k == 7) r = 255;                             /* GetCurrentBatteryPower: AC */
        else if (k == 8) r = 686060;                          /* GetAppID */
        else if (k == 21) r = (uintptr_t)steam_lang();        /* GetSteamUILanguage */
    } else if (!strncmp(ifn, "STEAMAPPS_INTERFACE_VERSION", 27) || !strncmp(ifn, "SteamApps", 9)) {
        if (k == 0 || k == 6) r = 1;                          /* BIsSubscribed, BIsSubscribedApp */
        else if (k == 4) r = (uintptr_t)steam_lang();         /* GetCurrentGameLanguage */
        else if (k == 5) r = (uintptr_t)"english,spanish,french,german,italian,brazilian,russian,koreana,japanese,schinese"; /* GetAvailableGameLanguages */
        else if (k == 15) r = 0;                              /* GetCurrentBetaName: false */
        else if (k == 19) r = 1;                              /* BIsAppInstalled */
        else if (k == 20) sret = 1;                           /* GetAppOwner */
    }
    else if (!strncmp(ifn, "STEAMUSERSTATS_INTERFACE_VERSION", 32)) {
        userstats(c, k, &r);
        if (k == 6 || k == 2 || k == 3) dup = 0;              /* log every unlock / stat call name below */
    }
    if (sret) { wr64(c->rdx, sret == 2 ? 0 : steamid); r = c->rdx; }
    if (!dup && !strncmp(ifn, "STEAMUSERSTATS", 14) && c->rdx && k <= 8)
        w64_log("[steam] %s(%.80s)", n, (const char *)(uintptr_t)c->rdx);
    else if (!dup) w64_log("[steam] %s (rdx %#llx r8 %#llx) -> %#llx%s", n, (unsigned long long)c->rdx, (unsigned long long)c->r8,
                      (unsigned long long)r, sret ? " (CSteamID via rdx)" : "");
    RET(r);
}

static void SteamInternal_FindOrCreateUserInterface_(CPU *c)
{
    const char *ver = A(1) ? AS(1) : "?";
    if (!steam_fake()) RET(0);
    pthread_mutex_lock(&g_mu);
    for (int i = 0; i < g_nif; i++) if (!strcmp(g_if[i]->ver, ver)) { pthread_mutex_unlock(&g_mu); RET((uintptr_t)&g_if[i]->self_vptr); }
    iface_t *f = calloc(1, sizeof *f);
    snprintf(f->ver, sizeof f->ver, "%s", ver);
    for (int k = 0; k < NMETH; k++) {
        char *nm = malloc(96);
        snprintf(nm, 96, "%s#%d", ver, k);
        f->vtbl[k] = w64_hostfn(nm, method);
    }
    f->self_vptr = (uint64_t)(uintptr_t)f->vtbl;
    if (g_nif < 64) g_if[g_nif++] = f;
    pthread_mutex_unlock(&g_mu);
    w64_log("[steam] interface %s -> fake", ver);
    RET((uintptr_t)&f->self_vptr);
}

static const w64_export_t steam_exports[] = {
    { "steam_api64.dll", "SteamAPI_RestartAppIfNecessary", SteamAPI_RestartAppIfNecessary_ },
    { "steam_api64.dll", "SteamInternal_SteamAPI_Init", SteamInternal_SteamAPI_Init_ },
    { "steam_api64.dll", "SteamAPI_GetHSteamUser", SteamAPI_GetHSteamUser_ },
    { "steam_api64.dll", "SteamAPI_RunCallbacks", SteamAPI_RunCallbacks_ },
    { "steam_api64.dll", "SteamAPI_Shutdown", SteamAPI_Shutdown_ },
    { "steam_api64.dll", "SteamInternal_ContextInit", SteamInternal_ContextInit_ },
    { "steam_api64.dll", "SteamInternal_FindOrCreateUserInterface", SteamInternal_FindOrCreateUserInterface_ },
    { 0 }
};
__attribute__((constructor)) static void steam_init(void) { w64_register(steam_exports); }
