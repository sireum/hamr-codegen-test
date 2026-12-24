package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{SourceText, TriviaKind}
import org.sireum.hamr.codegen.common.parsers.c.{CIndex, CSymbolKind, CSyntax}
import org.sireum.hamr.codegen.microkit.plugins.reporting.{CContainers, CLegacyProjection}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{FlatPos, Position, Reporter}
import org.sireum.test.TestSuite

/** Criterion 5 for the C reporter, after the Phase 9 switch-over (`RobustParsers-phase9-c-plan.md`): the old reporting
  * scanner (`CParser`) is deleted, and its results on Phase 4's parity corpus, the differential fixtures, and the inputs
  * of the tampering negatives are frozen as the baseline (`resources/c-baseline`, DC4; its `approved.md` gives the
  * provenance and the approved differences). Parity is regression against it, by Phase 4's comparison
  * (`RobustParsers-phase4-plan.md`, step 9): every baseline input, projected by `CLegacyProjection` over the robust index,
  * gives what the old scanner gave, except in the categories the compatibility matrix (C1–C4) and its notes list: equal
  * names at equal positions (DC1) for what the old scanner records correctly; its false positives (a name inside a body,
  * a parameter, a directive; a prototype read through the next body; the declaration after a `volatile` one read as a
  * variable) named by category; and the functions and variables the old scanner does not record (C4), each at its own
  * declaration. Each input gives exactly its approved categories with their counts. Then the fixtures, each with its
  * categories, the tampering negatives, and the projection's linearity. */
class CReporterParityTest extends TestSuite {

  import CReporterParityTest._

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def robust(f: Os.Path): (CIndex, CContainers.CFile) = {
    val uri = f.up.relativize(f).value
    val idx = CSyntax.parse(SourceText.create(Some(uri), f.read), Reporter.create)
    (idx, CLegacyProjection.project(idx, Some(uri)))
  }

  def p(x: org.sireum.message.Position): Predef.String =
    s"${x.beginLine}:${x.beginColumn}-${x.endLine}:${x.endColumn}@${x.offset}+${x.length}"

  /** compares one file with `o`, the old scanner's result on it; `add(category, example)`; `tamper` changes the
    * projection first (for the negative tests) */
  def compareWith(f: Os.Path, o: CContainers.CFile, add: (Predef.String, Predef.String) => Unit,
                  tamper: CContainers.CFile => CContainers.CFile = (c: CContainers.CFile) => c): Unit = {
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
    // the projection as a whole, against what DC1's rules give from the index on their own (`legacyItems`): each
    // function definition and file-scope variable, in order, once, at its legacy extent (Phase 9: the replay's
    // tampering of a C4 item, and Codex p9c 1-2, a duplicate in place of a C4 item and a coherent wrong extent)
    val expected = legacyItems(idx, f.up.relativize(f).value.value)
    val got = nItems.map(itemKey)
    if (got != expected) {
      val k = got.indices.find(i => i >= expected.size || got(i) != expected(i)).getOrElse(got.size)
      add("projection: not the legacy items of the index's declarations", s"$fs item $k: ${got.lift(k).getOrElse("none")} expected ${expected.lift(k).getOrElse("none")}")
    }
    // C4: what only the projection records (each at its declaration's legacy extent, by the check above)
    for (i <- nItems.indices if !used.contains(i)) add("~ projection: a function or variable the old scanner does not record (C4)", "")
  }

  /** an item as `M`/`V`, its name, and its position (`posS`); the C3 fields, never read, are left out */
  def itemKey(i: CContainers.CItem): Predef.String = i match {
    case m: CContainers.CMethod => s"M\t${m.identifier}\t${posS(m.pos)}"
    case v: CContainers.CField => s"V\t${v.identifier}\t${posS(v.pos)}"
    case x => s"?\t$x"
  }

