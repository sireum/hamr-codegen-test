/* The test-only CBOR backend (hamr_codec_cbor.h): writer, max_size and strict reader over the
 * descriptors. Integers are read and written by kind (no byte-order assumption); floats by their bits. */
#include <string.h>

#include "hamr_codec_cbor.h"

#define CB_ALL_CAPS (HAMR_CAP_NAN_BITS | HAMR_CAP_ANY_CHAR | HAMR_CAP_NO_ALLOC)

static uint32_t cb_caps(const hamr_cbor_options *o) {
  return CB_ALL_CAPS & ~(o != NULL ? (o->mask & (HAMR_CAP_NAN_BITS | HAMR_CAP_ANY_CHAR)) : 0u);
}

/* --- the value path and errors (shared by both directions) --- */

typedef struct cb_path {
  char path[HAMR_CODEC_PATH_MAX];
  size_t len;
} cb_path;

static void cb_path_append(cb_path *p, const char *t, size_t n) {
  size_t room = sizeof p->path - 1 - p->len;
  if (n > room) {
    n = room;
  }
  memcpy(p->path + p->len, t, n);
  p->len += n;
  p->path[p->len] = '\0';
}

static size_t cb_push_field(cb_path *p, const char *name) {
  size_t saved = p->len;
  if (p->len > 0) {
    cb_path_append(p, ".", 1);
  }
  cb_path_append(p, name, strlen(name));
  return saved;
}

static size_t cb_push_index(cb_path *p, uint32_t i) {
  size_t saved = p->len;
  char d[12];
  size_t k = sizeof d;
  d[--k] = ']';
  do {
    d[--k] = (char) ('0' + i % 10u);
    i /= 10u;
  } while (i > 0);
  d[--k] = '[';
  cb_path_append(p, d + k, sizeof d - k);
  return saved;
}

static void cb_pop(cb_path *p, size_t saved) {
  p->len = saved;
  p->path[saved] = '\0';
}

static void cb_set_error(hamr_codec_error *err, hamr_codec_status kind, size_t offset, const cb_path *p, const char *message) {
  if (err != NULL) {
    err->kind = kind;
    err->offset = offset;
    memcpy(err->path, p->path, p->len + 1);
    err->message = message;
  }
}

static void cb_clear(hamr_codec_error *err) {
  if (err != NULL) {
    err->kind = HAMR_CODEC_OK;
    err->offset = 0;
    err->path[0] = '\0';
    err->message = NULL;
  }
}

/* --- scalars by kind --- */

static int64_t cb_get_s(uint32_t kind, const uint8_t *v) {
  switch (kind) {
    case HAMR_K_S8: { int8_t x; memcpy(&x, v, 1); return x; }
    case HAMR_K_S16: { int16_t x; memcpy(&x, v, 2); return x; }
    case HAMR_K_S32: { int32_t x; memcpy(&x, v, 4); return x; }
    default: { int64_t x; memcpy(&x, v, 8); return x; }
  }
}

static uint64_t cb_get_u(uint32_t kind, const uint8_t *v) {
  switch (kind) {
    case HAMR_K_U8: { uint8_t x; memcpy(&x, v, 1); return x; }
    case HAMR_K_U16: { uint16_t x; memcpy(&x, v, 2); return x; }
    case HAMR_K_U32:
    case HAMR_K_CHAR:
    case HAMR_K_ENUM: { uint32_t x; memcpy(&x, v, 4); return x; }
    default: { uint64_t x; memcpy(&x, v, 8); return x; }
  }
}

static void cb_set_s(uint32_t kind, uint8_t *v, int64_t x) {
  switch (kind) {
    case HAMR_K_S8: { int8_t y = (int8_t) x; memcpy(v, &y, 1); break; }
    case HAMR_K_S16: { int16_t y = (int16_t) x; memcpy(v, &y, 2); break; }
    case HAMR_K_S32: { int32_t y = (int32_t) x; memcpy(v, &y, 4); break; }
    default: memcpy(v, &x, 8); break;
  }
}

