package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{ParserLimits, RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.python._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 7 (`RobustParsers-phase7-plan.md`, step 6 for Python): criteria 1 (no crash under a seeded fuzz of at least
  * 1,000 mutations), 3 (recovery inside and outside the envelope, `PythonSyntax`'s Scaladoc), 6 (round trip, with
  * Unicode, NUL, a BOM, CRLF and CR, tabs, form feeds), and 9's scaling and nesting limits for Python,
  * `RobustParsers-requirements.md` §10, §4. */
class PythonParserRecoveryTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def parse(text: Predef.String): (PyIndex, Reporter) = {
    val reporter = Reporter.create
    (PythonSyntax.parse(SourceText.create(None(), String(text)), reporter), reporter)
  }

  /** a deterministic sample of corpus Python files with several functions and no errors */
  lazy val sample: Vector[Predef.String] = {
    val r = scala.collection.mutable.ArrayBuffer[java.io.File]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!scala.collection.immutable.Set("target", ".git", "out", "build", "install", "log").contains(e.getName) &&
            !java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".py")) r += e
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value))
    val files = r.toVector
    val step = scala.math.max(1, files.size / 300)
    files.indices.filter(_ % step == 0).map(i => new Predef.String(java.nio.file.Files.readAllBytes(files(i).toPath), "UTF-8"))
      .filter { text =>
        val (idx, rep) = parse(text)
        !rep.hasError.value && idx.symbols.elements.count(_.kind == PySymbolKind.Function) >= 3
      }.take(60).toVector
  }

  def lossless(text: Predef.String): Predef.String = {
    val toks = PythonLexer.lex(SourceText.create(None(), String(text)), ParserLimits.default, Reporter.create)
    ParserCorpus.lossless(
      toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
      toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
  }

  def cpInsert(s: Predef.String, cpOffset: Int, ins: Predef.String): Predef.String = {
    val i = s.offsetByCodePoints(0, cpOffset)
    s.substring(0, i) + ins + s.substring(i)
  }

  /** the symbols with kind, owner path, name, name offset, span, and uncertainty, the offsets mapped by `f` */
  def decls(idx: PyIndex, syms: Seq[PySymbol], f: Long => Long): Vector[(Predef.String, Predef.String, Predef.String, Long, Long, Long, Boolean)] =
    syms.toVector.map { s =>
      (s.kind.toString, if (s.owner >= 0) idx.pathOf(s.owner).value else "-", s.name.value, f(s.nameSpan.offset.toLong),
        f(s.span.offset.toLong), f(s.span.offset.toLong + s.span.length.toLong), s.uncertain.value)
    }

  val tests = Tests {

    * - {
      // criterion 1: seeded fuzz, at least 1,000 mutations; every mutation parses and lexes losslessly
      val rnd = new scala.util.Random(20261225L)
      val inserts = Vector("(", ")", "[", "]", "{", "}", "'", "\"", "'''", "\"\"\"", "f'{", "f\"{x!r:{", "rb'", "#", "\\\n",
        "\t", "    ", "\n", "\r", ":", "def ", "class ", "@", "lambda ", "match x:\n", "case ", "\u0000", "\uFEFF", "é",
        "$", "`", "?", "!", "...", "->", ":=", "**", "async ", "type X = ", "if x:\n", "else:\n", "\f")
      var n = 0
      var crashes = Vector[Predef.String]()
      var lossy = 0
      val t0 = System.nanoTime
      for (text <- sample; _ <- 0 until 20) {
        val len = text.codePointCount(0, text.length)
        val m: Predef.String = rnd.nextInt(3) match {
          case 0 => text.substring(0, text.offsetByCodePoints(0, rnd.nextInt(len + 1)))
          case 1 if len > 0 =>
            val i = text.offsetByCodePoints(0, rnd.nextInt(len))
            text.substring(0, i) + text.substring(text.offsetByCodePoints(i, 1))
          case _ => cpInsert(text, rnd.nextInt(len + 1), inserts(rnd.nextInt(inserts.size)))
        }
        n += 1
        try {
          parse(m)
          if (lossless(m).nonEmpty) lossy += 1
        } catch {
          case scala.util.control.NonFatal(e) => crashes :+= s"$e"
          case e: StackOverflowError => crashes :+= s"$e"
        }
      }
      println(s"[pyrecovery] fuzz: mutations=$n over ${sample.size} files, crashes=${crashes.size}, lossy=$lossy, ${(System.nanoTime - t0) / 1000000} ms")
      for (c <- crashes.take(10)) println(s"[pyrecovery] CRASH $c")
      assert(sample.size >= 20 && n >= 1000 && crashes.isEmpty && lossy == 0)
    }

    * - {
      // criterion 3, inside the envelope: in each sample file, (a) a function's header `:` deleted: reported, the
      // function kept as an error with its body's declarations uncertain, and everything outside it exact; (b) a
      // character no token starts with inserted in a header: reported, every declaration as before, shifted
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        // (functions and methods; the generated nodes define theirs in classes)
        val fns = idx.symbols.elements.toVector.filter(s => s.kind == PySymbolKind.Function)
        if (fns.size >= 3) {
          checked += 1
          val victim = fns(fns.size / 2)
          val vFrom = victim.span.offset.toLong
          val vUntil = vFrom + victim.span.length.toLong
          val colon = victim.headerSpan.offset.toLong + victim.headerSpan.length.toLong - 1
          val i = text.offsetByCodePoints(0, colon.toInt)
          val mutated = text.substring(0, i) + " " + text.substring(text.offsetByCodePoints(i, 1))
          val (idx2, rep2) = parse(mutated)
          if (!rep2.hasError.value) failures += "missing ':': no diagnostic"
          def out(x: PyIndex): Seq[PySymbol] = x.symbols.elements.filter(s =>
            s.span.offset.toLong + s.span.length.toLong <= vFrom || s.span.offset.toLong >= vUntil)
          // (the victim's own parameters are inside its span; the error symbol replaces it)
          if (decls(idx, out(idx), p => p) != decls(idx2, out(idx2).filter(_.kind != PySymbolKind.Error), p => p))
            failures += "missing ':': declarations outside the damage changed"
          // (the enclosing declarations too, Codex p7a #6: what contains the victim keeps its span, and gains no member
          // from the damaged block)
          def around(x: PyIndex): Seq[PySymbol] = x.symbols.elements.filter(s =>
            s.span.offset.toLong < vFrom && s.span.offset.toLong + s.span.length.toLong >= vUntil)
          if (decls(idx, around(idx), p => p) != decls(idx2, around(idx2), p => p))
            failures += "missing ':': an enclosing declaration changed"
          if (idx2.symbols.elements.exists(s => s.span.offset.toLong > colon && s.span.offset.toLong < vUntil &&
            s.kind != PySymbolKind.Error && s.owner == victim.owner))
            failures += "missing ':': a declaration of the damaged block became the enclosing one's"
          if (idx2.symbols.elements.exists(s => s.span.offset.toLong > colon && s.span.offset.toLong < vUntil && !s.uncertain.value &&
            s.kind != PySymbolKind.Error)) failures += "missing ':': a declaration in the damaged block is exact"
          if (!idx2.symbols.elements.exists(s => s.kind == PySymbolKind.Error && s.span.offset.toLong == vFrom))
            failures += "missing ':': no error symbol at the damaged header"
          // (b) a `$` just before the victim's header `:` (a lexical error inside one logical line; at the start of the
          // line it would shift the line's indentation)
          val at = colon.toInt
          val m2 = cpInsert(text, at, "$")
          val (idx3, rep3) = parse(m2)
          if (!rep3.hasError.value) failures += "'$': no diagnostic"
          if (decls(idx, idx.symbols.elements, p => if (p >= at) p + 1 else p) != decls(idx3, idx3.symbols.elements, p => p))
            failures += "'$': declarations changed"
        }
      }
      println(s"[pyrecovery] inside envelope: files=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[pyrecovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }

    * - {
      // criterion 3, outside the envelope: an unclosed `(` or an unterminated triple-quoted string before a function:
      // the parser ends, the tokens stay lossless, the damage is reported, the declarations before it are intact, and
      // none after it is indexed (what the damage swallows is opaque or string content)
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        // (functions and methods; the generated nodes define theirs in classes)
        val fns = idx.symbols.elements.toVector.filter(s => s.kind == PySymbolKind.Function)
        if (fns.size >= 3) {
          checked += 1
          val victim = fns(fns.size / 2)
          val at = victim.span.offset.toInt
          for ((label, ins) <- Vector(("unclosed '('", "x = (\n"), ("unterminated '\"\"\"'", "x = \"\"\"\n"))) {
            val m = cpInsert(text, at, ins)
            val (idx2, rep2) = parse(m)
            if (!rep2.hasError.value) failures += s"$label: no diagnostic"
            if (lossless(m).nonEmpty) failures += s"$label: not lossless"
            val before = idx.symbols.elements.filter(s => s.span.offset.toLong + s.span.length.toLong <= at)
            val before2 = idx2.symbols.elements.filter(s => s.span.offset.toLong + s.span.length.toLong <= at)
            if (decls(idx, before, p => p) != decls(idx2, before2, p => p)) failures += s"$label: declarations before the damage changed"
            val after = idx2.symbols.elements.filter(s => s.nameSpan.offset.toLong > at + ins.length)
            if (after.nonEmpty) failures += s"$label: ${after.size} declaration(s) indexed after the damage, e.g. ${after.head.name}"
            // (what the damage overlaps is uncertain, Codex p7a #5: the inserted statement's `x`, and what encloses it)
            if (idx2.symbols.elements.exists(s => s.span.offset.toLong <= at && s.span.offset.toLong + s.span.length.toLong > at + 1 &&
              !s.uncertain.value)) failures += s"$label: a declaration the damage overlaps is exact"
          }
        }
      }
      println(s"[pyrecovery] outside envelope: files=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[pyrecovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }

    * - {
      // criterion 6: the round trip of tokens and trivia reproduces the input, with Unicode, NUL, a BOM, CRLF and CR
      // line ends, tabs, form feeds, continuations, and an unterminated string at the end
      for (src <- Seq("\uFEFFdef café(x):\r\n\treturn 'é中😀'\r\n", "x = 1\ry = 2\r", "\u0000\u0000", "", "#!/x\n\fdef f():\n\f  pass",
        "a = \\\n  1\n", "s = '''open", "f(\n", "if x:\n\tif y:\n\t\tz\n")) {
        assert(lossless(src).isEmpty, s"${lossless(src)} in ${src.take(30)}")
        val toks = PythonLexer.lex(SourceText.create(None(), String(src)), ParserLimits.default, Reporter.create)
        val rebuilt = (toks.tokens.elements.map(_.span) ++ toks.trivia.elements.map(_.span)).filter(_.length > Z(0))
          .sortBy(_.offset.toLong).map(sp => toks.source.text(sp).value).mkString
        assert(rebuilt == src, rebuilt)
        parse(src)
      }
    }

    * - {
      // the nesting limit: blocks, targets, and f-strings nested deeper than `maxNesting` are reported, never a stack
      // overflow
      val deep = (0 until 400).map(k => " " * k + "if x:\n").mkString + " " * 400 + "pass\n"
      val (_, r) = parse(deep)
      assert(r.hasError.value && r.errors.elements.exists(_.text.value.contains("nested deeper")), r.messages)
      val deepF = "v = " + ("f'{" * 300) + "x" + ("}'" * 300) + "\n"
      assert(parse(deepF)._2.errors.elements.exists(_.text.value.contains("nested deeper")))
      val deepT = ("(" * 300) + "a" + (")" * 300) + " = 1\n"
      assert(parse(deepT)._2.errors.elements.exists(_.text.value.contains("nested deeper")))
      // (Codex p7a #1: the other block paths: unexpected indents, and damaged headers, each line one level deeper)
      val indents = (0 until 400).map(k => " " * k + "x = 1\n").mkString
      assert(parse(indents)._2.errors.elements.exists(_.text.value.contains("nested deeper")))
      val damaged = (0 until 400).map(k => " " * k + "if x\n").mkString + " " * 400 + "pass\n"
      assert(parse(damaged)._2.errors.elements.exists(_.text.value.contains("nested deeper")))
    }

    * - {
      // criterion 9, scaling: the largest sample file repeated 1 to 16 times, and adversarial shapes (many lambdas,
      // long lines, deep brackets), each x8 input within a linear bound after warm-up
      def time(src: Predef.String): Long = {
        val s = SourceText.create(None(), String(src))
        val t0 = System.nanoTime
        PythonSyntax.parse(s, Reporter.create)
        System.nanoTime - t0
      }
      val big = sample.maxBy(_.length)
      val shapes = Vector(
        ("file", (k: Int) => (big + "\n") * k),
        ("lambdas", (k: Int) => "x = [" + (0 until 2000 * k).map(i => s"lambda a$i, b=1: a$i").mkString(", ") + "]\n"),
        ("long line", (k: Int) => "x = " + (0 until 5000 * k).map(i => s"a$i").mkString(" + ") + "\n"),
        ("calls", (k: Int) => (0 until 3000 * k).map(i => s"f$i(a, b=(1, [2, {3: 4}]), *c, **d)").mkString("\n") + "\n"))
      for ((label, gen) <- shapes) {
        for (_ <- 0 until 3) { time(gen(1)); time(gen(8)) }
        val small = (0 until 3).map(_ => time(gen(1))).min
        val large = (0 until 3).map(_ => time(gen(8))).min
        val ratio = large.toDouble / small.toDouble
        println(f"[pyrecovery] scaling $label: x8 input, x$ratio%.1f time")
        assert(ratio < 20.0, (label, ratio))
      }
    }
  }
}