  /** The items `CLegacyProjection` must give for `idx` (file `uri`), from DC1's rules applied to the index's tokens and
    * text, without the projection's code (`itemKey`'s form). The old scanner reads variables before the first
    * `#define` it recognizes (no space after `#`, after whitespace or at the start of the file, and before whitespace,
    * a comment, or the end), functions and `bool` variables after it. Its keyword match is a token with whitespace (or
    * the start of the file) before it and whitespace or a comment after it. In order, each function definition and
    * file-scope variable of the index:
    *  - a function: from its first `bool` or `void` keyword before its name, else its first type word (the first token
    *    outside parentheses that is no storage class, function specifier, `const`, or attribute), through its body's
    *    `}` (the end line and column the `}`'s, the length stopping before it);
    *  - a variable whose declaration ends at its `;`, before the `#define` if `volatile`, after it if `bool` or
    *    `volatile`: from the first `bool` (a `bool` after the `#define`) or `volatile` keyword of its declaration before
    *    its name, else the declaration's first type word, to the `;`;
    *  - any other variable: from the declaration's first type word to just after its name. */
  def legacyItems(idx: CIndex, uri: Predef.String): Vector[Predef.String] = {
    import org.sireum.hamr.codegen.common.parsers.c.{CDirectiveKind, CTokenKind}
    val cs = idx.source.cis
    val n = cs.size.toLong
    def ch(i: Long): Char = cs(Z(i)).value.toChar
    def space(c: Char): Boolean = c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == '\u000B'
    val toks = idx.tokens.tokens.elements.toVector
    def keyword(t: org.sireum.hamr.codegen.common.parsers.c.CToken, w: Predef.String): Boolean = t.kind == CTokenKind.Ident && t.text.value == w && {
      val b = t.span.offset.toLong
      val e = b + t.span.length.toLong
      (b == 0 || space(ch(b - 1))) && e < n && (space(ch(e)) || (ch(e) == '/' && e + 1 < n && (ch(e + 1) == '/' || ch(e + 1) == '*')))
    }
    val defineAt: Long = idx.directives.directives.elements.filter(_.kind == CDirectiveKind.Define).map(_.span.offset.toLong).find { o =>
      o + 7 < n && (o == 0 || " \t\n\r\f".contains(ch(o - 1))) && (0 until 7).forall(k => ch(o + k) == "#define".charAt(k)) &&
        " \t\n\r\f/".contains(ch(o + 7))
    }.getOrElse(n)
    def prefix(from: Long, until: Long) = toks.filter(t => from <= t.span.offset.toLong && t.span.offset.toLong < until)
    val notTypeWords = scala.collection.immutable.Set("static", "extern", "inline", "__inline", "__inline__", "_Noreturn", "register",
      "_Thread_local", "__thread", "const", "__extension__", "__attribute__", "__attribute")
    def firstTypeWord(from: Long, until: Long): Long = {
      var d = 0
      for (t <- prefix(from, until)) {
        val x = t.text.value
        if (t.kind == CTokenKind.Punct && x == "(") d += 1
        else if (t.kind == CTokenKind.Punct && x == ")") d -= 1
        else if (d == 0 && !(t.kind == CTokenKind.Ident && notTypeWords.contains(x))) return t.span.offset.toLong
      }
      from
    }
    def pos(b: Long, close: Long): Predef.String =
      s"${esc(uri).replace("|", "\\p")}|${idx.source.lineOf(Z(b))}|${idx.source.columnOf(Z(b))}|${idx.source.lineOf(Z(close))}|${idx.source.columnOf(Z(close))}|$b|${close - b}"
    val r = Vector.newBuilder[Predef.String]
    var declStart = -1L
    var fallback = 0L
    for (s <- idx.items.elements) {
      val (from, name) = (s.span.offset.toLong, s.nameSpan.offset.toLong)
      if (s.kind == CSymbolKind.Function && s.isDefinition.value && s.bodySpanOpt.nonEmpty) {
        val b = prefix(from, name).find(t => keyword(t, "bool") || keyword(t, "void")).map(_.span.offset.toLong).getOrElse(firstTypeWord(from, name))
        r += s"M\t${s.name}\t${pos(b, (s.bodySpanOpt.get.offset + s.bodySpanOpt.get.length).toLong - 1)}"
      } else if (s.kind == CSymbolKind.Global) {
        if (from != declStart) {
          declStart = from
          fallback = firstTypeWord(from, name)
        }
        val pre = prefix(declStart, name)
        val tt = s.typeText.value
        val isVolatile = s.qualifiers.elements.exists(_.value == "volatile")
        val isBool = tt == "bool" || tt.startsWith("bool ") || tt == "volatile bool" || tt.startsWith("volatile bool ")
        val semi = (s.span.offset + s.span.length).toLong - 1
        val beforeDefine = from < defineAt
        if (semi >= 0 && semi < n && ch(semi) == ';' && ((beforeDefine && isVolatile) || (!beforeDefine && (isBool || isVolatile)))) {
          val w = if (!beforeDefine && isBool) pre.find(keyword(_, "bool")) else pre.find(keyword(_, "volatile"))
          r += s"V\t${s.name}\t${pos(w.map(_.span.offset.toLong).getOrElse(fallback), semi)}"
        } else r += s"V\t${s.name}\t${pos(fallback, (s.nameSpan.offset + s.nameSpan.length).toLong)}"
      }
    }
    r.result()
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

  /** the old scanner's frozen file for `src` (an input of the baseline) */
  def frozen(src: Predef.String): CContainers.CFile = frozenOpt(src).getOrElse(sys.error(s"not read in the baseline: ${src.take(40)}"))

  /** compares `f` (with the text `src`, an input of the baseline) with the old scanner's frozen file for it */
  def compare(f: Os.Path, src: Predef.String, add: (Predef.String, Predef.String) => Unit,
              tamper: CContainers.CFile => CContainers.CFile = (c: CContainers.CFile) => c): Unit =
    compareWith(f, frozen(src), add, tamper)

  /** the inputs of the tampering negatives (each also in the baseline, so that its old values are frozen) */
  val negativeInputs: Vector[(Predef.String, Predef.String)] = Vector(
    ("qualified_proto.c", "#define X 0\nvolatile void *f(void);\nvolatile void *f(void) { return 0; }\n"),
    ("proto_drop.c", "#define X 0\nvoid helper(void);\nvoid other(void) {\n}\nvoid helper(void) {\n}\n"),
    ("proto_adjacent.c", "#define X 0\nvoid f(void);\nvoid f(void) {}\nvoid g(void) {}\n"),
    ("literal_brace.c", "#define X 0\nvoid f(void) { (void)\"}\"; }\nvoid g(void) {}\n"))

  // ---------------------------------------------------------------------- Phase 9: the frozen baseline (§8 step 8)




  /** the categories of Phase 4's comparison of the projection of `f` against `old`, with their counts */
  def categories(f: Os.Path, old: CContainers.CFile, tamper: CContainers.CFile => CContainers.CFile = (c: CContainers.CFile) => c): scala.collection.immutable.Map[Predef.String, Int] = {
    val m = scala.collection.mutable.TreeMap[Predef.String, Int]()
    compareWith(f, old, (k, _) => m(k) = m.getOrElse(k, 0) + 1, tamper)
    m.toMap
  }


  /** the baseline's frozen counts (`approved.md`): its inputs, those the old scanner read, and their serialized lines; a
    * baseline that lost an input, or a record, no longer has them */
  val frozenInputs: Int = 1055
  val frozenRead: Int = 1040
  val frozenLines: Int = 2808

  /** tampered projections the replay must reject: each item dropped in turn, the first function or variable renamed,
    * its position moved (its offset alone, and coherently: the first and the last item starting at their next token,
    * the offset, length, line, and column updated together, Codex p9c 2), and the second item replaced by a copy of the
    * first and the last by a copy of the first (Codex p9c 1). C3's fields, never read, are not compared, so tampering
    * them is not a difference. */
  def tamperings(cf: CContainers.CFile, idx: CIndex): Vector[CContainers.CFile] = {
    val items = cf.items.elements.toVector
    def at(k: Int, x: CContainers.CItem): CContainers.CFile = CContainers.CFile(items = ISZ(items.updated(k, x): _*))
    def moved(x: Position): Position = posR(posS(x).split("\\|", -1).updated(5, (x.offset.toLong + 1).toString).mkString("|"))
    items.indices.map(k => CContainers.CFile(items = ISZ(items.patch(k, Nil, 1): _*))).toVector ++
      (if (items.isEmpty) Vector() else Vector(items(0) match {
        case m: CContainers.CMethod => at(0, m(identifier = String("renamed")))
        case v: CContainers.CField => at(0, v(identifier = String("renamed")))
        case x => at(0, x)
      }, items(0) match {
        case m: CContainers.CMethod => at(0, m(pos = moved(m.pos)))
        case v: CContainers.CField => at(0, v(pos = moved(v.pos)))
        case x => at(0, x)
      })) ++
      // (coherent: a start at the next token after the item's, its end kept)
      (for (k <- Vector(0, items.size - 1).distinct if items.nonEmpty;
            t <- idx.tokens.tokens.elements.find(t => t.span.offset > items(k).pos.offset && t.span.offset < items(k).pos.offset + items(k).pos.length)) yield {
        val x = items(k).pos
        val b = t.span.offset
        val q = FlatPos(uriOpt = x.uriOpt, beginLine32 = conversions.Z.toU32(idx.source.lineOf(b)), beginColumn32 = conversions.Z.toU32(idx.source.columnOf(b)),
          endLine32 = conversions.Z.toU32(x.endLine), endColumn32 = conversions.Z.toU32(x.endColumn), offset32 = conversions.Z.toU32(b),
          length32 = conversions.Z.toU32(x.offset + x.length - b))
        items(k) match {
          case m: CContainers.CMethod => at(k, m(pos = q))
          case v: CContainers.CField => at(k, v(pos = q))
          case y => at(k, y)
        }
      }) ++
      (if (items.size >= 2) Vector(at(1, items(0)), at(items.size - 1, items(0))) else Vector())
  }

  /** Replays the baseline in `dir` (each input placed under `tmp`): the failures, and the counts of inputs, of those the
    * old scanner read, and of their serialized lines. The manifest and the old values must both be there, with unique
    * ids, the same ids, file names, and outcomes, and the frozen counts; every input must match its hash and give
    * exactly its approved categories with their counts, its old values reading back to the same records (or, rejected
    * by the old scanner, be projected without an exception); the tamperings of the fixtures and the negatives' inputs
    * must each change the categories. */
  def replay(dir: Os.Path, tmp: Os.Path): (Vector[Predef.String], Int, Int, Int) = {
    if (!(dir / "manifest.tsv").exists || !(dir / "old-values.txt").exists)
      return (Vector(s"the baseline at $dir lacks its manifest or its old values"), 0, 0, 0)
    val olds = readOld(dir / "old-values.txt")
    val rows = (dir / "manifest.tsv").read.value.split("\n").drop(1).filter(_.nonEmpty).map(_.split("\t", -1)).toVector
    var fails = Vector[Predef.String]()
    val ids = rows.map(_(0))
    if (ids.distinct.size != ids.size) fails :+= "the manifest repeats an id"
    if (ids.toSet != olds.keySet) fails :+= s"the manifest and the old values differ in ids: ${((ids.toSet -- olds.keySet) ++ (olds.keySet -- ids.toSet)).take(5)}"
    var read = 0
    var lines = 0
    for (a <- rows if olds.contains(a(0))) {
      val (id, sha, name, outcome) = (a(0), a(1), unesc(a(2)), a(3))
      val old = olds(id)
      if (old.file != name || (if (old.read) "read" else "rejected") != outcome) fails :+= s"$id: the manifest and the old values differ"
      val text = (dir / "inputs" / s"$id.c.txt").read.value
      if (sha256(text) != sha) fails :+= s"$id: the input differs from its hash"
      val d = tmp / id
      d.mkdirAll()
      val f = d / name
      f.writeOver(String(text))
      if (old.read) {
        read += 1
        lines += old.lines.size
        val cats = try {
          val cf = deserialize(old.lines)
          if (serialize(cf) != old.lines) fails :+= s"$id: its old values do not read back to the same records"
          categories(f, cf)
        } catch { case e: Throwable => scala.collection.immutable.Map(s"an exception: $e" -> 1) }
        if (cats != old.approved) {
          val diff = (cats.keySet ++ old.approved.keySet).filter(k => cats.get(k) != old.approved.get(k)).take(4)
          fails :+= s"$id ($name): ${diff.map(k => s"$k ${old.approved.getOrElse(k, 0)} -> ${cats.getOrElse(k, 0)}").mkString("; ")}"
        }
      } else {
        try robust(f)
        catch { case e: Throwable => fails :+= s"$id: the projection throws on what the old scanner rejected: $e" }
      }
    }
    if (rows.size != frozenInputs || read != frozenRead || lines != frozenLines)
      fails :+= s"${rows.size} inputs, $read read, $lines lines; frozen: $frozenInputs, $frozenRead, $frozenLines"
    // (the replay detects tampering: the fixtures' and the negatives' projections, tampered, against their frozen values)
    for ((name, src) <- fixtures.map(x => (x._1, x._2)) ++ negativeInputs) {
      val id = idOf(src)
      olds.get(id) match {
        case scala.Some(old) if old.read =>
          val d = tmp / s"negative-$id"
          d.mkdirAll()
          val f = d / name
          f.writeOver(String(src))
          val o = deserialize(old.lines)
          val (ridx, nw) = robust(f)
          for ((t, k) <- tamperings(nw, ridx).zipWithIndex)
            if (categories(f, o, _ => t) == old.approved) fails :+= s"$name: tampering $k not detected"
        case _ => fails :+= s"$name: not read in the baseline"
      }
    }
    (fails, rows.size, read, lines)
  }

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
      // the replay (Phase 9 step 2): every baseline input, projected, gives exactly its approved categories against the
      // old scanner's frozen file; a damaged baseline fails
      val bdir = baselineDir
      assert(bdir.exists, s"no baseline at $bdir")
      locally {
        val tmp = Os.tempDir()
        try {
          val (fails, rows, read, lines) = replay(bdir, tmp / "replay")
          println(s"[creplay] $rows inputs; the old scanner read $read ($lines lines); ${fails.size} failures")
          for (x <- fails.take(20)) println(s"[creplay]   $x")
          assert(fails.isEmpty)
          def broken(name: Predef.String, damage: Os.Path => Unit): Unit = {
            val d = tmp / name.replace(' ', '-')
            bdir.copyOverTo(d)
            damage(d)
            assert(replay(d, tmp / s"${name.replace(' ', '-')}-replay")._1.nonEmpty, s"a baseline with $name replays")
          }
          val firstRead = (bdir / "manifest.tsv").read.value.split("\n").find(_.split("\t", -1).lift(3).contains("read")).get
          val firstId = firstRead.split("\t")(0)
          def dropRow(d: Os.Path): Unit =
            (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.split("\n").filter(_ != firstRead).mkString("", "\n", "\n")))
          def dropOld(d: Os.Path): Unit = {
            val ls = (d / "old-values.txt").read.value.split("\n").toVector
            val k = ls.indexWhere(_.startsWith(s"# $firstId\t"))
            val e = ls.indexWhere(_.startsWith("# "), k + 1)
            (d / "old-values.txt").writeOver(String((ls.take(k) ++ (if (e < 0) Vector() else ls.drop(e))).mkString("", "\n", "\n")))
          }
          broken("no manifest", d => (d / "manifest.tsv").remove())
          broken("no old values", d => (d / "old-values.txt").remove())
          broken("a row dropped", dropRow)
          broken("a record dropped", dropOld)
          broken("a row and its record dropped", d => { dropRow(d); dropOld(d) })
          broken("an outcome changed", d => (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.replace(firstRead, firstRead.replace("\tread\t", "\trejected\t")))))
        } finally tmp.removeAll()
      }
    }

    * - {
      val dir = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((name, src, allowed) <- fixtures) {
        val f = dir / name
        f.writeOver(String(src))
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
        compare(f, src, (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })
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
      val src = negativeInputs(0)._2
      f.writeOver(String(src))
      val got = scala.collection.mutable.TreeSet[Predef.String]()
      compare(f, src, (k, _) => got += k, c => moveBegin(c, "f", src.indexOf("volatile void *f(void) {").toLong))
      assert(got.contains("method position differs"), got)
      // the prototype and a second function: dropping the second from the projection is a difference
      val f2 = dir / "proto_drop.c"
      f2.writeOver(String(negativeInputs(1)._2))
      val got2 = scala.collection.mutable.TreeSet[Predef.String]()
      compare(f2, negativeInputs(1)._2, (k, _) => got2 += k, c => CContainers.CFile(items = c.items.filter {
        case m: CContainers.CMethod => m.identifier.value != "helper"
        case _ => true
      }))
      assert(got2.contains("method missing"), got2)
      // Codex p4c 7: the prototype right before its definition excuses no missing definition
      val f3 = dir / "proto_adjacent.c"
      f3.writeOver(String(negativeInputs(2)._2))
      val got3 = scala.collection.mutable.TreeSet[Predef.String]()
      compare(f3, negativeInputs(2)._2, (k, _) => got3 += k, c => CContainers.CFile(items = c.items.filter {
        case m: CContainers.CMethod => m.identifier.value != "f"
        case _ => true
      }))
      assert(got3.contains("method missing"), got3)
      // and a brace in a literal excuses no projected end past the body
      val f4 = dir / "literal_brace.c"
      val src4 = negativeInputs(3)._2
      f4.writeOver(String(src4))
      val got4 = scala.collection.mutable.TreeSet[Predef.String]()
      compare(f4, src4, (k, _) => got4 += k, c => CContainers.CFile(items = c.items.map {
        case m: CContainers.CMethod if m.identifier.value == "f" =>
          val end = Z(src4.lastIndexOf("}").toLong)
          m(pos = org.sireum.message.FlatPos(uriOpt = m.pos.uriOpt, beginLine32 = conversions.Z.toU32(m.pos.beginLine),
            beginColumn32 = conversions.Z.toU32(m.pos.beginColumn), endLine32 = conversions.Z.toU32(3),
            endColumn32 = conversions.Z.toU32(16), offset32 = conversions.Z.toU32(m.pos.offset),
            length32 = conversions.Z.toU32(end - m.pos.offset)))
        case x => x
      }))
      assert(got4.contains("method position differs"), got4)
      // nor a projected end line that is not where its offset is (Codex p4d 9)
      val got5 = scala.collection.mutable.TreeSet[Predef.String]()
      compare(f4, src4, (k, _) => got5 += k, c => CContainers.CFile(items = c.items.map {
        case m: CContainers.CMethod if m.identifier.value == "f" =>
          m(pos = org.sireum.message.FlatPos(uriOpt = m.pos.uriOpt, beginLine32 = conversions.Z.toU32(m.pos.beginLine),
            beginColumn32 = conversions.Z.toU32(m.pos.beginColumn), endLine32 = conversions.Z.toU32(999),
            endColumn32 = conversions.Z.toU32(m.pos.endColumn), offset32 = conversions.Z.toU32(m.pos.offset),
            length32 = conversions.Z.toU32(m.pos.length)))
        case x => x
      }))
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
  }
}