static void cb_set_u(uint32_t kind, uint8_t *v, uint64_t x) {
  switch (kind) {
    case HAMR_K_U8: { uint8_t y = (uint8_t) x; memcpy(v, &y, 1); break; }
    case HAMR_K_U16: { uint16_t y = (uint16_t) x; memcpy(v, &y, 2); break; }
    case HAMR_K_U32:
    case HAMR_K_CHAR:
    case HAMR_K_ENUM: { uint32_t y = (uint32_t) x; memcpy(v, &y, 4); break; }
    default: memcpy(v, &x, 8); break;
  }
}

static int64_t cb_min(uint32_t kind) {
  switch (kind) {
    case HAMR_K_S8: return INT8_MIN;
    case HAMR_K_S16: return INT16_MIN;
    case HAMR_K_S32: return INT32_MIN;
    default: return INT64_MIN;
  }
}

static int64_t cb_max_s(uint32_t kind) {
  switch (kind) {
    case HAMR_K_S8: return INT8_MAX;
    case HAMR_K_S16: return INT16_MAX;
    case HAMR_K_S32: return INT32_MAX;
    default: return INT64_MAX;
  }
}

static uint64_t cb_max_u(uint32_t kind) {
  switch (kind) {
    case HAMR_K_U8: return UINT8_MAX;
    case HAMR_K_U16: return UINT16_MAX;
    case HAMR_K_U32:
    case HAMR_K_CHAR: return UINT32_MAX;
    default: return UINT64_MAX;
  }
}

/* a head's size for an argument */
static size_t cb_head_size(uint64_t arg) {
  return arg < 24u ? 1u : arg <= 0xFFu ? 2u : arg <= 0xFFFFu ? 3u : arg <= 0xFFFFFFFFu ? 5u : 9u;
}

static bool cb_utf8(const uint8_t *s, size_t n);

/* --- the writer --- */

typedef struct cbw {
  uint32_t caps;
  hamr_writer *out;
  hamr_codec_error *err;
  hamr_codec_status status;
  cb_path p;
} cbw;

static void cbw_fail(cbw *w, hamr_codec_status kind, const char *message) {
  if (w->status == HAMR_CODEC_OK) {
    w->status = kind;
    cb_set_error(w->err, kind, 0, &w->p, message);
  }
}

static void cbw_put(cbw *w, const uint8_t *b, size_t n) {
  if (w->status != HAMR_CODEC_OK) {
    return;
  }
  if (n > 0 && !w->out->write(w->out->ctx, b, n)) {
    cbw_fail(w, HAMR_CODEC_ERR_FULL, "the writer is full");
  }
}

static void cbw_head(cbw *w, uint8_t major, uint64_t arg) {
  uint8_t b[9];
  size_t n = cb_head_size(arg);
  uint8_t m = (uint8_t) (major << 5);
  switch (n) {
    case 1: b[0] = (uint8_t) (m | arg); break;
    case 2: b[0] = (uint8_t) (m | 24u); break;
    case 3: b[0] = (uint8_t) (m | 25u); break;
    case 5: b[0] = (uint8_t) (m | 26u); break;
    default: b[0] = (uint8_t) (m | 27u); break;
  }
  for (size_t i = 1; i < n; i++) {
    b[i] = (uint8_t) (arg >> (8 * (n - 1 - i)));
  }
  cbw_put(w, b, n);
}

static void cbw_text(cbw *w, const char *t, size_t n) {
  cbw_head(w, 3, n);
  cbw_put(w, (const uint8_t *) t, n);
}

static void cbw_value(cbw *w, const hamr_desc *d, const uint8_t *v);

