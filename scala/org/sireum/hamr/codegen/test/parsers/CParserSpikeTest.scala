package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.hamr.codegen.microkit.plugins.reporting.CContainers
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 0 C feasibility samples (RobustParsers-requirements.md §11, Phase 0): the lossless C
  * lexer round-trips every on-disk `.c`/`.h` file of the test resources (and the sDDF and Microkit
  * sources when checked out next to kekinian), the top-level scan finds what the old reporting
  * scanner found (its frozen files since the Phase 9 switch-over, `RobustParsers-phase9-c-plan.md`:
  * the scanner is deleted), and the scan is timed. Bundled expected outputs are not extracted here. */
/** What each character of a C file is, computed directly from the text: comment, literal, directive,
  * or code with its brace depth (`extern "C" {` does not count), parenthesis depth, and whether its
  * statement starts with `typedef`. An oracle for `CParserSpikeTest` that does not use `CLexer`. */
class CMask(text: Predef.String) {
  private val n = text.length
  private val cls = Array.fill(n)("")
  private val starts: Vector[Int] = 0 +: text.indices.filter(text.charAt(_) == '\n').map(_ + 1).toVector

  locally {
    var i = 0
    var parens = 0
    var braces = List[Boolean]() // whether each open brace counts
    var stmt = new scala.collection.mutable.StringBuilder
    var lineStart = true
    var declarator = false
    var conds = List[(List[Boolean], Int)]()
    def fill(to: Int, c: Predef.String): Unit = { while (i < to && i < n) { cls(i) = c; i += 1 } }
    def endOf(p: Int, s: Predef.String): Int = { val k = text.indexOf(s, p); if (k < 0) n else k + s.length }
    while (i < n) {
      val c = text.charAt(i)
      if (text.startsWith("/*", i)) fill(endOf(i + 2, "*/"), "inside a comment")
      else if (text.startsWith("//", i)) fill(endOf(i, "\n") - 1 max (i + 1), "inside a comment")
      else if (c == '#' && lineStart) {
        var e = i
        while (e < n && !(text.charAt(e) == '\n' && text.charAt(e - 1) != '\\')) e += 1
        // the branches of a conditional start at the same nesting
        "^#\\s*(if|el|endif)".r.findFirstMatchIn(text.substring(i, e)).map(_.group(1)) match {
          case scala.Some("if") => conds = (braces, parens) :: conds
          case scala.Some("el") if conds.nonEmpty => braces = conds.head._1; parens = conds.head._2
          case scala.Some("endif") => conds = conds.drop(1)
          case _ =>
        }
        fill(e, "inside a directive (e.g. a multi-line #define)")
      } else if (c == '"' || c == '\'') {
        var e = i + 1
        while (e < n && text.charAt(e) != c && text.charAt(e) != '\n') e += (if (text.charAt(e) == '\\') 2 else 1)
        if (text.substring(i, (e + 1) min n) == "\"C\"") stmt ++= "\"C\""
        fill(e + 1, "inside a literal")
        lineStart = false
      } else {
        if (c == '\n') lineStart = true else if (!c.isWhitespace) lineStart = false
        if (c == '}') braces = braces.drop(1)
        if (c == ')') parens -= 1
        // `int (*fp)(int)`, `int (f)(void)`: a parenthesized declarator, not a parameter
        if (c == '(' && parens == 0)
          declarator = text.substring(i + 1).take(8).trim.startsWith("*") || "^\\s*\\w+\\s*\\)\\s*[(\\[]".r.findFirstIn(text.substring(i + 1).take(200)).nonEmpty
        cls(i) =
          if (braces.contains(true)) "inside braces (local variable or member)"
          else if (parens > 0 && !declarator) "function parameter"
          else if (stmt.take(60).toString.trim.matches("(?s)typedef\\b.*")) "typedef name"
          else ""
        if (c == '{') braces = !stmt.take(60).toString.trim.matches("(?s)extern\\s*\"C\"") :: braces
        if (c == '(') parens += 1
        if (!braces.contains(true)) {
          // a `}` ends the statement after a function body (`…)` before its `{`), not after a type's
          if (c == ';' || (c == '{' && !braces.head) || (c == '}' && stmt.reverseIterator.find(!_.isWhitespace).forall(_ == ')')))
            stmt = new scala.collection.mutable.StringBuilder
          else stmt += c
        }
        i += 1
      }
    }
  }

  def line(l: Int): Predef.String =
    if (l < 1 || l > starts.size) "" else text.substring(starts(l - 1), if (l < starts.size) starts(l) - 1 else n)

