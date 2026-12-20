/* 4b-3 check: the sergen JSON reader over every container of a model, in both layouts; 4d-2: the same
 * for the CBOR test backend, exact (no sidecar) and with each capability masked.
 * - Round trip: random values (every bit pattern of floats and Characters, edge values, Strings with
 *   every escape class, absent options full of garbage) encode, then decode from an exact-length
 *   span (no NUL after it) into garbage-filled storage, to a value hamr_desc_equal to the original
 *   with its unrepresentable parts made canonical (NaN -> the canonical NaN, a Character outside
 *   Unicode -> U+FFFD); absent values and String tails are zeroed.
 * - Exact (4d): the rawBits sidecar collected from the original under the codec's capabilities has an
 *   entry for exactly the values made canonical; each entry's path and bits, as text, read back
 *   (hamr_rawbits_add over the decoded value) to the same entry; applied to the decoded value, it
 *   gives a value hamr_desc_equal to the original; storage of hamr_rawbits_max entries suffices, and
 *   one fewer than needed is ERR_FULL.
 * - Framing: two records back to back decode with allow_trailing, consumed at the first's end;
 *   without it the second is ERR_TRAILING; every proper prefix of a record is an error.
 * - Mutation fuzz: random byte edits never crash or trip a sanitizer; an accepted mutant
 *   re-encodes and decodes to an equal value. */
#include <float.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_gumbox_desc.h"
#include "hamr_gumbox_sergen_json.h"
#include "hamr_rawbits.h"
#include "hamr_codec_cbor.h"

static int failures = 0;
static long checks = 0;

#define EXPECT(c, ...) do { checks++; if (!(c)) { if (failures < 20) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } failures++; } } while (0)

static uint64_t rng = 0x9E3779B97F4A7C15u;

static uint64_t next(void) {
  rng ^= rng << 13;
  rng ^= rng >> 7;
  rng ^= rng << 17;
  return rng;
}

static uint32_t below(uint32_t n) {
  return n == 0 ? 0 : (uint32_t) (next() % n);
}

static const uint32_t char_edges[] = {0, 0x7F, 0xFF, 0xFE, 0x80, '"', '\\', '/', 0x08, 0x1F, 0xD800, 0xDBFF, 0xDC00, 0xDFFF,
                                      0xFFFD, 0xFFFF, 0x10000, 0x1F600, 0x10FFFF, 0x110000, 0xFFFFFFFFu};

static const uint32_t f32_edges[] = {0x00000000u, 0x80000000u, 0x7f800000u, 0xff800000u, 0x7fc00000u, 0xffc00000u,
                                     0x7f800001u, 0x7fc00001u, 0xffffffffu, 0x00000001u, 0x80000001u, 0x00800000u,
                                     0x7f7fffffu, 0xff7fffffu, 0x3f800000u, 0x3dcccccdu};

static const uint64_t f64_edges[] = {0x0000000000000000u, 0x8000000000000000u, 0x7ff0000000000000u, 0xfff0000000000000u,
                                     0x7ff8000000000000u, 0xfff8000000000000u, 0x7ff0000000000001u, 0x7ff8000000000001u,
                                     0xffffffffffffffffu, 0x0000000000000001u, 0x8000000000000001u, 0x0010000000000000u,
                                     0x7fefffffffffffffu, 0xffefffffffffffffu, 0x3ff0000000000000u, 0x3fb999999999999au};

/* a code point for a String: printable, escapes, U+0080..U+00FF, BMP, supplementary (no surrogates) */
static uint32_t string_cp(void) {
  switch (below(8)) {
    case 0: return 0x20u + below(0x5F);
    case 1: return below(0x20);
    case 2: { static const uint32_t e[] = {'"', '\\', '/', 0x7F}; return e[below(4)]; }
    case 3: return 0x80u + below(0x80);
    case 4: { uint32_t c = 0x100u + below(0xFF00); return (c >= 0xD800 && c <= 0xDFFF) ? 0xE000u : c; }
    case 5: return 0x10000u + below(0x100000);
    default: return 'a' + below(26);
  }
}