static void cbw_value(cbw *w, const hamr_desc *d, const uint8_t *v) {
  if (w->status != HAMR_CODEC_OK) {
    return;
  }
  switch (d->kind) {
    case HAMR_K_BOOL: {
      uint8_t b = v[0] != 0 ? 0xf5u : 0xf4u;
      cbw_put(w, &b, 1);
      return;
    }
    case HAMR_K_CHAR: {
      uint64_t c = cb_get_u(HAMR_K_CHAR, v);
      if ((w->caps & HAMR_CAP_ANY_CHAR) == 0 && c > 0x10FFFFu) {
        c = 0xFFFDu;
      }
      cbw_head(w, 0, c);
      return;
    }
    case HAMR_K_S8:
    case HAMR_K_S16:
    case HAMR_K_S32:
    case HAMR_K_S64: {
      int64_t x = cb_get_s(d->kind, v);
      if (x >= 0) {
        cbw_head(w, 0, (uint64_t) x);
      } else {
        cbw_head(w, 1, (uint64_t) (-(x + 1))); /* -1 - x, without overflow at INT64_MIN */
      }
      return;
    }
    case HAMR_K_U8:
    case HAMR_K_U16:
    case HAMR_K_U32:
    case HAMR_K_U64:
      cbw_head(w, 0, cb_get_u(d->kind, v));
      return;
    case HAMR_K_F32: {
      uint32_t b;
      memcpy(&b, v, 4);
      if ((w->caps & HAMR_CAP_NAN_BITS) == 0 && (b & 0x7fffffffu) > 0x7f800000u) {
        b = 0x7fc00000u;
      }
      uint8_t o[5] = {0xfau, (uint8_t) (b >> 24), (uint8_t) (b >> 16), (uint8_t) (b >> 8), (uint8_t) b};
      cbw_put(w, o, 5);
      return;
    }
    case HAMR_K_F64: {
      uint64_t b;
      memcpy(&b, v, 8);
      if ((w->caps & HAMR_CAP_NAN_BITS) == 0 && (b & 0x7fffffffffffffffu) > 0x7ff0000000000000u) {
        b = 0x7ff8000000000000u;
      }
      uint8_t o[9];
      o[0] = 0xfbu;
      for (int i = 0; i < 8; i++) {
        o[1 + i] = (uint8_t) (b >> (8 * (7 - i)));
      }
      cbw_put(w, o, 9);
      return;
    }
    case HAMR_K_STRING: {
      uint32_t len;
      memcpy(&len, v, 4);
      if (len > d->capacity) {
        cbw_fail(w, HAMR_CODEC_ERR_STRING, "a String over capacity");
        return;
      }
      if (!cb_utf8(v + d->bytes_offset, len)) {
        cbw_fail(w, HAMR_CODEC_ERR_STRING, "a String that is not valid UTF-8");
        return;
      }
      cbw_text(w, (const char *) (v + d->bytes_offset), len);
      return;
    }
    case HAMR_K_ENUM: {
      uint32_t e;
      memcpy(&e, v, 4);
      if (e >= d->n_names) {
        cbw_fail(w, HAMR_CODEC_ERR_RANGE, "an enum value out of range");
        return;
      }
      if (!cb_utf8((const uint8_t *) d->names[e], strlen(d->names[e]))) {
        cbw_fail(w, HAMR_CODEC_ERR_UNSUPPORTED, "an enum name that is not valid UTF-8");
        return;
      }
      cbw_text(w, d->names[e], strlen(d->names[e]));
      return;
    }
    case HAMR_K_EMPTY:
      cbw_head(w, 5, 0);
      return;
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      cbw_head(w, 5, d->n_fields);
      for (uint32_t i = 0; i < d->n_fields && w->status == HAMR_CODEC_OK; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->offset == HAMR_DESC_NO_STORAGE && f->type->kind != HAMR_K_EMPTY) {
          cbw_fail(w, HAMR_CODEC_ERR_UNSUPPORTED, "a field without storage that is not art.Empty");
          return;
        }
        size_t saved = cb_push_field(&w->p, f->name);
        cbw_text(w, f->name, strlen(f->name));
        if (f->present_offset != HAMR_DESC_NO_STORAGE) {
          bool present = v[f->present_offset] != 0;
          cbw_head(w, 4, present ? 1u : 0u);
          if (present) {
            cbw_value(w, f->type, f->offset == HAMR_DESC_NO_STORAGE ? NULL : v + f->offset);
          }
        } else if (f->offset == HAMR_DESC_NO_STORAGE) {
          cbw_value(w, f->type, NULL);
        } else {
          cbw_value(w, f->type, v + f->offset);
        }
        cb_pop(&w->p, saved);
      }
      return;
    case HAMR_K_ARRAY:
      cbw_head(w, 4, d->length);
      for (uint32_t i = 0; i < d->length && w->status == HAMR_CODEC_OK; i++) {
        size_t saved = cb_push_index(&w->p, i);
        cbw_value(w, d->elem, v + d->elems_offset + (size_t) i * d->elem->size);
        cb_pop(&w->p, saved);
      }
      return;
    default:
      cbw_fail(w, HAMR_CODEC_ERR_UNSUPPORTED, "an unknown descriptor kind");
      return;
  }
}

