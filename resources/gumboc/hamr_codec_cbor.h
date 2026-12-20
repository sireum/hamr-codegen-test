/* A test-only codec backend (milestone 1, step 4d; ~/devel/archive/ros2-unit-testing/m1/step4/PLAN.md,
 * "6. Backend 2"): exact CBOR (RFC 8949) through HAMR's codec interface (hamr_codec.h), with no
 * per-model annotations, to prove the seam and to carry a binary payload in the replay envelope.
 *
 * Wire profile (RFC 8949 alone does not make NaNs exact):
 * - F32 always as a 4-byte float (0xfa), F64 as an 8-byte one (0xfb), written from the raw bits, never
 *   shortened;
 * - a Boolean as 0xf4 / 0xf5; a Character as an unsigned integer; an integer in its shortest head
 *   (major type 0, or 1 when negative); a String as a text string of its bytes; an enum as a text
 *   string of its element's name;
 * - a record or container as a map of its fields in descriptor order, keyed by field name (text);
 *   an array as an array of its elements; art.Empty as an empty map; an option (an event port) as an
 *   array of 0 or 1 elements;
 * - no tags, no root tag (the envelope binds the root), definite lengths only.
 * The profile is canonical (each value has one encoding) but it is not RFC 8949 4.2's deterministic
 * encoding: map keys follow the descriptor's order, and floats are never shortened.
 * The writer refuses a String or enum name that is not valid UTF-8 (a text string must be).
 * The reader is strict: exactly this profile (shortest heads, the field names in order, the exact
 * float widths), with the type checks of hamr_codec.h.
 *
 * Capabilities HAMR_CAP_NAN_BITS | HAMR_CAP_ANY_CHAR | HAMR_CAP_NO_ALLOC; options may mask the first
 * two, for the sidecar tests: without NAN_BITS every NaN is written as the canonical NaN (and a
 * non-canonical NaN read is an error), without ANY_CHAR a Character outside Unicode as U+FFFD (and one
 * read is an error). */
#ifndef HAMR_CODEC_CBOR_H
#define HAMR_CODEC_CBOR_H

#include "hamr_codec.h"

#ifdef __cplusplus
extern "C" {
#endif

#define HAMR_CBOR_ID "test-cbor"
#define HAMR_CBOR_VERSION 1u

/* capabilities masked off (HAMR_CAP_NAN_BITS, HAMR_CAP_ANY_CHAR) */
typedef struct hamr_cbor_options {
  uint32_t mask;
} hamr_cbor_options;

/* the codec; options may be NULL (every capability) */
hamr_codec hamr_cbor_codec(const hamr_cbor_options *o);

#ifdef __cplusplus
}
#endif

#endif /* HAMR_CODEC_CBOR_H */
