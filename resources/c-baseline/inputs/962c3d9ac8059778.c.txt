/* 4d-3 check: the replay envelope (hamr_replay.h) on hand-written containers of two same-shaped threads,
 * through four wire profiles: sergen JSON compact and pretty (JSON, with annotation hashes), sergen JSON
 * embedded as TEXT, CBOR (BINARY, no annotations) exact and with NAN_BITS masked.
 * - Round trips for each predicate (CEP-Pre, CEP-Post, IEP-Post): random values with NaN payloads,
 *   Characters outside Unicode and absent options full of garbage are written, read from an exact-length
 *   span into garbage-filled containers, and equal the originals exactly (hamr_desc_equal), with as many
 *   sidecar entries as the codec needs; the text fits hamr_envelope_max_size; every proper prefix and
 *   every too-small writer fail.
 * - The frame, byte for byte, around the codec's own payload text.
 * - Every rejection of the plan's section 5: version, codec id and version, annotation hashes (changed,
 *   null, present for a codec without, for other containers), thread, predicate (another, unknown, not
 *   the roots'), root hashes, a missing, extra, duplicate or reordered key, a container the predicate
 *   does not need or one it needs missing, sidecar keys of no held container or out of order, bad
 *   sidecar entries, malformed base64 and TEXT strings, escapes in header strings, trailing input, a
 *   payload's own error (its path prefixed); the other thread's same-shaped record (binding). The writer
 *   refuses roots that do not fit the predicate. C11 under ASan and UBSan.
 * - (4d-3 review) Strings with controls, '"', '\\', U+007F, 2- and 4-byte characters through every codec
 *   and TEXT pretty; TEXT escapes the writer never uses read to the right bytes (2-, 3-byte, pairs) and
 *   lone or broken surrogates, bad escapes and raw controls refused; base64 with one '=' and bits after
 *   its end; an annotation table shorter than the ids; an unknown wire kind; the version's error offset. */
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_codec_cbor.h"
#include "hamr_codec_sergen_json.h"
#include "hamr_replay.h"

typedef struct { float x; uint32_t c; } Rec;
typedef struct { float f; double g; uint32_t c; bool er_present; Rec er; bool ev_present; int32_t n; } Pre;
typedef struct { float of; int32_t n; } Post;
typedef struct { uint32_t len; uint8_t bytes[16]; } Str;
typedef struct { Str s; Str t; } SPre;

#define NS HAMR_DESC_NO_STORAGE
extern const hamr_desc D_F32, D_F64, D_CHR, D_S32, D_EMP, D_REC, D_PRE, D_POST, D_PRE2, D_POST2, D_STR, D_SPRE;
const hamr_desc D_F32 = {.id = 0, .kind = HAMR_K_F32, .name = "F32", .size = 4};
const hamr_desc D_F64 = {.id = 1, .kind = HAMR_K_F64, .name = "F64", .size = 8};
const hamr_desc D_CHR = {.id = 2, .kind = HAMR_K_CHAR, .name = "C", .size = 4};
const hamr_desc D_S32 = {.id = 3, .kind = HAMR_K_S32, .name = "S32", .size = 4};
const hamr_desc D_EMP = {.id = 4, .kind = HAMR_K_EMPTY, .name = "Empty", .size = 0};
static const hamr_field recf[] = {{"x", &D_F32, offsetof(Rec, x), NS}, {"c", &D_CHR, offsetof(Rec, c), NS}};
const hamr_desc D_REC = {.id = 5, .kind = HAMR_K_RECORD, .name = "P.Rec", .size = sizeof(Rec), .n_fields = 2, .fields = recf};
static const hamr_field pref[] = {
  {"api_f", &D_F32, offsetof(Pre, f), NS}, {"api_g", &D_F64, offsetof(Pre, g), NS}, {"api_c", &D_CHR, offsetof(Pre, c), NS},
  {"api_er", &D_REC, offsetof(Pre, er), offsetof(Pre, er_present)}, {"api_ev", &D_EMP, NS, offsetof(Pre, ev_present)},
  {"In_n", &D_S32, offsetof(Pre, n), NS}};
static const hamr_field postf[] = {{"api_of", &D_F32, offsetof(Post, of), NS}, {"n", &D_S32, offsetof(Post, n), NS}};
const hamr_desc D_PRE = {.id = 6, .kind = HAMR_K_CONTAINER, .name = "P.T_p_PreState_Container_PS", .size = sizeof(Pre), .n_fields = 6,
                         .fields = pref, .schema = "1111aaaa", .thread = "top.p.t", .role = HAMR_ROLE_PRE};
const hamr_desc D_POST = {.id = 7, .kind = HAMR_K_CONTAINER, .name = "P.T_p_PostState_Container_PS", .size = sizeof(Post), .n_fields = 2,
                          .fields = postf, .schema = "2222bbbb", .thread = "top.p.t", .role = HAMR_ROLE_POST};
/* the twin: the same shape, another thread */
const hamr_desc D_PRE2 = {.id = 8, .kind = HAMR_K_CONTAINER, .name = "P.T_q_PreState_Container_PS", .size = sizeof(Pre), .n_fields = 6,
                          .fields = pref, .schema = "3333cccc", .thread = "top.q.t", .role = HAMR_ROLE_PRE};
const hamr_desc D_POST2 = {.id = 9, .kind = HAMR_K_CONTAINER, .name = "P.T_q_PostState_Container_PS", .size = sizeof(Post), .n_fields = 2,
                           .fields = postf, .schema = "4444dddd", .thread = "top.q.t", .role = HAMR_ROLE_POST};