static size_t put_utf8(uint32_t c, uint8_t *b) {
  if (c < 0x80u) { b[0] = (uint8_t) c; return 1; }
  if (c < 0x800u) { b[0] = (uint8_t) (0xC0u | (c >> 6)); b[1] = (uint8_t) (0x80u | (c & 0x3Fu)); return 2; }
  if (c < 0x10000u) {
    b[0] = (uint8_t) (0xE0u | (c >> 12)); b[1] = (uint8_t) (0x80u | ((c >> 6) & 0x3Fu)); b[2] = (uint8_t) (0x80u | (c & 0x3Fu));
    return 3;
  }
  b[0] = (uint8_t) (0xF0u | (c >> 18)); b[1] = (uint8_t) (0x80u | ((c >> 12) & 0x3Fu));
  b[2] = (uint8_t) (0x80u | ((c >> 6) & 0x3Fu)); b[3] = (uint8_t) (0x80u | (c & 0x3Fu));
  return 4;
}

static void fill(const hamr_desc *d, uint8_t *v) {
  bool edge = below(3) == 0;
  switch (d->kind) {
    case HAMR_K_BOOL: v[0] = (uint8_t) below(2); break;
    case HAMR_K_CHAR: {
      uint32_t c = edge ? char_edges[below(sizeof char_edges / sizeof char_edges[0])] : (uint32_t) next();
      if (below(2) == 0) c = 0x20u + below(0x5F);
      memcpy(v, &c, 4);
      break;
    }
    case HAMR_K_S8: case HAMR_K_S16: case HAMR_K_S32: case HAMR_K_S64:
    case HAMR_K_U8: case HAMR_K_U16: case HAMR_K_U32: case HAMR_K_U64: {
      uint64_t x = next();
      if (edge) {
        switch (below(4)) {
          case 0: x = 0; break;
          case 1: x = UINT64_MAX; break;                      /* -1, or the unsigned maximum */
          case 2: x = (uint64_t) 1 << (8 * d->size - 1); break;     /* the signed minimum */
          default: x = ((uint64_t) 1 << (8 * d->size - 1)) - 1u; break; /* the signed maximum */
        }
      }
      memcpy(v, &x, d->size); /* little-endian hosts: the low bytes */
      break;
    }
    case HAMR_K_F32: {
      uint32_t b = edge ? f32_edges[below(sizeof f32_edges / sizeof f32_edges[0])] : (uint32_t) next();
      memcpy(v, &b, 4);
      break;
    }
    case HAMR_K_F64: {
      uint64_t b = edge ? f64_edges[below(sizeof f64_edges / sizeof f64_edges[0])] : next();
      memcpy(v, &b, 8);
      break;
    }
    case HAMR_K_STRING: {
      uint32_t target = edge ? d->capacity : below(d->capacity + 1);
      uint32_t len = 0;
      uint8_t *bytes = v + d->bytes_offset;
      for (;;) {
        uint8_t b[4];
        size_t k = put_utf8(string_cp(), b);
        if (len + k > target) break;
        memcpy(bytes + len, b, k);
        len += (uint32_t) k;
      }
      for (uint32_t i = len; i < d->capacity; i++) bytes[i] = (uint8_t) next(); /* garbage past the length */
      memcpy(v, &len, 4);
      break;
    }
    case HAMR_K_ENUM: { uint32_t e = below(d->n_names); memcpy(v, &e, 4); break; }
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        bool present = true;
        if (f->present_offset != HAMR_DESC_NO_STORAGE) {
          present = below(2) == 0;
          v[f->present_offset] = present ? 1 : 0;
        }
        if (f->offset == HAMR_DESC_NO_STORAGE) continue;
        if (present) {
          fill(f->type, v + f->offset);
        } else {
          for (uint32_t j = 0; j < f->type->size; j++) v[f->offset + j] = (uint8_t) next(); /* garbage */
        }
      }
      break;
    case HAMR_K_ARRAY:
      for (uint32_t i = 0; i < d->length; i++) fill(d->elem, v + d->elems_offset + (size_t) i * d->elem->size);
      break;
    default: break;
  }
}