/** the frozen baseline of the old C scanner and its line formats, shared with `CParserCorpusTest` and
  * `CParserSpikeTest`, whose checks of the old scanner's names read it (DC7) */
object CReporterParityTest {

  /** the frozen baseline of the old scanner (`RobustParsers-phase9-c-plan.md`, DC4): `manifest.tsv`,
    * `inputs/<id>.c.txt`, `old-values.txt`, `approved.md` */
  val baselineDir: Os.Path = TestUtil.getRootDirectory(classOf[CReporterParityTest]) / "resources" / "c-baseline"

  def sha256(s: Predef.String): Predef.String =
    java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")).map(b => f"$b%02x").mkString

  /** a field of the baseline's line formats: a tab, a newline, a carriage return, and a backslash escaped */
  def esc(s: Predef.String): Predef.String = s.flatMap {
    case '\\' => "\\\\" case '\t' => "\\t" case '\n' => "\\n" case '\r' => "\\r" case c => c.toString
  }

  def unesc(s: Predef.String): Predef.String = {
    val b = new java.lang.StringBuilder
    var i = 0
    while (i < s.length) {
      if (s.charAt(i) == '\\' && i + 1 < s.length) {
        b.append(s.charAt(i + 1) match { case 't' => '\t' case 'n' => '\n' case 'r' => '\r' case c => c })
        i += 2
      } else { b.append(s.charAt(i)); i += 1 }
    }
    b.toString
  }

