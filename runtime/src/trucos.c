/*
 * trucos.c - the game's own developer console as a cheats menu.
 *
 * Mewgenics ships glaiel::DebugConsole (component type 0x15, vtable 0x141134448): the game adds it to
 * its root entity (0x140757BB0) but leaves it switched off (+0x174 = 0: it ignores the keyboard), and
 * every scene registers its debug commands on it through the lookup 0x1401F1EB0 (combat: killall, win,
 * refresh_turns ...; house: upgrade_all, max_npc_favor ...; always: UnlockClass, ObtainCoins ...).
 * With W64_TRUCOS=1 the runtime takes the console from that lookup (creating it the way 0x140757BB0
 * does should a scene find none: child 0x14096B3E0 + AddComponent<DebugConsole> 0x140A33050), keeps it
 * switched off and closed, and runs command lines through the console's own executor
 * 0x140A14AA0(console, std::string line) from the game thread (SDL_GL_SwapWindow).
 *
 * Console layout used here: command entries at +0xA8..+0xB0 (begin/end), 0x78 bytes each:
 * +0x00 owner, +0x10 std::string name, +0x30 int min_args, +0x38 std::function.
 * MSVC std::string: 16-byte inline buffer or pointer, +0x10 size, +0x18 capacity (>15 = heap).
 */
#include "w64.h"
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

void w64_add_override(uint64_t va, w64_fn fn, const char *name);
void L_0001401F1EB0(CPU *c);                 /* scene -> its DebugConsole or NULL */
void L_000140A33800(CPU *c);                 /* DebugConsole scalar deleting destructor */

#define VA_FIND_CONSOLE  0x1401F1EB0ull
#define VA_CONSOLE_DTOR  0x140A33800ull
#define VA_NEW_CHILD     0x14096B3E0ull
#define VA_ADD_CONSOLE   0x140A33050ull
#define VA_EXECUTE       0x140A14AA0ull
#define VA_STRING_CTOR   0x140052AF0ull      /* std::string(const char *) */
#define VTBL_CONSOLE     0x141134448ull

static int g_on = -1;
static uint64_t g_console;                    /* last console handed to a scene */
static pthread_mutex_t g_mx = PTHREAD_MUTEX_INITIALIZER;
static char g_queue[8][96];
static int g_nq;
static char g_names[2048];                    /* snapshot of registered command names, ' '-separated */
static unsigned g_names_gen;

static int enabled(void)
{
    if (g_on < 0) { const char *e = getenv("W64_TRUCOS"); g_on = e && atoi(e) != 0; }
    return g_on;
}

static int console_ok(uint64_t con) { return con && rd64(con) == VTBL_CONSOLE; }

static void read_str(uint64_t s, char *out, size_t n)
{
    uint64_t len = rd64(s + 0x10), cap = rd64(s + 0x18);
    uint64_t p = cap > 15 ? rd64(s) : s;
    if (len >= n) len = n - 1;
    if (len > 4096 || !p) len = 0;
    memcpy(out, (const void *)(uintptr_t)p, (size_t)len);
    out[len] = 0;
}

static void snapshot_names(uint64_t con)
{
    char buf[sizeof g_names];
    size_t o = 0;
    buf[0] = 0;
    if (console_ok(con)) {
        uint64_t b = rd64(con + 0xA8), e = rd64(con + 0xB0);
        if (b && e >= b && (e - b) % 0x78 == 0 && (e - b) / 0x78 < 400)
            for (uint64_t it = b; it < e; it += 0x78) {
                char nm[64];
                read_str(it + 0x10, nm, sizeof nm);
                static int dump = -1;
                if (dump < 0) dump = getenv("W64_TRUCOS_DUMP") != NULL;
                if (dump) {         /* name, min args, std::function _Do_call */
                    uint64_t impl = rd64(it + 0x70), vt = impl ? rd64(impl) : 0;
                    w64_log("[trucos-dump] %s %d %#llx", nm, (int)rd32(it + 0x30), (unsigned long long)(vt ? rd64(vt + 0x10) : 0));
                }
                size_t l = strlen(nm);
                if (!l || o + l + 2 >= sizeof buf) continue;
                if (o) buf[o++] = ' ';
                memcpy(buf + o, nm, l);
                o += l;
                buf[o] = 0;
            }
    }
    pthread_mutex_lock(&g_mx);
    if (strcmp(buf, g_names)) {
        memcpy(g_names, buf, o + 1);
        g_names_gen++;
        w64_log("[trucos] comandos: %s", g_names[0] ? g_names : "(ninguno)");
    }
    pthread_mutex_unlock(&g_mx);
}

/* The console opens on Enter or Escape (it toggles +0x198) and then takes keyboard input and starts
 * SDL text input. The cheats menu only uses its executor, so its event handler 0x140A139A0 is switched
 * off through its "enabled" byte +0x174 (only that handler reads it) and the console is kept closed. */
