package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.aadl._
import org.sireum.hamr.codegen.common.parsers.gumbo._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 5 step 5 (`RobustParsers-phase5-plan.md`): criteria 1 (no crash under a seeded fuzz test of at least 1,000
  * mutations), 3 (recovery inside and outside the envelope, `AadlSyntax`'s and `GumboSyntax`'s Scaladoc; token grids),
  * 6 (round trip, with Unicode, NUL, a BOM, and CRLF, of the AADL tokens and of every GUMBO annex body), and the nesting
  * limits (criterion 9: linear time on deep nesting and long sections) for AADL and GUMBO,
  * `RobustParsers-requirements.md` §10, §4. */
class AadlParserRecoveryTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def parse(text: Predef.String): (AadlIndex, Reporter) = {
    val reporter = Reporter.create
    (AadlSyntax.parse(SourceText.create(None(), String(text)), reporter), reporter)
  }

  val kinds: scala.collection.immutable.Set[Predef.String] =
    scala.collection.immutable.Set(AadlLexer.kind.value, AadlSyntax.kind.value, GumboLexer.kind.value, GumboSyntax.kind.value)

  def parseErrors(r: Reporter): Int = r.errors.elements.count(m => kinds.contains(m.kind.value))

  /** the corpus's `.aadl` files, sorted by path */
  lazy val corpus: Vector[(Predef.String, Predef.String)] = {
    val r = scala.collection.mutable.ArrayBuffer[java.io.File]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!scala.collection.immutable.Set("target", ".git", "out").contains(e.getName) && !java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".aadl")) r += e
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value))
    r.toVector.map(f => (f.getPath, new Predef.String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8")))
  }

  /** member item kinds whose syntax the parser checks (a property association's value is opaque: damage inside it is
    * not seen) */
  val checked: scala.collection.immutable.Set[AadlSymbolKind.Type] = scala.collection.immutable.Set(AadlSymbolKind.Feature,
    AadlSymbolKind.Subcomponent, AadlSymbolKind.Connection, AadlSymbolKind.FlowSpec, AadlSymbolKind.FlowImpl,
    AadlSymbolKind.EndToEndFlow, AadlSymbolKind.Mode, AadlSymbolKind.ModeTransition, AadlSymbolKind.Prototype)

  /** a deterministic sample of corpus files with no errors and at least three checked member items */
  lazy val sample: Vector[Predef.String] = {
    val step = scala.math.max(1, corpus.size / 200)
    corpus.indices.filter(_ % step == 0).map(i => corpus(i)._2).filter { text =>
      val (idx, rep) = parse(text)
      !rep.hasError.value && idx.symbols.elements.count(s => checked.contains(s.kind)) >= 3
    }.take(60).toVector
  }

  /** the AADL tokens and trivia, and each GUMBO annex body's tokens and trivia, tile their source: "" or an error */
  def lossless(text: Predef.String): Predef.String = {
    val st = SourceText.create(None(), String(text))
    val toks = AadlLexer.lex(st, Reporter.create)
    val r = ParserCorpus.lossless(
      toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
      toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
    if (r.nonEmpty) return r
    val idx = AadlSyntax.parse(st, Reporter.create)
    for (a <- idx.symbols.elements if a.isAnnex.value && a.valueSpanOpt.nonEmpty) {
      val r2 = gumboTiles(st, a.valueSpanOpt.get)
      if (r2.nonEmpty) return r2
    }
    ""
  }

  /** the GUMBO tokens and trivia of `body` in `st` tile it: "" or an error */
  def gumboTiles(st: SourceText, body: Span): Predef.String = {
    val g = GumboLexer.lex(source = st, body = body, dialect = GumboDialect.Aadl, reporter = Reporter.create)
    val spans = (g.tokens.elements.map(_.span) ++ g.trivia.elements.map(_.span)).filter(_.length > 0).sortBy(_.offset.toLong)
    var pos = body.offset.toLong
    for (sp <- spans) {
      if (sp.offset.toLong != pos) return s"GUMBO body at ${body.offset}: ${sp.offset} expected $pos"
      pos = sp.offset.toLong + sp.length.toLong
    }
    if (pos != body.offset.toLong + body.length.toLong) return s"GUMBO body at ${body.offset}: covered to $pos"
    ""
  }

  /** code-point offsets, as spans use */
  def cpLen(s: Predef.String): Long = s.codePointCount(0, s.length).toLong

  def cpInsert(s: Predef.String, cpOffset: Int, ins: Predef.String): Predef.String = {
    val i = s.offsetByCodePoints(0, cpOffset)
    s.substring(0, i) + ins + s.substring(i)
  }

  def cpReplace(s: Predef.String, cpOffset: Int, cpLength: Int, by: Predef.String): Predef.String =
    s.substring(0, s.offsetByCodePoints(0, cpOffset)) + by + s.substring(s.offsetByCodePoints(0, cpOffset + cpLength))

  def end(sp: Span): Long = sp.offset.toLong + sp.length.toLong

  type Decl = (Predef.String, Predef.String, Predef.String, Long, Long, Long, Long, Long, Predef.String, Boolean)

  /** the symbols (Error ones left out) with kind, name, owner's name, name offset, header and whole span, value span
    * start, section, and uncertainty, the offsets mapped by `f` */
  def decls(idx: AadlIndex, syms: Seq[AadlSymbol], f: Long => Long): Vector[Decl] = {
    val byId = idx.symbols.elements.map(s => (s.id.toLong, s.name.value)).toMap
    syms.toVector.filter(_.kind != AadlSymbolKind.Error).map { s =>
      (s.kind.toString, s.name.value, byId.getOrElse(s.owner.toLong, ""), f(s.nameSpan.offset.toLong),
        f(s.headerSpan.offset.toLong), f(end(s.headerSpan)), f(s.span.offset.toLong), f(end(s.span)),
        s.section.value, s.uncertain.value)
    }
  }

  /** the GUMBO clauses of every annex: (annex owner's name, kind, name, offset, end, uncertain), offsets mapped by `f` */
  def clauses(idx: AadlIndex, f: Long => Long): Vector[(Predef.String, Predef.String, Predef.String, Long, Long, Boolean)] = {
    val byId = idx.symbols.elements.map(s => (s.id.toLong, s)).toMap
    idx.gumbo.elements.toVector.flatMap { case (aid, g) =>
      val owner = byId.get(aid.toLong).flatMap(a => byId.get(a.owner.toLong)).map(_.name.value).getOrElse("")
      g.clauses.elements.toVector.filter(_.kind != GumboClauseKind.Error).map(c =>
        (owner, c.kind.toString, c.name.value, f(c.span.offset.toLong), f(end(c.span)), c.uncertain.value))
    }
  }

  val tests = Tests {

    * - {
      // criterion 1: seeded fuzz, at least 1,000 mutations; every mutation parses, and lexes losslessly (the GUMBO
      // annex bodies too)
      val rnd = new scala.util.Random(20261220L)
      val inserts = Vector("{", "}", "(", ")", "[", "]", ";", ":", "::", ",", ".", "=>", "+=>", "->", "<->", "--", "\"",
        "'", "{**", "**}", "end ", "end X;", "package ", "public\n", "private\n", "features\n", "properties\n",
        "subcomponents\n", "annex GUMBO {** ", "annex X {** ", " inv I: (", " guarantee g: [", "compute\n", "16#",
        "#", "in modes (", "applies to ", "refined to ", "extends ", "inverse of ", "\u0000", "﻿", "é", "😀",
        "/*", "//*", "@", "!", ":=", "**")
      var n = 0
      var crashes = Vector[Predef.String]()
      var lossy = Vector[Predef.String]()
      val t0 = System.nanoTime
      for (text <- sample; _ <- 0 until 20) {
        val len = text.codePointCount(0, text.length)
        val m: Predef.String = rnd.nextInt(3) match {
          case 0 => text.substring(0, text.offsetByCodePoints(0, rnd.nextInt(len + 1)))
          case 1 if len > 0 => cpReplace(text, rnd.nextInt(len), 1, "")
          case _ => cpInsert(text, rnd.nextInt(len + 1), inserts(rnd.nextInt(inserts.size)))
        }
        n += 1
        try {
          parse(m)
          val l = lossless(m)
          if (l.nonEmpty) lossy :+= l
        } catch {
          case scala.util.control.NonFatal(e) => crashes :+= s"$e ${e.getStackTrace.take(4).mkString(" ")}"
          case e: StackOverflowError => crashes :+= s"$e"
        }
      }
      println(s"[aadlrecovery] fuzz: mutations=$n over ${sample.size} files, crashes=${crashes.size}, lossy=${lossy.size}, ${(System.nanoTime - t0) / 1000000} ms")
      for (c <- crashes.take(10)) println(s"[aadlrecovery] CRASH $c")
      for (c <- lossy.take(10)) println(s"[aadlrecovery] LOSSY $c")
      assert(sample.size >= 20 && n >= 1000 && crashes.isEmpty && lossy.isEmpty)
    }

    * - {
      // criterion 3, inside the envelope: token-level damage just after the `:` of one member item (garbage, a stray
      // closer, an extra `]`, an unclosed `(` the item's `;` bounds, excessive nesting), and an equal-length edit (its
      // `:` becomes `!`). The damage is reported; every other declaration and GUMBO clause is kept exactly (spans
      // shifted by the edit, the enclosing ones' ends included) and not uncertain; recovered regions lie in the item.
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val items = idx.symbols.elements.toVector.filter(s => checked.contains(s.kind))
        val victim = items(items.size / 2)
        val vFrom = victim.span.offset.toLong
        val vUntil = end(victim.span)
        val colon = idx.tokens.tokens.elements.find(t => t.isPunct(String(":")).value && t.span.offset.toLong >= end(victim.nameSpan) &&
          t.span.offset.toLong < vUntil)
        if (colon.nonEmpty) {
          val at = end(colon.get.span)
          val others = idx.symbols.elements.filter(s => !(vFrom <= s.span.offset.toLong && end(s.span) <= vUntil))
          val deep = " " + "(" * 3000 + "x" + ")" * 3000 + " "
          val edits: Vector[(Predef.String, Predef.String, Long)] = Vector(("garbage", " => => ", at), ("stray ')'", " ) ", at),
            ("extra ']'", " ] ", at), ("unclosed '('", " ( ", at), ("deep nesting", deep, at))
          for ((label, ins, p) <- edits :+ (("equal-length", "!", -1L))) {
            val mutated = if (p >= 0) cpInsert(text, p.toInt, ins) else cpReplace(text, colon.get.span.offset.toInt, 1, "!")
            val shift = if (p >= 0) cpLen(ins) else 0L
            val q = if (p >= 0) p else colon.get.span.offset.toLong
            val (idx2, rep2) = parse(mutated)
            cases += 1
            if (parseErrors(rep2) == 0) failures += s"$label: no diagnostic"
            val lo = lossless(mutated)
            if (lo.nonEmpty) failures += s"$label: not lossless: $lo"
            def mapped(o: Long): Long = if (o >= q && p >= 0) o + shift else o
            val exp = decls(idx, others, mapped)
            val got = decls(idx2, idx2.symbols.elements.filter(s => !(vFrom <= s.span.offset.toLong && end(s.span) <= vUntil + shift)), o => o)
            if (exp != got) failures += s"$label in ${victim.kind} ${victim.name}: declarations changed: ${exp.diff(got).take(2)} vs ${got.diff(exp).take(2)}"
            if (clauses(idx, mapped) != clauses(idx2, o => o)) failures += s"$label: GUMBO clauses changed"
            val out = idx2.regions.elements.filter(r => r.kind == RegionKind.Recovered && (r.span.offset.toLong < vFrom || end(r.span) > vUntil + shift))
            if (out.nonEmpty) failures += s"$label: recovered region outside the item: ${out.head}"
          }
        }
      }
      println(s"[aadlrecovery] inside envelope: cases=$cases failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[aadlrecovery] FAIL $f")
      assert(cases >= 100 && failures.isEmpty)
    }

    * - {
      // criterion 3, inside the envelope: a classifier missing its `end T;` ends where the next classifier starts; it is
      // reported and uncertain, and every other declaration is kept exactly
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val cls = idx.symbols.elements.toVector.filter(_.isClassifier.value)
        if (cls.size >= 3) {
          val victim = cls(cls.size / 2)
          val toks = idx.tokens.tokens.elements.toVector
          // `end T ;` are the last tokens of its span
          val k = toks.lastIndexWhere(t => end(t.span) <= end(victim.span) && t.isWord(String("end")).value)
          val from = toks(k).span.offset.toLong
          val until = end(victim.span)
          val mutated = cpReplace(text, from.toInt, (until - from).toInt, " " * (until - from).toInt)
          val (idx2, rep2) = parse(mutated)
          cases += 1
          if (parseErrors(rep2) == 0) failures += s"${victim.name}: no diagnostic"
          val lo = lossless(mutated)
          if (lo.nonEmpty) failures += s"${victim.name}: not lossless: $lo"
          val v2 = idx2.symbols.elements.filter(s => s.isClassifier.value && s.name == victim.name && s.span.offset == victim.span.offset)
          if (v2.size != 1 || !v2.head.uncertain.value) failures += s"${victim.name}: not uncertain: $v2"
          def keep(s: AadlSymbol): Boolean = !(s.isClassifier.value && s.span.offset == victim.span.offset) && s.kind != AadlSymbolKind.Package
          val exp = decls(idx, idx.symbols.elements.filter(keep), o => o)
          val got = decls(idx2, idx2.symbols.elements.filter(keep), o => o)
          if (exp != got) failures += s"${victim.name}: declarations changed: ${exp.diff(got).take(2)} vs ${got.diff(exp).take(2)}"
        }
      }
      println(s"[aadlrecovery] missing end: cases=$cases failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[aadlrecovery] FAIL $f")
      assert(cases >= 10 && failures.isEmpty)
    }

    * - {
      // criterion 3, outside the envelope: an unterminated string or annex body inserted in one member item runs to the
      // end of the file (later closers removed). The parser ends, the tokens stay lossless, the damage is reported,
      // the declarations wholly before the item are intact, none after it is exact, and its classifier is uncertain.
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val items = idx.symbols.elements.toVector.filter(s => checked.contains(s.kind))
        val victim = items(items.size / 2)
        val vFrom = victim.span.offset.toLong
        val at = end(victim.nameSpan)
        val before = decls(idx, idx.symbols.elements.filter(s => end(s.span) <= vFrom), o => o)
        val i = text.offsetByCodePoints(0, at.toInt)
        for ((label, mutated) <- Vector(
          ("unterminated string", text.substring(0, i) + "\"" + text.substring(i).replace("\"", " ").replace("'", " ")),
          ("unterminated annex", text.substring(0, i) + "{**" + text.substring(i).replace("**}", "* }")))) {
          val (idx2, rep2) = parse(mutated)
          cases += 1
          if (parseErrors(rep2) == 0) failures += s"$label: no diagnostic"
          val l = lossless(mutated)
          if (l.nonEmpty) failures += s"$label: not lossless: $l"
          if (decls(idx2, idx2.symbols.elements.filter(s => end(s.span) <= vFrom), o => o) != before) failures += s"$label: declarations before the damage changed"
          val exact = idx2.symbols.elements.filter(s => s.span.offset.toLong > at && !s.uncertain.value && s.kind != AadlSymbolKind.Error)
          if (exact.nonEmpty) failures += s"$label: ${exact.size} later declaration(s) exact, e.g. ${exact.head.kind} ${exact.head.name}"
          val owner = idx.symbols.elements.find(_.id == victim.owner).get
          if (!idx2.symbols.elements.exists(s => s.kind == owner.kind && s.name == owner.name && s.uncertain.value))
            failures += s"$label: ${owner.name} not uncertain"
        }
      }
      println(s"[aadlrecovery] outside envelope: cases=$cases failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[aadlrecovery] FAIL $f")
      assert(cases >= 40 && failures.isEmpty)
    }

    * - {
      // criterion 6: the round trip of tokens and trivia reproduces the input, with Unicode, NUL, a BOM, CRLF line
      // endings, unterminated strings and annex bodies, and EOF trivia; GUMBO annex bodies tile too; UTF-8 re-encodes
      for (src <- Seq(
        "﻿package Café -- é中😀\r\npublic\r\n  thread T\r\n    annex GUMBO {** invariants inv I \"é\u0000\": T; **};\r\n  end T;\r\nend Café;\r\n",
        "package P public data D properties Source_Text => (\"a.c\", 'b\u0000.c'); Data_Size => 16#FF# bits; end D; end P;   \n\n",
        "package P public thread T annex GUMBO {** invariants inv I: T;", "\"unterminated\n", "", "\u0000\u0000", "--",
        "package P public thread T annex GUMBO {** compute guarantee g \"x\": T; /* c */ // d\n **}; end T; end P;")) {
        assert(lossless(src).isEmpty, s"${lossless(src)} in ${src.take(30)}")
        val toks = AadlLexer.lex(SourceText.create(None(), String(src)), Reporter.create)
        val rebuilt = (toks.tokens.elements.map(_.span) ++ toks.trivia.elements.map(_.span)).sortBy(_.offset.toLong)
          .map(sp => toks.source.text(sp).value).mkString
        assert(rebuilt == src, rebuilt)
        assert(new Predef.String(rebuilt.getBytes("UTF-8"), "UTF-8").getBytes("UTF-8").sameElements(src.getBytes("UTF-8")))
        parse(src)
      }
    }

    * - {
      // criterion 3, grids: each token of a file with every kind of declaration is deleted, or replaced by `!`. The
      // result is lossless and parses; the declarations and GUMBO clauses away from the edit are kept exactly (spans
      // shifted). Excused: the declarations whose span holds the edited token (their spans and uncertainty), and, by
      // the envelope, what the edit can join or reattribute (see `excused`)
      val src =
        """package Pkg
          |public
          |  with Base_Types;
          |  Int renames data Base_Types::Integer;
          |  feature group FG
          |    features
          |      a: in data port Base_Types::Integer;
          |  end FG;
          |  feature group FGI
          |    inverse of FG
          |  end FGI;
          |  thread T
          |    prototypes
          |      pr: feature;
          |    features
          |      p: in event data port Base_Types::Integer {Queue_Size => 2;};
          |      q: out data port Base_Types::Integer;
          |      g: feature group inverse of FG;
          |    flows
          |      fs: flow sink p;
          |      fp: flow path p -> q;
          |    modes
          |      m1: initial mode;
          |      m2: mode;
          |      t1: m1 -[ p ]-> m2 {Prop => 1;};
          |    properties
          |      Period => 10 ms;
          |      Compute_Execution_Time => 1 ms .. 2 ms applies to p;
          |    annex GUMBO {**
          |      state
          |        s: Base_Types::Integer;
          |      invariants
          |        inv I1 "d": s >= 0;
          |      compute
          |        guarantee g1 "desc": T;
          |        compute_cases
          |          case c1 "c": assume T; guarantee s == 0;
          |    **};
          |  end T;
          |  thread implementation T.i
          |    subcomponents
          |      s: data Base_Types::Integer [2][3];
          |    calls
          |      seq: { c: subprogram S; } {Prop => 2;};
          |    connections
          |      k: port s.x -> p;
          |    flows
          |      fp: flow path p -> k -> q;
          |  end T.i;
          |  process Pr
          |  end Pr;
          |  process implementation Pr.i
          |    subcomponents
          |      t: thread T.i in modes (m1);
          |    flows
          |      e2e: end to end flow t.fp -> c -> t.fs;
          |  end Pr.i;
          |private
          |  annex GUMBO {**
          |      functions
          |        def fn(x: Base_Types::Integer): Base_Types::Boolean := x > 0;
          |  **};
          |end Pkg;
          |
          |property set PS is
          |  T1: type aadlinteger 0 .. 10;
          |  P1: aadlinteger applies to (thread);
          |  C1: constant aadlinteger => 3;
          |end PS;
          |""".stripMargin
      val (idx, r0) = parse(src)
      assert(!r0.hasError.value, r0.messages)
      val toks = idx.tokens.tokens.elements.toVector.filter(_.kind != AadlTokenKind.Eof)
      val syms = idx.symbols.elements.toVector
      val sections = scala.collection.immutable.Set("public", "private", "prototypes", "features", "flows", "modes",
        "properties", "subcomponents", "calls", "connections", "requires", "provides")
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (t <- toks; repl <- Seq("", "!")) {
        val o = t.span.offset.toLong
        val l = t.span.length.toLong
        val edited = cpReplace(src, o.toInt, l.toInt, repl)
        val shift = cpLen(repl) - l
        cases += 1
        val label = s"'${t.text}' at $o ${if (repl == "") "deleted" else "replaced"}"
        try {
          val lo = lossless(edited)
          if (lo.nonEmpty) failures += s"$label: not lossless: $lo"
          val (idx2, _) = parse(edited)
          val ex = excused(idx, syms, toks, t, sections)
          // (a position after the token shifts; one inside it maps to the edit)
          def mapped(p: Long): Long = if (p >= o + l) p + shift else if (p > o) o else p
          def keep(s: AadlSymbol): Boolean = !ex.contains(s.id.toLong)
          val exp = decls(idx, syms.filter(keep), mapped)
          // (the edited source's declarations, less those at an excused one's name and those wholly inside an excused
          // member item or at the edit: what the damage there leaves)
          // (an excused container is matched by where it starts, in any kind: an edit can turn `T.i` into a type)
          def container(s: AadlSymbol): Boolean = s.isClassifier.value || s.kind == AadlSymbolKind.Package || s.kind == AadlSymbolKind.PropertySet
          val exNames = syms.filter(s => !keep(s)).map(s => (s.kind.toString, mapped(s.nameSpan.offset.toLong))).toSet
          val exStarts = syms.filter(s => !keep(s) && container(s)).map(s => mapped(s.span.offset.toLong)).toSet
          // (and what lies in an excused member, or from the edit through the last excused member after it in the same
          // container: a lost section keyword or `;` makes what follows read as one damaged item)
          val inner = syms.filter(c => container(c) && c.span.offset.toLong <= o && o < end(c.span)).sortBy(_.span.offset.toLong).lastOption
          val after = inner.toVector.flatMap(c => syms.filter(s => s.owner == c.id && s.span.offset.toLong >= o).sortBy(_.span.offset.toLong)
            .takeWhile(s => !keep(s) && !container(s)))
          val hull: Long = if (after.isEmpty) o + cpLen(repl) else after.map(s => mapped(end(s.span))).max
          val region = syms.filter(s => !keep(s) && !container(s)).map(s => (mapped(s.span.offset.toLong), mapped(end(s.span)))) :+ ((o, hull))
          val gotKept = decls(idx2, idx2.symbols.elements.toVector.filter(s => !exNames.contains((s.kind.toString, s.nameSpan.offset.toLong)) &&
            !(container(s) && exStarts.contains(s.span.offset.toLong)) &&
            !region.exists(rg => rg._1 <= s.span.offset.toLong && end(s.span) <= rg._2)), p => p)
          if (exp != gotKept) failures += s"$label: declarations changed: ${exp.diff(gotKept).take(1)} vs ${gotKept.diff(exp).take(1)}"
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"$label: CRASH $e"
          case e: StackOverflowError => failures += s"$label: CRASH $e"
        }
      }
      println(s"[aadlrecovery] grids: cases=$cases failures=${failures.size}")
      for (f <- failures.take(40)) println(s"[aadlrecovery] FAIL $f")
      assert(cases > 400 && failures.isEmpty)
    }

    * - {
      // criterion 3, GUMBO grids: each token of a subclause with every section and clause kind is deleted, or replaced
      // by `!`. The result parses; the clauses away from the edit are kept exactly (spans shifted). Excused: see
      // `gumboExcused`
      val src =
        """  state
          |    lastCmd: Base_Types::Boolean;
          |  functions
          |    @spec def fn(x: Base_Types::Integer): Base_Types::Boolean := assume x > 0; guarantee res; x > 1;
          |  invariants
          |    inv Inv1 "an invariant -- with dashes": T;
          |  integration
          |    assume A1: x >= 0;
          |    guarantee G1 "out": y >= 0;
          |  initialize
          |    modifies lastCmd;
          |    guarantee initG: lastCmd == F;
          |  compute
          |    modifies lastCmd, other;
          |    assume ca: T;
          |    guarantee cg: fn(x) & (y | z);
          |    compute_cases
          |      case c1 "first": assume a > 0; guarantee b > 0;
          |      case c2: guarantee b == 0;
          |    handle in_p:
          |      guarantee hg: T;
          |    infoflow flow1 "f": from (in_p, lastCmd), to (out_p);
          |  monitor
          |    guarantee mg: T;
          |    alert mg on alarm;
          |  composition sys {
          |    components
          |      a = top.a;
          |      b = top.b;
          |    ports
          |      pa = a.p;
          |    schema { split { sequence { a; b }, sequence { b; a } } }
          |    property P1 "base" { at x: T; }
          |  }
          |""".stripMargin
      def gparse(text: Predef.String): (GumboAnnex, Reporter) = {
        val r = Reporter.create
        val st = SourceText.create(None(), String(text))
        (GumboSyntax.parse(source = st, body = Span(0, st.size), dialect = GumboDialect.Aadl, isLibrary = F, uncertain = F,
          reporter = r), r)
      }
      val (g, r0) = gparse(src)
      assert(!r0.hasError.value, r0.messages)
      val st0 = SourceText.create(None(), String(src))
      val toks = GumboLexer.lex(source = st0, body = Span(0, st0.size), dialect = GumboDialect.Aadl, reporter = Reporter.create)
        .tokens.elements.toVector.filter(_.kind != GumboTokenKind.Eof)
      val cls = g.clauses.elements.toVector
      def gdecls(cs: Seq[GumboClause], all: Seq[GumboClause], f: Long => Long) = {
        val byId = all.map(c => (c.id.toLong, c.name.value)).toMap
        cs.toVector.filter(_.kind != GumboClauseKind.Error).map(c => (c.kind.toString, c.name.value, byId.getOrElse(c.owner.toLong, ""),
          f(c.nameSpan.offset.toLong), f(c.span.offset.toLong), f(end(c.span)), c.section.value, c.uncertain.value,
          c.exprs.elements.map(e => (f(e.offset.toLong), f(end(e)))).toVector))
      }
      /** the failure of the grid edit replacing token `t` by `repl`, or none; `tamper` changes the edited source's
        * clauses first (for the negative test) */
      def compareEdit(t: GumboToken, repl: Predef.String,
                      tamper: Vector[GumboClause] => Vector[GumboClause] = cs => cs): scala.Option[Predef.String] = {
        val o = t.span.offset.toLong
        val l = t.span.length.toLong
        val edited = cpReplace(src, o.toInt, l.toInt, repl)
        val shift = cpLen(repl) - l
        val label = s"'${t.text}' at $o ${if (repl == "") "deleted" else "replaced"}"
        try {
          val gl = { val st2 = SourceText.create(None(), String(edited)); gumboTiles(st2, Span(0, st2.size)) }
          if (gl.nonEmpty) return scala.Some(s"$label: not lossless: $gl")
          val (g2, _) = gparse(edited)
          def mapped(p: Long): Long = if (p >= o + l) p + shift else if (p > o) o else p
          val ex = gumboExcused(cls, toks, t)
          val exp = gdecls(cls.filter(c => !ex.contains(c.id.toLong)), cls, mapped)
          // (less the edited source's clauses at an excused one's name or start, and those inside an excused clause that
          // owns none, or from the edit through the excused run after it)
          val exKeys = cls.filter(c => ex.contains(c.id.toLong)).flatMap(c => Seq(mapped(c.nameSpan.offset.toLong), -1L - mapped(c.span.offset.toLong))).toSet
          val leaves = cls.filter(c => ex.contains(c.id.toLong) && !cls.exists(_.owner == c.id))
          val run = cls.filter(c => ex.contains(c.id.toLong) && c.span.offset.toLong >= o && !cls.exists(_.owner == c.id))
          val hull: Long = if (run.isEmpty) o + cpLen(repl) else run.map(c => mapped(end(c.span))).max
          // (from the token before the edit: a schema group keyword whose `{` is lost reads as a reference)
          val prev: Long = toks.filter(x => end(x.span) <= o).lastOption.map(_.span.offset.toLong).getOrElse(o)
          // (and what lies in an owner whose header was edited)
          // (its header through its first `{`, as `gumboExcused` has it)
          def headerEnd(c: GumboClause): Long = {
            val firstChild = cls.filter(_.owner == c.id).map(_.span.offset.toLong).min
            toks.find(x => x.span.offset.toLong >= c.span.offset.toLong && x.span.offset.toLong < firstChild &&
              x.isPunct(String("{")).value).map(x => end(x.span)).getOrElse(firstChild)
          }
          val headed = cls.filter(c => c.span.offset.toLong <= o && o < end(c.span) && cls.exists(_.owner == c.id) &&
            o < headerEnd(c))
          val region = leaves.map(c => (mapped(c.span.offset.toLong), mapped(end(c.span)))) ++
            headed.map(c => (mapped(c.span.offset.toLong), scala.math.max(mapped(end(c.span)), hull))) :+ ((prev, hull))
          val all2 = tamper(g2.clauses.elements.toVector)
          val got = gdecls(all2.filter(c => !exKeys.contains(c.nameSpan.offset.toLong) && !exKeys.contains(-1L - c.span.offset.toLong) &&
            !region.exists(rg => rg._1 <= c.span.offset.toLong && end(c.span) <= rg._2)), all2, p => p)
          if (exp != got) scala.Some(s"$label: clauses changed: ${exp.diff(got).take(1)} vs ${got.diff(exp).take(1)}")
          else scala.None
        } catch {
          case scala.util.control.NonFatal(e) => scala.Some(s"$label: CRASH $e")
          case e: StackOverflowError => scala.Some(s"$label: CRASH $e")
        }
      }
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (t <- toks; repl <- Seq("", "!")) {
        cases += 1
        failures ++= compareEdit(t, repl)
      }
      // an interior edit excuses its own clause, not its siblings (Codex p5b #8): with `T` of `assume ca: T;` deleted,
      // a parse that also lost the sibling `cg` is a failure
      val caT = toks.find(x => x.text == String("T") && x.span.offset.toLong > src.indexOf("assume ca:").toLong).get
      val sibling = cls.find(_.name == String("cg")).get
      assert(!gumboExcused(cls, toks, caT).contains(sibling.id.toLong))
      assert(compareEdit(caT, "").isEmpty && compareEdit(caT, "", cs => cs.filter(_.name != String("cg"))).nonEmpty)
      // a schema separator lost keeps the later property, and `components` lost keeps the second alias (Codex p5c #5):
      // a parse that lost either is a failure
      val semi = toks.find(x => x.isPunct(String(";")).value && x.span.offset.toLong > src.indexOf("sequence { a;").toLong).get
      val p1 = cls.find(_.name == String("P1")).get
      assert(!gumboExcused(cls, toks, semi).contains(p1.id.toLong))
      assert(compareEdit(semi, "").isEmpty && compareEdit(semi, "", cs => cs.filter(_.name != String("P1"))).nonEmpty)
      // ... and the schema's closing `}` lost keeps the later property too (Codex p5d #3)
      val schemaClose = toks.filter(x => x.isPunct(String("}")).value && x.span.offset.toLong < src.indexOf("property P1").toLong).last
      assert(!gumboExcused(cls, toks, schemaClose).contains(p1.id.toLong))
      assert(compareEdit(schemaClose, "").isEmpty && compareEdit(schemaClose, "", cs => cs.filter(_.name != String("P1"))).nonEmpty)
      val compKw = toks.find(x => x.text == String("components")).get
      val bAlias = cls.find(c => c.kind == GumboClauseKind.ComponentAlias && c.name == String("b")).get
      assert(!gumboExcused(cls, toks, compKw).contains(bAlias.id.toLong))
      assert(compareEdit(compKw, "").isEmpty &&
        compareEdit(compKw, "", cs => cs.filter(c => !(c.kind == GumboClauseKind.ComponentAlias && c.name == String("b")))).nonEmpty)
      println(s"[aadlrecovery] gumbo grids: cases=$cases failures=${failures.size}")
      for (f <- failures.take(40)) println(s"[aadlrecovery] FAIL $f")
      assert(cases > 400 && failures.isEmpty)
    }

    * - {
      // nesting limits and criterion 9: deep nesting in a property value, a property list, a GUMBO expression, and a
      // schema, and long sections, parse in time linear in their size, without recursion
      def time(src: Predef.String): Long = {
        val s = String(src)
        (1 to 3).map { _ =>
          val t0 = System.nanoTime
          AadlSyntax.parse(SourceText.create(None(), s), Reporter.create)
          System.nanoTime - t0
        }.min
      }
      def scales(label: Predef.String, gen: Int => Predef.String): Unit = {
        time(gen(2000))
        val t1 = time(gen(2000))
        val t8 = time(gen(16000))
        val r = t8.toDouble / t1
        println(f"[aadlrecovery] scaling $label: 2000 ${t1 / 1000}us, 16000 ${t8 / 1000}us, ratio $r%.1f")
        assert(t8 < t1 * 16, s"$label: 8 times the size took $r times as long (linear: 8)")
      }
      def thread(body: Predef.String): Predef.String = s"package P\npublic\n  thread T\n$body  end T;\nend P;\n"
      scales("value parens", k => thread("    properties\n      X => " + "(" * k + "1" + ")" * k + ";\n"))
      scales("unclosed value parens", k => thread("    properties\n      X => " + "(" * k + "1;\n"))
      scales("property list braces", k => thread("    features\n      p: in data port {" + "X => {" * k + "1" + "}" * k + ";};\n"))
      scales("gumbo parens", k => thread("    annex GUMBO {** invariants inv I: " + "(" * k + "T" + ")" * k + "; **};\n"))
      scales("gumbo unclosed", k => thread("    annex GUMBO {** invariants inv I: " + "(" * k + "T; inv J: T; **};\n"))
      scales("features", k => thread("    features\n" + (0 until k).map(i => s"      p$i: in data port;\n").mkString))
      scales("damaged features", k => thread("    features\n" + (0 until k).map(i => s"      p$i: in ) data port;\n").mkString))
      scales("classifiers", k => s"package P\npublic\n" + (0 until k).map(i => s"  thread T$i\n  end T$i;\n").mkString + "end P;\n")
      scales("gumbo clauses", k => thread("    annex GUMBO {** invariants\n" + (0 until k).map(i => s"      inv I$i: x$i > 0;\n").mkString + "    **};\n"))
      // a deep value parses whole, no stack overflow
      val (idx, r) = parse(thread("    properties\n      X => " + "(" * 200000 + "1" + ")" * 200000 + ";\n"))
      assert(!r.hasError.value && idx.symbols.elements.exists(_.name.value == "X"), r.messages)
    }
  }

  /** The ids of the GUMBO clauses a grid edit of token `t` may change (`GumboSyntax`'s envelope): those whose span holds
    * `t` (an enclosing section, handler, composition, schema, or property: its span and uncertainty); the next clause
    * when `t` ends a clause (its `;`) or is a closer, whose loss joins them; the later clauses of the section or owner
    * whose keyword, name, or `{` `t` is (they are read in the previous section, or as damage); and what those owners own.
    * An owner that merely holds `t` (an edit inside one of its clauses, or between them) keeps its other clauses: only
    * its own span and uncertainty are excused (Codex p5b #8), except in a composition: an alias group keyword (`ports`,
    * `state`) excuses the aliases after it up to the next group (they are read in the group before), `components` (the
    * default group) only the first alias after it, and a schema's structure (a token of the schema outside its labels,
    * references, and separators: braces, `split`, `sequence`) excuses the schema's elements and the composition's
    * clauses after it: a closer lost, those up to the next property (the parser stops a schema at `property` or
    * `abstract`, closed or not, Codex p5d #3); an opener (`{`, `split`, `sequence`) lost, all of them (its extra `}`
    * closes the composition early). A separator between an owner's elements (`;`, `,` in a schema) excuses the elements on
    * both sides of it; an owner's header ends at its first `{` (Codex p5c #5). */
  def gumboExcused(cls: Vector[GumboClause], toks: Vector[GumboToken], t: GumboToken): scala.collection.immutable.Set[Long] = {
    val o = t.span.offset.toLong
    val holds = cls.filter(c => c.span.offset.toLong <= o && o < end(c.span))
    // (`r`: what the edit may lose, with what it owns; `holds` is added at the end, without what it owns)
    var r = scala.collection.immutable.Set[Long]()
    def next(after: Long): scala.Option[GumboClause] = cls.filter(c => c.span.offset.toLong >= after).sortBy(_.span.offset.toLong).headOption
    def owns(c: GumboClause): Boolean = cls.exists(_.owner == c.id)
    val leaves = holds.filter(c => !owns(c))
    val separator = t.isPunct(String(";")).value || t.isPunct(String(",")).value
    // (a schema stops before the next `property` or `abstract` of its composition, closed or not: the parser reads on
    // from there as usual, Codex p5d #3)
    val innermost = if (holds.isEmpty) scala.None else scala.Some(holds.maxBy(_.span.offset.toLong))
    val inSchemaOwner = innermost.exists(c => c.kind == GumboClauseKind.Schema ||
      (cls.exists(s => s.id == c.owner && s.kind == GumboClauseKind.Schema)))
    def nextProperty(after: Long, within: GumboClause): Long =
      toks.find(x => x.span.offset.toLong > after && x.span.offset.toLong < end(within.span) &&
        (x.text == String("property") || x.text == String("abstract"))).map(_.span.offset.toLong).getOrElse(end(within.span))
    if (separator && leaves.isEmpty && holds.nonEmpty) {
      // (a separator between an owner's elements, a schema's `a; b`: the elements on both sides may join)
      val in = holds.maxBy(_.span.offset.toLong)
      cls.filter(c => c.owner == in.id && end(c.span) <= o).sortBy(_.span.offset.toLong).lastOption.foreach(p => r += p.id.toLong)
      cls.filter(c => c.owner == in.id && c.span.offset.toLong > o).sortBy(_.span.offset.toLong).headOption.foreach(n => r += n.id.toLong)
    } else if (t.isPunct(String(";")).value || t.isPunct(String(")")).value || t.isPunct(String("]")).value || t.isPunct(String("}")).value) {
      val m = (if (leaves.nonEmpty) leaves else holds).maxBy(_.span.offset.toLong)
      // (not after a schema's `}`: the parser stops the schema at the next property, which it then reads as usual)
      if (!(t.isPunct(String("}")).value && inSchemaOwner)) next(end(m.span)).foreach(n => r += n.id.toLong)
      // (a lost `}` of an owner reads what follows into it; a schema's, only up to the next property)
      if (t.isPunct(String("}")).value && inSchemaOwner) {
        holds.filter(_.kind == GumboClauseKind.Composition).foreach(comp => r ++= cls.filter(x => x.owner == comp.id &&
          x.span.offset.toLong > o && x.span.offset.toLong < nextProperty(o, comp)).map(_.id.toLong))
      } else if (t.isPunct(String("}")).value) holds.filter(owns).foreach(c => r ++= cls.filter(x => x.span.offset.toLong >= end(c.span)).map(_.id.toLong))
    }
    // the header of a section or owner (its keyword through its name, descriptor, `:`, `:>` list, or `{`: through its
    // first `{` if it has one before its first clause; a composition's `components` after its `{` is no header)
    for (c <- holds if owns(c) || c.kind == GumboClauseKind.Section) {
      val firstChild = cls.filter(_.owner == c.id).map(_.span.offset.toLong).sorted.headOption.getOrElse(end(c.span))
      val brace = toks.find(x => x.span.offset.toLong >= c.span.offset.toLong && x.span.offset.toLong < firstChild &&
        x.isPunct(String("{")).value).map(x => end(x.span))
      val headerEnd = brace.getOrElse(firstChild)
      if (o < headerEnd) r ++= cls.filter(x => x.span.offset.toLong >= c.span.offset.toLong && end(x.span) <= end(c.span)).map(_.id.toLong)
    }
    // the first token of a section or composition: without it, what follows is read into the one before
    for (c <- cls if c.owner == Z(-1) && c.span.offset.toLong == o) {
      cls.filter(x => x.owner == Z(-1) && end(x.span) <= o).sortBy(_.span.offset.toLong).lastOption.foreach(pr => r += pr.id.toLong)
    }
    for (comp <- holds if comp.kind == GumboClauseKind.Composition) {
      val inComp = cls.filter(c => c.owner == comp.id)
      val inChild = inComp.exists(c => c.span.offset.toLong <= o && o < end(c.span))
      val groupKw = scala.collection.immutable.Set("components", "ports", "state")
      if (!inChild && t.text.value == "components") {
        // (component aliases are the default group: without the keyword they read the same; replaced, the first is
        // damage)
        inComp.filter(c => c.span.offset.toLong > o).sortBy(_.span.offset.toLong).headOption.foreach(c => r += c.id.toLong)
      } else if (!inChild && groupKw.contains(t.text.value)) {
        val nextGroup = toks.filter(x => x.span.offset.toLong > o && x.span.offset.toLong < end(comp.span) &&
          (groupKw ++ Seq("schema", "property", "abstract")).contains(x.text.value)).map(_.span.offset.toLong)
          .headOption.getOrElse(end(comp.span))
        r ++= inComp.filter(c => c.span.offset.toLong > o && c.span.offset.toLong < nextGroup).map(_.id.toLong)
      }
      val inSchema = holds.exists(_.kind == GumboClauseKind.Schema)
      val inElement = holds.exists(c => c.kind == GumboClauseKind.SchemaLabel || c.kind == GumboClauseKind.SchemaRef)
      if (inSchema && !inElement && !separator) {
        r ++= holds.filter(_.kind == GumboClauseKind.Schema).map(_.id.toLong)
        // (a closer lost: the schema reads on to the next property; an opener lost: its extra `}` closes the
        // composition early, and everything after it in the composition may go)
        val bound = if (t.isPunct(String("}")).value) nextProperty(o, comp) else end(comp.span)
        r ++= inComp.filter(c => c.span.offset.toLong > o && c.span.offset.toLong < bound).map(_.id.toLong)
      }
    }
    var grew = true
    while (grew) {
      val more = cls.filter(c => !r.contains(c.id.toLong) && r.contains(c.owner.toLong)).map(_.id.toLong)
      grew = more.nonEmpty
      r ++= more
    }
    r ++ holds.map(_.id.toLong)
  }

  /** The ids of the declarations a grid edit of token `t` may change (`AadlSyntax`'s envelope): those whose span holds
    * `t`; the next declaration after a member item when `t` ends that item (its `;`) or is a closer (`)`, `]`, `}`),
    * whose loss joins them; everything in a classifier, package, or property set whose header or `end X;` `t` is in
    * (its members name their owner; a package without its header is not read), and the next one when `t` is in an
    * `end X;`; the later items of a section whose keyword `t` is; and what an excused item owns. */
  def excused(idx: AadlIndex, syms: Vector[AadlSymbol], toks: Vector[AadlToken], t: AadlToken,
              sections: scala.collection.immutable.Set[Predef.String]): scala.collection.immutable.Set[Long] = {
    val o = t.span.offset.toLong
    val holds = syms.filter(s => s.span.offset.toLong <= o && o < end(s.span))
    var r = holds.map(_.id.toLong).toSet
    val members = holds.filter(s => !s.isClassifier.value && s.kind != AadlSymbolKind.Package && s.kind != AadlSymbolKind.PropertySet)
    if (members.nonEmpty && (t.isPunct(String(";")).value || t.isPunct(String(")")).value || t.isPunct(String("]")).value ||
      t.isPunct(String("}")).value)) {
      val m = members.maxBy(_.span.offset.toLong)
      syms.filter(s => s.span.offset.toLong >= end(m.span)).sortBy(_.span.offset.toLong).headOption.foreach(n => r += n.id.toLong)
    }
    def descendants(id: Z): Seq[Long] = syms.filter(s => s.owner == id).flatMap(s => s.id.toLong +: descendants(s.id))
    for (c <- holds if c.isClassifier.value || c.kind == AadlSymbolKind.Package || c.kind == AadlSymbolKind.PropertySet) {
      // (a package's header is `package P`; a property set's `property set S is`)
      val headerEnd: Long =
        if (c.isClassifier.value) end(c.headerSpan)
        else toks.find(x => x.span.offset.toLong >= end(c.nameSpan)).filter(_.isWord(String("is")).value).map(x => end(x.span)).getOrElse(end(c.nameSpan))
      val inHeader = o < headerEnd
      val endKw = toks.lastIndexWhere(x => end(x.span) <= end(c.span) && x.isWord(String("end")).value)
      val inEnd = endKw >= 0 && o >= toks(endKw).span.offset.toLong
      if (inHeader || inEnd) r ++= descendants(c.id)
      if (inEnd) syms.filter(s => s.span.offset.toLong >= end(c.span)).sortBy(_.span.offset.toLong).headOption.foreach(n => r += n.id.toLong)
    }
    if (t.kind == AadlTokenKind.Ident && sections.contains(t.lower.value)) {
      val owner = holds.filter(c => c.isClassifier.value || c.kind == AadlSymbolKind.Package).sortBy(_.span.offset.toLong).lastOption
      owner.foreach(c => r ++= syms.filter(s => s.owner == c.id && s.span.offset.toLong > o).map(_.id.toLong))
    }
    // what an excused member item owns (its property list, a call sequence's calls), and the members of an excused
    // classifier or package only when its header or `end` was edited (above)
    var grew = true
    while (grew) {
      val more = syms.filter(s => !r.contains(s.id.toLong) && r.contains(s.owner.toLong) && syms.exists(c => c.id == s.owner &&
        !c.isClassifier.value && c.kind != AadlSymbolKind.Package && c.kind != AadlSymbolKind.PropertySet)).map(_.id.toLong)
      grew = more.nonEmpty
      r ++= more
    }
    r
  }
}