/* what a codec keeps: without NAN_BITS NaNs canonical, without ANY_CHAR Characters outside Unicode U+FFFD
 * (sergen JSON has neither, the CBOR test backend both unless masked) */
static void canonical(uint32_t caps, const hamr_desc *d, uint8_t *v) {
  switch (d->kind) {
    case HAMR_K_CHAR: {
      uint32_t c; memcpy(&c, v, 4);
      if (!(caps & HAMR_CAP_ANY_CHAR) && c > 0x10FFFFu) { c = 0xFFFDu; memcpy(v, &c, 4); }
      break;
    }
    case HAMR_K_F32: {
      uint32_t b; memcpy(&b, v, 4);
      if (!(caps & HAMR_CAP_NAN_BITS) && (b & 0x7fffffffu) > 0x7f800000u) { b = 0x7fc00000u; memcpy(v, &b, 4); }
      break;
    }
    case HAMR_K_F64: {
      uint64_t b; memcpy(&b, v, 8);
      if (!(caps & HAMR_CAP_NAN_BITS) && (b & 0x7fffffffffffffffu) > 0x7ff0000000000000u) { b = 0x7ff8000000000000u; memcpy(v, &b, 8); }
      break;
    }
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->present_offset != HAMR_DESC_NO_STORAGE && v[f->present_offset] == 0) continue;
        if (f->offset != HAMR_DESC_NO_STORAGE) canonical(caps, f->type, v + f->offset);
      }
      break;
    case HAMR_K_ARRAY:
      for (uint32_t i = 0; i < d->length; i++) canonical(caps, d->elem, v + d->elems_offset + (size_t) i * d->elem->size);
      break;
    default: break;
  }
}

/* absent values and String bytes past the length are zero */
static bool zeroed(const hamr_desc *d, const uint8_t *v) {
  switch (d->kind) {
    case HAMR_K_STRING: {
      uint32_t len; memcpy(&len, v, 4);
      for (uint32_t i = len; i < d->capacity; i++) if (v[d->bytes_offset + i] != 0) return false;
      return true;
    }
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->offset == HAMR_DESC_NO_STORAGE) continue;
        if (f->present_offset != HAMR_DESC_NO_STORAGE && v[f->present_offset] == 0) {
          for (uint32_t j = 0; j < f->type->size; j++) if (v[f->offset + j] != 0) return false;
        } else if (!zeroed(f->type, v + f->offset)) {
          return false;
        }
      }
      return true;
    case HAMR_K_ARRAY:
      for (uint32_t i = 0; i < d->length; i++) if (!zeroed(d->elem, v + d->elems_offset + (size_t) i * d->elem->size)) return false;
      return true;
    default: return true;
  }
}

static size_t encode(const hamr_codec *c, const hamr_desc *d, const void *v, uint8_t *buf, size_t cap) {
  hamr_buffer_writer b;
  hamr_writer w = hamr_buffer_writer_init(&b, buf, cap);
  hamr_codec_error err;
  hamr_codec_status s = hamr_codec_encode(c, d, v, &w, &err);
  EXPECT(s == HAMR_CODEC_OK, "%s: encode: %u %s at %s", d->name, (unsigned) s, err.message ? err.message : "", err.path);
  return b.len;
}

/* decode an exact-length copy (ASan: any read past it is caught) */
static hamr_codec_status decode(const hamr_codec *c, const hamr_desc *d, const uint8_t *text, size_t len, bool trailing,
                                size_t *consumed, uint8_t *out, hamr_codec_error *err) {
  uint8_t *span = (uint8_t *) malloc(len > 0 ? len : 1);
  memcpy(span, text, len);
  memset(out, 0xAA, d->size); /* garbage: the decoder must write or zero every byte it is responsible for */
  hamr_codec_status s = hamr_codec_decode(c, d, span, len, trailing, consumed, out, err);
  free(span);
  return s;
}