/* Strings, for the TEXT wire's escapes (4d-3 review) */
const hamr_desc D_STR = {.id = 10, .kind = HAMR_K_STRING, .name = "String", .size = sizeof(Str), .capacity = 16, .bytes_offset = offsetof(Str, bytes)};
static const hamr_field spref[] = {{"api_s", &D_STR, offsetof(SPre, s), NS}, {"api_t", &D_STR, offsetof(SPre, t), NS}};
const hamr_desc D_SPRE = {.id = 11, .kind = HAMR_K_CONTAINER, .name = "P.S_s_PreState_Container_PS", .size = sizeof(SPre), .n_fields = 2,
                          .fields = spref, .schema = "5555eeee", .thread = "top.s.t", .role = HAMR_ROLE_PRE};
static const char *const tags[] = {NULL, NULL, NULL, NULL, "art.Empty", "P.Rec", "P.T_p_PreState_Container_PS", "P.T_p_PostState_Container_PS",
                                   "P.T_q_PreState_Container_PS", "P.T_q_PostState_Container_PS", NULL, "P.S_s_PreState_Container_PS"};
static const char *const ann_hashes[] = {NULL, NULL, NULL, NULL, NULL, NULL, "a1a1", "a2a2", "a3a3", "a4a4", NULL, "a5a5"};
static const hamr_sergen_json_annotations ann = {12, tags, ann_hashes};

static int failures = 0;
static long checks = 0;

#define EXPECT(c, ...) do { checks++; if (!(c)) { if (failures < 30) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } failures++; } } while (0)

static uint64_t rng = 0x2545F4914F6CDD1Du;
static uint64_t next(void) { rng ^= rng << 13; rng ^= rng >> 7; rng ^= rng << 17; return rng; }

static void set32(void *p, uint32_t b) { memcpy(p, &b, 4); }
static void set64(void *p, uint64_t b) { memcpy(p, &b, 8); }

static uint32_t f32bits(void) {
  switch (next() % 4) {
    case 0: return 0x7fc00000u | (uint32_t) (next() & 0x3fffffu) | (next() % 2 ? 0x80000000u : 0); /* a NaN, maybe with a payload */
    case 1: return 0x7f800001u;                                                                     /* signaling */
    default: { float f = (float) (int32_t) (next() % 2000) / 8.0f; uint32_t b; memcpy(&b, &f, 4); return b; }
  }
}

static void fill(Pre *p, Post *q) {
  memset(p, 0, sizeof *p);
  memset(q, 0, sizeof *q);
  set32(&p->f, f32bits());
  set64(&p->g, next() % 2 ? 0x7ff0000000000001u + (next() & 0xffff) : 0x4000000000000000u);
  p->c = next() % 2 ? 0x110000u + (uint32_t) (next() % 1000) : 'A' + (uint32_t) (next() % 26);
  p->er_present = next() % 2;
  if (p->er_present) {
    set32(&p->er.x, f32bits());
    p->er.c = next() % 2 ? 0xFFFFFFFFu : 0x1F600u;
  } else {
    memset(&p->er, 0xFF, sizeof p->er); /* garbage, never read */
  }
  p->ev_present = next() % 2;
  p->n = (int32_t) next();
  set32(&q->of, f32bits());
  q->n = (int32_t) next();
}

/* what the codec cannot hold: the sidecar's entries */
static size_t needed(uint32_t caps, uint32_t pred, const Pre *p, const Post *q) {
  size_t n = 0;
  if (hamr_replay_needs_pre(pred)) {
    uint32_t b; uint64_t g;
    memcpy(&b, &p->f, 4); n += hamr_rawbits_needed(caps, HAMR_K_F32, b);
    memcpy(&g, &p->g, 8); n += hamr_rawbits_needed(caps, HAMR_K_F64, g);
    n += hamr_rawbits_needed(caps, HAMR_K_CHAR, p->c);
    if (p->er_present) { memcpy(&b, &p->er.x, 4); n += hamr_rawbits_needed(caps, HAMR_K_F32, b); n += hamr_rawbits_needed(caps, HAMR_K_CHAR, p->er.c); }
  }
  if (hamr_replay_needs_post(pred)) {
    uint32_t b;
    memcpy(&b, &q->of, 4); n += hamr_rawbits_needed(caps, HAMR_K_F32, b);
  }
  return n;
}

static hamr_replay_roots roots_for(uint32_t pred, Pre *p, Post *q, bool twin) {
  hamr_replay_roots r;
  r.pre_desc = hamr_replay_needs_pre(pred) ? (twin ? &D_PRE2 : &D_PRE) : NULL;
  r.pre = hamr_replay_needs_pre(pred) ? p : NULL;
  r.post_desc = hamr_replay_needs_post(pred) ? (twin ? &D_POST2 : &D_POST) : NULL;
  r.post = hamr_replay_needs_post(pred) ? q : NULL;
  return r;
}

static hamr_rawbits_entry storage[16];
static uint8_t scratch[1024];

static size_t write_env(const hamr_codec *c, uint32_t pred, Pre *p, Post *q, bool twin, char *buf, size_t cap, hamr_codec_status *st) {
  hamr_replay_roots r = roots_for(pred, p, q, twin);
  hamr_buffer_writer bw;
  hamr_writer w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, cap);
  hamr_codec_error err;
  *st = hamr_envelope_write(c, pred, &r, storage, 16, &w, &err);
  if (*st == HAMR_CODEC_OK && bw.len < cap) buf[bw.len] = '\0';
  return bw.len;
}

