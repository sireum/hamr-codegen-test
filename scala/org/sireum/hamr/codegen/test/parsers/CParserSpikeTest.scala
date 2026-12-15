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

  def roundTrips(toks: CTokens): Boolean =
    ParserCorpus.lossless(
      toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
      toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong).isEmpty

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
        assert(lexErrors == 0)
      }
    }

    * - {
      // what the current reporting parser finds (methods, fields) must be found by the scan;
      // every difference is classified
      var compared = 0
      var oldFailed = 0
      val cats = scala.collection.mutable.Map[Predef.String, Int]().withDefaultValue(0)
      val unexplained = scala.collection.mutable.ArrayBuffer[Predef.String]()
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
            val toks = lex(f)
            val decls = CTopLevel.scan(toks).elements
            val fns = decls.filter(_.isFunction).map(_.name.value).toSet
            val objs = decls.filter(!_.isFunction).map(_.name.value).toSet
            // brace depth at the start of each line, from the tokens
            val src = toks.source
            val depthAtLine = scala.collection.mutable.Map[Long, Int]()
            var depth = 0
            for (t <- toks.tokens.elements) {
              val line = src.lineOf(t.span.offset).toLong
              if (!depthAtLine.contains(line)) depthAtLine(line) = depth
              if (t.isPunct("{") || t.isPunct("<%")) depth += 1
              else if ((t.isPunct("}") || t.isPunct("%>")) && depth > 0) depth -= 1
            }
            val lines = f.read.value.split("\n", -1)
            val directiveLines = scala.collection.mutable.Set[Long]()
            for (tr <- toks.trivia.elements if tr.kind == org.sireum.hamr.codegen.common.parsers.TriviaKind.Directive) {
              val last: Z = if (tr.span.length > Z(0)) tr.span.offset + tr.span.length - Z(1) else tr.span.offset
              val a: Long = src.lineOf(tr.span.offset).toLong
              val b: Long = src.lineOf(last).toLong
              var l: Long = a
              while (l <= b) { directiveLines += l; l += 1L }
            }
            def classify(name: Predef.String, line: Long): Predef.String = {
              val text = if (line >= 1 && line <= lines.length) lines((line - 1).toInt) else ""
              if (name.isEmpty) "old: empty name"
              else if (depthAtLine.getOrElse(line, 0) > 0) "old: inside braces (local variable or member)"
              else if (text.contains("typedef")) "old: typedef name"
              else if (directiveLines.contains(line)) "old: inside a directive (e.g. a multi-line #define)"
              else if (text.indexOf('(') >= 0 && text.indexOf(name) > text.indexOf('(')) "old: function parameter"
              else { unexplained += s"$f:$line: $name: ${text.trim}"; "unexplained" }
            }
            for (i <- old.items.elements) i match {
              case m: CContainers.CMethod if !fns.contains(m.identifier.value) =>
                cats(classify(m.identifier.value, m.pos.beginLine.toLong)) += 1
              case v: CContainers.CField if !objs.contains(v.identifier.value) =>
                cats(classify(v.identifier.value, v.pos.beginLine.toLong)) += 1
              case _ =>
            }
          case _ => oldFailed += 1
        }
      }
      println(s"[cspike] parity: compared=$compared oldParserFailed=$oldFailed differences=${cats.values.sum}")
      for ((k, v) <- cats.toList.sorted) println(s"[cspike]   $k: $v")
      for (u <- unexplained) println(s"[cspike] UNEXPLAINED $u")
      assert(compared > 0)
      // every difference is classified as an old-parser false positive (the classes were reviewed by
      // sampling, spike report §C); a new or unclassified difference fails
      assert(unexplained.isEmpty)
    }

    * - {
      // generated C inside the expected-result bundles: no crash, round trip
      val entries = ParserCorpus.bundleEntries(testRoot, Vector(".c", ".h"))
      var lexErr = 0
      var decls = 0L
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((label, content) <- entries) {
        try {
          val toks = CLexer.lex(SourceText.create(Some(String(label)), String(content)), Reporter.create)
          if (toks.errorCount > 0) lexErr += 1
          if (!roundTrips(toks)) failures += s"round trip: $label"
          decls += CTopLevel.scan(toks).size.toLong
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"crash: $label: $e"
        }
      }
      println(s"[cspike] bundles: cEntries=${entries.size} topLevelDecls=$decls lexErrorEntries=$lexErr failures=${failures.size}")
      for (x <- failures.take(20)) println(s"[cspike] $x")
      assert(entries.nonEmpty && failures.isEmpty)
      assert(lexErr == 0)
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

    * - {
      // inline fixtures (review findings): no crash on `= x;`/`[0] y;`; strings in directives;
      // extern "C" transparent; a bare macro statement; a byte-order mark
      def names(src: Predef.String): Vector[Predef.String] =
        CTopLevel.scan(CLexer.lex(SourceText.create(None(), String(src)), Reporter.create)).elements.toVector.map(_.name.value)
      assert(names("= x;\n[0] y;\nint z;\n") == Vector("z"))
      assert(names("#define X \"*/*\"\nint after;\n") == Vector("after"))
      assert(names("#ifdef __cplusplus\nextern \"C\" {\n#endif\nint f(void);\n#ifdef __cplusplus\n}\n#endif\n") == Vector("f"))
      assert(names("CHECK(a, b)\nstatic void g(void) { }\n") == Vector("g"))
      val bom = CLexer.lex(SourceText.create(None(), String("\uFEFFint w;\n")), Reporter.create)
      assert(bom.errorCount == 0 && bom.tokens(0).text == String("int"))
      // review p1 #15: a splice between tokens is leading trivia of the next token, not part of `;`
      val sp = CLexer.lex(SourceText.create(None(), String("int x;\\\nint y;\n")), Reporter.create)
      val semi = sp.tokens.elements.find(_.text == String(";")).get
      assert(semi.span.length == Z(1))
      val int2 = sp.tokens(3)
      assert(int2.text == String("int") && sp.trivia.elements.slice(int2.triviaStart.toInt, int2.triviaEnd.toInt)
        .exists(_.kind == org.sireum.hamr.codegen.common.parsers.TriviaKind.Splice))
      // a splice inside a token stays in it
      val inTok = CLexer.lex(SourceText.create(None(), String("in\\\nt q;\n")), Reporter.create)
      assert(inTok.tokens(0).span.length == Z(5) && inTok.tokens(1).text == String("q"))
      // an unterminated _Pragma is diagnosed and does not hide later declarations
      val pr = CLexer.lex(SourceText.create(None(), String("_Pragma(\"x\"\nint later;\n")), Reporter.create)
      assert(pr.errorCount > Z(0) && CTopLevel.scan(pr).elements.map(_.name.value).contains("later"))
    }
  }
}
