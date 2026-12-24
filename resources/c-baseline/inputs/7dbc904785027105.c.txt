/* 4d-3 check 4: the exact replay of failures that depend on bits sergen's JSON loses, on a model's
 * generated C GUMBOX (GumboCReplayTest generates replay_cases.h: each case's thread containers, its
 * predicate's container wrapper and the statements that fill the containers).
 * For each case and each codec (sergen JSON compact and pretty, CBOR exact, CBOR without NAN_BITS, CBOR
 * without ANY_CHAR): the containers are filled and the predicate evaluated; the envelope is written,
 * read back from an exact-length span into garbage-filled containers, and the predicate evaluated
 * again. One line per case and codec:
 *   R <case> <codec> <write status> <read status> <holds> <clause> <holds again> <clause again> <equal> <sidecar entries> <envelope hex>
 * Then, where the case has a twin thread (the same container shapes, another contract), the record read
 * with the twin's containers, and read under another predicate; neither may succeed (no predicate is
 * evaluated on a rejected record):
 *   B <case> <codec> <status> <evaluations> <message>    P <case> <codec> <status> <evaluations> <message>
 * where <evaluations> counts the predicate calls the attempt made (a replayer evaluates what it accepts;
 * a rejected record must give 0). */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_codec_cbor.h"
#include "hamr_gumbox_sergen_json.h"
#include "hamr_replay.h"
#include "replay_cases.h"

/* every predicate evaluation goes through here: a rejected record must add none */
static long evals = 0;

static hamr_gx_result evaluate(const replay_case *rc, const void *p, const void *q) {
  evals++;
  return rc->eval(p, q);
}

#define ENTRIES 256
static hamr_rawbits_entry entries[ENTRIES];

static hamr_replay_roots roots(uint32_t pred, const hamr_desc *pd, void *p, const hamr_desc *qd, void *q) {
  hamr_replay_roots r;
  r.pre_desc = hamr_replay_needs_pre(pred) ? pd : NULL;
  r.pre = hamr_replay_needs_pre(pred) ? p : NULL;
  r.post_desc = hamr_replay_needs_post(pred) ? qd : NULL;
  r.post = hamr_replay_needs_post(pred) ? q : NULL;
  return r;
}

static const char *clause_id(hamr_gx_result r) {
  return r.clause != NULL ? r.clause->id : "-";
}

/* reads text (an exact-length copy) into garbage-filled containers of the given descriptors */
static hamr_codec_status rd(const hamr_codec *c, uint32_t pred_expected, uint32_t pred, const hamr_desc *pd, void *p, const hamr_desc *qd,
                            void *q, const uint8_t *text, size_t n, uint8_t *scratch, size_t scap, size_t *nraw, hamr_codec_error *err) {
  memset(p, 0xAA, pd->size);
  memset(q, 0xAA, qd->size);
  hamr_replay_roots r = roots(pred, pd, p, qd, q);
  uint8_t *span = (uint8_t *) malloc(n > 0 ? n : 1);
  memcpy(span, text, n);
  hamr_codec_status s = hamr_envelope_read(c, pred_expected, &r, span, n, scratch, scap, entries, ENTRIES, NULL, nraw, err);
  free(span);
  return s;
}

