/* 4b-2 check: the sergen JSON writer's text, byte for byte, against sergen's own printer
 * (org.sireum.Json.Printer with ST.render / renderCompact, GumboCCodecTest.layout), over
 * hand-written descriptors covering every structural case: the top-level container and nested
 * objects, Some/None, Some(art.Empty), an option of a scalar, enums, arrays of scalars (Characters,
 * Strings, Booleans, floats), of records, of arrays (three levels) and of enums; a String with every
 * row of 4a's escape table; Characters as a supplementary code point, a lone surrogate and two
 * values outside Unicode (written U+FFFD); NaN and the infinities.
 * argv[1], argv[2]: the compact and pretty outputs. Then on stdout: "F <token>" for float texts the
 * JVM prints differently (C's digits), and "L ..." for the float seam under other locales. Built as
 * C11 only (designated initializers). */
#include <errno.h>
#include <float.h>
#include <locale.h>
#include <math.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_codec_sergen_json.h"

typedef struct { uint32_t len; uint8_t bytes[64]; } Str;
typedef struct { int32_t elems[3]; } Arr;
typedef struct { int32_t x; uint32_t m; Arr arr; } Rec;
typedef struct { Rec elems[2]; } RecArr;
typedef struct { Arr elems[2]; } ArrArr;
typedef struct { ArrArr elems[2]; } AAA;
typedef struct { uint32_t elems[5]; } CA;
typedef struct { Str elems[3]; } SA;
typedef struct { bool elems[2]; } BA;
typedef struct { uint32_t elems[2]; } EA;
typedef struct { float elems[3]; } FA;
typedef struct {
  int32_t a; Str s; uint32_t ch; bool ev_present; bool en_present; bool er_present; Rec er; bool ei_present; int32_t ei;
  Rec r; RecArr ra; ArrArr aa; AAA aaa; CA ca; SA sa; BA ba; EA ea; FA fa; double g;
} Cont;

#define NS HAMR_DESC_NO_STORAGE
extern const hamr_desc D_S32, D_STR, D_CHR, D_EMP, D_MODE, D_ARR, D_REC, D_RA, D_AA, D_AAA, D_CA, D_SA, D_B, D_BA, D_EA, D_F32,
  D_FA, D_F64, D_C;
