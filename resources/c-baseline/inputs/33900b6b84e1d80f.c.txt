/* 4d check: the rawBits sidecar (hamr_rawbits.h) on hand-written descriptors: a container with every
 * place a float or Character can be (top level, an option of a record, an array of records inside it,
 * an array of arrays, an option of a float), beside an integer, a String and a pure event.
 * - Valid entries read (hamr_rawbits_add) to the expected ordinal, offset, kind and bits, render back
 *   to the same path and hex, and apply bit for bit.
 * - Every bad entry of the plan's section 4 is ERR_RAWBITS with its message and path: malformed paths,
 *   paths to no field, out of range, to an absent option's value, a pure event, another kind or a
 *   record; entries out of walk order and duplicates; malformed or wrong-width bits; a kind the codec
 *   holds (per capability); bits the codec holds (not a NaN, the canonical NaN, a Unicode code point);
 *   a decoded value that is not the placeholder. A full sidecar is ERR_FULL.
 * - collect: entries in walk order with static ordinals, absent options skipped (their garbage never
 *   read), ERR_FULL naming the first value that did not fit; hamr_rawbits_max; hamr_rawbits_needed.
 * - apply refuses an entry outside the value; path rendering refuses a short buffer and a non-leaf.
 * - (4d-1 review) collect and add agree on every leaf's ordinal for each presence of the options; the
 *   text sizes (longest path, sum of paths) against the paths listed; a root array ([1].y); a name with
 *   '.' renders no path; ERR_FULL truncates a long path.
 * Built as C11 (designated initializers) under ASan and UBSan. */
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_rawbits.h"

typedef struct { float x; double y; } Inner;
typedef struct { Inner elems[2]; } IA;
typedef struct { float x; int32_t n; IA vals; uint32_t c; } Rec;
typedef struct { float elems[2]; } FA;
typedef struct { FA elems[3]; } FAA;
typedef struct { uint32_t len; uint8_t bytes[8]; } Str;
typedef struct {
  float f; double d; uint32_t c; bool ev_present; bool er_present; Rec er; int32_t i; Str s; FAA aa; Rec r; bool ef_present; float ef;
} Cont;

#define NS HAMR_DESC_NO_STORAGE
extern const hamr_desc D_F32, D_F64, D_CHR, D_S32, D_STR, D_EMP, D_INNER, D_IA, D_REC, D_FA, D_FAA, D_C;
const hamr_desc D_F32 = {.id = 0, .kind = HAMR_K_F32, .name = "F32", .size = 4};
const hamr_desc D_F64 = {.id = 1, .kind = HAMR_K_F64, .name = "F64", .size = 8};
const hamr_desc D_CHR = {.id = 2, .kind = HAMR_K_CHAR, .name = "C", .size = 4};
const hamr_desc D_S32 = {.id = 3, .kind = HAMR_K_S32, .name = "S32", .size = 4};
const hamr_desc D_STR = {.id = 4, .kind = HAMR_K_STRING, .name = "String", .size = sizeof(Str), .capacity = 8, .bytes_offset = offsetof(Str, bytes)};
const hamr_desc D_EMP = {.id = 5, .kind = HAMR_K_EMPTY, .name = "Empty", .size = 0};
static const hamr_field innerf[] = {{"x", &D_F32, offsetof(Inner, x), NS}, {"y", &D_F64, offsetof(Inner, y), NS}};
const hamr_desc D_INNER = {.id = 6, .kind = HAMR_K_RECORD, .name = "Inner", .size = sizeof(Inner), .n_fields = 2, .fields = innerf};
const hamr_desc D_IA = {.id = 7, .kind = HAMR_K_ARRAY, .name = "IA", .size = sizeof(IA), .length = 2, .elem = &D_INNER};
static const hamr_field recf[] = {{"x", &D_F32, offsetof(Rec, x), NS}, {"n", &D_S32, offsetof(Rec, n), NS},
                                  {"vals", &D_IA, offsetof(Rec, vals), NS}, {"c", &D_CHR, offsetof(Rec, c), NS}};
const hamr_desc D_REC = {.id = 8, .kind = HAMR_K_RECORD, .name = "Rec", .size = sizeof(Rec), .n_fields = 4, .fields = recf};
const hamr_desc D_FA = {.id = 9, .kind = HAMR_K_ARRAY, .name = "FA", .size = sizeof(FA), .length = 2, .elem = &D_F32};
const hamr_desc D_FAA = {.id = 10, .kind = HAMR_K_ARRAY, .name = "FAA", .size = sizeof(FAA), .length = 3, .elem = &D_FA};
static const hamr_field cf[] = {
  {"api_f", &D_F32, offsetof(Cont, f), NS},
  {"api_d", &D_F64, offsetof(Cont, d), NS},
  {"api_c", &D_CHR, offsetof(Cont, c), NS},
  {"api_ev", &D_EMP, NS, offsetof(Cont, ev_present)},
  {"api_er", &D_REC, offsetof(Cont, er), offsetof(Cont, er_present)},
  {"api_i", &D_S32, offsetof(Cont, i), NS},
  {"api_s", &D_STR, offsetof(Cont, s), NS},
  {"api_aa", &D_FAA, offsetof(Cont, aa), NS},
  {"api_r", &D_REC, offsetof(Cont, r), NS},
  {"api_ef", &D_F32, offsetof(Cont, ef), offsetof(Cont, ef_present)},
};
const hamr_desc D_C = {.id = 11, .kind = HAMR_K_CONTAINER, .name = "C", .size = sizeof(Cont), .n_fields = 10, .fields = cf,
                       .role = HAMR_ROLE_PRE};