/* the values a canonical copy changed: those the sidecar must cover */
static uint32_t changed(const hamr_desc *d, const uint8_t *a, const uint8_t *b) {
  switch (d->kind) {
    case HAMR_K_CHAR: case HAMR_K_F32: return memcmp(a, b, 4) != 0;
    case HAMR_K_F64: return memcmp(a, b, 8) != 0;
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER: {
      uint32_t n = 0;
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->offset == HAMR_DESC_NO_STORAGE || (f->present_offset != HAMR_DESC_NO_STORAGE && a[f->present_offset] == 0)) continue;
        n += changed(f->type, a + f->offset, b + f->offset);
      }
      return n;
    }
    case HAMR_K_ARRAY: {
      uint32_t n = 0;
      for (uint32_t i = 0; i < d->length; i++) n += changed(d->elem, a + d->elems_offset + (size_t) i * d->elem->size, b + d->elems_offset + (size_t) i * d->elem->size);
      return n;
    }
    default: return 0;
  }
}

/* 4d: the sidecar makes the round trip exact */
static void exact(const hamr_codec *c, const hamr_desc *d, const uint8_t *v, const uint8_t *want, uint8_t *got) {
  uint32_t max = hamr_rawbits_max(d);
  hamr_rawbits_entry *es = (hamr_rawbits_entry *) malloc((max + 1) * sizeof *es);
  hamr_rawbits_entry *es2 = (hamr_rawbits_entry *) malloc((max + 1) * sizeof *es2);
  hamr_rawbits s, s2;
  hamr_codec_error err;
  hamr_rawbits_init(&s, es, max);
  hamr_codec_status st = hamr_rawbits_collect(c->caps, d, v, &s, &err);
  EXPECT(st == HAMR_CODEC_OK, "%s: collect: %u %s", d->name, (unsigned) st, err.message ? err.message : "");
  uint32_t k = changed(d, v, want);
  EXPECT(s.n == k, "%s: %zu sidecar entries for %u values made canonical", d->name, s.n, (unsigned) k);
  /* text and back */
  hamr_rawbits_init(&s2, es2, max);
  for (size_t i = 0; i < s.n; i++) {
    char p[HAMR_CODEC_PATH_MAX], h[HAMR_RAWBITS_HEX_BUF];
    size_t pn = 0;
    bool ok = hamr_rawbits_path(d, &s.entries[i], p, sizeof p, &pn);
    EXPECT(ok && pn == strlen(p) && pn > 0, "%s: an entry has no path", d->name);
    size_t hn = hamr_rawbits_hex(&s.entries[i], h);
    EXPECT(hn == strlen(h) && hn == (s.entries[i].kind == HAMR_K_F64 ? 18u : 10u), "%s: hex %s", d->name, h);
    st = hamr_rawbits_add(c->caps, d, got, p, pn, h, hn, &s2, &err);
    EXPECT(st == HAMR_CODEC_OK, "%s: add %s %s: %u %s", d->name, p, h, (unsigned) st, err.message ? err.message : "");
    if (st != HAMR_CODEC_OK) break;
    const hamr_rawbits_entry *a = &s.entries[i], *b = &s2.entries[s2.n - 1];
    EXPECT(a->ordinal == b->ordinal && a->offset == b->offset && a->kind == b->kind && a->bits == b->bits, "%s: %s reads back differently", d->name, p);
    EXPECT(i == 0 || s.entries[i - 1].ordinal < a->ordinal, "%s: entries out of walk order", d->name);
  }
  st = hamr_rawbits_apply(d, got, &s2, &err);
  EXPECT(st == HAMR_CODEC_OK, "%s: apply: %u", d->name, (unsigned) st);
  EXPECT(hamr_desc_equal(d, v, got), "%s: the value with its sidecar applied differs from the original", d->name);
  /* one entry fewer than needed is full */
  if (s.n > 0) {
    hamr_rawbits_init(&s2, es2, s.n - 1);
    st = hamr_rawbits_collect(c->caps, d, v, &s2, &err);
    EXPECT(st == HAMR_CODEC_ERR_FULL && err.kind == st && err.path[0] != '\0' && s2.n == s.n - 1, "%s: a short sidecar: %u", d->name, (unsigned) st);
  }
  /* under every capability, nothing is needed */
  hamr_rawbits_init(&s2, es2, max);
  st = hamr_rawbits_collect(HAMR_CAP_NAN_BITS | HAMR_CAP_ANY_CHAR, d, v, &s2, &err);
  EXPECT(st == HAMR_CODEC_OK && s2.n == 0, "%s: entries under every capability", d->name);
  free(es);
  free(es2);
}