static const char *const modes[] = {"Idle", "Stop", "\xCE\xA9"}; /* Omega: escaped by both printers */
const hamr_desc D_S32 = {.id = 0, .kind = HAMR_K_S32, .name = "S32", .size = 4};
const hamr_desc D_STR = {.id = 1, .kind = HAMR_K_STRING, .name = "String", .size = sizeof(Str), .capacity = 64, .bytes_offset = offsetof(Str, bytes)};
const hamr_desc D_CHR = {.id = 2, .kind = HAMR_K_CHAR, .name = "C", .size = 4};
const hamr_desc D_EMP = {.id = 3, .kind = HAMR_K_EMPTY, .name = "Empty", .size = 0};
const hamr_desc D_MODE = {.id = 4, .kind = HAMR_K_ENUM, .name = "Mode", .size = 4, .n_names = 3, .names = modes};
const hamr_desc D_ARR = {.id = 5, .kind = HAMR_K_ARRAY, .name = "Arr", .size = sizeof(Arr), .length = 3, .elem = &D_S32};
static const hamr_field recf[] = {{"x", &D_S32, offsetof(Rec, x), NS}, {"m", &D_MODE, offsetof(Rec, m), NS}, {"arr", &D_ARR, offsetof(Rec, arr), NS}};
const hamr_desc D_REC = {.id = 6, .kind = HAMR_K_RECORD, .name = "Rec", .size = sizeof(Rec), .n_fields = 3, .fields = recf};
const hamr_desc D_RA = {.id = 7, .kind = HAMR_K_ARRAY, .name = "RecArr", .size = sizeof(RecArr), .length = 2, .elem = &D_REC};
const hamr_desc D_AA = {.id = 8, .kind = HAMR_K_ARRAY, .name = "ArrArr", .size = sizeof(ArrArr), .length = 2, .elem = &D_ARR};
const hamr_desc D_AAA = {.id = 9, .kind = HAMR_K_ARRAY, .name = "AAA", .size = sizeof(AAA), .length = 2, .elem = &D_AA};
const hamr_desc D_CA = {.id = 10, .kind = HAMR_K_ARRAY, .name = "CA", .size = sizeof(CA), .length = 5, .elem = &D_CHR};
const hamr_desc D_SA = {.id = 11, .kind = HAMR_K_ARRAY, .name = "SA", .size = sizeof(SA), .length = 3, .elem = &D_STR};
const hamr_desc D_B = {.id = 12, .kind = HAMR_K_BOOL, .name = "B", .size = 1};
const hamr_desc D_BA = {.id = 13, .kind = HAMR_K_ARRAY, .name = "BA", .size = sizeof(BA), .length = 2, .elem = &D_B};
const hamr_desc D_EA = {.id = 14, .kind = HAMR_K_ARRAY, .name = "EA", .size = sizeof(EA), .length = 2, .elem = &D_MODE};
const hamr_desc D_F32 = {.id = 15, .kind = HAMR_K_F32, .name = "F32", .size = 4};
const hamr_desc D_FA = {.id = 16, .kind = HAMR_K_ARRAY, .name = "FA", .size = sizeof(FA), .length = 3, .elem = &D_F32};
const hamr_desc D_F64 = {.id = 17, .kind = HAMR_K_F64, .name = "F64", .size = 8};
static const hamr_field cf[] = {
  {"a", &D_S32, offsetof(Cont, a), NS},
  {"s", &D_STR, offsetof(Cont, s), NS},
  {"ch", &D_CHR, offsetof(Cont, ch), NS},
  {"ev", &D_EMP, NS, offsetof(Cont, ev_present)},
  {"en", &D_EMP, NS, offsetof(Cont, en_present)},
  {"er", &D_REC, offsetof(Cont, er), offsetof(Cont, er_present)},
  {"ei", &D_S32, offsetof(Cont, ei), offsetof(Cont, ei_present)},
  {"r", &D_REC, offsetof(Cont, r), NS},
  {"ra", &D_RA, offsetof(Cont, ra), NS},
  {"aa", &D_AA, offsetof(Cont, aa), NS},
  {"aaa", &D_AAA, offsetof(Cont, aaa), NS},
  {"ca", &D_CA, offsetof(Cont, ca), NS},
  {"sa", &D_SA, offsetof(Cont, sa), NS},
  {"ba", &D_BA, offsetof(Cont, ba), NS},
  {"ea", &D_EA, offsetof(Cont, ea), NS},
  {"fa", &D_FA, offsetof(Cont, fa), NS},
  {"g", &D_F64, offsetof(Cont, g), NS},
};
const hamr_desc D_C = {.id = 18, .kind = HAMR_K_CONTAINER, .name = "C", .size = sizeof(Cont), .n_fields = 17, .fields = cf,
                       .role = HAMR_ROLE_PRE};
static const char *const tags[] = {NULL, NULL, NULL, "art.Empty", "P.Mode", "P.Arr", "P.Rec", "P.RecArr", "P.ArrArr", "P.AAA",
                                   "P.CA", "P.SA", NULL, "P.BA", "P.EA", NULL, "P.FA", NULL, "P.C_PreState_Container_PS"};
static const hamr_sergen_json_annotations ann = {19, tags, NULL};

static void setstr(Str *s, const char *t) { s->len = (uint32_t) strlen(t); memcpy(s->bytes, t, s->len); }
static void setrec(Rec *r, int32_t x, uint32_t m, int32_t a, int32_t b, int32_t c) {
  r->x = x; r->m = m; r->arr.elems[0] = a; r->arr.elems[1] = b; r->arr.elems[2] = c;
}

static int failures = 0;

static void token32(float x, const char *want) {
  char b[HAMR_FMT_BUF];
  size_t n = hamr_fmt_f32(x, b);
  if (n != strlen(want) || memcmp(b, want, n) != 0) { printf("F32 %s: got %.*s\n", want, (int) n, b); failures++; }
}

static void token64(double x, const char *want) {
  char b[HAMR_FMT_BUF];
  size_t n = hamr_fmt_f64(x, b);
  if (n != strlen(want) || memcmp(b, want, n) != 0) { printf("F64 %s: got %.*s\n", want, (int) n, b); failures++; }
}

