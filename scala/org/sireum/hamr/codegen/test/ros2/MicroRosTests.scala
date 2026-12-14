package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.test.util.TestMode
import org.sireum.test.TestSuite
import Ros2Tests._

class MicroRosTests extends TestSuite with Ros2TestUtil {

  override val generateExpected: B = F || super.generateExpected

  val verbose: B = F

  override def testModes: ISZ[TestMode.Type] =
    super.testModes// :+ TestMode.compile

  val root: Os.Path = Os.path(implicitly[sourcecode.File].value).up.up.up.up.up.up.up.up
  val resourceDir: Os.Path = root / "resources"
  val expectedRoot: Os.Path = resourceDir / "expected" / "ros2"
  val resultsRoot: Os.Path = root / "results" / "ros2"

  val ros_base: Os.Path = resourceDir / "models" / "Ros2"

  val urosDemoDir: Os.Path = Os.home / "devel" / "microros" / "uros_demo" / "sysml"

  if (urosDemoDir.exists) {
    "uros-demo-structure" in {
      val testName = "structure"
      val root = urosDemoDir / testName
      val airFile = getAir(root)
      assert(root.exists)

      testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
    }

    "uros-demo-naming" in {
      val testName = "naming"
      val root = urosDemoDir / testName
      val airFile = getAir(root)
      assert(root.exists)

      testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
    }

    "uros-demo-gumbo" in {
      val testName = "gumbo"
      val root = urosDemoDir / testName
      val airFile = getAir(root)
      assert(root.exists)

      testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
    }
  }

  "sysml_temp_control_mixed_microros_lax" in {
    val testName = "sysml-temp-control-mixed-microros"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "sysml_temp_control_mixed_microros_strict" in {
    val testName = "sysml-temp-control-mixed-microros"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // The staged models behind the "Code-Level Development for ROS 2" documentation.  Both are
  // mixed rclcpp/micro-ROS systems; turtle-control-naming additionally carries model-level topic
  // names, namespaces, and a platform-provided turtlesim component.
  "turtle_control_structure_lax" in {
    val testName = "turtle-control-structure"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "turtle_control_naming_lax" in {
    val testName = "turtle-control-naming"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  // Adds a logger node fed by infrastructure-provided rosout ports.  The only in-repo
  // coverage of the rosout path: encoder.rosout drives micro-ROS logging enablement,
  // logger.rosout generates the /rosout subscription.
  "turtle_control_logging_lax" in {
    val testName = "turtle-control-logging"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  // The turtle-control models in strict mode as well, so the rosout path, namespaces and the
  // platform-provided turtlesim component are covered in both modes (doc/Ros2PythonNodes-design.md,
  // milestone 4)
  "turtle_control_structure_strict" in {
    val testName = "turtle-control-structure"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // Remap rules for a stock node in more graph shapes: a remapped topic fanning out to an rclcpp
  // and a micro-ROS node, a Ros_Topic_Name resolving to the native topic (no rule), and a stock
  // node in a nested system (its rule in that system's launch file).  With inverted topic
  // binding every binding must be the same, since explicit names govern both ends of an edge.
  "platform_provided_remap_topology_lax" in {
    val testName = "platform-provided-remap-topology"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "platform_provided_remap_topology_lax_inverted_topics" in {
    val testName = "platform-provided-remap-topology_inverted_topics"
    val root = ros_base / "platform-provided-remap-topology"
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "turtle_control_naming_strict" in {
    val testName = "turtle-control-naming"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "turtle_control_logging_strict" in {
    val testName = "turtle-control-logging"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // Python twins of the cases above: the same models with --ros2-nodes-language Python
  // (doc/Ros2PythonNodes-design.md).  Their micro-ROS nodes stay C, so these exercise Python
  // nodes alongside micro-ROS ones, and turtle-control-naming and -logging cover namespaces,
  // model-level topic names, platform-provided types and components, and rosout.
  def testPython(testName: String, modelName: String, strict: B): Unit = {
    val root = ros_base / modelName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = strict, invertTopicBinding = false,
      ros2NodesLanguage = org.sireum.hamr.codegen.common.util.HamrCli.CodegenNodesCodeLanguage.Python), T, verbose)
  }

  "python-sysml_temp_control_mixed_microros_lax" in {
    testPython("python-sysml-temp-control-mixed-microros", "sysml-temp-control-mixed-microros", F)
  }

  "python-sysml_temp_control_mixed_microros_strict" in {
    testPython("python-sysml-temp-control-mixed-microros", "sysml-temp-control-mixed-microros", T)
  }

  "python-turtle_control_structure_lax" in {
    testPython("python-turtle-control-structure", "turtle-control-structure", F)
  }

  "python-turtle_control_naming_lax" in {
    testPython("python-turtle-control-naming", "turtle-control-naming", F)
  }

  "python-turtle_control_logging_lax" in {
    testPython("python-turtle-control-logging", "turtle-control-logging", F)
  }

  "python-turtle_control_structure_strict" in {
    testPython("python-turtle-control-structure", "turtle-control-structure", T)
  }

  "python-turtle_control_naming_strict" in {
    testPython("python-turtle-control-naming", "turtle-control-naming", T)
  }

  "python-turtle_control_logging_strict" in {
    testPython("python-turtle-control-logging", "turtle-control-logging", T)
  }
}