  /** the class of each occurrence of `name` on line `l`; "" is file-scope code */
  def classes(name: Predef.String, l: Int): Vector[Predef.String] =
    ("\\b" + java.util.regex.Pattern.quote(name) + "\\b").r.findAllMatchIn(line(l)).map(m => cls(starts(l - 1) + m.start)).toVector
}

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
      // what the old reporting scanner finds (methods, fields) must be found by the scan; every difference is
      // classified. Since the Phase 9 switch-over (DC7) the old scanner's files are its frozen ones, on the baseline's
      // inputs found in the test resources (`CReporterParityTest`: their `.c` files; not the parity test's fixtures,
      // which are differential cases for the projection, `attr_arg.c` among them)
      var compared = 0
      var oldFailed = 0
      val cats = scala.collection.mutable.Map[Predef.String, Int]().withDefaultValue(0)
      val unexplained = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val base = CReporterParityTest.baselineDir
      val rows = (base / "manifest.tsv").read.value.split("\n").drop(1).filter(_.nonEmpty).map(_.split("\t", -1)).toVector
        .filter(a => a(4).split(" \\| ").exists(_.startsWith("resources:")))
      assert(rows.nonEmpty, s"no baseline at $base")
      for (a <- rows) {
        val f = s"${a(0)} (${CReporterParityTest.unesc(a(2))})"
        val text = (base / "inputs" / s"${a(0)}.c.txt").read.value
        CReporterParityTest.frozenOpt(text) match {
          case scala.Some(old) =>
            compared += 1
            val toks = CLexer.lex(SourceText.create(Some(String(f)), String(text)), Reporter.create)
            val decls = CTopLevel.scan(toks).elements
            val fns = decls.filter(_.isFunction).map(_.name.value).toSet
            val objs = decls.filter(!_.isFunction).map(_.name.value).toSet
            // classified from the text alone, independently of the new lexer: every occurrence of
            // the name on its line must be somewhere a file-scope declarator cannot be
            val mask = new CMask(text)
            def classify(name: Predef.String, line: Long): Predef.String =
              if (name.isEmpty) "old: empty name"
              else mask.classes(name, line.toInt) match {
                case cs if cs.nonEmpty && !cs.contains("") => s"old: ${cs.head}"
                case _ => unexplained += s"$f:$line: $name: ${mask.line(line.toInt).trim}"; "unexplained"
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
      println(s"[cspike] parity (frozen): inputs=${rows.size} compared=$compared oldParserFailed=$oldFailed differences=${cats.values.sum}")
      for ((k, v) <- cats.toList.sorted) println(s"[cspike]   $k: $v")
      for (u <- unexplained) println(s"[cspike] UNEXPLAINED $u")
      assert(compared > 0)
      // every difference is an old-parser false positive; an unclassified one fails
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
      // (the old scanner's timing ended with the Phase 9 switch-over: its last, 1,112 ms over 4,796 resource files, is in
      // RobustParsers-phase9-c-plan.md)
      for (_ <- 0 until 2) timeNew()
      val news = (0 until 5).map(_ => timeNew()).sorted
      val bytes = all.map(_.size.toLong).sum
      println(s"[cspike] timing: new lex+scan over ${all.size} files ($bytes bytes, incl. reads) median ${news(2) / 1000000} ms " +
        s"(min ${news.head / 1000000}, max ${news.last / 1000000})")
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
      // review p2 #6: splices, comments, and newlines between the parts of a valid invocation
      for (src <- Vector("_Pragma\\\n(\"GCC diagnostic push\") int y;", "_Pragma(\"GCC diagnostic push\"\\\n) int y;",
        "_Pra\\\ngma /* a */ ( // b\n L\"x \\\" ) y\" /* ) */ ) int y;")) {
        val t = CLexer.lex(SourceText.create(None(), String(src)), Reporter.create)
        assert(t.errorCount == Z(0) && roundTrips(t), src)
        assert(CTopLevel.scan(t).elements.toVector.map(d => (d.name.value, d.isFunction.value)) == Vector(("y", false)), src)
      }
      for (src <- Vector("_Pragma() int y;", "_Pragma(\"x\n int y;", "_Pragma(\"x\"\n#define Z 1\nint y;")) {
        val t = CLexer.lex(SourceText.create(None(), String(src)), Reporter.create)
        assert(t.errorCount > Z(0) && roundTrips(t) && CTopLevel.scan(t).elements.exists(_.name.value == "y"), src)
      }
    }

    * - {
      // what the parity test excuses is what it says it is
      val src = "int (f)(void);\nint (*fp)(int p);\nint g(int q);\nint (arr)[3];\nint h(int (cb)(int r)) { int s; }\nint t;"
      val mask = new CMask(src)
      for ((name, line, want) <- Vector(("f", 1, ""), ("fp", 2, ""), ("g", 3, ""), ("q", 3, "function parameter"), ("arr", 4, ""), ("h", 5, ""),
        ("cb", 5, "function parameter"), ("r", 5, "function parameter"), ("s", 5, "inside braces (local variable or member)"), ("t", 6, "")))
        assert(mask.classes(name, line) == Vector(want), s"$name: ${mask.classes(name, line)}")
    }
  }
}