static void mute(uint64_t con)
{
    if (rd8(con + 0x174)) wr8(con + 0x174, 0);
    if (rd8(con + 0x198)) wr8(con + 0x198, 0);
}

/* 0x1401F1EB0(scene): the game's lookup; creates the console when there is none */
static void ovr_find_console(CPU *c)
{
    uint64_t scene = c->rcx;
    L_0001401F1EB0(c);                        /* pops the return address like the original */
    if (!enabled()) return;
    uint64_t con = c->rax;
    if (!con && scene) {
        uint64_t world = rd64(scene + 0x18);
        uint64_t root = world ? rd64(world + 8) : 0;
        if (root && !rd8(root + 0x4B0)) {
            uint64_t save_rcx = c->rcx, save_rdx = c->rdx;
            uint64_t child = w64_call(c, VA_NEW_CHILD, 1, root);
            if (child) con = w64_call(c, VA_ADD_CONSOLE, 2, root, child);
            c->rcx = save_rcx; c->rdx = save_rdx;
            w64_log("[trucos] consola creada %#llx (escena %#llx)", (unsigned long long)con, (unsigned long long)scene);
            c->rax = con;
        }
    }
    if (console_ok(con)) { g_console = con; mute(con); }
}

static void ovr_console_dtor(CPU *c)
{
    if (c->rcx == g_console) { g_console = 0; w64_log("[trucos] consola destruida"); }
    L_000140A33800(c);
}

/* any thread: queue a command line ("killall", "equip Name", ...) */
void w64_truco(const char *line)
{
    if (!line || !*line) return;
    pthread_mutex_lock(&g_mx);
    if (g_nq < 8) {
        size_t l = strlen(line);
        while (l && (line[l - 1] == '\n' || line[l - 1] == '\r' || line[l - 1] == ' ')) l--;
        if (l >= sizeof g_queue[0]) l = sizeof g_queue[0] - 1;
        memcpy(g_queue[g_nq], line, l);
        g_queue[g_nq][l] = 0;
        g_nq++;
    }
    pthread_mutex_unlock(&g_mx);
}

/* any thread: registered command names right now, ' '-separated; returns a generation counter */
unsigned w64_trucos_names(char *out, size_t n)
{
    pthread_mutex_lock(&g_mx);
    snprintf(out, n, "%s", g_console ? g_names : "");
    unsigned gen = g_names_gen;
    pthread_mutex_unlock(&g_mx);
    return gen;
}

/* game thread, once per frame (from SDL_GL_SwapWindow) */
void w64_trucos_tick(void)
{
    if (!enabled()) return;
    static unsigned fr;
    if (console_ok(g_console)) mute(g_console);
    { static int auto_done; const char *a = getenv("W64_TRUCOS_AUTO");          /* debug: one command at start */
      if (a && !auto_done && console_ok(g_console)) { auto_done = 1; char l[96]; snprintf(l, sizeof l, "%s", a);
        for (char *p = l; *p; p++) if (*p == '+') *p = ' ';                    /* '+' = space */
        w64_truco(l); } }
    if ((++fr % 30) == 0) snapshot_names(g_console);
    char q[8][96];
    int n;
    pthread_mutex_lock(&g_mx);
    n = g_nq;
    memcpy(q, g_queue, sizeof q);
    g_nq = 0;
    pthread_mutex_unlock(&g_mx);
    if (!n) return;
    CPU *c = w64_cpu();
    for (int i = 0; i < n; i++) {
        if (!console_ok(g_console)) { w64_log("[trucos] sin consola: '%s' ignorado", q[i]); continue; }
        static uint64_t str[4];               /* the std::string argument; the executor destroys it */
        memset(str, 0, sizeof str);
        w64_call(c, VA_STRING_CTOR, 2, (uint64_t)(uintptr_t)str, (uint64_t)(uintptr_t)q[i]);
        w64_log("[trucos] ejecutar '%s'", q[i]);
        uint64_t n0 = (rd64(g_console + 0xD0) - rd64(g_console + 0xC8)) / 0x20;
        w64_call(c, VA_EXECUTE, 2, g_console, (uint64_t)(uintptr_t)str);
        /* the console's answer lines (std::string vector at +0xC8/+0xD0) */
        uint64_t b = rd64(g_console + 0xC8), e = rd64(g_console + 0xD0);
        for (uint64_t k = n0; b && e > b && k < (e - b) / 0x20 && k < n0 + 300; k++) {
            char m[160];
            read_str(b + k * 0x20, m, sizeof m);
            w64_log("[trucos] > %s", m);
        }
    }
    snapshot_names(g_console);
}

__attribute__((constructor)) static void trucos_init(void)
{
    w64_add_override(VA_FIND_CONSOLE, ovr_find_console, "DebugConsole lookup (trucos)");
    w64_add_override(VA_CONSOLE_DTOR, ovr_console_dtor, "DebugConsole destructor (trucos)");
}
