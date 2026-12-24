/* 4c check (GumboCCodecConformTest): the C codec against sergen's JSON on the JVM, over step 3's
 * vectors. codec_conform_cases.h (generated) defines N_CASES and cases[]: each vector's thread's
 * container descriptors and a function filling its containers (raw values: NaNs with payloads,
 * Characters outside Unicode, absent events' garbage).
 *   enc <out>        each case's containers, encoded: "<case> <role> <compact hex> <pretty hex>"
 *   dec <in> <out>   each line "<case> <role> <hex>" (sergen's text) decoded from an exact-length span
 *                    and compared with the case's container made canonical (NaNs canonical, Characters
 *                    outside Unicode U+FFFD): "<case> <role> <status> <equal> <offset> <message>"
 *   acc <in> <out>   each line "<n> <case> <role> <hex>" (a mutant) decoded; accepted ones re-encoded
 *                    compact: "<n> OK <hex>" ("<n> ENCERR <status>" if the writer refuses the value),
 *                    else "<n> ERR <status>"
 * Every input line gives one output line (the JVM side checks the counts). */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_gumbox_desc.h"
#include "hamr_gumbox_sergen_json.h"
#include "codec_conform_cases.h"

static void canonical(const hamr_desc *d, uint8_t *v) {
  switch (d->kind) {
    case HAMR_K_CHAR: { uint32_t c; memcpy(&c, v, 4); if (c > 0x10FFFFu) { c = 0xFFFDu; memcpy(v, &c, 4); } break; }
    case HAMR_K_F32: { uint32_t b; memcpy(&b, v, 4); if ((b & 0x7fffffffu) > 0x7f800000u) { b = 0x7fc00000u; memcpy(v, &b, 4); } break; }
    case HAMR_K_F64: {
      uint64_t b; memcpy(&b, v, 8);
      if ((b & 0x7fffffffffffffffu) > 0x7ff0000000000000u) { b = 0x7ff8000000000000u; memcpy(v, &b, 8); }
      break;
    }
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->present_offset != HAMR_DESC_NO_STORAGE && v[f->present_offset] == 0) continue;
        if (f->offset != HAMR_DESC_NO_STORAGE) canonical(f->type, v + f->offset);
      }
      break;
    case HAMR_K_ARRAY:
      for (uint32_t i = 0; i < d->length; i++) canonical(d->elem, v + d->elems_offset + (size_t) i * d->elem->size);
      break;
    default: break;
  }
}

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

/* the case's container of a role (0 pre, 1 post), filled */
static uint8_t *filled(int k, int role, uint8_t **other) {
  const hamr_desc *pre = cases[k].pre, *post = cases[k].post;
  uint8_t *p = (uint8_t *) calloc(1, pre->size);
  uint8_t *q = (uint8_t *) calloc(1, post->size);
  cases[k].fill(p, q);
  if (role == 0) { *other = q; return p; }
  *other = p;
  return q;
}

static size_t encode(const hamr_codec *c, const hamr_desc *d, const void *v, uint8_t *buf, size_t cap, hamr_codec_status *s) {
  hamr_buffer_writer b;
  hamr_writer w = hamr_buffer_writer_init(&b, buf, cap);
  *s = hamr_codec_encode(c, d, v, &w, NULL);
  return b.len;
}

static char line[1 << 22];
static uint8_t text[1 << 21];

int main(int argc, char **argv) {
  if (argc < 3) return 2;
  hamr_codec compact = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, NULL);
  hamr_sergen_json_options po;
  po.pretty = true;
  hamr_codec pretty = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &po);
  if (strcmp(argv[1], "enc") == 0) {
    FILE *out = fopen(argv[2], "w");
    for (int k = 0; k < N_CASES; k++) {
      for (int role = 0; role < 2; role++) {
        const hamr_desc *d = role == 0 ? cases[k].pre : cases[k].post;
        uint8_t *other;
        uint8_t *v = filled(k, role, &other);
        fprintf(out, "%d %d ", k, role);
        for (int p = 0; p < 2; p++) {
          const hamr_codec *c = p ? &pretty : &compact;
          size_t max = hamr_codec_max_size(c, d);
          uint8_t *buf = (uint8_t *) malloc(max);
          hamr_codec_status s;
          size_t n = encode(c, d, v, buf, max, &s);
          if (s != HAMR_CODEC_OK) { fprintf(stderr, "case %d role %d: encode %u\n", k, role, (unsigned) s); return 3; }
          hex_out(out, buf, n);
          fprintf(out, p ? "\n" : " ");
          free(buf);
        }
        free(v);
        free(other);
      }
    }
    fclose(out);
    return 0;
  }
  if (argc < 4) return 2;
  FILE *in = fopen(argv[2], "r");
  FILE *out = fopen(argv[3], "w");
  bool acc = strcmp(argv[1], "acc") == 0;
  while (fgets(line, sizeof line, in) != NULL) {
    int n = 0, k, role;
    static char hx[1 << 22];
    if (acc ? sscanf(line, "%d %d %d %4194303s", &n, &k, &role, hx) != 4 : sscanf(line, "%d %d %4194303s", &k, &role, hx) != 3) continue;
    const hamr_desc *d = role == 0 ? cases[k].pre : cases[k].post;
    size_t len = hex_in(hx, text);
    uint8_t *span = (uint8_t *) malloc(len > 0 ? len : 1); /* exact length */
    memcpy(span, text, len);
    uint8_t *got = (uint8_t *) malloc(d->size);
    memset(got, 0xAA, d->size);
    hamr_codec_error err;
    hamr_codec_status s = hamr_codec_decode(&compact, d, span, len, false, NULL, got, &err);
    if (acc) {
      if (s == HAMR_CODEC_OK) {
        size_t max = hamr_codec_max_size(&compact, d);
        uint8_t *buf = (uint8_t *) malloc(max);
        hamr_codec_status es;
        size_t m = encode(&compact, d, got, buf, max, &es);
        if (es != HAMR_CODEC_OK) {
          fprintf(out, "%d ENCERR %u\n", n, (unsigned) es); /* a decoded value the writer refuses */
        } else {
          fprintf(out, "%d OK ", n);
          hex_out(out, buf, m);
          fprintf(out, "\n");
        }
        free(buf);
      } else {
        fprintf(out, "%d ERR %u\n", n, (unsigned) s);
      }
    } else {
      uint8_t *other;
      uint8_t *want = filled(k, role, &other);
      canonical(d, want);
      bool eq = s == HAMR_CODEC_OK && hamr_desc_equal(d, want, got);
      fprintf(out, "%d %d %u %d %zu %s\n", k, role, (unsigned) s, eq ? 1 : 0, s == HAMR_CODEC_OK ? (size_t) 0 : err.offset,
              s == HAMR_CODEC_OK ? "-" : err.message);
      free(want);
      free(other);
    }
    free(got);
    free(span);
  }
  fclose(in);
  fclose(out);
  return 0;
}
