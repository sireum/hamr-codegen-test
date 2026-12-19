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

  /** compares one file; `add(category, example)` */
  def compare(f: Os.Path, add: (Predef.String, Predef.String) => Unit): Boolean = {
    val o = old(f) match {
      case scala.Some(c) => c
      case _ => return false
    }
    val (idx, n) = robust(f)
    val fs = f.name.value
    val text = idx.source
    val directives = idx.tokens.trivia.elements.filter(_.kind == TriviaKind.Directive).map(_.span)
    def inDirective(off: Long): Boolean = directives.exists(s => s.offset.toLong <= off && off < s.offset.toLong + s.length.toLong)
    /** why the old scanner recorded a name the index has no such item for */
    def falsePositive(what: Predef.String, name: Predef.String, at: Long): Predef.String = {
      val syms = idx.symbols.elements
      if (name.isEmpty) s"~ old $what: empty name"
      else if (inDirective(at)) s"~ old $what: inside a directive"
      else if (what == "method" && syms.exists(s => s.kind == CSymbolKind.Function && s.name.value == name && !s.isDefinition.value))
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
    /** a brace inside a string or character literal of the body at `body` (what makes the old scanner run past it) */
    def literalBrace(off: Long): Boolean = idx.symbols.elements.find(s => s.kind == CSymbolKind.Function && s.bodySpanOpt.exists(b =>
      b.offset.toLong <= off && off < (b.offset + b.length).toLong) || s.span.offset.toLong == off).flatMap(s => if (s.bodySpanOpt.nonEmpty) scala.Some(s.bodySpanOpt.get) else scala.None).exists { b =>
      idx.tokens.tokens.elements.exists(t => (t.kind == org.sireum.hamr.codegen.common.parsers.c.CTokenKind.Str ||
        t.kind == org.sireum.hamr.codegen.common.parsers.c.CTokenKind.Char) && b.offset <= t.span.offset && t.span.offset < b.offset + b.length && {
        val lit = text.text(t.span).value
        lit.contains("{") || lit.contains("}")
      })
    }
    for (((what, name, pos), j) <- oItems.zipWithIndex) matched.get(j) match {
      case scala.Some(i) =>
        val np = nItems(i).pos
        if (equalPos(pos, np)) add(s"= $what positions equal", "")
        else if (what == "method" && (pos.offset + pos.length).toLong < text.size.toLong &&
          text.cis(pos.offset + pos.length).value == '}' && pos.offset == np.offset && pos.length > np.length && literalBrace(np.offset.toLong))
          // the old scanner counts a brace in a string or character literal of the body, and runs on to a later `}`
          add("~ old method: ran past its body (a brace in a literal)", s"$fs $name")
        else if (what == "method" && pos.offset + pos.length == np.offset + np.length && pos.offset < np.offset &&
          idx.symbols.elements.exists(s => s.kind == CSymbolKind.Function && !s.isDefinition.value && s.name.value == name &&
            s.span.offset <= pos.offset && pos.offset < s.span.offset + s.span.length))
          // it starts at the function's prototype and reads on through the definition's body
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
      scala.collection.immutable.Set[Predef.String]("~ projection: a function or variable the old scanner does not record (C4)")))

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