/* reads text (an exact-length copy) into garbage-filled containers */
static hamr_codec_status read_env(const hamr_codec *c, uint32_t pred_expected, uint32_t pred_roots, const char *text, size_t n, Pre *p, Post *q,
                                  bool twin, uint32_t *pred_out, size_t *nraw, hamr_codec_error *err) {
  memset(p, 0xAA, sizeof *p);
  memset(q, 0xAA, sizeof *q);
  hamr_replay_roots r = roots_for(pred_roots, p, q, twin);
  uint8_t *span = (uint8_t *) malloc(n > 0 ? n : 1);
  memcpy(span, text, n);
  hamr_codec_status s = hamr_envelope_read(c, pred_expected, &r, span, n, scratch, sizeof scratch, storage, 16, pred_out, nraw, err);
  free(span);
  return s;
}

typedef struct { const char *label; hamr_codec c; } Codec;

static void roundtrips(const Codec *cs, int ncs) {
  static char buf[4096], buf2[4096];
  for (int ci = 0; ci < ncs; ci++) {
    const hamr_codec *c = &cs[ci].c;
    for (uint32_t pred = 1; pred <= 3; pred++) {
      for (int it = 0; it < 60; it++) {
        Pre p, p2;
        Post q, q2;
        fill(&p, &q);
        hamr_codec_status st;
        size_t n = write_env(c, pred, &p, &q, false, buf, sizeof buf, &st);
        EXPECT(st == HAMR_CODEC_OK, "%s %s: write %u", cs[ci].label, hamr_replay_predicate_name(pred), (unsigned) st);
        if (st != HAMR_CODEC_OK) return;
        hamr_replay_roots r = roots_for(pred, &p, &q, false);
        size_t mx = hamr_envelope_max_size(c, pred, &r);
        EXPECT(n <= mx && mx > 0, "%s: %zu bytes, max_size %zu", cs[ci].label, n, mx);
        uint32_t po = 0;
        size_t nraw = 99;
        hamr_codec_error err;
        st = read_env(c, 0, pred, buf, n, &p2, &q2, false, &po, &nraw, &err);
        EXPECT(st == HAMR_CODEC_OK, "%s %s: read %u %s at %zu %s:\n%s", cs[ci].label, hamr_replay_predicate_name(pred), (unsigned) st,
               err.message ? err.message : "", err.offset, err.path, buf);
        if (st != HAMR_CODEC_OK) return;
        EXPECT(po == pred, "predicate %u read as %u", (unsigned) pred, (unsigned) po);
        EXPECT(nraw == needed(c->caps, pred, &p, &q), "%s: %zu sidecar entries, %zu needed", cs[ci].label, nraw, needed(c->caps, pred, &p, &q));
        if (hamr_replay_needs_pre(pred)) EXPECT(hamr_desc_equal(&D_PRE, &p, &p2), "%s %s: pre differs", cs[ci].label, hamr_replay_predicate_name(pred));
        if (hamr_replay_needs_post(pred)) EXPECT(hamr_desc_equal(&D_POST, &q, &q2), "%s %s: post differs", cs[ci].label, hamr_replay_predicate_name(pred));
        if (hamr_replay_needs_pre(pred) && !p.er_present) EXPECT(p2.er.c == 0 && p2.er.x == 0, "an absent value not zeroed");
        /* expected predicate given: the same */
        EXPECT(read_env(c, pred, pred, buf, n, &p2, &q2, false, NULL, NULL, &err) == HAMR_CODEC_OK, "%s: read with the predicate", cs[ci].label);
        if (it < 2) {
          /* every prefix before the closing '}' fails (the text ends "}\n"); every too-small writer is full */
          EXPECT(n >= 2 && buf[n - 2] == '}' && buf[n - 1] == '\n', "the end");
          for (size_t k = 0; k + 1 < n; k++)
            EXPECT(read_env(c, 0, pred, buf, k, &p2, &q2, false, NULL, NULL, &err) != HAMR_CODEC_OK, "%s: a prefix of %zu of %zu read", cs[ci].label, k, n);
          for (size_t k = 0; k < n; k++) {
            size_t m = write_env(c, pred, &p, &q, false, buf2, k, &st);
            EXPECT(st == HAMR_CODEC_ERR_FULL && m <= k, "%s: a writer of %zu of %zu: %u", cs[ci].label, k, n, (unsigned) st);
          }
        }
        /* binding: the twin thread refuses the record */
        st = read_env(c, 0, pred, buf, n, &p2, &q2, true, NULL, NULL, &err);
        EXPECT(st == HAMR_CODEC_ERR_ENVELOPE && strstr(err.message, "another thread") != NULL, "%s: the twin read it: %u", cs[ci].label, (unsigned) st);
        /* trailing whitespace is fine, anything else is not */
        memcpy(buf + n, " \n\t", 3);
        EXPECT(read_env(c, 0, pred, buf, n + 3, &p2, &q2, false, NULL, NULL, &err) == HAMR_CODEC_OK, "%s: trailing whitespace", cs[ci].label);
        memcpy(buf + n, " x", 2);
        EXPECT(read_env(c, 0, pred, buf, n + 2, &p2, &q2, false, NULL, NULL, &err) == HAMR_CODEC_ERR_TRAILING, "%s: trailing input", cs[ci].label);
      }
    }
  }
}

