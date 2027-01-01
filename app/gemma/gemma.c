/* Gemma di HP: satu percakapan lewat baris teks. Dijalankan AsistenGemma.java; pustakanya LiteRT-LM (Apache 2.0).
 * gemma <model> <folder singgahan>
 * Masuk: "N", lalu tiga baris JSON (petunjuk, alat, contoh) = percakapan baru; "M<json>" = pesan; "C" = hentikan.
 * Keluar: "R" siap; "+<json>" potongan; ".<jumlah token>" selesai; "E<kode>" gagal. */
#define _GNU_SOURCE
#include "conversation.h"
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static LiteRtLmConversation *talk;

static void say(char kind, const char *s) {
    flockfile(stdout);
    putchar(kind);
    for (; *s; s++) putchar(*s == '\n' ? ' ' : *s);
    putchar('\n');
    fflush(stdout);
    funlockfile(stdout);
}

static void code(int c) {
    char b[20];
    snprintf(b, sizeof b, "%d", c);
    say('E', b);
}

static void part(void *x, const LiteRtLmStreamChunk *c) {
    (void) x;
    LiteRtLmStatusCode s = kLiteRtLmStatusOk;
    const char *t = NULL;
    bool last = false;
    litert_lm_stream_chunk_get_status_code(c, &s);
    if (s != kLiteRtLmStatusOk) { code(s); return; }
    if (litert_lm_stream_chunk_get_text(c, &t) == kLiteRtLmStatusOk && t && *t) say('+', t);
    litert_lm_stream_chunk_is_final(c, &last);
    if (last) {
        size_t n = 0;
        char b[24];
        litert_lm_conversation_get_token_count(talk, &n);
        snprintf(b, sizeof b, "%zu", n);
        say('.', b);
    }
}

/* Inti tercepat saja, paling sedikit dua: inti kecil membuat yang lain menunggu. */
static int fast(void) {
    long f[64], top = 0, under;
    int n = (int) sysconf(_SC_NPROCESSORS_CONF), many = 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    if (n > 64) n = 64;
    for (int i = 0; i < n; i++) {
        char p[90];
        f[i] = 0;
        snprintf(p, sizeof p, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", i);
        FILE *h = fopen(p, "r");
        if (h) { if (fscanf(h, "%ld", &f[i]) != 1) f[i] = 0; fclose(h); }
        if (f[i] > top) top = f[i];
    }
    while (top > 0 && many < 2) {
        under = 0;
        for (int i = 0; i < n; i++) {
            if (f[i] == top && many < 4) { CPU_SET(i, &set); many++; }
            else if (f[i] < top && f[i] > under) under = f[i];
        }
        top = under;
    }
    if (many >= 2) sched_setaffinity(0, sizeof set, &set);
    return many >= 2 ? many : 4;
}

static char *line(void) {
    char *b = NULL;
    size_t z = 0;
    ssize_t n = getline(&b, &z, stdin);
    if (n < 0) _exit(0);
    if (n && b[n - 1] == '\n') b[n - 1] = 0;
    return b;
}

#define TRY(x) do { LiteRtLmStatusCode s_ = (x); if (s_ != kLiteRtLmStatusOk) { code(s_); goto bad; } } while (0)

int main(int n, char **a) {
    LiteRtLmEngineSettings *s;
    LiteRtLmEngine *e;
    LiteRtLmSessionConfig *c;
    LiteRtLmSamplerParams *p;
    LiteRtLmConversationOptionalArgs *o;
    if (n < 3) return 2;
    litert_lm_set_min_log_level(kLiteRtLmLogSeverityError);
    TRY(litert_lm_engine_settings_create(a[1], "cpu", NULL, NULL, &s));
    TRY(litert_lm_engine_settings_set_max_num_tokens(s, 4096));
    TRY(litert_lm_engine_settings_set_num_threads(s, fast()));
    TRY(litert_lm_engine_settings_set_cache_dir(s, a[2]));
    TRY(litert_lm_engine_create(s, &e));
    TRY(litert_lm_session_config_create(&c));
    TRY(litert_lm_sampler_params_create(kLiteRtLmSamplerTypeGreedy, &p));
    TRY(litert_lm_session_config_set_sampler_params(c, p));
    TRY(litert_lm_session_config_set_max_output_tokens(c, 600));
    TRY(litert_lm_conversation_optional_args_create(&o));
    TRY(litert_lm_conversation_optional_args_set_tool_choice(o, "\"auto\""));
    for (;;) {
        char *l = line();
        if (*l == 'N') {
            char *sys = line(), *tools = line(), *first = line();
            LiteRtLmConversationConfig *g;
            if (talk) { litert_lm_conversation_delete(talk); talk = NULL; }
            TRY(litert_lm_conversation_config_create(&g));
            TRY(litert_lm_conversation_config_set_session_config(g, c));
            TRY(litert_lm_conversation_config_set_system_message(g, sys));
            TRY(litert_lm_conversation_config_set_tools(g, tools));
            TRY(litert_lm_conversation_config_set_messages(g, first));
            TRY(litert_lm_conversation_config_set_enable_constrained_decoding(g, true));
            TRY(litert_lm_conversation_create(e, g, &talk));
            litert_lm_conversation_config_delete(g);
            free(sys); free(tools); free(first);
            say('R', "");
        } else if (*l == 'M' && talk) {
            LiteRtLmStatusCode r = litert_lm_conversation_send_message_stream(talk, l + 1, NULL, o, part, NULL);
            if (r != kLiteRtLmStatusOk) code(r);
        } else if (*l == 'C' && talk) litert_lm_conversation_cancel_process(talk);
        free(l);
    }
bad:
    fflush(stdout);
    _exit(1);
}
