package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.common.util.HamrCli.{CodegenLaunchCodeLanguage, CodegenNodesCodeLanguage, CodegenOption}
import org.sireum.hamr.codegen.test.util.{TestMode, TestModeHelper, TestUtil}
import org.sireum.message.Reporter

trait  Ros2TestUtil {

  def testModes: ISZ[TestMode.Type] = TestModeHelper.getEnvTestModes()

  // matches CodegenTest's hook, so regenerating does not mean editing this file and remembering
  // to put it back
  def generateExpected: B = F || Os.env("HAMR_REGEN_EXPECTED").nonEmpty

  val isCI: B = Os.env("GITLAB_CI").nonEmpty || Os.env("GITHUB_ACTIONS").nonEmpty || Os.env("BUILD_ID").nonEmpty

  def verbose: B

  assert (!isCI || !verbose, "verbose must be F when pushed to github")

  val ros2SetupPath: Option[Os.Path] = Os.env("ROS2_HOME") match {
    case Some(dist) =>
      if ((Os.path(dist) / "setup.bash").exists) Some((Os.path(dist) / "setup.bash"))
      else None()
    case _ => None()
  }

  val dockerAvailable: B =
    ros2SetupPath match {
      case None() if !isCI =>
        val dockerOnPath = scala.Option(System.getenv("PATH")).getOrElse("").split(java.io.File.pathSeparator)
          .exists(d => new java.io.File(d, "docker").canExecute)
        dockerOnPath && proc"docker info".run().ok
      case _ => F
    }

  val microrosWsOpt: Option[Os.Path] = Os.env("MICROROS_WS") match {
    case Some(ws) =>
      val p = Os.path(ws)
      if ((p / "install" / "setup.bash").exists) Some(p)
      else None()
    case _ => None()
  }

  def expectedRoot: Os.Path
  def resultsRoot: Os.Path

  def copy(testName: String, filter: Os.Path => B = x => T, strictModeString: String): Os.Path = {
    val srcDir = expectedRoot / testName / strictModeString
    val resultDir = getExpectedDir(testName, strictModeString)
    resultDir.removeAll()

    // a case without an accepted expected tree yet (see testRos) has nothing to copy
    if (!srcDir.exists) {
      return resultDir
    }

    for (r <- Os.Path.walk(srcDir, F, F, filter)) {
      val dest = resultDir / srcDir.relativize(r).value
      r.copyOverTo(dest)
    }
    return resultDir
  }

  def getExpectedDir(testName: String, strictModeString: String): Os.Path = resultsRoot / testName / "expected" / strictModeString
  def getResultsDir(testName: String, strictModeString: String): Os.Path = resultsRoot / testName / "results" / strictModeString

  def compare(testName: String, filter: Os.Path => B = _ => T, strictModeString: String): B = {
    val expected = getExpectedDir(testName, strictModeString)
    val results = getResultsDir(testName, strictModeString)

    def toMap(dir: Os.Path): Map[String, Os.Path] = {
      var ret = Map.empty[String, Os.Path]

      def iter(d: Os.Path): Unit = {
        if (d.isFile && filter(d)) ret = ret + dir.relativize(d).value ~> d
        else for (dd <- d.list) yield iter(dd)
      }

      iter(dir)
      return ret
    }

    val eMap = toMap(expected)
    val rMap = toMap(results)

    def compareKeys(a: Set[String], b: Set[String], dir: Os.Path): B = {
      val diff = a -- b.elements
      for (d <- diff.elements) {
        println(s"Couldn't match ${(dir / d).toUri}")
      }
      return diff.isEmpty
    }

    val (eSet, rSet) = (Set.empty ++ eMap.keys, Set.empty ++ rMap.keys)
    var sameContent = compareKeys(eSet, rSet, expected) & compareKeys(rSet, eSet, results)

    if (sameContent) {
      for (e <- eMap.keys) {
        val ef = expected / e
        val rf = results / e
        val expectedText = ops.StringOps(ef.read).replaceAllLiterally("\r\n", "\n")
        val resultsText = ops.StringOps(rf.read).replaceAllLiterally("\r\n", "\n")
        if (expectedText != resultsText) {
          sameContent = F
          val dmp = new DiffMatchPatch()
          println(s"File content differs: ${rf.toUri}")
          println(dmp.patch_toText(dmp.patch_make(expectedText.native, resultsText.native)))
        }
      }
    }
    return sameContent
  }