/* the seam's reader and the codec's, on a few tokens: the same bits whatever the locale; errno kept */
static void parse32(const char *t, float want) {
  float x = 0;
  errno = 0;
  if (!hamr_parse_f32(t, &x) || memcmp(&x, &want, 4) != 0 || errno != 0) {
    printf("parse f32 %s: got %.9g, errno %d\n", t, (double) x, errno);
    failures++;
  }
  hamr_codec c = hamr_sergen_json_codec(&ann, NULL);
  float y = 0;
  if (hamr_codec_decode(&c, &D_F32, (const uint8_t *) t, strlen(t), false, NULL, &y, NULL) != HAMR_CODEC_OK || memcmp(&y, &want, 4) != 0) {
    printf("decode f32 %s\n", t);
    failures++;
  }
}

static void parse64(const char *t, double want) {
  double x = 0;
  errno = 0;
  if (!hamr_parse_f64(t, &x) || memcmp(&x, &want, 8) != 0 || errno != 0) {
    printf("parse f64 %s: got %.17g, errno %d\n", t, x, errno);
    failures++;
  }
}

static void tokens(void) {
  parse32("1.5", 1.5f);
  parse32("0.100000001", 0.1f);
  parse32("-1.17549435e-38", -FLT_MIN);
  parse32("1e-50", 0.0f);
  parse64("0.1", 0.1);
  parse64("2.5e-3", 2.5e-3);
  parse64("1e-400", 0.0);
  {
    float x;
    char longer[HAMR_PARSE_BUF + 2];
    memset(longer, '1', sizeof longer - 1);
    longer[sizeof longer - 1] = '\0';
    if (hamr_parse_f32(longer, &x) || hamr_parse_f32("", &x)) {
      printf("parse: a token too long or empty was read\n");
      failures++;
    }
  }
  token32(-0.0f, "-0");
  token32(0.1f, "0.100000001");
  token32(1.5f, "1.5");
  token32(1e7f, "10000000");
  token32(-FLT_MIN, "-1.17549435e-38");
  token32(FLT_MAX, "3.40282347e+38");
  token32(1e-45f, "1.40129846e-45");
  token64(-0.0, "-0");
  token64(0.1, "0.10000000000000001");
  token64(-DBL_MIN, "-2.2250738585072014e-308");
  token64(1e300, "1.0000000000000001e+300");
  token64(4.9e-324, "4.9406564584124654e-324");
}

