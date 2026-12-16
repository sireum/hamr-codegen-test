package org.sireum.hamr.codegen.test.gumboc

// The C GUMBOX's edge-shape model (models/GumboC/oracle) generated for the JVM by arsit, and the
// generated Slang project type checked: its contracts hold Z literals beyond Int (2^31 and above),
// which arsit once printed bare (not valid Slang: they need z"...").

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.test.microkit.{MicrokitTestUtil, MicrokitTests}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.lang.{ast => AST}
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboXOracleModelTest extends TestSuite {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "oracle"

  "a Z literal beyond Int prints as z\"...\"" in {
    def lit(v: Predef.String): Predef.String = AST.Exp.LitZ(Z(v).get, AST.Attr(None())).prettyST.render.value
    assert(lit("4294967296") == "z\"4294967296\"" && lit("-2147483649") == "z\"-2147483649\"", s"${lit("4294967296")} ${lit("-2147483649")}")
    assert(lit("2147483647") == "2147483647" && lit("-2147483648") == "-2147483648" && lit("5") == "5")
  }

  "the edge model's generated JVM project type checks" in {
    val o = Os.tempDir() / "gumbox-oracle-model"
    o.removeAll()
    val model = TestUtil.getModel(Some(modelDir / ".slang" / "top_impl_Instance.json"), None(), modelDir, ISZ(), "go", F)
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(modelDir.canon.value),
      packageName = Some("go"),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    reporter.printMessages()
    assert(!reporter.hasError, "JVM codegen of models/GumboC/oracle failed")
    // the generated project's tests need sergen's and SlangCheck's output (not produced here)
    for (f <- Os.Path.walk(o / "slang" / "src" / "test", F, F, (p: Os.Path) => p.ext == String("scala"))) f.remove()
    val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "proyek", "tipe", (o / "slang").value)).run()
    assert(r.ok, s"the generated project does not type check:\n${r.out}\n${r.err}")
  }

  "arsit's GumboX for the C GUMBOX's 2c model: a binder named like a state variable is no parameter; a data port's I_Guar_Guard takes an Option" in {
    val dir = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "gen"
    val o = Os.tempDir() / "gumbox-gen-model"
    o.removeAll()
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "gg", F)
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(dir.canon.value),
      packageName = Some("gg"),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    reporter.printMessages()
    assert(!reporter.hasError, "JVM codegen of models/GumboC/gen failed")
    val gx = Os.Path.walk(o / "slang" / "src", F, F, (p: Os.Path) => ops.StringOps(p.name).endsWith("g_t_gp_t_GumboX.scala"))
    assert(gx.size == 1, gx.string)
    val text = gx(0).read.value
    def paramsOf(method: Predef.String): Predef.String = {
      val i = text.indexOf(s"def $method")
      assert(i >= 0, s"no $method")
      val open = text.indexOf("(", i)
      text.substring(open + 1, text.indexOf("): B", open)).trim
    }
    assert(paramsOf("compute_spec_kShadow_guarantee") == "", paramsOf("compute_spec_kShadow_guarantee"))
    assert(paramsOf("I_Guar_Guard_d").contains("Option["), paramsOf("I_Guar_Guard_d"))
    for (f <- Os.Path.walk(o / "slang" / "src" / "test", F, F, (p: Os.Path) => p.ext == String("scala"))) f.remove()
    val r = Os.proc(ISZ[String](TestUtil.getSireum.value, "proyek", "tipe", (o / "slang").value)).run()
    assert(r.ok, s"the generated project does not type check:\n${r.out}\n${r.err}")
  }
}