static int failures = 0;
static int checks = 0;

#define EXPECT(c, ...) do { checks++; if (!(c)) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); failures++; } } while (0)

static const uint32_t NO = HAMR_CAP_NO_ALLOC; /* sergen JSON's capabilities */

static void set32(void *p, uint32_t b) { memcpy(p, &b, 4); }
static void set64(void *p, uint64_t b) { memcpy(p, &b, 8); }

/* every float the canonical NaN, every Character U+FFFD, both options present */
static void placeholders(Cont *v) {
  memset(v, 0, sizeof *v);
  Rec *rs[2] = {&v->er, &v->r};
  set32(&v->f, HAMR_RAWBITS_F32_NAN); set64(&v->d, HAMR_RAWBITS_F64_NAN); v->c = HAMR_RAWBITS_CHAR_PLACEHOLDER;
  for (int k = 0; k < 2; k++) {
    set32(&rs[k]->x, HAMR_RAWBITS_F32_NAN); rs[k]->c = HAMR_RAWBITS_CHAR_PLACEHOLDER;
    for (int j = 0; j < 2; j++) { set32(&rs[k]->vals.elems[j].x, HAMR_RAWBITS_F32_NAN); set64(&rs[k]->vals.elems[j].y, HAMR_RAWBITS_F64_NAN); }
  }
  for (int i = 0; i < 3; i++) for (int j = 0; j < 2; j++) set32(&v->aa.elems[i].elems[j], HAMR_RAWBITS_F32_NAN);
  set32(&v->ef, HAMR_RAWBITS_F32_NAN);
  v->ev_present = true; v->er_present = true; v->ef_present = true;
}

static hamr_rawbits_entry storage[32];

/* one entry read into an empty sidecar of cap entries: the status, the message's text and the path */
static void bad(uint32_t caps, const Cont *v, const char *path, const char *hex, hamr_codec_status want, const char *msg) {
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 32);
  hamr_codec_error err;
  hamr_codec_status st = hamr_rawbits_add(caps, &D_C, v, path, strlen(path), hex, strlen(hex), &s, &err);
  EXPECT(st == want && err.kind == want && s.n == 0 && err.message != NULL && strstr(err.message, msg) != NULL &&
         strcmp(err.path, path) == 0, "%s %s: got %u (%s) at '%s', expected %u (%s)", path, hex, (unsigned) st,
         err.message ? err.message : "-", err.path, (unsigned) want, msg);
}

/* a valid entry: its ordinal, offset, kind and bits; its path and hex render back */
static void good(uint32_t caps, const Cont *v, const char *path, const char *hex, uint32_t ordinal, size_t offset, uint32_t kind, uint64_t bits) {
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 32);
  hamr_codec_error err;
  hamr_codec_status st = hamr_rawbits_add(caps, &D_C, v, path, strlen(path), hex, strlen(hex), &s, &err);
  EXPECT(st == HAMR_CODEC_OK && s.n == 1, "%s %s: %u %s", path, hex, (unsigned) st, err.message ? err.message : "");
  if (st != HAMR_CODEC_OK) return;
  const hamr_rawbits_entry *e = &s.entries[0];
  EXPECT(e->ordinal == ordinal && e->offset == offset && e->kind == kind && e->bits == bits,
         "%s: ordinal %u offset %u kind %u bits %llx", path, (unsigned) e->ordinal, (unsigned) e->offset, (unsigned) e->kind,
         (unsigned long long) e->bits);
  char p[HAMR_CODEC_PATH_MAX], h[HAMR_RAWBITS_HEX_BUF];
  size_t n = 0;
  EXPECT(hamr_rawbits_path(&D_C, e, p, sizeof p, &n) && n == strlen(path) && strcmp(p, path) == 0, "%s renders as %s", path, p);
  EXPECT(hamr_rawbits_hex(e, h) == strlen(hex) && strcmp(h, hex) == 0, "%s renders as %s", hex, h);
  /* applied, the bits are there, nothing else changed */
  Cont w = *v;
  EXPECT(hamr_rawbits_apply(&D_C, &w, &s, &err) == HAMR_CODEC_OK, "%s: apply", path);
  uint8_t want[sizeof(Cont)];
  memcpy(want, v, sizeof want);
  if (kind == HAMR_K_F64) set64(want + offset, bits); else set32(want + offset, (uint32_t) bits);
  EXPECT(memcmp(&w, want, sizeof want) == 0, "%s: applied wrongly", path);
}