static hamr_codec_status cb_encode(const hamr_codec *c, const hamr_desc *d, const void *value, hamr_writer *out,
                                   hamr_codec_error *err) {
  cbw w;
  w.caps = c->caps;
  w.out = out;
  w.err = err;
  w.status = HAMR_CODEC_OK;
  w.p.path[0] = '\0';
  w.p.len = 0;
  cb_clear(err);
  cbw_value(&w, d, (const uint8_t *) value);
  return w.status;
}

/* --- max_size --- */

/* a + b, saturating at SIZE_MAX (which means "does not fit") */
static size_t cb_add(size_t a, size_t b) {
  return a > SIZE_MAX - b ? SIZE_MAX : a + b;
}

static size_t cb_mul(size_t a, size_t b) {
  return (b != 0 && a > SIZE_MAX / b) ? SIZE_MAX : a * b;
}

static size_t cb_max(const hamr_desc *d) {
  switch (d->kind) {
    case HAMR_K_BOOL:
      return 1;
    case HAMR_K_CHAR:
    case HAMR_K_S32:
    case HAMR_K_U32:
    case HAMR_K_F32:
      return 5;
    case HAMR_K_S8:
    case HAMR_K_U8:
      return 2;
    case HAMR_K_S16:
    case HAMR_K_U16:
      return 3;
    case HAMR_K_S64:
    case HAMR_K_U64:
    case HAMR_K_F64:
      return 9;
    case HAMR_K_STRING:
      return cb_add(cb_head_size(d->capacity), d->capacity);
    case HAMR_K_ENUM: {
      size_t m = 0;
      for (uint32_t i = 0; i < d->n_names; i++) {
        size_t n = strlen(d->names[i]);
        size_t s = cb_add(cb_head_size(n), n);
        if (s > m) {
          m = s;
        }
      }
      return m;
    }
    case HAMR_K_EMPTY:
      return 1;
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER: {
      size_t m = cb_head_size(d->n_fields);
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        size_t n = strlen(f->name);
        m = cb_add(m, cb_add(cb_head_size(n), n));
        size_t v = f->offset == HAMR_DESC_NO_STORAGE ? 1u : cb_max(f->type);
        m = cb_add(m, f->present_offset != HAMR_DESC_NO_STORAGE ? cb_add(1, v) : v);
      }
      return m;
    }
    case HAMR_K_ARRAY:
      return cb_add(cb_head_size(d->length), cb_mul(cb_max(d->elem), d->length));
    default:
      return SIZE_MAX;
  }
}

static size_t cb_max_size(const hamr_codec *c, const hamr_desc *d) {
  (void) c;
  size_t m = cb_max(d);
  return m == SIZE_MAX ? 0 : m;
}

/* --- the reader --- */

typedef struct cbr {
  uint32_t caps;
  const uint8_t *in;
  size_t len;
  size_t pos;
  hamr_codec_error *err;
  hamr_codec_status status;
  cb_path p;
} cbr;

static bool cbr_fail(cbr *r, hamr_codec_status kind, size_t at, const char *message) {
  if (r->status == HAMR_CODEC_OK) {
    r->status = kind;
    cb_set_error(r->err, kind, at, &r->p, message);
  }
  return false;
}