int main(void) {
  hamr_codec_init();
  hamr_sergen_json_options compact = {false}, pretty = {true};
  hamr_cbor_options all = {0}, nonan = {HAMR_CAP_NAN_BITS}, nochar = {HAMR_CAP_ANY_CHAR};
  const char *labels[5] = {"sergen-compact", "sergen-pretty", "cbor", "cbor-nonan", "cbor-nochar"};
  hamr_codec codecs[5];
  codecs[0] = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &compact);
  codecs[1] = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &pretty);
  codecs[2] = hamr_cbor_codec(&all);
  codecs[3] = hamr_cbor_codec(&nonan);
  codecs[4] = hamr_cbor_codec(&nochar);
  for (int k = 0; k < N_CASES; k++) {
    const replay_case *rc = &cases[k];
    for (int ci = 0; ci < 5; ci++) {
      const hamr_codec *c = &codecs[ci];
      uint8_t *p = (uint8_t *) calloc(1, rc->pre->size), *q = (uint8_t *) calloc(1, rc->post->size);
      uint8_t *p2 = (uint8_t *) calloc(1, rc->pre->size), *q2 = (uint8_t *) calloc(1, rc->post->size);
      rc->fill(p, q);
      hamr_gx_result r1 = evaluate(rc, p, q);
      hamr_replay_roots r = roots(rc->pred, rc->pre, p, rc->post, q);
      size_t cap = hamr_envelope_max_size(c, rc->pred, &r);
      uint8_t *text = (uint8_t *) malloc(cap > 0 ? cap : 1);
      hamr_buffer_writer bw;
      hamr_writer w = hamr_buffer_writer_init(&bw, text, cap);
      hamr_codec_error err;
      hamr_codec_status ws = hamr_envelope_write(c, rc->pred, &r, entries, ENTRIES, &w, &err);
      size_t scap = hamr_codec_max_size(c, rc->pre) > hamr_codec_max_size(c, rc->post) ? hamr_codec_max_size(c, rc->pre) : hamr_codec_max_size(c, rc->post);
      uint8_t *scratch = (uint8_t *) malloc(scap > 0 ? scap : 1);
      size_t nraw = 0;
      hamr_codec_status rs = ws != HAMR_CODEC_OK ? ws : rd(c, rc->pred, rc->pred, rc->pre, p2, rc->post, q2, text, bw.len, scratch, scap, &nraw, &err);
      int equal = 0;
      hamr_gx_result r2 = r1;
      if (rs == HAMR_CODEC_OK) {
        r2 = evaluate(rc, p2, q2);
        equal = (!hamr_replay_needs_pre(rc->pred) || hamr_desc_equal(rc->pre, p, p2)) && (!hamr_replay_needs_post(rc->pred) || hamr_desc_equal(rc->post, q, q2));
      } else {
        fprintf(stderr, "case %s %s: %u %s at %zu %s\n", rc->name, labels[ci], (unsigned) rs, err.message ? err.message : "", err.offset, err.path);
      }
      printf("R %d %s %u %u %d %s %d %s %d %zu ", k, labels[ci], (unsigned) ws, (unsigned) rs, r1.holds ? 1 : 0, clause_id(r1), r2.holds ? 1 : 0,
             rs == HAMR_CODEC_OK ? clause_id(r2) : "-", equal, nraw);
      for (size_t i = 0; i < bw.len; i++) printf("%02x", text[i]);
      printf("\n");
      if (ws == HAMR_CODEC_OK) {
        if (rc->twin_pre != NULL) {
          uint8_t *tp = (uint8_t *) calloc(1, rc->twin_pre->size), *tq = (uint8_t *) calloc(1, rc->twin_post->size);
          long before = evals;
          hamr_codec_status s = rd(c, 0, rc->pred, rc->twin_pre, tp, rc->twin_post, tq, text, bw.len, scratch, scap, NULL, &err);
          if (s == HAMR_CODEC_OK) (void) evaluate(rc, tp, tq); /* what a replayer does with an accepted record */
          printf("B %d %s %u %ld %s\n", k, labels[ci], (unsigned) s, evals - before, s != HAMR_CODEC_OK && err.message ? err.message : "-");
          free(tp);
          free(tq);
        }
        uint32_t other = rc->pred == HAMR_PRED_CEP_POST ? HAMR_PRED_CEP_PRE : HAMR_PRED_CEP_POST;
        long before = evals;
        hamr_codec_status s = rd(c, other, rc->pred, rc->pre, p2, rc->post, q2, text, bw.len, scratch, scap, NULL, &err);
        if (s == HAMR_CODEC_OK) (void) evaluate(rc, p2, q2);
        printf("P %d %s %u %ld %s\n", k, labels[ci], (unsigned) s, evals - before, s != HAMR_CODEC_OK && err.message ? err.message : "-");
      }
      free(p); free(q); free(p2); free(q2); free(text); free(scratch);
    }
  }
  return 0;
}