/* the frame, byte for byte, around the codec's payload texts */
static void frame(const hamr_codec *sc) {
  Pre p;
  Post q;
  memset(&p, 0, sizeof p);
  memset(&q, 0, sizeof q);
  set32(&p.f, 0x7fc00001u);
  p.c = 0x110000u;
  set32(&q.of, 0x3fc00000u);
  char pre[512], post[512], want[2048], got[2048];
  hamr_buffer_writer b1, b2;
  hamr_writer w1 = hamr_buffer_writer_init(&b1, (uint8_t *) pre, sizeof pre), w2 = hamr_buffer_writer_init(&b2, (uint8_t *) post, sizeof post);
  hamr_codec_encode(sc, &D_PRE, &p, &w1, NULL);
  hamr_codec_encode(sc, &D_POST, &q, &w2, NULL);
  snprintf(want, sizeof want,
           "{\n"
           "  \"envelope\" : 1,\n"
           "  \"codec\" : { \"id\" : \"sergen-json\", \"version\" : 1, \"annotations\" : { \"pre\" : \"a1a1\", \"post\" : \"a2a2\" } },\n"
           "  \"thread\" : \"top.p.t\",\n"
           "  \"predicate\" : \"CEP-Post\",\n"
           "  \"schema\" : { \"pre\" : \"1111aaaa\", \"post\" : \"2222bbbb\" },\n"
           "  \"pre\" : %.*s,\n"
           "  \"post\" : %.*s,\n"
           "  \"rawBits\" : { \"pre:api_f\" : \"0x7fc00001\", \"pre:api_c\" : \"0x00110000\" }\n"
           "}\n", (int) b1.len, pre, (int) b2.len, post);
  hamr_codec_status st;
  size_t n = write_env(sc, HAMR_PRED_CEP_POST, &p, &q, false, got, sizeof got, &st);
  EXPECT(st == HAMR_CODEC_OK && n == strlen(want) && memcmp(got, want, n) == 0, "the frame:\n%.*s\nexpected:\n%s", (int) n, got, want);
  /* none needed: an empty sidecar */
  set32(&p.f, 0); p.c = 'a';
  n = write_env(sc, HAMR_PRED_CEP_PRE, &p, &q, false, got, sizeof got, &st);
  EXPECT(st == HAMR_CODEC_OK && strstr(got, "\"rawBits\" : {}\n}\n") != NULL && strstr(got, "\"annotations\" : { \"pre\" : \"a1a1\" }") != NULL &&
         strstr(got, "\"schema\" : { \"pre\" : \"1111aaaa\" }") != NULL && strstr(got, "\"post\"") == NULL, "CEP-Pre:\n%s", got);
  n = write_env(sc, HAMR_PRED_IEP_POST, &p, &q, false, got, sizeof got, &st);
  EXPECT(st == HAMR_CODEC_OK && strstr(got, "\"pre\"") == NULL && strstr(got, "\"predicate\" : \"IEP-Post\"") != NULL, "IEP-Post:\n%s", got);
  (void) n;
}

/* the base text with `from` replaced by `to` (once; from must occur) reads to the status, its message containing msg */
static void rej(const hamr_codec *c, uint32_t pred_expected, uint32_t pred_roots, const char *base, const char *from, const char *to,
                hamr_codec_status want, const char *msg) {
  static char t[8192];
  const char *at = strstr(base, from);
  EXPECT(at != NULL, "the base lacks %s", from);
  if (at == NULL) return;
  size_t k = (size_t) (at - base);
  memcpy(t, base, k);
  strcpy(t + k, to);
  strcat(t + k, at + strlen(from));
  Pre p;
  Post q;
  hamr_codec_error err;
  hamr_codec_status s = read_env(c, pred_expected, pred_roots, t, strlen(t), &p, &q, false, NULL, NULL, &err);
  EXPECT(want == HAMR_CODEC_OK ? s == HAMR_CODEC_OK :
         (s == want && err.kind == want && err.message != NULL && strstr(err.message, msg) != NULL && err.offset <= strlen(t)),
         "'%s' -> '%s': got %u (%s at %zu), expected %u (%s)", from, to, (unsigned) s, err.message ? err.message : "-", err.offset,
         (unsigned) want, msg);
}