/* one codec's round trips over d; label names it; pretty: its records are separated by a line end; text:
 * whitespace may follow a record */
static void roundtrip(const hamr_desc *d, const hamr_codec *cp, const char *label, bool pretty, bool text_codec, int iterations) {
  hamr_codec c = *cp;
  size_t max = hamr_codec_max_size(&c, d);
  uint8_t *v = (uint8_t *) calloc(1, d->size);
  uint8_t *want = (uint8_t *) calloc(1, d->size);
  uint8_t *got = (uint8_t *) calloc(1, d->size);
  uint8_t *again = (uint8_t *) calloc(1, d->size);
  uint8_t *text = (uint8_t *) malloc(2 * max + 4); /* two records and a line end, or one and four whitespace bytes */
  uint8_t *text2 = (uint8_t *) malloc(max + 1);
  hamr_codec_error err;
  for (int it = 0; it < iterations && failures == 0; it++) {
    fill(d, v);
    memcpy(want, v, d->size);
    canonical(c.caps, d, want);
    size_t n = encode(&c, d, v, text, max);
    size_t consumed = 0;
    hamr_codec_status s = decode(&c, d, text, n, false, &consumed, got, &err);
    EXPECT(s == HAMR_CODEC_OK, "%s %s: decode: %u %s at offset %zu, %s:\n%.*s", d->name, label,
           (unsigned) s, err.message ? err.message : "", err.offset, err.path, (int) n, text);
    if (s != HAMR_CODEC_OK) break;
    EXPECT(consumed == n, "%s: consumed %zu of %zu", d->name, consumed, n);
    EXPECT(hamr_desc_equal(d, want, got), "%s %s: the decoded value differs:\n%.*s", d->name, label, (int) n, text);
    EXPECT(zeroed(d, got), "%s: an absent value or a String tail not zeroed", d->name);
    exact(&c, d, v, want, got);
    /* the decoded value encodes to the same text */
    size_t n2 = encode(&c, d, got, text2, max);
    EXPECT(n2 == n && memcmp(text, text2, n) == 0, "%s: re-encoding differs", d->name);
    /* framing: two records; a second record without allow_trailing; trailing whitespace */
    memcpy(text + n, pretty ? "\n" : "", pretty ? 1 : 0);
    size_t gap = pretty ? 1 : 0;
    memcpy(text + n + gap, text, n);
    s = decode(&c, d, text, 2 * n + gap, true, &consumed, again, &err);
    EXPECT(s == HAMR_CODEC_OK && consumed == n && hamr_desc_equal(d, want, again), "%s: framed decode: %u, consumed %zu of %zu",
           d->name, (unsigned) s, consumed, n);
    s = decode(&c, d, text, 2 * n + gap, false, NULL, again, &err);
    EXPECT(s == HAMR_CODEC_ERR_TRAILING, "%s: a second record without allow_trailing: %u", d->name, (unsigned) s);
    memcpy(text + n, " \t\r\n", 4);
    s = decode(&c, d, text, n + 4, false, NULL, again, NULL);
    EXPECT(text_codec ? s == HAMR_CODEC_OK : s == HAMR_CODEC_ERR_TRAILING, "%s %s: trailing whitespace: %u", d->name, label, (unsigned) s);
    /* every proper prefix fails (the first few values: quadratic) */
    if (it < 3) {
      for (size_t k = 0; k < n; k++) {
        s = decode(&c, d, text, k, false, NULL, again, &err);
        EXPECT(s != HAMR_CODEC_OK, "%s: a prefix of %zu of %zu bytes decoded", d->name, k, n);
      }
    }
    /* mutation fuzz: edit a byte, insert or delete one; never a crash; an accepted mutant is stable */
    for (int m = 0; m < 40; m++) {
      size_t len = n;
      memcpy(text2, text, n);
      size_t at = below((uint32_t) n);
      static const uint8_t pool[] = {'{', '}', '[', ']', ',', ':', '"', '\\', ' ', '-', '+', '.', 'e', '0', '1', '9', 'N', 'u', 0x00, 0x7F, 0xC3, 0xFF};
      uint8_t b = below(2) ? pool[below(sizeof pool)] : (uint8_t) next();
      switch (below(3)) {
        case 0: text2[at] = b; break;
        case 1: if (len < max) { memmove(text2 + at + 1, text2 + at, len - at); text2[at] = b; len++; } break;
        default: memmove(text2 + at, text2 + at + 1, len - at - 1); len--; break;
      }
      s = decode(&c, d, text2, len, false, NULL, got, &err);
      if (s == HAMR_CODEC_OK) {
        uint8_t *t3 = (uint8_t *) malloc(max + 1);
        size_t n3 = encode(&c, d, got, t3, max);
        s = decode(&c, d, t3, n3, false, NULL, again, &err);
        EXPECT(s == HAMR_CODEC_OK && hamr_desc_equal(d, got, again), "%s: an accepted mutant is not stable", d->name);
        /* a binary codec's profile is canonical: an accepted input is what its value encodes to */
        EXPECT(text_codec || (n3 == len && memcmp(t3, text2, len) == 0), "%s %s: an accepted mutant is not canonical", d->name, label);
        free(t3);
      } else {
        EXPECT(err.kind == s && err.message != NULL && err.offset <= len, "%s: a rejected mutant's error", d->name);
      }
    }
  }
  free(v); free(want); free(got); free(again); free(text); free(text2);
}

