package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 3 (~/devel/archive/ros2-unit-testing/m1/step3/PLAN.md): arsit's Slang GumboX for a
// model, generated in-tree, compiled against the test JVM's own runtime (the working tree's: arsit's
// project pins an older JitPack runtime), loaded child-first, and parsed with Slang's parser for the
// conformance of the C GUMBOX's signatures and aggregates.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.test.microkit.MicrokitTests
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.lang.{ast => AST}
import org.sireum.message.Reporter

object GumboXArsit {

  /** A class loader that loads the generated project's own packages (`art`, the model's base
    * package) itself, and everything else (the Slang runtime) from the test JVM. */
  class ChildFirst(urls: Array[java.net.URL], parent: ClassLoader, prefixes: Seq[Predef.String])
    extends java.net.URLClassLoader(urls, parent) {
    override def loadClass(name: Predef.String, resolve: scala.Boolean): Class[_] = getClassLoadingLock(name).synchronized {
      if (prefixes.exists(p => name.startsWith(p))) {
        val loaded: Class[_] = findLoadedClass(name)
        val c: Class[_] = if (loaded != null) loaded else findClass(name)
        if (resolve) resolveClass(c)
        c
      } else super.loadClass(name, resolve)
    }
  }

  /** arsit's project for a model: its Slang source directory, its compiled classes and their loader. */
  case class Project(slang: Os.Path, classes: Os.Path, loader: ClassLoader, basePackage: Predef.String)

  /** arsit codegen (JVM platform, GumboX) of the model in `modelDir` (its AIR `.slang/<json>`) into
    * a fresh directory. */
  def generate(modelDir: Os.Path, basePackage: Predef.String, json: Predef.String = "top_impl_Instance.json"): Os.Path = {
    val o = Os.tempFix(s"gumbox-arsit-$basePackage-", "")
    o.removeAll()
    o.mkdirAll()
    val model = TestUtil.getModel(Some(modelDir / ".slang" / json), None(), modelDir, ISZ(), basePackage, F)
    val opts = MicrokitTests.baseOptions(
      platform = HamrCli.CodegenHamrPlatform.JVM,
      workspaceRootDir = Some(modelDir.canon.value),
      packageName = Some(basePackage),
      outputDir = Some(o.value),
      slangOutputDir = Some((o / "slang").value))
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT, CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins, store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    assert(!reporter.hasError, s"arsit codegen of $modelDir failed:\n${reporter.messages.elements.map(_.text).mkString("\n")}")
    o / "slang"
  }

  /** The Sireum home of this checkout. */
  def sireumHome: Os.Path = TestUtil.getSireum.up.up

  /** Runs sergen on arsit's project in `slang` as its `bin/sergen.cmd` would, JSON only (`-m json`):
    * its file list, its `-p` package and its output directory (under `src/main`, so `compile` builds
    * the generated `JSON.scala`). Returns a line saying what ran and the Sireum version. */
  def sergen(slang: Os.Path): Predef.String = {
    val cmd = (slang / "bin" / "sergen.cmd").read.value
    val files = "\"(\\.\\./src/main/[^\"]+\\.scala)\"".r.findAllMatchIn(cmd).map(_.group(1)).toSeq
    val pkg = "sergen -p (\\S+)".r.findFirstMatchIn(cmd).get.group(1)
    val outRel = "-o \\$\\{Os.slashDir.up\\}/(\\S+)".r.findFirstMatchIn(cmd).get.group(1)
    val out = slang / outRel
    out.mkdirAll()
    val sireum = sireumHome / "bin" / "sireum"
    val r = Os.proc(ISZ[String](sireum.value, "tools", "sergen", "-p", pkg, "-m", "json", "-o", out.value) ++
      ISZ[String](files.map(String(_)): _*)).at(slang / "bin").redirectErr.run()
    assert(r.ok, s"sergen failed:\n${r.out}")
    val v = Os.proc(ISZ[String](sireum.value, "--version")).redirectErr.run()
    s"sergen -p $pkg (${files.size} files) -> $outRel; ${v.out.value.trim.linesIterator.toSeq.headOption.getOrElse("")}"
  }