/* a head of a definite major type in its shortest form */
static bool cbr_head(cbr *r, uint8_t major, uint64_t *arg) {
  size_t at = r->pos;
  if (r->pos >= r->len) {
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "the input ends");
  }
  uint8_t ib = r->in[r->pos++];
  if ((ib >> 5) != major) {
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "a value of another major type");
  }
  uint8_t ai = (uint8_t) (ib & 31u);
  size_t n;
  if (ai < 24u) {
    *arg = ai;
    return true;
  } else if (ai == 24u) {
    n = 1;
  } else if (ai == 25u) {
    n = 2;
  } else if (ai == 26u) {
    n = 4;
  } else if (ai == 27u) {
    n = 8;
  } else {
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "an indefinite length or a reserved head");
  }
  if (r->len - r->pos < n) {
    r->pos = r->len;
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "the input ends");
  }
  uint64_t a = 0;
  for (size_t i = 0; i < n; i++) {
    a = (a << 8) | r->in[r->pos++];
  }
  if (cb_head_size(a) != 1 + n) {
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "a head not in its shortest form");
  }
  *arg = a;
  return true;
}

/* a text string: its bytes in place */
static bool cbr_text(cbr *r, const uint8_t **t, size_t *n) {
  uint64_t a;
  size_t at = r->pos;
  if (!cbr_head(r, 3, &a)) {
    return false;
  }
  if (a > r->len - r->pos) {
    r->pos = r->len;
    return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "the input ends");
  }
  *t = r->in + r->pos;
  *n = (size_t) a;
  r->pos += (size_t) a;
  return true;
}

/* strict UTF-8: no overlong forms, surrogates or code points above U+10FFFF */
static bool cb_utf8(const uint8_t *s, size_t n) {
  size_t i = 0;
  while (i < n) {
    uint8_t b = s[i];
    uint32_t c;
    size_t k;
    if (b < 0x80u) {
      i++;
      continue;
    } else if (b >= 0xC2u && b <= 0xDFu) {
      c = b & 0x1Fu;
      k = 1;
    } else if (b >= 0xE0u && b <= 0xEFu) {
      c = b & 0x0Fu;
      k = 2;
    } else if (b >= 0xF0u && b <= 0xF4u) {
      c = b & 0x07u;
      k = 3;
    } else {
      return false;
    }
    if (n - i - 1 < k) {
      return false;
    }
    for (size_t j = 1; j <= k; j++) {
      if ((s[i + j] & 0xC0u) != 0x80u) {
        return false;
      }
      c = (c << 6) | (s[i + j] & 0x3Fu);
    }
    if ((k == 2 && (c < 0x800u || (c >= 0xD800u && c <= 0xDFFFu))) || (k == 3 && (c < 0x10000u || c > 0x10FFFFu))) {
      return false;
    }
    i += k + 1;
  }
  return true;
}

static bool cbr_value(cbr *r, const hamr_desc *d, uint8_t *v);

