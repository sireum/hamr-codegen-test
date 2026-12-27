package org.sireum.hamr.codegen.test.microkit

// Regression tests for the rendering of GUMBO expressions into Verus specs (SlangExpUtil) and
// into the verified executable library functions (GumboRustLibraryExec, plan step 8b; until
// then the library crate held GUMBOX's plain-Rust rendering, which these tests checked). Each
// GUMBO library function in models/GumboExpRendering exercises a shape that used to be
// rendered with a different meaning, or not compile:
//
//   orOverCondAnd        `(a and b) | c` was emitted as `a && b | c`, which Rust parses as
//                        `a && (b | c)` (Slang's && binds tighter than |, Rust's looser)
//   existsOr/Implies     an `exists` body `A | B` (or `A implies B`) was emitted as
//                        `range && A || B`, letting B hold outside the range
//   forallLeftOf*        a quantifier as a left operand captured the parent op and its right
//                        operand (a Verus quantifier's body extends as far right as possible)
//   twoQuantifiers       only the first quantifier of an expression got a #[trigger]; Verus
//                        rejected the second ("Could not automatically infer triggers")
//   bigLit               a Z literal beyond Int was rendered with Slang's printer, z"4294967296"
//
// The tests check the generated Rust and Verus text (whitespace-normalized), and verify the
// generated crates with Verus when cargo-verus is on the PATH (cancelled otherwise).
//
// The model's AIR (sysml/.slang/Top_impl_Instance.json) is checked in; to regenerate it, run
// `sireum hamr sysml codegen` on sysml/GumboExpRendering.sysml with the AADL/HAMR SysML
// libraries on the sourcepath and `--system-name GumboExpRendering::Top_impl`. That records
// source positions as absolute file:/// URIs, which exist only on the machine that ran it and
// fail the Microkit report's position checks elsewhere: rewrite them to the OSATE-style
// `/sysml/GumboExpRendering.sysml` (resolved against workspaceRootDir) before checking it in.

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

class GumboExpRenderingTests extends TestSuite with TestScratch {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboExpRendering"
  val sysmlDir: Os.Path = modelDir / "sysml"
  val scratch: Os.Path = scratchBase / "hamr-gumbo-exp-rendering-test"

  def loadModel(): Aadl =
    TestUtil.getModel(Some(sysmlDir / ".slang" / "Top_impl_Instance.json"), None(), sysmlDir, ISZ(), "ger", F)