static void paths(void) {
  Cont v;
  placeholders(&v);
  good(NO, &v, "api_f", "0x7fc00001", 0, offsetof(Cont, f), HAMR_K_F32, 0x7fc00001u);
  good(NO, &v, "api_d", "0x7ff8000000000001", 1, offsetof(Cont, d), HAMR_K_F64, 0x7ff8000000000001u);
  good(NO, &v, "api_c", "0x00110000", 2, offsetof(Cont, c), HAMR_K_CHAR, 0x110000u);
  good(NO, &v, "api_er.x", "0xffc00000", 3, offsetof(Cont, er.x), HAMR_K_F32, 0xffc00000u);
  good(NO, &v, "api_er.vals[0].x", "0x7f800001", 4, offsetof(Cont, er.vals.elems[0].x), HAMR_K_F32, 0x7f800001u);
  good(NO, &v, "api_er.vals[1].y", "0xfff8000000000000", 7, offsetof(Cont, er.vals.elems[1].y), HAMR_K_F64, 0xfff8000000000000u);
  good(NO, &v, "api_er.c", "0xffffffff", 8, offsetof(Cont, er.c), HAMR_K_CHAR, 0xffffffffu);
  good(NO, &v, "api_aa[0][0]", "0x7fffffff", 9, offsetof(Cont, aa.elems[0].elems[0]), HAMR_K_F32, 0x7fffffffu);
  good(NO, &v, "api_aa[2][1]", "0x7f800001", 14, offsetof(Cont, aa.elems[2].elems[1]), HAMR_K_F32, 0x7f800001u);
  good(NO, &v, "api_r.vals[1].x", "0xffffffff", 18, offsetof(Cont, r.vals.elems[1].x), HAMR_K_F32, 0xffffffffu);
  good(NO, &v, "api_r.c", "0x80000000", 20, offsetof(Cont, r.c), HAMR_K_CHAR, 0x80000000u);
  good(NO, &v, "api_ef", "0xff800001", 21, offsetof(Cont, ef), HAMR_K_F32, 0xff800001u);
  /* per capability: a codec that keeps NaN bits still needs Character entries, and the other way round */
  good(HAMR_CAP_NAN_BITS, &v, "api_c", "0x00110000", 2, offsetof(Cont, c), HAMR_K_CHAR, 0x110000u);
  good(HAMR_CAP_ANY_CHAR, &v, "api_f", "0x7fc00001", 0, offsetof(Cont, f), HAMR_K_F32, 0x7fc00001u);

  const hamr_codec_status R = HAMR_CODEC_ERR_RAWBITS;
  bad(NO, &v, "", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_zz", "0x7fc00001", R, "names no field");
  bad(NO, &v, "api_F", "0x7fc00001", R, "names no field");
  bad(NO, &v, "api", "0x7fc00001", R, "names no field");
  bad(NO, &v, "api_f.x", "0x7fc00001", R, "continues past");
  bad(NO, &v, "api_f.", "0x7fc00001", R, "continues past");
  bad(NO, &v, "api_f[0]", "0x7fc00001", R, "continues past");
  bad(NO, &v, "api_i", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_s", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_ev", "0x7fc00001", R, "a pure event");
  bad(NO, &v, "api_er", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_er.vals[1]", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_er.vals", "0x7fc00001", R, "names no float or Character");
  bad(NO, &v, "api_aa[1][0][0]", "0x7fc00001", R, "continues past");
  bad(NO, &v, "api_aa[3][0]", "0x7fc00001", R, "out of range");
  bad(NO, &v, "api_aa[0][2]", "0x7fc00001", R, "out of range");
  bad(NO, &v, "api_aa[4294967296][0]", "0x7fc00001", R, "out of range");
  bad(NO, &v, "api_aa[99999999999999999999999][0]", "0x7fc00001", R, "out of range");
  bad(NO, &v, "api_aa[01][0]", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa[][0]", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa[-1][0]", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa[ 1][0]", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa[1", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa[1][0", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_aa.1", "0x7fc00001", R, "malformed path");
  bad(NO, &v, ".api_f", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "[0]", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_er..x", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_er.vals[0]x", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "api_er.vals.[0].x", "0x7fc00001", R, "malformed path");
  bad(NO, &v, "pre:api_f", "0x7fc00001", R, "names no field");
  /* bits */
  bad(NO, &v, "api_f", "0x7FC00001", R, "malformed bits");
  bad(NO, &v, "api_f", "0X7fc00001", R, "malformed bits");
  bad(NO, &v, "api_f", "7fc00001", R, "malformed bits");
  bad(NO, &v, "api_f", "0x7fc0001", R, "malformed bits");
  bad(NO, &v, "api_f", "0x007fc00001", R, "malformed bits");
  bad(NO, &v, "api_f", "0x7fc0000g", R, "malformed bits");
  bad(NO, &v, "api_f", "", R, "malformed bits");
  bad(NO, &v, "api_f", "0x", R, "malformed bits");
  bad(NO, &v, "api_d", "0x7fc00001", R, "malformed bits");
  bad(NO, &v, "api_c", "0x0000000000110000", R, "malformed bits");
  /* capabilities */
  bad(HAMR_CAP_NAN_BITS, &v, "api_f", "0x7fc00001", R, "keeps every NaN");
  bad(HAMR_CAP_NAN_BITS, &v, "api_d", "0x7ff8000000000001", R, "keeps every NaN");
  bad(HAMR_CAP_ANY_CHAR, &v, "api_c", "0x00110000", R, "keeps every Character");
  bad(HAMR_CAP_ANY_CHAR | HAMR_CAP_NAN_BITS, &v, "api_r.c", "0x00110000", R, "keeps every Character");
  /* bits the codec holds itself */
  bad(NO, &v, "api_f", "0x7fc00000", R, "holds itself");
  bad(NO, &v, "api_f", "0x3f800000", R, "holds itself");
  bad(NO, &v, "api_f", "0x7f800000", R, "holds itself");
  bad(NO, &v, "api_f", "0x00000000", R, "holds itself");
  bad(NO, &v, "api_d", "0x7ff8000000000000", R, "holds itself");
  bad(NO, &v, "api_d", "0xfff0000000000000", R, "holds itself");
  bad(NO, &v, "api_c", "0x0010ffff", R, "holds itself");
  bad(NO, &v, "api_c", "0x0000d800", R, "holds itself");
  bad(NO, &v, "api_c", "0x00000041", R, "holds itself");
  /* the decoded value is not the placeholder */
  Cont w = v;
  w.f = 1.0f;
  bad(NO, &w, "api_f", "0x7fc00001", R, "not the placeholder");
  w = v;
  set32(&w.f, 0xffc00000u); /* a negative canonical NaN: not what the decoder stores */
  bad(NO, &w, "api_f", "0x7fc00001", R, "not the placeholder");
  w = v;
  w.c = 'A';
  bad(NO, &w, "api_c", "0x00110000", R, "not the placeholder");
  w = v;
  set64(&w.d, 0x7ff8000000000001u);
  bad(NO, &w, "api_d", "0x7ff8000000000002", R, "not the placeholder");
  w = v;
  set32(&w.aa.elems[1].elems[1], 0);
  bad(NO, &w, "api_aa[1][1]", "0x7fc00001", R, "not the placeholder");
  /* absent options */
  w = v;
  w.er_present = false;
  bad(NO, &w, "api_er.x", "0x7fc00001", R, "absent option");
  bad(NO, &w, "api_er.vals[0].y", "0x7ff8000000000001", R, "absent option");
  w = v;
  w.ef_present = false;
  bad(NO, &w, "api_ef", "0x7fc00001", R, "absent option");
  w = v;
  w.ev_present = false;
  bad(NO, &w, "api_ev", "0x7fc00001", R, "a pure event");
}

/* two entries in a row: the second's status */
static void pair(const char *p1, const char *h1, const char *p2, const char *h2, hamr_codec_status want, const char *msg) {
  Cont v;
  placeholders(&v);
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 32);
  hamr_codec_error err;
  hamr_codec_status st = hamr_rawbits_add(NO, &D_C, &v, p1, strlen(p1), h1, strlen(h1), &s, &err);
  EXPECT(st == HAMR_CODEC_OK, "%s: %u", p1, (unsigned) st);
  st = hamr_rawbits_add(NO, &D_C, &v, p2, strlen(p2), h2, strlen(h2), &s, &err);
  EXPECT(st == want && (want == HAMR_CODEC_OK ? s.n == 2 : (s.n == 1 && strstr(err.message, msg) != NULL && strcmp(err.path, p2) == 0)),
         "%s then %s: %u %s", p1, p2, (unsigned) st, err.message ? err.message : "-");
}

static void order(void) {
  const hamr_codec_status R = HAMR_CODEC_ERR_RAWBITS;
  pair("api_f", "0x7fc00001", "api_d", "0x7ff8000000000001", HAMR_CODEC_OK, NULL);
  pair("api_d", "0x7ff8000000000001", "api_f", "0x7fc00001", R, "out of walk order");
  pair("api_f", "0x7fc00001", "api_f", "0x7fc00002", R, "out of walk order");
  pair("api_f", "0x7fc00001", "api_f", "0x7fc00001", R, "out of walk order");
  pair("api_aa[2][1]", "0x7fc00001", "api_aa[2][0]", "0x7fc00001", R, "out of walk order");
  pair("api_aa[1][1]", "0x7fc00001", "api_aa[2][0]", "0x7fc00001", HAMR_CODEC_OK, NULL);
  pair("api_er.c", "0x00110000", "api_aa[0][0]", "0x7fc00001", HAMR_CODEC_OK, NULL);
  pair("api_er.vals[1].x", "0x7fc00001", "api_er.vals[0].y", "0x7ff8000000000001", R, "out of walk order");
  pair("api_r.x", "0x7fc00001", "api_er.c", "0x00110000", R, "out of walk order");
  /* a full sidecar */
  Cont v;
  placeholders(&v);
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 0);
  hamr_codec_error err;
  hamr_codec_status st = hamr_rawbits_add(NO, &D_C, &v, "api_f", 5, "0x7fc00001", 10, &s, &err);
  EXPECT(st == HAMR_CODEC_ERR_FULL && err.kind == st && s.n == 0 && strcmp(err.path, "api_f") == 0, "a full sidecar: %u", (unsigned) st);
  /* err may be NULL */
  hamr_rawbits_init(&s, storage, 32);
  EXPECT(hamr_rawbits_add(NO, &D_C, &v, "api_q", 5, "0x7fc00001", 10, &s, NULL) == R, "a NULL err");
  /* a path is not read past its length (ASan): a copy without a NUL */
  char *p = (char *) malloc(12);
  memcpy(p, "api_aa[1][0]", 12);
  char *h = (char *) malloc(10);
  memcpy(h, "0x7fc00001", 10);
  EXPECT(hamr_rawbits_add(NO, &D_C, &v, p, 12, h, 10, &s, &err) == HAMR_CODEC_OK, "an exact-length path: %s", err.message ? err.message : "");
  s.n = 0;
  EXPECT(hamr_rawbits_add(NO, &D_C, &v, p, 11, h, 10, &s, &err) == R, "a path cut short");
  EXPECT(hamr_rawbits_add(NO, &D_C, &v, p, 8, h, 10, &s, &err) == R, "a path cut in an index");
  EXPECT(hamr_rawbits_add(NO, &D_C, &v, p, 12, h, 9, &s, &err) == R, "bits cut short");
  free(p);
  free(h);
}

