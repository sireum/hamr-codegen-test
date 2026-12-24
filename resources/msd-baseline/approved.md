# The frozen baseline of the old MSD reader (Phase 9, §8 step 8)

This directory stands in for the old Microkit system description reader (`MSDParser`, SAX) once it is deleted
(`doc/RobustParsers-phase9-msd-plan.md`, DS1). `MsdReporterParityTest`'s replay projects every input here with the
robust reader (`MsdLegacyProjection` over the XML index) and compares the result with the old reader's frozen values.
Regenerating these files is like regenerating golden files: only with the owner's explicit approval.

## Provenance

- **Old reader:** `MSDParser.scala` as last changed in codegen `8d001344` (deleted in the Phase 9 switch-over), run
  from codegen `245b5f78` with test `ea3ae8d3` and the Phase 9 generator, on 2026-12-23. The generator was a test of
  `MsdReporterParityTest`, removed with the old reader; the review archive keeps it
  (`phase9-msd/MsdReporterParityTest-with-generator.scala`, with the old reader beside it).
- **Corpus:** the parity corpus of Phase 6: every `.system` description containing `<system` under the test resources
  (INSPECTA-models at `c2e54413`) and under `results/`, and those inside the expected-result bundles (written out with
  their schedule files): 183 descriptions. Plus the parity test's 16 fixtures (8 differential, 8 damage).
- **Deduplication:** 199 labels hold 55 distinct inputs. An input is the description's text and its schedule file's
  text (when the description has an `xi:include` and the file exists beside it); its id is the first 16 hex digits of
  the description's SHA-256, a dash, and the first 8 of the schedule's (or `none`).
- **How it was made:** with `HAMR_MSD_BASELINE_OUT=<new dir>`, the generator lists the corpus and the
  fixtures, deduplicates them, places each input in a fresh directory as the replay places it (the description under
  its file name, the schedule at its `href`), runs the old reader on that copy, and checks that the copy reads as the
  original does.

## Files

- `manifest.tsv`: per input: id, the description's SHA-256, its file name, the `href` (or `-`), the schedule's
  SHA-256 (or `-`), whether the old reader read it (`read`, `rejected`), and every label it was found under
  (`resources:`, `results:`, `bundles:<bundle>::<entry>`, `fixture:`), separated by ` | `.
- `inputs/<id>.system.txt`, `inputs/<id>.schedule.txt`: the inputs (named so that no corpus walker picks them up).
- `old-values.txt`: per input, a `#` line (id, file name, outcome), then:
  - for one the old reader read: an `E` line per element of its system, in document order as the parity test flattens
    it (each element's kind and attribute values, matrix rows M1, M3–M5), with the old begin and end line and column
    (M2; the old offsets and lengths are 0); then an `A` line per approved difference category with its count;
  - for one it rejected: an `X` line with the old reader's error.

  Tabs, newlines, carriage returns, and backslashes inside fields are escaped as `\t`, `\n`, `\r`, `\\`.

## Counts

- 55 inputs: the old reader read 42 (2,078 elements, deduplicated; 9,314 over the 165 corpus descriptions it reads)
  and rejected 13: 5 from the corpus (two initial drafts without a schedule, a domain-scheduler proposal, a
  case-transition model, and the board-level VM description, found 17 times) and the 8 damage fixtures.

## Approved differences (the compatibility matrix, `RobustParsers-phase6-plan.md`)

- **Content (M1, M3–M5):** equal, element for element, in order, except the `fixture:dtd-entity` input: SAX expands
  a DTD-defined entity in an attribute, the robust reader keeps it as written and warns (category `content`, 1).
- **Positions (M2, DF1 (b)), checked on every element against an independent scan of the text:**
  - the robust position is the element's own span, from the `<` through the end tag's `>` (inclusive), with offset
    and length;
  - the old end is one column after the robust end, on the same line (no category: the replay requires it);
  - the old begin equals the robust begin, except where the old reader's line-based search picks another `<` on the
    line where the start tag ends: categories `legacy: another '<'` (1, `fixture:comment-after`) and
    `legacy: same-line tag` (1, `fixture:same-line`). The replay checks each old begin against what that rule gives.
- **Inputs the old reader rejects:** the robust reader reads them, or warns and gives none, without an exception.

No other category is approved. The replay requires each input to give exactly its `A` lines.
