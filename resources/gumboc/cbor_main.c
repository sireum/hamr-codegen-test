/* 4d check: the test CBOR backend (hamr_codec_cbor.h) against golden bytes written by hand, most from
 * RFC 8949 Appendix A (a round trip through one implementation can hide a shared error), on hand-written
 * descriptors: integers of every width and both signs at the head boundaries, each float width (never
 * shortened; a NaN with a payload, a signaling NaN, negative zero, the infinities), Booleans, Strings
 * (RFC A's text strings), a Character outside Unicode (and U+FFFD under a codec without ANY_CHAR), an
 * enum by name, a record as a map ({"a": 1, "b": [2, 3]}, RFC A), options (absent, present, a pure
 * event) and art.Empty. Each golden decodes back to the value (hamr_desc_equal).
 * Then the strict reader: heads not in their shortest form, indefinite lengths, other major types, a
 * half or wrong-width float, integers and Characters out of range, invalid UTF-8, over capacity, an
 * unknown enum name, a missing, extra, renamed or reordered field, arrays and options of the wrong
 * length, trailing input, every truncation; under masked capabilities a non-canonical NaN and a
 * Character outside Unicode. max_size against hand-computed sizes. C11 under ASan and UBSan. */
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_codec_cbor.h"

typedef struct { uint32_t len; uint8_t bytes[8]; } Str;
typedef struct { int32_t elems[2]; } A2;
typedef struct { int32_t a; A2 b; } AB;
typedef struct { float x; uint32_t m; } Rec;
typedef struct { bool ev_present; bool er_present; Rec er; bool ei_present; int8_t ei; Str s; double g; } Cont;

#define NS HAMR_DESC_NO_STORAGE
extern const hamr_desc D_S8, D_S16, D_S32, D_S64, D_U8, D_U16, D_U32, D_U64, D_F32, D_F64, D_B, D_CHR, D_STR, D_MODE, D_A2, D_AB,
  D_EMP, D_REC, D_C;
static const char *const modes[] = {"Idle", "Stop", "\xCE\xA9"};
const hamr_desc D_S8 = {.id = 0, .kind = HAMR_K_S8, .name = "S8", .size = 1};
const hamr_desc D_S16 = {.id = 1, .kind = HAMR_K_S16, .name = "S16", .size = 2};
const hamr_desc D_S32 = {.id = 2, .kind = HAMR_K_S32, .name = "S32", .size = 4};
const hamr_desc D_S64 = {.id = 3, .kind = HAMR_K_S64, .name = "S64", .size = 8};
const hamr_desc D_U8 = {.id = 4, .kind = HAMR_K_U8, .name = "U8", .size = 1};
const hamr_desc D_U16 = {.id = 5, .kind = HAMR_K_U16, .name = "U16", .size = 2};
const hamr_desc D_U32 = {.id = 6, .kind = HAMR_K_U32, .name = "U32", .size = 4};
const hamr_desc D_U64 = {.id = 7, .kind = HAMR_K_U64, .name = "U64", .size = 8};
const hamr_desc D_F32 = {.id = 8, .kind = HAMR_K_F32, .name = "F32", .size = 4};
const hamr_desc D_F64 = {.id = 9, .kind = HAMR_K_F64, .name = "F64", .size = 8};
const hamr_desc D_B = {.id = 10, .kind = HAMR_K_BOOL, .name = "B", .size = 1};
const hamr_desc D_CHR = {.id = 11, .kind = HAMR_K_CHAR, .name = "C", .size = 4};
const hamr_desc D_STR = {.id = 12, .kind = HAMR_K_STRING, .name = "String", .size = sizeof(Str), .capacity = 8, .bytes_offset = offsetof(Str, bytes)};
const hamr_desc D_MODE = {.id = 13, .kind = HAMR_K_ENUM, .name = "Mode", .size = 4, .n_names = 3, .names = modes};
const hamr_desc D_A2 = {.id = 14, .kind = HAMR_K_ARRAY, .name = "A2", .size = sizeof(A2), .length = 2, .elem = &D_S32};
static const hamr_field abf[] = {{"a", &D_S32, offsetof(AB, a), NS}, {"b", &D_A2, offsetof(AB, b), NS}};
const hamr_desc D_AB = {.id = 15, .kind = HAMR_K_RECORD, .name = "AB", .size = sizeof(AB), .n_fields = 2, .fields = abf};
const hamr_desc D_EMP = {.id = 16, .kind = HAMR_K_EMPTY, .name = "Empty", .size = 0};
static const hamr_field recf[] = {{"x", &D_F32, offsetof(Rec, x), NS}, {"m", &D_MODE, offsetof(Rec, m), NS}};
const hamr_desc D_REC = {.id = 17, .kind = HAMR_K_RECORD, .name = "Rec", .size = sizeof(Rec), .n_fields = 2, .fields = recf};
static const hamr_field cf[] = {
  {"api_ev", &D_EMP, NS, offsetof(Cont, ev_present)},
  {"api_er", &D_REC, offsetof(Cont, er), offsetof(Cont, er_present)},
  {"api_ei", &D_S8, offsetof(Cont, ei), offsetof(Cont, ei_present)},
  {"s", &D_STR, offsetof(Cont, s), NS},
  {"g", &D_F64, offsetof(Cont, g), NS},
};
const hamr_desc D_C = {.id = 18, .kind = HAMR_K_CONTAINER, .name = "C", .size = sizeof(Cont), .n_fields = 5, .fields = cf,
                       .role = HAMR_ROLE_PRE};