static void collect(void) {
  EXPECT(hamr_rawbits_max(&D_C) == 22, "max %u", (unsigned) hamr_rawbits_max(&D_C));
  EXPECT(hamr_rawbits_max(&D_REC) == 6 && hamr_rawbits_max(&D_FAA) == 6 && hamr_rawbits_max(&D_S32) == 0 && hamr_rawbits_max(&D_EMP) == 0 &&
         hamr_rawbits_max(&D_STR) == 0 && hamr_rawbits_max(&D_F64) == 1, "max of the parts");
  /* hamr_rawbits_needed */
  struct { uint32_t caps, kind; uint64_t bits; bool want; } n[] = {
    {NO, HAMR_K_F32, 0x7fc00000u, false}, {NO, HAMR_K_F32, 0xffc00000u, true}, {NO, HAMR_K_F32, 0x7f800000u, false},
    {NO, HAMR_K_F32, 0x7f800001u, true}, {NO, HAMR_K_F32, 0xff800001u, true}, {NO, HAMR_K_F32, 0, false},
    {NO, HAMR_K_F32, 0x80000000u, false}, {HAMR_CAP_NAN_BITS, HAMR_K_F32, 0x7fc00001u, false},
    {NO, HAMR_K_F64, 0x7ff8000000000000u, false}, {NO, HAMR_K_F64, 0x7ff0000000000001u, true},
    {NO, HAMR_K_F64, 0xfff0000000000000u, false}, {HAMR_CAP_NAN_BITS, HAMR_K_F64, 0xfff8000000000000u, false},
    {NO, HAMR_K_CHAR, 0x110000u, true}, {NO, HAMR_K_CHAR, 0x10FFFFu, false}, {NO, HAMR_K_CHAR, 0xD800u, false},
    {HAMR_CAP_ANY_CHAR, HAMR_K_CHAR, 0xFFFFFFFFu, false}, {HAMR_CAP_NAN_BITS, HAMR_K_CHAR, 0xFFFFFFFFu, true},
    {NO, HAMR_K_S32, 0xFFFFFFFFu, false}, {NO, HAMR_K_U64, 0x7ff0000000000001u, false},
  };
  for (size_t i = 0; i < sizeof n / sizeof n[0]; i++)
    EXPECT(hamr_rawbits_needed(n[i].caps, n[i].kind, n[i].bits) == n[i].want, "needed %u %u %llx", (unsigned) n[i].caps,
           (unsigned) n[i].kind, (unsigned long long) n[i].bits);
  /* a value with entries everywhere, the option er absent (its garbage NaNs never read) */
  Cont v;
  placeholders(&v);
  v.f = 1.5f;
  set32(&v.c, 0x110000u);
  v.er_present = false;
  memset(&v.er, 0xFF, sizeof v.er);
  set32(&v.aa.elems[1].elems[0], 0x7fc00002u);
  set64(&v.r.vals.elems[0].y, 0xfff0000000000001u);
  set32(&v.r.c, 0x7FFFFFFFu);
  set32(&v.ef, 0xffffffffu);
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 32);
  hamr_codec_error err;
  EXPECT(hamr_rawbits_collect(NO, &D_C, &v, &s, &err) == HAMR_CODEC_OK, "collect");
  static const struct { uint32_t ordinal; const char *path; const char *hex; } exp[] = {
    {2, "api_c", "0x00110000"},
    {11, "api_aa[1][0]", "0x7fc00002"},
    {17, "api_r.vals[0].y", "0xfff0000000000001"},
    {20, "api_r.c", "0x7fffffff"},
    {21, "api_ef", "0xffffffff"},
  };
  size_t k = sizeof exp / sizeof exp[0];
  EXPECT(s.n == k, "collected %zu entries, expected %zu", s.n, k);
  for (size_t i = 0; i < k && i < s.n; i++) {
    char p[HAMR_CODEC_PATH_MAX], h[HAMR_RAWBITS_HEX_BUF];
    size_t pn = 0;
    bool ok = hamr_rawbits_path(&D_C, &s.entries[i], p, sizeof p, &pn);
    hamr_rawbits_hex(&s.entries[i], h);
    EXPECT(ok && s.entries[i].ordinal == exp[i].ordinal && strcmp(p, exp[i].path) == 0 && strcmp(h, exp[i].hex) == 0,
           "entry %zu: %u %s %s, expected %u %s %s", i, (unsigned) s.entries[i].ordinal, p, h, (unsigned) exp[i].ordinal, exp[i].path, exp[i].hex);
  }
  /* the same under masked capabilities: only one kind */
  EXPECT(hamr_rawbits_collect(HAMR_CAP_NAN_BITS, &D_C, &v, &s, &err) == HAMR_CODEC_OK && s.n == 2 && s.entries[0].kind == HAMR_K_CHAR &&
         s.entries[1].kind == HAMR_K_CHAR, "collect under NAN_BITS: %zu", s.n);
  EXPECT(hamr_rawbits_collect(HAMR_CAP_ANY_CHAR, &D_C, &v, &s, &err) == HAMR_CODEC_OK && s.n == 3 && s.entries[0].kind != HAMR_K_CHAR,
         "collect under ANY_CHAR: %zu", s.n);
  /* full: the first value that did not fit is named */
  hamr_rawbits_init(&s, storage, 2);
  hamr_codec_status st = hamr_rawbits_collect(NO, &D_C, &v, &s, &err);
  EXPECT(st == HAMR_CODEC_ERR_FULL && err.kind == st && strcmp(err.path, "api_r.vals[0].y") == 0 && s.n == 2, "collect full: %u at %s",
         (unsigned) st, err.path);
  hamr_rawbits_init(&s, storage, 0);
  st = hamr_rawbits_collect(NO, &D_C, &v, &s, NULL);
  EXPECT(st == HAMR_CODEC_ERR_FULL && s.n == 0, "collect into nothing: %u", (unsigned) st);
  /* the collected entries, as text, read back over the decoded value (placeholders), then apply to the original */
  hamr_rawbits_init(&s, storage, 32);
  hamr_rawbits_collect(NO, &D_C, &v, &s, &err);
  Cont d;
  placeholders(&d);
  d.f = 1.5f;
  d.er_present = false;
  memset(&d.er, 0, sizeof d.er);
  hamr_rawbits_entry st2[32];
  hamr_rawbits s2;
  hamr_rawbits_init(&s2, st2, 32);
  for (size_t i = 0; i < s.n; i++) {
    char p[HAMR_CODEC_PATH_MAX], h[HAMR_RAWBITS_HEX_BUF];
    size_t pn = 0;
    hamr_rawbits_path(&D_C, &s.entries[i], p, sizeof p, &pn);
    size_t hn = hamr_rawbits_hex(&s.entries[i], h);
    EXPECT(hamr_rawbits_add(NO, &D_C, &d, p, pn, h, hn, &s2, &err) == HAMR_CODEC_OK, "read back %s: %s", p, err.message ? err.message : "");
  }
  EXPECT(hamr_rawbits_apply(&D_C, &d, &s2, &err) == HAMR_CODEC_OK, "apply");
  memset(&v.er, 0, sizeof v.er);
  EXPECT(memcmp(&d, &v, sizeof d) == 0, "the applied value differs from the original");
}