static bool cbr_value(cbr *r, const hamr_desc *d, uint8_t *v) {
  size_t at = r->pos;
  uint64_t a;
  switch (d->kind) {
    case HAMR_K_BOOL: {
      if (r->pos >= r->len) {
        return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "the input ends");
      }
      uint8_t b = r->in[r->pos++];
      if (b != 0xf4u && b != 0xf5u) {
        return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "not a Boolean");
      }
      bool x = b == 0xf5u;
      memcpy(v, &x, sizeof x);
      return true;
    }
    case HAMR_K_CHAR:
      if (!cbr_head(r, 0, &a)) {
        return false;
      }
      if (a > UINT32_MAX) {
        return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "a Character out of range");
      }
      if ((r->caps & HAMR_CAP_ANY_CHAR) == 0 && a > 0x10FFFFu) {
        return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "a Character outside Unicode, which the codec does not hold");
      }
      cb_set_u(HAMR_K_CHAR, v, a);
      return true;
    case HAMR_K_S8:
    case HAMR_K_S16:
    case HAMR_K_S32:
    case HAMR_K_S64: {
      if (r->pos >= r->len) {
        return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "the input ends");
      }
      bool neg = (r->in[r->pos] >> 5) == 1u;
      if (!cbr_head(r, neg ? 1u : 0u, &a)) {
        return false;
      }
      if (!neg) {
        if (a > (uint64_t) cb_max_s(d->kind)) {
          return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "an integer out of range");
        }
        cb_set_s(d->kind, v, (int64_t) a);
      } else {
        /* -1 - a >= min  <=>  a <= -1 - min */
        if (a > (uint64_t) (-(cb_min(d->kind) + 1))) {
          return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "an integer out of range");
        }
        cb_set_s(d->kind, v, -1 - (int64_t) a);
      }
      return true;
    }
    case HAMR_K_U8:
    case HAMR_K_U16:
    case HAMR_K_U32:
    case HAMR_K_U64:
      if (!cbr_head(r, 0, &a)) {
        return false;
      }
      if (a > cb_max_u(d->kind)) {
        return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "an integer out of range");
      }
      cb_set_u(d->kind, v, a);
      return true;
    case HAMR_K_F32: {
      if (r->len - r->pos < 5 || r->in[r->pos] != 0xfau) {
        return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "not a 4-byte float");
      }
      uint32_t b = ((uint32_t) r->in[r->pos + 1] << 24) | ((uint32_t) r->in[r->pos + 2] << 16) |
                   ((uint32_t) r->in[r->pos + 3] << 8) | r->in[r->pos + 4];
      r->pos += 5;
      if ((r->caps & HAMR_CAP_NAN_BITS) == 0 && (b & 0x7fffffffu) > 0x7f800000u && b != 0x7fc00000u) {
        return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "a NaN the codec does not hold");
      }
      memcpy(v, &b, 4);
      return true;
    }
    case HAMR_K_F64: {
      if (r->len - r->pos < 9 || r->in[r->pos] != 0xfbu) {
        return cbr_fail(r, HAMR_CODEC_ERR_SYNTAX, at, "not an 8-byte float");
      }
      uint64_t b = 0;
      for (int i = 1; i <= 8; i++) {
        b = (b << 8) | r->in[r->pos + (size_t) i];
      }
      r->pos += 9;
      if ((r->caps & HAMR_CAP_NAN_BITS) == 0 && (b & 0x7fffffffffffffffu) > 0x7ff0000000000000u && b != 0x7ff8000000000000u) {
        return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "a NaN the codec does not hold");
      }
      memcpy(v, &b, 8);
      return true;
    }
    case HAMR_K_STRING: {
      const uint8_t *t;
      size_t n;
      if (!cbr_text(r, &t, &n)) {
        return false;
      }
      if (n > d->capacity) {
        return cbr_fail(r, HAMR_CODEC_ERR_STRING, at, "a String over capacity");
      }
      if (!cb_utf8(t, n)) {
        return cbr_fail(r, HAMR_CODEC_ERR_STRING, at, "invalid UTF-8");
      }
      uint32_t len = (uint32_t) n;
      memcpy(v, &len, 4);
      if (n > 0) {
        memcpy(v + d->bytes_offset, t, n);
      }
      memset(v + d->bytes_offset + n, 0, d->capacity - n);
      return true;
    }
    case HAMR_K_ENUM: {
      const uint8_t *t;
      size_t n;
      if (!cbr_text(r, &t, &n)) {
        return false;
      }
      for (uint32_t i = 0; i < d->n_names; i++) {
        if (strlen(d->names[i]) == n && memcmp(d->names[i], t, n) == 0) {
          cb_set_u(HAMR_K_ENUM, v, i);
          return true;
        }
      }
      return cbr_fail(r, HAMR_CODEC_ERR_RANGE, at, "not an element of the enum");
    }
    case HAMR_K_EMPTY:
      if (!cbr_head(r, 5, &a)) {
        return false;
      }
      return a == 0 ? true : cbr_fail(r, HAMR_CODEC_ERR_FIELD, at, "art.Empty with fields");
    case HAMR_K_RECORD:
    case HAMR_K_CONTAINER:
      if (!cbr_head(r, 5, &a)) {
        return false;
      }
      if (a != d->n_fields) {
        return cbr_fail(r, HAMR_CODEC_ERR_FIELD, at, "a missing or extra field");
      }
      for (uint32_t i = 0; i < d->n_fields; i++) {
        const hamr_field *f = &d->fields[i];
        if (f->offset == HAMR_DESC_NO_STORAGE && f->type->kind != HAMR_K_EMPTY) {
          return cbr_fail(r, HAMR_CODEC_ERR_UNSUPPORTED, r->pos, "a field without storage that is not art.Empty");
        }
        size_t saved = cb_push_field(&r->p, f->name);
        size_t kat = r->pos;
        const uint8_t *t;
        size_t n;
        if (!cbr_text(r, &t, &n)) {
          return false;
        }
        if (strlen(f->name) != n || memcmp(f->name, t, n) != 0) {
          return cbr_fail(r, HAMR_CODEC_ERR_FIELD, kat, "a missing, extra or out-of-order field");
        }
        if (f->present_offset != HAMR_DESC_NO_STORAGE) {
          size_t oat = r->pos;
          if (!cbr_head(r, 4, &a)) {
            return false;
          }
          if (a > 1) {
            return cbr_fail(r, HAMR_CODEC_ERR_LENGTH, oat, "an option of more than one value");
          }
          bool present = a == 1;
          memcpy(v + f->present_offset, &present, sizeof present);
          if (f->offset == HAMR_DESC_NO_STORAGE) {
            if (present && !cbr_value(r, f->type, NULL)) {
              return false;
            }
          } else if (present) {
            if (!cbr_value(r, f->type, v + f->offset)) {
              return false;
            }
          } else {
            memset(v + f->offset, 0, f->type->size);
          }
        } else if (!cbr_value(r, f->type, f->offset == HAMR_DESC_NO_STORAGE ? NULL : v + f->offset)) {
          return false;
        }
        cb_pop(&r->p, saved);
      }
      return true;
    case HAMR_K_ARRAY:
      if (!cbr_head(r, 4, &a)) {
        return false;
      }
      if (a != d->length) {
        return cbr_fail(r, HAMR_CODEC_ERR_LENGTH, at, "an array of the wrong length");
      }
      for (uint32_t i = 0; i < d->length; i++) {
        size_t saved = cb_push_index(&r->p, i);
        if (!cbr_value(r, d->elem, v + d->elems_offset + (size_t) i * d->elem->size)) {
          return false;
        }
        cb_pop(&r->p, saved);
      }
      return true;
    default:
      return cbr_fail(r, HAMR_CODEC_ERR_UNSUPPORTED, at, "an unknown descriptor kind");
  }
}

