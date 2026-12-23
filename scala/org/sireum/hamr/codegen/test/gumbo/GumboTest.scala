package org.sireum.hamr.codegen.test.gumbo

import org.scalatest.BeforeAndAfterAll
import org.sireum.hamr.codegen.common.util.HamrCli.CodegenHamrPlatform
import org.sireum.hamr.codegen.test.CodegenTest
import org.sireum.hamr.codegen.test.CodegenTest.{TestResources, baseOptions}
import org.sireum.hamr.codegen.test.util.TestMode
import org.sireum.{B, F, ISZ, None, Os, Some, T, ops}

class GumboTest extends CodegenTest with BeforeAndAfterAll {

  val testResources: TestResources = CodegenTest.defaultTestLayout(getClass())

  override def generateExpected: B = F || super.generateExpected

  val phantomReady: B = T

  val superModes: ISZ[TestMode.Type] = {
    if (!phantomReady && ops.ISZOps(super.testModes).contains(TestMode.phantom)) {
      println(s"\n\n\nRemoving ${TestMode.phantom} test mode from ${this.getClass.getSimpleName}\n\n\n")
      super.testModes - TestMode.phantom
    }
    else {
      super.testModes
    }
  }

  println(s"""\nRemoving ${TestMode.generated_unit_tests} test mode from ${this.getClass.getSimpleName}
             |as testComputeCB may try to fetch from outgoing data ports that are not populated
             |via the example behavior code that Codegen generates for compute entrypoints.\n""".stripMargin)

  override def testModes: ISZ[TestMode.Type] = {
    return (superModes :+ TestMode.sergen :+ TestMode.slangcheck :+ TestMode.logika) - TestMode.generated_unit_tests
  }

  override def afterAll(): Unit = {
    /*
    val rdir = rootResultDir / resultDir.get
    assert(rdir.exists, rdir.value)
    val t = Os.home / "temp" / "gtest"
    rdir.copyOverTo(t)
    */
  }

  "data-invariants" in {
    val name = "data-invariants"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "integration-contracts" in {
    val name = "integration-contracts"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "handler-only" in {
    // a sporadic thread whose only compute contracts are handler guarantees still gets a CEP-Post
    val name = "handler-only"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))
    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "array-handler" in {
    // a handler on an array-typed event data port (arsit took the port's AADL type from its Slang typing,
    // IS[I, E], and halted)
    val name = "array-handler"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))
    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "handler-only--runtime-monitoring" in {
    // the runtime monitor observes each handler of a sporadic dispatch separately; its hooks record
    // each outgoing event port's put count before a handler, so each post-state shows only the
    // event outputs that handler put
    val name = "handler-only"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))
    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}--runtime-monitoring", modelDir, model, None(),
      baseOptions(platform = platform, runtimeMonitoring = T),
      None(), None(), ISZ())
  }

  "enum-test" in {
    val name = "enum-test"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "initialize-entrypoint" in {
    val name = "initialize-entrypoint"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "compute-entrypoint" in {
    val name = "compute-entrypoint"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "isolette" in {
    val name = "isolette"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }

  "rts" in {
    val name = "RTS-aadl"
    val modelDir = testResources.modelsDir / name
    val model = Some(getJson(modelDir))

    var platform: CodegenHamrPlatform.Type = CodegenHamrPlatform.JVM
    testAir(s"$name--${platform}", modelDir, model, None(),
      baseOptions(platform = platform),
      None(), None(), ISZ())
  }


  def getJson(d: Os.Path): Os.Path = {
    val cands = Os.Path.walk(d, T, F, p => p.isFile && p.up.name.native == ".slang" && p.ext.native == "json")
    assert(cands.size == 1, s": Inspect json files in ${d.toUri}: $cands")
    return cands(0)
  }
}
