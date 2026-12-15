package org.sireum.hamr.codegen.test.gumboc

// A datatype invariant that indexes its array field (`a#(0) <= a#(1)`): the GUMBO resolver writes the
// field explicitly, `(this).a(i)`; arsit's D_Inv_<T>(value) must read it from `value`, not from the
// companion object. Generates models/GumboC/invariant-index for the JVM, checks the generated
// invariant, then runs it in the generated project.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.test.microkit.{MicrokitTestUtil, MicrokitTests}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboXIndexedInvariantTest extends TestSuite {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "invariant-index"

  lazy val out: Os.Path = {
    val o = Os.tempDir() / "gumbox-indexed-invariant"
    o.removeAll()
    val model = TestUtil.getModel(Some(modelDir / ".slang" / "top_impl_Instance.json"), None(), modelDir, ISZ(), "gi", F)
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(modelDir.canon.value),
      packageName = Some("gi"),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    reporter.printMessages()
    assert(!reporter.hasError, "JVM codegen of models/GumboC/invariant-index failed")
    println(s"generated into $o")
    o / "slang"
  }

  "the generated invariant reads its indexed field from value" in {
    val fs = Os.Path.walk(out / "src", F, F, (p: Os.Path) => p.name == String("AH_i.scala"))
    assert(fs.size == 1, s"expected one AH_i.scala, found ${fs.size}")
    val text = ops.StringOps(fs(0).read)
    // the invariant's definition: its signature line and the body on the next
    val lines = text.s.value.linesIterator.toSeq
    val i = lines.indexWhere(_.contains("def nonDecreasing_Invariant(value"))
    val inv = if (i < 0) "" else lines.slice(i, i + 2).mkString("\n")
    assert(inv.nonEmpty && !inv.contains("this") && inv.contains("value.a"), s"D_Inv's invariant:\n$inv")
  }

  // the generated project's own tests are removed (they need sergen's and SlangCheck's output, which
  // this codegen run, with stub tool callbacks, does not produce)
  "the generated invariant holds for an ordered array and not otherwise (run)" in {
    val test = out / "src" / "test" / "util" / "gi" / "Invariant_Index" / "IndexedInvariantTest.scala"
    for (f <- Os.Path.walk(out / "src" / "test", F, F, (p: Os.Path) => p.ext == String("scala"))) f.remove()
    test.up.mkdirAll()
    test.writeOver(
      """package gi.Invariant_Index
        |
        |import org.sireum._
        |import org.scalatest.funsuite.AnyFunSuite
        |
        |class IndexedInvariantTest extends AnyFunSuite {
        |  test("an invariant indexing its array field") {
        |    def ah(x: Int, y: Int): AH_i = AH_i(Arr(IS[Arr.I, S8](S8.fromZ(x), S8.fromZ(y), S8.fromZ(0), S8.fromZ(0))))
        |    assert(AH_i.D_Inv_AH_i(ah(1, 2)).value, "1 <= 2")
        |    assert(AH_i.D_Inv_AH_i(ah(2, 2)).value, "2 <= 2")
        |    assert(!AH_i.D_Inv_AH_i(ah(3, 2)).value, "3 > 2")
        |  }
        |}
        |""".stripMargin)
    val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "proyek", "test", "--classes", "gi.Invariant_Index.IndexedInvariantTest", out.value)).run()
    assert(r.ok && ops.StringOps(r.out).contains("Tests: succeeded 1, failed 0"), s"the generated invariant does not behave:\n${r.out}\n${r.err}")
  }
}