  // A model the ROS 2 backend must refuse: generation reports an error containing expectedError and
  // writes nothing.  The output goes to the results directory, which stays empty.
  def testRosRejected(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption,
                      expectedError: String, verbose: B): Unit = {
    val reporter = Reporter.create
    val destDir = getResultsDir(testName, if (config.strictAadlMode) "strict" else "lax")
    destDir.removeAll()
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = modelDir, testModes = ISZ(), testName = testName, verbose = verbose)
    val testOps = config(
      workspaceRootDir = Some(modelDir.canon.value),
      ros2OutputWorkspaceDir = Some(destDir.value))
    CodeGen.codeGen(
      model = model, shouldWriteOutResources = T, options = testOps,
      plugins = ISZ(), store = Map.empty, reporter = reporter,
      transpilerCallback = (_, _) => 0,
      proyekIveCallback = _ => 0,
      sergenCallback = (_, _) => 0,
      slangCheckCallback = (_, _) => 0)
    if (verbose) {
      reporter.printMessages()
    }
    val matching = reporter.errors.filter(e => ops.StringOps(e.text).contains(expectedError))
    assert(matching.nonEmpty, s"expected an error containing: $expectedError; got: ${reporter.errors.map(_.text)}")
    assert(!(destDir / "src").exists, s"files were generated for a rejected model under $destDir")
  }

  def testRos(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption, clearDestDir: B, verbose: B): Unit = {
    val reporter = Reporter.create

    val strictMode = config.strictAadlMode
    val strictModeString = if (strictMode) "strict" else "lax"

    val destDir = getResultsDir(testName, strictModeString)

    println(destDir)
    destDir.removeAll()

    val filter: Os.Path => B = _ => true

    copy(testName, filter, strictModeString)

    var failureReasons: ISZ[String] = ISZ()

    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = modelDir, testModes = ISZ(), testName = testName, verbose = verbose)

    var testOps = config(
      workspaceRootDir = if (config.workspaceRootDir.nonEmpty) config.workspaceRootDir else Some(modelDir.canon.value)
    )

    // the node/launch languages come from the caller's config -- baseOptions supplies Cpp/Xml,
    // so a test only reaches another backend by asking for it explicitly
    testOps = testOps.apply(
      ros2OutputWorkspaceDir = Some(destDir.value)
    )

    if (clearDestDir) {
      destDir.removeAll()
    }

    println(s"Result Dir: ${destDir.up.toUri}")

    val results = CodeGen.codeGen(
      model = model, shouldWriteOutResources = T, options = testOps,
      plugins = ISZ(), store = Map.empty, reporter = reporter,
      transpilerCallback = (_, _) => 0,
      proyekIveCallback = _ => 0,
      sergenCallback = (_, _) => 0,
      slangCheckCallback = (_, _) => 0)

    failureReasons = failureReasons ++ (for (e <- reporter.errors) yield e.text)

    if (verbose) {
      reporter.printMessages()
    }

    if (!reporter.hasError) {
      if (generateExpected) {
        assert(!isCI, "generateExpected should be F when code is pushed to github")

        val expectedDir = this.expectedRoot / testName / strictModeString
        expectedDir.removeAll()
        getResultsDir(testName, strictModeString).copyOverTo(expectedDir)
        println(s"Replaced: $expectedDir")
      } else if (!(this.expectedRoot / testName / strictModeString).exists) {
        // A new case's output is reviewed before it becomes the expected tree, and accepting it
        // is an explicit step (HAMR_REGEN_EXPECTED), so a missing tree fails rather than passes
        // and points at what to review.
        failureReasons = failureReasons :+
          s"No expected output yet; review the actual output in ${destDir.toUri} and, once accepted, regenerate with HAMR_REGEN_EXPECTED set"
      } else {
        if (!compare(testName, filter, strictModeString)) {
          failureReasons = failureReasons :+ "Results did not match expected"
        }
      }
    }

    if (ops.ISZOps(testModes).contains(TestMode.compile)) {
      // Currently, the results directory is compared with the expected directory before running "colcon build".
      // For an unknown reason, the compare() method halts and does not complete when run after building.
      // Additionally, some details of the building process appear to be version dependent, so comparing before
      // building is probably preferable - Clint
      // The workspace's packages, found by role rather than derived from one another's names: the
      // interfaces and bringup packages keep their C++-derived names whatever the node language, so
      // <node package>_interfaces does not exist for Python nodes (doc/Ros2PythonNodes-design.md,
      // design decision 1).
      val srcPkgs: Seq[Predef.String] = (destDir / "src").list.elements.filter(_.isDir).map(_.name.value)
      def pkgWithSuffix(suffix: Predef.String): Predef.String =
        srcPkgs.find(_.endsWith(suffix)).getOrElse(s"<no *$suffix package>")
      val interfacesPkgName: Predef.String = pkgWithSuffix("_interfaces")
      val bringupPkgName: Predef.String = pkgWithSuffix("_bringup")
      val pkgName: Predef.String =
        srcPkgs.find(n => !n.endsWith("_interfaces") && !n.endsWith("_bringup")).getOrElse("<no node package>")

      // A Python node package is checked after it is built: every module imports on its own, every
      // node instantiates, every entry point resolves, and the enum converter labels every value
      // (doc/Ros2PythonNodes-design.md, milestone 2).  A C++ package is checked by its compiler.
      val hasPyNodePkg: B = B(srcPkgs.exists(_.endsWith("_py_pkg")))
      // the Ros2/periodic-events model also has focused dispatch-semantics tests (milestone 3)
      val hasDispatchTests: B = B(srcPkgs.exists(_.endsWith("periodic_events_py_pkg")))
      // the Ros2/periods model has timer-period tests, for either node language (milestone 4)
      val hasTimingTests: B = B(srcPkgs.exists(n => n == "periods_py_pkg" || n == "periods_cpp_pkg"))
      // A Python case is also compared, in a running graph, with its C++ twin: the same model and
      // options generated with C++ nodes (milestone 4).  The twin is generated here, by the current
      // generator, beside the results (not in them, so it is not compared with the expected tree).
      val cppTwinDir: scala.Option[Os.Path] =
        if (config.ros2NodesLanguage != CodegenNodesCodeLanguage.Python) scala.None
        else {
          val d = resultsRoot / testName / "twin" / strictModeString
          d.removeAll()
          val twinReporter = Reporter.create
          CodeGen.codeGen(
            model = model, shouldWriteOutResources = T,
            options = testOps(ros2NodesLanguage = CodegenNodesCodeLanguage.Cpp, ros2OutputWorkspaceDir = Some(d.value)),
            plugins = ISZ(), store = Map.empty, reporter = twinReporter,
            transpilerCallback = (_, _) => 0,
            proyekIveCallback = _ => 0,
            sergenCallback = (_, _) => 0,
            slangCheckCallback = (_, _) => 0)
          if (twinReporter.hasError) {
            twinReporter.printMessages()
            failureReasons = failureReasons :+ "Generating the C++ twin failed"
            scala.None
          } else scala.Some(d)
        }
      // The checks run on a built and sourced workspace ws, with the tools in tools.  They run the
      // nodes on Cyclone DDS: on Jazzy's default Fast DDS (rmw_fastrtps 8.4.5) rclpy's
      // MultiThreadedExecutor, which lax Python nodes use, busy-loops while a sample is untaken
      // (ros2/rmw_fastrtps#929; the Jazzy backport, ros2/rmw_fastrtps#972, is pending) and a busy
      // lax node drops most of its messages
      val checkRmw: Predef.String = "rmw_cyclonedds_cpp"
      def checkCommands(ws: Predef.String, tools: Predef.String, twin: scala.Option[Predef.String]): Seq[Predef.String] = {
        val checks = (if (hasPyNodePkg) Seq(s"python3 $tools/validate_python_workspace.py $ws") else Seq()) ++
          (if (hasDispatchTests) Seq(s"python3 $tools/dispatch_semantics_test.py $ws") else Seq()) ++
          (if (hasTimingTests) Seq(s"python3 $tools/timing_test.py $ws") else Seq()) ++
          twin.toSeq.map(t => s"python3 $tools/topic_parity_test.py $ws $t")
        if (checks.isEmpty) checks
        else Seq(s"export RMW_IMPLEMENTATION=$checkRmw",
          s"{ ros2 pkg prefix $checkRmw > /dev/null || { echo 'the checks need $checkRmw (ros-jazzy-rmw-cyclonedds-cpp)'; false; }; }") ++
          checks
      }
      val ros2ToolsDir: Os.Path = expectedRoot.up.up / "ros2-tools"
      val microrosAppsDir = destDir / "microros_apps"
      val hasMicroros = microrosAppsDir.exists && microrosAppsDir.isDir
      if (ros2SetupPath.nonEmpty) {
        // Building all three packages at the same time seems to be significantly more resource-intensive (my VM just stops halfway through),
        // so I split it up - Clint
        val interfacesResults = Os.proc(ISZ("bash", "-c",
            s"source ${ros2SetupPath.get.value}; colcon build --cmake-args -DCMAKE_CXX_FLAGS=\"-w\" --packages-select ${interfacesPkgName}"))
          .at(resultsRoot / testName / "results" / strictModeString).echo.run()
        if (interfacesResults.ok) {
          val bringUpResults = Os.proc(ISZ("bash", "-c",
              s"source ${ros2SetupPath.get.value}; colcon build --cmake-args -DCMAKE_CXX_FLAGS=\"-w\" --packages-select $pkgName ${bringupPkgName}"))
            .at(resultsRoot / testName / "results" / strictModeString).echo.run()

          if (!bringUpResults.ok) {
            println("--std out--")
            cprintln(F, bringUpResults.out)
            println("--std err--")
            cprintln(T, bringUpResults.err)

            failureReasons = failureReasons :+ "Bringup colcon build failed"
          } else {
            val builtTwin: scala.Option[Predef.String] = cppTwinDir match {
              case scala.Some(d) =>
                val twinBuild = Os.proc(ISZ("bash", "-c",
                    s"source ${ros2SetupPath.get.value}; colcon build --cmake-args -DCMAKE_CXX_FLAGS=\"-w\""))
                  .at(d).echo.run()
                if (twinBuild.ok) scala.Some(d.value.value)
                else {
                  cprintln(T, twinBuild.err)
                  failureReasons = failureReasons :+ "C++ twin colcon build failed"
                  scala.None
                }
              case _ => scala.None
            }
            val checks = checkCommands(".", ros2ToolsDir.value.value, builtTwin)
            if (checks.nonEmpty) {
              val checkResults = Os.proc(ISZ("bash", "-c",
                  s"source ${ros2SetupPath.get.value} && source install/setup.bash && ${checks.mkString(" && ")}"))
                .at(resultsRoot / testName / "results" / strictModeString).echo.run()
              cprintln(F, checkResults.out)
              if (!checkResults.ok) {
                cprintln(T, checkResults.err)
                failureReasons = failureReasons :+ "Post-build checks failed"
              }
            }
          }

          if (hasMicroros) {
            microrosWsOpt match {
              case Some(microrosWs) =>
                val interfacesPkg = interfacesPkgName
                val microrosPkgs = microrosAppsDir.list.filter(p => p.isDir)
                (destDir / "src" / interfacesPkg).copyOverTo(microrosWs / "src" / interfacesPkg)
                for (pkg <- microrosPkgs) {
                  pkg.copyOverTo(microrosWs / "src" / pkg.name)
                }
                val microrosPkgNames = microrosPkgs.map(_.name).elements.mkString(" ")
                val microrosSetupPath = microrosWs / "install" / "setup.bash"
                val microrosResults = Os.proc(ISZ[String]("bash", "-c",
                    s"source ${ros2SetupPath.get.value} && source ${microrosSetupPath.value}; colcon build --packages-select $interfacesPkg $microrosPkgNames"))
                  .at(microrosWs).echo.run()
                if (!microrosResults.ok) {
                  println("--std out--")
                  cprintln(F, microrosResults.out)
                  println("--std err--")
                  cprintln(T, microrosResults.err)
                  failureReasons = failureReasons :+ "microROS colcon build failed"
                }
              case _ =>
                cprintln(T, "Warning: project has microROS nodes but MICROROS_WS is not set or initialized; skipping microROS build")
            }
          }
        } else {
          println("--std out--")
          cprintln(F, interfacesResults.out)
          println("--std err--")
          cprintln(T, interfacesResults.err)
          failureReasons = failureReasons :+ "Interfaces colcon build failed"
        }
      } else if (dockerAvailable) {
        // only src/: microros_apps/ holds the micro-ROS packages, which need the rclc toolchain the
        // ros:jazzy image does not have (they are built in MICROROS_WS on the local-ROS path above)
        val platform: String =
          if (Os.isMacArm || Os.isLinuxArm || Os.isWinArm) "linux/arm64/v8"
          else "linux/amd64"

        // the C++ twin is built in the container too, from its sources: a build made elsewhere has
        // that place's paths in its setup scripts
        val twinMount: ISZ[String] = cppTwinDir match {
          case scala.Some(d) => ISZ[String]("-v", s"${d / "src"}:/root/twin-src:ro")
          case _ => ISZ[String]()
        }
        val twinBuild: Predef.String =
          if (cppTwinDir.isEmpty) ""
          else " && mkdir -p /root/twin && cp -r /root/twin-src /root/twin/src && (cd /root/twin && " +
            "rosdep install -q -y --from-paths src --ignore-src && " +
            "colcon build --base-paths src --cmake-args -DCMAKE_CXX_FLAGS=-w)"
        val checks = checkCommands("/root/results", "/root/tools", cppTwinDir.map(_ => "/root/twin"))
        val args = ISZ[String](
          "docker", "run", "--platform", platform, "--rm", "-v", s"${resultsRoot / testName / "results" / strictModeString}:/root/results",
          "-v", s"${ros2ToolsDir}:/root/tools:ro") ++ twinMount ++ ISZ[String]("ros:jazzy", "bash", "-c",
          // the workspace's own dependencies first (e.g. turtlesim for a platform-provided payload),
          // installed the way a user would, with rosdep -- without recommended packages, which pull in
          // desktop components (dbus, gtk) whose post-install scripts fail in a container
          s"echo 'APT::Install-Recommends \"0\";' > /etc/apt/apt.conf.d/99-no-recommends && " +
            s"cd /root/results && apt-get update -qq && rosdep update -q && " +
            s"rosdep install -q -y --from-paths src --ignore-src && " +
            s"colcon build --base-paths src --cmake-args -DCMAKE_CXX_FLAGS=-w" + twinBuild +
            (if (checks.nonEmpty) s" && apt-get install -y -qq ros-jazzy-rmw-cyclonedds-cpp > /dev/null && " +
              s". install/setup.bash && ${checks.mkString(" && ")}" else "")
          //s"cd /root/results && colcon build --cmake-args -DCMAKE_CXX_FLAGS=-w --packages-select ${pkgName}_interfaces && colcon build --cmake-args -DCMAKE_CXX_FLAGS=-w --packages-select ${pkgName} ${pkgName}_bringup"
        )
        val buildResults = Os.proc(args).echo.run()
        // the checks' own reports (which tests ran and passed), whether or not they failed
        if (buildResults.ok && checks.nonEmpty) {
          cprintln(F, buildResults.out)
        }
        if (!buildResults.ok) {
          println("--std out--")
          cprintln(F, buildResults.out)
          println("--std err--")
          cprintln(T, buildResults.err)
          failureReasons = failureReasons :+ "Colcon build failed"
        }
        if (hasMicroros && microrosWsOpt.isEmpty) {
          cprintln(T, "Warning: project has microROS nodes but MICROROS_WS is not set or initialized; skipping microROS build")
        }
      }
    }
    for (reason <- failureReasons) {
      cprintln(T, s"$testName ($strictModeString): $reason")
    }
    assert(failureReasons.size == 0)
  }
}
