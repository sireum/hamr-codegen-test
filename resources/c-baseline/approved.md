# The frozen baseline of the old C scanner (Phase 9, §8 step 8)

This directory stands in for the old C reporting scanner (`CParser`) once it is deleted
(`doc/RobustParsers-phase9-c-plan.md`, DC4). `CReporterParityTest`'s replay reads each frozen `CFile` back and runs
Phase 4's comparison (`doc/RobustParsers-phase4-plan.md`, matrix C1–C4, DC1) against the projection of the robust index
(`CLegacyProjection`), unchanged. Regenerating these files is like regenerating golden files: only with the owner's
explicit approval.

## Provenance

- **Old reader:** `CParser.scala` as last changed in codegen `b661b8bc`, read at codegen `3d707c26` with test
  `b660fc76` and the Phase 9 generator (a test of `CReporterParityTest`, removed with the old reader; the review
  archive keeps it), on 2026-12-24.
- **Corpus:** Phase 4's parity corpus: every `.c` under the test resources (symlinks not followed, so not the INSPECTA
  checkout): 2,169 files. Plus the parity test's 8 differential fixtures and the 4 inputs of its tampering negatives.
- **Deduplication:** 2,181 labels hold 1,055 distinct inputs. An input is the file's text; its id is the first 16 hex
  digits of the text's SHA-256.
- **How it was made:** with `HAMR_C_BASELINE_OUT=<new dir>`, the generator lists the corpus, the fixtures, and the
  negatives' inputs, deduplicates them, writes each input under its file name in a fresh directory, runs the old
  scanner on that copy, checks that the copy reads as the original does (every record, positions with their uri
  included) and that the format reads back to the same records, and records the categories of Phase 4's comparison of
  the projection, each of which must be an equal (`=`) or a matrix-allowed (`~`) one.

## Files

- `manifest.tsv`: per input: id, the text's SHA-256, its file name, whether the old scanner read it (`read`,
  `rejected`), and every label it was found under (`resources:`, `fixture:`, `negative:`), separated by ` | `.
- `inputs/<id>.c.txt`: the inputs, stored byte for byte (`.gitattributes`: one fixture has CRLF line ends), named so
  that no corpus walker picks them up.
- `old-values.txt`: per input, a `#` line (id, file name, outcome), then:
  - for one the old scanner read: its complete `CFile`, one record per item in its order: `M` a function (name, return
    type, position), `V` a variable (name, type, whether `volatile`, position). A position is
    `uri|beginLine|beginColumn|endLine|endColumn|offset|length`. Then an `A` line per category of the comparison, with
    its count (equal ones included, so a lost comparison is a difference too);
  - for one it rejected: an `E` line with the old scanner's error (the input's directory written `<dir>`).

  Tabs, newlines, carriage returns, and backslashes inside fields are escaped as `\t`, `\n`, `\r`, `\\`.

## Counts

- 1,055 inputs: the old scanner read 1,040 (2,808 records: 1,683 functions, 1,125 variables) and rejected 15.
- Equal comparisons: 1,666 function positions (217 inputs) and 1,097 variable positions (155 inputs).

## Approved differences (Phase 4's matrix)

Each is checked by the comparison against the construct that allows it (Phase 4 plan, step 9 and its reviews):

| Category | Inputs | Count |
|---|---|---|
| `~ projection: a function or variable the old scanner does not record (C4)` | 959 | 6,014 |
| `~ old method: a prototype, read through the next body` | 6 | 6 |
| `~ old field: a parameter` | 4 | 10 |
| `~ old field: inside a function body` | 4 | 9 |
| `~ old method: from its prototype through the definition's body` | 4 | 4 |
| `~ old field: inside a struct, union, or enum` | 3 | 9 |
| `~ old method: empty name` | 2 | 2 |
| `~ old method: stopped inside its body (a brace in a literal)` | 2 | 4 |
| `~ old method: inside a directive` | 1 | 1 |

No other category is approved. The replay requires each input to give exactly its `A` lines, with their counts. The
projection as a whole must also equal what DC1's rules give from the index, computed by the test without the
projection's code: each function definition and file-scope variable, in order, once, at its legacy extent. Added in
Phase 9 (the replay's tampering of a C4 item, and the Codex p9c review); every input passes it with its frozen counts
unchanged.