static int failures = 0;
static int checks = 0;

#define EXPECT(c, ...) do { checks++; if (!(c)) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); failures++; } } while (0)

static size_t unhex(const char *h, uint8_t *out) {
  size_t n = 0;
  while (*h) {
    if (*h == ' ') { h++; continue; }
    unsigned x;
    sscanf(h, "%2x", &x);
    out[n++] = (uint8_t) x;
    h += 2;
  }
  return n;
}

static void hex(const uint8_t *b, size_t n, char *out) {
  for (size_t i = 0; i < n; i++) snprintf(out + 3 * i, 4, "%02x ", b[i]);
  if (n > 0) out[3 * n - 1] = '\0'; else out[0] = '\0';
}

/* decode an exact-length copy (ASan catches a read past it) */
static hamr_codec_status dec(const hamr_codec *c, const hamr_desc *d, const uint8_t *b, size_t n, bool trailing, size_t *consumed,
                             void *v, hamr_codec_error *err) {
  uint8_t *span = (uint8_t *) malloc(n > 0 ? n : 1);
  memcpy(span, b, n);
  hamr_codec_status s = hamr_codec_decode(c, d, span, n, trailing, consumed, v, err);
  free(span);
  return s;
}

/* the value encodes to exactly the golden bytes, which decode back to it */
static void golden(const hamr_codec *c, const hamr_desc *d, const void *v, const char *want) {
  uint8_t w[256], g[256], back[256];
  size_t wn = unhex(want, w);
  hamr_buffer_writer bw;
  hamr_writer wr = hamr_buffer_writer_init(&bw, g, sizeof g);
  hamr_codec_error err;
  hamr_codec_status s = hamr_codec_encode(c, d, v, &wr, &err);
  char got[800];
  hex(g, bw.len, got);
  EXPECT(s == HAMR_CODEC_OK && bw.len == wn && memcmp(g, w, wn) == 0, "%s: got %s, expected %s", d->name, got, want);
  memset(back, 0xAA, sizeof back);
  size_t consumed = 0;
  s = dec(c, d, w, wn, false, &consumed, back, &err);
  EXPECT(s == HAMR_CODEC_OK && consumed == wn, "%s %s: decode %u %s", d->name, want, (unsigned) s, err.message ? err.message : "");
  EXPECT(s != HAMR_CODEC_OK || hamr_desc_equal(d, v, back), "%s %s: decodes to another value", d->name, want);
  /* every truncation is an error; a writer one byte short is full */
  for (size_t k = 0; k < wn; k++) EXPECT(dec(c, d, w, k, false, NULL, back, &err) != HAMR_CODEC_OK, "%s: %zu of %zu bytes decoded", d->name, k, wn);
  if (wn > 0) {
    hamr_writer w2 = hamr_buffer_writer_init(&bw, g, wn - 1);
    EXPECT(hamr_codec_encode(c, d, v, &w2, &err) == HAMR_CODEC_ERR_FULL, "%s: a short writer", d->name);
  }
}