static void edges(void) {
  hamr_rawbits_entry e = {7, offsetof(Cont, er.vals.elems[1].y), HAMR_K_F64, 1};
  char p[32];
  size_t n = 0;
  /* "api_er.vals[1].y" is 16 characters: 17 bytes fit, 16 do not */
  EXPECT(hamr_rawbits_path(&D_C, &e, p, 17, &n) && n == 16 && strcmp(p, "api_er.vals[1].y") == 0, "a path that just fits");
  EXPECT(!hamr_rawbits_path(&D_C, &e, p, 16, &n), "a path that does not fit");
  EXPECT(!hamr_rawbits_path(&D_C, &e, p, 0, &n), "no buffer");
  hamr_rawbits_entry i = {0, offsetof(Cont, i), HAMR_K_F32, 1};
  EXPECT(!hamr_rawbits_path(&D_C, &i, p, sizeof p, &n), "the path of an integer");
  hamr_rawbits_entry f = {0, offsetof(Cont, f), HAMR_K_F64, 1};
  EXPECT(!hamr_rawbits_path(&D_C, &f, p, sizeof p, &n), "an F32 named as an F64");
  hamr_rawbits_entry mid = {0, offsetof(Cont, d) + 2, HAMR_K_F32, 1};
  EXPECT(!hamr_rawbits_path(&D_C, &mid, p, sizeof p, &n), "the middle of an F64");
  hamr_rawbits_entry pad = {0, (uint32_t) sizeof(Cont) - 1, HAMR_K_F32, 1};
  EXPECT(!hamr_rawbits_path(&D_C, &pad, p, sizeof p, &n), "past the last field");
  /* apply refuses an entry outside the value, or of another kind */
  Cont v;
  placeholders(&v);
  hamr_rawbits s;
  hamr_rawbits_entry bad1[] = {{0, (uint32_t) sizeof(Cont) - 2, HAMR_K_F32, 1}};
  hamr_rawbits_init(&s, bad1, 1);
  s.n = 1;
  hamr_codec_error err;
  EXPECT(hamr_rawbits_apply(&D_C, &v, &s, &err) == HAMR_CODEC_ERR_RAWBITS && err.kind == HAMR_CODEC_ERR_RAWBITS, "apply outside");
  hamr_rawbits_entry bad2[] = {{0, UINT32_MAX - 1, HAMR_K_F64, 1}};
  hamr_rawbits_init(&s, bad2, 1);
  s.n = 1;
  EXPECT(hamr_rawbits_apply(&D_C, &v, &s, NULL) == HAMR_CODEC_ERR_RAWBITS, "apply far outside");
  hamr_rawbits_entry bad3[] = {{0, 0, HAMR_K_S32, 1}};
  hamr_rawbits_init(&s, bad3, 1);
  s.n = 1;
  EXPECT(hamr_rawbits_apply(&D_C, &v, &s, NULL) == HAMR_CODEC_ERR_RAWBITS, "apply another kind");
}