static void rejections(const hamr_codec *sc, const hamr_codec *cb, const hamr_codec *tc) {
  const hamr_codec_status E = HAMR_CODEC_ERR_ENVELOPE, R = HAMR_CODEC_ERR_RAWBITS;
  static char base[4096], cbase[4096], tbase[4096], pbase[4096];
  Pre p;
  Post q;
  memset(&p, 0, sizeof p);
  memset(&q, 0, sizeof q);
  set32(&p.f, 0x7fc00001u);
  p.c = 0x110000u;
  p.er_present = true;
  set32(&p.er.x, 0xffc00000u);
  p.er.c = 'r';
  set32(&q.of, 0x7f800001u);
  hamr_codec_status st;
  write_env(sc, HAMR_PRED_CEP_POST, &p, &q, false, base, sizeof base, &st);
  write_env(cb, HAMR_PRED_CEP_POST, &p, &q, false, cbase, sizeof cbase, &st);
  write_env(tc, HAMR_PRED_CEP_POST, &p, &q, false, tbase, sizeof tbase, &st);
  write_env(sc, HAMR_PRED_CEP_PRE, &p, &q, false, pbase, sizeof pbase, &st);
  const uint32_t CP = HAMR_PRED_CEP_POST, CR = HAMR_PRED_CEP_PRE, IP = HAMR_PRED_IEP_POST;
  /* the header */
  rej(sc, 0, CP, base, "\"envelope\" : 1", "\"envelope\" : 2", E, "unknown envelope version");
  {
    /* the error's offset is the version's token */
    const char *at = strstr(base, "\"envelope\" : 1");
    static char t[4096];
    strcpy(t, base);
    t[(at - base) + 13] = '2';
    Pre p2;
    Post q2;
    hamr_codec_error err;
    EXPECT(read_env(sc, 0, CP, t, strlen(t), &p2, &q2, false, NULL, NULL, &err) == E && err.offset == (size_t) (at - base) + 13,
           "the version's offset %zu", err.offset);
  }
  rej(sc, 0, CP, base, "\"envelope\" : 1", "\"envelope\" : 01", E, "number expected");
  rej(sc, 0, CP, base, "\"envelope\" : 1", "\"envelope\" : \"1\"", E, "number expected");
  rej(sc, 0, CP, base, "\"envelope\" : 1", "\"envelope\" : 99999999999999999999999", E, "out of range");
  rej(sc, 0, CP, base, "\"envelope\" : 1,\n", "", E, "out-of-order key");
  rej(sc, 0, CP, base, "\"id\" : \"sergen-json\"", "\"id\" : \"test-cbor\"", E, "another codec");
  rej(sc, 0, CP, base, "\"version\" : 1", "\"version\" : 2", E, "another codec version");
  rej(sc, 0, CP, base, "\"pre\" : \"a1a1\"", "\"pre\" : \"a1a2\"", E, "another annotation hash");
  rej(sc, 0, CP, base, "\"post\" : \"a2a2\"", "\"post\" : \"a4a4\"", E, "another annotation hash");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "null", E, "no annotation hashes");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "{ \"pre\" : \"a1a1\" }", E, "other containers");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "{ \"post\" : \"a2a2\", \"pre\" : \"a1a1\" }", E, "out-of-order key");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "{ \"pre\" : \"a1a1\", \"pre\" : \"a1a1\" }", E, "out-of-order key");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\", }", E, "string expected");
  rej(sc, 0, CP, base, "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\", \"x\" : \"1\" }", E, "out-of-order key");
  rej(sc, 0, CR, pbase, "{ \"pre\" : \"a1a1\" }", "{ \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", E, "other containers");
  rej(cb, 0, CP, cbase, "\"annotations\" : null", "\"annotations\" : { \"pre\" : \"a1a1\", \"post\" : \"a2a2\" }", E, "a codec without any");
  rej(sc, 0, CP, base, "\"thread\" : \"top.p.t\"", "\"thread\" : \"top.q.t\"", E, "another thread");
  rej(sc, 0, CP, base, "\"thread\" : \"top.p.t\"", "\"thread\" : \"top.p.t \"", E, "another thread");
  rej(sc, 0, CP, base, "\"thread\" : \"top.p.t\"", "\"thread\" : \"top\\u002ep.t\"", E, "escape");
  rej(sc, 0, CP, base, "\"predicate\" : \"CEP-Post\"", "\"predicate\" : \"CEP-Mid\"", E, "unknown predicate");
  rej(sc, IP, CP, base, "\"predicate\" : \"CEP-Post\"", "\"predicate\" : \"CEP-Post\"", E, "another predicate");
  rej(sc, 0, CP, base, "\"predicate\" : \"CEP-Post\"", "\"predicate\" : \"IEP-Post\"", E, "do not fit the predicate");
  rej(sc, 0, CP, base, "\"thread\" : \"top.p.t\",\n  \"predicate\" : \"CEP-Post\"", "\"predicate\" : \"CEP-Post\",\n  \"thread\" : \"top.p.t\"", E, "out-of-order key");
  rej(sc, 0, CP, base, "\"thread\" : \"top.p.t\",", "\"thread\" : \"top.p.t\", \"thread\" : \"top.p.t\",", E, "out-of-order key");
  rej(sc, 0, CP, base, "\"pre\" : \"1111aaaa\"", "\"pre\" : \"1111aaab\"", E, "another root hash");
  rej(sc, 0, CP, base, "\"post\" : \"2222bbbb\"", "\"post\" : \"4444dddd\"", E, "another root hash");
  rej(sc, 0, CP, base, "{ \"pre\" : \"1111aaaa\", \"post\" : \"2222bbbb\" }", "{ \"pre\" : \"1111aaaa\" }", E, "a missing key");
  rej(sc, 0, CR, pbase, "{ \"pre\" : \"1111aaaa\" }", "{ \"pre\" : \"1111aaaa\", \"post\" : \"2222bbbb\" }", E, "a missing '}'");
  /* containers */
  rej(sc, 0, CP, base, "\"pre\" : {", "\"prf\" : {", E, "out-of-order key");
  const char *post_at = strstr(base, ",\n  \"post\" : {");
  const char *raw_at = strstr(base, ",\n  \"rawBits\"");
  if (post_at != NULL && raw_at != NULL) {
    static char post_part[1024];
    size_t k = (size_t) (raw_at - post_at);
    memcpy(post_part, post_at, k);
    post_part[k] = '\0';
    rej(sc, 0, CP, base, post_part, "", E, "out-of-order key");                  /* CEP-Post without post */
    static char with_post[1100];
    snprintf(with_post, sizeof with_post, "%s,\n  \"rawBits\"", post_part);
    rej(sc, 0, CR, pbase, ",\n  \"rawBits\"", with_post, E, "out-of-order key"); /* CEP-Pre with a post */
  }
  /* the sidecar */
  rej(sc, 0, CP, base, ",\n  \"rawBits\" : {", ",\n  \"rawbits\" : {", E, "out-of-order key");
  rej(sc, 0, CR, pbase, "\"rawBits\" : { ", "\"rawBits\" : { \"post:api_of\" : \"0x7f800001\", ", E, "no container the record holds");
  rej(sc, 0, CP, base, "\"rawBits\" : { ", "\"rawBits\" : { \"mid:api_f\" : \"0x7fc00001\", ", E, "no container the record holds");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\", ", "\"post:api_of\" : \"0x7f800001\", \"pre:api_f\" : \"0x7fc00001\", ", E, "after a post:");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\", ", "", HAMR_CODEC_OK, "");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\"", "\"pre:api_f\" : \"0x7fc00000\"", R, "holds itself");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\"", "\"pre:api_q\" : \"0x7fc00001\"", R, "names no field");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\", ", "\"pre:api_f\" : \"0x7fc00001\", \"pre:api_f\" : \"0x7fc00002\", ", R, "walk order");
  rej(sc, 0, CP, base, "\"pre:api_f\" : \"0x7fc00001\"", "\"pre:api\\u005ff\" : \"0x7fc00001\"", E, "escape");
  rej(sc, 0, CP, base, "\"post:api_of\" : \"0x7f800001\" }", "\"post:api_of\" : \"0x7f800001\", }", E, "string expected");
  rej(cb, 0, CP, cbase, "\"rawBits\" : {}", "\"rawBits\" : { \"pre:api_f\" : \"0x7fc00001\" }", R, "keeps every NaN");
  /* payloads */
  rej(sc, 0, CP, base, "\"api_f\" : NaN", "\"api_f\" : \"NaN\"", HAMR_CODEC_ERR_SYNTAX, "");
  rej(sc, 0, CP, base, "P.T_p_PostState_Container_PS", "P.T_q_PostState_Container_PS", HAMR_CODEC_ERR_TAG, "");
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : \"A", E, "base64");
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : \"====", E, "base64");
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : \"A===", E, "base64");
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : \"AQ==", E, "base64");     /* padding in the middle */
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : \"AB*/", E, "base64");
  rej(cb, 0, CP, cbase, "\n  \"pre\" : \"", "\n  \"pre\" : 1, \"x\" : \"", E, "string expected");
  {
    /* the post payload (16 CBOR bytes: two '=') with nonzero bits after its end: refused (RFC 4648 3.5) */
    const char *at = strstr(cbase, "\n  \"post\" : \"");
    const char *end = at != NULL ? strchr(at + 13, '"') : NULL;
    EXPECT(end != NULL && end[-1] == '=' && end[-2] == '=', "the post payload's padding");
    if (end != NULL && end[-2] == '=') {
      static const char b64[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
      char from[8], to[8];
      memcpy(from, end - 4, 4); from[4] = '"'; from[5] = '\0';
      memcpy(to, from, 6);
      int v = (int) (strchr(b64, from[1]) - b64);
      to[1] = b64[v | 1];
      rej(cb, 0, CP, cbase, from, to, E, "bits after the end");
    }
  }
  rej(tc, 0, CP, tbase, "\\\"api_f\\\"", "\\\"api_f\\x\"", E, "bad escape");
  rej(tc, 0, CP, tbase, "\\\"api_f\\\"", "\\\"api_f\\ud800\\\"", E, "lone surrogate");
  rej(tc, 0, CP, tbase, "\\\"api_f\\\"", "\\\"api_f\t\\\"", E, "control character");
  rej(tc, 0, CP, tbase, "\\\"api_f\\\"", "\\\"api_\\u0066\\\"", HAMR_CODEC_OK, "");  /* an escape in TEXT is just text */
  /* the end */
  rej(sc, 0, CP, base, "\n}\n", "\n", E, "a missing '}'");
  rej(sc, 0, CP, base, "\n}\n", "\n}}\n", HAMR_CODEC_ERR_TRAILING, "after the envelope");
  /* a payload error's path and offset */
  {
    static char t[4096];
    const char *at = strstr(base, "\"In_n\" : ");
    EXPECT(at != NULL, "In_n");
    size_t k = (size_t) (at - base) + 9;
    memcpy(t, base, k);
    strcpy(t + k, "x");
    strcat(t + k, at + 9);
    Pre p2;
    Post q2;
    hamr_codec_error err;
    hamr_codec_status s = read_env(sc, 0, CP, t, strlen(t), &p2, &q2, false, NULL, NULL, &err);
    EXPECT(s == HAMR_CODEC_ERR_SYNTAX && strcmp(err.path, "pre:In_n") == 0 && err.offset == k, "a payload error: %u at %zu (%zu) %s", (unsigned) s,
           err.offset, k, err.path);
  }
}