/* the bytes decode to the status (and the error's kind agrees, its offset within the input) */
static void bad(const hamr_codec *c, const hamr_desc *d, const char *in, hamr_codec_status want) {
  uint8_t b[256], v[256];
  size_t n = unhex(in, b);
  hamr_codec_error err;
  hamr_codec_status s = dec(c, d, b, n, false, NULL, v, &err);
  EXPECT(s == want && err.kind == want && err.offset <= n && err.message != NULL, "%s %s: got %u (%s), expected %u", d->name, in,
         (unsigned) s, err.message ? err.message : "-", (unsigned) want);
}

static void goldens(const hamr_codec *c) {
  /* RFC 8949 Appendix A, integers */
  uint64_t u;
  int64_t s;
  int32_t s32;
  int16_t s16;
  int8_t s8;
  uint8_t u8;
  uint16_t u16;
  uint32_t u32;
  u = 0; golden(c, &D_U64, &u, "00");
  u = 1; golden(c, &D_U64, &u, "01");
  u = 10; golden(c, &D_U64, &u, "0a");
  u = 23; golden(c, &D_U64, &u, "17");
  u = 24; golden(c, &D_U64, &u, "18 18");
  u = 25; golden(c, &D_U64, &u, "18 19");
  u = 100; golden(c, &D_U64, &u, "18 64");
  u = 1000; golden(c, &D_U64, &u, "19 03 e8");
  u = 1000000; golden(c, &D_U64, &u, "1a 00 0f 42 40");
  u = 1000000000000u; golden(c, &D_U64, &u, "1b 00 00 00 e8 d4 a5 10 00");
  u = UINT64_MAX; golden(c, &D_U64, &u, "1b ff ff ff ff ff ff ff ff");
  s = -1; golden(c, &D_S64, &s, "20");
  s = -10; golden(c, &D_S64, &s, "29");
  s = -100; golden(c, &D_S64, &s, "38 63");
  s = -1000; golden(c, &D_S64, &s, "39 03 e7");
  s = INT64_MIN; golden(c, &D_S64, &s, "3b 7f ff ff ff ff ff ff ff");
  s = INT64_MAX; golden(c, &D_S64, &s, "1b 7f ff ff ff ff ff ff ff");
  s32 = -24; golden(c, &D_S32, &s32, "37");
  s32 = -25; golden(c, &D_S32, &s32, "38 18");
  s32 = INT32_MIN; golden(c, &D_S32, &s32, "3a 7f ff ff ff");
  s16 = -32768; golden(c, &D_S16, &s16, "39 7f ff");
  s16 = 256; golden(c, &D_S16, &s16, "19 01 00");
  s8 = -128; golden(c, &D_S8, &s8, "38 7f");
  s8 = 127; golden(c, &D_S8, &s8, "18 7f");
  u8 = 255; golden(c, &D_U8, &u8, "18 ff");
  u16 = 65535; golden(c, &D_U16, &u16, "19 ff ff");
  u32 = 65536; golden(c, &D_U32, &u32, "1a 00 01 00 00");
  /* floats: RFC A's, at our fixed widths (100000.0 and 3.4028234663852886e+38 are its F32 examples) */
  float f;
  double g;
  uint32_t fb;
  uint64_t gb;
  f = 100000.0f; golden(c, &D_F32, &f, "fa 47 c3 50 00");
  f = 3.4028234663852886e+38f; golden(c, &D_F32, &f, "fa 7f 7f ff ff");
  f = 0.0f; golden(c, &D_F32, &f, "fa 00 00 00 00"); /* never shortened to a half (f9 00 00) */
  f = 1.5f; golden(c, &D_F32, &f, "fa 3f c0 00 00");
  fb = 0x80000000u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa 80 00 00 00");
  fb = 0x7f800000u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa 7f 80 00 00");
  fb = 0x7fc00000u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa 7f c0 00 00");
  fb = 0x7fc00001u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa 7f c0 00 01");
  fb = 0x7f800001u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa 7f 80 00 01");
  fb = 0xffc00000u; memcpy(&f, &fb, 4); golden(c, &D_F32, &f, "fa ff c0 00 00");
  g = 1.1; golden(c, &D_F64, &g, "fb 3f f1 99 99 99 99 99 9a");
  g = 1.0e+300; golden(c, &D_F64, &g, "fb 7e 37 e4 3c 88 00 75 9c");
  g = -4.1; golden(c, &D_F64, &g, "fb c0 10 66 66 66 66 66 66");
  g = 1.0; golden(c, &D_F64, &g, "fb 3f f0 00 00 00 00 00 00");
  gb = 0xfff0000000000000u; memcpy(&g, &gb, 8); golden(c, &D_F64, &g, "fb ff f0 00 00 00 00 00 00");
  gb = 0x7ff0000000000001u; memcpy(&g, &gb, 8); golden(c, &D_F64, &g, "fb 7f f0 00 00 00 00 00 01");
  gb = 0xfff8000000000000u; memcpy(&g, &gb, 8); golden(c, &D_F64, &g, "fb ff f8 00 00 00 00 00 00");
  /* Booleans, Characters */
  bool b = false; golden(c, &D_B, &b, "f4");
  b = true; golden(c, &D_B, &b, "f5");
  uint32_t ch = 'a'; golden(c, &D_CHR, &ch, "18 61");
  ch = 0x10FFFF; golden(c, &D_CHR, &ch, "1a 00 10 ff ff");
  ch = 0x110000; golden(c, &D_CHR, &ch, "1a 00 11 00 00");
  ch = 0xFFFFFFFFu; golden(c, &D_CHR, &ch, "1a ff ff ff ff");
  ch = 0xD800; golden(c, &D_CHR, &ch, "19 d8 00");
  /* Strings: RFC A's text strings */
  Str st;
  memset(&st, 0, sizeof st);
  golden(c, &D_STR, &st, "60");
  st.len = 1; memcpy(st.bytes, "a", 1); golden(c, &D_STR, &st, "61 61");
  memset(&st, 0, sizeof st); st.len = 4; memcpy(st.bytes, "IETF", 4); golden(c, &D_STR, &st, "64 49 45 54 46");
  memset(&st, 0, sizeof st); st.len = 2; memcpy(st.bytes, "\"\\", 2); golden(c, &D_STR, &st, "62 22 5c");
  memset(&st, 0, sizeof st); st.len = 2; memcpy(st.bytes, "\xc3\xbc", 2); golden(c, &D_STR, &st, "62 c3 bc");
  memset(&st, 0, sizeof st); st.len = 3; memcpy(st.bytes, "\xe6\xb0\xb4", 3); golden(c, &D_STR, &st, "63 e6 b0 b4");
  memset(&st, 0, sizeof st); st.len = 4; memcpy(st.bytes, "\xf0\x90\x85\x91", 4); golden(c, &D_STR, &st, "64 f0 90 85 91");
  memset(&st, 0, sizeof st); st.len = 8; memcpy(st.bytes, "abcdefgh", 8); golden(c, &D_STR, &st, "68 61 62 63 64 65 66 67 68");
  memset(&st, 0, sizeof st); st.len = 1; golden(c, &D_STR, &st, "61 00");
  /* an enum by name; Empty; RFC A's {"a": 1, "b": [2, 3]} */
  uint32_t m = 0; golden(c, &D_MODE, &m, "64 49 64 6c 65");
  m = 2; golden(c, &D_MODE, &m, "62 ce a9");
  golden(c, &D_EMP, NULL, "a0");
  AB ab = {1, {{2, 3}}};
  golden(c, &D_AB, &ab, "a2 61 61 01 61 62 82 02 03");
  /* a container: a pure event, an option of a record, an option of an S8, a String, an F64 */
  Cont v;
  memset(&v, 0, sizeof v);
  v.ev_present = true; v.er_present = true; v.er.x = 1.5f; v.er.m = 1; v.ei_present = false; v.s.len = 1; v.s.bytes[0] = 'z'; v.g = 1.0;
  golden(c, &D_C, &v,
         "a5"
         " 66 61 70 69 5f 65 76  81 a0"                                 /* "api_ev": [{}] */
         " 66 61 70 69 5f 65 72  81 a2 61 78 fa 3f c0 00 00 61 6d 64 53 74 6f 70" /* "api_er": [{"x": 1.5, "m": "Stop"}] */
         " 66 61 70 69 5f 65 69  80"                                    /* "api_ei": [] */
         " 61 73 61 7a"                                                 /* "s": "z" */
         " 61 67 fb 3f f0 00 00 00 00 00 00");                          /* "g": 1.0 */
  v.ev_present = false; v.er_present = false; memset(&v.er, 0, sizeof v.er); v.ei_present = true; v.ei = -1;
  golden(c, &D_C, &v,
         "a5 66 61 70 69 5f 65 76 80 66 61 70 69 5f 65 72 80 66 61 70 69 5f 65 69 81 20 61 73 61 7a 61 67 fb 3f f0 00 00 00 00 00 00");
}

