package org.sireum.hamr.codegen.test.microkit

// Tests of the migration of existing user-editable files that lack regions codegen now emits
// (MarkerMigration; plan step 7 of hamr/codegen/doc/GumboVerusInvariants-design.md, O9).
//
// models/DataInvariants/migration holds real pairs: an INSPECTA app file as committed
// (<name>_existing.rs) and the app file codegen generates for it today, which the writer used to
// leave next to it as a _fixme (<name>_generated.rs): Isolette's mmm (verus! syntax, compute
// without requires), temp-control's tcp_tct (verus! syntax, notify without a contract, generated
// in attribute syntax) and isolate-ethernet's ArduPilot (plain Rust, which the writer leaves as it
// is, with a warning, since 2026-12-25: MarkerMigration.plainRustSkippable).  The other cases are small
// texts.  Results are checked to keep every existing line, in order, and, where it matters, are
// verified with Verus when `verus` is on the PATH (cancelled otherwise).
//
// Plan step 8a adds MarkerMigration.relocate (moving a GUMBO library's developer functions out of
// a lib.rs generated before that step; GumboLibraryTests runs it through the writer on a real
// one) and the adoption of a manifest entry an older codegen wrote outside the region.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.common.StringUtil
import org.sireum.hamr.codegen.common.containers.{Marker, PlaceholderMarker, RelocateMove}
import org.sireum.hamr.codegen.common.util.ResourceUtil
import org.sireum.hamr.codegen.microkit.util.MarkerMigration
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class MarkerMigrationTests extends TestSuite with TestScratch {

  val fixtures: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "DataInvariants" / "migration"
  val scratch: Os.Path = scratchBase / "hamr-marker-migration-test"

  def fixture(name: Predef.String): Predef.String = (fixtures / name).read.value

  // the markers a generated text has, as the generators declare them
  def markersOf(generated: Predef.String): ISZ[Marker] = {
    var r = ISZ[Marker]()
    for (l <- generated.split("\n")) {
      val t = l.trim
      if (t.startsWith("// BEGIN MARKER ")) r = r :+ Marker.createSlashMarker(String(t.substring(9)))
      else if (t.startsWith("// PLACEHOLDER MARKER ")) r = r :+ Marker.createSlashPlaceholderMarker(String(t.substring(15)))
      else if (t.startsWith("# BEGIN MARKER ")) r = r :+ Marker.createHashMarker(String(t.substring(8)))
      else if (t.startsWith("# PLACEHOLDER MARKER ")) r = r :+ Marker.createHashPlaceholderMarker(String(t.substring(14)))
    }
    r
  }

  // the expected block markers `existing` lacks, as the writer computes them
  def missingIn(existing: Predef.String, markers: ISZ[Marker]): ISZ[Marker] = {
    val sections = StringUtil.collectSectionsR(None(), conversions.String.toCis(String(existing)), "test", markers, Reporter.create)
    markers.filter((m: Marker) => !m.isInstanceOf[PlaceholderMarker] && !sections.contains(m.id))
  }

  def migrate(fileName: Predef.String, existing: Predef.String, generated: Predef.String): MarkerMigration.Result = {
    val markers = markersOf(generated)
    MarkerMigration.migrate(fileName = String(fileName), existing = String(existing), generated = String(generated),
      markers = markers, missing = missingIn(existing, markers))
  }

  def migrated(fileName: Predef.String, existing: Predef.String, generated: Predef.String): Predef.String = {
    val r = migrate(fileName, existing, generated)
    assert(r.textOpt.nonEmpty, s"not migrated: ${r.reasons}")
    r.textOpt.get.value
  }

  // every line of `before` is in `after`, in order, and `after` has `added` more lines
  def keeps(before: Predef.String, after: Predef.String, added: Int): Unit = {
    val b = before.split("\n", -1).toList
    val a = after.split("\n", -1).toList
    assert(a.size - b.size == added, s"expected $added new lines, got ${a.size - b.size}:\n$after")
    var rest = a
    for (l <- b) {
      rest = rest.dropWhile(_ != l)
      assert(rest.nonEmpty, s"line lost: '$l'\n$after")
      rest = rest.tail
    }
  }

  def squash(s: Predef.String): Predef.String = s.replaceAll("\\s+", " ")

  def verusOk(code: Predef.String): (Boolean, Predef.String) = {
    if (!proc"which verus".run().ok) cancel("verus is not on the PATH")
    val f = scratch / "probe.rs"
    f.up.mkdirAll()
    f.writeOver(String(code))
    val r = Os.proc(ISZ[String]("verus", "--crate-name", "probe", "--crate-type", "lib", "-Awarnings", f.value)).run()
    (r.ok, s"${r.out}\n${r.err}")
  }

  // ---- the INSPECTA files ----

  "Isolette mmm (verus!, compute with ensures only): requires and the region go before ensures" in {
    val existing = fixture("mmm_existing.rs")
    val after = migrated("thermostat_mt_mmm_mmm_app.rs", existing, fixture("mmm_generated.rs"))
    val block = fixture("mmm_generated.rs").split("\n").dropWhile(!_.contains("BEGIN MARKER TIME TRIGGERED REQUIRES"))
      .takeWhile(!_.contains("END MARKER TIME TRIGGERED REQUIRES")).length + 1
    keeps(existing, after, block + 1)
    assert(after.contains(
      """      api: &mut thermostat_mt_mmm_mmm_Application_Api<API>)
        |      requires
        |        // BEGIN MARKER TIME TRIGGERED REQUIRES
        |        // D-Inv Isolette_Data_Model::TempWstatus.i, in port current_tempWstatus
        |        data_inv::Isolette_Data_Model::D_Inv_TempWstatus_i_spec(old(api).current_tempWstatus),
        |        // END MARKER TIME TRIGGERED REQUIRES
        |      ensures
        |        // BEGIN MARKER TIME TRIGGERED ENSURES""".stripMargin), after)
    // a second run has nothing to add
    assert(missingIn(after, markersOf(fixture("mmm_generated.rs"))).isEmpty)
  }

  "temp-control tcp_tct (verus! file, generated in attribute syntax): notify gets both clauses before its body" in {
    val existing = fixture("tcp_tct_existing.rs")
    val after = migrated("tcp_tct_app.rs", existing, fixture("tcp_tct_generated.rs"))
    assert(squash(after).contains(squash(
      """    pub fn notify(
        |      &mut self,
        |      channel: microkit_channel)
        |      requires
        |        // BEGIN MARKER NOTIFY REQUIRES""".stripMargin)), after)
    assert(squash(after).contains(squash(
      """        // END MARKER NOTIFY REQUIRES
        |      ensures
        |        // BEGIN MARKER NOTIFY ENSURES""".stripMargin)), after)
    assert(squash(after).contains(squash(
      """        // END MARKER NOTIFY ENSURES
        |    {
        |      // this method is called when the monitor does not handle the passed in channel""".stripMargin)), after)
    // the clauses keep the file's indentation: notify is at 4, its keywords at 6, its clauses at 8
    assert(after.contains("\n      requires\n        // BEGIN MARKER NOTIFY REQUIRES\n"), after)
    assert(missingIn(after, markersOf(fixture("tcp_tct_generated.rs"))).isEmpty)
  }

  "isolate-ethernet ArduPilot (plain Rust) is not migrated" in {
    val r = migrate("seL4_ArduPilot_ArduPilot_app.rs", fixture("ardupilot_existing.rs"), fixture("ardupilot_generated.rs"))
    assert(r.textOpt.isEmpty && !r.fatal && r.reasons.elements.exists(_.value.contains("is not Verus code")), r.reasons.string)
  }

  // ---- small cases ----

  // verus! syntax: a compute whose generated contract has requires and ensures
  val generatedVerus: Predef.String =
    """use vstd::prelude::*;
       |verus! {
       |  pub open spec fn p(x: u8) -> bool { x < 200 }
       |  pub struct S { pub v: u8 }
       |  impl S {
       |    pub fn timeTriggered<A: Copy>(&mut self, x: u8, a: A)
       |      requires
       |        // BEGIN MARKER TIME TRIGGERED REQUIRES
       |        p(x),
       |        // END MARKER TIME TRIGGERED REQUIRES
       |      ensures
       |        // BEGIN MARKER TIME TRIGGERED ENSURES
       |        final(self).v == x,
       |        // END MARKER TIME TRIGGERED ENSURES
       |    {
       |      self.v = x;
       |    }
       |  }
       |}
       |""".stripMargin

  def existingVerus(contract: Predef.String, before: Predef.String = ""): Predef.String =
    s"""use vstd::prelude::*;
       |verus! {
       |  pub open spec fn p(x: u8) -> bool { x < 200 }
       |  pub struct S { pub v: u8 }
       |  impl S {
       |$before    pub fn timeTriggered<A: Copy>(&mut self, x: u8, a: A)
       |$contract    {
       |      self.v = x;
       |    }
       |  }
       |}
       |""".stripMargin

  val ensuresOnly: Predef.String =
    """      ensures
      |        // BEGIN MARKER TIME TRIGGERED ENSURES
      |        final(self).v == x,
      |        // END MARKER TIME TRIGGERED ENSURES
      |""".stripMargin

  "verus!: no requires keyword: keyword and region go before ensures, and Verus accepts the result" in {
    val existing = existingVerus(ensuresOnly)
    val after = migrated("a_app.rs", existing, generatedVerus)
    keeps(existing, after, 4)
    assert(after.contains("    pub fn timeTriggered<A: Copy>(&mut self, x: u8, a: A)\n      requires\n        // BEGIN MARKER TIME TRIGGERED REQUIRES\n        p(x),\n        // END MARKER TIME TRIGGERED REQUIRES\n      ensures\n"), after)
    val (ok, out) = verusOk(after)
    assert(ok, out)
  }

  "verus!: a requires keyword left by a deleted placeholder is reused" in {
    val existing = existingVerus("      requires\n" + ensuresOnly)
    val after = migrated("a_app.rs", existing, generatedVerus)
    keeps(existing, after, 3)
    assert(after.split("\n").count(_.trim == "requires") == 1, after)
    val (ok, out) = verusOk(after)
    assert(ok, out)
  }

  // a caller that breaks the generated requires p(x)
  val badCaller: Predef.String = "    pub fn caller(&mut self)\n    {\n      self.timeTriggered(255u8, 0u8);\n    }\n"

  "verus!: the migrated requires is in force: a caller that breaks it fails to verify" in {
    val existing = existingVerus(ensuresOnly, before = badCaller)
    val (okBefore, outBefore) = verusOk(existing)
    assert(okBefore, outBefore)
    val after = migrated("a_app.rs", existing, generatedVerus)
    val (ok, out) = verusOk(after)
    assert(!ok && out.contains("precondition not satisfied"), out)
  }

  "verus!: nothing is inserted inside a block comment or a string (Codex implementation review, P1)" in {
    val comment = migrate("a_app.rs", existingVerus("      requires /* explanation\n       */\n        true,\n" + ensuresOnly), generatedVerus)
    assert(comment.textOpt.isEmpty && !comment.fatal && comment.reasons.string.value.contains("inside a comment or string literal"), comment.reasons.string)
    val str = migrate("a_app.rs", existingVerus("      requires \"a\n\" == \"a\n\",\n" + ensuresOnly), generatedVerus)
    assert(str.textOpt.isEmpty && !str.fatal && str.reasons.string.value.contains("inside a comment or string literal"), str.reasons.string)
  }

  "verus!: a block in the contract isn't taken for the body (Codex implementation review, P2)" in {
    val existing = existingVerus("      requires\n      {\n        true\n      },\n      ensures\n        true,\n")
    val (okBefore, outBefore) = verusOk(existing)
    assert(okBefore, outBefore)
    val r = migrate("a_app.rs", existing, generatedVerus)
    assert(r.textOpt.isEmpty && !r.fatal && r.reasons.string.value.contains("may be part of fn timeTriggered"), r.reasons.string)
    // the last clause a block, no comma
    val last = migrate("a_app.rs", existingVerus("      ensures\n      {\n        true\n      }\n"), generatedVerus)
    assert(last.textOpt.isEmpty && last.reasons.string.value.contains("may be part of"), last.reasons.string)
  }

  "verus!: handwritten requires clauses stay after the region" in {
    val existing = existingVerus("      requires\n        x < 100,\n        x > 0\n" + ensuresOnly)
    val after = migrated("a_app.rs", existing, generatedVerus)
    keeps(existing, after, 3)
    assert(after.contains("        // END MARKER TIME TRIGGERED REQUIRES\n        x < 100,\n        x > 0\n      ensures"), after)
    val (ok, out) = verusOk(after)
    assert(ok, out)
  }

  "verus!: a fn without a contract gets the keywords before its body" in {
    val existing = existingVerus("")
    val after = migrated("a_app.rs", existing, generatedVerus)
    keeps(existing, after, 8)
    val (ok, out) = verusOk(after)
    assert(ok, out)
  }

  "comments and strings that look like code don't confuse the scan" in {
    val existing = existingVerus(ensuresOnly,
      before = "    // fn timeTriggered( { ensures requires\n    /* fn timeTriggered { */\n    pub const S1: &str = \"fn timeTriggered( {\";\n")
    val after = migrated("a_app.rs", existing, generatedVerus)
    keeps(existing, after, 4)
  }

  "fall back: the fn twice, a decreases or where clause, a keyword sharing its line, no body" in {
    val g = generatedVerus
    def reasons(existing: Predef.String): Predef.String = {
      val r = migrate("a_app.rs", existing, g)
      assert(r.textOpt.isEmpty && !r.fatal, r.textOpt.string)
      r.reasons.string.value
    }
    assert(reasons(existingVerus(ensuresOnly, before = "    pub fn timeTriggered(&self) {}\n")).contains("2 times"))
    assert(reasons(existingVerus("      decreases x\n" + ensuresOnly)).contains("decreases"))
    assert(reasons(existingVerus("      where A: Clone\n" + ensuresOnly)).contains("where"))
    assert(reasons(existingVerus("      ensures final(self).v == x,\n")).contains("shares its line"))
    val braceOnSignature = existingVerus(ensuresOnly).replace("        // END MARKER TIME TRIGGERED ENSURES\n    {", "        // END MARKER TIME TRIGGERED ENSURES\n    { // body")
      .replace("{ // body", "{ let _y = 1;")
    assert(reasons(braceOnSignature).contains("line of its own"))
  }

  // attribute syntax
  val attrPrelude: Predef.String =
    """use vstd::prelude::*;
      |use verus_builtin_macros::*;
      |verus! {
      |pub open spec fn p(x: u8) -> bool { x < 200 }
      |pub struct S { pub v: u8 }
      |}
      |""".stripMargin

  val generatedAttr: Predef.String =
    attrPrelude +
    """#[verus_verify]
      |impl S {
      |  #[verus_spec(
      |    requires
      |      // BEGIN MARKER NOTIFY REQUIRES
      |      p(self.v),
      |      // END MARKER NOTIFY REQUIRES
      |    ensures
      |      // BEGIN MARKER NOTIFY ENSURES
      |      p(final(self).v),
      |      // END MARKER NOTIFY ENSURES
      |  )]
      |  pub fn notify(&mut self, c: u32)
      |  {
      |  }
      |}
      |""".stripMargin

  // a caller that breaks the generated requires p(self.v)
  val badAttrCaller: Predef.String = "  pub fn caller(&mut self)\n  {\n    self.v = 255;\n    self.notify(0);\n  }\n"

  "attribute syntax: a fn without #[verus_spec] gets one right above it, after its doc comments" in {
    val existing = attrPrelude +
      """#[verus_verify]
        |impl S {
        |  /// called for other channels
        |  #[allow(unused)]
        |  pub fn notify(&mut self, c: u32)
        |  {
        |  }
        |  pub fn caller(&mut self)
        |  {
        |    self.v = 255;
        |    self.notify(0);
        |  }
        |}
        |""".stripMargin
    val (okBefore, outBefore) = verusOk(existing)
    assert(okBefore, outBefore)
    val after = migrated("a_app.rs", existing, generatedAttr)
    assert(after.contains(
      """  /// called for other channels
        |  #[allow(unused)]
        |  #[verus_spec(
        |    requires
        |      // BEGIN MARKER NOTIFY REQUIRES
        |      p(self.v),
        |      // END MARKER NOTIFY REQUIRES
        |    ensures
        |      // BEGIN MARKER NOTIFY ENSURES
        |      p(final(self).v),
        |      // END MARKER NOTIFY ENSURES
        |  )]
        |  pub fn notify(&mut self, c: u32)""".stripMargin), after)
    // the new contract is in force
    val (ok, out) = verusOk(after)
    assert(!ok && out.contains("precondition not satisfied") && !out.contains("error: postcondition"), out)
    val (okNoCaller, outNoCaller) = verusOk(after.replace(badAttrCaller, ""))
    assert(okNoCaller, outNoCaller)
  }

  "attribute syntax: #[verus_verify] on another item doesn't make a plain fn Verus code (Codex implementation review, P2)" in {
    val plainImpl =
      """impl S {
        |  pub fn notify(&mut self, c: u32)
        |  {
        |  }
        |}
        |""".stripMargin
    val elsewhere = migrate("a_app.rs", attrPrelude + "#[verus_verify]\nfn other() {}\n" + plainImpl, generatedAttr)
    assert(elsewhere.textOpt.isEmpty && elsewhere.reasons.string.value.contains("is not Verus code"), elsewhere.reasons.string)
    val external = migrate("a_app.rs", attrPrelude + "#[verus_verify(external)]\n" + plainImpl, generatedAttr)
    assert(external.textOpt.isEmpty && external.reasons.string.value.contains("is not Verus code"), external.reasons.string)
    // on the fn itself, or on its impl through a path, it does
    val onFn = migrated("a_app.rs", attrPrelude + "impl S {\n  #[verus_verify]\n  pub fn notify(&mut self, c: u32)\n  {\n  }\n}\n", generatedAttr)
    assert(onFn.contains("  #[verus_verify]\n  #[verus_spec(\n"), onFn)
    val path = migrated("a_app.rs", attrPrelude + "#[verus_builtin_macros::verus_verify]\n" + plainImpl, generatedAttr)
    assert(path.contains("  #[verus_spec(\n    requires\n"), path)
    val (ok, out) = verusOk(path)
    assert(ok, out)
  }

  "attribute syntax: an existing #[verus_spec] with ensures only gets requires before it" in {
    val existing = attrPrelude +
      """#[verus_verify]
        |impl S {
        |  #[verus_spec(
        |    ensures
        |      // BEGIN MARKER NOTIFY ENSURES
        |      p(final(self).v),
        |      // END MARKER NOTIFY ENSURES
        |  )]
        |  pub fn notify(&mut self, c: u32)
        |  {
        |    self.v = 0;
        |  }
        |}
        |""".stripMargin
    val (okBefore, outBefore) = verusOk(existing)
    assert(okBefore, outBefore)
    val after = migrated("a_app.rs", existing, generatedAttr)
    keeps(existing, after, 4)
    assert(after.contains("  #[verus_spec(\n    requires\n      // BEGIN MARKER NOTIFY REQUIRES\n      p(self.v),\n      // END MARKER NOTIFY REQUIRES\n    ensures\n"), after)
    val (ok, out) = verusOk(after)
    assert(ok, out)
  }

  "only allowlisted regions are migrated" in {
    val g = "fn f()\n  requires\n    // BEGIN MARKER OTHER\n    a,\n    // END MARKER OTHER\n{\n}\n"
    val r = migrate("a_app.rs", "verus! {\nfn f()\n{\n}\n}\n", g)
    assert(r.textOpt.isEmpty && r.reasons.string.value.contains("not a region codegen adds"), r.reasons.string)
  }

  // ---- Cargo.toml ----

  val generatedToml: Predef.String =
    """[package]
      |name = "c"
      |
      |[dependencies]
      |data = { path = "../data" }
      |# BEGIN MARKER GUMBO CARGO DEPENDENCIES
      |data_inv = { path = "../data_inv" }
      |# END MARKER GUMBO CARGO DEPENDENCIES
      |
      |# PLACEHOLDER MARKER R2U2 CARGO DEPENDENCIES
      |
      |[dev-dependencies]
      |proptest = "1"
      |""".stripMargin

  "Cargo.toml: the region is added at the end of [dependencies]" in {
    val existing = "[package]\nname = \"c\"\n\n[dependencies]\ndata = { path = \"../data\" }\nmine = \"1\"\n\n# PLACEHOLDER MARKER R2U2 CARGO DEPENDENCIES\n\n[dev-dependencies]\nproptest = \"1\"\n"
    val after = migrated("Cargo.toml", existing, generatedToml)
    assert(after == "[package]\nname = \"c\"\n\n[dependencies]\ndata = { path = \"../data\" }\nmine = \"1\"\n\n# PLACEHOLDER MARKER R2U2 CARGO DEPENDENCIES\n# BEGIN MARKER GUMBO CARGO DEPENDENCIES\ndata_inv = { path = \"../data_inv\" }\n# END MARKER GUMBO CARGO DEPENDENCIES\n\n[dev-dependencies]\nproptest = \"1\"\n", after)
  }

  "Cargo.toml: a hand-added key is an error naming its line; a TOML form the scan can misread falls back" in {
    val hand = migrate("Cargo.toml", "[dependencies]\ndata_inv = { path = \"../../data_inv\" }\n", generatedToml)
    assert(hand.fatal && hand.reasons.string.value.contains("line 2 declares `data_inv` by hand"), hand.reasons.string)
    // Codex's counterexamples: a header inside a multiline string, and a subtable of the key
    val multiline = migrate("Cargo.toml", "[package]\ndescription = \"\"\"\n[dependencies]\n\"\"\"\n\n[dependencies.data]\npath = \"../data\"\n", generatedToml)
    assert(multiline.textOpt.isEmpty && !multiline.fatal && multiline.reasons.string.value.contains("multiline string"), multiline.reasons.string)
    val sub = migrate("Cargo.toml", "[dependencies]\ndata = \"1\"\n\n[dependencies.data_inv]\npath = \"../data_inv\"\n", generatedToml)
    assert(sub.textOpt.isEmpty && !sub.fatal && sub.reasons.string.value.contains("subtable"), sub.reasons.string)
    val twice = migrate("Cargo.toml", "[dependencies]\na = \"1\"\n[dependencies]\nb = \"1\"\n", generatedToml)
    assert(twice.textOpt.isEmpty && twice.reasons.string.value.contains("twice"), twice.reasons.string)
  }

  "Cargo.toml: other TOML spellings of the same key or table (Codex implementation review, P2)" in {
    for (q <- Seq("'data_inv'", "\"data_inv\"", "data_inv.path", "\"data_inv\" . path", "data_inv .path")) {
      val r = migrate("Cargo.toml", s"[dependencies]\ndata = \"1\"\n$q = \"../data_inv\"\n", generatedToml)
      assert(r.fatal && r.reasons.string.value.contains("line 3 declares `data_inv` by hand"), s"$q: ${r.reasons}")
    }
    def fallsBack(toml: Predef.String, why: Predef.String): Unit = {
      val r = migrate("Cargo.toml", toml, generatedToml)
      assert(r.textOpt.isEmpty && !r.fatal && r.reasons.string.value.contains(why), s"$toml: ${r.reasons}")
    }
    fallsBack("[dependencies]\ndata = \"1\"\n[ dependencies . data_inv ]\npath = \"../data_inv\"\n", "subtable")
    fallsBack("[dependencies]\ndata = \"1\"\n[dependencies.\"data_inv\"]\npath = \"../data_inv\"\n", "subtable")
    // a quoted header of another table is fine
    val target = migrated("Cargo.toml", "[dependencies]\ndata = \"1\"\n\n[target.'cfg(unix)'.dependencies]\nlibc = \"1\"\n", generatedToml)
    assert(target.contains("data = \"1\"\n# BEGIN MARKER GUMBO CARGO DEPENDENCIES\n"), target)
    fallsBack("[\"dependencies\"]\ndata = \"1\"\n", "quoted table name")
    fallsBack("dependencies . data_inv = \"1\"\n[dependencies]\ndata = \"1\"\n", "dotted key")
    fallsBack("[dependencies]\ndata = \"1\"\n\"data\\u005finv\" = \"1\"\n", "key migration doesn")
    // a header with spaces and a trailing comment is still the table
    val spaced = migrated("Cargo.toml", "[ dependencies ] # deps\ndata = \"1\"\n", generatedToml)
    assert(spaced == "[ dependencies ] # deps\ndata = \"1\"\n# BEGIN MARKER GUMBO CARGO DEPENDENCIES\ndata_inv = { path = \"../data_inv\" }\n# END MARKER GUMBO CARGO DEPENDENCIES\n", spaced)
  }

  // ---- through the writer ----

  def writeOver(f: Os.Path, existing: Option[Predef.String], content: Predef.String): Reporter = {
    f.up.mkdirAll()
    existing.foreach(e => f.writeOver(String(e)))
    val reporter = Reporter.create
    CodeGen.writeOutResources(ISZ(ResourceUtil.createResourceWithMarkersI(path = f.value, isDatatype = F,
      skipConsistencyChecks = T, content = st"${String(content)}", markers = markersOf(content), invertMarkers = F,
      overwrite = F)), reporter)
    reporter
  }

  "writer: migrates with a warning and fills the regions; a second run changes nothing" in {
    val f = scratch / "w1" / "tcp_tct_app.rs"
    (f.up / "tcp_tct_app.rs_fixme").removeAll()
    val r1 = writeOver(f, Some(fixture("tcp_tct_existing.rs")), fixture("tcp_tct_generated.rs"))
    assert(!r1.hasError, r1.errors.string)
    assert(r1.warnings.elements.exists(m => m.text.value.contains("Migrated") && m.text.value.contains("MARKER NOTIFY REQUIRES (line ")), r1.warnings.string)
    assert(!(f.up / "tcp_tct_app.rs_fixme").exists)
    val once = f.read.value
    assert(once.contains("data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(old(self).currentSetPoint)"), once)
    val r2 = writeOver(f, None(), fixture("tcp_tct_generated.rs"))
    assert(!r2.hasError && !r2.warnings.elements.exists(_.text.value.contains("Migrated")), s"${r2.errors}\n${r2.warnings}")
    assert(f.read.value == once)
  }

  "writer: a fallback writes the _fixme and says why; a hand-added key is an error without one" in {
    // a Verus file migration doesn't read: it declares the fn twice
    val f = scratch / "w2" / "a_app.rs"
    (f.up / "a_app.rs_fixme").removeAll()
    val existing = existingVerus(ensuresOnly, before = "    pub fn timeTriggered(&self) {}\n")
    val r = writeOver(f, Some(existing), generatedVerus)
    assert(r.errors.elements.exists(m => m.text.value.contains("Copy the markers") && m.text.value.contains("2 times")), r.errors.string)
    assert((f.up / "a_app.rs_fixme").exists)
    assert(f.read.value == existing)
    val c = scratch / "w2" / "Cargo.toml"
    val r2 = writeOver(c, Some("[dependencies]\ndata_inv = \"1\"\n"), generatedToml)
    assert(r2.errors.elements.exists(m => m.text.value.contains("declares `data_inv` by hand")), r2.errors.string)
    assert(!(c.up / "Cargo.toml_fixme").exists && c.read.value == "[dependencies]\ndata_inv = \"1\"\n")
  }

  // isolate-ethernet's ArduPilot and LowLevelEthernetDriver: a model with data invariants gives
  // their compute a D-Inv requires, but their files are plain Rust, which nothing verifies
  "writer: a plain-Rust file is left as it is, with a warning naming the clauses it goes without" in {
    val f = scratch / "w4" / "seL4_ArduPilot_ArduPilot_app.rs"
    (f.up / "seL4_ArduPilot_ArduPilot_app.rs_fixme").removeAll()
    val r = writeOver(f, Some(fixture("ardupilot_existing.rs")), fixture("ardupilot_generated.rs"))
    assert(!r.hasError, r.errors.string)
    assert(r.warnings.elements.exists(m => m.text.value.contains("is plain Rust") && m.text.value.contains("MARKER TIME TRIGGERED REQUIRES") &&
      m.text.value.contains("Port the component to a Verus")), r.warnings.string)
    assert(!(f.up / "seL4_ArduPilot_ArduPilot_app.rs_fixme").exists)
    assert(f.read.value == fixture("ardupilot_existing.rs"))
  }

  "plain Rust: a .rs file without verus!, #[verus_verify] or #[verus_spec] goes without Verus contract clauses only" in {
    val existing = fixture("ardupilot_existing.rs")
    val ids = MarkerMigration.plainRustSkippable("seL4_ArduPilot_ArduPilot_app.rs", existing, missingIn(existing, markersOf(fixture("ardupilot_generated.rs"))))
    assert(ids.nonEmpty && ids.get.elements.map(_.value).toList == List("MARKER TIME TRIGGERED REQUIRES"), ids.string)
    // any Verus code makes it a file to migrate (or to fix by hand)
    assert(!MarkerMigration.isPlainRust("verus! {\n  fn f() {}\n}\n"))
    assert(!MarkerMigration.isPlainRust("verus ! {\n  fn f() {}\n}\n"))
    assert(!MarkerMigration.isPlainRust("#[verus_verify]\nimpl S {}\n"))
    assert(!MarkerMigration.isPlainRust("#[verus_spec(requires true)]\nfn f() {}\n"))
    assert(!MarkerMigration.isPlainRust("#[verifier::verus_verify]\nimpl S {}\n"))
    // mentions in comments and strings don't count
    assert(MarkerMigration.isPlainRust("// verus! { }\n/* #[verus_spec] */\nfn f() { let _s = \"#[verus_verify]\"; }\n"))
    // a Verus file isn't skipped, nor is a region that isn't a contract clause
    assert(MarkerMigration.plainRustSkippable("a_app.rs", existingVerus(""), missingIn(existingVerus(""), markersOf(generatedVerus))).isEmpty)
    assert(MarkerMigration.plainRustSkippable("Cargo.toml", "[dependencies]\n", missingIn("[dependencies]\n", markersOf(generatedToml))).isEmpty)
  }

  "writer: a retired region (the model's last invariant went away) is an error, and the file is left alone" in {
    val f = scratch / "w3" / "x_app.rs"
    val existing = "verus! {\nfn notify()\n  requires\n    // BEGIN MARKER NOTIFY REQUIRES\n    p(),\n    // END MARKER NOTIFY REQUIRES\n{\n}\n// BEGIN MARKER STATE VARS\n// END MARKER STATE VARS\n}\n"
    val r = writeOver(f, Some(existing), "verus! {\nfn notify()\n{\n}\n// BEGIN MARKER STATE VARS\n// END MARKER STATE VARS\n}\n")
    assert(r.errors.elements.exists(m => m.text.value.contains("no longer generates") && m.text.value.contains("MARKER NOTIFY REQUIRES (lines 4-6)")), r.errors.string)
    assert(f.read.value == existing)
  }

  // ---- plan step 8a ----

  "Cargo.toml: an entry exactly as the region declares it moves into the region (plan step 8a)" in {
    // spacing aside, as an older codegen wrote a library crate's callee entries outside the region
    val existing = "[dependencies]\ndata = { path = \"../data\" }\ndata_inv = {path=\"../data_inv\"}\nmine = \"1\"\n"
    val after = migrated("Cargo.toml", existing, generatedToml)
    assert(after == "[dependencies]\ndata = { path = \"../data\" }\nmine = \"1\"\n# BEGIN MARKER GUMBO CARGO DEPENDENCIES\ndata_inv = { path = \"../data_inv\" }\n# END MARKER GUMBO CARGO DEPENDENCIES\n", after)
  }

  val libHeader: Predef.String =
    """#![cfg_attr(not(test), no_std)]
      |
      |use data::*;
      |use vstd::prelude::*;
      |
      |macro_rules! implies {
      |  ($lhs: expr, $rhs: expr) => {
      |    !$lhs || $rhs
      |  };
      |}
      |
      |// BEGIN MARKER GUMBO RUST MARKER
      |pub fn f(x: i32) -> bool { f__developer_gumbox(x) }
      |// END MARKER GUMBO RUST MARKER
      |
      |verus! {
      |
      |  // BEGIN MARKER GUMBO VERUS MARKER
      |  pub open spec fn f_spec(x: i32) -> bool { f__developer_verus(x) }
      |  pub open spec fn g_spec(x: i32) -> bool { x > 0 }
      |  // END MARKER GUMBO VERUS MARKER
      |""".stripMargin

  val devVerus: Predef.String =
    """
      |  /// Developer-supplied Verus realization of f.
      |  #[verifier::opaque]
      |  pub open spec fn f__developer_verus(x: i32) -> (res: bool)
      |  {
      |    g_spec(x) && x < 10
      |  }
      |""".stripMargin

  val devGumbox: Predef.String =
    """
      |  pub exec fn f__developer_gumbox(x: i32) -> (res: bool)
      |    ensures
      |      res == f__developer_verus(x),
      |  {
      |    x > 0 && x < 10
      |  }
      |""".stripMargin

  def libText(dev: Predef.String): Predef.String = s"$libHeader$dev\n}\n"

  val moveVerus: RelocateMove = RelocateMove(fnName = "f__developer_verus", dstPath = "/d/data_inv/f.developer_verus.rs",
    header = "// HEADER V", otherCrate = T)
  val moveGumbox: RelocateMove = RelocateMove(fnName = "f__developer_gumbox", dstPath = "/d/L/f.developer_gumbox.rs",
    header = "// HEADER G", otherCrate = F)

  def relocate(text: Predef.String, moves: Seq[RelocateMove], exists: Seq[Boolean] = Seq()): MarkerMigration.Relocation =
    MarkerMigration.relocate(source = String(text), moves = ISZ(moves: _*), libraries = ISZ(String("Other")),
      dstExists = ISZ((if (exists.isEmpty) moves.map(_ => false) else exists).map(b => B(b)): _*),
      dstShown = ISZ(moves.map(m => String(s"shown/${m.fnName}")): _*))

  "relocate: both developer functions move with their docs and attributes, each leaving a comment" in {
    val r = relocate(libText(devVerus + devGumbox), Seq(moveVerus, moveGumbox))
    assert(r.errors.isEmpty, r.errors.string)
    val src = r.sourceOpt.get.value
    assert(!src.contains("fn f__developer_verus") && !src.contains("fn f__developer_gumbox"), src)
    assert(!src.contains("#[verifier::opaque]") && !src.contains("/// Developer-supplied"), src)
    assert(src.contains("\n  // f__developer_verus moved to shown/f__developer_verus by HAMR codegen\n"), src)
    assert(src.contains("\n  // f__developer_gumbox moved to shown/f__developer_gumbox by HAMR codegen\n"), src)
    // the regions and everything else are untouched
    assert(src.startsWith(libHeader), src)
    val created = r.created.elements.map(c => (c._1.value, c._2.value)).toMap
    assert(created("/d/data_inv/f.developer_verus.rs") ==
      "// HEADER V\n\nverus! {\n\n  /// Developer-supplied Verus realization of f.\n  #[verifier::opaque]\n  pub open spec fn f__developer_verus(x: i32) -> (res: bool)\n  {\n    g_spec(x) && x < 10\n  }\n}\n",
      created("/d/data_inv/f.developer_verus.rs"))
    assert(created("/d/L/f.developer_gumbox.rs").contains("verus! {\n\n  pub exec fn f__developer_gumbox(x: i32) -> (res: bool)\n    ensures"),
      created("/d/L/f.developer_gumbox.rs"))
  }

  "relocate: nothing to move when the functions aren't there (only in a comment, or in a region)" in {
    val commented = libText("\n  /* pub open spec fn f__developer_verus(x: i32) -> bool { true } */\n")
    val r = relocate(commented, Seq(moveVerus))
    assert(r.errors.isEmpty && r.sourceOpt.isEmpty && r.created.isEmpty, r.string)
    val inRegion = libText("").replace("pub open spec fn g_spec", "pub open spec fn f__developer_verus")
    val r2 = relocate(inRegion, Seq(moveVerus))
    assert(r2.errors.isEmpty && r2.sourceOpt.isEmpty, r2.string)
  }

  "relocate: defined twice, defined in both places, outside verus!, or an unterminated comment is an error" in {
    val twice = relocate(libText(devVerus + devVerus), Seq(moveVerus))
    assert(twice.sourceOpt.isEmpty && twice.errors.string.value.contains("f__developer_verus is defined 2 times"), twice.errors.string)
    val both = relocate(libText(devVerus), Seq(moveVerus), Seq(true))
    assert(both.errors.string.value.contains("f__developer_verus is defined both here (line") &&
      both.errors.string.value.contains("and in shown/f__developer_verus; delete the one here"), both.errors.string)
    val outside = relocate(s"$libHeader\n}\n$devGumbox", Seq(moveGumbox))
    assert(outside.errors.string.value.contains("inside the file") && outside.errors.string.value.contains("verus! block"), outside.errors.string)
    val open = relocate(libText(devVerus) + "/* unterminated\n", Seq(moveVerus))
    assert(open.errors.string.value.contains("unterminated comment or string literal"), open.errors.string)
    val sharedLine = relocate(libText(devVerus.replace("  }\n", "  } pub open spec fn h() -> bool { true }\n")), Seq(moveVerus))
    assert(sharedLine.errors.string.value.contains("something follows its `}`"), sharedLine.errors.string)
  }

  "relocate: a function moving to another crate takes nothing of the file along (Codex plan review, P2)" in {
    // a helper of lib.rs, an import, a crate:: path, a glob use, and the file's macro
    val helper = libText(devVerus.replace("g_spec(x) && x < 10", "small(x)") +
      "\n  pub open spec fn small(x: i32) -> bool { x < 10 }\n")
    val rh = relocate(helper, Seq(moveVerus))
    assert(rh.sourceOpt.isEmpty && rh.errors.string.value.contains("f__developer_verus uses `small`, which this file defines or imports"), rh.errors.string)
    val imported = libText(devVerus.replace("g_spec(x) && x < 10", "lemma_ok(x)")).replace("use vstd::prelude::*;\n", "use vstd::prelude::*;\nuse other::lemma_ok;\n")
    val ri = relocate(imported, Seq(moveVerus))
    assert(ri.errors.string.value.contains("uses `lemma_ok`"), ri.errors.string)
    val cratePath = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "crate::g_spec(x)")), Seq(moveVerus))
    assert(cratePath.errors.string.value.contains("has a `crate::` path"), cratePath.errors.string)
    val glob = relocate(libText(devVerus).replace("use vstd::prelude::*;\n", "use vstd::prelude::*;\nuse other::*;\n"), Seq(moveVerus))
    assert(glob.errors.string.value.contains("has `use other::*;`"), glob.errors.string)
    val macroUse = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "implies!(x > 0, x < 10)")), Seq(moveVerus))
    assert(macroUse.errors.string.value.contains("uses `implies`"), macroUse.errors.string)
    // the same helper is fine for a move within the crate
    val gumboxHelper = libText(devGumbox.replace("x > 0 && x < 10", "small_exec(x)") + "\n  pub fn small_exec(x: i32) -> bool { x < 10 }\n")
    val rg = relocate(gumboxHelper, Seq(moveGumbox))
    assert(rg.errors.isEmpty && rg.sourceOpt.nonEmpty, rg.errors.string)
    // and the other developer functions moving along don't count
    val rb = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "h__developer_verus(x)") +
      "\n  pub open spec fn h__developer_verus(x: i32) -> bool { x < 10 }\n"),
      Seq(moveVerus, RelocateMove(fnName = "h__developer_verus", dstPath = "/d/data_inv/h.rs", header = "// H", otherCrate = T)))
    assert(rb.errors.isEmpty && rb.created.size == 2, rb.errors.string)
  }

  "relocate: an attribute or doc comment that would stay behind is an error (Codex implementation review, P1)" in {
    // the attribute belongs to the function across a blank line or a comment, and may span lines
    for ((above, why) <- Seq(
      ("\n  #[verifier::external_body]\n\n", "is separated from it by blank lines or comments"),
      ("\n  #[verifier::external_body]\n  // note\n", "is separated from it by blank lines or comments"),
      ("\n  /// the doc\n\n", "is separated from it by blank lines or comments"),
      ("\n  #[verifier::rlimit(\n    20)]\n", "an attribute spanning lines"))) {
      val r = relocate(libText(above + devGumbox.substring(1)), Seq(moveGumbox))
      assert(r.sourceOpt.isEmpty && r.created.isEmpty && r.errors.string.value.contains(why), s"$above: ${r.errors}")
    }
  }

  "relocate: an aliased import, an absolute path or a library crate's path is an error (Codex implementation review, P2)" in {
    val alias = relocate(libText(devVerus.replace("(x: i32) -> (res: bool)", "(x: Alias) -> (res: bool)"))
      .replace("use vstd::prelude::*;\n", "use vstd::prelude::*;\nuse data::Pkg::T as Alias;\n"), Seq(moveVerus))
    assert(alias.errors.string.value.contains("uses `Alias`"), alias.errors.string)
    val absolute = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "::Other::g_spec(x)")), Seq(moveVerus))
    assert(absolute.errors.string.value.contains("names the crate `::Other`"), absolute.errors.string)
    val libPath = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "Other::g_spec(x)")), Seq(moveVerus))
    assert(libPath.errors.string.value.contains("calls `Other::g_spec` through the library crate") &&
      libPath.errors.string.value.contains("crate::libraries::Other::g_spec"), libPath.errors.string)
    // a path to a crate data_inv depends on, and a type of a package named like a library, are fine
    val fine = relocate(libText(devVerus.replace("g_spec(x) && x < 10", "::vstd::prelude::true_spec(x) && Other::Kind::A == Other::Kind::A")), Seq(moveVerus))
    assert(fine.errors.isEmpty, fine.errors.string)
  }

  "Cargo.toml: an entry that differs only inside its quotes is not the region's (Codex implementation review, P2)" in {
    val r = migrate("Cargo.toml", "[dependencies]\ndata_inv = { path = \"../data _inv\" }\n", generatedToml)
    assert(r.fatal && r.reasons.string.value.contains("line 2 declares `data_inv` by hand"), r.reasons.string)
  }
}