static void writer_refusals(const hamr_codec *sc) {
  Pre p;
  Post q;
  memset(&p, 0, sizeof p);
  memset(&q, 0, sizeof q);
  char buf[2048];
  hamr_buffer_writer bw;
  hamr_writer w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  hamr_codec_error err;
  hamr_replay_roots r = {&D_PRE, &p, &D_POST, &q};
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_PRE, &r, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE, "CEP-Pre with a post");
  EXPECT(hamr_envelope_write(sc, 0, &r, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE, "no predicate");
  hamr_replay_roots swapped = {&D_POST, &q, &D_PRE, &p};
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_POST, &swapped, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE, "roles swapped");
  hamr_replay_roots two = {&D_PRE, &p, &D_POST2, &q};
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_POST, &two, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE && strstr(err.message, "two threads"),
         "two threads");
  hamr_replay_roots nov = {&D_PRE, NULL, NULL, NULL};
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_PRE, &nov, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE, "no value");
  EXPECT(hamr_envelope_max_size(sc, HAMR_PRED_CEP_PRE, &r) == 0, "max_size of misfit roots");
  static const char *const no_hashes[] = {NULL, NULL, NULL, NULL, NULL, NULL, "a1a1", NULL, NULL, NULL};
  static const hamr_sergen_json_annotations a2 = {10, tags, no_hashes};
  hamr_codec c2 = hamr_sergen_json_codec(&a2, NULL);
  EXPECT(hamr_envelope_write(&c2, HAMR_PRED_CEP_POST, &r, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE && strstr(err.message, "annotation hash"),
         "a container without an annotation hash");
  /* the sidecar storage too small */
  set32(&p.f, 0x7fc00001u);
  p.c = 0x110000u;
  w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  hamr_replay_roots rp = {&D_PRE, &p, NULL, NULL};
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_PRE, &rp, storage, 1, &w, &err) == HAMR_CODEC_ERR_FULL && strcmp(err.path, "pre:api_c") == 0,
         "sidecar storage: %s", err.path);
  /* a reader without scratch space for a BINARY payload */
  hamr_codec cb = hamr_cbor_codec(NULL);
  w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  EXPECT(hamr_envelope_write(&cb, HAMR_PRED_CEP_PRE, &rp, storage, 16, &w, &err) == HAMR_CODEC_OK, "cbor");
  Pre p2;
  hamr_replay_roots rr = {&D_PRE, &p2, NULL, NULL};
  EXPECT(hamr_envelope_read(&cb, 0, &rr, (const uint8_t *) buf, bw.len, scratch, 4, storage, 16, NULL, NULL, &err) == HAMR_CODEC_ERR_FULL &&
         strstr(err.message, "scratch") != NULL, "small scratch");
  /* an annotation table shorter than the descriptor ids (another model's codec): no hash, never read past */
  static const hamr_sergen_json_annotations shorter = {2, tags, ann_hashes};
  hamr_codec c3 = hamr_sergen_json_codec(&shorter, NULL);
  w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  EXPECT(hamr_envelope_write(&c3, HAMR_PRED_CEP_PRE, &rp, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE && strstr(err.message, "annotation hash"),
         "a short annotation table (write)");
  EXPECT(hamr_envelope_max_size(&c3, HAMR_PRED_CEP_PRE, &rp) == 0, "a short annotation table (max_size)");
  w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  EXPECT(hamr_envelope_write(sc, HAMR_PRED_CEP_PRE, &rp, storage, 16, &w, &err) == HAMR_CODEC_OK, "sergen CEP-Pre");
  EXPECT(hamr_envelope_read(&c3, 0, &rr, (const uint8_t *) buf, bw.len, scratch, sizeof scratch, storage, 16, NULL, NULL, &err) == HAMR_CODEC_ERR_ENVELOPE &&
         strstr(err.message, "annotation hash") != NULL, "a short annotation table (read): %s", err.message ? err.message : "-");
  /* an unknown wire kind: refused with its error set */
  hamr_codec c4 = *sc;
  c4.wire = 9;
  w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, sizeof buf);
  memset(&err, 0, sizeof err);
  EXPECT(hamr_envelope_write(&c4, HAMR_PRED_CEP_PRE, &rp, storage, 16, &w, &err) == HAMR_CODEC_ERR_ENVELOPE && err.kind == HAMR_CODEC_ERR_ENVELOPE &&
         err.message != NULL && strstr(err.message, "wire kind") != NULL, "an unknown wire kind");
}