static void masked(void) {
  hamr_cbor_options on = {HAMR_CAP_NAN_BITS}, oc = {HAMR_CAP_ANY_CHAR};
  hamr_codec cn = hamr_cbor_codec(&on), cc = hamr_cbor_codec(&oc);
  EXPECT(cn.caps == (HAMR_CAP_ANY_CHAR | HAMR_CAP_NO_ALLOC) && cc.caps == (HAMR_CAP_NAN_BITS | HAMR_CAP_NO_ALLOC), "masked caps");
  /* written as placeholders: the canonical NaN, U+FFFD */
  uint8_t g[16];
  hamr_buffer_writer bw;
  float f;
  uint32_t fb = 0xffc00001u;
  memcpy(&f, &fb, 4);
  hamr_writer w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(&cn, &D_F32, &f, &w, NULL) == HAMR_CODEC_OK && bw.len == 5 && memcmp(g, "\xfa\x7f\xc0\x00\x00", 5) == 0,
         "a NaN without NAN_BITS");
  double d;
  uint64_t db = 0x7ff0000000000001u;
  memcpy(&d, &db, 8);
  w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(&cn, &D_F64, &d, &w, NULL) == HAMR_CODEC_OK && bw.len == 9 && memcmp(g, "\xfb\x7f\xf8\0\0\0\0\0\0", 9) == 0,
         "an F64 NaN without NAN_BITS");
  uint32_t ch = 0x110000;
  w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(&cc, &D_CHR, &ch, &w, NULL) == HAMR_CODEC_OK && bw.len == 3 && memcmp(g, "\x19\xff\xfd", 3) == 0,
         "a Character without ANY_CHAR");
  /* the other kind is kept */
  w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(&cc, &D_F32, &f, &w, NULL) == HAMR_CODEC_OK && memcmp(g, "\xfa\xff\xc0\x00\x01", 5) == 0, "a NaN under NAN_BITS");
  w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(&cn, &D_CHR, &ch, &w, NULL) == HAMR_CODEC_OK && memcmp(g, "\x1a\x00\x11\x00\x00", 5) == 0, "a Character under ANY_CHAR");
  /* read: what the codec does not hold is refused; the placeholders read */
  bad(&cn, &D_F32, "fa 7f c0 00 01", HAMR_CODEC_ERR_RANGE);
  bad(&cn, &D_F32, "fa ff c0 00 00", HAMR_CODEC_ERR_RANGE);
  bad(&cn, &D_F64, "fb 7f f0 00 00 00 00 00 01", HAMR_CODEC_ERR_RANGE);
  bad(&cc, &D_CHR, "1a 00 11 00 00", HAMR_CODEC_ERR_RANGE);
  bad(&cn, &D_F64, "fb ff f8 00 00 00 00 00 00", HAMR_CODEC_ERR_RANGE); /* the negative canonical NaN */
  ch = 0x10FFFF; golden(&cc, &D_CHR, &ch, "1a 00 10 ff ff");            /* the last code point is held */
  f = 0; fb = 0x7fc00000u; memcpy(&f, &fb, 4);
  golden(&cn, &D_F32, &f, "fa 7f c0 00 00");
  ch = 0xFFFD; golden(&cc, &D_CHR, &ch, "19 ff fd");
}

