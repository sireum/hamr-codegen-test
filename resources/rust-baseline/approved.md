# The frozen baseline of the old Rust scanner (Phase 9, §8 step 8)

This directory stands in for the old Rust reporting scanner (`RustParser`) once it is deleted
(`doc/RobustParsers-phase9-rust-plan.md`, DR1). `RustReporterParityTest`'s replay reads each frozen `RustFile` back and
runs Phase 3's comparison (`doc/RobustParsers-phase3-plan.md`, matrix rows 1–19) against the projection of the robust
index (`RustLegacyProjection`), unchanged. Regenerating these files is like regenerating golden files: only with the
owner's explicit approval.

## Provenance

- **Old reader:** `RustParser.scala` as of codegen `c7b55001`, with test `dbd8702e` and the Phase 9 generator (a test
  of `RustReporterParityTest`, removed with the old reader; the review archive keeps it), on 2026-12-23.
- **Corpus:** Phase 3's parity corpus: every `.rs` under the test resources (symlinks not followed, so not the
  INSPECTA checkout) and under `results/`: 6,718 files (1,957 in resources, 4,761 in `results/`). Plus the parity
  test's 9 differential fixtures.
- **Deduplication:** 6,727 labels hold 1,319 distinct inputs. An input is the file's text and whether the reporter reads
  it as user-modifiable (a name ending in `_app.rs`: GUMBO clauses only inside markers); its id is the first 16 hex
  digits of the text's SHA-256, a dash, and `app` or `gen`.
- **How it was made:** with `HAMR_RUST_BASELINE_OUT=<new dir>`, the generator lists the corpus and the fixtures,
  deduplicates them, writes each input under its file name in a fresh directory, runs the old scanner on that copy,
  checks that the copy reads as the original does and that the format reads back to the same records, and records the
  categories of Phase 3's comparison of the projection, each of which must be an equal (`=`) or a matrix-allowed (`~`)
  one.

## Files

- `manifest.tsv`: per input: id, the text's SHA-256, its file name, whether the old scanner read it (`read`,
  `rejected`), and every label it was found under (`resources:`, `results:`, `fixture:`), separated by ` | `.
- `inputs/<id>.rs.txt`: the inputs, stored byte for byte (`.gitattributes`: one fixture has CRLF line ends), named so
  that no corpus walker picks them up.
- `old-values.txt`: per input, a `#` line (id, file name, outcome), then:
  - for one the old scanner read: its complete `RustFile`, one record per line, every field: `F` a function (key, name,
    visibility, `isConst`, `isOpen`, kind, position), followed by its `Q` blocks (`requires`/`ensures`,
    `isRequiresBlock`) and their `C` clauses (id, position); `K` a constant; `D` a field (key, name, visibility,
    `isGhost`, position); `S`, `I` (with its generic parameter), `T`, `X` a struct, impl, trait, or extern block, with
    its members up to `/`. Maps are written in their order with their keys. A position is
    `uri|beginLine|beginColumn|endLine|endColumn|offset|length`. Then an `A` line per category of the comparison, with
    its count (equal ones included, so a lost comparison is a difference too);
  - for one it rejected: an `E` line with the old scanner's error (the input's directory written `<dir>`).

  Tabs, newlines, carriage returns, and backslashes inside fields are escaped as `\t`, `\n`, `\r`, `\\`.

## Counts

- 1,319 inputs: the old scanner read 1,226 (26,155 record lines; 12,542 functions) and rejected 93.
- Equal comparisons: 12,409 function, 1,571 field, 1,365 impl, 548 struct, 426 trait, 306 constant, and 203 extern
  positions; 337 clauses with begin and end equal.

## Approved differences (Phase 3's matrix)

Each is checked by the comparison against the construct that allows it (Phase 3 plan, "Progress" and its review):

| Category | Inputs' count |
|---|---|
| `~ struct: old position unfinished (a struct without braces)` (D1) | 219 |
| `~ fn: old position drifted` (D1) | 128 |
| `~ items: extern fn or extern crate read as an extern block by the old scanner` (row 10) | 78 |
| `~ fields: non-pub fields now visible` (row 2) | 48 |
| `~ clause ids: attribute-form contract now read` (row 18) | 47 |
| `~ clause end corrected` (D2) | 36 |
| `~ const: old scanner ended at a ';' inside it` (D1) | 12 |
| `~ fn: old scanner ended at a ';' inside it` (D1) | 5 |
| `~ const: old position drifted` (D1) | 4 |
| `~ extern: the old scanner starts it at an earlier `extern crate`` (row 10) | 3 |
| `~ clause ids: the old scanner swallows the id after an entry ending in white space before its comma` (row 19) | 1 |
| `~ clause ids: a marker form the old scanner does not know` | 1 |

No other category is approved. The replay requires each input to give exactly its `A` lines, with their counts.