static void setstr(Str *s, const char *t, size_t n) {
  memset(s, 0, sizeof *s);
  s->len = (uint32_t) n;
  memcpy(s->bytes, t, n);
}

static size_t write_s(const hamr_codec *c, SPre *v, char *buf, size_t cap, hamr_codec_status *st) {
  hamr_replay_roots r = {&D_SPRE, v, NULL, NULL};
  hamr_buffer_writer bw;
  hamr_writer w = hamr_buffer_writer_init(&bw, (uint8_t *) buf, cap);
  hamr_codec_error err;
  *st = hamr_envelope_write(c, HAMR_PRED_CEP_PRE, &r, storage, 16, &w, &err);
  if (*st == HAMR_CODEC_OK && bw.len < cap) buf[bw.len] = '\0';
  EXPECT(*st != HAMR_CODEC_OK || bw.len <= hamr_envelope_max_size(c, HAMR_PRED_CEP_PRE, &r), "a String envelope over max_size");
  return bw.len;
}

static hamr_codec_status read_s(const hamr_codec *c, const char *text, size_t n, SPre *v, hamr_codec_error *err) {
  memset(v, 0xAA, sizeof *v);
  hamr_replay_roots r = {&D_SPRE, v, NULL, NULL};
  uint8_t *span = (uint8_t *) malloc(n > 0 ? n : 1);
  memcpy(span, text, n);
  hamr_codec_status s = hamr_envelope_read(c, 0, &r, span, n, scratch, sizeof scratch, storage, 16, NULL, NULL, err);
  free(span);
  return s;
}