  /** a position as `uri|beginLine|beginColumn|endLine|endColumn|offset|length` (`-` for no uri) */
  def posS(x: Position): Predef.String =
    s"${if (x.uriOpt.isEmpty.value) "-" else esc(x.uriOpt.get.value).replace("|", "\\p")}|${x.beginLine}|${x.beginColumn}|${x.endLine}|${x.endColumn}|${x.offset}|${x.length}"

  def posR(s: Predef.String): Position = {
    val a = s.split("\\|", -1)
    def u(k: Int): U32 = conversions.Z.toU32(Z(a(k).toLong))
    FlatPos(uriOpt = if (a(0) == "-") None() else Some(String(unesc(a(0).replace("\\p", "|")))), beginLine32 = u(1),
      beginColumn32 = u(2), endLine32 = u(3), endColumn32 = u(4), offset32 = u(5), length32 = u(6))
  }

  /** The old scanner's `CFile` as the baseline holds it, completely, one line per item in its order: `M` a function (name, return type,
    * position), `V` a variable (name, type, whether `volatile`, position). The baseline's writer (the Phase 9 generator,
    * archived with the old scanner) wrote it; the replay checks that each frozen file is written back to the same lines. */
  def serialize(cf: CContainers.CFile): Vector[Predef.String] = cf.items.elements.toVector.map {
    case m: CContainers.CMethod => Vector("M", esc(m.identifier.value), esc(m.returnType.value), posS(m.pos)).mkString("\t")
    case v: CContainers.CField => Vector("V", esc(v.identifier.value), esc(v.typ.value), v.isVolatile.toString, posS(v.pos)).mkString("\t")
    case x => sys.error(s"an item the baseline format does not know: $x")
  }