int main(int argc, char **argv) {
  Cont v;
  memset(&v, 0xAB, sizeof v); /* absent values and padding: garbage */
  v.a = -5;
  /* every row of 4a's escape table */
  setstr(&v.s, "a\"b/\\\x01\x7f\xc3\xbf\xc3\xbe\xc3\xa9\xe2\x82\xac\xf0\x9f\x98\x80\t\xc2\x80\xc2\xa0\xef\xbf\xbf");
  v.ch = 0x1F600;
  v.ev_present = true; v.en_present = false; v.er_present = true; v.ei_present = true; v.ei = 3;
  setrec(&v.er, -1, 0, 1, -2, 3);
  setrec(&v.r, 7, 1, 4, 5, -6);
  setrec(&v.ra.elems[0], -1, 0, 1, -2, 3);
  setrec(&v.ra.elems[1], 7, 1, 4, 5, -6);
  int k = 1;
  for (int i = 0; i < 2; i++) for (int j = 0; j < 3; j++) v.aa.elems[i].elems[j] = k++;
  k = 1;
  for (int h = 0; h < 2; h++) for (int i = 0; i < 2; i++) for (int j = 0; j < 3; j++) v.aaa.elems[h].elems[i].elems[j] = k++;
  v.ca.elems[0] = '/'; v.ca.elems[1] = 0; v.ca.elems[2] = 0xD800; v.ca.elems[3] = 0x110000; v.ca.elems[4] = 0xFFFFFFFFu;
  setstr(&v.sa.elems[0], "x y"); setstr(&v.sa.elems[1], ""); setstr(&v.sa.elems[2], "\b\f\n\r\x1f");
  v.ba.elems[0] = true; v.ba.elems[1] = false;
  v.ea.elems[0] = 0; v.ea.elems[1] = 2;
  {
    uint32_t nan = 0x7fc00001u; /* a NaN with a payload: written NaN */
    memcpy(&v.fa.elems[0], &nan, 4);
    v.fa.elems[1] = (float) HUGE_VAL;
    v.fa.elems[2] = -(float) HUGE_VAL;
    v.g = -HUGE_VAL;
  }
  if (argc < 3) return 2;
  for (int p = 0; p < 2; p++) {
    hamr_sergen_json_options o = {p == 1};
    hamr_codec c = hamr_sergen_json_codec(&ann, &o);
    static uint8_t buf[1 << 16];
    hamr_buffer_writer b;
    hamr_writer w = hamr_buffer_writer_init(&b, buf, sizeof buf);
    hamr_codec_error e;
    hamr_codec_status st = hamr_codec_encode(&c, &D_C, &v, &w, &e);
    if (st != HAMR_CODEC_OK) { printf("status %u %s %s\n", (unsigned) st, e.path, e.message); return 1; }
    if (b.len > hamr_codec_max_size(&c, &D_C)) { printf("over max_size\n"); return 1; }
    FILE *f = fopen(argv[1 + p], "wb");
    fwrite(buf, 1, b.len, f);
    fclose(f);
    /* the reader reads it back (arrays of enums, lone surrogates, absent garbage...) to the value with
     * its unrepresentable parts canonical: the NaN with a payload, the Characters outside Unicode */
    Cont want = v, got;
    uint32_t canon = 0x7fc00000u;
    memcpy(&want.fa.elems[0], &canon, 4);
    want.ca.elems[3] = 0xFFFDu;
    want.ca.elems[4] = 0xFFFDu;
    memset(&got, 0x5A, sizeof got);
    st = hamr_codec_decode(&c, &D_C, buf, b.len, false, NULL, &got, &e);
    if (st != HAMR_CODEC_OK || !hamr_desc_equal(&D_C, &want, &got)) {
      printf("%s: read back: status %u %s at %zu %s\n", p ? "pretty" : "compact", (unsigned) st, e.message ? e.message : "",
             e.offset, e.path);
      failures++;
    }
  }
  tokens();
  {
    /* max_size: exact where it fits size_t, 0 (unsupported) where it does not, never a wrapped bound */
    static const hamr_desc huge_str = {.id = 0, .kind = HAMR_K_STRING, .name = "HugeString", .size = 8, .capacity = UINT32_MAX, .bytes_offset = 4};
    static const hamr_desc huge_arr = {.id = 1, .kind = HAMR_K_ARRAY, .name = "HugeArray", .size = 8, .length = UINT32_MAX, .elem = &huge_str};
    static const char *const huge_tags[] = {NULL, "P.HugeArray"};
    static const hamr_sergen_json_annotations huge_ann = {2, huge_tags, NULL};
    hamr_codec hc = hamr_sergen_json_codec(&huge_ann, NULL);
    size_t want = SIZE_MAX >= 25769803772ull ? (size_t) 25769803772ull : (size_t) 0;
    if (hamr_codec_max_size(&hc, &huge_str) != want) { printf("max_size of a huge String: %zu\n", hamr_codec_max_size(&hc, &huge_str)); failures++; }
    if (hamr_codec_max_size(&hc, &huge_arr) != 0) { printf("max_size of a huge array: %zu, not 0\n", hamr_codec_max_size(&hc, &huge_arr)); failures++; }
  }
  /* the float seam under other locales: the same text */
  static const char *const locales[] = {"de_DE.UTF-8", "fa_IR.UTF-8", "ar_SA.UTF-8", "fr_FR.UTF-8"};
  for (size_t i = 0; i < sizeof locales / sizeof locales[0]; i++) {
    if (setlocale(LC_NUMERIC, locales[i]) != NULL) {
      tokens();
      printf("L %s\n", locales[i]);
    }
  }
  setlocale(LC_NUMERIC, "C");
  printf("layout done; %d failures\n", failures);
  return failures == 0 ? 0 : 1;
}