static void strict(const hamr_codec *c) {
  const hamr_codec_status SY = HAMR_CODEC_ERR_SYNTAX, RA = HAMR_CODEC_ERR_RANGE, ST = HAMR_CODEC_ERR_STRING, FI = HAMR_CODEC_ERR_FIELD,
                          LE = HAMR_CODEC_ERR_LENGTH, TR = HAMR_CODEC_ERR_TRAILING;
  /* heads */
  bad(c, &D_U8, "18 05", SY);
  bad(c, &D_U16, "19 00 ff", SY);
  bad(c, &D_U32, "1a 00 00 ff ff", SY);
  bad(c, &D_U64, "1b 00 00 00 00 ff ff ff ff", SY);
  bad(c, &D_S32, "38 05", SY);
  bad(c, &D_U8, "1c", SY);
  bad(c, &D_U8, "1f", SY);
  bad(c, &D_STR, "7f 61 61 ff", SY);
  bad(c, &D_A2, "9f 01 02 ff", SY);
  bad(c, &D_AB, "bf 61 61 01 ff", SY);
  bad(c, &D_STR, "41 61", SY);            /* a byte string */
  bad(c, &D_U8, "20", SY);                /* negative for an unsigned type */
  bad(c, &D_S8, "c1 01", SY);             /* a tag */
  bad(c, &D_B, "f6", SY);                 /* null */
  bad(c, &D_B, "01", SY);
  bad(c, &D_F32, "f9 7e 00", SY);         /* a half */
  bad(c, &D_F32, "fb 3f f0 00 00 00 00 00 00", SY);
  bad(c, &D_F64, "fa 3f 80 00 00", SY);
  bad(c, &D_F64, "01", SY);
  bad(c, &D_STR, "7b ff ff ff ff ff ff ff ff", SY); /* a length past the input */
  bad(c, &D_STR, "65 61", SY);
  /* ranges */
  bad(c, &D_S8, "18 80", RA);
  bad(c, &D_S8, "38 80", RA);
  bad(c, &D_S16, "19 80 00", RA);
  bad(c, &D_S16, "39 80 00", RA);
  bad(c, &D_S32, "1a 80 00 00 00", RA);
  bad(c, &D_S32, "3a 80 00 00 00", RA);
  bad(c, &D_S64, "1b 80 00 00 00 00 00 00 00", RA);
  bad(c, &D_S64, "3b 80 00 00 00 00 00 00 00", RA);
  bad(c, &D_U8, "19 01 00", RA);
  bad(c, &D_U16, "1a 00 01 00 00", RA);
  bad(c, &D_U32, "1b 00 00 00 01 00 00 00 00", RA);
  bad(c, &D_CHR, "1b 00 00 00 01 00 00 00 00", RA);
  bad(c, &D_MODE, "64 69 64 6c 65", RA); /* "idle" */
  bad(c, &D_MODE, "60", RA);
  bad(c, &D_MODE, "65 49 64 6c 65 00", RA);
  /* Strings */
  bad(c, &D_STR, "69 61 61 61 61 61 61 61 61 61", ST);
  bad(c, &D_STR, "62 c0 80", ST);         /* overlong */
  bad(c, &D_STR, "63 e0 9f bf", ST);      /* overlong, 3 bytes */
  bad(c, &D_STR, "64 f0 8f bf bf", ST);   /* overlong, 4 bytes */
  bad(c, &D_STR, "63 ed a0 80", ST);      /* a surrogate */
  bad(c, &D_STR, "64 f4 90 80 80", ST);   /* above U+10FFFF */
  bad(c, &D_STR, "61 ff", ST);
  bad(c, &D_STR, "61 80", ST);
  bad(c, &D_STR, "62 e6 b0", ST);         /* cut */
  /* structure */
  bad(c, &D_AB, "a1 61 61 01", FI);
  bad(c, &D_AB, "a3 61 61 01 61 62 82 02 03 61 63 01", FI);
  bad(c, &D_AB, "a2 61 62 82 02 03 61 61 01", FI);
  bad(c, &D_AB, "a2 61 41 01 61 62 82 02 03", FI);
  bad(c, &D_AB, "a2 62 61 61 01 61 62 82 02 03", FI);
  bad(c, &D_AB, "a2 41 61 01 61 62 82 02 03", SY);
  bad(c, &D_AB, "a2 61 61 01 61 62 81 02", LE);
  bad(c, &D_AB, "a2 61 61 01 61 62 83 02 03 04", LE);
  bad(c, &D_AB, "82 01 02", SY);
  bad(c, &D_EMP, "a1 61 61 01", FI);
  bad(c, &D_EMP, "80", SY);
  bad(c, &D_C, "a5 66 61 70 69 5f 65 76 82 a0 a0 66 61 70 69 5f 65 72 80 66 61 70 69 5f 65 69 80 61 73 60 61 67 fb 00 00 00 00 00 00 00 00", LE);
  bad(c, &D_C, "a5 66 61 70 69 5f 65 76 81 80 66 61 70 69 5f 65 72 80 66 61 70 69 5f 65 69 80 61 73 60 61 67 fb 00 00 00 00 00 00 00 00", SY);
  bad(c, &D_C, "a5 66 61 70 69 5f 65 76 a0 66 61 70 69 5f 65 72 80 66 61 70 69 5f 65 69 80 61 73 60 61 67 fb 00 00 00 00 00 00 00 00", SY);
  bad(c, &D_U8, "01 01", TR);
  bad(c, &D_AB, "a2 61 61 01 61 62 82 02 03 00", TR);
  /* framing: two records with allow_trailing */
  uint8_t two[] = {0xa2, 0x61, 0x61, 0x01, 0x61, 0x62, 0x82, 0x02, 0x03, 0xa2, 0x61, 0x61, 0x05, 0x61, 0x62, 0x82, 0x06, 0x07};
  AB ab;
  size_t consumed = 0;
  hamr_codec_error err;
  EXPECT(dec(c, &D_AB, two, sizeof two, true, &consumed, &ab, &err) == HAMR_CODEC_OK && consumed == 9 && ab.a == 1 && ab.b.elems[1] == 3,
         "framed: consumed %zu", consumed);
  /* decoding zeroes an absent value and a String's tail */
  Cont v;
  memset(&v, 0xAA, sizeof v);
  uint8_t in[64];
  size_t n = unhex("a5 66 61 70 69 5f 65 76 80 66 61 70 69 5f 65 72 80 66 61 70 69 5f 65 69 80 61 73 61 7a 61 67 fb 3f f0 00 00 00 00 00 00", in);
  EXPECT(dec(c, &D_C, in, n, false, NULL, &v, &err) == HAMR_CODEC_OK, "a container: %s", err.message ? err.message : "");
  bool zero = v.er.x == 0 && v.er.m == 0 && v.ei == 0 && v.s.len == 1 && v.s.bytes[0] == 'z';
  for (int i = 1; i < 8; i++) zero = zero && v.s.bytes[i] == 0;
  EXPECT(zero && !v.ev_present && !v.er_present && !v.ei_present, "absent values and the String tail zeroed");
}