/* every leaf of D_C in walk order: its path is its ordinal's */
static const char *const leaves[22] = {
  "api_f", "api_d", "api_c", "api_er.x", "api_er.vals[0].x", "api_er.vals[0].y", "api_er.vals[1].x", "api_er.vals[1].y", "api_er.c",
  "api_aa[0][0]", "api_aa[0][1]", "api_aa[1][0]", "api_aa[1][1]", "api_aa[2][0]", "api_aa[2][1]",
  "api_r.x", "api_r.vals[0].x", "api_r.vals[0].y", "api_r.vals[1].x", "api_r.vals[1].y", "api_r.c", "api_ef"};

/* every leaf needs an entry: collect and add agree on ordinals for each presence of the options (4d-1 review) */
static void ordinals(void) {
  for (int pr = 0; pr < 4; pr++) {
    Cont v;
    placeholders(&v);
    Rec *rs[2] = {&v.er, &v.r};
    set32(&v.f, 0x7fc00001u); set64(&v.d, 0x7ff8000000000001u); v.c = 0x110000u;
    for (int k = 0; k < 2; k++) {
      set32(&rs[k]->x, 0x7fc00001u); rs[k]->c = 0x110000u;
      for (int j = 0; j < 2; j++) { set32(&rs[k]->vals.elems[j].x, 0x7fc00001u); set64(&rs[k]->vals.elems[j].y, 0x7ff8000000000001u); }
    }
    for (int i = 0; i < 3; i++) for (int j = 0; j < 2; j++) set32(&v.aa.elems[i].elems[j], 0x7fc00001u);
    set32(&v.ef, 0x7fc00001u);
    v.er_present = (pr & 1) != 0;
    v.ef_present = (pr & 2) != 0;
    hamr_rawbits s;
    hamr_rawbits_init(&s, storage, 32);
    hamr_codec_error err;
    EXPECT(hamr_rawbits_collect(NO, &D_C, &v, &s, &err) == HAMR_CODEC_OK, "collect %d", pr);
    /* the decoded value: placeholders where entries are */
    Cont d;
    placeholders(&d);
    d.er_present = v.er_present;
    d.ef_present = v.ef_present;
    hamr_rawbits_entry e2[32];
    hamr_rawbits s2;
    hamr_rawbits_init(&s2, e2, 32);
    size_t k = 0;
    for (uint32_t o = 0; o < 22; o++) {
      bool absent = (!v.er_present && strncmp(leaves[o], "api_er.", 7) == 0) || (!v.ef_present && strcmp(leaves[o], "api_ef") == 0);
      if (absent) continue;
      EXPECT(k < s.n && s.entries[k].ordinal == o, "presence %d: entry %zu has ordinal %u, expected %u (%s)", pr, k,
             k < s.n ? (unsigned) s.entries[k].ordinal : 0u, (unsigned) o, leaves[o]);
      char p[HAMR_CODEC_PATH_MAX], h[HAMR_RAWBITS_HEX_BUF];
      size_t pn = 0;
      EXPECT(k < s.n && hamr_rawbits_path(&D_C, &s.entries[k], p, sizeof p, &pn) && strcmp(p, leaves[o]) == 0, "presence %d: %s", pr, leaves[o]);
      size_t hn = k < s.n ? hamr_rawbits_hex(&s.entries[k], h) : 0;
      EXPECT(hamr_rawbits_add(NO, &D_C, &d, leaves[o], strlen(leaves[o]), h, hn, &s2, &err) == HAMR_CODEC_OK && s2.entries[s2.n - 1].ordinal == o,
             "presence %d: add %s: %s", pr, leaves[o], err.message ? err.message : "");
      k++;
    }
    EXPECT(s.n == k, "presence %d: %zu entries, expected %zu", pr, s.n, k);
  }
}

