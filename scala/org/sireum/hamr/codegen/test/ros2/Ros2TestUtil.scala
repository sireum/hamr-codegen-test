package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.common.containers.{BlockMarker, IResource}
import org.sireum.hamr.codegen.common.util.HamrCli.{CodegenLaunchCodeLanguage, CodegenNodesCodeLanguage, CodegenOption}
import org.sireum.hamr.codegen.test.util.{TestMode, TestModeHelper, TestUtil}
import org.sireum.hamr.ir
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

  // Regeneration (doc/Ros2PythonNodes-design.md, milestone 5).  The case is generated, then edited
  // the way a user would edit it, then regenerated with the topic orientation inverted -- which
  // changes the generated node and launch code but not the user stubs -- and compared with a fresh
  // generation of that configuration.  What each file does on regeneration comes from the
  // resources codegen reports, so every file is covered in both node languages:
  // - a user file (overwrite = F) gets a line appended, which must survive;
  // - a preserved region -- found in the file's text, from its marker lines, and required to be
  //   one codegen declares -- gets a line after its begin marker, which must survive while the
  //   rest of the file is regenerated;
  // - every regenerated file (overwrite = T) gets a line appended, which regeneration must drop.
  // The regenerated tree must then be the fresh one with exactly the user's edits.
  def testRosRegeneration(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption, verbose: B): Unit = {
    val strictModeString = if (config.strictAadlMode) "strict" else "lax"
    val root = resultsRoot / testName / "regen" / strictModeString
    root.removeAll()
    val edited = root / "edited"
    val fresh = root / "fresh"
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = modelDir, testModes = ISZ(), testName = testName, verbose = verbose)

    def generate(dest: Os.Path, invert: B): ISZ[IResource] = {
      val reporter = Reporter.create
      val testOps = config(
        workspaceRootDir = Some(modelDir.canon.value),
        ros2OutputWorkspaceDir = Some(dest.value),
        invertTopicBinding = invert)
      val (results, _) = CodeGen.codeGen(
        model = model, shouldWriteOutResources = T, options = testOps,
        plugins = ISZ(), store = Map.empty, reporter = reporter,
        transpilerCallback = (_, _) => 0,
        proyekIveCallback = _ => 0,
        sergenCallback = (_, _) => 0,
        slangCheckCallback = (_, _) => 0)
      if (verbose || reporter.hasError) {
        reporter.printMessages()
      }
      assert(!reporter.hasError, s"$testName ($strictModeString): generating into $dest reported errors")
      return for (r <- results.resources if r.isInstanceOf[IResource]) yield r.asInstanceOf[IResource]
    }

    // a line in the file's own comment syntax, or None for a file without one (left alone)
    def commentLine(p: Os.Path, text: String): Option[String] = {
      val name = p.name.value
      if (name.endsWith(".py") || name.endsWith(".cfg") || name.endsWith(".msg") || name.endsWith(".yaml") ||
        name.endsWith(".meta") || name == "CMakeLists.txt" || name == "Makefile") return Some(s"# $text")
      if (name.endsWith(".xml") || name.endsWith(".md")) return Some(s"<!-- $text -->")
      if (name.endsWith(".cpp") || name.endsWith(".hpp") || name.endsWith(".h") || name.endsWith(".c")) return Some(s"// $text")
      return None()
    }
    val userEdit = "user edit: kept across regeneration"
    val regionEdit = "user edit in a preserved region: kept across regeneration"
    val corruption = "stale edit of a generated file: dropped by regeneration"

    def appendLine(text: String, line: String): String = {
      val t = text.native
      return String(if (t.endsWith("\n")) s"$t$line\n" else s"$t\n$line\n")
    }
    // The preserved regions a file promises in its own text, independently of what codegen
    // declares: a region is a pair of identical marker lines saying that additions within these
    // tags will be preserved (begin and end markers read the same); returns each region's marker
    // line, trimmed, in order, and the lines that do not pair up
    val regionPromise = "within these tags will be preserved when re-running codegen"
    def textRegions(text: String): (Seq[Predef.String], Seq[Predef.String]) = {
      val markers = text.native.split("\n").toSeq.map(_.trim).filter(_.toLowerCase.contains(regionPromise))
      val counts = markers.groupBy(identity).map { case (m, ms) => (m, ms.size) }
      (markers.distinct.filter(counts(_) == 2), markers.distinct.filter(counts(_) != 2))
    }
    // the region edit, inserted after the begin line of each region the text promises
    def editRegions(text: String, line: String): String = {
      var t = text.native
      for (m <- textRegions(text)._1) {
        val i = t.indexOf(m)
        val eol = t.indexOf('\n', i)
        val indent = t.substring(t.lastIndexOf('\n', i) + 1, i)
        t = t.substring(0, eol + 1) + indent + line.native + "\n" + t.substring(eol + 1)
      }
      return String(t)
    }
    def blockMarkers(r: IResource): ISZ[BlockMarker] =
      for (m <- r.markers if m.isInstanceOf[BlockMarker]) yield m.asInstanceOf[BlockMarker]
    def rel(base: Os.Path, r: IResource): String = base.relativize(Os.path(r.dstPath)).value

    val first = generate(edited, config.invertTopicBinding)
    var userFiles = Map.empty[String, String] // relative path -> content as first generated
    for (r <- first) {
      val p = Os.path(r.dstPath)
      if (!r.overwrite) {
        userFiles = userFiles + rel(edited, r) ~> p.read
        commentLine(p, userEdit) match {
          case Some(line) => p.writeOver(appendLine(p.read, line))
          case _ =>
        }
      } else {
        val withRegions: String = commentLine(p, regionEdit) match {
          case Some(line) => editRegions(p.read, line)
          case _ => p.read
        }
        commentLine(p, corruption) match {
          case Some(line) => p.writeOver(appendLine(withRegions, line))
          case _ => p.writeOver(withRegions)
        }
      }
    }

    val second = generate(edited, !config.invertTopicBinding)
    generate(fresh, !config.invertTopicBinding)

    var problems = ISZ[String]()
    // The contract itself: user code is the user's; a node package's manifest and build file, the
    // bringup package's manifest, the rclcpp user headers and the launch files keep the user's
    // additions (micro-ROS user headers only declare the user's functions and are regenerated) (the interfaces package, generated from the model's types, and the bringup
    // package's build file are regenerated whole); the Python base code is regenerated whole; and
    // every region a regenerated file's text promises is one codegen preserves
    for (r <- second) {
      val path = rel(edited, r)
      val name = Os.path(r.dstPath).name.value
      val p = path.native
      val pkgOf = p.split('/') match {
        case Array("src", pkg, _*) => pkg
        case _ => ""
      }
      val nodePackage = pkgOf.endsWith("_py_pkg") || pkgOf.endsWith("_cpp_pkg")
      if (p.contains("/user_code/") && name != "__init__.py" && r.overwrite) {
        problems = problems :+ s"$path: user code, but regeneration overwrites it"
      }
      if (((nodePackage && (name == "package.xml" || name == "setup.py" || name == "CMakeLists.txt")) ||
        (pkgOf.endsWith("_bringup") && name == "package.xml") ||
        (nodePackage && p.contains("/user_headers/") && r.overwrite) ||
        name.endsWith(".launch.py") || name.endsWith(".launch.xml")) && !r.invertMarkers) {
        problems = problems :+ s"$path: has no preserved region for the user's additions"
      }
      if (r.overwrite) {
        val (regions, unpaired) = textRegions((fresh / path).read)
        val declared = (for (m <- blockMarkers(r)) yield m.beginMarker.native.trim).elements.toSet
        for (m <- regions if !r.invertMarkers || !declared.contains(m)) {
          problems = problems :+ s"$path: its text promises the preserved region '$m', which codegen does not preserve"
        }
        for (m <- unpaired) {
          problems = problems :+ s"$path: the region marker '$m' does not appear exactly twice"
        }
        if (regions.nonEmpty && commentLine(fresh / path, regionEdit).isEmpty) {
          problems = problems :+ s"$path: has preserved regions, but the test knows no comment syntax to edit them with"
        }
      }
      if (p.contains("_py_pkg/") && (p.contains("/base_code/")) && !(r.overwrite && r.markers.isEmpty)) {
        problems = problems :+ s"$path: generated Python base code, but not regenerated whole"
      }
    }
    var expectedFiles = Set.empty[String]
    for (r <- second) {
      val path = rel(edited, r)
      expectedFiles = expectedFiles + path
      val freshText = (fresh / path).read
      val expectedText: String =
        if (!r.overwrite) {
          // a user file is not regenerated: it must still be the first generation's, edited, which
          // is only the fresh one when the configuration change leaves user stubs alone
          if (userFiles.get(path) != Some(freshText)) {
            problems = problems :+ s"$path: the user stub differs between the two configurations, so the test cannot compare it"
          }
          commentLine(fresh / path, userEdit) match {
            case Some(line) => appendLine(freshText, line)
            case _ => freshText
          }
        } else commentLine(fresh / path, regionEdit) match {
          case Some(line) => editRegions(freshText, line)
          case _ => freshText
        }
      val actual = edited / path
      if (!actual.exists) {
        problems = problems :+ s"$path: missing after regeneration"
      } else if (actual.read != expectedText) {
        val dmp = new DiffMatchPatch()
        problems = problems :+ s"$path: differs from the fresh generation with the user's edits:\n${dmp.patch_toText(dmp.patch_make(expectedText.native, actual.read.native))}"
      }
    }
    // files the first configuration generated and the second does not stay behind, as in a user's
    // workspace (inverting the topics removes none); anything else extra is a problem
    val firstFiles = Set.empty[String] ++ (for (r <- first) yield rel(edited, r))
    for (path <- (firstFiles -- expectedFiles.elements).elements if !(edited / path).exists) {
      problems = problems :+ s"$path: generated by the first configuration only, and gone after regeneration"
    }
    for (p <- Os.Path.walk(edited, F, F, _ => T)) {
      val path = edited.relativize(p).value
      if (!expectedFiles.contains(path) && !firstFiles.contains(path)) {
        problems = problems :+ s"$path: in the regenerated tree, but neither configuration generates it"
      }
    }
    for (p <- problems) {
      cprintln(T, s"$testName ($strictModeString): $p")
    }
    assert(problems.isEmpty, s"$testName ($strictModeString): regeneration kept ${problems.size} difference(s)")
    println(s"$testName ($strictModeString): ${userFiles.size} user file(s) and the preserved regions of " +
      s"${second.filter(_.invertMarkers).size} file(s) kept across regeneration, ${second.filter(r => r.overwrite && !r.invertMarkers).size} regenerated file(s) restored")
  }

  /** Migration of a workspace generated by an earlier generator (resources/ros2-migration/<pre>/<mode>): a
    * copy gets user edits (a line appended to each user source, a line in each preserved region), and the
    * current generator regenerates into it.  Then every user edit must be there exactly once, the
    * generated-once Makefile and readme must be as they were (their changes reach existing workspaces only
    * by hand), and every other file must be what the current generator gives a fresh workspace, the
    * expected tree expected/ros2/<testName>/<mode>, apart from the edits: nothing else left over, merged
    * or missing (milestone 2 of doc/CppPythonTestingAndMonitoring-design.md).  The test does not build the
    * result: the archived 2b/migration-build.sh does, in a container. */
  def testRosMigration(testName: String, pre: Predef.String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption,
                       verbose: B): Unit = {
    val mode = if (config.strictAadlMode) "strict" else "lax"
    val ws = resultsRoot / testName / "migration" / mode
    ws.removeAll()
    (expectedRoot.up.up / "ros2-migration" / pre / mode).copyOverTo(ws)
    val userEdit = "// user edit: kept across regeneration"
    val regionEdit = "region edit: kept across regeneration"
    val regionPromise = "within these tags will be preserved when re-running codegen"
    def files(p: Os.Path): Seq[Os.Path] =
      Os.Path.walk(path = p, includeDir = F, followLink = F, pred = (x: Os.Path) => x.isFile).elements
        .filterNot(_.value.value.contains("/build/"))
    def rel(base: Os.Path, f: Os.Path): Predef.String = base.relativize(f).value.value
    // user sources: a line appended
    val userSources = files(ws / "src").filter(_.value.value.contains("/user_code/"))
    assert(userSources.nonEmpty, s"$testName: no user sources in the pre-migration workspace")
    for (f <- userSources) f.writeOver(s"${f.read.value}$userEdit\n")
    // preserved regions: a line after each region's begin marker, in the file's comment syntax
    def comment(p: Os.Path): Predef.String =
      if (p.name.value == "CMakeLists.txt" || p.name.value.endsWith(".py")) s"# $regionEdit"
      else if (p.name.value.endsWith(".xml")) s"<!-- $regionEdit -->"
      else s"// $regionEdit"
    var regionFiles = scala.collection.immutable.Map.empty[Predef.String, Int] // file -> regions edited
    for (f <- files(ws / "src")) {
      val lines = f.read.value.split("\n", -1).toSeq
      val begins = lines.zipWithIndex.filter(_._1.toLowerCase.contains(regionPromise)).map(_._2)
      if (begins.size >= 2) {
        val firsts = begins.grouped(2).map(_.head).toSet
        val edited = lines.zipWithIndex.flatMap { case (l, i) =>
          if (firsts.contains(i)) Seq(l, l.takeWhile(_.isWhitespace) + comment(f)) else Seq(l)
        }
        f.writeOver(edited.mkString("\n"))
        regionFiles = regionFiles + (rel(ws, f) -> firsts.size)
      }
    }
    assert(regionFiles.nonEmpty, s"$testName: no preserved regions in the pre-migration workspace")
    val generatedOnce = Seq("Makefile", "readme.md")
    val onceBefore = generatedOnce.map(n => n -> (ws / n).read.value).toMap

    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = modelDir, testModes = ISZ(), testName = testName, verbose = verbose)
    val reporter = Reporter.create
    CodeGen.codeGen(
      model = model, shouldWriteOutResources = T,
      options = config(workspaceRootDir = Some(modelDir.canon.value), ros2OutputWorkspaceDir = Some(ws.value)),
      plugins = ISZ(), store = Map.empty, reporter = reporter,
      transpilerCallback = (_, _) => 0,
      proyekIveCallback = _ => 0,
      sergenCallback = (_, _) => 0,
      slangCheckCallback = (_, _) => 0)
    if (verbose || reporter.hasError) reporter.printMessages()
    assert(!reporter.hasError, s"$testName ($mode): regenerating into the pre-migration workspace reported errors")

    var problems = Seq[Predef.String]()
    for (n <- generatedOnce if (ws / n).read.value != onceBefore(n)) problems = problems :+ s"the generated-once $n was rewritten"
    def count(text: Predef.String, edit: Predef.String): Int = text.split("\n").count(_.contains(edit))
    for (f <- userSources if count(f.read.value, userEdit) != 1) problems = problems :+ s"user edit not kept once: ${rel(ws, f)}"
    for ((f, n) <- regionFiles) {
      val k = count((ws / f).read.value, regionEdit)
      if (k != n) problems = problems :+ s"$n region edits expected, $k kept: $f"
    }
    // every other file: what a fresh workspace gets, once the edits are taken out
    def withoutEdits(text: Predef.String): Predef.String =
      text.split("\n", -1).filterNot(l => l.contains(userEdit) || l.contains(regionEdit)).mkString("\n")
    val expected = expectedRoot / testName / mode
    val expectedFiles = files(expected).map(f => rel(expected, f)).filterNot(generatedOnce.contains).toSet
    val migratedFiles = files(ws).map(f => rel(ws, f)).filterNot(generatedOnce.contains).toSet
    for (f <- (migratedFiles -- expectedFiles).toSeq.sorted) problems = problems :+ s"left over (a fresh workspace does not have it): $f"
    for (f <- (expectedFiles -- migratedFiles).toSeq.sorted) problems = problems :+ s"missing: $f"
    for (f <- (expectedFiles & migratedFiles).toSeq.sorted
         if withoutEdits((ws / f).read.value) != (expected / f).read.value) problems = problems :+ s"differs from a fresh workspace's: $f"
    assert(problems.isEmpty, s"$testName ($mode) migration:\n  ${problems.mkString("\n  ")}")
    println(s"$testName ($mode): migrated; ${userSources.size} user sources and ${regionFiles.values.sum} region edits kept, " +
      s"Makefile and readme untouched, ${expectedFiles.size} files as a fresh workspace's")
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

  // A model that must be refused once alter has changed it, for violations that need no model of their
  // own or that SysML cannot state.  Generation must report an error containing every fragment, and
  // write nothing.  With no fragments, it must succeed instead.
  def testAlteredModel(testName: String, airFile: Os.Path, config: CodegenOption, alter: ir.Aadl => ir.Aadl,
                       fragments: Seq[Predef.String]): Unit = {
    val reporter = Reporter.create
    val destDir = resultsRoot / testName
    destDir.removeAll()
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = airFile.up, testModes = ISZ(), testName = testName, verbose = F)
    CodeGen.codeGen(
      model = alter(model), shouldWriteOutResources = T,
      options = config(
        workspaceRootDir = Some(airFile.up.canon.value),
        outputDir = Some((destDir / "hamr").value),
        ros2OutputWorkspaceDir = Some((destDir / "ws").value)),
      plugins = ISZ(), store = Map.empty, reporter = reporter,
      transpilerCallback = (_, _) => 0,
      proyekIveCallback = _ => 0,
      sergenCallback = (_, _) => 0,
      slangCheckCallback = (_, _) => 0)
    val texts: Seq[Predef.String] = reporter.errors.elements.map(_.text.value)
    if (fragments.isEmpty) {
      assert(texts.isEmpty, s"unexpected errors: ${texts.mkString("\n---\n")}")
      assert((destDir / "ws" / "src").exists, s"nothing was generated under $destDir")
    } else {
      assert(texts.exists(t => fragments.forall(f => t.contains(f))),
        s"no error contains all of ${fragments.mkString("[", " | ", "]")}; got: ${texts.mkString("\n---\n")}")
      assert(!(destDir / "ws" / "src").exists && !(destDir / "hamr").exists, s"files were generated for a rejected model under $destDir")
    }
  }

  // A thread's dispatch protocol or ports change after its user file was written.  The model is generated
  // as before leaves it, the user edits the node's files, and the workspace is regenerated as after
  // leaves it.  The user's edits must survive untouched; the node's header must declare the methods in
  // added, which the user file does not define; and every other file that regeneration rewrites must be
  // as in a fresh generation.  When the suite also builds, the workspace must fail to link until the
  // methods are defined (ros2-tools/undefined_methods_build.sh).  added: declaration and definition.
  def testNodeRegeneration(testName: String, airFile: Os.Path, config: CodegenOption, pkg: Predef.String, node: Predef.String,
                           before: ir.Aadl => ir.Aadl, after: ir.Aadl => ir.Aadl,
                           added: Seq[(Predef.String, Predef.String)]): Unit = {
    val root = resultsRoot / testName / "regen" / "lax"
    root.removeAll()
    val edited = root / "edited"
    val fresh = root / "fresh"
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = airFile.up, testModes = ISZ(), testName = testName, verbose = F)
    def generate(m: ir.Aadl, dest: Os.Path): Seq[IResource] = {
      val reporter = Reporter.create
      val (results, _) = CodeGen.codeGen(
        model = m, shouldWriteOutResources = T,
        options = config(workspaceRootDir = Some(airFile.up.canon.value), ros2OutputWorkspaceDir = Some(dest.value)),
        plugins = ISZ(), store = Map.empty, reporter = reporter,
        transpilerCallback = (_, _) => 0,
        proyekIveCallback = _ => 0,
        sergenCallback = (_, _) => 0,
        slangCheckCallback = (_, _) => 0)
      assert(!reporter.hasError, s"$testName: generating into $dest reported ${reporter.errors.map(_.text)}")
      results.resources.elements.collect { case r: IResource => r }
    }
    val userRel: Predef.String = s"src/$pkg/src/user_code/${node}_src.cpp"
    val headerRel: Predef.String = s"src/$pkg/include/$pkg/user_headers/${node}_src.hpp"
    val marker: Predef.String = "    // Additions within these tags will be preserved when re-running Codegen\n"
    val member: Predef.String = "    int user_state_ = 0;\n"

    generate(before(model), edited)
    val user = edited / userRel
    val header = edited / headerRel
    user.writeOver(String(user.read.value + "// a user's line\n"))
    val userText = user.read.value
    val headerText = header.read.value
    assert(headerText.contains(marker), s"$header has no preserved block")
    header.writeOver(String(headerText.replaceFirst(java.util.regex.Pattern.quote(marker), java.util.regex.Matcher.quoteReplacement(marker + member))))

    val resources = generate(after(model), edited)
    generate(after(model), fresh)

    assert(user.read.value == userText, s"$user changed")
    val regenerated = header.read.value
    assert(regenerated.contains(marker + member), s"the user's declaration did not survive in $header")
    for ((declaration, _) <- added) {
      assert(!headerText.contains(declaration), s"$declaration was there before")
      assert(regenerated.contains(s"    $declaration;\n"), s"$header does not declare $declaration")
      val name = declaration.substring(declaration.indexOf(' ') + 1, declaration.indexOf('('))
      assert(!userText.contains(s"::$name("), s"the user file already defines $name")
    }
    var compared = 0
    for (res <- resources if res.overwrite) {
      val rel = edited.relativize(Os.path(res.dstPath))
      val expected = (fresh / rel.value).read.value
      val actual = (edited / rel.value).read.value
      assert((if (rel.value.value == headerRel) actual.replace(member, "") else actual) == expected, s"$rel differs from a fresh generation")
      compared = compared + 1
    }
    assert(compared > 5, s"only $compared regenerated files were compared")

    if (ops.ISZOps(testModes).contains(TestMode.compile) && (ros2SetupPath.nonEmpty || dockerAvailable)) {
      val tools: Os.Path = expectedRoot.up.up / "ros2-tools"
      def command(toolDir: Predef.String, ws: Predef.String): Predef.String =
        (Seq(s"$toolDir/undefined_methods_build.sh", ws, node, userRel) ++ added.map(_._2)).map(a => s"'$a'").mkString(" ")
      val build =
        if (ros2SetupPath.nonEmpty) Os.proc(ISZ("bash", "-c", s"source ${ros2SetupPath.get.value} && ${command(tools.value.value, edited.value.value)}"))
        else Os.proc(ISZ("docker", "run", "--rm", "-v", s"$edited:/root/results:ro", "-v", s"$tools:/root/tools:ro", "ros:jazzy", "bash", "-c",
          s". /opt/ros/jazzy/setup.bash && ${command("/root/tools", "/root/results")}"))
      val result = build.run()
      println(result.out)
      assert(result.ok, s"$testName: ${result.out}${result.err}")
    }
  }

  // A strict C++ thread gains GUMBO contracts, then one more guarantee, after the user has written their own files
  // (milestone 3 of doc/CppPythonTestingAndMonitoring-design.md).  stages: the models in order, each regenerated
  // into the same workspace; the first leaves the node without contracts.  After the first, the user writes
  // test/<node>_test.cpp; at the second the node must get its property test, one TEST per entry point (triggers),
  // and its generated-once configurations and profiles, while the user's test survives; the user then edits the
  // configurations; at the third the C GUMBOX must check `clause` (absent before) and the edit must survive.  Every
  // regenerated file must be as in a fresh generation of the last model.
  def testContractRegeneration(testName: String, airFile: Os.Path, config: CodegenOption, pkg: Predef.String,
                               node: Predef.String, cGumbox: Predef.String, triggers: Seq[Predef.String], clause: Predef.String,
                               stages: Seq[ir.Aadl => ir.Aadl]): Unit = {
    assert(stages.size == 3)
    val root = resultsRoot / testName / "regen" / "strict"
    root.removeAll()
    val edited = root / "edited"
    val fresh = root / "fresh"
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = airFile.up, testModes = ISZ(), testName = testName, verbose = F)
    def generate(m: ir.Aadl, dest: Os.Path): Seq[IResource] = {
      val reporter = Reporter.create
      val (results, _) = CodeGen.codeGen(
        model = m, shouldWriteOutResources = T,
        options = config(workspaceRootDir = Some(airFile.up.canon.value), ros2OutputWorkspaceDir = Some(dest.value)),
        plugins = ISZ(), store = Map.empty, reporter = reporter,
        transpilerCallback = (_, _) => 0,
        proyekIveCallback = _ => 0,
        sergenCallback = (_, _) => 0,
        slangCheckCallback = (_, _) => 0)
      assert(!reporter.hasError, s"$testName: generating into $dest reported ${reporter.errors.map(_.text)}")
      results.resources.elements.collect { case r: IResource => r }
    }
    val tests = edited / "src" / pkg / "test"
    val propertyTest = tests / s"${node}_gumbox_test.cpp"
    val configs = tests / s"${node}_gumbox_configs.hpp"
    val profiles = tests / s"${node}_gumbox_profiles.hpp"
    val userTest = tests / s"${node}_test.cpp"
    val cFile = edited / "src" / pkg / "src" / "gumbox" / cGumbox

    generate(stages(0)(model), edited)
    for (f <- Seq(propertyTest, configs, profiles, userTest, cFile)) {
      assert(!f.exists, s"$f exists for a node without contracts")
    }
    val userText = "// the user's own test\n#include <gtest/gtest.h>\n"
    userTest.writeOver(String(userText))

    generate(stages(1)(model), edited)
    assert(propertyTest.exists && configs.exists && profiles.exists && cFile.exists, s"$node got no property test in $tests")
    val propertyText = propertyTest.read.value
    for (t <- triggers) {
      assert(propertyText.contains(s"TEST(${node}_gumbox, $t)"), s"$propertyTest has no property for $t")
    }
    assert(userTest.read.value == userText, s"$userTest changed")
    assert(!cFile.read.value.contains(clause), s"$cFile checks $clause before it is added")
    val defaultTrials = "  c.numTests = 100;\n"
    val configsText = configs.read.value
    assert(configsText.contains(defaultTrials), s"$configs does not set numTests to 100")
    val editedConfigs = configsText.replace(defaultTrials, "  c.numTests = 7;\n")
    configs.writeOver(String(editedConfigs))

    val resources = generate(stages(2)(model), edited)
    generate(stages(2)(model), fresh)
    assert(cFile.read.value.contains(clause), s"$cFile does not check the added $clause")
    assert(configs.read.value == editedConfigs, s"the user's edit of $configs did not survive")
    assert(userTest.read.value == userText, s"$userTest changed")
    var compared = 0
    for (res <- resources if res.overwrite) {
      val rel = edited.relativize(Os.path(res.dstPath))
      assert((edited / rel.value).read.value == (fresh / rel.value).read.value, s"$rel differs from a fresh generation")
      compared = compared + 1
    }
    assert(compared > 5, s"only $compared regenerated files were compared")
  }

  // A thread's GUMBO subclause altered by f (and kept), every other annex unchanged
  def alterGumbo(model: ir.Aadl, thread: Predef.String)(f: ir.GclSubclause => Option[ir.GclSubclause]): ir.Aadl =
    alterComponent(model, thread)(c => c(annexes = ISZ(c.annexes.elements.flatMap(a => a.clause match {
      case g: ir.GclSubclause => f(g) match {
        case Some(n) => Seq(a(clause = n))
        case _ => Seq()
      }
      case _ => Seq(a)
    }): _*)))

  // The model without its datatypes' GUMBO invariants (a record's fields carry copies of their types')
  def withoutDatatypeInvariants(model: ir.Aadl): ir.Aadl = {
    def visit(d: ir.Component): ir.Component =
      d(subComponents = for (s <- d.subComponents) yield visit(s), annexes = ISZ(d.annexes.elements.filter(a => a.clause match {
        case _: ir.GclSubclause => false
        case _ => true
      }): _*))
    model(dataComponents = for (d <- model.dataComponents) yield visit(d))
  }

  // The model without a port of a component, and without its connections
  def withoutPort(model: ir.Aadl, component: Predef.String, port: Predef.String): ir.Aadl = {
    def isPort(n: ir.Name): Boolean = n.name.size >= 2 && n.name(n.name.size - 1) == String(port) && n.name(n.name.size - 2) == String(component)
    def visit(c: ir.Component): ir.Component = {
      val names = c.identifier.name
      val features =
        if (names.nonEmpty && names(names.size - 1) == String(component))
          c.features.filter(f => !isPort(f.identifier))
        else c.features
      c(features = features, subComponents = for (s <- c.subComponents) yield visit(s),
        connectionInstances = c.connectionInstances.filter(i =>
          !(i.src.feature.nonEmpty && isPort(i.src.feature.get)) && !(i.dst.feature.nonEmpty && isPort(i.dst.feature.get))))
    }
    model(components = for (c <- model.components) yield visit(c))
  }

  // Applies f to every component whose own name is id
  def alterComponent(model: ir.Aadl, id: Predef.String)(f: ir.Component => ir.Component): ir.Aadl = {
    var found = false
    def visit(c: ir.Component): ir.Component = {
      val n = c(subComponents = for (s <- c.subComponents) yield visit(s))
      val names = c.identifier.name
      if (names.nonEmpty && names(names.size - 1) == String(id)) {
        found = true
        f(n)
      } else n
    }
    val ret = model(components = for (c <- model.components) yield visit(c))
    assert(found, s"no component is named $id")
    ret
  }

  def property(name: Predef.String, values: ir.PropertyValue*): ir.Property =
    ir.Property(name = ir.Name(ISZ(String(name)), None()), propertyValues = ISZ(values: _*), appliesTo = ISZ())

  // Replaces or adds a property
  def withProperty(properties: ISZ[ir.Property], p: ir.Property): ISZ[ir.Property] =
    properties.filter(q => q.name.name(q.name.name.size - 1) != p.name.name(0)) :+ p

  // A platform-provided node's generated remap rules against a user's conflicting rule in the
  // node's preserved launch block (Generator.genXmlFormatPlatformProvidedNodeDecl and
  // genPyFormatPlatformProvidedNodeDecl).  The case is generated, the user's rule is added to the node's preserved block in
  // both launch files, and the case is regenerated.  Then, in each file: the user's rule survives,
  // the generated rule is still there and comes first (rcl applies the first rule that matches, and
  // launch_ros puts ros_arguments before remappings, so the model wins), and the Python launch file
  // still parses -- a generated remappings= would have made the user's a repeated keyword argument.
  def testRemapRegenerationWithUserRule(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption,
                                        launchDir: Predef.String, launchName: Predef.String, nodeMarker: Predef.String,
                                        generatedXml: Predef.String, userXml: Predef.String,
                                        generatedPy: Predef.String, userPy: Predef.String, verbose: B): Unit = {
    val dest = resultsRoot / testName / "regen"
    dest.removeAll()
    val model = TestUtil.getModel(airFile = Some(airFile), phantomOptions = None(), rootAadlDir = modelDir, testModes = ISZ(), testName = testName, verbose = verbose)
    def generate(): Unit = {
      val reporter = Reporter.create
      CodeGen.codeGen(
        model = model, shouldWriteOutResources = T,
        options = config(workspaceRootDir = Some(modelDir.canon.value), ros2OutputWorkspaceDir = Some(dest.value)),
        plugins = ISZ(), store = Map.empty, reporter = reporter,
        transpilerCallback = (_, _) => 0,
        proyekIveCallback = _ => 0,
        sergenCallback = (_, _) => 0,
        slangCheckCallback = (_, _) => 0)
      if (verbose || reporter.hasError) {
        reporter.printMessages()
      }
      assert(!reporter.hasError, s"$testName: generating into $dest reported errors")
    }
    // the user's line, right after the node's preserved-block begin marker
    def addAfterMarker(p: Os.Path, line: Predef.String): Unit = {
      val t = p.read.value
      val i = t.indexOf(nodeMarker)
      assert(i >= 0, s"$p has no '$nodeMarker'")
      val eol = t.indexOf('\n', i)
      val indent = t.substring(t.lastIndexOf('\n', i) + 1, i)
      p.writeOver(String(t.substring(0, eol + 1) + indent + line + "\n" + t.substring(eol + 1)))
    }
    def check(p: Os.Path, generated: Predef.String, user: Predef.String): Unit = {
      val t = p.read.value
      val g = t.indexOf(generated)
      val u = t.indexOf(user)
      assert(u >= 0, s"$p: the user's rule did not survive regeneration: $user")
      assert(g >= 0, s"$p: the generated rule is missing: $generated")
      assert(g < u, s"$p: the generated rule must come before the user's, so that it applies first")
    }

    generate()
    val xml = dest / "src" / launchDir / "launch" / s"$launchName.launch.xml"
    val py = dest / "src" / launchDir / "launch" / s"$launchName.launch.py"
    addAfterMarker(xml, userXml)
    addAfterMarker(py, userPy)
    generate()
    check(xml, generatedXml, userXml)
    check(py, generatedPy, userPy)
    val parsed = Os.proc(ISZ("python3", "-c", "import ast, sys; ast.parse(open(sys.argv[1]).read())", py.value)).run()
    assert(parsed.ok, s"$py does not parse: ${parsed.err}")
  }

  // A model the ROS 2 backend must refuse with exactly the given errors, from one generation run.
  // Each entry lists fragments that one error must all contain, and each error may satisfy only
  // one entry, so fragments that happen to overlap cannot be met by a single diagnostic.  The
  // error count must equal the number of entries, so a model meant to have one violation shows
  // that it has only that one.  Nothing may be written.
  def testRosRejectedExactly(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption,
                             expectedErrors: Seq[Seq[Predef.String]], verbose: B): Unit = {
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
    val texts: Seq[Predef.String] = reporter.errors.elements.map(_.text.value)
    var unmatched: Seq[Predef.String] = texts
    for (fragments <- expectedErrors) {
      unmatched.indexWhere(t => fragments.forall(f => t.contains(f))) match {
        case -1 =>
          assert(false, s"no remaining error contains all of ${fragments.mkString("[", " | ", "]")}; unmatched errors: ${unmatched.mkString("\n---\n")}")
        case i =>
          unmatched = unmatched.patch(i, Nil, 1)
      }
    }
    assert(texts.size == expectedErrors.size,
      s"expected exactly ${expectedErrors.size} error(s) but got ${texts.size}; unexpected: ${unmatched.mkString("\n---\n")}")
    assert(!(destDir / "src").exists, s"files were generated for a rejected model under $destDir")
  }

  // Generation succeeds (no error) and reports a warning containing expectedWarning; the output is not compared
  def testRosWarned(testName: String, airFile: Os.Path, modelDir: Os.Path, config: CodegenOption,
                    expectedWarning: String, verbose: B): Unit = {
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
    if (verbose || reporter.hasError) {
      reporter.printMessages()
    }
    assert(!reporter.hasError, s"$testName: generation reported errors")
    val matching = reporter.warnings.filter(w => ops.StringOps(w.text).contains(expectedWarning))
    assert(matching.nonEmpty, s"expected a warning containing: $expectedWarning; got: ${reporter.warnings.map(_.text)}")
  }

  // A C++ fixture suite (milestone 2 of doc/CppPythonTestingAndMonitoring-design.md), suiteDir =
  // ros2-tools/cpp-tests/<test>/<mode>: user sources (*_src.cpp, replacing the generated ones), fixture_control.hpp
  // (into include/), the test node's test/<node>_test.cpp, C GUMBOX profiles and configurations
  // (test/<node>_gumbox_profiles.hpp, test/<node>_gumbox_configs.hpp, replacing the generated-once ones), and
  // suite.properties (node; tests, the number of
  // gtests the suite runs; and libraries: the <node>_TEST_LIBRARIES the CMake preserved block sets, another
  // node's library for a test of two node types).  Overlaid on the generated node package pkgDir; returns the
  // node and the number of tests, or why it could not be overlaid.
  def overlayCppTests(suiteDir: Os.Path, pkgDir: Os.Path): scala.Either[Predef.String, (Predef.String, Int)] = {
    val props = new java.util.Properties()
    val in = new java.io.FileInputStream((suiteDir / "suite.properties").value.value)
    try props.load(in) finally in.close()
    val node: Predef.String = props.getProperty("node", "")
    val libraries: Predef.String = props.getProperty("libraries", "")
    val tests: Int = scala.util.Try(props.getProperty("tests", "").toInt).getOrElse(0)
    if (node.isEmpty) return scala.Left(s"$suiteDir/suite.properties names no node")
    if (tests <= 0) return scala.Left(s"$suiteDir/suite.properties gives no number of tests")
    (pkgDir / "test").mkdirAll()
    for (f <- suiteDir.list.elements if f.isFile) {
      val name = f.name.value
      if (name.endsWith("_src.cpp")) f.copyOverTo(pkgDir / "src" / "user_code" / name)
      else if (name == "fixture_control.hpp") f.copyOverTo(pkgDir / "include" / name)
      else if (name.endsWith("_test.cpp")) f.copyOverTo(pkgDir / "test" / name)
      // a suite's C GUMBOX profiles and configurations replace the generated-once ones (milestone 3, piece 3f)
      else if (name.endsWith("_gumbox_profiles.hpp") || name.endsWith("_gumbox_configs.hpp")) f.copyOverTo(pkgDir / "test" / name)
    }
    if (!(pkgDir / "test" / s"${node}_test.cpp").exists) return scala.Left(s"$suiteDir has no ${node}_test.cpp")
    if (libraries.nonEmpty) {
      val cmake = pkgDir / "CMakeLists.txt"
      val marker = "# Additions within these tags will be preserved when re-running Codegen\n"
      val text = cmake.read.value
      val at = text.indexOf(marker)
      if (at < 0) return scala.Left(s"$cmake has no preserved block")
      cmake.writeOver(String(text.substring(0, at + marker.length) + s"set(${node}_TEST_LIBRARIES $libraries)\n" +
        text.substring(at + marker.length)))
    }
    return scala.Right((node, tests))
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

      // A C++ fixture suite of the test (ros2-tools/cpp-tests/<test>/<mode>, overlayCppTests), overlaid now that
      // the results were compared, built with the package (these builds leave BUILD_TESTING on) and run by
      // colcon test among the checks
      val cppSuiteDir: Os.Path = expectedRoot.up.up / "ros2-tools" / "cpp-tests" / testName / strictModeString
      val hasCppTests: B = B(cppSuiteDir.exists)
      // the suite's test node and number of gtests
      val cppSuite: scala.Option[(Predef.String, Int)] =
        if (!hasCppTests) scala.None
        else overlayCppTests(cppSuiteDir, destDir / "src" / pkgName) match {
          case scala.Left(why) =>
            failureReasons = failureReasons :+ s"C++ test suite overlay failed: $why"
            scala.None
          case scala.Right(suite) => scala.Some(suite)
        }

      // A Python node package is checked after it is built: every module imports on its own, every
      // node instantiates, every entry point resolves, and the enum converter labels every value
      // (doc/Ros2PythonNodes-design.md, milestone 2).  A C++ package is checked by its compiler.
      val hasPyNodePkg: B = B(srcPkgs.exists(_.endsWith("_py_pkg")))
      // the Ros2/periodic-events model also has focused dispatch-semantics tests (milestone 3)
      val hasDispatchTests: B = B(srcPkgs.exists(_.endsWith("periodic_events_py_pkg")))
      // the Ros2/periods model has timer-period tests, for either node language (milestone 4)
      val hasTimingTests: B = B(srcPkgs.exists(n => n == "periods_py_pkg" || n == "periods_cpp_pkg"))
      // the Ros2/hybrid-dispatch model has live dispatch tests (doc/HybridDispatch-design.md, step 1)
      val hasHybridTests: B = B(srcPkgs.contains("hybrid_dispatch_cpp_pkg"))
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
      // The Python node package's own tests (its generated flake8, pep257 and copyright tests,
      // milestone 6): colcon test runs them and fails if a test fails or cannot run; colcon
      // test-result reports each failure (and fails on one); the check fails if either did
      val pyPkgName: Predef.String = pkgWithSuffix("_py_pkg")
      def colconTest(ws: Predef.String): Seq[Predef.String] =
        if (!hasPyNodePkg) Seq()
        else Seq(s"(cd $ws && { colcon test --base-paths src --packages-select $pyPkgName --return-code-on-test-failure " +
          s"> colcon-test.log 2>&1; tested=$$?; colcon test-result --verbose --test-result-base build/$pyPkgName; " +
          s"reported=$$?; [ $$tested -eq 0 ] && [ $$reported -eq 0 ] || { tail -40 colcon-test.log; false; }; })")
      // The C++ node package's gtest suite, from its fixture suite (cppSuite): as the Python package's tests, and
      // the test node's gtest results must show the suite's number of tests run (colcon succeeds with none, as
      // when the test is not registered); then every C GUMBOX property must have run as many passing trials as its
      // configuration wants (ros2-tools/check_property_trials.py: a property that gave up passes otherwise), when the
      // package has property tests (a <node>_gumbox_test.cpp, which C GUMBOX nodes get): a suite of a package
      // without GUMBO contracts has none, and the checker fails a package without them
      val hasPropertyTests: B = B((destDir / "src" / pkgName / "test").exists &&
        (destDir / "src" / pkgName / "test").list.elements.exists(p => p.name.value.endsWith("_gumbox_test.cpp")))
      def colconCppTest(ws: Predef.String, tools: Predef.String): Seq[Predef.String] = cppSuite match {
        case scala.None => Seq()
        case scala.Some((node, tests)) =>
          val results = s"build/$pkgName/test_results/$pkgName/${node}_test.gtest.xml"
          val q: Predef.String = "\""
          Seq(s"(cd $ws && { colcon test --base-paths src --packages-select $pkgName --return-code-on-test-failure " +
            s"> colcon-cpp-test.log 2>&1; tested=$$?; colcon test-result --verbose --test-result-base build/$pkgName; " +
            s"reported=$$?; [ $$tested -eq 0 ] && [ $$reported -eq 0 ] || { tail -60 colcon-cpp-test.log; false; }; } && " +
            s"{ grep -q '<testsuites tests=$q$tests$q failures=${q}0$q disabled=${q}0$q errors=${q}0$q' $results || " +
            s"{ echo 'the C++ suite did not run its $tests tests:'; head -3 $results; false; }; }" +
            (if (hasPropertyTests) s" && python3 $tools/check_property_trials.py . $pkgName)" else ")"))
      }
      def checkCommands(ws: Predef.String, tools: Predef.String, twin: scala.Option[Predef.String]): Seq[Predef.String] = {
        val checks = (if (hasPyNodePkg) Seq(s"python3 $tools/validate_python_workspace.py $ws") else Seq()) ++
          colconTest(ws) ++ colconCppTest(ws, tools) ++
          (if (hasDispatchTests) Seq(s"python3 $tools/dispatch_semantics_test.py $ws") else Seq()) ++
          (if (hasTimingTests) Seq(s"python3 $tools/timing_test.py $ws") else Seq()) ++
          (if (hasHybridTests) Seq(s"$tools/hybrid_dispatch_test.sh $ws") else Seq()) ++
          twin.toSeq.map(t => s"python3 $tools/topic_parity_test.py $ws $t")
        if (checks.isEmpty) checks
        else Seq(s"export RMW_IMPLEMENTATION=$checkRmw",
          s"{ ros2 pkg prefix $checkRmw > /dev/null || { echo 'the checks need $checkRmw (ros-jazzy-rmw-cyclonedds-cpp)'; false; }; }") ++
          checks
      }
      val ros2ToolsDir: Os.Path = expectedRoot.up.up / "ros2-tools"
      val microrosAppsDir = destDir / "microros_apps"
      val hasMicroros = microrosAppsDir.exists && microrosAppsDir.isDir
      // The generated Python targets Jazzy (Python 3.12, rclpy's Jazzy API; doc/Ros2PythonNodes-design.md,
      // design decision 3), so a local ROS 2 installation of another distribution (CI's micro-ROS
      // job uses Humble) builds and checks only the C++ and micro-ROS cases
      val localDistro: Predef.String = if (ros2SetupPath.nonEmpty) ros2SetupPath.get.up.name.value else ""
      if (hasPyNodePkg && ros2SetupPath.nonEmpty && localDistro != "jazzy") {
        println(s"$testName ($strictModeString): not built or checked: Python nodes target ROS 2 Jazzy, the local installation is $localDistro")
      } else if (ros2SetupPath.nonEmpty) {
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
          // desktop components (dbus, gtk) whose post-install scripts fail in a container; rosdep update fetches
          // its sources lists over the network, and a read timeout there (frequent) is retried twice
          s"echo 'APT::Install-Recommends \"0\";' > /etc/apt/apt.conf.d/99-no-recommends && " +
            s"cd /root/results && apt-get update -qq && " +
            s"{ rosdep update -q || { sleep 10; rosdep update -q; } || { sleep 30; rosdep update -q; }; } && " +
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
