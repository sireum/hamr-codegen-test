package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.test.util.TestMode
import org.sireum.test.TestSuite
import Ros2Tests._
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.ros2.RosUtil

class Ros2Tests extends TestSuite with Ros2TestUtil {

  override val generateExpected: B = F || super.generateExpected

  val verbose: B = F

  override def testModes: ISZ[TestMode.Type] =
    super.testModes// :+ TestMode.compile

  val root: Os.Path = Os.path(implicitly[sourcecode.File].value).up.up.up.up.up.up.up.up
  val resourceDir: Os.Path = root / "resources"
  val expectedRoot: Os.Path = resourceDir / "expected" / "ros2"
  val resultsRoot: Os.Path = root / "results" / "ros2"

  val codegen_base: Os.Path = resourceDir / "models" / "CodeGenTest_Base"

  val ros_base: Os.Path = resourceDir / "models" / "Ros2"

  "building_control_gen_mixed_lax" in {
    val testName = "building_control_gen_mixed"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "building_control_gen_mixed_strict" in {
    val testName = "building_control_gen_mixed"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "isolette_lax" in {
    val testName = "isolette"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "isolette_strict" in {
    val testName = "isolette"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // TODO: Fix/implement PCA Pump to-do types
  "pca-pump_lax" ignore {
    val testName = "pca-pump"
    val root = codegen_base / testName
    val airFile = getAir(root / "pca")
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  // TODO: Fix/implement PCA Pump to-do types
  "pca-pump_strict" ignore {
    val testName = "pca-pump"
    val root = codegen_base / testName
    val airFile = getAir(root / "pca")
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "datatype-examples_lax" in {
    val testName = "datatype-examples"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "datatype-examples_strict" in {
    val testName = "datatype-examples"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "fan_in_fan_out_lax" in {
    val testName = "fan_in_fan_out"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "fan_in_fan_out_strict" in {
    val testName = "fan_in_fan_out"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // ----------------------------------
  // Inverted Port/Topic Binding Tests
  // ----------------------------------

  "building_control_gen_mixed_lax_inverted_topics" in {
    val testName = "building_control_gen_mixed_inverted_topics"
    val rootName = "building_control_gen_mixed"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "building_control_gen_mixed_strict_inverted_topics" in {
    val testName = "building_control_gen_mixed_inverted_topics"
    val rootName = "building_control_gen_mixed"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "isolette_lax_inverted_topics" in {
    val testName = "isolette_inverted_topics"
    val rootName = "isolette"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "isolette_strict_inverted_topics" in {
    val testName = "isolette_inverted_topics"
    val rootName = "isolette"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "fan_in_fan_out_lax_inverted_topics" in {
    val testName = "fan_in_fan_out_inverted_topics"
    val rootName = "fan_in_fan_out"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "fan_in_fan_out_strict_inverted_topics" in {
    val testName = "fan_in_fan_out_inverted_topics"
    val rootName = "fan_in_fan_out"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  // ----------------------------------
  // Python Node Tests
  // ----------------------------------

  // Each is the Python twin of the C++ case of the same name above: same model, same options,
  // with --ros2-nodes-language Python (doc/Ros2PythonNodes-design.md).  ros2LaunchLanguage is not
  // set, since both launch formats are generated whatever it says.
  def testPython(testName: String, modelRoot: Os.Path, strict: B, inverted: B): Unit = {
    val airFile = getAir(modelRoot)
    assert (modelRoot.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = strict, invertTopicBinding = inverted,
      ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python), T, verbose)
  }

  // A periodic thread with no ports, beside an ordinary connected pair: the user stub's compute
  // entry point has nothing to read or publish (doc/Ros2PythonNodes-design.md, milestone 2)
  "periodic-portless_lax" in {
    val testName = "periodic-portless"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periodic-portless_strict" in {
    val testName = "periodic-portless"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periodic-portless_lax" in {
    testPython("python-periodic-portless", ros_base / "periodic-portless", F, F)
  }

  "python-periodic-portless_strict" in {
    testPython("python-periodic-portless", ros_base / "periodic-portless", T, F)
  }

  // Every input kind on both dispatch protocols: a periodic node consumes an event or event-data input
  // in the dispatch that sees it, a sporadic node dispatches on one (doc/Ros2PythonNodes-design.md,
  // milestone 3)
  "periodic-events_lax" in {
    val testName = "periodic-events"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periodic-events_strict" in {
    val testName = "periodic-events"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periodic-events_lax" in {
    testPython("python-periodic-events", ros_base / "periodic-events", F, F)
  }

  "python-periodic-events_strict" in {
    testPython("python-periodic-events", ros_base / "periodic-events", T, F)
  }

  // Timer periods of 5, 500, 1001 and 1500 ms, which the generated timers must keep exactly, in integer
  // nanoseconds, on a steady clock (doc/Ros2PythonNodes-design.md, milestone 4)
  "periods_lax" in {
    val testName = "periods"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periods_strict" in {
    val testName = "periods"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periods_lax" in {
    testPython("python-periods", ros_base / "periods", F, F)
  }

  "python-periods_strict" in {
    testPython("python-periods", ros_base / "periods", T, F)
  }

  // Three message types named Pose: turtlesim's and geometry_msgs' (platform-provided) and one the model
  // generates (doc/Ros2PythonNodes-design.md, milestone 4)
  "native-names_lax" in {
    val testName = "native-names"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "native-names_strict" in {
    val testName = "native-names"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-native-names_lax" in {
    testPython("python-native-names", ros_base / "native-names", F, F)
  }

  "python-native-names_strict" in {
    testPython("python-native-names", ros_base / "native-names", T, F)
  }

  // A stock node's topics moved at launch: Native_Name on its ports states the executable's own
  // topic names, Ros_Topic_Name at the usage site says where the deployment puts them, and the
  // launch entry carries a topic-only remap rule where the two differ (RosUtil.platformProvidedRemaps)
  "platform-provided-remap_lax" in {
    val testName = "platform-provided-remap"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "platform-provided-remap_strict" in {
    val testName = "platform-provided-remap"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-platform-provided-remap_lax" in {
    testPython("python-platform-provided-remap", ros_base / "platform-provided-remap", F, F)
  }

  "python-platform-provided-remap_strict" in {
    testPython("python-platform-provided-remap", ros_base / "platform-provided-remap", T, F)
  }

  // A Native_Name on a port, or the remap rule it gives rise to, that codegen must refuse
  // (RosUtil.validatePortNativeNames).  Each model has exactly one violation and is otherwise
  // valid; testRosRejectedExactly requires that violation's error and no other, so it alone is
  // what stops generation.  Each error is identified by its port and its reason.  Validation
  // runs before any node-language-specific generation, so these run with C++ nodes only.
  val remapRejected: Seq[(Predef.String, Seq[Predef.String])] = Seq(
    ("generated-port", Seq("HAMR::Native_Name on port gen.out2 names a stock executable's")),
    ("rosout", Seq("HAMR::Native_Name on the reserved port node.rosout")),
    ("lexical", Seq("'turtle1//pose' of port node.lex cannot be used: it contains '//'")),
    ("private", Seq("'~/pose' of port node.priv cannot be used: private names (~) are not supported")),
    ("reserved", Seq("'__node' of port node.res cannot be used: its token '__node' begins with '__'")),
    ("length", Seq("of port node.len cannot be used: it resolves to", "248 characters, more than the 247 ROS allows")),
    ("target", Seq("'/x//y' of port node.tgt cannot be the target of a remap rule: it contains '//'")),
    ("alias", Seq("Ports node.a and node.b of the platform-provided component", "cannot be remapped to two")),
    ("legacy-alias", Seq("Ports node.la and node.lb of the platform-provided component", "cannot be remapped to two",
      "node.lb has only HAMR_ROS::Ros_Topic_Name")))

  for ((c, fragments) <- remapRejected) {
    s"platform-provided-remap-rejected-$c" in {
      val root = ros_base / "platform-provided-remap-rejected" / c
      val airFile = getAir(root)
      testRosRejectedExactly(s"platform-provided-remap-rejected-$c", airFile, airFile.up, baseOptions, Seq(fragments), verbose)
    }
  }

  // Every violation above in one model, generated once: each must be reported, each by its own
  // error, i.e. the validation collects the errors rather than stopping at the first
  "platform-provided-remap-rejected-all" in {
    val root = ros_base / "platform-provided-remap-rejected" / "all"
    val airFile = getAir(root)
    testRosRejectedExactly("platform-provided-remap-rejected-all", airFile, airFile.up, baseOptions,
      remapRejected.map(_._2), verbose)
  }

  "python-platform-provided-remap-rejected-all" in {
    val root = ros_base / "platform-provided-remap-rejected" / "all"
    val airFile = getAir(root)
    testRosRejectedExactly("python-platform-provided-remap-rejected-all", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python), remapRejected.map(_._2), verbose)
  }

  // The rules a name must meet to appear in a generated remap rule (RosUtil.remapTopicNameProblem),
  // at their edges.  Under namespace "sim", "/sim/" plus 242 characters is 247, the most ROS allows.
  "remap-topic-name-rules" in {
    val accepted: Seq[Predef.String] = Seq("pose", "/pose", "turtle1/cmd_vel", "/a/b_c/D9", "_hidden", "a" * 242, "/" + "a" * 246)
    for (n <- accepted) {
      val problem = RosUtil.remapTopicNameProblem(String(n), String("sim"))
      assert(problem.isEmpty, s"'$n' should be accepted but: $problem")
    }
    val rejected: Seq[(Predef.String, Predef.String)] = Seq(
      ("", "it is empty"),
      ("/", "it ends with '/'"),
      ("pose/", "it ends with '/'"),
      ("//pose", "it contains '//'"),
      ("pose//x", "it contains '//'"),
      ("9pose", "its token '9pose' begins with a digit"),
      ("x/9pose", "its token '9pose' begins with a digit"),
      ("__node", "its token '__node' begins with '__'"),
      ("x/__ns", "its token '__ns' begins with '__'"),
      ("~/pose", "private names (~) are not supported"),
      ("{node}/x", "substitutions ({...}) are not supported"),
      ("a-b", "it contains '-'"),
      ("a:b", "it contains ':'"),
      ("a b", "it contains ' '"),
      ("a" * 243, "248 characters, more than the 247"),
      ("/" + "a" * 247, "248 characters, more than the 247"))
    for ((n, why) <- rejected) {
      RosUtil.remapTopicNameProblem(String(n), String("sim")) match {
        case Some(w) => assert(w.value.contains(why), s"'$n' rejected, but for '$w' rather than '$why'")
        case _ => assert(false, s"'$n' should be rejected: $why")
      }
    }
  }

  // A Queue_Size larger than one is refused for every node language (RosLinter.checkQueueSize)
  "queue-size-rejected" in {
    val root = ros_base / "queue-size-rejected"
    val airFile = getAir(root)
    testRosRejected("queue-size-rejected", airFile, airFile.up, baseOptions,
      "declares Queue_Size 2, but the ROS 2 backend", verbose)
  }

  "python-queue-size-rejected" in {
    val root = ros_base / "queue-size-rejected"
    val airFile = getAir(root)
    testRosRejected("python-queue-size-rejected", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python),
      "declares Queue_Size 2, but the ROS 2 backend", verbose)
  }

  // A platform-provided type as a field of a generated type is refused with an error
  // (RosUtil.getTouchedTypes); it used to crash with "Infeasible" while ordering the types
  "platform-provided-field-rejected" in {
    val root = ros_base / "platform-provided-field-rejected"
    val airFile = getAir(root)
    testRosRejected("platform-provided-field-rejected", airFile, airFile.up, baseOptions,
      "is used as a field of the generated type", verbose)
  }

  "python-platform-provided-field-rejected" in {
    val root = ros_base / "platform-provided-field-rejected"
    val airFile = getAir(root)
    testRosRejected("python-platform-provided-field-rejected", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python),
      "is used as a field of the generated type", verbose)
  }

  "python-building_control_gen_mixed_lax" in {
    testPython("python-building_control_gen_mixed", codegen_base / "building_control_gen_mixed", F, F)
  }

  "python-building_control_gen_mixed_strict" in {
    testPython("python-building_control_gen_mixed", codegen_base / "building_control_gen_mixed", T, F)
  }

  "python-isolette_lax" in {
    testPython("python-isolette", codegen_base / "isolette", F, F)
  }

  "python-isolette_strict" in {
    testPython("python-isolette", codegen_base / "isolette", T, F)
  }

  "python-datatype-examples_lax" in {
    testPython("python-datatype-examples", ros_base / "datatype-examples", F, F)
  }

  "python-datatype-examples_strict" in {
    testPython("python-datatype-examples", ros_base / "datatype-examples", T, F)
  }

  "python-fan_in_fan_out_lax" in {
    testPython("python-fan_in_fan_out", codegen_base / "fan_in_fan_out", F, F)
  }

  "python-fan_in_fan_out_strict" in {
    testPython("python-fan_in_fan_out", codegen_base / "fan_in_fan_out", T, F)
  }

  "python-building_control_gen_mixed_lax_inverted_topics" in {
    testPython("python-building_control_gen_mixed_inverted_topics", codegen_base / "building_control_gen_mixed", F, T)
  }

  "python-building_control_gen_mixed_strict_inverted_topics" in {
    testPython("python-building_control_gen_mixed_inverted_topics", codegen_base / "building_control_gen_mixed", T, T)
  }

  "python-isolette_lax_inverted_topics" in {
    testPython("python-isolette_inverted_topics", codegen_base / "isolette", F, T)
  }

  "python-isolette_strict_inverted_topics" in {
    testPython("python-isolette_inverted_topics", codegen_base / "isolette", T, T)
  }

  "python-fan_in_fan_out_lax_inverted_topics" in {
    testPython("python-fan_in_fan_out_inverted_topics", codegen_base / "fan_in_fan_out", F, T)
  }

  "python-fan_in_fan_out_strict_inverted_topics" in {
    testPython("python-fan_in_fan_out_inverted_topics", codegen_base / "fan_in_fan_out", T, T)
  }

  // ----------------------------------
  // File Change Persistence Tests
  // ----------------------------------

  // Regeneration (doc/Ros2PythonNodes-design.md, milestone 5; Ros2TestUtil.testRosRegeneration):
  // user files and preserved regions edited, the case regenerated with the topic orientation
  // inverted, and the result compared with a fresh generation -- in both node languages and modes,
  // with per-process launch files (isolette) and micro-ROS nodes (temp control)
  def testRegeneration(testName: String, modelRoot: Os.Path, strict: B, language: HamrCli.CodegenNodesCodeLanguage.Type): Unit = {
    val airFile = getAir(modelRoot)
    testRosRegeneration(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = strict, invertTopicBinding = F,
      ros2NodesLanguage = language), verbose)
  }

  "regeneration_fan_in_fan_out_lax" in {
    testRegeneration("regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", F, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "regeneration_fan_in_fan_out_strict" in {
    testRegeneration("regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", T, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_fan_in_fan_out_lax" in {
    testRegeneration("python-regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", F, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "python-regeneration_fan_in_fan_out_strict" in {
    testRegeneration("python-regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", T, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "regeneration_isolette_strict" in {
    testRegeneration("regeneration_isolette", codegen_base / "isolette", T, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_isolette_strict" in {
    testRegeneration("python-regeneration_isolette", codegen_base / "isolette", T, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "regeneration_temp_control_mixed_microros_lax" in {
    testRegeneration("regeneration_temp_control_mixed_microros", ros_base / "sysml-temp-control-mixed-microros", F,
      HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_temp_control_mixed_microros_lax" in {
    testRegeneration("python-regeneration_temp_control_mixed_microros", ros_base / "sysml-temp-control-mixed-microros", F,
      HamrCli.CodegenNodesCodeLanguage.Python)
  }

  // A stock node whose launch entries carry generated remap rules
  "regeneration_platform_provided_remap_lax" in {
    testRegeneration("regeneration_platform_provided_remap", ros_base / "platform-provided-remap", F,
      HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_platform_provided_remap_lax" in {
    testRegeneration("python-regeneration_platform_provided_remap", ros_base / "platform-provided-remap", F,
      HamrCli.CodegenNodesCodeLanguage.Python)
  }

  // A user's rule for the same native topic in the stock node's preserved block: it survives, the
  // generated rule comes first in both launch formats, and the Python launch file still parses
  "regeneration_platform_provided_remap_user_rule" in {
    val airFile = getAir(ros_base / "platform-provided-remap")
    testRemapRegenerationWithUserRule("regeneration_platform_provided_remap_user_rule", airFile, airFile.up, baseOptions,
      launchDir = "platform_provided_remap_cpp_pkg_bringup", launchName = "RemapSystem_Instance",
      nodeMarker = "LAUNCH CONFIG proc_turtle - additions within these tags will be preserved when re-running Codegen",
      generatedXml = """<remap from="rostopic://turtle1/cmd_vel" to="/rover/cmd_vel"/>""",
      userXml = """<remap from="turtle1/cmd_vel" to="/hand/cmd_vel"/>""",
      generatedPy = """"-r", "rostopic://turtle1/cmd_vel:=/rover/cmd_vel"""",
      userPy = """remappings=[("turtle1/cmd_vel", "/hand/cmd_vel")],""",
      verbose = verbose)
  }
}

object Ros2Tests {
  val baseOptions = HamrCli.CodegenOption(
    help = "",
    args = ISZ(),
    msgpack = F,
    verbose = F,
    runtimeMonitoring = F,
    platform = HamrCli.CodegenHamrPlatform.Ros2,
    outputDir = None(),
    airOutput = None(),
    airOutputFormat = HamrCli.CodegenAirOutputFormat.Json,
    parseableMessages = F,
    //
    slangOutputDir = None(),
    packageName = None(),
    noProyekIve = T,
    noEmbedArt = F,
    devicesAsThreads = T,
    genSbtMill = T,
    //
    slangAuxCodeDirs = ISZ(),
    slangOutputCDir = None(),
    excludeComponentImpl = F,
    bitWidth = 64,
    maxStringSize = 256,
    maxArraySize = 1,
    runTranspiler = F,
    //
    scheduling = HamrCli.CodegenScheduling.Domain,
    verusAttributeSyntax = F,
    sel4OutputDir = None(),
    sel4AuxCodeDirs = ISZ(),
    sel4AuxCodeSymlink = F,
    systemTesting = F,
    workspaceRootDir = None(),
    // ros2 options
    strictAadlMode = F,
    ros2OutputWorkspaceDir = None(),
    ros2Dir = None(),
    ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Cpp,
    ros2LaunchLanguage = HamrCli.CodegenLaunchCodeLanguage.Xml,
    invertTopicBinding = F,
    //
    experimentalOptions = ISZ()
  )

  def getAir(path: Os.Path): Os.Path = {
    val p = path / ".slang"
    val ps = Os.Path.walk(path = p, includeDir = F, followLink = F, p => p.ext.native == "json" && !ops.StringOps(p.name).contains("_result"))
    assert (ps.size == 1, s"Found ${ps.size} air files in $p")
    return ps(0)
  }
}