static hamr_codec_status cb_decode(const hamr_codec *c, const hamr_desc *d, const uint8_t *in, size_t len, bool allow_trailing,
                                   size_t *consumed, void *value, hamr_codec_error *err) {
  cbr r;
  r.caps = c->caps;
  r.in = in;
  r.len = len;
  r.pos = 0;
  r.err = err;
  r.status = HAMR_CODEC_OK;
  r.p.path[0] = '\0';
  r.p.len = 0;
  cb_clear(err);
  if (!cbr_value(&r, d, (uint8_t *) value)) {
    return r.status;
  }
  if (!allow_trailing && r.pos != len) {
    cbr_fail(&r, HAMR_CODEC_ERR_TRAILING, r.pos, "input after the value");
    return r.status;
  }
  if (consumed != NULL) {
    *consumed = r.pos;
  }
  return HAMR_CODEC_OK;
}

hamr_codec hamr_cbor_codec(const hamr_cbor_options *o) {
  hamr_codec c;
  c.id = HAMR_CBOR_ID;
  c.version = HAMR_CBOR_VERSION;
  c.caps = cb_caps(o);
  c.wire = HAMR_WIRE_BINARY;
  c.annotations = NULL;
  c.annotations_hashes = NULL;
  c.n_annotations_hashes = 0;
  c.options = o;
  c.encode = cb_encode;
  c.decode = cb_decode;
  c.max_size = cb_max_size;
  return c;
}