  /** Compiles the project's main sources (not the inspector, which needs hamr-vision) with scalac and
    * the Slang plugin, against the test JVM's class path: the working tree's runtime. */
  def compile(slang: Os.Path): Os.Path = {
    val classes = slang.up / "classes"
    classes.removeAll()
    classes.mkdirAll()
    val cp = System.getProperty("java.class.path")
    val entries = cp.split(java.io.File.pathSeparator).toSeq
    val lib = entries.find(e => e.contains("scala-library-2.13") && e.endsWith(".jar")).getOrElse(
      sys.error(s"no scala-library on the class path: $cp"))
    val scalaJars = Seq("scala-compiler", "scala-reflect").map(n => lib.replace("scala-library", n)) :+ lib
    for (j <- scalaJars) assert(new java.io.File(j).exists, s"missing $j")
    val versions = (sireumHome / "versions.properties").readLines.elements.map(_.value)
    val pluginVersion = versions.find(_.startsWith("org.sireum%%scalac-plugin%=")).get.split("=")(1)
    val plugin = sireumHome / "lib" / s"scalac-plugin-$pluginVersion.jar"
    assert(plugin.exists, s"missing $plugin")
    val sources = Os.Path.walk(slang / "src" / "main", F, F, (p: Os.Path) => p.ext == String("scala") && !p.value.value.contains("/inspector/"))
    val argFile = slang.up / "scalac-sources"
    argFile.writeOver(sources.elements.map(_.value.value).mkString("\n"))
    val javaExe = Os.path(System.getProperty("java.home")) / "bin" / "java"
    val r = Os.proc(ISZ[String](javaExe.value, "-cp", scalaJars.mkString(java.io.File.pathSeparator), "scala.tools.nsc.Main",
      "-release", "21", "-Ydelambdafy:method", "-language:postfixOps", "-nowarn", s"-Xplugin:${plugin.value}",
      "-classpath", cp, "-d", classes.value, s"@${argFile.value}")).redirectErr.run()
    assert(r.ok, s"scalac failed on arsit's project:\n${r.out.value.linesIterator.take(60).mkString("\n")}")
    classes
  }

  /** Loads the compiled project child-first for `art` and the base package. The Slang runtime must be
    * the test JVM's (checked). */
  def load(slang: Os.Path, classes: Os.Path, basePackage: Predef.String): Project = {
    val loader = new ChildFirst(Array(new java.io.File(classes.value.value).toURI.toURL), getClass.getClassLoader,
      Seq("art.", s"$basePackage."))
    assert(loader.loadClass("org.sireum.Z") eq classOf[org.sireum.Z], "the project's Slang runtime is not the test JVM's")
    Project(slang, classes, loader, basePackage)
  }

  def build(modelDir: Os.Path, basePackage: Predef.String): Project = {
    val slang = generate(modelDir, basePackage)
    val classes = compile(slang)
    load(slang, classes, basePackage)
  }

  // -- parsing arsit's source ------------------------------------------------------------------

  /** A method of a generated object: its name, parameters (name, type as printed) and body. */
  case class Method(name: Predef.String, params: Seq[(Predef.String, Predef.String)], body: scala.Option[AST.Body])

  /** The methods of every object (by object name) in the Slang files (`// #Sireum`) under `dir`. */
  def objects(dir: Os.Path): scala.collection.immutable.Map[Predef.String, Seq[Method]] = {
    var r = scala.collection.immutable.Map[Predef.String, Seq[Method]]()
    // the Slang files (`// #Sireum`): the GumboX objects and the datatypes' companions
    for (f <- Os.Path.walk(dir, F, F, (p: Os.Path) => p.ext == String("scala")).elements
         if f.read.value.trim.startsWith("// #Sireum")) {
      val reporter = Reporter.create
      org.sireum.lang.parser.Parser.parseTopUnit[AST.TopUnit.Program](f.read, F, F, Some(f.toUri), reporter) match {
        case org.sireum.Some(p) =>
          for (s <- p.body.stmts.elements) s match {
            case o: AST.Stmt.Object =>
              val ms = o.stmts.elements.collect { case m: AST.Stmt.Method =>
                Method(m.sig.id.value.value,
                  m.sig.params.elements.map(q => (q.id.value.value, q.tipe.prettyST.render.value)),
                  if (m.bodyOpt.nonEmpty) scala.Some(m.bodyOpt.get) else scala.None)
              }
              r = r + (o.id.value.value -> ms)
            case _ =>
          }
        case _ => sys.error(s"cannot parse $f:\n${reporter.messages.elements.map(_.text).mkString("\n")}")
      }
    }
    r
  }

