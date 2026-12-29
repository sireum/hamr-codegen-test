package org.sireum.hamr.codegen.test.microkit

// Regression tests for the generated data-invariant predicates: the data_inv crate
// (GumboRustDataInv; plan step 1 of hamr/codegen/doc/GumboVerusInvariants-design.md).
//
// models/DataInvariants/sysml has no GUMBO library, a struct with an invariant (Temp), an array
// of it (Temps, also used directly as a port), and a struct holding that array with an invariant
// of its own (Reading).  models/DataInvariants/sysml-libcall has invariants that call GUMBO library
// functions (data_inv takes them since plan step 8a, data_inv_exec's checkers inline them since 8c),
// and sysml-libcall-bad calls that a checker can't inline.  sysml-floats covers the float lint and
// sysml-firewall firewall-simple's enum-only invariant, sysml-indexed indexed invariants,
// sysml-indexed-bad indexed invariants a checker can't take, and sysml-array-inv an invariant on an
// array type (plan step 9).  sysml-stubs covers the generated initialize stubs' puts (O3, revised
// 2026-12-24) and, with its C components and GUMBO contract under domain scheduling, the reports'
// shared resolution of the AIR's source paths.
// sysml-names and sysml-clash cover names (Codex's review of step 1): an enum path of a package
// that also holds a GUMBO library, a nested field named `size`, colliding predicate names, and a
// GUMBO library named data_inv.  sysml-witness and sysml-witness-infeasible cover the witness
// defaults (plan step 2): one type per derivation rule, a candidate in its editable file, and an
// invariant no value satisfies.  sysml-contracts covers the D-Inv clauses of the component
// contracts (plan step 3): a GUMBO component, one without a subclause and an R2U2-monitored one,
// with data and event data ports and state variables of D-Inv types.  sysml-sysvc covers the
// data invariants in the system VCs (plan step 6): a GUMBO composition of a C sender, a Rust
// producer and a Rust consumer with an environment input and a state variable.  sysml-widen and
// sysml-widen-inv cover width conversions after an index (e.g. `a#(0).toS16`), in thread contracts and
// a library function, and in data invariants (JVM; for Microkit, positioned checker errors).
//
// The tests check the generated Verus text (whitespace-normalized), verify the crate with Verus
// when cargo-verus is on the PATH (cancelled otherwise), together with a small proof that
// callers can use an element's clauses through the array composition, and build it with plain
// cargo.
//
// The models' AIR (<dir>/.slang/Top_impl_Instance.json) is checked in; to regenerate it, run
// `sireum hamr sysml codegen --platform Microkit` on the model with the AADL/HAMR SysML libraries
// (hamr/sysml/frontend/jvm/src/test/resources/models/sysmlv2-models/sysml-aadl-libraries) on the
// sourcepath, `--system-name <Package>::Top_impl` (e.g. DataInvariants::Top_impl) and
// `--air-output`, then rewrite the absolute file:/// source URIs to `/<dir>/<file>.sysml` (e.g.
// `/sysml/DataInvariants.sysml`) and `/sysml-aadl-libraries/...`, so that no local path is
// checked in.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.microkit.plugins.MicrokitPlugins
import org.sireum.hamr.codegen.microkit.plugins.gumbo.VerusVCSerializer
import org.sireum.hamr.codegen.microkit.plugins.reporting.ReportUtil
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

  // userLand: UserLand scheduling, which a model with a GUMBO composition needs for its system proof;
  // editModel: a change to the loaded model, for what the SysML frontend can't express;
  // runtimeMonitoring: the monitors and the observers crate they share
  def runCodegen(dir: Os.Path, packageName: String, out: Os.Path, clean: Boolean = true,
                 plugins: ISZ[org.sireum.hamr.codegen.common.plugin.Plugin] =
                   ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins,
                 userLand: Boolean = false, editModel: Aadl => Aadl = m => m,
                 runtimeMonitoring: Boolean = false): Reporter = {
    if (clean) {
      out.removeAll()
    }
    val opts0 = MicrokitTests.baseOptions(
      workspaceRootDir = Some(dir.canon.value),
      packageName = Some(packageName),
      outputDir = Some(out.canon.value),
      slangOutputDir = Some((out / "slang").value),
      slangOutputCDir = Some((out / "c").value),
      sel4OutputDir = Some((out / "microkit").value))
    val opts1 = if (userLand) opts0(scheduling = HamrCli.CodegenScheduling.UserLand) else opts0
    val opts = if (runtimeMonitoring) opts1(runtimeMonitoring = T) else opts1
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT,
      CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(editModel(loadModel(dir, packageName)), T, opts,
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
    assert(crates == scala.collection.immutable.Set("data", "data_inv", "data_inv_exec", "producer_producer", "consumer_consumer"),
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

  // plan steps 8a and 8c: data_inv takes invariants that call GUMBO library functions (the
  // library's specs live in data_inv), and their checkers inline the functions' bodies
  lazy val libCallRun: (Reporter, Os.Path) = {
    val out = scratch / "libcall"
    val r = runCodegen(libCallDir, "dil", out)
    r.printMessages()
    (r, out / "microkit" / "crates")
  }

  "an invariant that calls a GUMBO library function: data_inv's predicate calls its library module" in {
    val (r, crates) = libCallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val pred = squash(crates / "data_inv" / "src" / "DataInvariantsLibCall.rs")
    assert(pred.contains("crate::libraries::LevelLib::nonNegative_spec(value.amount)"), pred)
    assert(squash(crates / "data_inv" / "src" / "libraries" / "LevelLib.rs").contains("pub open spec fn nonNegative_spec(x: i32) -> bool"))
  }

  "a checker inlines a library function's body, transitively, under the invariant's guards (plan step 8c)" in {
    val (r, crates) = libCallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val chk = squash(crates / "data_inv_exec" / "src" / "DataInvariantsLibCall.rs")
    // nonNegative calls atLeast(x, 0): both inlined, the parameters bound to the arguments
    assert(chk.contains("ensures r == data_inv::DataInvariantsLibCall::Level_NonNegative_spec(value), { ((value.amount as i128) >= 0i128) }"), chk)
    // the library function's own guard, and the invariant's, keep the divisor nonzero
    assert(chk.contains("ensures r == data_inv::DataInvariantsLibCall::Level_PerOk_spec(value), { (((value.count as i128) == 0i128) || ((100i128 / (value.count as i128)) <= 100i128)) }"), chk)
    assert(chk.contains("ensures r == data_inv::DataInvariantsLibCall::Level_PerGuarded_spec(value), { (((value.count as i128) == 0i128) || ((100i128 / (value.count as i128)) <= 100i128)) }"), chk)
    // an argument that computes is evaluated once into a local, so the bound proof of its product
    // stays exec code (implementation review); the inlined body's product is over the local
    assert(chk.contains("({ let arg__0: i128 = ({ proof { assert("), chk)
    assert(chk.contains("(arg__0 * arg__0)"), chk)
    // D_Inv_Failure names a library-calling clause like any other
    assert(chk.contains("if !crate::DataInvariantsLibCall::Level_PerGuarded(value) { return Some(crate::DInvFailure { clause: \"DataInvariantsLibCall::Level::PerGuarded\""), chk)
  }

  "the developer's checker realization is preserved when codegen is rerun" in {
    val out = scratch / "libcall-preserve"
    val r = runCodegen(libCallDir, "dil", out)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val stub = out / "microkit" / "crates" / "data_inv_exec" / "src" / "libraries" / "LevelLib" / "acceptable.developer_checker.rs"
    val edited = stub.read.value.replace("    true\n", "    x >= 0i32\n")
    assert(edited != stub.read.value, "the stub's default body was not found")
    stub.writeOver(String(edited))
    val r2 = runCodegen(libCallDir, "dil", out, clean = false)
    assert(!r2.hasError, s"codegen reported errors: ${r2.errors}")
    assert(stub.read.value == edited, "rerunning codegen overwrote the developer's checker realization")
  }

  "a checker calls the developer's checker realization of a library spec method (plan step 8c)" in {
    val (r, crates) = libCallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val chk = squash(crates / "data_inv_exec" / "src" / "DataInvariantsLibCall.rs")
    assert(chk.contains("{ crate::libraries::LevelLib::acceptable__developer_checker((((value.amount as i128)) as i32)) }"), chk)
    val stub = squash(crates / "data_inv_exec" / "src" / "libraries" / "LevelLib" / "acceptable.developer_checker.rs")
    assert(stub.contains("// This file will not be overwritten if HAMR codegen is rerun"), stub)
    assert(stub.contains("pub fn acceptable__developer_checker(x: i32) -> (res: bool) ensures res == data_inv::libraries::LevelLib::acceptable_spec(x), {"), stub)
    assert(squash(crates / "data_inv_exec" / "src" / "libraries" / "LevelLib.rs").contains("""include!("LevelLib/acceptable.developer_checker.rs");"""))
    assert(squash(crates / "data_inv_exec" / "src" / "libraries.rs").contains("pub mod LevelLib;"))
    assert(squash(crates / "data_inv_exec" / "src" / "lib.rs").contains("pub mod libraries;"))
  }

  "Verus: the library-calling invariants' predicates and checkers verify, and an unguarded inlined division doesn't" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val (r, generated) = libCallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = scratch / "libcall-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    generated.copyOverTo(crates)
    try {
      for (c <- Seq("data_inv", "data_inv_exec")) {
        val (ok, text) = make(crates / c, "verus")
        assert(ok, s"make verus failed in $c:\n$text")
      }
      // the harness's D-Inv checks run the checkers on generated values
      val (tok, ttext) = make(crates / "consumer_consumer", "test")
      assert(tok, s"make test failed in consumer_consumer:\n$ttext")
      // a developer spec the checker realization doesn't match fails Verus until it does
      // (implementation review): nothing about the realization is trusted
      val devVerus = crates / "data_inv" / "src" / "libraries" / "LevelLib" / "acceptable.developer_verus.rs"
      val devChecker = crates / "data_inv_exec" / "src" / "libraries" / "LevelLib" / "acceptable.developer_checker.rs"
      edit(devVerus, "    true\n", "    x >= 0i32\n")
      val (mismatchOk, mismatchText) = make(crates / "data_inv_exec", "verus")
      assert(!mismatchOk && mismatchText.contains("postcondition not satisfied"), s"a checker realization that doesn't match its spec verified:\n$mismatchText")
      edit(devChecker, "    true\n", "    x >= 0i32\n")
      val (matchOk, matchText) = make(crates / "data_inv_exec", "verus")
      assert(matchOk, s"the matching checker realization does not verify:\n$matchText")
      // without the invariant's guard, the inlined divisor may be zero
      edit(crates / "data_inv_exec" / "src" / "DataInvariantsLibCall.rs",
        "(((value.count as i128) == 0i128) || ((100i128", "(((value.count as i128) == 0i128) | ((100i128")
      val (badOk, badText) = make(crates / "data_inv_exec", "verus")
      assert(!badOk && badText.contains("division by zero"), s"an unguarded inlined division verified:\n$badText")
      // LevelLib's own per divides by a parameter nothing keeps nonzero: its crate doesn't verify (8b)
      val (libOk, libText) = make(crates / "LevelLib", "verus")
      assert(!libOk && libText.contains("division by zero"), s"LevelLib's unguarded division verified:\n$libText")
    } finally {
      crates.up.removeAll()
    }
  }

  // models/DataInvariants/sysml-libcall-bad (plan step 8c): library calls a checker can't inline
  "a library call whose argument may not fit its parameter, and a recursive library function, are positioned checker errors" in {
    val r = runCodegen(modelDir / "sysml-libcall-bad", "dilb", scratch / "libcall-bad")
    val msgs = r.errors.elements.map(m => (m.text.value, m.posOpt.nonEmpty))
    assert(msgs.exists(m => m._2 && m._1.contains("Data invariant Fits of DataInvariantsLibCallBad::Level can't be checked at run time yet: " +
      "the argument x of BadLib::nonNegative may not fit its type Base_Types::Integer_32")), msgs)
    assert(msgs.exists(m => m._2 && m._1.contains("Data invariant Recursive of DataInvariantsLibCallBad::Level can't be checked at run time yet: " +
      "a call of the recursive library function BadLib::spin")), msgs)
    assert(r.errors.size == 2, s"expected exactly those two errors, got: $msgs")
  }

  // ---- plan step 9 ----

  // models/DataInvariants/sysml-floats: Verus has no floats, so a model whose data invariant is
  // over a float field of a type some port carries gets the Microkit float lint error
  "a data invariant over a float field: the float lint error, and nothing else" in {
    val r = runCodegen(modelDir / "sysml-floats", "dif", scratch / "floats")
    val msgs = r.errors.elements.map(m => (m.text.value, m.posOpt.nonEmpty))
    assert(msgs.size == 1 && msgs(0)._2 &&
      msgs(0)._1.contains("Model contains contract and uses floats/reals that are not supported by Verus"), msgs)
  }

  // models/DataInvariants/sysml-firewall: firewall-simple's enum-only invariant, end to end
  lazy val firewallRun: (Reporter, Os.Path) = {
    val out = scratch / "firewall"
    val r = runCodegen(modelDir / "sysml-firewall", "dif", out)
    r.printMessages()
    (r, out / "microkit" / "crates")
  }

  "an enum-only invariant (firewall-simple's): its predicate, checker and witness" in {
    val (r, crates) = firewallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val pred = squash(crates / "data_inv" / "src" / "Firewall.rs")
    assert(pred.contains("pub open spec fn StructuredEthernetMessage_relateFrameProtocolToArpType_spec(value: data::Firewall::StructuredEthernetMessage) -> bool"), pred)
    val chk = squash(crates / "data_inv_exec" / "src" / "Firewall.rs")
    assert(chk.contains("pub fn StructuredEthernetMessage_relateFrameProtocolToArpType(value: data::Firewall::StructuredEthernetMessage) -> (r: bool)"), chk)
    assert(chk.contains("(value.frameProtocol == data::Firewall::FrameProtocol::TCP)"), chk)
    assert(chk.contains("(value.arpType == data::Firewall::ARP_Type::REPLY)"), chk)
  }

  "Verus: the enum-only invariant's predicate, checker and witness verify, and a component's tests pass" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val (r, generated) = firewallRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = scratch / "firewall-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    generated.copyOverTo(crates)
    try {
      for (c <- Seq("data", "data_inv", "data_inv_exec", "producer_producer", "consumer_consumer")) {
        val (ok, text) = make(crates / c, "verus")
        assert(ok, s"make verus failed in $c:\n$text")
      }
      val (tok, ttext) = make(crates / "consumer_consumer", "test")
      assert(tok, s"make test failed in consumer_consumer:\n$ttext")
    } finally {
      crates.up.removeAll()
    }
  }

  // ---- plan step 9d: indexed invariants ----

  // models/DataInvariants/sysml-indexed (see Indexed.sysml)
  lazy val indexedRun: (Reporter, Os.Path) = {
    val out = scratch / "indexed"
    val r = runCodegen(modelDir / "sysml-indexed", "dix", out)
    r.printMessages()
    (r, out / "microkit" / "crates")
  }

  "indexed invariants resolve, and data_inv states them" in {
    val (r, crates) = indexedRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val pred = squash(crates / "data_inv" / "src" / "Indexed.rs")
    assert(pred.contains("pub open spec fn Reading_FirstNonNeg_spec(value: data::Indexed::Reading) -> bool { value.temps[0].degrees >= 0i32 }"), pred)
    assert(pred.contains("forall|i:int| 0 <= i <= value.temps.len() - 2 ==> #[trigger] value.temps[i].degrees <= value.temps[i + 1].degrees"), pred)
    assert(pred.contains("pub open spec fn Grid_Corner_spec(value: data::Indexed::Grid) -> bool { value.rows[1].temps[2].degrees >= -128i32 }"), pred)
    // Grid's lemma hides Rows' D-Inv: unfolded down to Reading's quantified clauses, it crashed Z3
    // (the Verus test below checks the crates; 2026-12-29)
    assert(pred.contains("pub proof fn lemma_Grid_witness_inv() ensures D_Inv_Grid_spec(data::Indexed::Grid_WITNESS), { hide(crate::Indexed::D_Inv_Rows_spec); crate::Indexed::lemma_Rows_witness_inv(); lemma_Grid_witness_hint(); }"), pred)
    // an array's witness lemma hides its element's D-Inv, whose quantifiers would exhaust Z3's resources
    assert(pred.contains("pub proof fn lemma_Rows_witness_inv() ensures D_Inv_Rows_spec(data::Indexed::Rows_WITNESS), { hide(crate::Indexed::D_Inv_Reading_spec); crate::Indexed::lemma_Reading_witness_inv(); }"), pred)
    // the indexed clauses get a witness candidate (step 2's fallback), with a warning
    assert(r.warnings.elements.exists(m => m.text.value.contains("The witness default of Indexed::Reading was not derived from all of its invariants")), r.warnings)
  }

  "checkers of indexed invariants: indices, size, and a helper per quantifier with the facts that dominate it" in {
    val (r, crates) = indexedRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val chk = squash(crates / "data_inv_exec" / "src" / "Indexed.rs")
    assert(chk.contains("{ ((value.temps[(0i128) as usize].degrees as i128) >= 0i128) }"), chk)
    // size is the array's dimension
    assert(chk.contains("fn Reading_Sorted__q0(value: data::Indexed::Reading) -> (r: bool) ensures r == (forall|i:int| 0 <= i <= value.temps.len() - 2 ==> #[trigger] value.temps[i].degrees <= value.temps[i + 1].degrees), { let q__lo: i128 = 0i128; let q__hi: i128 = (3i128 - 2i128);"), chk)
    // the guard inside the body keeps the index in bounds
    assert(chk.contains("if !(!(q__i < 3i128) || ((value.temps[(q__i) as usize].degrees as i128) <= 134i128)) { return false; }"), chk)
    // the nested quantifier's helper takes i and requires the guard and range that dominate it
    assert(chk.contains("fn Reading_Nested__q1(value: data::Indexed::Reading, i: i128) -> (r: bool) requires value.temps[(i as int)].degrees >= -128i32, 0 <= i && i <= 2, ensures r == (exists|j:int| 0 <= j <= (i as int) && "), chk)
    assert(chk.contains("let q__hi: i128 = i;"), chk)
    // sibling quantifiers reusing a name get one helper each
    assert(chk.contains("{ (Reading_Siblings__q0(value) && Reading_Siblings__q1(value)) }"), chk)
    // an index into an array inside an array's element
    assert(chk.contains("{ ((value.rows[(1i128) as usize].temps[(2i128) as usize].degrees as i128) >= -128i128) }"), chk)
    // the negated left operand of an or guards the right one, and a nested helper requires it
    assert(chk.contains("if !((q__i >= 3i128) || (((value.temps[(q__i) as usize].degrees as i128) <= 134i128) && Reading_GuardedOr__q1(value, q__i))) { return false; }"), chk)
    assert(chk.contains("fn Reading_GuardedOr__q1(value: data::Indexed::Reading, i: i128) -> (r: bool) requires !((i as int) >= 3), value.temps[(i as int)].degrees <= 134i32, 0 <= i && i <= 5,"), chk)
    // an if's condition guards its then branch, the negation its else branch
    assert(chk.contains("fn Reading_GuardedIf__q1(value: data::Indexed::Reading, i: i128) -> (r: bool) requires (i as int) < 3, value.temps[(i as int)].degrees <= 134i32, 0 <= i && i <= 5,"), chk)
    assert(chk.contains("fn Reading_GuardedIf__q2(value: data::Indexed::Reading, i: i128) -> (r: bool) requires if ((i as int) < 3) {"), chk)
    assert(chk.contains("} else { true }, !((i as int) >= 3), value.temps[(i as int)].degrees >= -128i32, 0 <= i && i <= 5,"), chk)
    // an indexed field in an inlined library function
    assert(chk.contains("pub fn Reading_LibIndexed(value: data::Indexed::Reading) -> (r: bool) ensures r == data_inv::Indexed::Reading_LibIndexed_spec(value), { ((value.temps[(0i128) as usize].degrees as i128) >= 0i128) }"), chk)
    // a quantifier helper takes a name no clause checker has
    assert(chk.contains("pub fn Reading_SomeNonNeg__q0(value: data::Indexed::Reading) -> (r: bool) ensures r == data_inv::Indexed::Reading_SomeNonNeg__q0_spec(value),"), chk)
    assert(chk.contains("fn Reading_SomeNonNeg__q0_(value: data::Indexed::Reading) -> (r: bool)"), chk)
    assert(chk.contains("{ Reading_SomeNonNeg__q0_(value) }"), chk)
    // D_Inv_Failure names an indexed clause like any other
    assert(chk.contains("if !crate::Indexed::Reading_Sorted(value) { return Some(crate::DInvFailure { clause: \"Indexed::Reading::Sorted\""), chk)
    // an array's checker hides its elements' D-Inv, whose quantifiers would send Z3 into a matching loop
    assert(chk.contains("pub fn D_Inv_Rows(value: data::Indexed::Rows) -> (r: bool) ensures r == data_inv::Indexed::D_Inv_Rows_spec(value), { hide(data_inv::Indexed::D_Inv_Reading_spec);"), chk)
  }

  "Verus: indexed invariants' predicates and checkers verify, the components verify (the producer with its generated default put), a component's tests pass, and an unguarded index doesn't" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val (r, generated) = indexedRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = scratch / "indexed-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    generated.copyOverTo(crates)
    try {
      // the producer's generated initialize puts Grid's default, its witness, after the witness lemma
      val app = squash(crates / "producer_producer" / "src" / "component" / "producer_producer_app.rs")
      assert(app.contains("proof { data_inv::Indexed::lemma_Grid_witness_inv(); } api.put_level(Indexed::Grid::default());"), app)
      for (c <- Seq("data", "data_inv", "data_inv_exec", "consumer_consumer", "producer_producer")) {
        val (ok, text) = make(crates / c, "verus")
        assert(ok, s"make verus failed in $c:\n$text")
      }
      val (tok, ttext) = make(crates / "consumer_consumer", "test")
      assert(tok, s"make test failed in consumer_consumer:\n$ttext")
      // without the guard, the index may be outside the array
      edit(crates / "data_inv_exec" / "src" / "Indexed.rs",
        "if !(!(q__i < 3i128) || ((value.temps[(q__i) as usize].degrees as i128) <= 134i128)) {",
        "if !(((value.temps[(q__i) as usize].degrees as i128) <= 134i128)) {")
      val (badOk, badText) = make(crates / "data_inv_exec", "verus")
      assert(!badOk && badText.contains("precondition not met: index in bounds for this access"), s"an unguarded index verified:\n$badText")
    } finally {
      crates.up.removeAll()
    }
  }

  // codegen for the JVM platform (Slang); slangTools: also generate the sergen and SlangCheck code, as codegen's
  // tests do in their sergen and slangcheck modes (the project's test utilities need SlangCheck's RandomLib)
  def runJvmCodegen(dir: Os.Path, packageName: Predef.String, out: Os.Path, slangTools: Boolean = false): Reporter = {
    out.removeAll()
    val opts = MicrokitTests.baseOptions(
      workspaceRootDir = Some(dir.canon.value), packageName = Some(packageName), outputDir = Some(out.canon.value),
      slangOutputDir = Some((out / "slang").value), slangOutputCDir = Some((out / "c").value),
      sel4OutputDir = Some((out / "microkit").value))(platform = HamrCli.CodegenHamrPlatform.JVM)
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(loadModel(dir, packageName), T, opts, ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins,
      store, reporter, (_, _) => 0, _ => 0,
      if (slangTools) TestUtil.sergen(opts) _ else (_, _) => 0,
      if (slangTools) TestUtil.slangcheck(opts) _ else (_, _) => 0)
    return reporter
  }

  "indexed invariants on the JVM platform: codegen takes them" in {
    val out = scratch / "indexed-jvm"
    val reporter = runJvmCodegen(modelDir / "sysml-indexed", "dix", out)
    assert(!reporter.hasError, s"codegen reported errors: ${reporter.errors}")
    val reading = squash(out / "slang" / "src" / "main" / "data" / "dix" / "Indexed" / "Reading.scala")
    assert(reading.contains("@strictpure def FirstNonNeg_Invariant(value: Indexed.Reading): B = value.temps.value(I4F0E7E(0)).degrees >= s32\"0\""), reading)
  }

  "indexed invariants a checker can't take: the JVM platform takes them, nonEmpty and isEmpty too" in {
    val out = scratch / "indexed-bad-jvm"
    val reporter = runJvmCodegen(modelDir / "sysml-indexed-bad", "dixb", out)
    assert(!reporter.hasError, s"codegen reported errors: ${reporter.errors}")
    val reading = squash(out / "slang" / "src" / "main" / "data" / "dixb" / "IndexedBad" / "Reading.scala")
    assert(reading.contains("@strictpure def NonEmpty_Invariant(value: IndexedBad.Reading): B = value.temps.value.nonEmpty"), reading)
  }

  // models/DataInvariants/sysml-indexed-bad: indexed invariants a checker can't take
  "indexed invariants a checker can't take are positioned errors" in {
    val r = runCodegen(modelDir / "sysml-indexed-bad", "dixb", scratch / "indexed-bad")
    val msgs = r.errors.elements.filter(m => m.text.value.contains("can't be checked at run time yet")).map(m => (m.text.value, m.posOpt.nonEmpty))
    def has(clause: Predef.String, why: Predef.String): Boolean =
      msgs.exists(m => m._2 && m._1.contains(s"Data invariant $clause of IndexedBad::Reading can't be checked at run time yet: $why"))
    assert(has("Shadowed", "a quantified variable i that has the name of an enclosing one"), msgs)
    assert(has("NoTrigger", "a quantifier whose variable i is not an index nor a library call's argument outside the quantifiers nested in it"), msgs)
    assert(has("OutOfBounds", "the index 3, outside the array's 0 .. 2"), msgs)
    assert(has("NamedValue", "a quantified variable named value"), msgs)
    assert(has("LibraryQuantifier", "a quantifier in a GUMBO library function an invariant calls"), msgs)
    assert(has("MachineRange", "a quantifier whose range is not over Z"), msgs)
    assert(has("NonEmpty", "the expression temps.nonEmpty"), msgs)
    assert(has("IsEmpty", "the expression temps.isEmpty"), msgs)
    assert(msgs.map(_._1).distinct.size == 8, msgs)
    // data_inv can't state the array operations other than size either
    val ops = r.errors.elements.filter(m => m.text.value.contains("The array operation")).map(m => (m.text.value, m.posOpt.nonEmpty))
    assert(ops.size == 2 && ops.forall(_._2), ops)
    assert(ops.exists(_._1.contains("The array operation nonEmpty is not supported for Microkit (only size is)")), ops)
    assert(ops.exists(_._1.contains("The array operation isEmpty is not supported for Microkit (only size is)")), ops)
    assert(r.errors.size == 10, r.errors)
  }

  // models/DataInvariants/sysml-array-inv: a data invariant on an array type
  "a data invariant on an array type is a positioned error" in {
    def isType(c: org.sireum.hamr.ir.Component, n: Predef.String): Boolean =
      c.classifier.nonEmpty && c.classifier.get.name == String(n)
    val r = runCodegen(dir = modelDir / "sysml-array-inv", packageName = "dia", out = scratch / "array-inv",
      editModel = m => {
        // the SysML frontend drops a GUMBO block on an Array part def: Temp's annex goes to Temps here
        val temp = m.dataComponents.filter(c => isType(c, "ArrayInv::Temp"))(0)
        m(dataComponents = m.dataComponents.map(c => if (isType(c, "ArrayInv::Temps")) c(annexes = temp.annexes) else c))
      })
    val errs = r.errors.elements.map(m => (m.text.value, m.posOpt))
    assert(errs.size == 1, errs)
    assert(errs(0)._1.contains("A data invariant on the array type ArrayInv::Temps is not supported; put it on a record that holds the array"), errs)
    assert(errs(0)._2.nonEmpty && errs(0)._2.get.beginLine == Z(24), errs)
  }

  // ---- width conversions after an index (Codex's review of the rebase, 2026-12-28) ----

  // models/DataInvariants/sysml-widen (see Widen.sysml): conversions after an index in thread contracts
  lazy val widenRun: (Reporter, Os.Path) = {
    val out = scratch / "widen"
    val r = runCodegen(modelDir / "sysml-widen", "widen", out)
    r.printMessages()
    (r, out / "microkit" / "crates")
  }

  "conversions after an index in thread contracts: casts of the element in the contracts, the GUMBOX checks and a library function" in {
    val (r, crates) = widenRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val app = squash(crates / "producer_producer" / "src" / "component" / "producer_producer_app.rs")
    // a constant index, a quantified one, an unsigned element, an index into an array inside an array's element;
    // i32 and u16 are named although no port or field is an Integer_32 or an Unsigned_16
    assert(app.contains("// guarantee Widen ((final(api).bytes[1]) as i16) >= -128i16,"), app)
    assert(app.contains("// guarantee AllWiden forall|i:int| 0 <= i <= 2 ==> #[trigger] ((final(api).bytes[i]) as i32) <= 127i32,"), app)
    assert(app.contains("// guarantee Unsigned ((final(api).ubytes[0]) as u16) <= 255u16,"), app)
    assert(app.contains("// guarantee Chained ((final(api).holder.rs[1].a[2]) as i16) >= -128i16,"), app)
    // an index of a library function's result, a state variable's pre-state, MustSend's value
    assert(app.contains("// guarantee FromCall ((::WidenLib::bytesOf_spec(final(api).holder.rs[0])[0]) as i16) >= -128i16,"), app)
    assert(app.contains("// guarantee Old ((old(self).last[0]) as i16) >= -128i16,"), app)
    assert(app.contains("// guarantee Sent (((final(api).bytes[0]) as i16) > 127i16) ==> final(api).wide.is_some() && (final(api).wide.unwrap() == ((final(api).bytes[0]) as i16)),"), app)
    // an integration assume: a compute requires and the getter's ensures
    val capp = squash(crates / "consumer_consumer" / "src" / "component" / "consumer_consumer_app.rs")
    assert(capp.contains("// assume InWiden ((old(api).bytes[0]) as i32) >= -128i32,"), capp)
    val capi = squash(crates / "consumer_consumer" / "src" / "bridge" / "consumer_consumer_api.rs")
    assert(capi.contains("// assume InWiden ((res[0]) as i32) >= -128i32,"), capi)
    // a parameter's index in a library function body, in its spec and its exec function
    val spec = squash(crates / "data_inv" / "src" / "libraries" / "WidenLib.rs")
    assert(spec.contains("pub open spec fn firstWide_spec(b: Widen::Bytes) -> bool { ((b[0]) as i16) >= -128i16 }"), spec)
    val lib = squash(crates / "WidenLib" / "src" / "lib.rs")
    assert(lib.contains("pub fn firstWide(b: Widen::Bytes) -> (res: bool) ensures res == firstWide_spec(b), { (((b[(0i128) as usize]) as i16) >= (-128i16)) }"), lib)
    // the GUMBOX checks
    val gumbox = squash(crates / "producer_producer" / "src" / "bridge" / "producer_producer_GUMBOX.rs")
    for (c <- Seq("((api_bytes[1]) as i16) >= -128i16", "(0..=2).all(|i| ((api_bytes[i]) as i32) <= 127i32)",
                  "((api_ubytes[0]) as u16) <= 255u16", "((api_holder.rs[1].a[2]) as i16) >= -128i16",
                  "((::WidenLib::bytesOf(api_holder.rs[0])[0]) as i16) >= -128i16", "((In_last[0]) as i16) >= -128i16")) {
      assert(gumbox.contains(c), s"$c is not in the GUMBOX checks:\n$gumbox")
    }
  }

  "Verus: the contracts with conversions after an index verify; a bound the conversion doesn't give doesn't" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val (r, generated) = widenRun
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = scratch / "widen-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    generated.copyOverTo(crates)
    try {
      for (c <- Seq("data_inv", "WidenLib", "producer_producer", "consumer_consumer")) {
        val (ok, text) = make(crates / c, "verus")
        assert(ok, s"make verus failed in $c:\n$text")
      }
      // an S8 widened to S16 is at least -128, not at least -127
      edit(crates / "producer_producer" / "src" / "component" / "producer_producer_app.rs",
        "((final(api).bytes[1]) as i16) >= -128i16,", "((final(api).bytes[1]) as i16) >= -127i16,")
      val (badOk, badText) = make(crates / "producer_producer", "verus")
      assert(!badOk && badText.contains("postcondition not satisfied"), s"a guarantee the conversion doesn't give verified:\n$badText")
    } finally {
      crates.up.removeAll()
    }
  }

  "conversions after an index in thread contracts on the JVM platform: the resolver writes them as conversions" in {
    val out = scratch / "widen-jvm"
    val reporter = runJvmCodegen(modelDir / "sysml-widen", "widen", out)
    assert(!reporter.hasError, s"codegen reported errors: ${reporter.errors}")
    val gumbox = squash(out / "slang" / "src" / "main" / "bridge" / "widen" / "Widen" / "Producer_producer_producer_GumboX.scala")
    for (c <- Seq("conversions.S8.toS16(api_bytes.value(I900CCE(1))) >= s16\"-128\"",
                  "\u2200(0 to 2)(i => conversions.S8.toS32(api_bytes.value(I900CCE(i))) <= s32\"127\")",
                  "conversions.U8.toU16(api_ubytes.value(I83F6AA(0))) <= u16\"255\"",
                  "conversions.S8.toS16(api_holder.rs.value(I65E969(1)).a.value(I900CCE(2))) >= s16\"-128\"",
                  "conversions.S8.toS16(WidenLib.GUMBO__Library.bytesOf(api_holder.rs.value(I65E969(0))).value(I900CCE(0))) >= s16\"-128\"",
                  "conversions.S8.toS16(In_last.value(I900CCE(0))) >= s16\"-128\"",
                  "api_wide.get == conversions.S8.toS16(api_bytes.value(I900CCE(0)))")) {
      assert(gumbox.contains(c), s"$c is not in the producer's GumboX:\n$gumbox")
    }
    val lib = squash(out / "slang" / "src" / "main" / "component" / "widen" / "WidenLib" / "GUMBO__Library.scala")
    assert(lib.contains("@strictpure def firstWide(b: Widen.Bytes): Base_Types.Boolean = conversions.S8.toS16(b.value(I900CCE(0))) >= s16\"-128\""), lib)
    val capi = squash(out / "slang" / "src" / "main" / "bridge" / "widen" / "Widen" / "Consumer_Api.scala")
    assert(capi.contains("conversions.S8.toS32(bytes.value(I900CCE(0))) >= s32\"-128\""), capi)
  }

  "the JVM project of the contracts with conversions after an index type-checks and compiles" in {
    val out = scratch / "widen-jvm-build"
    val reporter = runJvmCodegen(modelDir / "sysml-widen", "widen", out, slangTools = true)
    assert(!reporter.hasError, s"codegen reported errors: ${reporter.errors}")
    val slang = out / "slang"
    try {
      for (task <- Seq("tipe", "compile")) {
        val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "proyek", String(task), "--par", slang.value)).at(slang).run()
        assert(r.ok, s"proyek $task of the generated JVM project failed:\n${r.out}\n${r.err}")
      }
    } finally {
      out.removeAll()
    }
  }

  // models/DataInvariants/sysml-widen-inv (see WidenInv.sysml): conversions after an index in data invariants
  "conversions after an index in data invariants on the JVM platform; a literal's toZ after an indexed operand stays its own" in {
    val out = scratch / "widen-inv-jvm"
    val reporter = runJvmCodegen(modelDir / "sysml-widen-inv", "dwi", out)
    assert(!reporter.hasError, s"codegen reported errors: ${reporter.errors}")
    val rec = squash(out / "slang" / "src" / "main" / "data" / "dwi" / "WidenInv" / "Rec.scala")
    assert(rec.contains("@strictpure def Widen_Invariant(value: WidenInv.Rec): B = conversions.S8.toS16(value.a.value(I8F1C74(0))) >= s16\"-128\""), rec)
    assert(rec.contains("@strictpure def AllWiden_Invariant(value: WidenInv.Rec): B = \u2200(0 to 2)(i => conversions.S8.toS32(value.a.value(I8F1C74(i))) >= s32\"-128\")"), rec)
    assert(rec.contains("@strictpure def Unsigned_Invariant(value: WidenInv.Rec): B = conversions.U8.toU16(value.u.value(I11D2A3(0))) <= u16\"255\""), rec)
    assert(rec.contains("@strictpure def ToZ_Invariant(value: WidenInv.Rec): B = conversions.S8.toZ(value.a.value(I8F1C74(1))) >= -128"), rec)
    // the S8 of a(2) does not reach the literal's selection
    assert(rec.contains("@strictpure def Leak_Invariant(value: WidenInv.Rec): B = value.a.value(I8F1C74(2)) >= s8\"-128\" & (u8\"0\").toZ >= 0"), rec)
    val holder = squash(out / "slang" / "src" / "main" / "data" / "dwi" / "WidenInv" / "Holder.scala")
    assert(holder.contains("@strictpure def Chained_Invariant(value: WidenInv.Holder): B = conversions.S8.toS16(value.rs.value(I89E0AC(1)).a.value(I8F1C74(2))) >= s16\"-128\""), holder)
  }

  "conversions after an index in data invariants: Microkit's positioned checker errors, not type errors" in {
    val r = runCodegen(modelDir / "sysml-widen-inv", "dwi", scratch / "widen-inv")
    val errs = r.errors.elements.map(m => (m.text.value, m.posOpt))
    assert(errs.forall(_._2.nonEmpty), errs)
    assert(!errs.exists(_._1.contains("is not a member of type")), errs)
    def has(owner: Predef.String, clause: Predef.String, why: Predef.String): Boolean =
      errs.exists(_._1.contains(s"Data invariant $clause of WidenInv::$owner can't be checked at run time yet: $why"))
    for (c <- Seq("Widen", "AllWiden", "Unsigned", "ToZ")) {
      assert(has("Rec", c, "a call of anything but a GUMBO library function"), errs)
    }
    assert(has("Holder", "Chained", "a call of anything but a GUMBO library function"), errs)
    assert(has("Rec", "Leak", "the expression (u8\"0\").toZ"), errs)
    // data_inv can't state a conversion to Z: the error is on the ToZ clause's line
    val toZLine = (modelDir / "sysml-widen-inv" / "WidenInv.sysml").read.value.split('\n').indexWhere(_.contains("a#(1).toZ")) + 1
    assert(toZLine > 0, "a#(1).toZ is not in WidenInv.sysml")
    assert(errs.exists(m => m._1.contains("Unbounded integer string interpolates are not supported for Microkit") && m._2.get.beginLine == Z(toZLine)), errs)
    assert(errs.size == 7, errs)
  }

  // ---- generated initialize stubs (O3, "Generated initialize stubs", revised 2026-12-24) ----

  // models/DataInvariants/sysml-stubs (see Stubs.sysml), under domain scheduling and under MCS
  // (UserLand), which have their own C component plugins
  lazy val stubsRuns: Seq[(Predef.String, Reporter, Os.Path)] =
    for ((name, userLand) <- Seq(("domain", false), ("mcs", true))) yield {
      val out = scratch / s"stubs-$name"
      val r = runCodegen(dir = modelDir / "sysml-stubs", packageName = "dist", out = out, userLand = userLand)
      (name, r, out / "microkit")
    }

  // the text of `text` from `start` up to (not including) `end`
  def section(text: Predef.String, start: Predef.String, end: Predef.String): Predef.String = {
    val i = text.indexOf(start)
    assert(i >= 0, s"$start is not in the text")
    val j = text.indexOf(end, i + start.length)
    assert(j >= 0, s"$end does not follow $start")
    text.substring(i, j)
  }

  def occurrences(text: Predef.String, s: Predef.String): Int = text.sliding(s.length).count(_ == s)

  "initialize stubs: C puts a static zero on each output data port, in a block of its own, under both schedulers" in {
    for ((name, r, mk) <- stubsRuns) {
      assert(!r.hasError, s"$name: codegen reported errors: ${r.errors}")
      val user = (mk / "components" / "cproducer_cproducer" / "src" / "cproducer_cproducer_user.c").read.value
      val init = section(user, "void cproducer_cproducer_initialize(void) {", "\n}\n").replaceAll("\\s+", " ")
      // static: a 64 KiB value doesn't fit the thread's stack; a block: its name hides no type
      for ((p, t) <- Seq(("big", "Stubs_Big"), ("rec", "Stubs_Rec"), ("n", "int8_t")))
        assert(init.contains(s"// TODO: zero, not an initial value from the model: choose the initial value of output data port $p { static const $t value = {0}; put_$p(&value); }"),
          s"$name: $init")
      // no put on the out event data port, and none in the consumer
      assert(occurrences(init, "put_") == 3, s"$name: $init")
      val cons = (mk / "components" / "cconsumer_cconsumer" / "src" / "cconsumer_cconsumer_user.c").read.value
      assert(!cons.contains("put_"), s"$name: $cons")
    }
  }

  "initialize stubs: the C stub compiles" in {
    if (!proc"which cc".run().ok) cancel("cc is not on the PATH")
    val (_, r, mk) = stubsRuns(0)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    // stand-ins for the Microkit SDK's headers
    val inc = scratch / "stubs-cc-include"
    inc.removeAll()
    inc.mkdirAll()
    (inc / "microkit.h").writeOver(
      "#pragma once\n#include <stdint.h>\n#include <stdbool.h>\ntypedef unsigned int microkit_channel;\nextern char microkit_name[];\n")
    (inc / "printf.h").writeOver("#pragma once\n#include <stdio.h>\n")
    val c = "cproducer_cproducer"
    try {
      val res = Os.proc(ISZ[String]("cc", "-fsyntax-only", "-Wall", "-Werror", "-Wno-unused-function",
        s"-I${inc.value}", s"-I${(mk / "types" / "include").value}", s"-I${(mk / "util" / "include").value}",
        s"-I${(mk / "components" / c / "include").value}", (mk / "components" / c / "src" / s"${c}_user.c").value)).run()
      assert(res.ok, s"${c}_user.c does not compile:\n${res.out}\n${res.err}")
    } finally {
      inc.removeAll()
    }
  }

  "initialize stubs: Rust puts each output data port's default (a witness after its lemma) or its GUMBO initial value" in {
    val todo = "// TODO: the type's default, not an initial value from the model: choose the initial value of output data port"
    for ((name, r, mk) <- stubsRuns) {
      assert(!r.hasError, s"$name: codegen reported errors: ${r.errors}")
      val app = (mk / "crates" / "rproducer_rproducer" / "src" / "component" / "rproducer_rproducer_app.rs").read.value
      val init = section(app, "pub fn initialize", "pub fn timeTriggered").replaceAll("\\s+", " ")
      // an array whose elements have a D-Inv, and a type of another package with a D-Inv
      assert(init.contains(s"$todo temps proof { data_inv::Stubs::lemma_Temps_witness_inv(); } api.put_temps(Stubs::Temps_default());"), s"$name: $init")
      assert(init.contains(s"$todo level proof { data_inv::StubTypes::lemma_Level_witness_inv(); } api.put_level(StubTypes::Level::default());"), s"$name: $init")
      // the value a GUMBO initialize guarantee fixes, and no default for that port
      assert(init.contains("api.put_mode(7i32); // initial value from GUMBO guarantee ModeSeven"), s"$name: $init")
      assert(!init.contains(s"$todo mode"), s"$name: $init")
      assert(init.contains(s"$todo guarded api.put_guarded(0);"), s"$name: $init")
      // no put on the out event data port
      assert(occurrences(init, "api.put_") == 4 && !init.contains("put_alarm"), s"$name: $init")
    }
  }

  "Verus: a stub's default that breaks an integration guarantee fails until a value is chosen" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val (_, r, mk) = stubsRuns(0)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = scratch / "stubs-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (mk / "crates").copyOverTo(crates)
    try {
      val c = crates / "rproducer_rproducer"
      // guarantee AtLeastTen: guarded >= 10, which the default 0 breaks; the other defaults verify
      val (bad, badText) = make(c, "verus")
      assert(!bad && badText.contains("precondition not satisfied") && badText.contains("api.put_guarded(0);") &&
        verusErrors(badText) == 1, s"the default for guarded verified, or something else failed:\n$badText")
      edit(c / "src" / "component" / "rproducer_rproducer_app.rs", "api.put_guarded(0);", "api.put_guarded(10i32);")
      val (ok, text) = make(c, "verus")
      assert(ok, s"make verus failed with a chosen value:\n$text")
    } finally {
      crates.up.removeAll()
    }
  }

  // The Microkit and attestation reports find a position's model file the same way
  // (ReportUtil.resolveModelFile): before, a two-segment SysML path suited no workspace root
  "report paths: every shape of AIR source path resolves to its model file" in {
    val root = scratch / "report-paths"
    root.removeAll()
    val one = root / "Devices.sysml"
    val two = root / "sysml-stubs" / "Stubs.sysml"
    val osate = root / "aadl" / "packages" / "Regulate.aadl"
    for (f <- Seq(one, two, osate)) {
      f.up.mkdirAll()
      f.writeOver("")
    }
    def resolves(path: Predef.String, f: Os.Path): Boolean =
      ReportUtil.resolveModelFile(Os.path(path), root).canon.value == f.canon.value
    try {
      // checked-in SysML AIR (INSPECTA, the GumboLibrary models; the DataInvariants models)
      assert(resolves("/Devices.sysml", one))
      assert(resolves("/sysml-stubs/Stubs.sysml", two))
      // OSATE's project prefix is dropped
      assert(resolves("/isolette-artifacts-sel4/aadl/packages/Regulate.aadl", osate))
      // SysML through the CLI
      assert(resolves(two.toUri.value, two))
    } finally {
      root.removeAll()
    }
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
    // plan step 7 implementation review: a package module named like data_inv_exec's failure type
    val failureType = r.errors.elements.filter(m => m.text.value.contains("The AADL package DInvFailure has data invariants, and data_inv_exec declares a type DInvFailure"))
    assert(failureType.size == 1, s"expected one DInvFailure package error, got: ${r.errors}")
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
    // a record's lemma hides its field's D-Inv, which the field's lemma gives whole
    assert(predicates.contains("pub proof fn lemma_Reading_witness_inv() ensures D_Inv_Reading_spec(data::DataInvariants::Reading_WITNESS), { hide(crate::DataInvariants::D_Inv_Temps_spec); crate::DataInvariants::lemma_Temps_witness_inv(); }"),
      "lemma_Reading_witness_inv does not hide Temps' D-Inv and call the lemma of the witness it uses")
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
    // third.n >= 7: a Child unlike Child_WITNESS
    assert(parent.contains("pub const Parent_WITNESS: Parent = Witness::Parent { child: Witness::Child { n: 5, k: 2 }, other: Witness::Child_WITNESS, third: Witness::Child { n: 7, k: 2 } };"), parent)
    val lemmas = squash(witnessRun._2 / "crates" / "data_inv" / "src" / "Witness.rs")
    // Child's D-Inv stays visible: lemma_Child_witness_inv gives it for Child_WITNESS only, not for
    // the written-out third (with the hide, the Verus test below fails: postcondition not satisfied)
    assert(lemmas.contains("pub proof fn lemma_Parent_witness_inv() ensures D_Inv_Parent_spec(data::Witness::Parent_WITNESS), { crate::Witness::lemma_Child_witness_inv(); }"), lemmas)
  }

  "an unrecognized clause gives a candidate in an editable file, with a proof hint and a warning" in {
    val all = witnessRun._1.warnings.elements.filter(m => m.text.value.contains("The witness default of"))
    val names = all.map(m => m.text.value.split(" ")(4)).toSet
    assert(names == scala.collection.immutable.Set("Witness::Range", "Witness::Partial", "Witness::Wrapper"),
      s"expected candidate warnings for Range, Partial and Wrapper only: $all")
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
    // a candidate that uses a witness constant: its lemma hides the constant's D-Inv, and its comment and
    // the hint file say what a value the developer writes out instead needs
    assert(squash(witnessData / "Wrapper.witness.rs").contains("pub const Wrapper_WITNESS: Wrapper = Witness::Wrapper { child: Witness::Child_WITNESS };"))
    assert(lemmas.contains("// the witness default of Witness::Wrapper satisfies its D-Inv. It hides the D-Invs of // Witness::Child, which their lemmas give for their witness constants only: a value of // those types that the editable Wrapper.witness.rs writes out itself needs its D-Inv from // lemma_Wrapper_witness_hint's ensures pub proof fn lemma_Wrapper_witness_inv() ensures D_Inv_Wrapper_spec(data::Witness::Wrapper_WITNESS), { hide(crate::Witness::D_Inv_Child_spec); crate::Witness::lemma_Child_witness_inv(); lemma_Wrapper_witness_hint(); }"), lemmas)
    // a solved witness's lemma has no such note
    assert(lemmas.contains("// the witness default of Witness::Extra satisfies its D-Inv pub proof fn lemma_Extra_witness_inv()"), lemmas)
    val hint = squash(dataInvSrc / "Witness" / "Wrapper.witness_hint.rs")
    assert(hint.contains("if you write out a // value of such a type in Wrapper.witness.rs instead, ensure its D-Inv here"), hint)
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
    assert(squash(witnessData / "Extra.rs").contains("pub const Extra_WITNESS: Extra = Witness::Extra { band: Witness::Band_WITNESS, pick: Witness::Pick_WITNESS, partial: Witness::Partial_WITNESS, top3: Witness::Top3_WITNESS, wide: Witness::Wide_WITNESS, wrapper: Witness::Wrapper_WITNESS };"))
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

    // a valid edited candidate that writes out a Child unlike Child_WITNESS: Wrapper's lemma hides Child's
    // D-Inv, so it fails until the hint ensures that value's D-Inv (Codex's review, 2026-12-29)
    val ww = crates / "data" / "src" / "Witness" / "Wrapper.witness.rs"
    val wwText = ww.read.value
    val wwEdited = wwText.replace("Witness::Wrapper { child: Witness::Child_WITNESS }", "Witness::Wrapper { child: Witness::Child { n: 7, k: 2 } }")
    assert(wwEdited != wwText, s"unexpected Wrapper candidate:\n$wwText")
    ww.writeOver(String(wwEdited))
    val (wrapOk, wrapOut) = make(crates / "data_inv", "verus")
    assert(!wrapOk && wrapOut.contains("postcondition not satisfied"), s"the written-out Child verified without the hint:\n$wrapOut")
    val wh = crates / "data_inv" / "src" / "Witness" / "Wrapper.witness_hint.rs"
    val whText = wh.read.value
    val whEdited = whText.replace("pub proof fn lemma_Wrapper_witness_hint()\n  {",
      "pub proof fn lemma_Wrapper_witness_hint()\n    ensures D_Inv_Child_spec(data::Witness::Child { n: 7, k: 2 }),\n  {")
    assert(whEdited != whText, s"unexpected Wrapper hint:\n$whText")
    wh.writeOver(String(whEdited))
    val (hintOk, hintOut) = make(crates / "data_inv", "verus")
    assert(hintOk, s"the hint's ensures did not give the written-out Child's D-Inv:\n$hintOut")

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
    val withW = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("p1"), ISZ[String]("vc_init"))), ISZ(), ISZ(),
      ISZ[String]("data", "data_inv")).render.value
    assert(withW.contains("all: verify-witnesses"), withW)
    assert(withW.contains("p1: verify-witnesses"), withW)
    // a property named witnesses keeps its own recipe (Codex step 2 implementation review)
    val named = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("witnesses"), ISZ[String]("vc_init"))), ISZ(), ISZ(),
      ISZ[String]("data", "data_inv")).render.value
    assert(named.contains("witnesses: verify-witnesses") && named.contains("--verify-module witnesses::vc_init"), named)
    assert("(?m)^witnesses:".r.findAllIn(named).size == 1, named)
    assert(withW.contains("$(MAKE) -C ../data verus") && withW.contains("$(MAKE) -C ../data_inv verus"), withW)
    val without = VerusVCSerializer.genSysProofMakefile("sys_proof_c", ISZ((String("p1"), ISZ[String]("vc_init"))), ISZ(), ISZ(),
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

  // ---- data invariants in the component contracts (plan step 3) ----

  // models/DataInvariants/sysml-contracts (see Contracts.sysml)
  lazy val contractsRun: (Reporter, Os.Path) = {
    val out = scratch / "contracts"
    val r = runCodegen(dir = modelDir / "sysml-contracts", packageName = "dic3", out = out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-contracts reported errors")
    (r, out / "microkit")
  }

  lazy val contractCrates: Os.Path = contractsRun._2 / "crates"

  def app(crates: Os.Path, comp: Predef.String): Os.Path = crates / comp / "src" / "component" / s"${comp}_app.rs"

  def bridge(crates: Os.Path, comp: Predef.String): Os.Path = crates / comp / "src" / "bridge" / s"${comp}_api.rs"

  "contracts: getters assume D-Inv; setters require it clause by clause, after an integration guarantee" in {
    val prod = squash(bridge(contractCrates, "producer_producer"))
    // the integration guarantee first, then the split D-Inv (own clause, nested field), no summary
    assert(prod.contains("value: Contracts::Reading) requires // guarantee FewReadings value.count <= 2i32, " +
      "// D-Inv Contracts::Reading::CountInRange data_inv::Contracts::Reading_CountInRange_spec(value), " +
      "// D-Inv Contracts::Temp (field t) data_inv::Contracts::D_Inv_Temp_spec(value.t), ensures"), prod)
    // an array: one combined (quantified) clause
    assert(prod.contains("value: Contracts::Temps) requires // D-Inv Contracts::Temps data_inv::Contracts::D_Inv_Temps_spec(value), ensures"), prod)
    // an out event data port's setter too, after its integration guarantee
    assert(prod.contains("value: Contracts::Temp) requires // guarantee HotAlarmSent value.degrees >= 30i32, " +
      "// D-Inv Contracts::Temp::Bounds data_inv::Contracts::Temp_Bounds_spec(value), ensures"), prod)
    // the raw and the public getter of an in data port
    assert("data_inv::Contracts::D_Inv_Temp_spec\\(res\\)".r.findAllIn(prod).size == 2, prod)
    val cons = squash(bridge(contractCrates, "consumer_consumer"))
    assert("data_inv::Contracts::D_Inv_Reading_spec\\(res\\)".r.findAllIn(cons).size == 2, cons)
    assert("data_inv::Contracts::D_Inv_Temps_spec\\(res\\)".r.findAllIn(cons).size == 2, cons)
    // an in event data port's getter and input peek, guarded; nothing on the output peek
    val watch = squash(bridge(contractCrates, "watcher_watcher"))
    assert("data_inv::Contracts::D_Inv_Guard_Temp_spec\\(res\\)".r.findAllIn(watch).size == 4, watch)
    assert(watch.contains("pub fn peek_alarm(&self) -> (res : Option<Contracts::Temp>) ensures res == self.alarm, // D-Inv Contracts::Temp data_inv::Contracts::D_Inv_Guard_Temp_spec(res), {"), watch)
    assert(watch.contains("pub fn peek_alarm_alert(&self) -> (res : bool) ensures res == self.alarm_alert.is_some(), {"), watch)
  }

  "contracts: entry points assume D-Inv at entry and establish it at exit (O4)" in {
    val prod = squash(app(contractCrates, "producer_producer"))
    // initialize: state variable and out data ports, split + summary
    assert(prod.contains("final(api).temps_put, " +
      "// D-Inv Contracts::Reading::CountInRange, state variable last data_inv::Contracts::Reading_CountInRange_spec(final(self).last), " +
      "// D-Inv Contracts::Temp (field t), state variable last data_inv::Contracts::D_Inv_Temp_spec(final(self).last.t), " +
      "// D-Inv Contracts::Reading, state variable last data_inv::Contracts::D_Inv_Reading_spec(final(self).last), "), prod)
    assert(prod.contains("// D-Inv Contracts::Same, state variable same data_inv::Contracts::D_Inv_Same_spec(final(self).same), " +
      "// D-Inv Contracts::Reading::CountInRange, out port reading data_inv::Contracts::Reading_CountInRange_spec(final(api).reading), "), prod)
    // compute: combined at entry, on the state variable, the in port and the out data ports
    assert(prod.contains("old(api).alarm.is_none(), " +
      "// D-Inv Contracts::Reading, state variable last data_inv::Contracts::D_Inv_Reading_spec(old(self).last), " +
      "// D-Inv Contracts::Band, state variable band data_inv::Contracts::D_Inv_Band_spec(old(self).band), " +
      "// D-Inv Contracts::Same, state variable same data_inv::Contracts::D_Inv_Same_spec(old(self).same), " +
      "// D-Inv Contracts::Temp, in port setting data_inv::Contracts::D_Inv_Temp_spec(old(api).setting), " +
      "// D-Inv Contracts::Reading, out port reading data_inv::Contracts::D_Inv_Reading_spec(old(api).reading), " +
      "// D-Inv Contracts::Temps, out port temps data_inv::Contracts::D_Inv_Temps_spec(old(api).temps), // END MARKER TIME TRIGGERED REQUIRES"), prod)
    assert(prod.contains("// D-Inv Contracts::Temps, out port temps data_inv::Contracts::D_Inv_Temps_spec(final(api).temps), // END MARKER TIME TRIGGERED ENSURES"), prod)
    // no entry-point clause for the out event data port: its setter covers every value it carries
    assert(!prod.contains("out port alarm"), prod)
    // notify keeps the state variable's D-Inv (Codex step 3 review)
    assert(prod.contains("// BEGIN MARKER NOTIFY REQUIRES // D-Inv Contracts::Reading, state variable last data_inv::Contracts::D_Inv_Reading_spec(old(self).last), " +
      "// D-Inv Contracts::Band, state variable band data_inv::Contracts::D_Inv_Band_spec(old(self).band), " +
      "// D-Inv Contracts::Same, state variable same data_inv::Contracts::D_Inv_Same_spec(old(self).same), // END MARKER NOTIFY REQUIRES"), prod)
    assert(prod.contains("// D-Inv Contracts::Same, state variable same data_inv::Contracts::D_Inv_Same_spec(final(self).same), // END MARKER NOTIFY ENSURES"), prod)
    // without a GUMBO subclause: the in ports and the out data port, no state, notify placeholders
    val cons = squash(app(contractCrates, "consumer_consumer"))
    assert(cons.contains("// BEGIN MARKER TIME TRIGGERED REQUIRES // D-Inv Contracts::Reading, in port reading data_inv::Contracts::D_Inv_Reading_spec(old(api).reading), " +
      "// D-Inv Contracts::Temps, in port temps data_inv::Contracts::D_Inv_Temps_spec(old(api).temps), " +
      "// D-Inv Contracts::Temp, out port setting data_inv::Contracts::D_Inv_Temp_spec(old(api).setting), // END MARKER TIME TRIGGERED REQUIRES"), cons)
    assert(cons.contains("final(api).setting_put, // D-Inv Contracts::Temp::Bounds, out port setting data_inv::Contracts::Temp_Bounds_spec(final(api).setting), " +
      "// D-Inv Contracts::Temp, out port setting data_inv::Contracts::D_Inv_Temp_spec(final(api).setting), // END MARKER INITIALIZATION ENSURES"), cons)
    assert(cons.contains("requires // PLACEHOLDER MARKER NOTIFY REQUIRES ensures // PLACEHOLDER MARKER NOTIFY ENSURES"), cons)
  }

  // B1 (plan step 4): an in port's integration assume is also a compute `requires` on its ghost
  // state, after the AADL requirement and before the D-Inv clauses
  "contracts: an in port's integration assume is a compute requires (B1)" in {
    val watch = squash(app(contractCrates, "watcher_watcher"))
    val b1 = "(old(api).alarm.is_none() || // assume HotAlarm old(api).alarm.unwrap().degrees >= 30i32)"
    assert(watch.contains(b1), watch)
    val start = watch.indexOf("// BEGIN MARKER TIME TRIGGERED REQUIRES")
    val iAadl = watch.indexOf("old(api).alarm_alert.is_none()", start)
    val iB1 = watch.indexOf(b1, start)
    val iDInv = watch.indexOf("// D-Inv Contracts::Temp, state variable seen", start)
    assert(start >= 0 && iAadl > start && iB1 > iAadl && iDInv > iB1, watch)
  }

  "contracts: the R2U2 verdict handler keeps the D-Inv of state and in ports" in {
    val mon = squash(contractCrates / "watcher_watcher" / "src" / "component" / "r2u2_monitor.rs")
    assert(mon.contains("verdict: Option<bool>) requires // D-Inv Contracts::Temp, state variable seen data_inv::Contracts::D_Inv_Temp_spec(old(self).seen), " +
      "// D-Inv Contracts::Temp, in port alarm data_inv::Contracts::D_Inv_Guard_Temp_spec(old(api).alarm), ensures"), mon)
    assert(mon.contains("// D-Inv Contracts::Temp, state variable seen data_inv::Contracts::D_Inv_Temp_spec(final(self).seen), " +
      "// D-Inv Contracts::Temp, in port alarm data_inv::Contracts::D_Inv_Guard_Temp_spec(final(api).alarm), {"), mon)
  }

  "contracts: components that mention a D-Inv depend on data_inv, in the GUMBO CARGO DEPENDENCIES region" in {
    for (c <- Seq("producer_producer", "consumer_consumer", "watcher_watcher")) {
      val cargo = squash(contractCrates / c / "Cargo.toml")
      assert(cargo.contains("""# BEGIN MARKER GUMBO CARGO DEPENDENCIES data_inv = { path = "../data_inv" } data_inv_exec = { path = "../data_inv_exec" } # END MARKER GUMBO CARGO DEPENDENCIES"""), s"$c: $cargo")
    }
  }

  "contracts: regeneration keeps the regions current, and adds the region to an old manifest (plan step 7)" in {
    val out = scratch / "contracts-regen"
    val first = runCodegen(dir = modelDir / "sysml-contracts", packageName = "dic3", out = out)
    assert(!first.hasError, s"codegen failed: ${first.errors}")
    val crates = out / "microkit" / "crates"
    // a stale clause inside a region is replaced
    val prod = app(crates, "producer_producer")
    prod.writeOver(String(prod.read.value.replace("D_Inv_Temp_spec(old(api).setting)", "true")))
    val again = runCodegen(dir = modelDir / "sysml-contracts", packageName = "dic3", out = out, clean = false)
    assert(!again.hasError, s"regeneration failed: ${again.errors}")
    assert(prod.read.value.contains("D_Inv_Temp_spec(old(api).setting)"), "the region was not regenerated")
    // a manifest written before step 3 has no region
    val cargo = crates / "consumer_consumer" / "Cargo.toml"
    cargo.writeOver(String(cargo.read.value.replaceAll("(?s)# BEGIN MARKER GUMBO CARGO DEPENDENCIES.*# END MARKER GUMBO CARGO DEPENDENCIES\n", "")))
    val old = runCodegen(dir = modelDir / "sysml-contracts", packageName = "dic3", out = out, clean = false)
    assert(!old.hasError, s"migration failed: ${old.errors}")
    assert(old.warnings.elements.exists(m => m.text.value.contains("Migrated") && m.text.value.contains("MARKER GUMBO CARGO DEPENDENCIES")),
      s"no migration warning: ${old.warnings}")
    val fixme = crates / "consumer_consumer" / "Cargo.toml_fixme"
    assert(!fixme.exists, "a Cargo.toml_fixme was written")
    assert(squash(cargo).contains("""# BEGIN MARKER GUMBO CARGO DEPENDENCIES data_inv = { path = "../data_inv" } data_inv_exec = { path = "../data_inv_exec" } # END MARKER GUMBO CARGO DEPENDENCIES"""),
      cargo.read.value)
    // a dependency the user added by hand, unlike the region's (an identical entry moves into the region,
    // plan step 8a), would be declared twice: an error naming the line, no _fixme
    cargo.writeOver(String(cargo.read.value.replaceAll("(?s)# BEGIN MARKER GUMBO CARGO DEPENDENCIES.*# END MARKER GUMBO CARGO DEPENDENCIES\n", "")
      .replace("[dependencies]\n", "[dependencies]\ndata_inv = { path = \"../../data_inv\" }\n")))
    val hand = runCodegen(dir = modelDir / "sysml-contracts", packageName = "dic3", out = out, clean = false)
    assert(hand.errors.elements.exists(m => m.text.value.contains("declares `data_inv` by hand")), s"no duplicate-key error: ${hand.errors}")
    assert(!fixme.exists, "a Cargo.toml_fixme was written")
  }

  "writer: a region that went back to a placeholder loses its stale block (Codex step 3 review)" in {
    import org.sireum.hamr.codegen.common.containers.Marker
    import org.sireum.hamr.codegen.common.util.ResourceUtil
    val f = scratch / "demote" / "x.rs"
    f.up.mkdirAll()
    f.writeOver(String("a\n// BEGIN MARKER X\nstale clause\n// END MARKER X\nb\n"))
    val placeholder = Marker.createSlashPlaceholderMarker("MARKER X")
    val reporter = Reporter.create
    CodeGen.writeOutResources(ISZ(ResourceUtil.createResourceWithMarkersI(path = f.value, isDatatype = F, skipConsistencyChecks = T,
      content = st"""a
                    |// PLACEHOLDER MARKER X
                    |b
                    |""", markers = ISZ(placeholder), invertMarkers = F, overwrite = F)), reporter)
    assert(!reporter.hasError, s"${reporter.errors}")
    assert(f.read.value == "a\n// PLACEHOLDER MARKER X\nb\n", f.read.value)
    // and back: the placeholder is promoted to the block
    val block = Marker.createSlashMarker("MARKER X")
    CodeGen.writeOutResources(ISZ(ResourceUtil.createResourceWithMarkersI(path = f.value, isDatatype = F, skipConsistencyChecks = T,
      content = st"""a
                    |// BEGIN MARKER X
                    |new clause
                    |// END MARKER X
                    |b
                    |""", markers = ISZ(block), invertMarkers = F, overwrite = F)), reporter)
    assert(!reporter.hasError, s"${reporter.errors}")
    assert(f.read.value == "a\n// BEGIN MARKER X\nnew clause\n// END MARKER X\nb\n", f.read.value)
  }

  // write `content` with `markers` over `existing` at f; (reporter, the file afterwards)
  def writeOver(f: Os.Path, existing: Predef.String, content: Predef.String,
                markers: ISZ[org.sireum.hamr.codegen.common.containers.Marker]): (Reporter, Predef.String) = {
    import org.sireum.hamr.codegen.common.util.ResourceUtil
    f.up.mkdirAll()
    f.writeOver(String(existing))
    val reporter = Reporter.create
    CodeGen.writeOutResources(ISZ(ResourceUtil.createResourceWithMarkersI(path = f.value, isDatatype = F,
      skipConsistencyChecks = T, content = st"${String(content)}", markers = markers, invertMarkers = F,
      overwrite = F)), reporter)
    (reporter, f.read.value)
  }

  // Codex step 3 implementation review
  "writer: XML regions demote and promote too" in {
    import org.sireum.hamr.codegen.common.containers.Marker
    val f = scratch / "demote" / "x.xml"
    val (r1, t1) = writeOver(f, "a\n<!-- BEGIN MARKER X -->\nstale\n<!-- END MARKER X -->\nb\n",
      "a\n<!-- PLACEHOLDER MARKER X -->\nb\n", ISZ(org.sireum.hamr.codegen.common.containers.PlaceholderMarker(String("MARKER X"), String("<!--"), Some(String("-->")))))
    assert(!r1.hasError && t1 == "a\n<!-- PLACEHOLDER MARKER X -->\nb\n", s"${r1.errors}\n$t1")
    val (r2, t2) = writeOver(f, t1, "a\n<!-- BEGIN MARKER X -->\nnew\n<!-- END MARKER X -->\nb\n",
      ISZ(Marker.createXmlMarker("MARKER X")))
    assert(!r2.hasError && t2 == "a\n<!-- BEGIN MARKER X -->\nnew\n<!-- END MARKER X -->\nb\n", s"${r2.errors}\n$t2")
  }

  "writer: a block without its end marker is an error, and the file is left alone" in {
    import org.sireum.hamr.codegen.common.containers.Marker
    val f = scratch / "demote" / "open.rs"
    val placeholder = Marker.createSlashPlaceholderMarker("MARKER X")
    // the file ends inside the block
    val open = "a\n// BEGIN MARKER X\nstale\n"
    val (r1, t1) = writeOver(f, open, "a\n// PLACEHOLDER MARKER X\n", ISZ(placeholder))
    assert(r1.hasError && t1 == open, s"${r1.errors}\n$t1")
    // another marker before the end
    val nested = "a\n// BEGIN MARKER X\nstale\n// BEGIN MARKER Y\ny\n// END MARKER Y\n"
    val (r2, t2) = writeOver(f, nested, "a\n// PLACEHOLDER MARKER X\n// BEGIN MARKER Y\nnew\n// END MARKER Y\n",
      ISZ(placeholder, Marker.createSlashMarker("MARKER Y")))
    assert(r2.hasError && t2 == nested, s"${r2.errors}\n$t2")
  }

  // `make verus` in a crate, keeping target/ for the next run on the same crate
  def verus(crate: Os.Path): (Boolean, Predef.String) = {
    val r = proc"make verus".at(crate).run()
    (r.ok, s"${r.out}\n${r.err}")
  }

  def edit(f: Os.Path, from: Predef.String, to: Predef.String): Unit = {
    val text = f.read.value
    assert(text.contains(from), s"$from is not in $f")
    f.writeOver(String(text.replace(from, to)))
  }

  // A generated initialize stub without its default puts (O3, revised 2026-12-24), so that a
  // hand-written body's puts aren't overwritten by them
  def dropDefaultPuts(f: Os.Path): Unit = {
    val lines = f.read.value.split("\n", -1).toSeq
    var kept = Vector[Predef.String]()
    var dropped = 0
    var i = 0
    while (i < lines.size) {
      if (lines(i).trim.startsWith("// TODO: the type's default, not an initial value from the model")) {
        i += 1
        if (i < lines.size && lines(i).trim.startsWith("proof { data_inv::")) i += 1
        assert(i < lines.size && lines(i).trim.startsWith("api.put_"), s"$f: no put after a default's TODO")
        i += 1
        dropped += 1
      } else {
        kept :+= lines(i)
        i += 1
      }
    }
    assert(dropped > 0, s"$f has no default put")
    f.writeOver(String(kept.mkString("\n")))
  }

  // Hand-written producer and consumer bodies that keep every contract (plan steps 3-5): they
  // replace the generated stubs' default puts (O3) by the values Verus and the GUMBOX harness
  // need.  Returns the producer's app text.
  def writeComponentBodies(crates: Os.Path): Predef.String = {
    val prod = app(crates, "producer_producer")
    dropDefaultPuts(prod)
    // initialize sets the state variable and puts the out data ports (the array via its witness)
    edit(prod, "log_info(\"initialize entrypoint invoked\");",
      """self.last = Contracts::Reading { t: Contracts::Temp { degrees: 1i32 }, count: 0i32 };
        |      self.band = Contracts::Band { low: Contracts::Temp { degrees: 60i32 }, high: Contracts::Temp { degrees: 70i32 }, r: Contracts::Ratio { d: 50u32 } };
        |      self.same = Contracts::Same { x: 3i32, y: 3i32 };
        |      api.put_reading(Contracts::Reading { t: Contracts::Temp { degrees: 1i32 }, count: 1i32 });
        |      proof { data_inv::Contracts::lemma_Temps_witness_inv(); }
        |      api.put_temps(Contracts::Temps_default());""".stripMargin)
    // compute puts no out data port (their D-Inv carries over) and forwards a getter's value
    edit(prod, "log_info(\"compute entrypoint invoked\");",
      """let s = read_setting(api);
        |      if s.degrees >= 30i32 { api.put_alarm(s); }""".stripMargin)
    // a helper gets the D-Inv from the getter
    edit(prod, "// PLACEHOLDER MARKER GUMBO METHODS",
      """pub fn read_setting<API: producer_producer_Full_Api>(api: &mut producer_producer_Application_Api<API>) -> (r: Contracts::Temp)
        |    ensures
        |      data_inv::Contracts::Temp_Bounds_spec(r),
        |      // a helper holding `&mut api` must keep the out data ports (or their D-Inv): compute
        |      // re-establishes their D-Inv at exit
        |      final(api).reading == old(api).reading,
        |      final(api).temps == old(api).temps,
        |  {
        |    api.get_setting()
        |  }
        |
        |  // PLACEHOLDER MARKER GUMBO METHODS""".stripMargin)
    val good = prod.read.value

    val cons = app(crates, "consumer_consumer")
    dropDefaultPuts(cons)
    edit(cons, "log_info(\"initialize entrypoint invoked\");", "api.put_setting(Contracts::Temp { degrees: 20i32 });")
    edit(cons, "log_info(\"compute entrypoint invoked\");",
      """let r = api.get_reading();
        |      assert(r.count <= 3i32);
        |      let t = api.get_temps();
        |      assert(data_inv::Contracts::Temp_Bounds_spec(t[0]));""".stripMargin)
    good
  }

  "Verus: components that keep the D-Inv verify; a bad put, state or notify does not" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratch / "contracts-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)

    val prod = app(crates, "producer_producer")
    val good = writeComponentBodies(crates)

    try {
      val (consOk, consOut) = verus(crates / "consumer_consumer")
      assert(consOk, s"the consumer does not verify:\n$consOut")
      val (prodOk, prodOut) = verus(crates / "producer_producer")
      assert(prodOk, s"the producer does not verify:\n$prodOut")

      // a put of a value that breaks a clause: the error names the clause
      prod.writeOver(String(good.replace("if s.degrees >= 30i32 { api.put_alarm(s); }",
        "api.put_alarm(Contracts::Temp { degrees: 500i32 });")))
      val (putOk, putOut) = verus(crates / "producer_producer")
      assert(!putOk && putOut.contains("Temp_Bounds_spec"), s"a bad put verified:\n$putOut")

      // compute leaves the state variable outside its D-Inv
      prod.writeOver(String(good.replace("if s.degrees >= 30i32 { api.put_alarm(s); }",
        "self.last = Contracts::Reading { t: Contracts::Temp { degrees: 1i32 }, count: 3i32 }; self.last.t = Contracts::Temp { degrees: 900i32 };")))
      val (stateOk, stateOut) = verus(crates / "producer_producer")
      assert(!stateOk && stateOut.contains("postcondition not satisfied") && stateOut.contains("final(self).last"), s"a bad state verified:\n$stateOut")

      // notify breaks the state variable between dispatches (Codex step 3 review)
      prod.writeOver(String(good.replace("// this method is called when the monitor does not handle the passed in channel",
        "self.last = Contracts::Reading { t: Contracts::Temp { degrees: 1i32 }, count: 9i32 };")))
      val (notifyOk, notifyOut) = verus(crates / "producer_producer")
      assert(!notifyOk && notifyOut.contains("postcondition not satisfied") && notifyOut.contains("final(self).last"), s"a bad notify verified:\n$notifyOut")

      // initialize that meets its GUMBO guarantee (count == 0) but not the nested Temp's D-Inv
      // (Codex step 3 implementation review: fails only because of the D-Inv)
      prod.writeOver(String(good.replace(
        "self.last = Contracts::Reading { t: Contracts::Temp { degrees: 1i32 }, count: 0i32 };",
        "self.last = Contracts::Reading { t: Contracts::Temp { degrees: 900i32 }, count: 0i32 };")))
      val (initOk, initOut) = verus(crates / "producer_producer")
      assert(!initOk && initOut.contains("postcondition not satisfied") && initOut.contains("final(self).last") &&
        !initOut.contains("final(self).last.count == 0i32"), s"an initialize that breaks the D-Inv verified:\n$initOut")
    } finally {
      crates.up.removeAll()
    }
  }

  // Codex step 3 implementation review: the R2U2 verdict handler keeps the state variable's
  // D-Inv.  The crate's spec.bin comes from r2u2_cli; an empty one stands in (make -o), since
  // only verification runs here.
  "Verus: the R2U2 verdict handler must keep the state variable's D-Inv; compute has B1's requires" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratch / "watcher-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    val crate = crates / "watcher_watcher"
    val spec = crate / "src" / "component" / "spec.bin"
    spec.writeOver(String(""))
    val watcherApp = app(crates, "watcher_watcher")
    edit(watcherApp, "log_info(\"initialize entrypoint invoked\");",
      "self.seen = Contracts::Temp { degrees: 0i32 };")
    // B1 (plan step 4): without calling the getter, compute knows the in port's integration assume
    edit(watcherApp, "let alarm = api.get_alarm();", "")
    edit(watcherApp, "log_info(\"compute entrypoint invoked\");",
      "assert(api.alarm.is_none() || api.alarm.unwrap().degrees >= 30i32);")
    def run(): (Boolean, Predef.String) = {
      val r = Os.proc(ISZ[String]("make", "-o", "src/component/spec.bin", "-o", "r2u2_cli", "verus")).at(crate).run()
      (r.ok, s"${r.out}\n${r.err}")
    }
    try {
      val (ok, out) = run()
      assert(ok, s"the watcher does not verify:\n$out")
      edit(crate / "src" / "component" / "r2u2_monitor.rs", "// Optional implementation placeholder for handling R2U2 verdicts.",
        "self.seen = Contracts::Temp { degrees: 900i32 };")
      val (badOk, badOut) = run()
      assert(!badOk && badOut.contains("postcondition not satisfied") && badOut.contains("final(self).seen"),
        s"a verdict handler that breaks the state variable verified:\n$badOut")
    } finally {
      crates.up.removeAll()
    }
  }

  // ---- Rust GUMBOX with data invariants (plan step 5) ----

  lazy val execCheckers: Predef.String = squash(contractCrates / "data_inv_exec" / "src" / "Contracts.rs")

  "GUMBOX: verified exec checkers short-circuit and compute in i128" in {
    assert(execCheckers.contains("pub fn Temp_Bounds(value: data::Contracts::Temp) -> (r: bool) ensures r == data_inv::Contracts::Temp_Bounds_spec(value), { " +
      "(((value.degrees as i128) >= -128i128) && ((value.degrees as i128) <= 134i128)) }"), execCheckers)
    // the guard protects the division only because && short-circuits (O6)
    assert(execCheckers.contains("(((value.d as i128) == 0i128) || ((100i128 / (value.d as i128)) >= 1i128))"), execCheckers)
    assert(execCheckers.contains("pub fn D_Inv_Band(value: data::Contracts::Band) -> (r: bool) ensures r == data_inv::Contracts::D_Inv_Band_spec(value), { " +
      "Band_Ordered(value) && crate::Contracts::D_Inv_Temp(value.low) && crate::Contracts::D_Inv_Temp(value.high) && crate::Contracts::D_Inv_Ratio(value.r) }"), execCheckers)
    // an array: a loop whose invariant is the spec's element quantifier
    assert(execCheckers.contains("forall|j: int| 0 <= j < i ==> data_inv::Contracts::D_Inv_Temp_spec(#[trigger] value[j])"), execCheckers)
    assert((contractsRun._2 / "system.mk").read.value.contains("make -C ${CRATES_DIR}/data_inv_exec verus"), "the system verus target does not verify data_inv_exec")
  }

  "Verus: the checkers equal their specs; without the short-circuit the guarded division doesn't verify" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratch / "exec-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    try {
      val (ok, out) = verus(crates / "data_inv_exec")
      assert(ok, s"data_inv_exec does not verify:\n$out")
      edit(crates / "data_inv_exec" / "src" / "Contracts.rs",
        "((value.d as i128) == 0i128) || ((100i128", "((value.d as i128) == 0i128) | ((100i128")
      val (badOk, badOut) = verus(crates / "data_inv_exec")
      assert(!badOk && badOut.contains("division by zero"), s"an unguarded division verified:\n$badOut")
    } finally {
      crates.up.removeAll()
    }
  }

  "GUMBOX: D-Inv first, as an early return; the state variables' apart from CEP-Pre" in {
    val prod = squash(contractCrates / "producer_producer" / "src" / "bridge" / "producer_producer_GUMBOX.rs")
    assert(prod.contains("// D-Inv-Guard: Datatype invariants for the types associated with producer's state variables and outgoing ports " +
      "if !(data_inv_exec::Contracts::D_Inv_Band(band) && data_inv_exec::Contracts::D_Inv_Reading(last) && data_inv_exec::Contracts::D_Inv_Same(same) && " +
      "data_inv_exec::Contracts::D_Inv_Guard_Temp(api_alarm) && data_inv_exec::Contracts::D_Inv_Reading(api_reading) && " +
      "data_inv_exec::Contracts::D_Inv_Temps(api_temps)) { return false; }"), prod)
    // CEP-Pre: the in ports only
    assert(prod.contains("// D-Inv-Guard: Datatype invariants for the types associated with producer's incoming ports " +
      "if !(data_inv_exec::Contracts::D_Inv_Temp(api_setting)) { return false; }"), prod)
    assert(prod.contains("pub fn compute_CEP_Pre_State_DInv( In_band: Contracts::Band, In_last: Contracts::Reading, In_same: Contracts::Same) -> bool { " +
      "data_inv_exec::Contracts::D_Inv_Band(In_band) && data_inv_exec::Contracts::D_Inv_Reading(In_last) && data_inv_exec::Contracts::D_Inv_Same(In_same) }"), prod)
    // the observers' gate: in ports and pre-state together (implementation review)
    assert(prod.contains("pub fn compute_CEP_Pre_Inputs_DInv( In_band: Contracts::Band, In_last: Contracts::Reading, In_same: Contracts::Same, api_setting: Contracts::Temp) -> bool { "), prod)
    val cbs = squash(contractCrates / "producer_producer" / "src" / "test" / "util" / "cb_apis.rs")
    // taken from initialize: a failure; generated: a rejection
    assert(cbs.contains("if !GUMBOX::compute_CEP_Pre_State_DInv(In_band, In_last, In_same) { return HarnessResult::FailedPostcondition("), cbs)
    // (plan step 7: rejected with the reason when the companion names one)
    assert(cbs.contains("if !GUMBOX::compute_CEP_Pre_State_DInv(In_band, In_last, In_same) { if let Some((what, f)) = GUMBOX::compute_CEP_Pre_State_DInv_failure(In_band, In_last, In_same) { " +
      "return HarnessResult::RejectedDInv(format!(\"Precondition failed: {} breaks {}\", what, f.without_indices())); } " +
      "return HarnessResult::RejectedPrecondition(\"Precondition failed: a state variable breaks its data invariant\".to_string()); }"), cbs)
    val cons = squash(contractCrates / "consumer_consumer" / "src" / "bridge" / "consumer_consumer_GUMBOX.rs")
    assert(cons.contains("if !(data_inv_exec::Contracts::D_Inv_Reading(api_reading) && data_inv_exec::Contracts::D_Inv_Temps(api_temps)) { return false; }"), cons)
  }

  "GUMBOX: the default generators produce values that satisfy the D-Inv, without filtering" in {
    val gen = squash(contractCrates / "producer_producer" / "src" / "test" / "util" / "generators.rs")
    // bounds, then a failing value becomes the witness (never filtered: implementation review)
    assert(gen.contains("Contracts_Temp_strategy_cust( (-128i32..=134i32) ) .prop_map(|v| if data_inv_exec::Contracts::D_Inv_Temp(v) { v } else { Contracts::Temp_WITNESS })"), gen)
    assert(!gen.contains("prop_filter"), gen)
    // nested bounds tightened through the relation low <= high (temp-control's SetPoint shape),
    // and a violated ordering swapped
    assert(gen.contains("Contracts_Band_strategy_cust( Contracts_Temp_strategy_cust( (50i32..=110i32) ), Contracts_Temp_strategy_cust( (50i32..=110i32) ), Contracts_Ratio_strategy_default() )"), gen)
    assert(gen.contains("if (v.low.degrees as i128) > (v.high.degrees as i128) { let t = v.low.degrees; v.low.degrees = v.high.degrees as i32; v.high.degrees = t as i32; }"), gen)
    // an equality between full-range fields: one side copied to the other
    assert(gen.contains("v.y = v.x as i32;"), gen)
    // a disjunct not recognized: the generator says what it covers
    assert(gen.contains("// note: this covers only the alternatives of Contracts::Ratio's invariants that codegen recognized;"), gen)
    // a clause not (completely) recognized: a failing value becomes the witness
    val wgen = squash(witnessRun._2 / "crates" / "consumer_consumer" / "src" / "test" / "util" / "generators.rs")
    assert(wgen.contains(".prop_map(|v| if data_inv_exec::Witness::D_Inv_Range(v) { v } else { Witness::Range_WITNESS })"), wgen)
  }

  "Cargo: a checker evaluates both sides of a guarded division on the host" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "exec-host" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    val lib = crates / "data_inv_exec" / "src" / "lib.rs"
    lib.writeOver(String(lib.read.value +
      """
        |#[cfg(test)]
        |mod both_sides {
        |  use data::Contracts::{Ratio, Same};
        |  #[test]
        |  fn checkers() {
        |    assert!(crate::Contracts::D_Inv_Ratio(Ratio { d: 0 }));
        |    assert!(crate::Contracts::D_Inv_Ratio(Ratio { d: 50 }));
        |    assert!(!crate::Contracts::D_Inv_Ratio(Ratio { d: 200 }));
        |    assert!(crate::Contracts::D_Inv_Same(Same { x: i32::MIN, y: i32::MIN }));
        |    assert!(!crate::Contracts::D_Inv_Same(Same { x: 1, y: 2 }));
        |  }
        |}
        |""".stripMargin))
    try {
      val r = Os.proc(ISZ[String]("cargo", "test")).at(crates / "data_inv_exec").env(ISZ[(String, String)]((String("RUSTC_BOOTSTRAP"), String("1")))).run()
      assert(r.ok && s"${r.out}${r.err}".contains("test both_sides::checkers ... ok"), s"cargo test in data_inv_exec failed:\n${r.out}\n${r.err}")
    } finally {
      crates.up.removeAll()
    }
  }

  "Cargo: the generated GUMBOX tests pass (no rejection exhaustion)" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "gumbox-test" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    writeComponentBodies(crates)
    try {
      for (c <- Seq("producer_producer", "consumer_consumer")) {
        val r = proc"make test".at(crates / c).run()
        assert(r.ok, s"make test in $c failed:\n${r.out}\n${r.err}")
      }
    } finally {
      crates.up.removeAll()
    }
  }

  "GUMBOX (plan step 7): the harness names the value, clause and field that break a D-Inv" in {
    val lib = (contractCrates / "data_inv_exec" / "src" / "lib.rs").read.value
    assert(lib.contains("pub struct DInvFailure {") && lib.contains("impl core::fmt::Display for DInvFailure"), lib)
    // flattened through the nested types: Band's own clause, then its fields' (static paths)
    assert(execCheckers.contains("pub fn D_Inv_Failure_Band(value: data::Contracts::Band) -> (r: Option<crate::DInvFailure>) { " +
      "if !crate::Contracts::Band_Ordered(value) { return Some(crate::DInvFailure { clause: \"Contracts::Band::Ordered\", field: \"\", index: [0, 0, 0, 0], depth: 0 }); } " +
      "if !crate::Contracts::Temp_Bounds(value.low) { return Some(crate::DInvFailure { clause: \"Contracts::Temp::Bounds\", field: \"low\", index: [0, 0, 0, 0], depth: 0 }); }"), execCheckers)
    // an array: a loop that records the index
    assert(execCheckers.contains("if !crate::Contracts::Temp_Bounds(value[i0]) { return Some(crate::DInvFailure { clause: \"Contracts::Temp::Bounds\", field: \"[]\", index: [i0, 0, 0, 0], depth: 1 }); }"), execCheckers)
    val prod = squash(contractCrates / "producer_producer" / "src" / "bridge" / "producer_producer_GUMBOX.rs")
    assert(prod.contains("pub fn compute_CEP_Post_DInv_failure(") &&
      prod.contains("if let Some(f) = data_inv_exec::Contracts::D_Inv_Failure_Band(band) { return Some((\"state variable band\", f)); }") &&
      prod.contains("if let Some(v) = api_alarm { if let Some(f) = data_inv_exec::Contracts::D_Inv_Failure_Temp(v) { return Some((\"out port alarm\", f)); } }"), prod)
    val cbs = squash(contractCrates / "producer_producer" / "src" / "test" / "util" / "cb_apis.rs")
    assert(cbs.contains("RejectedDInv(String),"), cbs)
    assert(cbs.contains("Some((what, f)) => format!(\"Postcondition failed: {} breaks {}\", what, f),"), cbs)
    // generated inputs and state: rejected with the reason (without indices), which the macros pass to proptest
    assert(cbs.contains("if let Some((what, f)) = GUMBOX::compute_CEP_Pre_State_DInv_failure(In_band, In_last, In_same) { " +
      "return HarnessResult::RejectedDInv(format!(\"Precondition failed: {} breaks {}\", what, f.without_indices())); }"), cbs)
    assert(cbs.contains("HarnessResult::RejectedDInv(reason) => { return Err(proptest::test_runner::TestCaseError::reject(reason)) }"), cbs)
    // the user's guide to these messages and to --expand-errors, regenerated for existing projects
    val readme = (contractCrates / "data_inv" / "README.md").read.value
    assert(readme.contains("--expand-errors --multiple-errors 10") && readme.contains("D_Inv_Failure_<T>"), readme)
  }

  "Cargo (plan step 7): D_Inv_Failure names the clause, field and index, and fails exactly when the checker does" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "failure-host" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    val lib = crates / "data_inv_exec" / "src" / "lib.rs"
    lib.writeOver(String(lib.read.value +
      """
        |#[cfg(test)]
        |mod failures {
        |  use data::Contracts::{Band, Ratio, Temp};
        |  fn t(d: i32) -> Temp { Temp { degrees: d } }
        |  fn band(lo: i32, hi: i32, d: u32) -> Band { Band { low: t(lo), high: t(hi), r: Ratio { d: d } } }
        |  #[test]
        |  fn names() {
        |    assert!(crate::Contracts::D_Inv_Failure_Band(band(60, 70, 50)).is_none());
        |    let own = crate::Contracts::D_Inv_Failure_Band(band(40, 70, 50)).unwrap();
        |    assert_eq!(format!("{}", own), "the data invariant Contracts::Band::Ordered");
        |    let field = crate::Contracts::D_Inv_Failure_Band(band(60, 70, 200)).unwrap();
        |    assert_eq!(format!("{}", field), "the data invariant Contracts::Ratio::Guarded (field r)");
        |    let elem = crate::Contracts::D_Inv_Failure_Temps([t(1), t(500)]).unwrap();
        |    assert_eq!(format!("{}", elem), "the data invariant Contracts::Temp::Bounds (field [1])");
        |    assert_eq!(format!("{}", elem.without_indices()), "the data invariant Contracts::Temp::Bounds (field [])");
        |  }
        |  #[test]
        |  fn agree() {
        |    for lo in [-200, -128, 40, 50, 60, 110, 134, 135] {
        |      for hi in [-200, 40, 60, 110, 111, 134, 135] {
        |        for d in [0u32, 1, 50, 100, 101, 200, u32::MAX] {
        |          let b = band(lo, hi, d);
        |          assert_eq!(crate::Contracts::D_Inv_Band(b), crate::Contracts::D_Inv_Failure_Band(b).is_none());
        |          let ts = [t(lo), t(hi)];
        |          assert_eq!(crate::Contracts::D_Inv_Temps(ts), crate::Contracts::D_Inv_Failure_Temps(ts).is_none());
        |        }
        |      }
        |    }
        |  }
        |}
        |""".stripMargin))
    try {
      val r = Os.proc(ISZ[String]("cargo", "test")).at(crates / "data_inv_exec").env(ISZ[(String, String)]((String("RUSTC_BOOTSTRAP"), String("1")))).run()
      val out = s"${r.out}${r.err}"
      assert(r.ok && out.contains("test failures::names ... ok") && out.contains("test failures::agree ... ok"), s"cargo test in data_inv_exec failed:\n$out")
    } finally {
      crates.up.removeAll()
    }
  }

  "Cargo (plan step 7): a GUMBOX test that catches a bad output names it" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "gumbox-bad" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    writeComponentBodies(crates)
    // compute puts an alarm outside Temp's Bounds (Verus would reject this; the test catches it)
    edit(app(crates, "producer_producer"), "if s.degrees >= 30i32 { api.put_alarm(s); }", "api.put_alarm(Contracts::Temp { degrees: 500i32 });")
    try {
      val r = proc"make test".at(crates / "producer_producer").run()
      val out = s"${r.out}\n${r.err}"
      assert(!r.ok && out.contains("Postcondition failed: out port alarm breaks the data invariant Contracts::Temp::Bounds"), out)
    } finally {
      crates.up.removeAll()
    }
  }

  "Cargo (plan step 7 implementation review): a bad state from initialize is a named failure, not a rejection" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "gumbox-bad-init" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    writeComponentBodies(crates)
    // initialize leaves band below Ordered's low bound; the compute tests that take their state
    // from initialize must fail on it too, not reject it as a bad generated state
    edit(app(crates, "producer_producer"), "low: Contracts::Temp { degrees: 60i32 }", "low: Contracts::Temp { degrees: 40i32 }")
    try {
      val r = proc"make test".at(crates / "producer_producer").run()
      val out = s"${r.out}\n${r.err}"
      assert(!r.ok && out.contains("Postcondition failed: state variable band breaks the data invariant Contracts::Band::Ordered"), out)
      assert(!out.contains("Too many global rejects") && !out.contains("Precondition failed: state variable band"), out)
    } finally {
      crates.up.removeAll()
    }
  }

  "data invariants a checker can't (yet) be generated for are positioned codegen errors" in {
    val r = runCodegen(dir = modelDir / "sysml-unsupported", packageName = "diu", out = scratch / "unsupported")
    val errs = r.errors.elements.filter(m => m.text.value.contains("can't be checked at run time yet"))
    for (what <- Seq("Halves of Unsupported::SignedDiv", "Product of Unsupported::BigMul", "Same of Unsupported::Pair", "Shifted of Unsupported::Cond")) {
      val e = errs.filter(m => m.text.value.contains(what))
      assert(e.size == 1 && e(0).posOpt.nonEmpty, s"expected one positioned error for $what: $errs")
    }
    assert(errs.exists(m => m.text.value.contains("signed division")), s"$errs")
    assert(errs.exists(m => m.text.value.contains("128-bit")), s"$errs")
    assert(errs.exists(m => m.text.value.contains("equality of records")), s"$errs")
    assert(errs.exists(m => m.text.value.contains("integer-valued conditional")), s"$errs")
  }

  // ---- plan step 6: data invariants in the system VCs ----

  lazy val sysvcRun: (Reporter, Os.Path) = {
    val out = scratch / "sysvc"
    val r = runCodegen(dir = modelDir / "sysml-sysvc", packageName = "dis", out = out, userLand = true)
    (r, out / "microkit" / "crates")
  }

  lazy val sysProof: Os.Path = {
    val (r, crates) = sysvcRun
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-sysvc reported errors")
    crates / "sys_nominal_proof"
  }

  // the text of the proof fn `name` in `f`, from its doc comment to its body
  def proofFn(f: Os.Path, name: Predef.String): Predef.String = {
    val text = squash(f)
    val start = text.indexOf(s"pub proof fn $name(")
    assert(start >= 0, s"$name is not in $f")
    val end = text.indexOf("{}", start)
    text.substring(start, end)
  }

  val levelInv: Predef.String = "data_inv::SysVC::D_Inv_Level_spec"
  val levelGuard: Predef.String = "data_inv::SysVC::D_Inv_Guard_Level_spec"

  "sys-VC: every field's D-Inv is an Init-State premise; the proof crate depends on data_inv" in {
    val init = proofFn(sysProof / "src" / "levelloop" / "vc_init.rs", "vc_init_state")
    for (f <- Seq("st.p_lvl", "st.c_env", "st.c_best")) {
      assert(init.contains(s"$levelInv($f)"), init)
    }
    // src's event data port: the guard
    assert(init.contains(s"$levelGuard(st.ext)"), init)
    assert(squash(sysProof / "Cargo.toml").contains("data_inv = { path = \"../data_inv\" }"))
  }

  "sys-VC: a covered component's Next-Assert assumes its D-Inv at pre and has its D-Inv guarantees at post" in {
    val prod = proofFn(sysProof / "src" / "levelloop" / "vc_sequential.rs", "vc_next_assert_task_prod")
    // the out data port: kept (assumed at entry) and established
    assert(prod.contains(s"$levelInv(pre.p_lvl)") && prod.contains(s"$levelInv(post.p_lvl)"), prod)
    val cons = proofFn(sysProof / "src" / "consbest" / "vc_sequential.rs", "vc_next_assert_task_cons")
    for (a <- Seq(s"$levelInv(pre.p_lvl)", s"$levelGuard(pre.ext)", s"$levelInv(pre.c_env)", s"$levelInv(pre.c_best)",
      s"$levelInv(post.c_best)")) {
      assert(cons.contains(a), s"$a: $cons")
    }
    // the in ports are not established by cons
    assert(!cons.contains(s"$levelInv(post.p_lvl)") && !cons.contains(s"$levelInv(post.c_env)"), cons)
    // ConsBest binds no place of prod's: prod's contract, its D-Inv included, is not used (its guarantees
    // hold only when its preconditions did)
    val sparse = proofFn(sysProof / "src" / "consbest" / "vc_sequential.rs", "vc_next_assert_task_prod")
    assert(!sparse.contains("data_inv::"), sparse)
  }

  "sys-VC: an integration VC has the carried value's D-Inv as a premise, next to the sender's guarantee" in {
    val f = sysProof / "src" / "vc_integration.rs"
    val ext = proofFn(f, "vc_integration_src_ext_to_cons_ext")
    assert(ext.contains(s"requires $levelGuard(wire), ensures cons::integration_spec_ExtPositive_assume(wire)"), ext)
    val lvl = proofFn(f, "vc_integration_prod_lvl_to_cons_lvl")
    assert(lvl.contains(s"requires $levelInv(wire), prod::integration_spec_Capped_guarantee(wire), ensures"), lvl)
  }

  "sys-VC: the writers Verus doesn't verify are trusted, in the markers, the ledgers and the Makefile" in {
    val rs = squash(sysProof / "src" / "trusted_assumptions.rs")
    assert(rs.contains("pub proof fn assumed_src_dinv_holds() {}") && rs.contains("- ext: D-Inv of SysVC::Level"), rs)
    assert(rs.contains("pub proof fn assumed_dinv_of_environment_inputs() {}") && rs.contains("- c_env: D-Inv of SysVC::Level"), rs)
    // prod and cons are verified Rust components
    assert(!rs.contains("assumed_prod_") && !rs.contains("assumed_cons_"), rs)
    // no component contract is trusted (src has none), so the headers don't describe any
    assert(!rs.contains("the components below") && rs.contains("The system VCs use the data invariants"), rs)
    assert(squash(sysProof / "src" / "lib.rs").contains("pub mod trusted_assumptions;"))
    val md = squash(sysProof / "TRUSTED_ASSUMPTIONS.md")
    assert(md.contains("## Data invariants") && md.contains("`ext`") && md.contains("`c_env`") &&
      md.contains("`src` is not implemented in Rust, so Verus does not check"), md)
    assert(!md.contains("components below") && md.contains("trust no component's GUMBO contract, only the data invariants below"), md)
    val json = (sysProof / "TRUSTED_ASSUMPTIONS.json").read.value
    assert(json.contains("\"trustedDataInvariants\"") && json.contains("\"writer\": \"environment\""), json)
    // design section 4.6 (Codex's wording): still trusted; the Rust input getters that read ext and c_env
    // count and log a value breaking the invariant when built with DINV_CHECKS=on
    assert(md.contains("**Trusted; optional receive diagnostics available** where a field lists its Rust input getters.") &&
      md.contains("This does not discharge the proof assumption."), md)
    assert("- `ext`: D-Inv of `SysVC::Level` \\(receive diagnostics with `DINV_CHECKS=on`: `[a-z_]+\\.ext`\\)".r.findFirstIn(md).nonEmpty &&
      "- `c_env`: D-Inv of `SysVC::Level` \\(receive diagnostics with `DINV_CHECKS=on`: `[a-z_]+\\.env`\\)".r.findFirstIn(md).nonEmpty, md)
    assert("\"receiveDiagnostics\": \\[\"[a-z_]+\\.ext\"\\]".r.findFirstIn(json).nonEmpty, json)
    val mk = squash(sysProof / "Makefile")
    assert(mk.contains("all: trust-notice verify-witnesses") && mk.contains("levelloop: trust-notice verify-witnesses"), mk)
    assert(mk.contains("data invariants of ext (SysVC::Level): written by src") &&
      mk.contains("data invariants of c_env (SysVC::Level): environment inputs (in ports no component writes); assumed"), mk)
    val (r, _) = sysvcRun
    assert(r.warnings.elements.exists(m => m.text.value.contains("TRUSTS the data invariants of values written by src, environment")),
      s"${r.warnings}")
  }

  // the errors of every `verification results:: N verified, M errors` line Verus printed, summed
  def verusErrors(out: Predef.String): Int =
    "verification results:: \\d+ verified, (\\d+) errors".r.findAllMatchIn(out).map(_.group(1).toInt).sum

  "Verus: the system proof verifies; without a D-Inv premise or the sender's guarantee it doesn't" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratch / "sysvc-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    sysProof.up.copyOverTo(crates)
    val proof = crates / "sys_nominal_proof"
    try {
      val good = proc"make all".at(proof).run()
      assert(good.ok, s"${good.out}\n${good.err}")
      // each premise removed breaks its VC: the Init-State and prod's Next-Assert of LevelLoop hold only
      // by the D-Inv; cons's ExtPositive assume only by it; its Capped assume only by prod's guarantee
      // (the D-Inv's v <= 100 doesn't give v <= 50).  First one at a time: exactly one error, in the
      // file the premise was removed from (Codex step-6 implementation review, P3)
      val removals: ISZ[(Os.Path, Predef.String)] = ISZ(
        (proof / "src" / "levelloop" / "vc_init.rs", s"$levelInv(st.p_lvl),"),
        (proof / "src" / "levelloop" / "vc_sequential.rs", s"$levelInv(post.p_lvl),"),
        (proof / "src" / "vc_integration.rs", s"$levelGuard(wire),"),
        (proof / "src" / "vc_integration.rs", "prod::integration_spec_Capped_guarantee(wire),"))
      for ((f, premise) <- removals) {
        val original = f.read
        edit(f, premise, "")
        val one = proc"make all".at(proof).run()
        val oneOut = s"${one.out}\n${one.err}"
        assert(!one.ok && verusErrors(oneOut) == 1 && oneOut.contains(f.name.value), s"without $premise:\n$oneOut")
        f.writeOver(original)
      }
      // then all four together: four errors, two of them in the property's own VCs
      for ((f, premise) <- removals) edit(f, premise, "")
      val bad = proc"make all".at(proof).run()
      val badOut = s"${bad.out}\n${bad.err}"
      assert(!bad.ok && verusErrors(badOut) == 4, badOut)
      val focus = proc"make levelloop".at(proof).run()
      val focusOut = s"${focus.out}\n${focus.err}"
      assert(!focus.ok && verusErrors(focusOut) == 2, focusOut)
    } finally {
      crates.up.removeAll()
    }
  }

  // ---- the `_failing` companions: which parts of a contract are false (plan 13, R1-R6) ----

  // models/DataInvariants/sysml-failing (see Failing.sysml)
  lazy val failingRun: (Reporter, Os.Path) = {
    val out = scratch / "failing"
    val r = runCodegen(dir = modelDir / "sysml-failing", packageName = "difl", out = out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-failing reported errors")
    (r, out / "microkit")
  }

  lazy val failingCrates: Os.Path = failingRun._2 / "crates"

  def failingGumbox(comp: Predef.String): Os.Path = failingCrates / comp / "src" / "bridge" / s"${comp}_GUMBOX.rs"

  "GUMBOX: `_failing` names a contract's false parts, evaluating what the contract evaluates, and the harness's messages use it" in {
    val sender = squash(failingGumbox("sender_sender"))
    // IEP-Post: the integration guarantees, all evaluated, then IEP-Guar's `&&` chain, which stops at
    // its first false part (divides, guarded by nonZero, is never evaluated after nonZero failed)
    assert(sender.contains(
      "if !I_Guar_Guard_cmd(api_cmd) { failing_names[failing_n] = \"integration guarantee CmdWarm on cmd\"; failing_n += 1; } if failing_n > 0 { return (failing_names, failing_n); } " +
        "if !initialize_nonZero(x) { failing_names[failing_n] = \"guarantee nonZero\"; failing_n += 1; return (failing_names, failing_n); } " +
        "if !initialize_divides(x) { failing_names[failing_n] = \"guarantee divides\"; failing_n += 1; return (failing_names, failing_n); }"), sender)
    // a data invariant stops it before any part, as it stops the contract
    assert(sender.contains("-> ([&'static str; 4], usize) { let mut failing_names: [&'static str; 4] = [\"\"; 4]; let mut failing_n: usize = 0; " +
      "if !(data_inv_exec::Failing::D_Inv_Guard_Temp(api_cmd) && data_inv_exec::Failing::D_Inv_Temp(api_t)) { return (failing_names, failing_n); }"), sender)
    // CEP-Post: every part, in its order, each case as a whole
    assert(sender.contains("if !compute_spec_keepsX_guarantee(In_x, x) { failing_names[failing_n] = \"guarantee keepsX\"; failing_n += 1; } " +
      "if !compute_case_Up(In_count, In_x, count) { failing_names[failing_n] = \"case Up\"; failing_n += 1; } " +
      "if !compute_case_Down(In_count, In_x, count) { failing_names[failing_n] = \"case Down\"; failing_n += 1; } (failing_names, failing_n) }"), sender)
    val receiver = squash(failingGumbox("receiver_receiver"))
    assert(receiver.contains("if !I_Assm_Guard_cmd(api_cmd) { failing_names[failing_n] = \"integration assume CmdCold on cmd\"; failing_n += 1; } " +
      "if !compute_spec_levelPositive_assume(api_level) { failing_names[failing_n] = \"assume levelPositive\"; failing_n += 1; } (failing_names, failing_n) }"), receiver)
    // a contract with no named parts (only a data invariant)
    val plain = squash(failingGumbox("plain_plain"))
    assert(plain.contains("pub fn compute_CEP_Pre_failing(api_t: Failing::Temp) -> ([&'static str; 0], usize) { ([], 0) }"), plain)
    // the harness: a rejection carries the parts' names as its reason, a failure names them
    val cbs = squash(failingCrates / "sender_sender" / "src" / "test" / "util" / "cb_apis.rs")
    assert(cbs.contains("RejectedPrecondition(String),") && cbs.contains("fn failing_message(what: &str, names: &[&'static str], fallback: &str) -> String {"), cbs)
    assert(cbs.contains("return HarnessResult::RejectedPrecondition({ let (names, n) = GUMBOX::compute_CEP_Pre_failing(In_count, In_x); " +
      "self::failing_message(\"Precondition failed\", &names[..n], \"invalid input combination\") });"), cbs)
    assert(cbs.contains("HarnessResult::RejectedPrecondition(reason) => { return Err(proptest::test_runner::TestCaseError::reject(reason)) }"), cbs)
    assert(cbs.contains("HarnessResult::RejectedPrecondition(_) => { unreachable!(\"This branch is infeasible\") }"), cbs)
    assert(cbs.contains("None => { let (names, n) = GUMBOX::compute_CEP_Post_failing(In_count, In_x, count, x, api_cmd, api_level, api_t); " +
      "self::failing_message(\"Postcondition failed\", &names[..n], \"incorrect output behavior\") },"), cbs)
    // the companion's locals are names no parameter has, and the harness's helper is qualified:
    // Odd's state variables are named like them (Codex's implementation review)
    val odd = squash(failingGumbox("odd_odd"))
    assert(odd.contains("let mut failing_names_: [&'static str; 3] = [\"\"; 3]; let mut failing_n_: usize = 0; " +
      "if !initialize_namesZero(failing_names) { failing_names_[failing_n_] = \"guarantee namesZero\"; failing_n_ += 1; return (failing_names_, failing_n_); }"), odd)
    // the combining contracts' own locals don't shadow a state variable named like them (r0)
    val shadow = squash(failingGumbox("shadow_shadow"))
    assert(shadow.contains("let r_0: bool = compute_spec_keeps_guarantee(In_r0, r0); let r_1: bool = compute_spec_set_guarantee(r0); return r_0 && r_1;") &&
      shadow.contains("let r_0: bool = compute_case_Was(In_r0, r0); let r_1: bool = compute_case_Now(In_r0, r0); return r_0 && r_1;"), shadow)
    // a state variable named like its out port's getter: the harness calls its helpers through the
    // module there (name audit F1), and only there
    val getterCbs = squash(failingCrates / "getter_getter" / "src" / "test" / "util" / "cb_apis.rs")
    assert(getterCbs.contains("let get_o = self::get_get_o(); let api_o = self::get_o();"), getterCbs)
    assert(!cbs.contains("self::get_") && !cbs.contains("self::put_"), cbs)
    // the checker's argument local is fresh against the quantified variable arg__0 (name audit F2)
    val pairs = squash(failingCrates / "data_inv_exec" / "src" / "Failing.rs")
    assert(pairs.contains("let arg__0_: i128 = ") && !pairs.contains("let arg__0: i128 = "), pairs)
    val oddCbs = squash(failingCrates / "odd_odd" / "src" / "test" / "util" / "cb_apis.rs")
    assert(oddCbs.contains("let failing_message = get_failing_message();") &&
      oddCbs.contains("self::failing_message(\"Postcondition failed\", &names[..n], \"incorrect output behavior\")"), oddCbs)
  }

  "Cargo: the `_failing` companions agree with their contracts, name the false parts in order, and never evaluate a part the contract doesn't" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "failing-host" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    failingCrates.copyOverTo(crates)
    def addTests(comp: Predef.String, body: Predef.String): Unit = {
      val f = crates / comp / "src" / "bridge" / s"${comp}_GUMBOX.rs"
      f.writeOver(String(f.read.value +
        s"""
           |#[cfg(test)]
           |mod failing_tests {
           |  use super::*;
           |  fn t(d: i32) -> Failing::Temp { Failing::Temp { degrees: d } }
           |  fn names<const N: usize>(r: ([&'static str; N], usize)) -> Vec<&'static str> { r.0[..r.1].to_vec() }
           |$body
           |}
           |""".stripMargin))
    }
    addTests("sender_sender",
      """  #[test]
        |  fn failing_initialize() {
        |    // count, x, cmd, level, t
        |    assert!(initialize_IEP_Post(0, 5, None, 0, t(0)) && names(initialize_IEP_Post_failing(0, 5, None, 0, t(0))).is_empty());
        |    // nonZero is false, and divides (100 / x) isn't evaluated: in a debug build it would panic
        |    assert_eq!(names(initialize_IEP_Post_failing(1, 0, None, 0, t(0))), vec!["guarantee nonZero"]);
        |    assert_eq!(names(initialize_IEP_Post_failing(1, 500, None, 0, t(0))), vec!["guarantee divides"]);
        |    assert_eq!(names(initialize_IEP_Post_failing(1, 5, None, 0, t(0))), vec!["guarantee countZero"]);
        |    // a false integration guarantee stops it before IEP-Guar, as IEP-Post's `&&` does
        |    assert_eq!(names(initialize_IEP_Post_failing(1, 0, Some(t(-5)), 0, t(0))), vec!["integration guarantee CmdWarm on cmd"]);
        |    // a broken data invariant: no part is named (its _DInv_failure companion names the value)
        |    assert!(names(initialize_IEP_Post_failing(1, 0, None, 0, t(500))).is_empty());
        |  }
        |  #[test]
        |  fn failing_compute() {
        |    assert!(names(compute_CEP_Pre_failing(0, 1)).is_empty());
        |    assert_eq!(names(compute_CEP_Pre_failing(0, 0)), vec!["assume xPositive"]);
        |    // In_count, In_x, count, x, cmd, level, t
        |    assert!(compute_CEP_Post(0, 3, 1, 3, Some(t(20)), 0, t(0)) && names(compute_CEP_Post_failing(0, 3, 1, 3, Some(t(20)), 0, t(0))).is_empty());
        |    // nothing sent: cmdSent reads the absent value and is false; the integration guarantee is vacuous
        |    assert_eq!(names(compute_CEP_Post_failing(0, 3, 1, 3, None, 0, t(0))), vec!["guarantee cmdSent"]);
        |    assert_eq!(names(compute_CEP_Post_failing(0, 3, 1, 3, Some(t(-5)), 0, t(0))), vec!["integration guarantee CmdWarm on cmd", "guarantee cmdSent"]);
        |    // pre- and post-state apart: x changed; Up's assumption (the pre-state's x) holds, its guarantee doesn't
        |    assert_eq!(names(compute_CEP_Post_failing(0, 3, 0, 4, Some(t(20)), 0, t(0))), vec!["guarantee keepsX", "case Up"]);
        |    // Up's assumption is false, so it holds; Down's holds and its guarantee doesn't
        |    assert_eq!(names(compute_CEP_Post_failing(5, -1, 5, -1, Some(t(20)), 0, t(0))), vec!["case Down"]);
        |    assert!(names(compute_CEP_Post_failing(5, -1, 4, -1, Some(t(20)), 0, t(0))).is_empty());
        |    assert!(names(compute_CEP_Post_failing(0, 3, 0, 4, Some(t(500)), 0, t(0))).is_empty());
        |  }
        |  #[test]
        |  fn failing_agrees() {
        |    let cmds = [None, Some(t(-5)), Some(t(20)), Some(t(30)), Some(t(500))];
        |    for count in [-1, 0, 1] { for x in [-1, 0, 1, 5, 500] { for cmd in cmds { for tt in [t(0), t(500)] {
        |      let named = names(initialize_IEP_Post_failing(count, x, cmd, 0, tt));
        |      let dinv = initialize_IEP_Post_DInv_failure(cmd, tt);
        |      assert_eq!(initialize_IEP_Post(count, x, cmd, 0, tt), named.is_empty() && dinv.is_none());
        |      assert!(dinv.is_none() || named.is_empty());
        |    }}}}
        |    for in_count in [-1, 0, 5] { for in_x in [-2, 0, 3] { for count in [-1, 0, 1, 4, 6] { for x in [-2, 0, 3, 4] {
        |      for cmd in cmds { for tt in [t(0), t(500)] {
        |        let named = names(compute_CEP_Post_failing(in_count, in_x, count, x, cmd, 0, tt));
        |        let dinv = compute_CEP_Post_DInv_failure(cmd, tt);
        |        assert_eq!(compute_CEP_Post(in_count, in_x, count, x, cmd, 0, tt), named.is_empty() && dinv.is_none());
        |        assert!(dinv.is_none() || named.is_empty());
        |      }}
        |      assert_eq!(compute_CEP_Pre(in_count, in_x), names(compute_CEP_Pre_failing(in_count, in_x)).is_empty());
        |    }}}}
        |  }""".stripMargin)
    addTests("receiver_receiver",
      """  #[test]
        |  fn failing_receiver() {
        |    // In_last, cmd, level; nothing arrived: the integration assume is vacuous
        |    assert!(names(compute_CEP_Pre_failing(t(0), None, 1)).is_empty());
        |    assert_eq!(names(compute_CEP_Pre_failing(t(0), None, 0)), vec!["assume levelPositive"]);
        |    assert_eq!(names(compute_CEP_Pre_failing(t(0), Some(t(60)), 0)), vec!["integration assume CmdCold on cmd", "assume levelPositive"]);
        |    assert!(names(compute_CEP_Pre_failing(t(0), Some(t(500)), 0)).is_empty());
        |    for cmd in [None, Some(t(-5)), Some(t(50)), Some(t(60)), Some(t(500))] { for level in [-1, 0, 1] {
        |      let named = names(compute_CEP_Pre_failing(t(0), cmd, level));
        |      let dinv = compute_CEP_Pre_DInv_failure(cmd);
        |      assert_eq!(compute_CEP_Pre(t(0), cmd, level), named.is_empty() && dinv.is_none());
        |    }}
        |  }""".stripMargin)
    // a contract whose only parts are an integration constraint
    addTests("warm_warm",
      """  #[test]
        |  fn failing_warm() {
        |    assert_eq!(names(compute_CEP_Post_failing(Some(t(-5)))), vec!["integration guarantee WarmOut on w"]);
        |    assert_eq!(names(initialize_IEP_Post_failing(Some(t(-5)))), vec!["integration guarantee WarmOut on w"]);
        |    // nothing sent: vacuous
        |    assert!(compute_CEP_Post(None) && names(compute_CEP_Post_failing(None)).is_empty());
        |    assert!(!compute_CEP_Post(Some(t(500))) && names(compute_CEP_Post_failing(Some(t(500)))).is_empty());
        |    for w in [None, Some(t(-5)), Some(t(0)), Some(t(500))] {
        |      assert_eq!(compute_CEP_Post(w), names(compute_CEP_Post_failing(w)).is_empty() && compute_CEP_Post_DInv_failure(w).is_none());
        |    }
        |  }""".stripMargin)
    // state variables named like the companion's locals (and the harness's helper, which this
    // crate's harness, compiled by `make test`, must still call)
    addTests("odd_odd",
      """  #[test]
        |  fn failing_odd() {
        |    // failing_message, failing_n, failing_names
        |    assert!(names(initialize_IEP_Post_failing(0, 0, 0)).is_empty());
        |    assert_eq!(names(initialize_IEP_Post_failing(0, 5, 0)), vec!["guarantee nZero"]);
        |    assert_eq!(names(initialize_IEP_Post_failing(7, 0, 0)), vec!["guarantee messageZero"]);
        |    assert_eq!(names(compute_CEP_Post_failing(1, 2, 3, 1, 9, 3)), vec!["guarantee keepsN"]);
        |    assert_eq!(names(compute_CEP_Post_failing(1, 2, 3, 0, 2, 4)), vec!["guarantee keepsNames", "guarantee keepsMessage"]);
        |  }""".stripMargin)
    addTests("plain_plain",
      """  #[test]
        |  fn failing_plain() {
        |    assert!(names(compute_CEP_Pre_failing(t(500))).is_empty() && !compute_CEP_Pre(t(500)) && compute_CEP_Pre_DInv_failure(t(500)).is_some());
        |    assert!(compute_CEP_Pre(t(0)));
        |  }""".stripMargin)
    addTests("many_many",
      """  #[test]
        |  fn failing_many() {
        |    assert_eq!(names(compute_CEP_Post_failing(0, 3)), vec!["guarantee n1", "guarantee n2", "guarantee n4", "guarantee n5",
        |      "guarantee n6", "guarantee n7", "guarantee n8", "guarantee n9", "guarantee n10"]);
        |    // the state variable n is a parameter: the companion's own counter doesn't shadow it
        |    assert!(names(initialize_IEP_Post_failing(0)).is_empty());
        |    assert_eq!(names(initialize_IEP_Post_failing(7)), vec!["guarantee nInit"]);
        |  }""".stripMargin)
    // a state variable named r0, read after the first part binds the contract's own local
    addTests("shadow_shadow",
      """  #[test]
        |  fn failing_shadow() {
        |    let bs = [false, true];
        |    for a in bs { for b in bs {
        |      // In_r0, r0: each combination is the conjunction of its own parts, on the parameters
        |      assert_eq!(compute_CEP_T_Guar(a, b), compute_spec_keeps_guarantee(a, b) && compute_spec_set_guarantee(b));
        |      assert_eq!(compute_CEP_T_Case(a, b), compute_case_Was(a, b) && compute_case_Now(a, b));
        |      assert_eq!(compute_CEP_Post(a, b), names(compute_CEP_Post_failing(a, b)).is_empty());
        |    }}
        |    // keeps holds, set (r0) doesn't: the guarantees fail
        |    assert!(!compute_CEP_T_Guar(false, false));
        |    assert_eq!(names(compute_CEP_Post_failing(false, false)), vec!["guarantee set"]);
        |  }""".stripMargin)
    // a state variable named like its out port's getter (whose harness, compiled by `make test`, must
    // still fetch the port)
    addTests("getter_getter",
      """  #[test]
        |  fn failing_getter() {
        |    // get_o, o
        |    assert!(names(initialize_IEP_Post_failing(0, 0)).is_empty());
        |    assert_eq!(names(initialize_IEP_Post_failing(1, 0)), vec!["guarantee oInit"]);
        |  }""".stripMargin)
    // an inlined library call's argument local beside a quantified variable named like it: with the
    // first argument's value read for arg__0, the second would index xs out of bounds for [5, 6]
    val execLib = crates / "data_inv_exec" / "src" / "lib.rs"
    execLib.writeOver(String(execLib.read.value +
      """
        |#[cfg(test)]
        |mod arg_locals {
        |  #[test]
        |  fn quantified_variable_not_shadowed() {
        |    assert!(crate::Failing::D_Inv_Pairs(data::Failing::Pairs { xs: [5, 6] }));
        |    assert!(!crate::Failing::D_Inv_Pairs(data::Failing::Pairs { xs: [-1, 6] }));
        |  }
        |}
        |""".stripMargin))
    try {
      val e = Os.proc(ISZ[String]("cargo", "test", "arg_locals")).at(crates / "data_inv_exec")
        .env(ISZ[(String, String)]((String("RUSTC_BOOTSTRAP"), String("1")))).run()
      val eOut = s"${e.out}${e.err}"
      assert(e.ok && eOut.contains("test arg_locals::quantified_variable_not_shadowed ... ok"), s"cargo test in data_inv_exec failed:\n$eOut")
      for (comp <- ISZ[Predef.String]("sender_sender", "receiver_receiver", "plain_plain", "many_many", "warm_warm", "odd_odd", "shadow_shadow",
                                       "getter_getter")) {
        val r = proc"make test args=failing_tests".at(crates / comp).run()
        val out = s"${r.out}\n${r.err}"
        assert(r.ok && out.contains("test result: ok") && !out.contains("0 passed"), s"cargo test of $comp's failing companions:\n$out")
      }
    } finally {
      crates.up.removeAll()
    }
  }

  "Cargo: the harness names a contract's false parts, in a failure and in a rejection's reason" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "failing-harness" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    failingCrates.copyOverTo(crates)
    try {
      // the stub leaves x at 0: nonZero is false, and divides isn't evaluated (it would panic)
      val s = proc"make test args=prop_testInitializeCB".at(crates / "sender_sender").run()
      val sOut = s"${s.out}\n${s.err}"
      assert(!s.ok && sOut.contains("Postcondition failed: guarantee nonZero is false") && !sOut.contains("divide by zero"), sOut)
      // generated inputs that break levelPositive are rejected with it as the reason; the generated
      // strategies keep to what the assumes allow, so widen them first
      val tests = crates / "receiver_receiver" / "src" / "test" / "tests.rs"
      edit(tests, "api_level: (1i32..=i32::MAX)", "api_level: generators::i32_strategy_default()")
      edit(tests, "(i32::MIN..=50i32)", "(-128i32..=134i32)")
      // the test passes, so its output (proptest's rejections) shows only without capture
      val r = Os.proc(ISZ[String]("make", "test", "args=prop_testComputeCB -- --nocapture")).at(crates / "receiver_receiver").run()
      val rOut = s"${r.out}\n${r.err}"
      assert(rOut.contains("Test case rejected: Precondition failed: assume levelPositive is false") &&
        !rOut.contains("invalid input combination"), rOut)
    } finally {
      crates.up.removeAll()
    }
  }

  // ---- receive diagnostics: DINV_CHECKS=on (design section 4.6) ----

  "receive diagnostics: a checked getter notes what it returns, counted and logged only when built with DINV_CHECKS=on" in {
    val api = squash(contractCrates / "consumer_consumer" / "src" / "bridge" / "consumer_consumer_api.rs")
    assert(api.contains("let received = extern_api::unsafe_get_reading(); " +
      "// counted and logged if it breaks its data invariant when built with DINV_CHECKS=on; " +
      "// delivered either way (GumboVerusInvariants-design.md \u00a74.6) extern_api::note_dinv_reading(&received); return received;"), api)
    assert(api.contains("pub fn get_reading_num_dinv_failures(&self) -> u64 { unverified_get_reading_num_dinv_failures() }"), api)
    val ext = squash(contractCrates / "consumer_consumer" / "src" / "bridge" / "extern_c_api.rs")
    assert(ext.contains("#[cfg(hamr_dinv_checks)] #[allow(unexpected_cfgs)] pub(crate) fn note_dinv_reading(received: &Contracts::Reading) { " +
      "if let Some(f) = data_inv_exec::Contracts::D_Inv_Failure_Reading(*received) {"), ext)
    assert(ext.contains("#[cfg(not(hamr_dinv_checks))] #[allow(unexpected_cfgs)] pub(crate) fn note_dinv_reading(_received: &Contracts::Reading) {}"), ext)
    // an atomic count (Codex's review: host tests may call from several threads)
    assert(ext.contains("static DINV_FAILURES_reading: core::sync::atomic::AtomicU64 = core::sync::atomic::AtomicU64::new(0);") &&
      ext.contains("let n = DINV_FAILURES_reading.fetch_add(1, core::sync::atomic::Ordering::Relaxed) + 1; if n <= 3 {") &&
      ext.contains("log::warn!(\"consumer_consumer: in port reading received a value that breaks {}\", f);"), ext)
    // an event data port: only a value that arrived
    val wext = squash(contractCrates / "watcher_watcher" / "src" / "bridge" / "extern_c_api.rs")
    assert(wext.contains("pub(crate) fn note_dinv_alarm(received: &Option<Contracts::Temp>) { if let Some(v) = received { " +
      "if let Some(f) = data_inv_exec::Contracts::D_Inv_Failure_Temp(*v) {"), wext)
    // in ports only, and only of a type with a data invariant
    val pext = squash(contractCrates / "producer_producer" / "src" / "bridge" / "extern_c_api.rs")
    assert(pext.contains("note_dinv_setting") && !pext.contains("note_dinv_reading") && !pext.contains("note_dinv_alarm"), pext)
    // the switch: a rustc cfg the top build exports, and an error for a RUSTFLAGS make argument, which make
    // would hand to the crate builds without it (Codex's review)
    val mk = (contractsRun._2 / "system.mk").read.value
    assert(mk.contains("ifeq ($(DINV_CHECKS),on)\nifeq ($(origin RUSTFLAGS),command line)\n$(error DINV_CHECKS=on: set RUSTFLAGS in the environment") &&
      mk.contains("endif\nexport RUSTFLAGS += --cfg hamr_dinv_checks\nendif"), mk)
  }

  "Cargo: the receive check counts with --cfg hamr_dinv_checks, and is a no-op without" in {
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "dinv-receive" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    contractCrates.copyOverTo(crates)
    val ext = crates / "consumer_consumer" / "src" / "bridge" / "extern_c_api.rs"
    // through the generated getter, from the test API's input, and the API's count (Codex's review); one
    // test, as the count is process-wide
    ext.writeOver(String(ext.read.value +
      """
        |#[cfg(test)]
        |mod dinv_receive {
        |  use super::*;
        |  use data::*;
        |  fn reading(count: i32) -> Contracts::Reading { Contracts::Reading { t: Contracts::Temp { degrees: 20 }, count: count } }
        |  #[test]
        |  fn counts() {
        |    let on: u64 = if cfg!(hamr_dinv_checks) { 1 } else { 0 };
        |    let mut api = crate::bridge::consumer_consumer_api::compute_api();
        |    // an invalid value is delivered unchanged, and counted
        |    crate::test::util::test_apis::put_reading(reading(9));
        |    assert_eq!(api.get_reading().count, 9);
        |    assert_eq!(api.get_reading_num_dinv_failures(), on);
        |    // a valid one is not counted
        |    crate::test::util::test_apis::put_reading(reading(2));
        |    assert_eq!(api.get_reading().count, 2);
        |    assert_eq!(api.get_reading_num_dinv_failures(), on);
        |    // another invalid one is
        |    crate::test::util::test_apis::put_reading(reading(-1));
        |    let _ = api.get_reading();
        |    assert_eq!(api.get_reading_num_dinv_failures(), 2 * on);
        |  }
        |}
        |""".stripMargin))
    try {
      for (on <- Seq(true, false)) {
        val label = if (on) "on" else "off"
        val env: ISZ[(String, String)] =
          if (on) ISZ[(String, String)]((String("RUSTFLAGS"), String("--cfg hamr_dinv_checks")))
          else ISZ[(String, String)]()
        val r = Os.proc(ISZ[String]("make", "test", "args=dinv_receive")).at(crates / "consumer_consumer").env(env).run()
        val out = s"${r.out}\n${r.err}"
        assert(r.ok && out.contains("dinv_receive::counts ... ok"), s"DINV_CHECKS $label:\n$out")
      }
    } finally {
      crates.up.removeAll()
    }
  }

  "receive diagnostics: DINV_CHECKS reaches nested crate builds, keeping a RUSTFLAGS from the environment; a RUSTFLAGS make argument is an error" in {
    if (!proc"which make".run().ok) cancel("make is not on the PATH")
    // the generated block, in a top make that runs system.mk, which runs a crate's make (as the generated
    // ones do); the crate's make prints what cargo would see (Codex's review: a RUSTFLAGS make argument would
    // reach it unchanged)
    val mk = (contractsRun._2 / "system.mk").read.value
    val end = "export RUSTFLAGS += --cfg hamr_dinv_checks\nendif"
    val block = mk.substring(mk.indexOf("ifeq ($(DINV_CHECKS),on)"), mk.indexOf(end) + end.length)
    val dir = scratch / "dinv-make"
    dir.removeAll()
    (dir / "sub").mkdirAll()
    (dir / "system.mk").writeOver(String(block + "\nall:\n\t@$(MAKE) --no-print-directory -C sub\n"))
    (dir / "sub" / "Makefile").writeOver(String("all:\n\t@echo \"RUSTFLAGS=[$$RUSTFLAGS]\"\n"))
    (dir / "Makefile").writeOver(String("all:\n\t@$(MAKE) --no-print-directory -f system.mk\n"))
    def run(env: ISZ[(String, String)], args: ISZ[String]): (Boolean, Predef.String) = {
      val r = Os.proc(ISZ[String]("make", "-s") ++ args).at(dir).env(env).run()
      (r.ok, s"${r.out}${r.err}")
    }
    val noEnv = ISZ[(String, String)]()
    val userEnv = ISZ[(String, String)]((String("RUSTFLAGS"), String("-Cdebug-assertions=on")))
    try {
      val on = run(noEnv, ISZ[String]("DINV_CHECKS=on"))
      assert(on._1 && on._2.contains("RUSTFLAGS=[--cfg hamr_dinv_checks]"), on._2)
      val kept = run(userEnv, ISZ[String]("DINV_CHECKS=on"))
      assert(kept._1 && kept._2.contains("RUSTFLAGS=[-Cdebug-assertions=on --cfg hamr_dinv_checks]"), kept._2)
      val arg = run(noEnv, ISZ[String]("DINV_CHECKS=on", "RUSTFLAGS=-Cdebug-assertions=on"))
      assert(!arg._1 && arg._2.contains("DINV_CHECKS=on: set RUSTFLAGS in the environment"), arg._2)
      val off = run(noEnv, ISZ[String]())
      assert(off._1 && off._2.contains("RUSTFLAGS=[]"), off._2)
      val offArg = run(noEnv, ISZ[String]("RUSTFLAGS=-Cdebug-assertions=on"))
      assert(offArg._1 && offArg._2.contains("RUSTFLAGS=[-Cdebug-assertions=on]"), offArg._2)
    } finally {
      dir.removeAll()
    }
  }

  "names the generated Rust or Verus can't use are positioned linter errors (name audit F3-F5)" in {
    val dir = modelDir / "sysml-badnames"
    val r = runCodegen(dir = dir, packageName = "dibn", out = scratch / "badnames")
    val lines = (dir / "BadNames.sysml").read.value.split('\n').toList
    def lineOf(decl: Predef.String): Int = {
      val i = lines.indexWhere(_.contains(decl))
      assert(i >= 0, s"$decl is not in BadNames.sysml")
      i + 1
    }
    val errs = r.errors.elements.map(m => (m.text.value, m.posOpt))
    def has(text: Predef.String, decl: Predef.String): Unit = {
      val line = lineOf(decl)
      assert(errs.exists(e => e._1.contains(text) && e._2.nonEmpty && e._2.get.beginLine == Z(line)),
        s"no error '$text' at line $line ($decl):\n${errs.mkString("\n")}")
    }
    has("'impl' is a Rust keyword, so it can't name a port of the Rust component bad", "port impl:")
    has("A port of the Rust component bad can't be named 'api'", "port api:")
    has("'dyn' is a Rust keyword, so it can't name a GUMBO state variable of bad", "dyn: HAMR_Base_Types::Integer_32;")
    has("The GUMBO state variable 'initialize_start' of bad has the name of a function of its GUMBOX module", "initialize_start: HAMR_Base_Types::Integer_32;")
    has("'unsafe' is a Rust keyword, so it can't name a field of the data type BadNames::Rec", "part unsafe:")
    has("'tracked' is a Verus keyword, so it can't name a GUMBO state variable of bad", "tracked: HAMR_Base_Types::Integer_32;")
    has("can't be named 'r_num_invalid': the generated API's get_r_num_invalid() is the count accessor of its port r", "port r_num_invalid:")
    assert(errs.size == 7, errs.mkString("\n"))
  }

  // with runtime monitoring: the observers crate the monitors and the test controller share
  lazy val failingMonCrates: Os.Path = {
    val out = scratch / "failing-mon"
    val r = runCodegen(dir = modelDir / "sysml-failing", packageName = "diflm", out = out, runtimeMonitoring = true)
    r.printMessages()
    assert(!r.hasError, "codegen of models/DataInvariants/sysml-failing with runtime monitoring reported errors")
    out / "microkit" / "crates"
  }

  "observers: a violation's Why names the false parts or the broken value, at most 8 parts a line each, and only if the sink asks" in {
    val lib = squash(failingMonCrates / "observers" / "src" / "lib.rs")
    assert(lib.contains("IepPostViolation { thread: &'static str, post: &'a dyn core::fmt::Debug, why: Why<'a> },") &&
      lib.contains("fn explain(&mut self, _thread: Thread, _check: Check) -> bool { true }"), lib)
    val comps = squash(failingMonCrates / "observers" / "src" / "components.rs")
    assert(comps.contains("let explain = out.explain(crate::Thread::sender_sender, crate::Check::IepPost); " +
      "let dinv = if explain { crate::gumbox::sender_sender_GUMBOX::initialize_IEP_Post_DInv_failure(post_sender_sender.api_cmd, post_sender_sender.api_t) } else { None }; " +
      "let failing = if explain { Some(crate::gumbox::sender_sender_GUMBOX::initialize_IEP_Post_failing("), comps)
    // an input that breaks its data invariant: the skipped CEP_Pre says which
    assert(comps.contains("out.report(crate::Event::CepPreSkippedInvalidPre { thread: \"receiver_receiver\", why: crate::Why { dinv: crate::dinv_of(&dinv), failing: &[] } });"), comps)
    if (!proc"which cargo".run().ok) cancel("cargo is not on the PATH")
    val crates = scratch / "failing-observers" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    failingMonCrates.copyOverTo(crates)
    val libRs = crates / "observers" / "src" / "lib.rs"
    // a view whose every getter returns a field of its name (Default: the type's default)
    val sigs = "(?m)^  fn (get_\\w+)\\(&mut self\\) -> ([^;]+);".r.findAllMatchIn(libRs.read.value).map(m => (m.group(1), m.group(2))).toList
    assert(sigs.nonEmpty, "no getters in the observers' lib.rs")
    val viewFields = sigs.map { case (g, t) => s"    $g: $t," }.mkString("\n")
    val viewGetters = sigs.map { case (g, t) => s"    fn $g(&mut self) -> $t { self.$g.clone() }" }.mkString("\n")
    libRs.writeOver(String(libRs.read.value +
      s"""
         |#[cfg(test)]
         |mod why_tests {
         |  use super::*;
         |  use data::*;
         |  fn t(d: i32) -> Failing::Temp { Failing::Temp { degrees: d } }
         |  #[derive(Default)]
         |  struct View {
         |$viewFields
         |  }
         |  impl SystemView for View {
         |$viewGetters
         |  }
         |  // every event's label, and its explanation's lines
         |  struct Rec { explain: bool, asked: Vec<(Thread, Check)>, events: Vec<String>, lines: Vec<String> }
         |  fn rec(explain: bool) -> Rec { Rec { explain: explain, asked: Vec::new(), events: Vec::new(), lines: Vec::new() } }
         |  impl ViolationSink for Rec {
         |    fn report(&mut self, e: Event) {
         |      let (label, why) = match e {
         |        Event::IepPostViolation { thread, why, .. } => (format!("IEP_Post {}", thread), Some(why)),
         |        Event::CepPreViolation { thread, why, .. } => (format!("CEP_Pre {}", thread), Some(why)),
         |        Event::CepPostViolation { thread, why, .. } => (format!("CEP_Post {}", thread), Some(why)),
         |        Event::StateDInvViolation { thread, why, .. } => (format!("State D-Inv {}", thread), Some(why)),
         |        Event::CepPreSkippedInvalidPre { thread, why } => (format!("CEP_Pre skipped {}", thread), Some(why)),
         |        Event::CepPostSkippedInvalidPre { thread } => (format!("CEP_Post skipped {}", thread), None),
         |        _ => (String::from("other"), None),
         |      };
         |      self.events.push(label);
         |      if let Some(w) = why {
         |        let lines = &mut self.lines;
         |        w.lines(|l| lines.push(format!("{}", l)));
         |      }
         |    }
         |    fn explain(&mut self, t: Thread, c: Check) -> bool { self.asked.push((t, c)); self.explain }
         |  }
         |  // the sender's x is 0, so nonZero is false (and divides, which divides by x, must not be
         |  // evaluated); every other initialize guarantee holds
         |  fn init_view() -> View {
         |    let mut v = View::default();
         |    v.get_receiver_receiver_sv_last = t(0);
         |    v
         |  }
         |  #[test]
         |  fn explained() {
         |    let mut r = rec(true);
         |    components::ComponentContracts::new().on_init(&mut init_view(), &mut r);
         |    assert_eq!(r.asked, vec![(Thread::sender_sender, Check::IepPost)]);
         |    assert_eq!(r.events, vec!["IEP_Post sender_sender"]);
         |    assert_eq!(r.lines, vec!["guarantee nonZero is false"]);
         |  }
         |  #[test]
         |  fn declined() {
         |    let mut r = rec(false);
         |    components::ComponentContracts::new().on_init(&mut init_view(), &mut r);
         |    assert_eq!(r.events, vec!["IEP_Post sender_sender"]);
         |    assert!(r.lines.is_empty());
         |  }
         |  #[test]
         |  fn completion_routes_pre_and_post() {
         |    // dispatched with x = 3, completed with x = 4 and count unchanged: keepsX, and Up (whose
         |    // assumption reads the pre-state's x) is false
         |    let mut c = components::ComponentContracts::new();
         |    let mut v = View::default();
         |    v.get_sender_sender_sv_x = 3;
         |    let mut r = rec(true);
         |    c.on_dispatch(Thread::sender_sender, &mut v, &mut r);
         |    assert!(r.events.is_empty());
         |    v.get_sender_sender_sv_x = 4;
         |    v.get_sender_sender_cmd = Some(t(20));
         |    c.on_complete(Thread::sender_sender, &mut v, &mut r);
         |    assert_eq!(r.events, vec!["CEP_Post sender_sender"]);
         |    assert_eq!(r.lines, vec!["guarantee keepsX is false", "case Up is false"]);
         |  }
         |  #[test]
         |  fn invalid_input_is_named() {
         |    let mut v = View::default();
         |    v.get_receiver_receiver_sv_last = t(0);
         |    v.get_sender_sender_cmd = Some(t(500));
         |    let mut r = rec(true);
         |    components::ComponentContracts::new().on_dispatch(Thread::receiver_receiver, &mut v, &mut r);
         |    assert_eq!(r.events, vec!["CEP_Pre skipped receiver_receiver"]);
         |    assert_eq!(r.lines, vec!["in port cmd breaks the data invariant Failing::Temp::Bounds"]);
         |  }
         |  #[test]
         |  fn invalid_state_is_named_once() {
         |    // the state's violation says why; the skipped CEP_Pre names no input (none broke)
         |    let mut v = View::default();
         |    v.get_receiver_receiver_sv_last = t(500);
         |    let mut r = rec(true);
         |    components::ComponentContracts::new().on_dispatch(Thread::receiver_receiver, &mut v, &mut r);
         |    assert_eq!(r.events, vec!["State D-Inv receiver_receiver", "CEP_Pre skipped receiver_receiver"]);
         |    assert_eq!(r.lines, vec!["state variable last breaks the data invariant Failing::Temp::Bounds"]);
         |    // declined: the same events, no explanation
         |    let mut d = rec(false);
         |    components::ComponentContracts::new().on_dispatch(Thread::receiver_receiver, &mut v, &mut d);
         |    assert_eq!(d.events, r.events);
         |    assert!(d.lines.is_empty());
         |  }
         |  #[test]
         |  fn bounded() {
         |    let (names, n) = gumbox::many_many_GUMBOX::compute_CEP_Post_failing(0, 3);
         |    assert_eq!(n, 9);
         |    let mut lines: Vec<String> = Vec::new();
         |    Why { dinv: None, failing: &names[..n] }.lines(|l| lines.push(format!("{}", l)));
         |    assert_eq!(lines.len(), 9);
         |    assert_eq!(lines[0], "guarantee n1 is false");
         |    assert_eq!(lines[7], "guarantee n9 is false");
         |    assert_eq!(lines[8], ".. and 1 more");
         |  }
         |}
         |""".stripMargin))
    try {
      val r = Os.proc(ISZ[String]("cargo", "test", "why_tests")).at(crates / "observers")
        .env(ISZ[(String, String)]((String("RUSTC_BOOTSTRAP"), String("1")))).run()
      val out = s"${r.out}${r.err}"
      for (name <- ISZ[Predef.String]("explained", "declined", "completion_routes_pre_and_post", "invalid_input_is_named",
                                       "invalid_state_is_named_once", "bounded")) {
        assert(r.ok && out.contains(s"test why_tests::$name ... ok"), s"cargo test in observers failed ($name):\n$out")
      }
    } finally {
      crates.up.removeAll()
    }
  }
}