  /** `serialize`'s inverse */
  def deserialize(ls: Vector[Predef.String]): CContainers.CFile = CContainers.CFile(items = ISZ(ls.map { l =>
    val a = l.split("\t", -1)
    def b(x: Predef.String): B = x match { case "true" => T case "false" => F case _ => sys.error(s"not a B: $x") }
    a(0) match {
      case "M" if a.length == 4 => CContainers.CMethod(identifier = String(unesc(a(1))), returnType = String(unesc(a(2))), pos = posR(a(3))): CContainers.CItem
      case "V" if a.length == 5 => CContainers.CField(identifier = String(unesc(a(1))), typ = String(unesc(a(2))), isVolatile = b(a(3)), pos = posR(a(4))): CContainers.CItem
      case _ => sys.error(s"not a record: $l")
    }
  }: _*))

  def idOf(text: Predef.String): Predef.String = sha256(text).take(16)

  /** the baseline's old values: by id, the file, whether the old scanner read it, its serialized file, the approved
    * categories with their counts, and its error */
  case class BOld(file: Predef.String, read: Boolean, lines: Vector[Predef.String], approved: scala.collection.immutable.Map[Predef.String, Int], error: Predef.String)

  def readOld(f: Os.Path): scala.collection.immutable.Map[Predef.String, BOld] = {
    val r = scala.collection.mutable.LinkedHashMap[Predef.String, BOld]()
    var cur = ""
    for (line <- f.read.value.split("\n") if line.nonEmpty) {
      if (line.startsWith("# ")) {
        val a = line.drop(2).split("\t", -1)
        cur = a(0)
        r(cur) = BOld(unesc(a(1)), a(2) == "read", Vector(), scala.collection.immutable.Map(), "")
      } else if (line.startsWith("A\t")) {
        val a = line.split("\t", -1)
        r(cur) = r(cur).copy(approved = r(cur).approved + (unesc(a(1)) -> a(2).toInt))
      } else if (line.startsWith("E\t")) r(cur) = r(cur).copy(error = unesc(line.drop(2)))
      else r(cur) = r(cur).copy(lines = r(cur).lines :+ line)
    }
    r.toMap
  }

  /** the old scanner's frozen files, by input id */
  lazy val frozenOlds: scala.collection.immutable.Map[Predef.String, BOld] = readOld(baselineDir / "old-values.txt")

  /** the old scanner's frozen file for the text `src`, if the baseline has it and the old scanner read it */
  def frozenOpt(src: Predef.String): scala.Option[CContainers.CFile] = frozenOlds.get(idOf(src)) match {
    case scala.Some(o) if o.read => scala.Some(deserialize(o.lines))
    case _ => scala.None
  }
}
