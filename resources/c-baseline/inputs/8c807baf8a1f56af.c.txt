/* 4b-3 check: the sergen JSON reader on targeted input (GumboCCodecTest.decodeCases writes the cases).
 *   decode_main base <file>   writes, for each container, "<id> <compact hex> <pretty hex>": the text of
 *                             a base value (zeros, every option present but the last of each container),
 *                             from which the JVM derives structural cases
 *   decode_main cases <file>  decodes each line "<id> <status> <value hex or -> <input hex> [<offset>
 *                             <path hex or ->]" from an exact-length span and checks the status, the
 *                             value's bytes if given, and an error's offset and value path if given;
 *                             prints a FAIL line per mismatch and a summary */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_gumbox_desc.h"
#include "hamr_gumbox_sergen_json.h"

static void hex_out(FILE *f, const uint8_t *b, size_t n) {
  for (size_t i = 0; i < n; i++) fprintf(f, "%02x", b[i]);
  if (n == 0) fprintf(f, "-");
}

static size_t hex_in(const char *h, uint8_t *b) {
  if (strcmp(h, "-") == 0) return 0;
  size_t n = strlen(h) / 2;
  for (size_t i = 0; i < n; i++) {
    unsigned x;
    sscanf(h + 2 * i, "%2x", &x);
    b[i] = (uint8_t) x;
  }
  return n;
}

static void base_value(const hamr_desc *d, uint8_t *v) {
  memset(v, 0, d->size);
  uint32_t last = 0;
  for (uint32_t i = 0; i < d->n_fields; i++) {
    if (d->fields[i].present_offset != HAMR_DESC_NO_STORAGE) {
      v[d->fields[i].present_offset] = 1;
      last = i + 1;
    }
  }
  if (last > 0) v[d->fields[last - 1].present_offset] = 0;
}

int main(int argc, char **argv) {
  if (argc < 3) return 2;
  hamr_codec compact = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, NULL);
  hamr_sergen_json_options po;
  po.pretty = true;
  hamr_codec pretty = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &po);
  if (strcmp(argv[1], "base") == 0) {
    FILE *f = fopen(argv[2], "w");
    for (uint32_t i = 0; i < HAMR_GUMBOX_DESC_COUNT; i++) {
      const hamr_desc *d = hamr_gumbox_descs[i];
      if (d->kind != HAMR_K_CONTAINER) continue;
      uint8_t *v = (uint8_t *) calloc(1, d->size);
      base_value(d, v);
      fprintf(f, "%u ", (unsigned) i);
      for (int p = 0; p < 2; p++) {
        const hamr_codec *c = p ? &pretty : &compact;
        size_t max = hamr_codec_max_size(c, d);
        uint8_t *buf = (uint8_t *) malloc(max);
        hamr_buffer_writer b;
        hamr_writer w = hamr_buffer_writer_init(&b, buf, max);
        if (hamr_codec_encode(c, d, v, &w, NULL) != HAMR_CODEC_OK) return 3;
        hex_out(f, buf, b.len);
        fprintf(f, p ? "\n" : " ");
        free(buf);
      }
      free(v);
    }
    fclose(f);
    return 0;
  }
  FILE *f = fopen(argv[2], "r");
  static char line[1 << 20];
  static uint8_t in[1 << 19], want[1 << 16], got[1 << 16];
  int cases = 0, failures = 0;
  while (fgets(line, sizeof line, f) != NULL) {
    unsigned id, status;
    long want_off = -1;
    static char vh[1 << 17], ih[1 << 19], ph[1024];
    int fields = sscanf(line, "%u %u %131071s %524287s %ld %1023s", &id, &status, vh, ih, &want_off, ph);
    if (fields < 4) continue;
    static uint8_t want_path[512];
    size_t want_path_n = fields == 6 ? hex_in(ph, want_path) : 0;
    want_path[want_path_n] = 0;
    const hamr_desc *d = hamr_gumbox_descs[id];
    size_t wn = hex_in(vh, want);
    size_t n = hex_in(ih, in);
    uint8_t *span = (uint8_t *) malloc(n > 0 ? n : 1); /* exact length: ASan catches any read past it */
    memcpy(span, in, n);
    memset(got, 0xAA, d->size);
    hamr_codec_error err;
    hamr_codec_status s = hamr_codec_decode(&compact, d, span, n, false, NULL, got, &err);
    free(span);
    cases++;
    if (s != status) {
      printf("FAIL %s: status %u (%s at offset %zu, %s), expected %u, input %.*s\n", d->name, (unsigned) s,
             err.message ? err.message : "", err.offset, err.path, status, (int) (n < 200 ? n : 200), (const char *) in);
      failures++;
    } else if (s == HAMR_CODEC_OK && wn > 0 && (wn != d->size || memcmp(want, got, wn) != 0)) {
      printf("FAIL %s: value ", d->name);
      hex_out(stdout, got, d->size);
      printf(", expected %s, input %.*s\n", vh, (int) (n < 200 ? n : 200), (const char *) in);
      failures++;
    } else if (s != HAMR_CODEC_OK && (err.kind != s || err.message == NULL || err.offset > n)) {
      printf("FAIL %s: the error's details\n", d->name);
      failures++;
    } else if (s != HAMR_CODEC_OK && fields == 6 &&
               ((long) err.offset != want_off || strcmp(err.path, (const char *) want_path) != 0)) {
      printf("FAIL %s: error at offset %zu, path '%s'; expected %ld, '%s'; input %.*s\n", d->name, err.offset, err.path,
             want_off, (const char *) want_path, (int) (n < 200 ? n : 200), (const char *) in);
      failures++;
    }
  }
  fclose(f);
  printf("decode cases: %d; %d failures\n", cases, failures);
  return failures == 0 ? 0 : 1;
}
