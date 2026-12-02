/* Connect with a .wavex file, print events and the status, disconnect on Enter. Run as administrator.
 *   x86_64-w64-mingw32-gcc connect.c -I../../include -L. -lwavex -o connect.exe     (or cl connect.c wavex.lib)
 *   connect.exe phone.wavex
 */
#include <stdio.h>
#include <stdlib.h>
#include "wavex.h"

static void on_event(const char *json, void *user) {
    (void)user;
    printf("event: %s\n", json);
}

static char *read_file(const char *path) {
    FILE *f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    rewind(f);
    char *buf = malloc(n + 1);
    if (fread(buf, 1, n, f) != (size_t)n) { fclose(f); free(buf); return NULL; }
    buf[n] = 0;
    fclose(f);
    return buf;
}

static void fail(const char *what) {
    char *e = wavex_last_error();
    fprintf(stderr, "%s: %s\n", what, e);
    wavex_free(e);
}

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "usage: connect NAME.wavex\n"); return 2; }
    char *v = wavex_version();
    printf("WAVEX SDK %s\n", v);
    wavex_free(v);

    char *device = read_file(argv[1]);
    if (!device) { fprintf(stderr, "can't read %s\n", argv[1]); return 1; }
    int64_t h = wavex_create(device, "{\"route_all\": true, \"device_info\": \"connect.c example\"}", on_event, NULL);
    free(device);
    if (!h) { fail("create"); return 1; }

    if (!wavex_connect(h, 30000)) { fail("connect"); wavex_destroy(h); return 1; }
    char *st = wavex_status(h);
    printf("status: %s\nconnected; press Enter to disconnect\n", st);
    wavex_free(st);
    getchar();

    wavex_disconnect(h);
    wavex_destroy(h);
    return 0;
}