/* the writer refuses a String that is not valid UTF-8 (4d-2 review) */
static void writer_utf8(const hamr_codec *c) {
  static const char *const bad_strings[] = {"\xff", "\xc0\x80", "\xed\xa0\x80", "\xe6\xb0", "\xf4\x90\x80\x80", "a\x80"};
  for (size_t i = 0; i < sizeof bad_strings / sizeof bad_strings[0]; i++) {
    Str st;
    memset(&st, 0, sizeof st);
    st.len = (uint32_t) strlen(bad_strings[i]);
    memcpy(st.bytes, bad_strings[i], st.len);
    uint8_t g[16];
    hamr_buffer_writer bw;
    hamr_writer w = hamr_buffer_writer_init(&bw, g, sizeof g);
    hamr_codec_error err;
    EXPECT(hamr_codec_encode(c, &D_STR, &st, &w, &err) == HAMR_CODEC_ERR_STRING && err.kind == HAMR_CODEC_ERR_STRING, "invalid UTF-8 %zu written", i);
  }
}

static void sizes(const hamr_codec *c) {
  struct { const hamr_desc *d; size_t want; } t[] = {
    {&D_S8, 2}, {&D_S16, 3}, {&D_S32, 5}, {&D_S64, 9}, {&D_U8, 2}, {&D_U16, 3}, {&D_U32, 5}, {&D_U64, 9}, {&D_F32, 5}, {&D_F64, 9},
    {&D_B, 1}, {&D_CHR, 5}, {&D_STR, 9}, {&D_MODE, 5}, {&D_A2, 11}, {&D_AB, 21}, {&D_EMP, 1},
    /* Rec: a2, "x" 2 + 5, "m" 2 + 5 = 15 */
    {&D_REC, 15},
    /* C: a5; "api_ev" 7 + [{}] 2; "api_er" 7 + 1 + 15; "api_ei" 7 + 1 + 2; "s" 2 + 9; "g" 2 + 9 = 65 */
    {&D_C, 65},
  };
  for (size_t i = 0; i < sizeof t / sizeof t[0]; i++)
    EXPECT(hamr_codec_max_size(c, t[i].d) == t[i].want, "max_size %s: %zu, expected %zu", t[i].d->name, hamr_codec_max_size(c, t[i].d), t[i].want);
  /* a worst-case container fits in exactly max_size bytes */
  Cont v;
  memset(&v, 0, sizeof v);
  v.ev_present = v.er_present = v.ei_present = true;
  v.er.m = 0;
  v.ei = -128;
  v.s.len = 8;
  memset(v.s.bytes, 'q', 8);
  uint8_t g[65];
  hamr_buffer_writer bw;
  hamr_writer w = hamr_buffer_writer_init(&bw, g, sizeof g);
  EXPECT(hamr_codec_encode(c, &D_C, &v, &w, NULL) == HAMR_CODEC_OK && bw.len == 65, "the worst case: %zu bytes", bw.len);
  /* a huge String capacity: 0 when the size does not fit */
  const hamr_desc huge = {.id = 0, .kind = HAMR_K_STRING, .name = "Huge", .size = 8, .capacity = UINT32_MAX, .bytes_offset = 4};
  const hamr_desc arr = {.id = 1, .kind = HAMR_K_ARRAY, .name = "HA", .size = 8, .length = UINT32_MAX, .elem = &huge};
  EXPECT(hamr_codec_max_size(c, &huge) == (sizeof(size_t) >= 8 ? (size_t) UINT32_MAX + 5u : 0u), "a huge String");
  EXPECT(hamr_codec_max_size(c, &arr) == 0, "an array of huge Strings");
}

int main(void) {
  hamr_codec c = hamr_cbor_codec(NULL);
  EXPECT(strcmp(c.id, "test-cbor") == 0 && c.version == 1 && c.wire == HAMR_WIRE_BINARY &&
         c.caps == (HAMR_CAP_NAN_BITS | HAMR_CAP_ANY_CHAR | HAMR_CAP_NO_ALLOC) && c.annotations == NULL, "the codec");
  goldens(&c);
  masked();
  strict(&c);
  sizes(&c);
  writer_utf8(&c);
  printf("CBOR: %d checks; %d failures\n", checks, failures);
  return failures == 0 ? 0 : 1;
}
