/* Telinga Voriella: suara dari stdin (s16le, mono, 16 kHz, sampai habis) menjadi teks di stdout, dengan TinyASR.
 * telinga <model.tzf> <silero_vad.onnx> <bahasa> <kata khusus>
 * Program tersendiri: memorinya kembali begitu selesai, dan bila jatuh, aplikasinya tidak ikut. */
#define _GNU_SOURCE
#include "tinyasr.h"
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

enum { LONGEST = 16000 * 125 };

/* Hanya inti yang cepat: satu langkah menunggu bagiannya yang paling lambat. */
static int big_cores(void) {
    int cap[64], n = 0, max = 0, big = 0;
    for (; n < 64; n++) {
        char path[80];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++)
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    if (big > 0 && sched_setaffinity(0, sizeof set, &set) != 0) return 1;
    return big > 4 ? 4 : big > 0 ? big : 1;
}

int main(int argc, char **argv) {
    if (argc != 5) return 2;
    char err[512] = "";
    int threads = big_cores();
    tinyasr_models *m = tinyasr_load_file(argv[1], argv[2], err, sizeof err);
    tinyasr_file *f = m ? tinyasr_file_new(m, argv[3], 0, err, sizeof err) : NULL;
    if (!f) {
        fprintf(stderr, "%s\n", err);
        return 1;
    }
    tinyasr_set_threads(m, threads);
    if (argv[4][0]) tinyasr_file_set_context(f, argv[4], NULL, NULL, 0);
    static short in[8000];
    static float pcm[8000];
    size_t all = 0, n;
    while (all < LONGEST && (n = fread(in, 2, 8000, stdin)) > 0) {
        for (size_t i = 0; i < n; i++) pcm[i] = in[i] / 32768.f;
        tinyasr_file_push(f, pcm, n);
        all += n;
    }
    tinyasr_file_finish(f);
    /* Baris JSON apa adanya; aplikasinya yang membaca. */
    for (const char *s; (s = tinyasr_file_next(f));) puts(s);
    return fflush(stdout) == 0 ? 0 : 1;
}
