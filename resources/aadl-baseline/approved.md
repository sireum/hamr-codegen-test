# The frozen baseline of the old AADL scanner (Phase 9, §8 step 8)

This directory stands in for the old AADL scanner of the system report (`ReportUtil.parseAadl`) once it is deleted
(`doc/RobustParsers-phase9-aadl-plan.md`, DA6). `AadlReporterParityTest`'s replay reads each frozen result back and
runs Phase 5's comparison (`doc/RobustParsers-phase5-plan.md`, matrix A1–A6, DA1, DA2) against the projection of the
robust index (`AadlLegacyProjection`), unchanged. Regenerating these files is like regenerating golden files: only with
the owner's explicit approval.

## Provenance

- **Old reader:** `ReportUtil.parseAadl` with `ParsingUtil.getNameH`, read at codegen `c646691c` with test
  `c114f687` and the Phase 9 generator (a test of `AadlReporterParityTest`, removed with the old reader; the review
  archive keeps it), on 2026-12-24.
- **Corpus:** Phase 5's parity corpus: every model directory two levels under the test resources' `models` (122), the
  10 in the INSPECTA-models checkout there (its own repository, git-ignored in the test repository, at `c2e54413`)
  included. Plus the parity test's 10 differential fixtures.
- **An input** is a model directory: its `.aadl` files (symbolic links not followed, as the reader lists them) with
  their paths relative to it. Its id is the first 16 hex digits of the SHA-256 of its files' relative paths and the
  SHA-256 of their texts. 132 labels hold 86 distinct inputs. A file's id is the first 16 hex digits of its text's
  SHA-256; the 86 inputs hold 289 distinct files.
- **How it was made:** with `HAMR_AADL_BASELINE_OUT=<new dir>`, the generator lists the corpus and the fixtures,
  deduplicates them, writes each input's files under their relative paths in a fresh directory, runs the old scanner on
  that copy, checks that the copy reads as the original does (every record, positions with their uri included) and that
  the format reads back to the same records, and records the categories of Phase 5's comparison of the projection, each
  of which must be an equal (`=`) or a matrix-allowed (`~`) one.

## Files

- `manifest.tsv`: per input: id, whether the old scanner read it (`read`, `rejected`), its number of files, and every
  label it was found under (`resources:`, `fixture:`), separated by ` | `. One input has no `.aadl` file: the 44
  directories without one (SysML-only models, and the INSPECTA-models checkout's `.git`, `.github`, and `.claude`).
- `models.tsv`: per input and file: the input's id, the file's relative path, and the file's id.
- `files/<id>.aadl.txt`: the files, each once, stored byte for byte (`.gitattributes`: one fixture has CRLF line ends),
  named so that no corpus walker picks them up.
- `old-values.txt`: per input, a `#` line (id, outcome), then:
  - for one the old scanner read: its complete result, one record per line in the maps' order: `P` a package, then its
    `L` library annexes (annex name, position), its `Y` ambiguous names, and its `K` classifiers (name, position,
    `uncertain`), each followed by its `G` subclauses (annex name, position) and its `U` uncertain and `Z` ambiguous
    annex names; `/` ends the package. A position is `uri|beginLine|beginColumn|endLine|endColumn|offset|length`. Then
    an `A` line per category of the comparison, with its count (equal ones included, so a lost comparison is a
    difference too);
  - for one it rejected: an `E` line with the old scanner's halt (the input's directory written `<dir>`).

  Tabs, newlines, carriage returns, and backslashes inside fields are escaped as `\t`, `\n`, `\r`, `\\`.

## Counts

- 86 inputs: the old scanner read 85 (2,251 record lines: 236 packages, 1,679 classifiers, 65 GUMBO subclauses, 35
  library annexes) and rejected 1 (the PCA pump model: a comment containing `package ` on a line, which the old
  scanner took for a second package declaration, and halted on); 289 distinct files.
- Equal comparisons: 1,588 classifiers on their header's line with the same end (DA1), 53 GUMBO subclauses.

## Approved differences (Phase 5's matrix)

Each is checked by the comparison against the source's tokens (Phase 5 plan, step 7 and the p5b–p5d reviews):

| Category | Inputs | Count |
|---|---|---|
| `~ A2: a classifier the old scanner does not read` | 73 | 691 |
| `~ ambiguous: a package declared in several files` | 7 | 18 |
| `~ DA2: a GUMBO subclause named in another case` | 5 | 9 |
| `~ old: a classifier inside the extent of a one-line classifier before it` | 5 | 5 |
| `~ old: a one-line classifier read on to a later `end <name>` line` | 5 | 5 |
| `~ DA2: the old scanner ended the GUMBO subclause at a later annex's **};` | 2 | 2 |
| `~ ambiguous: a classifier declared twice` | 1 | 2 |

No other category is approved. The replay requires each input to give exactly its `A` lines, with their counts. The
projection as a whole must also agree with the source's tokens on its own (added in Phase 9, DA9, and bound to each
package by the Codex p9d review): every package the source declares is in it once, or reported ambiguous when declared
in several places; within each package's own extent, every classifier the source declares is in it once, or ambiguous
when declared more than once, and each classifier is at its own declaration, with as many GUMBO subclauses as the
source has, each where the source has it. Every input passes it, the one the old scanner rejected included, with its
frozen counts unchanged.