  def runCodegen(model: Aadl, out: Os.Path): Reporter = {
    out.removeAll()
    val opts = MicrokitTests.baseOptions(
      workspaceRootDir = Some(sysmlDir.canon.value),
      packageName = Some("ger"),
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
    val out = scratch / "generated"
    val r = runCodegen(loadModel(), out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/GumboExpRendering reported errors")
    out / "microkit"
  }

  // The GUMBO library crate, with runs of whitespace collapsed so that the checks do not
  // depend on how the renderer breaks lines.
  lazy val libText: Predef.String = {
    val lib = generated / "crates" / "ExpLib" / "src" / "lib.rs"
    assert(lib.exists, s"$lib was not generated")
    lib.read.value.replaceAll("\\s+", " ")
  }

  // The library crate's verified executable functions are in its `verus! {` block (plan step
  // 8b); the Verus spec functions live in data_inv's module for the library (plan step 8a)
  lazy val verusStart: Int = {
    val i = libText.indexOf("verus! {")
    assert(i >= 0, "no verus! block in the generated ExpLib crate")
    i
  }
  lazy val execText: Predef.String = libText.substring(verusStart)
  lazy val verusText: Predef.String = {
    val lib = generated / "crates" / "data_inv" / "src" / "libraries" / "ExpLib.rs"
    assert(lib.exists, s"$lib was not generated")
    lib.read.value.replaceAll("\\s+", " ")
  }

  def assertRendered(text: Predef.String, kind: Predef.String, fn: Predef.String, expected: Predef.String): Unit = {
    if (!text.contains(expected)) {
      // show only the offending function, not the whole crate
      val start = text.indexOf(s"fn $fn")
      val actual = if (start < 0) "<not generated>" else text.substring(start, scala.math.min(text.length, start + 240))
      fail(s"$kind rendering of $fn:\n  expected: $expected\n  actual:   $actual ...")
    }
  }

  // ------------------------------------------------------------------------------------------
  // verified executable functions (plan step 8b)

  "exec: every operation is parenthesized, and `|` short-circuits like `and`" in {
    assertRendered(execText, "exec", "orOverCondAnd", "{ ((a && b) || c) }")
  }

  "exec: quantifiers are loops in helpers, each with its own" in {
    assertRendered(execText, "exec", "existsOr", "{ existsOr__q0(v) }")
    assertRendered(execText, "exec", "existsOr__q0",
      "if ((v[(q__i) as usize] == 1u8) || (v[(q__i) as usize] == 2u8)) { return true; }")
    assertRendered(execText, "exec", "existsImplies__q0",
      "if (!(v[(q__i) as usize] == 1u8) || (v[((q__i + 1i128)) as usize] == 2u8)) { return true; }")
    assertRendered(execText, "exec", "forallLeftOfImplies", "{ (!forallLeftOfImplies__q0(v, b) || b) }")
    assertRendered(execText, "exec", "forallLeftOfOr", "{ (forallLeftOfOr__q0(v, b) || b) }")
    assertRendered(execText, "exec", "twoQuantifiers", "{ (twoQuantifiers__q0(v) && twoQuantifiers__q1(v)) }")
    assertRendered(execText, "exec", "twoQuantifiers__q1", "if (v[((q__j + 4i128)) as usize] == 1u8) { return true; }")
    // each helper's postcondition is its quantifier as the spec renders it
    assertRendered(execText, "exec", "existsOr__q0",
      "ensures r == (exists|i:int| 0 <= i <= 3 && ((#[trigger] v[i] == 1u8) || (v[i] == 2u8))),")
  }

  "exec: a Z literal beyond Int renders as a number, not Slang's z\"...\"" in {
    // (the library's plain-Rust rendering is its verified exec code since plan step 8b: the bounds,
    // the index and the helper's postcondition)
    assertRendered(execText, "exec", "bigLit__q0", "let q__lo: i128 = 4294967295i128; let q__hi: i128 = 4294967296i128;")
    assertRendered(execText, "exec", "bigLit__q0", "if !(v[((q__i - 4294967295i128)) as usize] == 0u8) { return false; }")
    assertRendered(execText, "exec", "bigLit__q0",
      "ensures r == (forall|i:int| 4294967295 <= i <= 4294967296 ==> #[trigger] v[i - 4294967295] == 0u8),")
  }

  // ------------------------------------------------------------------------------------------
  // Verus

  "Verus: a Z literal beyond Int renders as a number, not Slang's z\"...\"" in {
    assertRendered(verusText, "Verus", "bigLit", "forall|i:int| 4294967295 <= i <= 4294967296 ==> #[trigger] v[i - 4294967295] == 0u8")
  }

  "Verus: an exists body looser than the range guard is parenthesized" in {
    assertRendered(verusText, "Verus", "existsOr",
      "exists|i:int| 0 <= i <= 3 && ((#[trigger] v[i] == 1u8) || (v[i] == 2u8))")
    assertRendered(verusText, "Verus", "existsImplies",
      "exists|i:int| 0 <= i <= 3 && ((#[trigger] v[i] == 1u8) ==> (v[i + 1] == 2u8))")
  }

  "Verus: a quantifier as a left operand is parenthesized" in {
    assertRendered(verusText, "Verus", "forallLeftOfImplies",
      "(forall|i:int| 0 <= i <= 3 ==> #[trigger] v[i] == 0u8) ==> b")
    assertRendered(verusText, "Verus", "forallLeftOfOr",
      "(forall|i:int| 0 <= i <= 3 ==> #[trigger] v[i] == 0u8) || b")
  }

  "Verus: every quantifier of an expression gets a trigger" in {
    assertRendered(verusText, "Verus", "twoQuantifiers",
      "(forall|i:int| 0 <= i <= 3 ==> #[trigger] v[i] == 0u8) && exists|j:int| 0 <= j <= 3 && #[trigger] v[j + 4] == 1u8")
  }

  "Verus: the generated crates verify" in {
    if (!proc"which cargo-verus".run().ok) cancel("cargo-verus is not on the PATH")
    // Verus checks that initialize puts every output data port (O3).  No GUMBO guarantee fixes
    // the value of the producer's `output`, so its generated stub puts the type's default under
    // a TODO, and verifies as generated
    val app = generated / "crates" / "producer_producer" / "src" / "component" / "producer_producer_app.rs"
    val appText = app.read.value
    assert(appText.contains("// TODO: the type's default, not an initial value from the model: choose the initial value of output data port output"),
      s"$app has no TODO for the output data port output")
    assert(appText.contains("api.put_output("), s"$app doesn't put the output data port output")
    // the producer crate depends on ExpLib, so verifying it also checks ExpLib's spec fns
    val r = proc"make verus".at(generated / "crates" / "producer_producer").run()
    assert(r.ok, s"make verus failed:\n${r.out}\n${r.err}")
  }

  // ------------------------------------------------------------------------------------------
  // GUMBOX (the runtime checks): a clause that reads an event port's value without testing its
  // presence is guarded with it (GumboXRustUtil.presenceGuarded; MicrokitTests' temp-control
  // golden has the guarded clause).  Whether a clause reads or tests a port is a whole-name match.

  "GUMBOX: a port is read or tested only under its whole name" in {
    import org.sireum.hamr.codegen.microkit.plugins.gumbo.GumboXRustUtil
    assert(GumboXRustUtil.mentions("api_x.unwrap().degrees == 72i32", "api_x.unwrap()"))
    assert(GumboXRustUtil.mentions("(a & api_x.unwrap().v)", "api_x.unwrap()"))
    // another port's name that ends with it, or starts with it
    assert(!GumboXRustUtil.mentions("xapi_x.unwrap().v", "api_x.unwrap()"))
    assert(!GumboXRustUtil.mentions("api_x2.unwrap().v", "api_x.unwrap()"))
    assert(GumboXRustUtil.mentions("implies!(api_x.is_some(), api_x.unwrap().v > 0)", "api_x.is_some()"))
    assert(!GumboXRustUtil.mentions("my_api_x.is_some()", "api_x.is_some()"))
  }
}
