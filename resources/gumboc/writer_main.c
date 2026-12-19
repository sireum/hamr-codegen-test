/* 4b-2 check: the sergen JSON writer and max_size over every descriptor of a model.
 * - max_size is exact: a maximal value (every scalar at its longest text, every option present)
 *   encodes to exactly max_size bytes, in both layouts, and equals the generated constant;
 * - a writer too small, at every size below, is HAMR_CODEC_ERR_FULL (never a truncation that
 *   reports success), and never writes past its capacity (ASan/UBSan builds);
 * - invalid values are errors with a path: an enum out of range, a String over capacity or not
 *   UTF-8, a Boolean or presence flag that is neither 0 nor 1. */
#include <float.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "hamr_gumbox_desc.h"
#include "hamr_gumbox_sergen_json.h"

static int failures = 0;

#define EXPECT(c, ...) do { if (!(c)) { printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); failures++; } } while (0)

static void fill_max(const hamr_desc *d, uint8_t *v) {
  switch (d->kind) {
    case HAMR_K_BOOL: v[0] = 0; break; /* false */
    case HAMR_K_CHAR: { uint32_t c = 0x1F600u; memcpy(v, &c, sizeof c); break; }
    case HAMR_K_S8: { int8_t x = INT8_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_S16: { int16_t x = INT16_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_S32: { int32_t x = INT32_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_S64: { int64_t x = INT64_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_U8: { uint8_t x = UINT8_MAX; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_U16: { uint16_t x = UINT16_MAX; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_U32: { uint32_t x = UINT32_MAX; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_U64: { uint64_t x = UINT64_MAX; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_F32: { float x = -FLT_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_F64: { double x = -DBL_MIN; memcpy(v, &x, sizeof x); break; }
    case HAMR_K_STRING: {
      uint32_t len = d->capacity;
      memcpy(v, &len, sizeof len);
      memset(v + d->bytes_offset, 0x01, d->capacity); /* every byte a control: \u0001 */
      break;
    }
    case HAMR_K_ENUM: {
      uint32_t best = 0;
      for (uint32_t i = 1; i < d->n_names; i++) {
        if (strlen(d->names[i]) > strlen(d->names[best])) best = i;
      }
      memcpy(v, &best, sizeof best);
      break;
    }
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->present_offset != HAMR_DESC_NO_STORAGE) v[f->present_offset] = 1;
        if (f->offset != HAMR_DESC_NO_STORAGE) fill_max(f->type, v + f->offset);
      }
      break;
    case HAMR_K_ARRAY:
      for (uint32_t i = 0; i < d->length; i++) fill_max(d->elem, v + d->elems_offset + (size_t) i * d->elem->size);
      break;
    default: break;
  }
}

static hamr_codec_status enc(const hamr_codec *c, const hamr_desc *d, const void *v, uint8_t *buf, size_t cap,
                             size_t *len, hamr_codec_error *err) {
  hamr_buffer_writer b;
  hamr_writer w = hamr_buffer_writer_init(&b, buf, cap);
  hamr_codec_status s = hamr_codec_encode(c, d, v, &w, err);
  *len = b.len;
  return s;
}

static void exact(const hamr_desc *d, bool pretty, size_t generated) {
  hamr_sergen_json_options o;
  o.pretty = pretty;
  hamr_codec c = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, &o);
  size_t max = hamr_codec_max_size(&c, d);
  EXPECT(max == generated, "%s %s: max_size %zu, generated %zu", d->name, pretty ? "pretty" : "compact", max, generated);
  uint8_t *v = (uint8_t *) calloc(1, d->size > 0 ? d->size : 1);
  fill_max(d, v);
  uint8_t *buf = (uint8_t *) malloc(max + 1);
  size_t len = 0;
  hamr_codec_error err;
  hamr_codec_status s = enc(&c, d, v, buf, max, &len, &err);
  EXPECT(s == HAMR_CODEC_OK && len == max, "%s %s: a maximal value: status %u, %zu bytes, max_size %zu (%s at %s)",
         d->name, pretty ? "pretty" : "compact", (unsigned) s, len, max, err.message ? err.message : "", err.path);
  /* every smaller writer is full; ASan catches a write past the copy's end */
  for (size_t cap = 0; cap < max && failures == 0; cap++) {
    uint8_t *small = (uint8_t *) malloc(cap > 0 ? cap : 1);
    s = enc(&c, d, v, small, cap, &len, &err);
    EXPECT(s == HAMR_CODEC_ERR_FULL && len <= cap, "%s: capacity %zu: status %u, %zu bytes", d->name, cap, (unsigned) s, len);
    free(small);
  }
  free(buf);
  free(v);
}

/* one invalid value at a time in a container's fields (and the elements and fields one level down):
 * the status and the value path, with err NULL too */
static void invalid_at(const hamr_desc *root, const hamr_desc *d, uint8_t *base, uint8_t *v, const char *path) {
  hamr_codec c = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, NULL);
  size_t max = hamr_codec_max_size(&c, root);
  uint8_t *buf = (uint8_t *) malloc(max + 1);
  hamr_codec_error err;
  size_t len;
  uint8_t saved[64];
  hamr_codec_status want = HAMR_CODEC_OK;
  for (int variant = 0; variant < 2; variant++) {
    size_t n = d->size < sizeof saved ? d->size : sizeof saved;
    memcpy(saved, v, n);
    if (d->kind == HAMR_K_ENUM && variant == 0) { uint32_t e = d->n_names; memcpy(v, &e, 4); want = HAMR_CODEC_ERR_RANGE; }
    else if (d->kind == HAMR_K_BOOL && variant == 0) { v[0] = 2; want = HAMR_CODEC_ERR_RANGE; }
    else if (d->kind == HAMR_K_STRING && variant == 0) { uint32_t l = d->capacity + 1; memcpy(v, &l, 4); want = HAMR_CODEC_ERR_STRING; }
    else if (d->kind == HAMR_K_STRING && variant == 1) { uint32_t l = 1; memcpy(v, &l, 4); v[d->bytes_offset] = 0xFF; want = HAMR_CODEC_ERR_STRING; }
    else continue;
    hamr_codec_status s = enc(&c, root, base, buf, max, &len, &err);
    EXPECT(s == want && err.kind == want && strcmp(err.path, path) == 0 && err.message != NULL,
           "%s: invalid %s: status %u, path '%s', expected %u at '%s'", root->name, d->name, (unsigned) s, err.path, (unsigned) want, path);
    EXPECT(enc(&c, root, base, buf, max, &len, NULL) == want, "%s: invalid %s with err NULL", root->name, d->name);
    if (d->kind == HAMR_K_STRING) {
      uint32_t l = d->capacity; memcpy(v, &l, 4);
      memset(v + d->bytes_offset, 0x01, d->capacity);
    } else {
      memcpy(v, saved, n);
    }
  }
  free(buf);
}

static void invalid(const hamr_desc *root) {
  uint8_t *base = (uint8_t *) calloc(1, root->size > 0 ? root->size : 1);
  fill_max(root, base);
  hamr_codec c = hamr_sergen_json_codec(&hamr_gumbox_sergen_json_annotations, NULL);
  uint8_t *buf = (uint8_t *) malloc(hamr_codec_max_size(&c, root) + 1);
  hamr_codec_error err;
  size_t len;
  for (uint32_t i = 0; i < root->n_fields; i++) {
    const hamr_field *f = &root->fields[i];
    if (f->present_offset != HAMR_DESC_NO_STORAGE) {
      base[f->present_offset] = 2;
      hamr_codec_status s = enc(&c, root, base, buf, hamr_codec_max_size(&c, root), &len, &err);
      EXPECT(s == HAMR_CODEC_ERR_RANGE && strcmp(err.path, f->name) == 0, "%s: presence flag 2 of %s: status %u at '%s'",
             root->name, f->name, (unsigned) s, err.path);
      base[f->present_offset] = 1;
    }
    if (f->offset == HAMR_DESC_NO_STORAGE) continue;
    const hamr_desc *t = f->type;
    invalid_at(root, t, base, base + f->offset, f->name);
    char path[HAMR_CODEC_PATH_MAX];
    if (t->kind == HAMR_K_RECORD) {
      for (uint32_t j = 0; j < t->n_fields; j++) {
        snprintf(path, sizeof path, "%s.%s", f->name, t->fields[j].name);
        invalid_at(root, t->fields[j].type, base, base + f->offset + t->fields[j].offset, path);
      }
    } else if (t->kind == HAMR_K_ARRAY) {
      snprintf(path, sizeof path, "%s[%u]", f->name, (unsigned) (t->length - 1));
      invalid_at(root, t->elem, base, base + f->offset + t->elems_offset + (size_t) (t->length - 1) * t->elem->size, path);
    }
  }
  free(buf);
  free(base);
}

int main(void) {
  for (uint32_t i = 0; i < HAMR_GUMBOX_DESC_COUNT; i++) {
    const hamr_desc *d = hamr_gumbox_descs[i];
    if (d->kind == HAMR_K_EMPTY) continue;
    exact(d, false, hamr_gumbox_sergen_json_max_compact[i]);
    exact(d, true, hamr_gumbox_sergen_json_max_pretty[i]);
  }
  for (uint32_t i = 0; i < HAMR_GUMBOX_DESC_COUNT; i++) {
    if (hamr_gumbox_descs[i]->kind == HAMR_K_CONTAINER) invalid(hamr_gumbox_descs[i]);
  }
  printf("max_size exact, too-small writers full, invalid values reported, for %u descriptors; %d failures\n", (unsigned) HAMR_GUMBOX_DESC_COUNT, failures);
  return failures == 0 ? 0 : 1;
}