typedef struct { float elems[12]; } Big;
const hamr_desc D_BIG = {.id = 12, .kind = HAMR_K_ARRAY, .name = "Big", .size = sizeof(Big), .length = 12, .elem = &D_F32};
const hamr_desc D_TEN = {.id = 15, .kind = HAMR_K_ARRAY, .name = "Ten", .size = 40, .length = 10, .elem = &D_F32};
static const hamr_field badf[] = {{"a.b", &D_F32, 0, NS}};
const hamr_desc D_BAD = {.id = 13, .kind = HAMR_K_RECORD, .name = "Bad", .size = 4, .n_fields = 1, .fields = badf};
static char longname[301];
static hamr_field longf[1];
static hamr_desc D_LONG;

/* text sizes, a root array, names that would not read back, a long path truncated (4d-1 review) */
static void sizes(void) {
  size_t mx = 0, sum = 0;
  for (int o = 0; o < 22; o++) { size_t n = strlen(leaves[o]); sum += n; if (n > mx) mx = n; }
  EXPECT(hamr_rawbits_path_max(&D_C) == mx && hamr_rawbits_paths_size(&D_C) == sum, "D_C: longest path %zu (%zu), sum %zu (%zu)",
         hamr_rawbits_path_max(&D_C), mx, hamr_rawbits_paths_size(&D_C), sum);
  /* a root array: [0].x [0].y [1].x [1].y; [0] .. [11] */
  EXPECT(hamr_rawbits_path_max(&D_IA) == 5 && hamr_rawbits_paths_size(&D_IA) == 20, "D_IA sizes");
  EXPECT(hamr_rawbits_path_max(&D_BIG) == 4 && hamr_rawbits_paths_size(&D_BIG) == 10 * 3 + 2 * 4, "D_BIG sizes: %zu %zu",
         hamr_rawbits_path_max(&D_BIG), hamr_rawbits_paths_size(&D_BIG));
  EXPECT(hamr_rawbits_path_max(&D_TEN) == 3 && hamr_rawbits_paths_size(&D_TEN) == 30, "D_TEN sizes: %zu %zu",
         hamr_rawbits_path_max(&D_TEN), hamr_rawbits_paths_size(&D_TEN));
  EXPECT(hamr_rawbits_path_max(&D_S32) == 0 && hamr_rawbits_paths_size(&D_S32) == 0 && hamr_rawbits_paths_size(&D_F32) == 0, "scalars");
  IA ia;
  set32(&ia.elems[0].x, HAMR_RAWBITS_F32_NAN); set64(&ia.elems[0].y, HAMR_RAWBITS_F64_NAN);
  set32(&ia.elems[1].x, HAMR_RAWBITS_F32_NAN); set64(&ia.elems[1].y, HAMR_RAWBITS_F64_NAN);
  hamr_rawbits s;
  hamr_rawbits_init(&s, storage, 32);
  hamr_codec_error err;
  EXPECT(hamr_rawbits_add(NO, &D_IA, &ia, "[1].y", 5, "0x7ff8000000000001", 18, &s, &err) == HAMR_CODEC_OK && s.entries[0].ordinal == 3 &&
         s.entries[0].offset == offsetof(IA, elems[1].y), "a root array's entry");
  char p[HAMR_CODEC_PATH_MAX];
  size_t n = 0;
  EXPECT(hamr_rawbits_path(&D_IA, &s.entries[0], p, sizeof p, &n) && strcmp(p, "[1].y") == 0, "a root array's path: %s", p);
  hamr_rawbits_init(&s, storage, 32);
  EXPECT(hamr_rawbits_add(NO, &D_IA, &ia, ".[1].y", 6, "0x7ff8000000000001", 18, &s, &err) == HAMR_CODEC_ERR_RAWBITS, "a root array's path with a dot");
  /* a name with '.': collected, but no path is rendered for it */
  float bad;
  set32(&bad, 0x7fc00001u);
  hamr_rawbits_init(&s, storage, 32);
  EXPECT(hamr_rawbits_collect(NO, &D_BAD, &bad, &s, &err) == HAMR_CODEC_OK && s.n == 1 && !hamr_rawbits_path(&D_BAD, &s.entries[0], p, sizeof p, &n),
         "a name with a dot renders no path");
  /* a 300-character name: ERR_FULL names its first 255 characters */
  memset(longname, 'n', 300);
  longf[0].name = longname; longf[0].type = &D_F32; longf[0].offset = 0; longf[0].present_offset = NS;
  D_LONG.id = 14; D_LONG.kind = HAMR_K_RECORD; D_LONG.name = "Long"; D_LONG.size = 4; D_LONG.n_fields = 1; D_LONG.fields = longf;
  hamr_rawbits_init(&s, storage, 0);
  EXPECT(hamr_rawbits_collect(NO, &D_LONG, &bad, &s, &err) == HAMR_CODEC_ERR_FULL && strlen(err.path) == HAMR_CODEC_PATH_MAX - 1 &&
         err.path[0] == 'n', "a long path truncated: %zu", strlen(err.path));
  EXPECT(hamr_rawbits_path_max(&D_LONG) == 300, "a long path's size");
}

int main(void) {
  ordinals();
  sizes();
  paths();
  order();
  collect();
  edges();
  printf("rawBits: %d checks; %d failures\n", checks, failures);
  return failures == 0 ? 0 : 1;
}
