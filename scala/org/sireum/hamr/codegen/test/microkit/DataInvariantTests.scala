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
// GUMBO library named data_inv.  sysml-witness and sysml-witness-infeasible cover the witness
// defaults (plan step 2): one type per derivation rule, a candidate in its editable file, and an
// invariant no value satisfies.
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
import org.sireum.hamr.codegen.microkit.plugins.gumbo.VerusVCSerializer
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

  def runCodegen(dir: Os.Path, packageName: String, out: Os.Path, clean: Boolean = true,
                 plugins: ISZ[org.sireum.hamr.codegen.common.plugin.Plugin] =
                   ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins): Reporter = {
    if (clean) {
      out.removeAll()
    }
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
      plugins,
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
    // data: the record Defaults' and the array's Temps_default()'s `ensures` (plan step 2)
    val dataVerus = proc"make verus".at(crates / "data").run()
    (crates / "data" / "target").removeAll()
    assert(dataVerus.ok, s"make verus in data failed:\n${dataVerus.out}\n${dataVerus.err}")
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

  // ---- witness defaults (plan step 2) ----

  def squash(p: Os.Path): Predef.String = p.read.value.replaceAll("\\s+", " ")

  // `make <target>` in a crate; its target/ is removed afterwards
  def make(crate: Os.Path, target: Predef.String): (Boolean, Predef.String) = {
    val r = Os.proc(ISZ[String]("make", String(target))).at(crate).run()
    (crate / "target").removeAll()
    (r.ok, s"${r.out}\n${r.err}")
  }

  "the existing model: witness constants, Defaults that return them, and their lemmas" in {
    val data = generated / "crates" / "data" / "src" / "DataInvariants"
    val temp = squash(data / "Temp.rs")
    assert(temp.contains("pub const Temp_WITNESS: Temp = DataInvariants::Temp { degrees: 0 };"), temp)
    assert(temp.contains("fn default() -> (r: Self) ensures r == Temp_WITNESS, { Temp_WITNESS }"), temp)
    val temps = squash(data / "Temps.rs")
    assert(temps.contains("pub const Temps_WITNESS: Temps = [DataInvariants::Temp_WITNESS, DataInvariants::Temp_WITNESS, DataInvariants::Temp_WITNESS];"), temps)
    assert(temps.contains("pub fn Temps_default() -> (r: Temps) ensures r == Temps_WITNESS, { Temps_WITNESS }"), temps)
    val reading = squash(data / "Reading.rs")
    assert(reading.contains("pub const Reading_WITNESS: Reading = DataInvariants::Reading { temps: DataInvariants::Temps_WITNESS, count: 0 };"), reading)
    assert(predicates.contains("pub proof fn lemma_Reading_witness_inv() ensures D_Inv_Reading_spec(data::DataInvariants::Reading_WITNESS), { crate::DataInvariants::lemma_Temps_witness_inv(); }"),
      "lemma_Reading_witness_inv does not call the lemma of the witness it uses")
    // the system target verifies data (the Defaults' ensures) before data_inv
    val mk = (generated / "system.mk").read.value
    val iData = mk.indexOf("make -C ${CRATES_DIR}/data verus")
    assert(iData >= 0 && iData < mk.indexOf("make -C ${CRATES_DIR}/data_inv verus"), "system.mk does not verify data, then data_inv")
    assert((generated / "crates" / "data" / "Makefile").exists, "data has no Makefile")
    // the component ghost initializers use the constants
    val api = squash(generated / "crates" / "producer_producer" / "src" / "bridge" / "producer_producer_api.rs")
    assert(api.contains("reading: DataInvariants::Reading_WITNESS"), "the ghost initializer does not use Reading's witness")
  }

  // models/DataInvariants/sysml-witness: one type per derivation rule (see Witness.sysml)
  lazy val witnessRun: (Reporter, Os.Path) = {
    val out = scratch / "witness"
    val r = runCodegen(dir = modelDir / "sysml-witness", packageName = "diw", out = out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-witness reported errors")
    (r, out / "microkit")
  }

  lazy val witnessData: Os.Path = witnessRun._2 / "crates" / "data" / "src" / "Witness"

  "derived witnesses: bounds, bool and enum equalities, coupled disjunctions" in {
    assert(squash(witnessData / "Neg.rs").contains("pub const Neg_WITNESS: Neg = Witness::Neg { m: -3 };"))
    assert(squash(witnessData / "Child.rs").contains("pub const Child_WITNESS: Child = Witness::Child { n: 5, k: 2 };"))
    val flags = squash(witnessData / "Flags.rs")
    for (f <- Seq("armed: true", "ready: false", "mode: Witness::Mode::Run")) {
      assert(flags.contains(f), s"Flags_WITNESS lacks $f: $flags")
    }
    assert(squash(witnessData / "Coupled.rs").contains("pub const Coupled_WITNESS: Coupled = Witness::Coupled { x: 1, y: 1 };"))
  }

  "a parent clause on a nested path solves the child with the child's own clauses" in {
    val parent = squash(witnessData / "Parent.rs")
    // child.n <= 7 with Child's 5 <= n <= 9: 5, not 0; k keeps Child's k >= 2; other is untouched
    assert(parent.contains("pub const Parent_WITNESS: Parent = Witness::Parent { child: Witness::Child { n: 5, k: 2 }, other: Witness::Child_WITNESS };"), parent)
    val lemmas = squash(witnessRun._2 / "crates" / "data_inv" / "src" / "Witness.rs")
    assert(lemmas.contains("pub proof fn lemma_Parent_witness_inv() ensures D_Inv_Parent_spec(data::Witness::Parent_WITNESS), { crate::Witness::lemma_Child_witness_inv(); }"), lemmas)
  }

  "an unrecognized clause gives a candidate in an editable file, with a proof hint and a warning" in {
    val all = witnessRun._1.warnings.elements.filter(m => m.text.value.contains("The witness default of"))
    val names = all.map(m => m.text.value.split(" ")(4)).toSet
    assert(names == scala.collection.immutable.Set("Witness::Range", "Witness::Partial"),
      s"expected candidate warnings for Range and Partial only: $all")
    val warns = all.filter(m => m.text.value.contains("Witness::Range"))
    assert(warns.size == 1 && warns(0).text.value.contains("invariant Ordered"),
      s"expected one candidate warning for Range's Ordered: $warns")
    assert(warns(0).posOpt.nonEmpty, "the candidate warning has no position")
    assert(!squash(witnessData / "Range.rs").contains("pub const Range_WITNESS"), "Range.rs defines the candidate constant")
    assert(squash(witnessData / "Range.witness.rs").contains("pub const Range_WITNESS: Range = Witness::Range { lo: 0, hi: 1 };"))
    assert((witnessData / "mod.rs").read.value.contains("""include!("Range.witness.rs");"""), "mod.rs does not include Range.witness.rs")
    val dataInvSrc = witnessRun._2 / "crates" / "data_inv" / "src"
    assert((dataInvSrc / "Witness" / "Range.witness_hint.rs").exists, "no proof-hint file for Range")
    val lemmas = squash(dataInvSrc / "Witness.rs")
    assert(lemmas.contains("""include!("Witness/Range.witness_hint.rs");"""), "Witness.rs does not include the hint")
    assert(lemmas.contains("pub proof fn lemma_Range_witness_inv() ensures D_Inv_Range_spec(data::Witness::Range_WITNESS), { lemma_Range_witness_hint(); }"), lemmas)
  }

  "relations between fields are met; a clause recognized in part still constrains the candidate" in {
    // (lo >= 50) & (hi <= 110) & (lo <= hi), temp-control's SetPoint shape: solved, hi moved up to lo
    assert(squash(witnessData / "Band.rs").contains("pub const Band_WITNESS: Band = Witness::Band { lo: 50, hi: 50 };"))
    assert(!(witnessData / "Band.witness.rs").exists, "Band got a candidate file")
    // (lo >= 50) & (hi <= 110) & (lo - hi >= 0): the bounds apply although the arithmetic isn't recognized
    assert(squash(witnessData / "Partial.witness.rs").contains("pub const Partial_WITNESS: Partial = Witness::Partial { lo: 50, hi: 0 };"))
    // (a <= b) | (a == 7): a == 7 alone satisfies the clause, so the witness is solved
    assert(squash(witnessData / "Pick.rs").contains("pub const Pick_WITNESS: Pick = Witness::Pick { a: 7, b: 0 };"))
    assert(!(witnessData / "Pick.witness.rs").exists, "Pick got a candidate file")
    // no clauses of its own: the fields' witnesses
    assert(squash(witnessData / "Extra.rs").contains("pub const Extra_WITNESS: Extra = Witness::Extra { band: Witness::Band_WITNESS, pick: Witness::Pick_WITNESS, partial: Witness::Partial_WITNESS, top3: Witness::Top3_WITNESS, wide: Witness::Wide_WITNESS };"))
  }

  // Codex step 2 implementation review
  "a clause two levels down brings in the grandchild's clauses; relation values stay out of array elements" in {
    // mid.grand.n <= 7 with Grand's 5 <= n <= 9: 5, not 0
    assert(squash(witnessData / "Top3.rs").contains("pub const Top3_WITNESS: Top3 = Witness::Top3 { mid: Witness::Mid { grand: Witness::Grand { n: 5 } } };"))
    // Wide's n = m = 300 must not reach Small's i8 n
    assert(squash(witnessData / "Wide.rs").contains("pub const Wide_WITNESS: Wide = Witness::Wide { n: 300, m: 300, items: [Witness::Small { n: 0 }] };"))
  }

  "the editable witness and hint files survive regeneration" in {
    val out = scratch / "witness-regen"
    runCodegen(dir = modelDir / "sysml-witness", packageName = "diw", out = out)
    val w = out / "microkit" / "crates" / "data" / "src" / "Witness" / "Range.witness.rs"
    val h = out / "microkit" / "crates" / "data_inv" / "src" / "Witness" / "Range.witness_hint.rs"
    w.writeOver(String(w.read.value.replace("lo: 0, hi: 1", "lo: 1, hi: 2")))
    h.writeOver(String(h.read.value + "// edited\n"))
    val r = runCodegen(dir = modelDir / "sysml-witness", packageName = "diw", out = out, clean = false)
    assert(!r.hasError, s"regeneration failed: ${r.errors}")
    assert(w.read.value.contains("lo: 1, hi: 2"), "regeneration overwrote the edited witness")
    assert(h.read.value.contains("// edited"), "regeneration overwrote the edited hint")
  }

  "Verus: the witness model's data and data_inv verify; a bad witness or Default does not" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratch / "witness-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (witnessRun._2 / "crates").copyOverTo(crates)
    val (dataOk, dataOut) = make(crates / "data", "verus")
    assert(dataOk, s"make verus in data failed:\n$dataOut")
    val (invOk, invOut) = make(crates / "data_inv", "verus")
    assert(invOk, s"make verus in data_inv failed:\n$invOut")

    // a bad edited candidate: lemma_Range_witness_inv fails
    val w = crates / "data" / "src" / "Witness" / "Range.witness.rs"
    w.writeOver(String(w.read.value.replace("lo: 0, hi: 1", "lo: 5, hi: 1")))
    val (badOk, badOut) = make(crates / "data_inv", "verus")
    assert(!badOk && badOut.contains("lemma_Range_witness_inv"), s"a bad witness verified:\n$badOut")

    // a Default whose body is not the witness: data fails
    val neg = crates / "data" / "src" / "Witness" / "Neg.rs"
    val text = neg.read.value
    // the line holding only the body's expression
    val edited = text.replaceAll("(?m)^(\\s*)Neg_WITNESS\\s*$", "$1Witness::Neg { m: 0 }")
    assert(edited != text, s"unexpected Default body:\n$text")
    neg.writeOver(String(edited))
    val (badDefOk, badDefOut) = make(crates / "data", "verus")
    assert(!badDefOk, s"a bad Default verified:\n$badDefOut")
    crates.up.removeAll()
  }

  "a recognized invariant that no value satisfies is a positioned codegen error" in {
    val r = runCodegen(dir = modelDir / "sysml-witness-infeasible", packageName = "dii", out = scratch / "infeasible")
    val errs = r.errors.elements.filter(m => m.text.value.contains("No value of Infeasible::Empty satisfies"))
    assert(errs.size == 1, s"expected one infeasibility error, got: ${r.errors}")
    assert(errs(0).posOpt.nonEmpty, "the infeasibility error has no position")
  }

  "without the GUMBO Rust plugin there are no witnesses (and no data_inv to prove them)" in {
    val out = scratch / "no-gumbo-rust"
    val r = runCodegen(dir = sysmlDir, packageName = "di", out = out,
      plugins = (ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins).filter(p => p.name.value != "DefaultGumboRustPlugin"))
    assert(!r.hasError, s"codegen without the GUMBO Rust plugin failed: ${r.errors}")
    val crates = out / "microkit" / "crates"
    assert(!(crates / "data_inv").exists, "data_inv was generated without the GUMBO Rust plugin")
    assert(!(crates / "data" / "Makefile").exists, "data got a Makefile without witnesses")
    assert(!(crates / "data" / "src" / "DataInvariants" / "Temp.rs").read.value.contains("WITNESS"), "a witness without its proof")
  }

  "the system-proof Makefile's targets verify the witnesses first, only when there are any" in {
    val withW = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("p1"), ISZ[String]("vc_init"))), ISZ(),
      ISZ[String]("data", "data_inv")).render.value
    assert(withW.contains("all: verify-witnesses"), withW)
    assert(withW.contains("p1: verify-witnesses"), withW)
    // a property named witnesses keeps its own recipe (Codex step 2 implementation review)
    val named = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("witnesses"), ISZ[String]("vc_init"))), ISZ(),
      ISZ[String]("data", "data_inv")).render.value
    assert(named.contains("witnesses: verify-witnesses") && named.contains("--verify-module witnesses::vc_init"), named)
    assert("(?m)^witnesses:".r.findAllIn(named).size == 1, named)
    assert(withW.contains("$(MAKE) -C ../data verus") && withW.contains("$(MAKE) -C ../data_inv verus"), withW)
    val without = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("p1"), ISZ[String]("vc_init"))), ISZ(),
      ISZ[String]()).render.value
    assert(!without.contains("verify-witnesses"), without)
  }

  // TestSchedulerPlugin ~3655, ~3727, ContractObserverPlugin ~294: a never-written data port reads
  // as zeros in the thread, so the harness mirrors zeros, which a witness type's Default isn't.
  // Not covered end to end: no system-testing model with contract observers has a data invariant.
  "a harness reads a never-written port of a witness type as zeros, others as Default" in {
    val info = org.sireum.hamr.codegen.microkit.plugins.gumbo.ContractObserverInfo(
      witnessRustTypes = ISZ[String]("Witness::Neg"), threads = ISZ(), hasComponentLayer = F,
      compositionIds = ISZ(), compositionProperties = ISZ(), getters = ISZ(), eventGetters = ISZ(),
      pureEventGetters = ISZ(), receivedGetters = ISZ())
    assert(info.zeroValueOf(String("Witness::Neg")) == String("unsafe { core::mem::zeroed() }"))
    assert(info.zeroValueOf(String("Witness::Mode")) == String("Default::default()"))
  }
}