int main(void) {
  int roots = 0;
  for (uint32_t i = 0; i < HAMR_GUMBOX_DESC_COUNT; i++) {
    const hamr_desc *d = hamr_gumbox_descs[i];
    if (d->kind != HAMR_K_CONTAINER) continue;
    roots++;
    hamr_sergen_json_options compact = {false}, pretty = {true};
    hamr_codec sc = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &compact);
    hamr_codec sp = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &pretty);
    roundtrip(d, &sc, "sergen compact", false, true, 150);
    roundtrip(d, &sp, "sergen pretty", true, true, 50);
    /* 4d-2: the CBOR test backend, exact, and with each capability masked (the sidecar covers the other) */
    hamr_cbor_options all = {0}, no_nan = {HAMR_CAP_NAN_BITS}, no_char = {HAMR_CAP_ANY_CHAR};
    hamr_codec ca = hamr_cbor_codec(&all), cn = hamr_cbor_codec(&no_nan), cc = hamr_cbor_codec(&no_char);
    roundtrip(d, &ca, "cbor", false, false, 100);
    roundtrip(d, &cn, "cbor without NAN_BITS", false, false, 40);
    roundtrip(d, &cc, "cbor without ANY_CHAR", false, false, 40);
  }
  printf("round trips of %d containers (sergen JSON compact and pretty, CBOR exact and masked), framing, prefixes, mutation fuzz: %ld checks; %d failures\n", roots, checks, failures);
  return failures == 0 ? 0 : 1;
}
