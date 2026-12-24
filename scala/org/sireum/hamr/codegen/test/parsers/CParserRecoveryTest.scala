package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 4 step 7 (`RobustParsers-phase4-plan.md`): criteria 1 (no crash under a seeded fuzz test of at least 1,000
  * mutations), 3 (recovery inside and outside the envelope, `CSyntax`'s Scaladoc), and 6 (round trip, with Unicode, NUL,
  * a BOM, CRLF, and splices) for C, `RobustParsers-requirements.md` §10, §4. */
class CParserRecoveryTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def parse(text: Predef.String): (CIndex, Reporter) = {
    val reporter = Reporter.create
    (CSyntax.parse(SourceText.create(None(), String(text)), reporter), reporter)
  }

  def parseErrors(r: Reporter): Int = r.errors.elements.count(m => m.kind.value == "CParser" || m.kind.value == "CLexer")

  /** a deterministic sample of corpus C files with several function definitions and no errors */
  lazy val sample: Vector[Predef.String] = {
    val r = scala.collection.mutable.ArrayBuffer[java.io.File]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!Set("target", ".git", "out").contains(e.getName) && !java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".c")) r += e
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value))
    val files = r.toVector
    val step = scala.math.max(1, files.size / 400)
    files.indices.filter(_ % step == 0).map(i => new Predef.String(java.nio.file.Files.readAllBytes(files(i).toPath), "UTF-8"))
      .filter { text =>
        val (idx, rep) = parse(text)
        !rep.hasError.value && idx.symbols.elements.count(_.isFunctionDefinition.value) >= 3
      }.take(60).toVector
  }

  def Set[T](xs: T*): scala.collection.immutable.Set[T] = scala.collection.immutable.Set(xs: _*)

  def lossless(text: Predef.String): Predef.String = {
    val toks = CLexer.lex(SourceText.create(None(), String(text)), Reporter.create)
    ParserCorpus.lossless(
      toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
      toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
  }

  /** code-point offsets, as spans use */
  def cpLen(s: Predef.String): Long = s.codePointCount(0, s.length).toLong

  def cpInsert(s: Predef.String, cpOffset: Int, ins: Predef.String): Predef.String = {
    val i = s.offsetByCodePoints(0, cpOffset)
    s.substring(0, i) + ins + s.substring(i)
  }

  /** the symbols with kind, name, name offset, extent, whole span, and uncertainty, the offsets mapped by `f` */
  def decls(syms: Seq[CSymbol], f: Long => Long): Vector[(Predef.String, Predef.String, Long, Long, Long, Long, Long, Boolean)] =
    syms.toVector.map { s =>
      (s.kind.toString, s.name.value, f(s.nameSpan.offset.toLong), f(s.declSpan.offset.toLong),
        f(s.declSpan.offset.toLong + s.declSpan.length.toLong), f(s.span.offset.toLong),
        f(s.span.offset.toLong + s.span.length.toLong), s.uncertain.value)
    }

  /** the symbols outside `[from, until)` (by their whole span) */
  def outside(idx: CIndex, from: Long, until: Long): Seq[CSymbol] =
    idx.symbols.elements.filter(s => s.span.offset.toLong + s.span.length.toLong <= from || s.span.offset.toLong >= until)

  val tests = Tests {

    * - {
      // criterion 1: seeded fuzz, at least 1,000 mutations; every mutation parses and lexes losslessly
      val rnd = new scala.util.Random(20261219L)
      val inserts = Vector("{", "}", "(", ")", "[", "]", "/*", "*/", "//", "\"", "'", "#if A\n", "#else\n", "#endif\n",
        "\n#define X(", "\\\n", ";", ",", "@@", "\u0000", "﻿", "é", "\\u00e9", "\\U00110000", "??=", "%:", "<%", "struct ",
        "typedef ", "int (*", "sizeof sizeof ", "__attribute__((", "asm(", "case 1 ... ", "&&", "({", "L'", "u8\"", "0x1p")
      var n = 0
      var crashes = Vector[Predef.String]()
      var lossy = 0
      val t0 = System.nanoTime
      for (text <- sample; _ <- 0 until 20) {
        val len = text.codePointCount(0, text.length)
        val m: Predef.String = rnd.nextInt(3) match {
          case 0 => text.substring(0, text.offsetByCodePoints(0, rnd.nextInt(len + 1)))
          case 1 if len > 0 =>
            val at = rnd.nextInt(len)
            val i = text.offsetByCodePoints(0, at)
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
      println(s"[crecovery] fuzz: mutations=$n over ${sample.size} files, crashes=${crashes.size}, lossy=$lossy, ${(System.nanoTime - t0) / 1000000} ms")
      for (c <- crashes.take(10)) println(s"[crecovery] CRASH $c")
      assert(sample.size >= 20 && n >= 1000 && crashes.isEmpty && lossy == 0)
    }

    * - {
      // criterion 3, inside the envelope: lexically closed damage inside one function's body (garbage, a stray closer,
      // an unclosed opener the body bounds, excessive nesting) and an equal-length edit. Every symbol outside that
      // function is kept exactly, with its spans shifted by the edit and not uncertain; the damage is reported, and
      // the regions it leaves are inside that function.
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val fns = idx.symbols.elements.toVector.filter(s => s.isFunctionDefinition.value && s.scope == Z(0))
        if (fns.size >= 3) {
          val victim = fns(fns.size / 2)
          val vFrom = victim.span.offset.toLong
          val vUntil = vFrom + victim.span.length.toLong
          val at = victim.bodySpanOpt.get.offset.toLong + 1
          val deep = "(" * 2000 + "x" + ")" * 2000 + ";"
          val before = outside(idx, vFrom, vUntil)
          for ((label, ins) <- Vector(("garbage", " @ @ ; "), ("stray ')'", " ) "), ("unclosed '('", " g( "),
            ("deep nesting", deep))) {
            val mutated = cpInsert(text, at.toInt, ins)
            val (idx2, rep2) = parse(mutated)
            checked += 1
            if (parseErrors(rep2) == 0) failures += s"$label: no diagnostic"
            val shift = cpLen(ins)
            val exp = decls(before, p => if (p >= at) p + shift else p)
            val got = decls(outside(idx2, vFrom, vUntil + shift), p => p)
            if (exp != got) failures += s"$label: symbols outside changed: ${exp.diff(got).take(2)} vs ${got.diff(exp).take(2)}"
            val damage = idx2.regions.elements.filter(r => r.kind == RegionKind.Recovered ||
              r.reason.value.startsWith("nesting limit"))
            val out = damage.filter(r => r.span.offset.toLong < vFrom || r.span.offset.toLong + r.span.length.toLong > vUntil + shift)
            if (out.nonEmpty) failures += s"$label: damage region outside the function: ${out.head}"
          }
          // equal-length edit: one body character becomes '@' (offsets unchanged)
          val body = victim.bodySpanOpt.get
          val cps = text.codePoints.toArray
          (body.offset.toInt + 1 until (body.offset + body.length).toInt - 1).find(i => cps(i) == ' ') match {
            case scala.Some(p) =>
              val i = text.offsetByCodePoints(0, p)
              val eq = text.substring(0, i) + "@" + text.substring(i + 1)
              val (idx3, rep3) = parse(eq)
              checked += 1
              if (parseErrors(rep3) == 0) failures += "equal-length edit: no diagnostic"
              if (decls(outside(idx3, vFrom, vUntil), p => p) != decls(before, p => p)) failures += "equal-length edit changed symbols outside"
            case _ =>
          }
        }
      }
      println(s"[crecovery] inside envelope: cases=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[crecovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }

    * - {
      // criterion 3, inside the envelope, conditional: damage in one branch of a group leaves the other branch and the
      // rest of the file as they were
      val src =
        """int before;
          |#ifdef A
          |int a1; int a2;
          |#else
          |int b1; int b2;
          |#endif
          |int after;
          |""".stripMargin
      // (Codex p4b 9: a token-level syntax error the parser itself must recover from; `@` would be lexer trivia)
      val damaged = src.replace("int a1;", "int a1 = ;")
      val (idx, _) = parse(src)
      val (idx2, rep2) = parse(damaged)
      assert(rep2.errors.elements.exists(m => m.kind.value == "CParser"), rep2.messages)
      assert(!rep2.errors.elements.exists(m => m.kind.value == "CLexer"), rep2.messages)
      val shift = 3L
      val at = src.indexOf("int a1;") + 6L
      // the damaged declaration is recovered and marked uncertain, at its own name
      val a1 = idx2.symbols.elements.filter(_.name.value == "a1")
      assert(a1.size == 1 && a1.head.uncertain.value && a1.head.nameSpan.offset.toLong == src.indexOf("a1").toLong, a1)
      // both branches are still read on their own (no fallback), and everything else is exact and certain
      assert(!idx2.regions.elements.exists(_.reason.value.startsWith("conditional branch")), idx2.regions)
      val keep = idx.symbols.elements.filter(_.name.value != "a1")
      val got = idx2.symbols.elements.filter(x => x.name.value != "a1")
      assert(decls(keep, p => if (p >= at) p + shift else p) == decls(got, p => p), (decls(keep, p => p), decls(got, p => p)))
      assert(got.forall(x => !x.uncertain.value), got)
    }

    * - {
      // criterion 3, outside the envelope: an unterminated block comment and a deleted `}`: the parser ends, the tokens
      // stay lossless, the damage is reported, the symbols before it are intact, and none after it is exact
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        // (the victim is in unconditional code: a `}` deleted inside a conditional branch unbalances only that branch,
        // which the parser reads with the source around it and reports as a region, its damage ending at the group's
        // `#endif` (§6.2; the conditional case is the test above). A ROS 2 `hamr_codec.c` first put a branch's function
        // in the middle of a sampled file)
        val fns = idx.symbols.elements.toVector.filter(s => s.isFunctionDefinition.value && s.scope == Z(0) && s.cond.isNone.value)
        if (fns.size >= 3) {
          checked += 1
          val victim = fns(fns.size / 2)
          val at = (victim.bodySpanOpt.get.offset + 1).toLong
          val vFrom = victim.span.offset.toLong
          val beforeDamage = decls(idx.symbols.elements.filter(s => s.span.offset.toLong + s.span.length.toLong <= vFrom), p => p)
          for ((label, mutated) <- Vector(
            // (a later `*/` would close it: C comments do not nest; those become `* /`, so it runs to the end)
            ("unterminated comment", {
              val i = text.offsetByCodePoints(0, at.toInt)
              text.substring(0, i) + "/*" + text.substring(i).replace("*/", "* /")
            }),
            ("missing '}'", {
              val close = (victim.bodySpanOpt.get.offset + victim.bodySpanOpt.get.length - 1).toInt
              val i = text.offsetByCodePoints(0, close)
              text.substring(0, i) + " " + text.substring(text.offsetByCodePoints(i, 1))
            }))) {
            val (idx2, rep2) = parse(mutated)
            if (parseErrors(rep2) == 0) failures += s"$label: no diagnostic"
            if (lossless(mutated).nonEmpty) failures += s"$label: not lossless"
            val kept = decls(idx2.symbols.elements.filter(s => s.span.offset.toLong + s.span.length.toLong <= vFrom), p => p)
            if (kept != beforeDamage) failures += s"$label: symbols before the damage changed"
            val exactAfter = idx2.symbols.elements.filter(s => s.span.offset.toLong > at && !s.uncertain.value)
            if (exactAfter.nonEmpty) failures += s"$label: ${exactAfter.size} later symbol(s) reported as exact, e.g. ${exactAfter.head.name}"
            if (!idx2.symbols.elements.exists(s => s.name == victim.name && s.uncertain.value))
              failures += s"$label: the damaged function is not uncertain"
          }
        }
      }
      println(s"[crecovery] outside envelope: files=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[crecovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }

    * - {
      // criterion 6: the round trip of tokens and trivia reproduces the input, with Unicode, NUL, a BOM, CRLF line
      // endings, splices inside tokens and comments, and EOF trivia; UTF-8 bytes re-encode exactly
      for (src <- Seq(
        "﻿int café = 1; /* é中😀 */\r\nchar c = '\u0000';\u0000\r\n",
        "int fo\\\no = 1; // a \\\n continued comment\n#define M(x) \\\n  (x)\nint z;   \n\n",
        "/* unterminated", "\"unterminated\n", "", "\u0000\u0000", "#if A\nint", "int x = 0x1p-3f + 'a' + L\"w\" + u8\"é\";")) {
        assert(lossless(src).isEmpty, s"${lossless(src)} in ${src.take(30)}")
        val toks = CLexer.lex(SourceText.create(None(), String(src)), Reporter.create)
        val rebuilt = (toks.tokens.elements.map(_.span) ++ toks.trivia.elements.map(_.span)).sortBy(_.offset.toLong)
          .map(sp => toks.source.text(sp).value).mkString
        assert(rebuilt == src, rebuilt)
        assert(new Predef.String(rebuilt.getBytes("UTF-8"), "UTF-8").getBytes("UTF-8").sameElements(src.getBytes("UTF-8")))
        parse(src)
      }
    }

    * - {
      // criterion 3, grids: each token of a file with every kind of item is deleted, or replaced by `@`. The result
      // is lossless and parses; the top-level items outside the edited one (and the one after it when the edit can join
      // them, and the users of a typedef the edit lost) are kept exactly (spans shifted), with no item added, unless a
      // brace was edited (outside the envelope)
      val src =
        """#include <stdint.h>
          |typedef struct point { int x, y; } point_t;
          |static volatile uint32_t counter = 0;
          |enum color { RED, GREEN = 2, BLUE };
          |extern int g(int n, char *s);
          |int (*handler)(int code, void *arg);
          |#ifdef BIG
          |typedef long word;
          |#else
          |typedef int word;
          |#endif
          |word w = sizeof(word);
          |static inline point_t *mk(point_t *p, int n) { return p + n; }
          |int h(int a) {
          |  int t = ({ int q = a; q * 2; });
          |  for (int i = 0; i < a; i++) { t += i; }
          |  switch (t) { case 1 ... 3: return 1; default: break; }
          |  return t;
          |}
          |union u { int i; float f; } uu = { .f = 1.0f };
          |int last;
          |""".stripMargin
      val toks = CLexer.lex(SourceText.create(None(), String(src)), Reporter.create).tokens.elements.toVector.filter(_.kind != CTokenKind.Eof)
      val (idx, _) = parse(src)
      val items = idx.items.elements.toVector.sortBy(_.span.offset.toLong)
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (t <- toks; repl <- Seq("", "@")) {
        val o = t.span.offset.toInt
        val l = t.span.length.toInt
        val edited = src.substring(0, src.offsetByCodePoints(0, o)) + repl + src.substring(src.offsetByCodePoints(0, o + l))
        val shift = cpLen(repl) - l.toLong
        cases += 1
        val label = s"'${t.text}' at $o ${if (repl == "") "deleted" else "replaced"}"
        try {
          if (lossless(edited).nonEmpty) failures += s"$label: not lossless"
          val (idx2, _) = parse(edited)
          val brace = t.kind == CTokenKind.Punct && (t.text.value == "{" || t.text.value == "}")
          if (!brace) {
            // excused: the edited item (the conditional group, when the edit is in one of its branches); the first item
            // that starts after it only when the edit removes or replaces a token that ends the item at its own level or
            // a closer (a lost `;` joins them, a lost closer reads on); and later items that use, by an identifier token, a
            // typedef name the edit lost (deleting `typedef` changes what that name is). Every other item, expected or
            // not, is compared (Codex p4b 10)
            val g = idx.directives.groups.elements.filter(gr => gr.span.offset.toLong <= o && o < gr.span.offset.toLong + gr.span.length.toLong)
            val k = items.indexWhere(i => i.span.offset.toLong <= o && o < i.span.offset.toLong + i.span.length.toLong)
            val (eFrom, eUntil): (Long, Long) =
              if (g.nonEmpty) (g.map(_.span.offset.toLong).min, g.map(x => x.span.offset.toLong + x.span.length.toLong).max)
              else if (k >= 0) (items(k).span.offset.toLong, items(k).span.offset.toLong + items(k).span.length.toLong)
              else (o.toLong, o.toLong + l)
            val lo = scala.math.min(eFrom, if (k >= 0) items(k).span.offset.toLong else eFrom)
            // (a token that ends the item itself: a `;` at the item's own level; or a closer, whose loss reads on;
            // other punctuation inside the item stays inside it: Codex p4c 9)
            val itemFrom: Long = if (k >= 0) items(k).span.offset.toLong else o.toLong
            val depth: Int = toks.filter(x => x.kind == CTokenKind.Punct && x.span.offset.toLong >= itemFrom && x.span.offset.toLong < o)
              .map(x => if (Set("(", "[", "{").contains(x.text.value)) 1 else if (Set(")", "]", "}").contains(x.text.value)) -1 else 0).sum
            // (an opener's loss leaves a stray closer, which the item's own recovery skips; a closer's loss leaves an
            // opener that reads on: Codex p4d 8)
            val boundary = t.kind == CTokenKind.Punct && (Set(")", "]").contains(t.text.value) ||
              (t.text.value == ";" && depth == 0))
            // (the first item after the edited one; when that is in a conditional group, the whole group: a damaged end
            // can read into a group, `CSyntax`'s envelope)
            val hi: Long = if (!boundary) scala.math.max(eUntil, lo + 1) else items.find(_.span.offset.toLong >= eUntil) match {
              case scala.Some(n) =>
                val outer = idx.directives.groups.elements.filter(gr => gr.parent.isNone.value && gr.span.offset.toLong >= eUntil &&
                  gr.span.offset.toLong <= n.span.offset.toLong && n.span.offset.toLong < gr.span.offset.toLong + gr.span.length.toLong)
                (outer.map(gr => gr.span.offset.toLong + gr.span.length.toLong) :+ (n.span.offset.toLong + n.span.length.toLong)).max
              case _ => Long.MaxValue
            }
            def mapped(p: Long): Long = if (p > o) p + shift else p
            val lost = idx.symbols.elements.filter(x => x.kind == CSymbolKind.Typedef && x.span.offset.toLong >= lo &&
              x.span.offset.toLong < scala.math.max(eUntil, lo + 1) && !idx2.symbols.elements.exists(y => y.kind == CSymbolKind.Typedef &&
                y.name == x.name && y.nameSpan.offset.toLong == mapped(x.nameSpan.offset.toLong))).map(_.name.value).toSet
            def uses(i: CSymbol): Boolean = toks.exists(tk => tk.kind == CTokenKind.Ident && lost.contains(tk.text.value) &&
              i.span.offset <= tk.span.offset && tk.span.offset < i.span.offset + i.span.length)
            def out(from: Long, until: Long, a: Long, b: Long): Boolean = until <= a || from >= b
            val hi2: Long = if (hi == Long.MaxValue) hi else hi + shift
            val orig = items.filter(i => out(i.span.offset.toLong, i.span.offset.toLong + i.span.length.toLong, lo, hi))
            // (an excused item may split in two: whatever lies within its span is excused)
            val excused = orig.filter(uses).map(i => (mapped(i.span.offset.toLong), mapped(i.span.offset.toLong + i.span.length.toLong)))
            val exp = decls(orig.filter(i => !uses(i)), mapped)
            val got = decls(idx2.items.elements.toVector.sortBy(_.span.offset.toLong).filter(i =>
              out(i.span.offset.toLong, i.span.offset.toLong + i.span.length.toLong, lo, hi2) && !excused.exists(e =>
                e._1 <= i.span.offset.toLong && i.span.offset.toLong + i.span.length.toLong <= e._2)), p => p)
            if (exp != got) failures += s"$label: items outside changed: ${exp.diff(got).take(1)} vs ${got.diff(exp).take(1)}"
          }
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"$label: CRASH $e"
          case e: StackOverflowError => failures += s"$label: CRASH $e"
        }
      }
      println(s"[crecovery] grids: cases=$cases failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[crecovery] FAIL $f")
      assert(cases > 200 && failures.isEmpty)
    }
  }
}
