package org.sireum.hamr.codegen.test.microkit

// Regression tests for the generated data-invariant predicates: the data_inv crate
// (GumboRustDataInv; plan step 1 of hamr/codegen/doc/GumboVerusInvariants-design.md).
//
// models/DataInvariants/sysml has no GUMBO library, a struct with an invariant (Temp), an array
// of it (Temps, also used directly as a port), and a struct holding that array with an invariant
// of its own (Reading).  models/DataInvariants/sysml-libcall has an invariant that calls a GUMBO
// library function, which codegen rejects until the library specs move into data_inv (step 8).
// sysml-names and sysml-clash cover names (Codex's review of step 1): an enum path of a package
// that also holds a GUMBO library, a nested field named `size`, colliding predicate names, and a
// GUMBO library named data_inv.
//
// The tests check the generated Verus text (whitespace-normalized), verify the crate with Verus
// when cargo-verus is on the PATH (cancelled otherwise), together with a small proof that
// callers can use an element's clauses through the array composition, and build it with plain
// cargo.
//
// The models' AIR (<dir>/.slang/Top_impl_Instance.json) is checked in; to regenerate it, run
// `sireum hamr sysml codegen --platform Microkit` on the model with the AADL/HAMR SysML libraries
// (hamr/sysml/frontend/jvm/src/test/resources/models/sysmlv2-models/sysml-aadl-libraries) on the
// sourcepath, `--system-name DataInvariants::Top_impl` (DataInvariantsLibCall::Top_impl) and
// `--air-output`, then rewrite the absolute file:/// source URIs to `/sysml/DataInvariants.sysml`
// (`/sysml-libcall/DataInvariantsLibCall.sysml`) and `/sysml-aadl-libraries/...`.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.microkit.plugins.MicrokitPlugins
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.hamr.ir.Aadl
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class DataInvariantTests extends TestSuite with TestScratch {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "DataInvariants"
  val sysmlDir: Os.Path = modelDir / "sysml"
  val libCallDir: Os.Path = modelDir / "sysml-libcall"
  val namesDir: Os.Path = modelDir / "sysml-names"
  val clashDir: Os.Path = modelDir / "sysml-clash"
  val scratch: Os.Path = scratchBase / "hamr-data-invariant-test"

  def loadModel(dir: Os.Path, packageName: String): Aadl =
    TestUtil.getModel(Some(dir / ".slang" / "Top_impl_Instance.json"), None(), dir, ISZ(), packageName, F)

  def runCodegen(dir: Os.Path, packageName: String, out: Os.Path): Reporter = {
    out.removeAll()
    val opts = MicrokitTests.baseOptions(
      workspaceRootDir = Some(dir.canon.value),
      packageName = Some(packageName),
      outputDir = Some(out.canon.value),
      slangOutputDir = Some((out / "slang").value),
      slangOutputCDir = Some((out / "c").value),
      sel4OutputDir = Some((out / "microkit").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT,
      CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(loadModel(dir, packageName), T, opts,
      ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins,
      store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    return reporter
  }

  // Generated once and shared by the tests.
  lazy val generated: Os.Path = {
    val out = scratch / "generated"
    val r = runCodegen(sysmlDir, "di", out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml reported errors")
    assert(!r.warnings.elements.exists(m => m.text.value.contains("Need to handle datatype invariants")),
      "the old TODO warning for datatype invariants is still reported")
    out / "microkit"
  }

  lazy val dataInv: Os.Path = generated / "crates" / "data_inv"

  // The predicates, with runs of whitespace collapsed so that the checks do not depend on how
  // the renderer breaks lines.
  lazy val predicates: Predef.String = {
    val f = dataInv / "src" / "DataInvariants.rs"
    assert(f.exists, s"$f was not generated")
    f.read.value.replaceAll("\\s+", " ")
  }

  "data_inv is generated without a GUMBO library, with its build files" in {
    for (f <- ISZ("Cargo.toml", "Makefile", "rust-toolchain.toml", "src/lib.rs", "src/DataInvariants.rs")) {
      assert((dataInv / f).exists, s"data_inv/$f was not generated")
    }
    val crates: scala.collection.immutable.Set[Predef.String] =
      (generated / "crates").list.elements.map(_.name.value).toSet
    assert(crates == scala.collection.immutable.Set("data", "data_inv", "producer_producer", "consumer_consumer"),
      s"unexpected crates: $crates")
    assert((generated / "system.mk").read.value.contains("make -C ${CRATES_DIR}/data_inv verus"),
      "the system verus target does not verify data_inv")
    assert((dataInv / "Cargo.toml").read.value.contains("""data = { path="../data" }"""),
      "data_inv does not depend on data")
  }

  "one predicate per invariant clause, on the predicate's parameter" in {
    assert(predicates.contains("pub open spec fn Temp_Bounds_spec(value: data::DataInvariants::Temp) -> bool {"),
      "no clause predicate for Temp's Bounds")
    assert(predicates.contains("value.degrees"), "Temp's field is not read through the parameter")
    assert(predicates.contains("pub open spec fn Reading_CountInRange_spec(value: data::DataInvariants::Reading) -> bool {"),
      "no clause predicate for Reading's CountInRange")
  }

  "an array's D-Inv quantifies its elements, triggering on the element" in {
    assert(predicates.contains(
      "pub open spec fn D_Inv_Temps_spec(value: data::DataInvariants::Temps) -> bool { " +
        "forall|i: int| 0 <= i < 3 ==> crate::DataInvariants::D_Inv_Temp_spec(#[trigger] value[i]) }"),
      "D_Inv_Temps_spec is not the element quantifier")
  }

  "a struct's D-Inv conjoins its own clauses and its fields' D-Invs" in {
    assert(predicates.contains(
      "pub open spec fn D_Inv_Reading_spec(value: data::DataInvariants::Reading) -> bool { " +
        "crate::DataInvariants::Reading_CountInRange_spec(value) && " +
        "crate::DataInvariants::D_Inv_Temps_spec(value.temps) }"),
      "D_Inv_Reading_spec is not its clause and its field's D-Inv")
    assert(predicates.contains(
      "pub open spec fn D_Inv_Guard_Reading_spec(value: Option<data::DataInvariants::Reading>) -> bool { " +
        "value.is_none() || D_Inv_Reading_spec(value.unwrap()) }"),
      "no Option guard for Reading")
  }

  "Verus: data_inv verifies, and callers can use an element's clauses and the guard" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    // a copy of the crates, with a proof module added to data_inv
    val crates = scratch / "verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (generated / "crates").copyOverTo(crates)
    val lib = crates / "data_inv" / "src" / "lib.rs"
    lib.writeOver(String(lib.read.value +
      """
        |mod probe {
        |  use vstd::prelude::*;
        |  use crate::DataInvariants::*;
        |
        |  verus! {
        |    proof fn element_clause(r: data::DataInvariants::Reading, i: int)
        |      requires D_Inv_Reading_spec(r), 0 <= i < 3,
        |      ensures Temp_Bounds_spec(r.temps[i]), r.temps[i].degrees <= 134, r.count <= 3,
        |    {}
        |
        |    proof fn guard(v: Option<data::DataInvariants::Reading>)
        |      requires D_Inv_Guard_Reading_spec(v), v.is_some(),
        |      ensures v.unwrap().count >= 0,
        |    {}
        |  }
        |}
        |""".stripMargin))
    val verus = proc"make verus".at(crates / "data_inv").run()
    (crates / "data_inv" / "target").removeAll()
    assert(verus.ok, s"make verus failed:\n${verus.out}\n${verus.err}")
  }

  // plain cargo, which erases the spec functions; separate from Verus so it runs without
  // cargo-verus too (Codex step 1 review)
  "Cargo: data_inv builds without Verus" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "check" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (generated / "crates").copyOverTo(crates)
    val check = proc"make check".at(crates / "data_inv").run()
    (crates / "data_inv" / "target").removeAll()
    assert(check.ok, s"make check failed:\n${check.out}\n${check.err}")
  }

  "an invariant that calls a GUMBO library function is a positioned codegen error" in {
    val r = runCodegen(libCallDir, "dil", scratch / "libcall")
    val errs = r.errors.elements.filter(m => m.text.value.contains("calls GUMBO library function"))
    assert(errs.size == 1, s"expected one library-call error, got: ${r.errors}")
    val e = errs(0)
    assert(e.text.value.contains("Data invariant NonNegative of DataInvariantsLibCall::Level"), e.text.value)
    assert(e.text.value.contains("LevelLib::nonNegative"), e.text.value)
    assert(e.posOpt.nonEmpty, "the error has no position")
  }

  // models/DataInvariants/sysml-names (Codex step 1 review): an enum path of a package that also
  // holds a GUMBO library is not a library call, and a nested field named `size` is a field
  lazy val namesGenerated: Os.Path = {
    val out = scratch / "names"
    val r = runCodegen(namesDir, "din", out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-names reported errors")
    out / "microkit"
  }

  "an enum path of a package holding a GUMBO library is not a library call" in {
    val text = (namesGenerated / "crates" / "data_inv" / "src" / "Shared.rs").read.value.replaceAll("\\s+", " ")
    assert(text.contains("pub open spec fn Item_IsGood_spec(value: data::Shared::Item) -> bool {"), text)
    assert(text.contains("Shared::Kind::Good"), text)
  }

  "a nested field named like a collection method is a field" in {
    val text = (namesGenerated / "crates" / "data_inv" / "src" / "Shared.rs").read.value.replaceAll("\\s+", " ")
    assert(text.contains("value.child.size"), text)
    assert(!text.contains("value.child.len()"), text)
  }

  "Verus: the names model's data_inv verifies" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crate = namesGenerated / "crates" / "data_inv"
    val verus = proc"make verus".at(crate).run()
    (crate / "target").removeAll()
    assert(verus.ok, s"make verus failed:\n${verus.out}\n${verus.err}")
  }

  // models/DataInvariants/sysml-clash (Codex step 1 review)
  "colliding predicate names and a library named data_inv are positioned codegen errors" in {
    val r = runCodegen(clashDir, "dic", scratch / "clash")
    val collision = r.errors.elements.filter(m => m.text.value.contains("D_Inv_Guard_T_spec is generated both for"))
    assert(collision.size == 1, s"expected one name-collision error, got: ${r.errors}")
    assert(collision(0).posOpt.nonEmpty, "the collision error has no position")
    val reserved = r.errors.elements.filter(m => m.text.value.contains("A GUMBO library named data_inv collides"))
    assert(reserved.size == 1, s"expected one reserved-name error, got: ${r.errors}")
    assert(reserved(0).posOpt.nonEmpty, "the reserved-name error has no position")
  }
}
