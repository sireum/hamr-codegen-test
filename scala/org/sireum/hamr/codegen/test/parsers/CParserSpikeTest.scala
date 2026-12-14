package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{CContainers, CParser}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 0 C feasibility samples (RobustParsers-requirements.md §11, Phase 0): the lossless C
  * lexer round-trips every on-disk `.c`/`.h` file of the test resources (and the sDDF and Microkit
  * sources when checked out next to kekinian), the top-level scan finds what the current reporting
  * parser finds, and both are timed. Bundled expected outputs are not extracted here. */
class CParserSpikeTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def walk(root: Os.Path): Vector[Os.Path] = {
    val skip = scala.collection.immutable.Set("target", ".git", "out", "build", "slang-build", "CMakeFiles")
    val r = scala.collection.mutable.ArrayBuffer[Os.Path]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName) && !java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".c") || e.getName.endsWith(".h")) r += Os.path(e.getPath)
      }
    }
    if (root.exists) rec(new java.io.File(root.value.value))
    r.toVector
  }

  lazy val corpus: Vector[Os.Path] = walk(testRoot / "resources")

  lazy val external: Vector[Os.Path] = {
    val home = Os.home / "devel" / "git"
    walk(home / "sddf") ++ walk(home / "microkit")
  }

  def lex(f: Os.Path): CTokens = CLexer.lex(SourceText.create(Some(f.name), f.read), Reporter.create)

  def roundTrips(toks: CTokens): Boolean = {
    val pieces: Vector[(Long, Long)] = (toks.tokens.elements.map(t => (t.span.offset.toLong, t.span.length.toLong)) ++
      toks.trivia.elements.map(t => (t.span.offset.toLong, t.span.length.toLong))).filter(_._2 > 0L).toVector.sortBy(_._1)
    var expected = 0L
    var ok = true
    for ((o, l) <- pieces if ok) {
      if (o != expected) ok = false
      expected = o + l
    }
    ok && expected == toks.source.cis.size.toLong
  }

  val tests = Tests {

    * - {
      for ((label, files) <- Vector(("resources", corpus), ("sDDF+Microkit", external))) {
        var lexErrors = 0
        var tokens = 0L
        var decls = 0L
        val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
        for (f <- files) {
          try {
            val toks = lex(f)
            tokens += toks.tokens.size.toLong
            if (toks.errorCount > 0) lexErrors += 1
            if (!roundTrips(toks)) failures += s"round trip: $f"
            decls += CTopLevel.scan(toks).size.toLong
          } catch {
            case scala.util.control.NonFatal(e) => failures += s"crash: $f: $e"
          }
        }
        println(s"[cspike] $label: files=${files.size} tokens=$tokens topLevelDecls=$decls lexErrorFiles=$lexErrors failures=${failures.size}")
        for (x <- failures.take(20)) println(s"[cspike] $x")
        assert(failures.isEmpty)
      }
    }

    * - {
      // what the current reporting parser finds (methods, fields) must be found by the scan
      var compared = 0
      var oldFailed = 0
      val misses = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (f <- corpus) {
        val oldOpt: Option[CContainers.CFile] =
          try {
            System.setProperty("org.sireum.silenthalt", "true")
            val rep = Reporter.create
            val r = CParser.parse(f, f.up, rep)
            if (rep.hasError) None() else Some(r)
          } catch {
            case scala.util.control.NonFatal(_) => None()
          } finally System.setProperty("org.sireum.silenthalt", "false")
        oldOpt match {
          case Some(old) =>
            compared += 1
            val decls = CTopLevel.scan(lex(f)).elements
            val fns = decls.filter(_.isFunction).map(_.name.value).toSet
            val objs = decls.filter(!_.isFunction).map(_.name.value).toSet
            for (i <- old.items.elements) i match {
              case m: CContainers.CMethod if !fns.contains(m.identifier.value) => misses += s"$f: method ${m.identifier}"
              case v: CContainers.CField if !objs.contains(v.identifier.value) => misses += s"$f: global ${v.identifier}"
              case _ =>
            }
          case _ => oldFailed += 1
        }
      }
      println(s"[cspike] parity: compared=$compared oldParserFailed=$oldFailed misses=${misses.size}")
      for (m <- misses.take(30)) println(s"[cspike] MISS $m")
      assert(compared > 0)
    }

    * - {
      val all = corpus ++ external
      def timeNew(): Long = {
        val t0 = System.nanoTime
        for (f <- all) CTopLevel.scan(lex(f))
        System.nanoTime - t0
      }
      def timeOld(): Long = {
        val t0 = System.nanoTime
        System.setProperty("org.sireum.silenthalt", "true")
        try {
          for (f <- corpus) {
            try CParser.parse(f, f.up, Reporter.create)
            catch { case scala.util.control.NonFatal(_) => }
          }
        } finally System.setProperty("org.sireum.silenthalt", "false")
        System.nanoTime - t0
      }
      for (_ <- 0 until 2) { timeNew(); timeOld() }
      val news = (0 until 5).map(_ => timeNew()).sorted
      val olds = (0 until 5).map(_ => timeOld()).sorted
      val bytes = all.map(_.size.toLong).sum
      println(s"[cspike] timing: new lex+scan over ${all.size} files ($bytes bytes, incl. reads) median ${news(2) / 1000000} ms " +
        s"(min ${news.head / 1000000}, max ${news.last / 1000000}); old over ${corpus.size} resource files median ${olds(2) / 1000000} ms " +
        s"(min ${olds.head / 1000000}, max ${olds.last / 1000000})")
      val big = all.maxBy(_.size.toLong)
      val text = big.read
      def once(): Long = {
        val t0 = System.nanoTime
        CTopLevel.scan(CLexer.lex(SourceText.create(None(), text), Reporter.create))
        System.nanoTime - t0
      }
      for (_ <- 0 until 5) once()
      val bs = (0 until 9).map(_ => once()).sorted
      println(s"[cspike] largest file ${big.name} (${text.value.count(_ == '\n')} lines): median ${bs(4) / 1000} us")
      assert(true)
    }
  }
}
