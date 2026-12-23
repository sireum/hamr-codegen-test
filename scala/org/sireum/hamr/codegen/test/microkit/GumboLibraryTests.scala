package org.sireum.hamr.codegen.test.microkit

// Regression tests for the GUMBO library crates (hamr/codegen/doc/GumboVerusInvariants-design.md,
// O10): the verified executable functions of plan step 8b (GumboRustLibraryExec), and the
// library layout of plan step 8a: the
// specs and the developer's spec realizations in data_inv, the library crates' ghost-gated
// re-exports, the developer files, the manifests, and the migration of a project generated before
// that step (pre-step8/GumboLib-lib.rs is GumboLib's lib.rs from then, from the structs_arrays
// expected output, with the developer's edits to librarySpecFunction_Assume's two realizations).
//
// models/GumboLibrary/sysml is gumbo-verus/structs_arrays (without its //@ HAMR: lines)
// plus Collision.sysml: library Foreign's f uses arithmetic that its guard makes safe, and
// library Local has a same-named f, a callForeign that calls Foreign's f, a callLocal that calls
// its own f, and a resultNames whose parameters are named res and res_.
//
// models/GumboLibrary/sysml-exec has a library whose functions verify only because of their
// parameters' data invariants and their guards, and two that are not verified (signed division,
// and a call of it); models/GumboLibrary/sysml-overflow has a library function that overflows;
// models/GumboLibrary/sysml-mixed a conditional whose spec doesn't type-check (codegen only).
//
// Each model's .slang/<system>_Instance.json was produced from its .sysml files, with the AADL
// libraries (sysml-aadl-libraries) beside them, by
//   sireum hamr sysml codegen --platform Microkit --package-name sysml --no-proyek-ive \
//     --output-dir <out> --workspace-root-dir <dir> --sourcepath <dir> \
//     --system-name <system> --air-output <dir>/.slang/<system>_Instance.json
// (Gubmo_Structs_Arrays::Sys_i, LibExec::Top_impl, LibOverflow::Top_impl, LibMixed::Top_impl), and its source URIs
// were made relative to the model's directory.  Regenerate it the same way after changing a
// .sysml file.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.microkit.plugins.MicrokitPlugins
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboLibraryTests extends TestSuite with TestScratch {

  val sysmlDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboLibrary" / "sysml"

  def runCodegen(out: Os.Path, clean: Boolean): Reporter = runModel(sysmlDir, "Sys_i_Instance.json", out, clean)

  def runModel(dir: Os.Path, air: Predef.String, out: Os.Path, clean: Boolean): Reporter = {
    if (clean) {
      out.removeAll()
    }
    val model = TestUtil.getModel(Some(dir / ".slang" / air), None(), dir, ISZ(), "lib", F)
    val opts = MicrokitTests.baseOptions(
      workspaceRootDir = Some(dir.canon.value),
      packageName = Some("lib"),
      outputDir = Some(out.canon.value),
      slangOutputDir = Some((out / "slang").value),
      slangOutputCDir = Some((out / "c").value),
      sel4OutputDir = Some((out / "microkit").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT,
      CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins,
      store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    return reporter
  }

  // Generated once and shared by the tests.
  lazy val generated: Os.Path = {
    val out = scratchBase / "gumbo-library"
    val reporter = runCodegen(out, clean = true)
    reporter.printMessages()
    assert(!reporter.hasError, "codegen of models/GumboLibrary reported errors")
    out / "microkit"
  }

  def libRs(lib: String): ops.StringOps = ops.StringOps((generated / "crates" / lib / "src" / "lib.rs").read)

  def squashS(s: ops.StringOps): Predef.String = s.s.value.replaceAll("\\s+", " ")

  "a library function calls another library's same-named function through that crate's path, and its own unqualified" in {
    val local = squashS(libRs("Local"))
    assert(local.contains("pub fn callForeign(x: i32) -> (res: bool) ensures res == callForeign_spec(x), { ::Foreign::f(x) }"), local)
    assert(local.contains("pub fn callLocal(x: i32) -> (res: bool) ensures res == callLocal_spec(x), { f(x) }"), local)
    assert(!local.contains("assume_specification"), local)
  }

  "a library function's arithmetic is in the machine type, under its guard" in {
    val foreign = squashS(libRs("Foreign"))
    assert(foreign.contains("pub fn f(x: i32) -> (res: bool) ensures res == f_spec(x), { (!(x < 2147483647i32) || ((x + 1i32) > x)) }"), foreign)
    assert(foreign.contains("// The library's functions are verified: they are in the verus! block below."), foreign)
  }

  def cargoToml(lib: String): ops.StringOps = ops.StringOps((generated / "crates" / lib / "Cargo.toml").read)

  val depsBegin: Predef.String = "# BEGIN MARKER GUMBO CARGO DEPENDENCIES"
  val depsEnd: Predef.String = "# END MARKER GUMBO CARGO DEPENDENCIES"

  "a library crate depends on data_inv and the crates of the other libraries its functions call" in {
    assert(cargoToml("Local").contains(
      s"[dependencies]\ndata = { path=\"../data\" }\n$depsBegin\ndata_inv = { path = \"../data_inv\" }\nForeign = { path = \"../Foreign\" }\n$depsEnd\n"),
      cargoToml("Local").s.value)
    // Foreign and GumboLib call no other library: data and data_inv
    for (lib <- Seq("Foreign", "GumboLib")) {
      val toml = cargoToml(lib)
      assert(toml.contains(s"[dependencies]\ndata = { path=\"../data\" }\n$depsBegin\ndata_inv = { path = \"../data_inv\" }\n$depsEnd\n"), toml.s.value)
      assert(!toml.contains("Local = {") && !toml.contains("Foreign = {") && !toml.contains("GumboLib = {"))
    }
  }

  // ---- plan step 8a: the libraries' specs in data_inv ----

  def squash(p: Os.Path): Predef.String = p.read.value.replaceAll("\\s+", " ")

  lazy val dataInv: Os.Path = generated / "crates" / "data_inv"

  "a model with GUMBO libraries and no data invariants gets data_inv, with a module per library" in {
    assert(squash(dataInv / "src" / "lib.rs").contains("pub mod libraries;"))
    assert(!(dataInv / "src" / "Gubmo_Structs_Arrays.rs").exists, "the model has no data invariants")
    val mods = squash(dataInv / "src" / "libraries.rs")
    for (lib <- Seq("GumboLib", "Foreign", "Local")) {
      assert(mods.contains(s"pub mod $lib;"), mods)
    }
    for (lib <- Seq("GumboLib", "Foreign", "Local")) {
      assert((dataInv / "src" / "libraries" / s"$lib.rs").exists, s"no data_inv module for $lib")
      assert((dataInv / "src" / "libraries" / lib / "helpers.rs").exists, s"no helpers.rs for $lib")
      assert(!libRs(lib).contains("pub open spec fn"), s"$lib's lib.rs still defines spec fns")
    }
    val local = squash(dataInv / "src" / "libraries" / "Local.rs")
    // another library's spec through data_inv's own path, the same library's unqualified
    assert(local.contains("pub open spec fn callForeign_spec(x: i32) -> bool { crate::libraries::Foreign::f_spec(x) }"), local)
    assert(local.contains("pub open spec fn callLocal_spec(x: i32) -> bool { f_spec(x) }"), local)
  }

  "the developer's realizations of a spec method get preserved files, included where they belong" in {
    val gumboLib = squash(dataInv / "src" / "libraries" / "GumboLib.rs")
    for (m <- Seq("librarySpecFunction_Assume", "librarySpecFunction_Guarantee")) {
      val verusFile = dataInv / "src" / "libraries" / "GumboLib" / s"$m.developer_verus.rs"
      assert(squash(verusFile).contains(s"verus! { /// Developer-supplied Verus realization"), squash(verusFile))
      assert(squash(verusFile).contains(s"pub open spec fn ${m}__developer_verus("), squash(verusFile))
      assert(gumboLib.contains(s"""include!("GumboLib/$m.developer_verus.rs");"""), gumboLib)
      val gumboxFile = generated / "crates" / "GumboLib" / "src" / s"$m.developer_gumbox.rs"
      assert(squash(gumboxFile).contains(s"pub exec fn ${m}__developer_gumbox("), squash(gumboxFile))
      assert(libRs("GumboLib").contains(s"""include!("$m.developer_gumbox.rs");"""))
      assert(!libRs("GumboLib").contains(s"fn ${m}__developer_verus"), "lib.rs still defines the Verus realization")
    }
    assert(gumboLib.contains("""include!("GumboLib/helpers.rs");"""), gumboLib)
  }

  "a library crate re-exports its specs for Verus only, and its functions are verified against them" in {
    val lib = squash(generated / "crates" / "GumboLib" / "src" / "lib.rs")
    assert(lib.contains("#[cfg(verus_keep_ghost)] pub use data_inv::libraries::GumboLib::{ normalLibraryFunction_spec, " +
      "librarySpecFunction_Assume_spec, librarySpecFunction_Guarantee_spec, librarySpecFunction_Assume__developer_verus, " +
      "librarySpecFunction_Guarantee__developer_verus};"), lib)
    // a spec method delegates to the developer's realization
    assert(lib.contains("pub fn librarySpecFunction_Assume(a: Gubmo_Structs_Arrays::MyArrayInt32) -> (res: bool) " +
      "ensures res == librarySpecFunction_Assume_spec(a), { librarySpecFunction_Assume__developer_gumbox(a) }"), lib)
    // a quantifier is a loop in a helper, which the function calls under the guard before it
    assert(lib.contains("pub fn normalLibraryFunction(a: Gubmo_Structs_Arrays::MyArrayInt32) -> (res: bool) " +
      "ensures res == normalLibraryFunction_spec(a), { (librarySpecFunction_Guarantee(a) && normalLibraryFunction__q0(a)) }"), lib)
    assert(lib.contains("fn normalLibraryFunction__q0(a: Gubmo_Structs_Arrays::MyArrayInt32) -> (r: bool) requires librarySpecFunction_Guarantee_spec(a), " +
      "ensures r == (forall|i:int| 0 <= i <= a.len() - 2 ==> #[trigger] a[i] <= a[i + 1]),"), lib)
    assert(!lib.contains("assume_specification"), lib)
    assert(!lib.contains("pub fn normalLibraryFunction(a: Gubmo_Structs_Arrays::MyArrayInt32) -> bool"), "GUMBOX's unverified rendering is still there")
  }

  "components call a library through the extern crate's path" in {
    val api = squash(generated / "crates" / "producer_producer" / "src" / "bridge" / "producer_producer_api.rs")
    assert(api.contains("::GumboLib::librarySpecFunction_Guarantee_spec(value)"), api)
  }

  "the system verus target verifies data_inv, then each library after the libraries it calls" in {
    val mk = (generated / "system.mk").read.value
    val order = Seq("data_inv", "Foreign", "Local", "GumboLib", "producer_producer").map(c => mk.indexOf(s"make -C $${CRATES_DIR}/$c verus"))
    assert(order.forall(_ >= 0), mk)
    assert(order(0) < order(1) && order(1) < order(2) && order(0) < order(3) && order(3) < order(4), mk)
    for (lib <- Seq("GumboLib", "Foreign", "Local")) {
      assert((generated / "crates" / lib / "Makefile").exists, s"$lib has no Makefile")
    }
  }

  // `make <target>` in a crate of `crates`; its target/ is removed afterwards
  def make(crate: Os.Path, target: Predef.String): (Boolean, Predef.String) = {
    val r = Os.proc(ISZ[String]("make", String(target))).at(crate).run()
    (crate / "target").removeAll()
    (r.ok, s"${r.out}\n${r.err}")
  }

  // the consumer: its generated app verifies as is (the producer's initialize has TODO puts), its
  // contracts call GumboLib's specs and its GUMBOX code the executable functions (its tests aren't
  // run: their precondition, a sorted array, rejects too many random inputs)
  "Verus: data_inv, the libraries and a component that calls one verify, and plain cargo builds them" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratchBase / "verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (generated / "crates").copyOverTo(crates)
    for (c <- Seq("data_inv", "Foreign", "Local", "GumboLib", "consumer_consumer")) {
      val (ok, out) = make(crates / c, "verus")
      assert(ok, s"make verus failed in $c:\n$out")
    }
    for (c <- Seq("data_inv", "GumboLib", "Local")) {
      val (ok, out) = make(crates / c, "check")
      assert(ok, s"make check failed in $c:\n$out")
    }
    val (ok, out) = make(crates / "consumer_consumer", "build")
    assert(ok, s"make build failed in consumer_consumer:\n$out")
  }

  // ---- plan step 8a: migrating a project generated before it ----

  val preStep8Lib: Os.Path = sysmlDir.up / "pre-step8" / "GumboLib-lib.rs"

  // a project generated in `out`, then turned back into its pre-step-8 state: no data_inv (the
  // model has no data invariants), GumboLib's lib.rs from the fixture (with `edit` applied), no
  // developer files, the library crates' manifests without the region (their callee entries as
  // an older codegen wrote them) and without Makefiles
  def preStep8Project(out: Os.Path, edit: Predef.String => Predef.String): Os.Path = {
    val r = runCodegen(out, clean = true)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val crates = out / "microkit" / "crates"
    (crates / "data_inv").removeAll()
    for (f <- (crates / "GumboLib" / "src").list if f.name.value.endsWith(".developer_gumbox.rs")) {
      f.remove()
    }
    (crates / "GumboLib" / "src" / "lib.rs").writeOver(String(edit(preStep8Lib.read.value)))
    for (lib <- Seq("GumboLib", "Foreign", "Local")) {
      val toml = crates / lib / "Cargo.toml"
      toml.writeOver(String(toml.read.value.split("\n", -1).filter(l =>
        !l.startsWith("# BEGIN MARKER GUMBO CARGO") && !l.startsWith("# END MARKER GUMBO CARGO") && !l.startsWith("data_inv =")).mkString("\n")))
      (crates / lib / "Makefile").remove()
    }
    crates
  }

  // after a refused move: GumboLib's crate and data_inv's files for it are as before (not written)
  def nothingOfGumboLibWritten(crates: Os.Path, libBefore: Predef.String, tomlBefore: Predef.String): Unit = {
    assert((crates / "GumboLib" / "src" / "lib.rs").read.value == libBefore, "lib.rs changed")
    assert((crates / "GumboLib" / "Cargo.toml").read.value == tomlBefore, "GumboLib's Cargo.toml changed")
    assert(!(crates / "GumboLib" / "Makefile").exists, "GumboLib's Makefile was written")
    val libDir = crates / "data_inv" / "src" / "libraries" / "GumboLib"
    for (m <- Seq("librarySpecFunction_Assume", "librarySpecFunction_Guarantee")) {
      assert(!(libDir / s"$m.developer_verus.rs").exists, s"a default stub for $m was written")
      assert(!(crates / "GumboLib" / "src" / s"$m.developer_gumbox.rs").exists, s"a default stub for $m was written")
    }
    assert(!(libDir / "helpers.rs").exists, "helpers.rs was written")
    // nor data_inv's module for the library, nor the declarations that would include it
    for (f <- Seq("libraries/GumboLib.rs", "libraries.rs", "lib.rs")) {
      assert(!(crates / "data_inv" / "src" / f).exists, s"data_inv/src/$f was written")
    }
  }

  "an existing project: the developer functions move with their edits, the manifest region is added, and a rerun changes nothing" in {
    val out = scratchBase / "migrate"
    val crates = preStep8Project(out, s => s)
    val r = runCodegen(out, clean = false)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    assert(r.warnings.elements.exists(m => m.text.value.contains("Moved developer functions out of") &&
      m.text.value.contains("librarySpecFunction_Assume.developer_verus.rs")), s"no move warning: ${r.warnings}")
    val lib = (crates / "GumboLib" / "src" / "lib.rs").read.value
    for (m <- Seq("librarySpecFunction_Assume", "librarySpecFunction_Guarantee")) {
      // no definition left (the wrappers' doc comments still name the gumbox one)
      assert(!s"(?m)^\\s*pub (open spec|exec) fn ${m}__developer_(verus|gumbox)".r.findFirstIn(lib).isDefined, lib)
      assert(lib.contains(s"// ${m}__developer_verus moved to crates/data_inv/src/libraries/GumboLib/$m.developer_verus.rs by HAMR codegen"), lib)
      assert(lib.contains(s"// ${m}__developer_gumbox moved to crates/GumboLib/src/$m.developer_gumbox.rs by HAMR codegen"), lib)
    }
    // the regions are the new ones
    assert(lib.contains("pub use data_inv::libraries::GumboLib::{"), lib)
    assert(!lib.contains("pub open spec fn normalLibraryFunction_spec"), lib)
    // the developer's edits moved along, docs included
    val verusFile = squash(crates / "data_inv" / "src" / "libraries" / "GumboLib" / "librarySpecFunction_Assume.developer_verus.rs")
    assert(verusFile.contains("moved here from // crates/GumboLib/src/lib.rs by HAMR codegen"), verusFile)
    assert(verusFile.contains("verus! { /// Developer-supplied Verus realization"), verusFile)
    assert(verusFile.contains("-> (res: bool) { // edited by the developer a[0] <= a[1] } }"), verusFile)
    val gumboxFile = squash(crates / "GumboLib" / "src" / "librarySpecFunction_Assume.developer_gumbox.rs")
    assert(gumboxFile.contains("{ // edited by the developer a[0] <= a[1] } }"), gumboxFile)
    assert((crates / "data_inv" / "src" / "libraries" / "GumboLib" / "helpers.rs").exists)
    assert((crates / "GumboLib" / "Makefile").exists && (crates / "data_inv" / "src" / "libraries" / "GumboLib.rs").exists)
    // Local's manifest: the region, holding the entry the older codegen wrote, once
    val toml = (crates / "Local" / "Cargo.toml").read.value
    assert(toml.contains(s"$depsBegin\ndata_inv = { path = \"../data_inv\" }\nForeign = { path = \"../Foreign\" }\n$depsEnd"), toml)
    assert(toml.split("\n").count(_.startsWith("Foreign =")) == 1, toml)

    // a rerun changes nothing
    val files = Seq(crates / "GumboLib" / "src" / "lib.rs", crates / "Local" / "Cargo.toml",
      crates / "data_inv" / "src" / "libraries" / "GumboLib" / "librarySpecFunction_Assume.developer_verus.rs",
      crates / "GumboLib" / "src" / "librarySpecFunction_Assume.developer_gumbox.rs")
    val before = files.map(_.read.value)
    val r2 = runCodegen(out, clean = false)
    assert(!r2.hasError, s"codegen reported errors: ${r2.errors}")
    assert(!r2.warnings.elements.exists(m => m.text.value.contains("Moved developer functions")), s"moved again: ${r2.warnings}")
    assert(files.map(_.read.value) == before, "a rerun changed a migrated file")

    if (proc"which cargo-verus".run().ok) {
      for (c <- Seq("data_inv", "GumboLib", "consumer_consumer")) {
        val (ok, outText) = make(crates / c, "verus")
        assert(ok, s"make verus failed in $c after the migration:\n$outText")
      }
    }
  }

  "a developer function that uses something of lib.rs doesn't move, and nothing of the library is written" in {
    val out = scratchBase / "migrate-helper"
    val withHelper: Predef.String => Predef.String = s => s
      .replace("    // edited by the developer\n    a[0] <= a[1]\n  }\n\n  /// Developer-supplied Verus realization",
        "    // edited by the developer\n    sorted01(a)\n  }\n\n  pub open spec fn sorted01(a: Gubmo_Structs_Arrays::MyArrayInt32) -> bool { a[0] <= a[1] }\n\n  /// Developer-supplied Verus realization")
    val crates = preStep8Project(out, withHelper)
    val libFile = crates / "GumboLib" / "src" / "lib.rs"
    assert(libFile.read.value.contains("sorted01(a)"), "the fixture edit did not apply")
    val before = libFile.read.value
    val tomlBefore = (crates / "GumboLib" / "Cargo.toml").read.value
    val r = runCodegen(out, clean = false)
    val errs = r.errors.elements.filter(m => m.text.value.contains("nor the files its developer functions now live in"))
    assert(errs.size == 1, s"expected one relocation error, got: ${r.errors}")
    assert(errs(0).text.value.contains("librarySpecFunction_Assume__developer_verus uses `sorted01`"), errs(0).text.value)
    nothingOfGumboLibWritten(crates, before, tomlBefore)
  }

  "a lib.rs whose regions can't be updated keeps its developer functions (Codex implementation review, P2)" in {
    val out = scratchBase / "migrate-marker"
    val crates = preStep8Project(out, s => s.replace("// BEGIN MARKER GUMBO RUST MARKER", "// BEGIN MARKER GUMBO RUST"))
    val before = (crates / "GumboLib" / "src" / "lib.rs").read.value
    val tomlBefore = (crates / "GumboLib" / "Cargo.toml").read.value
    val r = runCodegen(out, clean = false)
    val errs = r.errors.elements.filter(m => m.text.value.contains("nor the files its developer functions now live in"))
    assert(errs.size == 1 && errs(0).text.value.contains("lib.rs: it"), s"expected one relocation error, got: ${r.errors}")
    nothingOfGumboLibWritten(crates, before, tomlBefore)
  }

  "a developer function defined both in lib.rs and in its file is an error" in {
    val out = scratchBase / "migrate-twice"
    val crates = preStep8Project(out, s => s)
    val dst = crates / "data_inv" / "src" / "libraries" / "GumboLib" / "librarySpecFunction_Guarantee.developer_verus.rs"
    dst.up.mkdirAll()
    dst.writeOver("// This file will not be overwritten if HAMR codegen is rerun\nverus! {\n}\n")
    val before = (crates / "GumboLib" / "src" / "lib.rs").read.value
    val r = runCodegen(out, clean = false)
    assert(r.errors.elements.exists(m => m.text.value.contains("librarySpecFunction_Guarantee__developer_verus is defined both here") &&
      m.text.value.contains("delete the one here")), s"no defined-twice error: ${r.errors}")
    assert((crates / "GumboLib" / "src" / "lib.rs").read.value == before, "lib.rs changed")
  }

  "libraries that call each other in a cycle are found, and an acyclic set is not" in {
    import org.sireum.hamr.codegen.microkit.plugins.gumbo.GumboRustPlugin
    val libs = ISZ[String]("A", "B", "C", "D")
    val cyclic = Map.empty[String, Set[String]] + "A" ~> Set.empty[String].+("B") +
      "B" ~> Set.empty[String].+("C") + "C" ~> Set.empty[String].+("A")
    assert(GumboRustPlugin.libraryDependencyCycle(libs, cyclic) == Some(ISZ[String]("A", "B", "C", "A")))
    // a diamond is not a cycle
    val diamond = Map.empty[String, Set[String]] + "A" ~> (Set.empty[String] ++ ISZ[String]("B", "C")) +
      "B" ~> Set.empty[String].+("D") + "C" ~> Set.empty[String].+("D")
    assert(GumboRustPlugin.libraryDependencyCycle(libs, diamond) == None[ISZ[String]]())
  }

  "the result name differs from every parameter name" in {
    val local = squashS(libRs("Local"))
    assert(local.contains("pub fn resultNames(res: i32, res_: i32) -> (res__: bool) ensures res__ == resultNames_spec(res, res_), { true }"), local)
  }

  // ---- plan step 8b: verified executable library functions ----

  val execDir: Os.Path = sysmlDir.up / "sysml-exec"

  lazy val execReporter: Reporter = runModel(execDir, "Top_impl_Instance.json", scratchBase / "lib-exec", clean = true)

  lazy val execGenerated: Os.Path = {
    val r = execReporter
    r.printMessages()
    assert(!r.hasError, "codegen of models/GumboLibrary/sysml-exec reported errors")
    scratchBase / "lib-exec" / "microkit"
  }

  def levelOps: Predef.String = squash(execGenerated / "crates" / "LevelOps" / "src" / "lib.rs")

  "a library function requires its parameters' invariants and ensures its result's" in {
    val lib = levelOps
    assert(lib.contains("pub fn next(l: LibExec::Level) -> (res: i32) requires // D-Inv LibExec::Level, parameter l " +
      "data_inv::LibExec::D_Inv_Level_spec(l), ensures res == next_spec(l), { (l.amount + 1i32) }"), lib)
    assert(lib.contains("pub fn keep(l: LibExec::Level) -> (res: LibExec::Level) requires // D-Inv LibExec::Level, parameter l " +
      "data_inv::LibExec::D_Inv_Level_spec(l), ensures res == keep_spec(l), // D-Inv LibExec::Level::Bounded, result " +
      "data_inv::LibExec::Level_Bounded_spec(res), // D-Inv LibExec::Level, result data_inv::LibExec::D_Inv_Level_spec(res), { l }"), lib)
    // the quantifier's helper requires the function's requires, keeps it as an invariant, and
    // gets the array as a parameter
    assert(lib.contains("fn allNext__q0(ls: LibExec::Levels) -> (r: bool) requires // D-Inv LibExec::Levels, parameter ls " +
      "data_inv::LibExec::D_Inv_Levels_spec(ls), ensures"), lib)
    assert(lib.contains("next(ls[(q__i) as usize]) > 0i32"), lib)
    assert(lib.contains("pub fn ratio(a: u32, b: u32) -> (res: bool) ensures res == ratio_spec(a, b), { (!(b != 0u32) || ((a / b) <= a)) }"), lib)
  }

  "a library function that can't be verified keeps GUMBOX's rendering, with a warning, and so does its caller" in {
    val warnings = execReporter.warnings.elements.map(_.text.value)
    assert(warnings.exists(w => w.contains("GUMBO library function LevelOps::half is not verified (signed division")), warnings)
    assert(warnings.exists(w => w.contains("GUMBO library function LevelOps::halfPositive is not verified (it calls LevelOps::half, which is not verified)")), warnings)
    val lib = levelOps
    assert(lib.contains("// Not verified, so verified code can't call them"), lib)
    assert(lib.contains("pub fn half(x: i32) -> i32"), lib)
    assert(lib.contains("pub fn halfPositive(x: i32) -> bool"), lib)
    assert(!lib.contains("pub fn half(x: i32) -> (res"), lib)
  }

  "a quantifier's helper avoids the model's names, and a nested one requires the enclosing range (Codex implementation review)" in {
    val lib = levelOps
    // a parameter named r, a quantified variable named lo
    assert(lib.contains("fn renamed__q0(r: LibExec::Levels) -> (r_: bool) requires"), lib)
    assert(lib.contains("let q__lo_: i128 = 0i128; let q__hi: i128 = 3i128; if q__lo_ > q__hi { return true; } let mut q__lo: i128 = q__lo_; loop"), lib)
    assert(lib.contains("next(r[(q__lo) as usize]) > 0i32"), lib)
    // the inner quantifier's helper takes i and requires its range, which keeps ls[i] in bounds
    assert(lib.contains("fn nested__q1(ls: LibExec::Levels, i: i128) -> (r: bool) requires // D-Inv LibExec::Levels, parameter ls " +
      "data_inv::LibExec::D_Inv_Levels_spec(ls), 0 <= i && i <= 3,"), lib)
    assert(lib.contains("{ nested__q0(ls) }") && lib.contains("nested__q1(ls, q__i)"), lib)
    // in its contract, the i128 parameter i indexes the spec as an int; the guard before the
    // inner quantifier is one of its requires
    assert(lib.contains("0 <= i && i <= 3, ls[(i as int)].amount >= 0i32, ensures r == (exists|j:int| 0 <= j <= (i as int) && "), lib)
    // an inclusive range ends at its last value, also at i128::MAX: no increment past it
    assert(lib.contains("if q__i == q__hi { return true; } q__i = q__i + 1i128;"), lib)
  }

  "an integer-valued conditional whose spec branches differ in type is not verified (Codex implementation review)" in {
    val out = scratchBase / "lib-mixed"
    val r = runModel(sysmlDir.up / "sysml-mixed", "Top_impl_Instance.json", out, clean = true)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    assert(r.warnings.elements.exists(m => m.text.value.contains("GUMBO library function Mixed::mixedBranches is not verified " +
      "(an integer-valued conditional whose branches the spec renders at different types)")), s"no warning: ${r.warnings}")
    val lib = squash(out / "microkit" / "crates" / "Mixed" / "src" / "lib.rs")
    assert(lib.contains("pub fn mixedBranches( a: u32, b: u32) -> bool"), lib)
    assert(!lib.contains("pub fn mixedBranches(a: u32, b: u32) -> (res"), lib)
  }

  "the developer's realization of a library spec method requires the parameters' invariants" in {
    val stub = squash(execGenerated / "crates" / "LevelOps" / "src" / "acceptable.developer_gumbox.rs")
    assert(stub.contains("pub exec fn acceptable__developer_gumbox(l: LibExec::Level) -> (res: bool) requires " +
      "// D-Inv LibExec::Level, parameter l data_inv::LibExec::D_Inv_Level_spec(l), ensures res == acceptable__developer_verus(l), {"), stub)
    assert(levelOps.contains("pub fn acceptable(l: LibExec::Level) -> (res: bool) requires // D-Inv LibExec::Level, parameter l " +
      "data_inv::LibExec::D_Inv_Level_spec(l), ensures res == acceptable_spec(l), { acceptable__developer_gumbox(l) }"), levelOps)
    // GumboLib's spec methods take an array without an invariant: no requires
    val gumbox = squash(generated / "crates" / "GumboLib" / "src" / "librarySpecFunction_Assume.developer_gumbox.rs")
    assert(gumbox.contains("-> (res: bool) ensures res == librarySpecFunction_Assume__developer_verus(a), {"), gumbox)
  }

  // the consumer's compute entry point, with `code` at its start
  def withConsumerCode(crates: Os.Path, code: Predef.String): Unit = {
    val app = crates / "consumer_consumer" / "src" / "component" / "consumer_consumer_app.rs"
    val text = app.read.value
    val anchor = "pub fn timeTriggered"
    val i = text.indexOf(anchor)
    assert(i >= 0, s"no $anchor in ${app}")
    val open = text.indexOf("{", text.indexOf(")", i))
    app.writeOver(String(text.substring(0, open + 1) + "\n" + code + "\n" + text.substring(open + 1)))
  }

  "Verus: the library verifies, and a component may call it only with values that satisfy its invariants" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val crates = scratchBase / "lib-exec-verify" / "crates"
    crates.removeAll()
    crates.up.mkdirAll()
    (execGenerated / "crates").copyOverTo(crates)
    for (c <- Seq("data_inv", "LevelOps")) {
      val (ok, out) = make(crates / c, "verus")
      assert(ok, s"make verus failed in $c:\n$out")
    }
    // the in port's value satisfies Level's invariant (its getter ensures it)
    withConsumerCode(crates, "    let l = api.get_level();\n    let n = ::LevelOps::next(l);")
    val (ok, out) = make(crates / "consumer_consumer", "verus")
    assert(ok, s"make verus failed in consumer_consumer:\n$out")
    // a value made locally need not (firewall-simple's stale field)
    (execGenerated / "crates" / "consumer_consumer").copyOverTo(crates / "consumer_consumer")
    withConsumerCode(crates, "    let l = LibExec::Level { amount: -1i32 };\n    let n = ::LevelOps::next(l);")
    val (ok2, out2) = make(crates / "consumer_consumer", "verus")
    assert(!ok2 && out2.contains("precondition not satisfied"), s"Verus accepted a call that breaks next's requires:\n$out2")
  }

  "Verus rejects a library function whose machine arithmetic can overflow" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    val out = scratchBase / "lib-overflow"
    val r = runModel(sysmlDir.up / "sysml-overflow", "Top_impl_Instance.json", out, clean = true)
    assert(!r.hasError, s"codegen reported errors: ${r.errors}")
    val raw = out / "microkit" / "crates" / "Raw"
    assert(squash(raw / "src" / "lib.rs").contains("pub fn inc(x: i32) -> (res: i32) ensures res == inc_spec(x), { (x + 1i32) }"))
    val (ok, text) = make(raw, "verus")
    assert(!ok && text.contains("possible arithmetic underflow/overflow"), s"Verus accepted x + 1 on an unbounded i32:\n$text")
  }
}
