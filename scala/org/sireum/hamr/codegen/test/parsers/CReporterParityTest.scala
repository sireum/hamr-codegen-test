package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{SourceText, TriviaKind}
import org.sireum.hamr.codegen.common.parsers.c.{CIndex, CSymbolKind, CSyntax}
import org.sireum.hamr.codegen.microkit.plugins.reporting.{CContainers, CLegacyProjection, CParser}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 4 step 9 (`RobustParsers-phase4-plan.md`, criterion 5 for C): on every C file of the test resources the old
  * reporting scanner (`CParser`) accepts, and on differential fixtures, `CLegacyProjection` of the robust index gives
  * what the old scanner gives, except in the categories the compatibility matrix (C1–C4) and its notes list: equal names
  * at equal positions (DC1) for what the old scanner records correctly; its false positives (a name inside a body, a
  * parameter, a directive; a prototype read through the next body; the declaration after a `volatile` one read as a
  * variable) named by category; and the functions and variables the old scanner does not record (C4). */
class CReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def walk(root: Os.Path): Vector[Os.Path] = {
    val r = scala.collection.mutable.ArrayBuffer[Os.Path]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName) if !java.nio.file.Files.isSymbolicLink(e.toPath)) {
        if (e.isDirectory) {
          if (!scala.collection.immutable.Set("target", ".git", "out").contains(e.getName)) rec(e)
        } else if (e.getName.endsWith(".c")) r += Os.path(e.getPath)
      }
    }
    if (root.exists) rec(new java.io.File(root.value.value))
    r.toVector
  }

  def old(f: Os.Path): scala.Option[CContainers.CFile] = {
    System.setProperty("org.sireum.silenthalt", "true")
    try scala.Some(CParser.parse(f, f.up, Reporter.create)) catch { case _: Throwable => scala.None }
    finally System.setProperty("org.sireum.silenthalt", "false")
  }

  def robust(f: Os.Path): (CIndex, CContainers.CFile) = {
    val uri = f.up.relativize(f).value
    val idx = CSyntax.parse(SourceText.create(Some(uri), f.read), Reporter.create)
    (idx, CLegacyProjection.project(idx, Some(uri)))
  }

  def p(x: org.sireum.message.Position): Predef.String =
    s"${x.beginLine}:${x.beginColumn}-${x.endLine}:${x.endColumn}@${x.offset}+${x.length}"

  /** compares one file; `add(category, example)`; `tamper` changes the projection first (for the negative tests) */
  def compare(f: Os.Path, add: (Predef.String, Predef.String) => Unit,
              tamper: CContainers.CFile => CContainers.CFile = (c: CContainers.CFile) => c): Boolean = {
    val o = old(f) match {
      case scala.Some(c) => c
      case _ => return false
    }
    val (idx, n0) = robust(f)
    val n = tamper(n0)
    val fs = f.name.value
    val text = idx.source
    val directives = idx.tokens.trivia.elements.filter(_.kind == TriviaKind.Directive).map(_.span)
    def inDirective(off: Long): Boolean = directives.exists(s => s.offset.toLong <= off && off < s.offset.toLong + s.length.toLong)
    /** where the old scanner starts a function, computed from the tokens and characters alone: the first `bool` or
      * `void` of its declaration before its name with whitespace (or the start of the file) before it and whitespace or a
      * comment after it, as the old scanner matches keywords */
    def wordStart(s: org.sireum.hamr.codegen.common.parsers.c.CSymbol): Long = {
      def sp(i: Long): Boolean = i >= 0 && i < text.size.toLong && Character.isWhitespace(text.cis(Z(i)).value)
      idx.tokens.tokens.elements.find(t => t.kind == org.sireum.hamr.codegen.common.parsers.c.CTokenKind.Ident &&
        (t.text.value == "bool" || t.text.value == "void") && s.span.offset <= t.span.offset && t.span.offset < s.nameSpan.offset && {
          val b = t.span.offset.toLong
          val e = b + t.span.length.toLong
          (b == 0 || sp(b - 1)) && (sp(e) || (e + 1 < text.size.toLong && text.cis(Z(e)).value == '/' &&
            (text.cis(Z(e + 1)).value == '/' || text.cis(Z(e + 1)).value == '*')))
        }).map(_.span.offset.toLong).getOrElse(-1L)
    }
    /** every definition of `name` the index has is in the projection (an old item at a prototype excuses no missing one) */
    def allProjected(name: Predef.String): Boolean =
      idx.symbols.elements.count(s => s.isFunctionDefinition.value && s.bodySpanOpt.nonEmpty && s.name.value == name) <=
        n.items.elements.count {
          case m: CContainers.CMethod => m.identifier.value == name
          case _ => false
        }
    /** a prototype of `name` the old scanner starts at `at` */
    def prototypeAt(name: Predef.String, at: Long): scala.Option[org.sireum.hamr.codegen.common.parsers.c.CSymbol] =
      idx.symbols.elements.find(s => s.kind == CSymbolKind.Function && !s.isDefinition.value && s.name.value == name && wordStart(s) == at)
    /** why the old scanner recorded a name the index has no such item for */
    def falsePositive(what: Predef.String, name: Predef.String, at: Long): Predef.String = {
      val syms = idx.symbols.elements
      if (name.isEmpty) s"~ old $what: empty name"
      else if (inDirective(at)) s"~ old $what: inside a directive"
      else if (what == "method" && prototypeAt(name, at).nonEmpty && allProjected(name))
        "~ old method: a prototype, read through the next body"
      else if (what == "field" && syms.exists(s => s.name.value == name && s.scope == Z(0) && (s.kind == CSymbolKind.Function || s.kind == CSymbolKind.Typedef)))
        "~ old field: the declaration after a volatile one, read as a variable"
      else idx.symbolAt(Z(at)) match {
        case Some(s) if s.kind == CSymbolKind.Param => s"~ old $what: a parameter"
        case Some(s) if s.kind == CSymbolKind.Local || s.kind == CSymbolKind.Function && s.bodySpanOpt.exists(b => b.offset.toLong <= at && at < (b.offset + b.length).toLong) =>
          s"~ old $what: inside a function body"
        case Some(s) if s.kind == CSymbolKind.Field || s.isTag.value => s"~ old $what: inside a struct, union, or enum"
        case Some(s) if s.kind == CSymbolKind.Typedef => s"~ old $what: a typedef"
        case _ => s"$what missing"
      }
    }
    val nItems = n.items.elements.toVector
    val oItems = o.items.elements.toVector.map {
      case m: CContainers.CMethod => ("method", m.identifier.value, m.pos)
      case v: CContainers.CField => ("field", v.identifier.value, v.pos)
      case _ => ("?", "", null)
    }
    def same(i: Int, what: Predef.String, name: Predef.String): Boolean = (nItems(i), what) match {
      case (m: CContainers.CMethod, "method") => m.identifier.value == name
      case (v: CContainers.CField, "field") => v.identifier.value == name
      case _ => false
    }
    def equalPos(a: org.sireum.message.Position, b: org.sireum.message.Position): Boolean = p(a) == p(b) && a.uriOpt == b.uriOpt
    // two passes: an old item at its projection's position first, then the rest by name in order
    val used = scala.collection.mutable.Set[Int]()
    val matched = scala.collection.mutable.Map[Int, Int]()
    for ((x, j) <- oItems.zipWithIndex; i <- nItems.indices.find(i => !used.contains(i) && same(i, x._1, x._2) && equalPos(x._3, nItems(i).pos))) {
      used += i
      matched(j) = i
    }
    for ((x, j) <- oItems.zipWithIndex if !matched.contains(j); i <- nItems.indices.find(i => !used.contains(i) && same(i, x._1, x._2))) {
      used += i
      matched(j) = i
    }
    /** a brace inside a string or character literal of the body of the function definition at `off` (what makes the old
      * scanner run past it or stop inside it) */
    def literalBrace(off: Long): Boolean = idx.symbols.elements.find(s => s.kind == CSymbolKind.Function && s.bodySpanOpt.nonEmpty &&
      s.span.offset.toLong <= off && off < (s.span.offset + s.span.length).toLong).flatMap(s => if (s.bodySpanOpt.nonEmpty) scala.Some(s.bodySpanOpt.get) else scala.None).exists { b =>
      idx.tokens.tokens.elements.exists(t => (t.kind == org.sireum.hamr.codegen.common.parsers.c.CTokenKind.Str ||
        t.kind == org.sireum.hamr.codegen.common.parsers.c.CTokenKind.Char) && b.offset <= t.span.offset && t.span.offset < b.offset + b.length && {
        val lit = text.text(t.span).value
        lit.contains("{") || lit.contains("}")
      })
    }
    /** `np`'s lines and columns are those of its offsets in the source (and its uri the file's): a position the scanner
      * categories may then compare by offsets */
    def consistent(np: org.sireum.message.Position): Boolean = {
      val b = Z(np.offset.toLong)
      val e = Z((np.offset + np.length).toLong)
      np.uriOpt == Some(String(f.up.relativize(f).value.value)) && np.beginLine == text.lineOf(b) && np.beginColumn == text.columnOf(b) &&
        np.endLine == text.lineOf(e) && np.endColumn == text.columnOf(e)
    }
    /** the projection `np` ends where the function definition it starts in ends: at its body's `}` */
    def nativeEnd(np: org.sireum.message.Position): Boolean = consistent(np) && idx.symbols.elements.exists(s => s.isFunctionDefinition.value &&
      s.bodySpanOpt.nonEmpty && s.span.offset <= np.offset && np.offset < s.span.offset + s.span.length &&
      s.bodySpanOpt.get.offset + s.bodySpanOpt.get.length - 1 == np.offset + np.length)
    for (((what, name, pos), j) <- oItems.zipWithIndex) matched.get(j) match {
      case scala.Some(i) =>
        val np = nItems(i).pos
        if (equalPos(pos, np)) add(s"= $what positions equal", "")
        else if (what == "method" && (pos.offset + pos.length).toLong < text.size.toLong &&
          text.cis(pos.offset + pos.length).value == '}' && pos.offset == np.offset && pos.length > np.length && literalBrace(np.offset.toLong) &&
          nativeEnd(np))
          // the old scanner counts a brace in a string or character literal of the body, and runs on to a later `}`
          add("~ old method: ran past its body (a brace in a literal)", s"$fs $name")
        else if (what == "method" && (pos.offset + pos.length).toLong < text.size.toLong &&
          text.cis(pos.offset + pos.length).value == '}' && pos.offset == np.offset && pos.length < np.length && literalBrace(np.offset.toLong) &&
          nativeEnd(np))
          // a `}` in a string or character literal of the body evens the old scanner's count early: it stops at an inner `}`
          add("~ old method: stopped inside its body (a brace in a literal)", s"$fs $name")
        else if (what == "method" && pos.offset + pos.length == np.offset + np.length && pos.offset < np.offset && consistent(np) &&
          prototypeAt(name, pos.offset.toLong).exists(pr => idx.symbols.elements.exists(d => d.kind == CSymbolKind.Function &&
            d.isDefinition.value && d.name.value == name && wordStart(d) == np.offset.toLong && d.bodySpanOpt.exists(b =>
              b.offset + b.length - 1 == np.offset + np.length &&
                // (no `{` between the prototype and the body: the old scanner read on to this body)
                !idx.tokens.tokens.elements.exists(t => t.text.value == "{" && pr.span.offset + pr.span.length <= t.span.offset &&
                  t.span.offset < b.offset)))))
          // it starts at the function's prototype and reads on through the definition's body, and the projection starts
          // where the old scanner starts the definition
          add("~ old method: from its prototype through the definition's body", s"$fs $name")
        else add(s"$what position differs", s"$fs $name old ${p(pos)} new ${p(np)}")
      case _ => add(falsePositive(what, name, pos.offset.toLong), s"$fs $name ${p(pos)}")
    }
    for (i <- nItems.indices if !used.contains(i)) add("~ projection: a function or variable the old scanner does not record (C4)", "")
    true
  }

  /** differential fixtures: generated-style component files, each with the categories it must give (beyond `=`) */
  val fixtures: Vector[(Predef.String, Predef.String, scala.collection.immutable.Set[Predef.String])] = Vector(
    ("lf.c",
      "#include \"t.h\"\n\nvolatile sb_queue_int8_t_1_t *p_queue_1;\nsb_queue_int8_t_1_Recv_t p_recv_queue;\n" +
        "volatile sb_queue_bool_1_t *q_queue_1;\nsb_queue_bool_1_Recv_t q_recv_queue;\n\n#define PORT_FROM_MON 0\n\n" +
        "bool last_q_payload;\n\nbool get_p(int8_t *value) {\n  return sb_queue_int8_t_1_dequeue(&p_recv_queue, value);\n}\n\n" +
        "void put_q(bool *value) {\n  sb_queue_bool_1_enqueue((sb_queue_bool_1_t *) q_queue_1, value);\n}\n",
      scala.collection.immutable.Set[Predef.String]()),
    ("crlf.c",
      "volatile sb_queue_int8_t_1_t *p_queue_1;\r\nsb_queue_int8_t_1_Recv_t p_recv_queue;\r\n#define X 0\r\n" +
        "bool get_p(int8_t *value) {\r\n  /* { */ return x;\r\n}\r\n",
      scala.collection.immutable.Set[Predef.String]()),
    ("proto.c",
      "volatile int *p_queue_1;\nint p_recv;\n#define X 0\nvoid helper(void);\nvoid put_p(int v) {\n  helper();\n}\n" +
        "void helper(void) {\n}\n",
      scala.collection.immutable.Set[Predef.String]("~ old method: a prototype, read through the next body",
        "~ projection: a function or variable the old scanner does not record (C4)")),
    ("other_types.c",
      "volatile int *p_queue_1;\nint p_recv;\n#define X 0\nint count(void) {\n  return 1;\n}\nstatic void f(void) {\n}\n",
      scala.collection.immutable.Set[Predef.String]("~ projection: a function or variable the old scanner does not record (C4)")),
    // Codex p4b 1: a qualifier before `void`
    ("qualified.c",
      "#define X 0\nvolatile void *f(void) { return 0; }\nconst bool g(void) { return 0; }\n",
      scala.collection.immutable.Set[Predef.String]()),
    // Codex p4c 6: a `void` inside an attribute macro's arguments is not where the old scanner starts
    ("attr_arg.c",
      "#define X 0\n#define ATTR(x)\nATTR(void) void f(void) {}\nvoid g(void) {\n}\n",
      scala.collection.immutable.Set[Predef.String]()),
    ("qualified_proto.c",
      "#define X 0\nvolatile void *f(void);\nvolatile void *f(void) { return 0; }\nvoid g(void) {\n}\n",
      scala.collection.immutable.Set[Predef.String]("~ old method: from its prototype through the definition's body")),
    // Codex p4b 2: the queue variable after a `volatile` one ends after its name, whatever its type
    ("bool_queue.c",
      "#include <stdbool.h>\nvolatile int *p;\nbool q ;\nvolatile int *p2;\nbool q2 = 0;\nbool r;\n#define X 0\nbool s = 1;\n",
      scala.collection.immutable.Set[Predef.String]("~ projection: a function or variable the old scanner does not record (C4)")))

  /** the projection with method `name` starting at `begin` (its end kept) */
  def moveBegin(c: CContainers.CFile, name: Predef.String, begin: Long): CContainers.CFile =
    CContainers.CFile(items = c.items.map {
      case m: CContainers.CMethod if m.identifier.value == name =>
        val end = m.pos.offset + m.pos.length
        m(pos = org.sireum.message.FlatPos(uriOpt = m.pos.uriOpt, beginLine32 = conversions.Z.toU32(1),
          beginColumn32 = conversions.Z.toU32(1), endLine32 = conversions.Z.toU32(m.pos.endLine),
          endColumn32 = conversions.Z.toU32(m.pos.endColumn), offset32 = conversions.Z.toU32(Z(begin)),
          length32 = conversions.Z.toU32(end - Z(begin))))
      case x => x
    })

  val tests = Tests {

    * - {
      val dir = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((name, src, allowed) <- fixtures) {
        val f = dir / name
        f.writeOver(String(src))
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
        if (!compare(f, (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })) failures += s"$name: the old scanner rejects it"
        val bad = got.filter(k => !k.startsWith("=") && !allowed.contains(k))
        val missing = allowed.filter(k => !got.contains(k))
        if (bad.nonEmpty || missing.nonEmpty) failures += s"$name: unexpected ${bad.mkString(", ")}; missing ${missing.mkString(", ")}; ${ex.take(4).mkString("; ")}"
        if (!got.exists(_.startsWith("="))) failures += s"$name: nothing compared equal"
      }
      dir.removeAll()
      assert(failures.isEmpty, failures.mkString("\n"))
    }

    * - {
      // Codex p4b 1: the parity categories check the particular occurrence. A projection that starts the definition
      // at its `volatile` (or a function missing from it) is not excused by a prototype of the same name
      val dir = Os.tempDir()
      val f = dir / "qualified_proto.c"
      val src = "#define X 0\nvolatile void *f(void);\nvolatile void *f(void) { return 0; }\n"
      f.writeOver(String(src))
      val got = scala.collection.mutable.TreeSet[Predef.String]()
      assert(compare(f, (k, _) => got += k, c => moveBegin(c, "f", src.indexOf("volatile void *f(void) {").toLong)))
      assert(got.contains("method position differs"), got)
      // the prototype and a second function: dropping the second from the projection is a difference
      val f2 = dir / "proto_drop.c"
      f2.writeOver(String("#define X 0\nvoid helper(void);\nvoid other(void) {\n}\nvoid helper(void) {\n}\n"))
      val got2 = scala.collection.mutable.TreeSet[Predef.String]()
      assert(compare(f2, (k, _) => got2 += k, c => CContainers.CFile(items = c.items.filter {
        case m: CContainers.CMethod => m.identifier.value != "helper"
        case _ => true
      })))
      assert(got2.contains("method missing"), got2)
      // Codex p4c 7: the prototype right before its definition excuses no missing definition
      val f3 = dir / "proto_adjacent.c"
      f3.writeOver(String("#define X 0\nvoid f(void);\nvoid f(void) {}\nvoid g(void) {}\n"))
      val got3 = scala.collection.mutable.TreeSet[Predef.String]()
      assert(compare(f3, (k, _) => got3 += k, c => CContainers.CFile(items = c.items.filter {
        case m: CContainers.CMethod => m.identifier.value != "f"
        case _ => true
      })))
      assert(got3.contains("method missing"), got3)
      // and a brace in a literal excuses no projected end past the body
      val f4 = dir / "literal_brace.c"
      val src4 = "#define X 0\nvoid f(void) { (void)\"}\"; }\nvoid g(void) {}\n"
      f4.writeOver(String(src4))
      val got4 = scala.collection.mutable.TreeSet[Predef.String]()
      assert(compare(f4, (k, _) => got4 += k, c => CContainers.CFile(items = c.items.map {
        case m: CContainers.CMethod if m.identifier.value == "f" =>
          val end = Z(src4.lastIndexOf("}").toLong)
          m(pos = org.sireum.message.FlatPos(uriOpt = m.pos.uriOpt, beginLine32 = conversions.Z.toU32(m.pos.beginLine),
            beginColumn32 = conversions.Z.toU32(m.pos.beginColumn), endLine32 = conversions.Z.toU32(3),
            endColumn32 = conversions.Z.toU32(16), offset32 = conversions.Z.toU32(m.pos.offset),
            length32 = conversions.Z.toU32(end - m.pos.offset)))
        case x => x
      })))
      assert(got4.contains("method position differs"), got4)
      // nor a projected end line that is not where its offset is (Codex p4d 9)
      val got5 = scala.collection.mutable.TreeSet[Predef.String]()
      assert(compare(f4, (k, _) => got5 += k, c => CContainers.CFile(items = c.items.map {
        case m: CContainers.CMethod if m.identifier.value == "f" =>
          m(pos = org.sireum.message.FlatPos(uriOpt = m.pos.uriOpt, beginLine32 = conversions.Z.toU32(m.pos.beginLine),
            beginColumn32 = conversions.Z.toU32(m.pos.beginColumn), endLine32 = conversions.Z.toU32(999),
            endColumn32 = conversions.Z.toU32(m.pos.endColumn), offset32 = conversions.Z.toU32(m.pos.offset),
            length32 = conversions.Z.toU32(m.pos.length)))
        case x => x
      })))
      assert(got5.contains("method position differs"), got5)
      dir.removeAll()
    }

    * - {
      // Codex p4b 8 and p4c 5: projecting a declaration of many variables is linear, with a short prefix and with one as
      // long as the variables (an attribute of n words)
      def time(n: Int, longPrefix: Boolean): Long = {
        val prefix = if (longPrefix) "__attribute__((" + ("unused, " * n) + "unused)) " else ""
        val src = "#define X 0\n" + prefix + "int " + (0 until n).map(i => s"a$i").mkString(", ") + ";\n"
        val idx = CSyntax.parse(SourceText.create(None(), String(src)), Reporter.create)
        val t0 = System.nanoTime
        var k = 0
        while (k < 5) {
          assert(CLegacyProjection.project(idx, None()).items.size == n)
          k += 1
        }
        System.nanoTime - t0
      }
      for (longPrefix <- Seq(false, true)) {
        time(20000, longPrefix)
        val small = (0 until 3).map(_ => time(20000, longPrefix)).min
        val large = (0 until 3).map(_ => time(160000, longPrefix)).min
        val ratio = large.toDouble / small.toDouble
        println(f"[cparity] many-variable projection${if (longPrefix) " (prefix as long)" else ""}: x8 input, x$ratio%.1f time")
        assert(ratio < 20.0, ratio)
      }
    }

    * - {
      val counts = scala.collection.mutable.TreeMap[Predef.String, Int]()
      val examples = scala.collection.mutable.HashMap[Predef.String, Vector[Predef.String]]()
      def add(k: Predef.String, e: Predef.String): Unit = {
        counts(k) = counts.getOrElse(k, 0) + 1
        if (e.nonEmpty && examples.getOrElse(k, Vector()).size < 3) examples(k) = examples.getOrElse(k, Vector()) :+ e
      }
      val files = walk(testRoot / "resources")
      var compared = 0
      for (f <- files) if (compare(f, add)) compared += 1
      println(s"[cparity] files=${files.size} compared=$compared (the old scanner rejects ${files.size - compared})")
      for ((k, v) <- counts) println(s"[cparity] $k: $v${examples.get(k).map(e => s"  e.g. ${e.mkString(" | ")}").getOrElse("")}")
      val bad = counts.keys.filter(k => !k.startsWith("=") && !k.startsWith("~"))
      assert(compared > 1000 && bad.isEmpty, bad.mkString(", "))
      // the reporter's lookups: every component file's interface functions and queue variables are equal
      assert(counts.getOrElse("= method positions equal", 0) > 1000 && counts.getOrElse("= field positions equal", 0) > 1000)
    }
  }
}