/* the TEXT wire's escaping and unescaping, and base64 with one '=', on Strings (4d-3 review) */
static void strings(const Codec *cs, int ncs) {
  static char buf[4096], t[4096];
  /* controls, '"', '\\', U+007F, é, a supplementary character, '/' */
  static const char *const vals[] = {"\x01\x1f\"\\\x7f", "\xc3\xa9/\xf0\x9f\x98\x80", "\t\n\r\b\f", "", "Q\xc3\xa9"};
  for (int ci = 0; ci < ncs; ci++) {
    for (size_t a = 0; a < sizeof vals / sizeof vals[0]; a++) {
      SPre v, v2;
      setstr(&v.s, vals[a], strlen(vals[a]));
      setstr(&v.t, vals[(a + 1) % 5], strlen(vals[(a + 1) % 5]));
      hamr_codec_status st;
      size_t n = write_s(&cs[ci].c, &v, buf, sizeof buf, &st);
      hamr_codec_error err;
      EXPECT(st == HAMR_CODEC_OK && read_s(&cs[ci].c, buf, n, &v2, &err) == HAMR_CODEC_OK && hamr_desc_equal(&D_SPRE, &v, &v2),
             "%s: Strings %zu: %s", cs[ci].label, a, err.message ? err.message : "");
    }
  }
  /* TEXT: escapes the writer never uses, read to the bytes they stand for */
  const hamr_codec *tc = &cs[2].c;
  SPre v, v2, want;
  setstr(&v.s, "Q\xc3\xa9", 3);
  setstr(&v.t, "x", 1);
  hamr_codec_status st;
  write_s(tc, &v, buf, sizeof buf, &st);
  struct { const char *to; const char *bytes; size_t n; hamr_codec_status s; const char *msg; } cases[] = {
    {"\\u00e9", "\xc3\xa9\xc3\xa9", 4, HAMR_CODEC_OK, NULL},          /* a 2-byte character */
    {"\\u0051", "Q\xc3\xa9", 3, HAMR_CODEC_OK, NULL},                 /* ASCII */
    {"\\u20ac", "\xe2\x82\xac\xc3\xa9", 5, HAMR_CODEC_OK, NULL},   /* a 3-byte character */
    {"\\ud83d\\ude00", "\xf0\x9f\x98\x80\xc3\xa9", 6, HAMR_CODEC_OK, NULL}, /* a pair */
    {"\\udbff\\udfff", "\xf4\x8f\xbf\xbf\xc3\xa9", 6, HAMR_CODEC_OK, NULL}, /* the last pair */
    {"\\ude00", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "lone surrogate"},
    {"\\ud83d", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "lone surrogate"},
    {"\\ud83d\\u0041", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "lone surrogate"},
    {"\\u00g9", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "bad escape"},
    {"\\q", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "bad escape"},
    {"\x01", NULL, 0, HAMR_CODEC_ERR_ENVELOPE, "control character"},
  };
  const char *q = strchr(buf, 'Q');
  EXPECT(q != NULL && strchr(q + 1, 'Q') == NULL, "one Q in the TEXT envelope");
  for (size_t i = 0; q != NULL && i < sizeof cases / sizeof cases[0]; i++) {
    size_t k = (size_t) (q - buf);
    memcpy(t, buf, k);
    strcpy(t + k, cases[i].to);
    strcat(t + k, q + 1);
    hamr_codec_error err;
    hamr_codec_status s = read_s(tc, t, strlen(t), &v2, &err);
    if (cases[i].s == HAMR_CODEC_OK) {
      want = v;
      setstr(&want.s, cases[i].bytes, cases[i].n);
      EXPECT(s == HAMR_CODEC_OK && hamr_desc_equal(&D_SPRE, &want, &v2), "TEXT %s: %u %s", cases[i].to, (unsigned) s, err.message ? err.message : "");
    } else {
      EXPECT(s == cases[i].s && strstr(err.message, cases[i].msg) != NULL, "TEXT %s: %u %s", cases[i].to, (unsigned) s, err.message ? err.message : "-");
    }
  }
  /* BINARY: a payload of 3k+2 bytes (one '='), with nonzero bits after its end */
  const hamr_codec *cb = &cs[3].c;
  bool done = false;
  for (size_t extra = 0; extra < 3 && !done; extra++) {
    setstr(&v.s, "abc", extra);
    setstr(&v.t, "", 0);
    size_t n = write_s(cb, &v, buf, sizeof buf, &st);
    (void) n;
    const char *at = strstr(buf, "\n  \"pre\" : \"");
    const char *end = at != NULL ? strchr(at + 13, '"') : NULL;
    if (end == NULL || end[-1] != '=' || end[-2] == '=') continue;
    done = true;
    static const char b64[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    strcpy(t, buf);
    size_t k = (size_t) (end - 2 - buf);
    int x = (int) (strchr(b64, t[k]) - b64);
    hamr_codec_error err;
    EXPECT(read_s(cb, t, strlen(t), &v2, &err) == HAMR_CODEC_OK, "one '=': the original reads");
    t[k] = b64[x | 1];
    EXPECT(read_s(cb, t, strlen(t), &v2, &err) == HAMR_CODEC_ERR_ENVELOPE && strstr(err.message, "bits after the end") != NULL,
           "one '=' with bits after the end: %s", err.message ? err.message : "-");
  }
  EXPECT(done, "no payload with one '='");
}

int main(void) {
  hamr_sergen_json_options compact = {false}, pretty = {true};
  hamr_cbor_options nonan = {HAMR_CAP_NAN_BITS};
  Codec cs[5];
  cs[0].label = "sergen compact"; cs[0].c = hamr_sergen_json_codec(&ann, &compact);
  cs[1].label = "sergen pretty"; cs[1].c = hamr_sergen_json_codec(&ann, &pretty);
  cs[2].label = "sergen as TEXT"; cs[2].c = hamr_sergen_json_codec(&ann, &compact); cs[2].c.wire = HAMR_WIRE_TEXT;
  cs[3].label = "cbor"; cs[3].c = hamr_cbor_codec(NULL);
  cs[4].label = "cbor without NAN_BITS"; cs[4].c = hamr_cbor_codec(&nonan);
  roundtrips(cs, 5);
  /* TEXT pretty, for the strings */
  Codec cs6[6];
  for (int i = 0; i < 5; i++) cs6[i] = cs[i];
  cs6[5].label = "sergen pretty as TEXT"; cs6[5].c = hamr_sergen_json_codec(&ann, &pretty); cs6[5].c.wire = HAMR_WIRE_TEXT;
  strings(cs6, 6);
  frame(&cs[0].c);
  rejections(&cs[0].c, &cs[3].c, &cs[2].c);
  writer_refusals(&cs[0].c);
  printf("envelope: %ld checks; %d failures\n", checks, failures);
  return failures == 0 ? 0 : 1;
}
