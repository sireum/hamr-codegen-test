package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2c0: arsit's datatype invariants are recursive -- a record with a field, or an
// array with elements, of a type with an invariant has one too -- so that the C GUMBOX's recursive
// invariants have a Slang oracle.  Generates models/GumboC for the JVM and checks the generated
// D_Inv_ methods, then runs them in the generated project.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.test.microkit.{MicrokitTestUtil, MicrokitTests}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.hamr.ir
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboXRecursiveInvariantTest extends TestSuite {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "sysml"

  def loadModel(): ir.Aadl = TestUtil.getModel(Some(modelDir / ".slang" / "top_impl_Instance.json"), None(), modelDir, ISZ(), "gc", F)

  def runJvmCodegen(model: ir.Aadl, o: Os.Path, reporter: Reporter): Unit = {
    o.removeAll()
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(modelDir.canon.value),
      packageName = Some("gc"),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
  }

  lazy val out: Os.Path = {
    val o = Os.tempDir() / "gumbox-recursive-invariants"
    o.removeAll()
    val model = loadModel()
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(modelDir.canon.value),
      packageName = Some("gc"),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    reporter.printMessages()
    assert(!reporter.hasError, "JVM codegen of models/GumboC failed")
    println(s"generated into $o")
    o / "slang"
  }

  def datatype(name: Predef.String): ops.StringOps = {
    val fs = Os.Path.walk(out / "src", F, F, (p: Os.Path) => p.name == String(s"$name.scala"))
    assert(fs.size == 1, s"expected one $name.scala, found ${fs.size}")
    ops.StringOps(fs(0).read)
  }

  "a record or array holding a type with an invariant gets a D_Inv that checks it" in {
    val outer = datatype("Outer_i")
    assert(outer.contains("def __field_inner_Invariant(") && outer.contains("D_Inv_Outer_i"),
      s"Outer_i does not check its field's invariant:\n${outer.s}")
    assert(!outer.contains("__field_n_Invariant"), "Outer_i checks a field without an invariant")
    val arr = datatype("RecArr")
    assert(arr.contains("def __elementsInvariant(") && arr.contains("def __fixedArraySizeInvariant("),
      s"RecArr does not check its size and its elements:\n${arr.s}")
    val rec = datatype("Rec_i")
    assert(rec.contains("def __field_vals_Invariant("), s"Rec_i does not check its fixed array field:\n${rec.s}")
  }

  // The generated D_Inv_ methods, run: the test file goes into the generated project, whose own
  // generated tests are removed (they need sergen's and SlangCheck's output, which this codegen
  // run, with stub tool callbacks, does not produce).
  "an invariant violated inside a field or an element violates the outer type's invariant (run)" in {
    val test = out / "src" / "test" / "util" / "gc" / "GumboC" / "RecursiveInvariantsTest.scala"
    for (f <- Os.Path.walk(out / "src" / "test", F, F, (p: Os.Path) => p.ext == String("scala"))) f.remove()
    test.up.mkdirAll()
    test.writeOver(
      """package gc.GumboC
        |
        |import org.sireum._
        |import org.scalatest.funsuite.AnyFunSuite
        |
        |class RecursiveInvariantsTest extends AnyFunSuite {
        |  test("recursive invariants") {
        |    val good = Rec_i.example()(t = F32(1.0f))
        |    val bad = good(t = F32(-1.0f))
        |    assert(Rec_i.D_Inv_Rec_i(good).value && !Rec_i.D_Inv_Rec_i(bad).value, "Rec_i's own invariant")
        |    val o = Outer_i.example()(inner = good)
        |    assert(Outer_i.D_Inv_Outer_i(o).value, "a valid Outer_i")
        |    assert(!Outer_i.D_Inv_Outer_i(o(inner = bad)).value, "Outer_i holding a bad Rec_i")
        |    assert(RecArr.D_Inv_RecArr(RecArr(IS[RecArr.I, Rec_i](good, good))).value, "a valid RecArr")
        |    assert(!RecArr.D_Inv_RecArr(RecArr(IS[RecArr.I, Rec_i](good, bad))).value, "RecArr with a bad last element")
        |    assert(!RecArr.D_Inv_RecArr(RecArr(IS[RecArr.I, Rec_i](bad, good))).value, "RecArr with a bad first element")
        |    // deeper: a record holding an array of records, and an array of arrays
        |    val goodArr = RecArr(IS[RecArr.I, Rec_i](good, good))
        |    val badArr = RecArr(IS[RecArr.I, Rec_i](good, bad))
        |    assert(Holder_i.D_Inv_Holder_i(Holder_i(goodArr)).value && !Holder_i.D_Inv_Holder_i(Holder_i(badArr)).value, "Holder_i")
        |    assert(RecArrArr.D_Inv_RecArrArr(RecArrArr(IS[RecArrArr.I, RecArr](goodArr, goodArr))).value &&
        |      !RecArrArr.D_Inv_RecArrArr(RecArrArr(IS[RecArrArr.I, RecArr](goodArr, badArr))).value, "RecArrArr")
        |    // an exception after a false part is the result: a's invariant is false, b's divides by zero
        |    assert(Pair_i.D_Inv_Pair_i(Pair_i(good, Div_i(S32(4), S32(2)))).value, "a valid Pair_i")
        |    assert(!Pair_i.D_Inv_Pair_i(Pair_i(bad, Div_i(S32(4), S32(2)))).value, "Pair_i with a false part")
        |    assert(scala.util.Try(Pair_i.D_Inv_Pair_i(Pair_i(bad, Div_i(S32(4), S32(0))))).isFailure,
        |      "an exception after a false part was hidden")
        |    // arrays: every element is checked, so a false element does not hide a later exception
        |    val falseDiv = Div_i(S32(-4), S32(2))
        |    val throwDiv = Div_i(S32(4), S32(0))
        |    val okDiv = Div_i(S32(4), S32(2))
        |    assert(!DivArr.D_Inv_DivArr(DivArr(IS[DivArr.I, Div_i](okDiv, falseDiv))).value, "DivArr with a false element")
        |    assert(scala.util.Try(DivArr.D_Inv_DivArr(DivArr(IS[DivArr.I, Div_i](falseDiv, throwDiv)))).isFailure,
        |      "a false element hid a later element's exception")
        |    assert(scala.util.Try(DivArr.D_Inv_DivArr(DivArr(IS[DivArr.I, Div_i](throwDiv, falseDiv)))).isFailure,
        |      "an element's exception was lost")
        |  }
        |}
        |""".stripMargin)
    val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "proyek", "test", "--classes", "gc.GumboC.RecursiveInvariantsTest", out.value)).run()
    assert(r.ok && ops.StringOps(r.out).contains("Tests: succeeded 1, failed 0"), s"the generated invariants do not behave:\n${r.out}\n${r.err}")
  }

  "an invariant whose id collides with a generated helper is a codegen error" in {
    // Rec_i's invariant renamed __field_vals: its method __field_vals_Invariant is also the helper
    // for Rec_i's field vals
    def annex(a: ir.Annex): ir.Annex = a.clause match {
      case g: ir.GclSubclause if g.invariants.nonEmpty =>
        a(clause = g(invariants = g.invariants.map((i: ir.GclInvariant) => if (i.id == String("nonNegative")) i(id = String("__field_vals")) else i)))
      case _ => a
    }
    def component(c: ir.Component): ir.Component =
      c(annexes = c.annexes.map(annex _), subComponents = c.subComponents.map(component _))
    val m = loadModel()
    val model = m(dataComponents = m.dataComponents.map(component _), components = m.components.map(component _))
    val reporter = Reporter.create
    runJvmCodegen(model, Os.tempDir() / "gumbox-invariant-collision", reporter)
    assert(reporter.hasError && reporter.messages.elements.exists(e => ops.StringOps(e.text).contains("__field_vals_Invariant is generated twice")),
      s"no collision error:\n${reporter.messages.elements.map(_.text).mkString("\n")}")
  }

  // The recursive invariants must transpile to C: an app that reaches every new D_Inv_ (Codex
  // reproduced the transpiler rejecting the earlier map/filter version's function values).
  "the recursive invariants transpile to C when an app reaches them" in {
    val d = Os.tempDir() / "gumbox-invariants-transpile"
    d.removeAll()
    (d / "probe").mkdirAll()
    (d / "probe" / "RecApp.scala").writeOver(
      """// #Sireum
        |package gc
        |
        |import org.sireum._
        |
        |object RecApp extends App {
        |  def main(args: ISZ[String]): Z = {
        |    val r = GumboC.Rec_i.example()
        |    val a = GumboC.RecArr(IS[GumboC.RecArr.I, GumboC.Rec_i](r, r))
        |    println(GumboC.Rec_i.D_Inv_Rec_i(r))
        |    println(GumboC.RecArr.D_Inv_RecArr(a))
        |    println(GumboC.Outer_i.D_Inv_Outer_i(GumboC.Outer_i.example()))
        |    println(GumboC.Holder_i.D_Inv_Holder_i(GumboC.Holder_i(a)))
        |    println(GumboC.RecArrArr.D_Inv_RecArrArr(GumboC.RecArrArr(IS[GumboC.RecArrArr.I, GumboC.RecArr](a, a))))
        |    println(GumboC.Pair_i.D_Inv_Pair_i(GumboC.Pair_i.example()))
        |    println(GumboC.DivArr.D_Inv_DivArr(GumboC.DivArr.example()))
        |    return 0
        |  }
        |}
        |""".stripMargin)
    val sep = if (Os.isWin) ";" else ":"
    val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "slang", "transpilers", "c",
      "--sourcepath", s"${(out / "src" / "main").value}$sep${(d / "probe").value}", "--apps", "gc.RecApp",
      "--output-dir", (d / "c").value)).run()
    assert(r.ok, s"the recursive invariants do not transpile:\n${r.out}\n${r.err}")
  }
}