  /** The parameter names of every `@datatype class` (by name) in the Slang files under `dir`: arsit's
    * containers, whose constructors take their fields in this order. */
  def classParams(dir: Os.Path): scala.collection.immutable.Map[Predef.String, Seq[Predef.String]] = {
    var r = scala.collection.immutable.Map[Predef.String, Seq[Predef.String]]()
    for (f <- Os.Path.walk(dir, F, F, (p: Os.Path) => p.ext == String("scala")).elements
         if f.read.value.trim.startsWith("// #Sireum")) {
      val reporter = Reporter.create
      org.sireum.lang.parser.Parser.parseTopUnit[AST.TopUnit.Program](f.read, F, F, Some(f.toUri), reporter) match {
        case org.sireum.Some(p) =>
          for (s <- p.body.stmts.elements) s match {
            case a: AST.Stmt.Adt if !a.isRoot => r = r + (a.id.value.value -> a.params.elements.map(_.id.value.value))
            case _ =>
          }
        case _ => sys.error(s"cannot parse $f:\n${reporter.messages.elements.map(_.text).mkString("\n")}")
      }
    }
    r
  }

  /** The names of the methods a body calls, in evaluation order (left to right, operands before the
    * operation), keeping those `keep` accepts; a call `A.B.m(...)` is named `m`. */
  def calls(body: AST.Body, keep: Predef.String => scala.Boolean): Seq[Predef.String] = {
    var out = Seq[Predef.String]()
    def exp(e: AST.Exp): Unit = e match {
      case i: AST.Exp.Invoke =>
        for (r <- i.receiverOpt.toIS.elements) exp(r)
        for (a <- i.args.elements) exp(a)
        val n = i.ident.id.value.value
        if (keep(n)) out = out :+ n
      case b: AST.Exp.Binary =>
        exp(b.left)
        exp(b.right)
      case u: AST.Exp.Unary => exp(u.exp)
      case s: AST.Exp.Select => for (r <- s.receiverOpt.toIS.elements) exp(r)
      case i: AST.Exp.If =>
        exp(i.cond)
        exp(i.thenExp)
        exp(i.elseExp)
      case b: AST.Exp.StrictPureBlock => stmt(b.block)
      case _ =>
    }
    def stmt(s: AST.Stmt): Unit = s match {
      case v: AST.Stmt.Var => for (i <- v.initOpt.toIS.elements) assignExp(i)
      case e: AST.Stmt.Expr => exp(e.exp)
      case b: AST.Stmt.Block => for (x <- b.body.stmts.elements) stmt(x)
      case i: AST.Stmt.If =>
        exp(i.cond)
        for (x <- i.thenBody.stmts.elements) stmt(x)
        for (x <- i.elseBody.stmts.elements) stmt(x)
      case r: AST.Stmt.Return => for (x <- r.expOpt.toIS.elements) exp(x)
      case _ =>
    }
    def assignExp(a: AST.AssignExp): Unit = a match {
      case e: AST.Stmt.Expr => exp(e.exp)
      case b: AST.Stmt.Block => for (x <- b.body.stmts.elements) stmt(x)
      case i: AST.Stmt.If =>
        exp(i.cond)
        for (x <- i.thenBody.stmts.elements) stmt(x)
        for (x <- i.elseBody.stmts.elements) stmt(x)
      case _ =>
    }
    for (s <- body.stmts.elements) stmt(s)
    out
  }
}
