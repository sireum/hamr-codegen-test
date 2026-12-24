package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.xml._
import org.sireum.hamr.codegen.common.parsers.json._
import org.sireum.hamr.codegen.common.parsers.toml._
import org.sireum.hamr.codegen.common.parsers.rosmsg._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite
import scala.collection.immutable.{Map => SMap, Set => SSet}

/** Phase 6 step 6 (`RobustParsers-phase6-plan.md`): recovery and limits for the XML, JSON, TOML, and ROS 2 interface
  * parsers. Criterion 1 (no crash under a seeded fuzz test of at least 1,000 mutations per format), criterion 3
  * (damage inside the envelope keeps every other item exactly, spans shifted by the edit; damage outside it ends,
  * stays lossless, is reported, and keeps what lies before it; token grids), criterion 6 (round trip with Unicode,
  * NUL, a BOM, CRLF, and UTF-8 re-encoding of the corpus), the nesting limits, and criterion 9 (scaling, AIR
  * included).
  *
  * Items, per format (what the comparisons keep): XML: each element's start tag (name, attributes with their values
  * and spans) and its extent (span, end tag, uncertainty), and each comment, PI, CDATA section, declaration, and
  * DOCTYPE; text runs are not items (a damaged tag's text joins them). JSON: each value (kind, key and its span, span;
  * a container's opener and extent separately). TOML: each key/value pair (key as written and its span, value kind
  * and span; a container value's extent separately, and each array element) and each header. ROS 2: each entry. */
class DataParserRecoveryTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** An indexed item: what it is (`desc`), its extent (`start`, `end`, code points), the positions it pins (`pos`),
    * what it is attributed to (`attr`: an element's or value's container is not compared, a TOML key's table and an
    * entry's section are, unless the format excuses it), its `group` (a TOML key's header, an entry's section), whether
    * recovery left it uncertain, the offsets of its own opener and closer (`delims`, for a container), and its parent's
    * extent (`parent`, an XML element's or a JSON value's container; (-1, -1) at the top level or where not tracked),
    * and the extent of the element or container it belongs to (`extent`: a start tag's element, a JSON opener's
    * container), whose recovery its uncertainty may report. */
  case class Item(desc: Predef.String, start: Long, end: Long, pos: Vector[Long], attr: Predef.String, group: Long,
                  uncertain: Boolean, delims: SSet[Long], parent: (Long, Long) = (-1L, -1L),
                  extent: (Long, Long) = (-1L, -1L))

  case class Tok(offset: Long, length: Long, kind: Predef.String) {
    def end: Long = offset + length
  }

  /** a parse: its items, tokens (no empty ones), the lossless check ("" or where the tiling fails), the structural
    * check ("" or what is wrong), its error count, and its source */
  case class Parsed(items: Vector[Item], toks: Vector[Tok], lossless: Predef.String, invariant: Predef.String,
                    errors: Int, msgs: Vector[Predef.String], st: SourceText, text: Predef.String) {
    lazy val lines: Array[Predef.String] = text.split("\n", -1)

    /** the text of line `line` (1-based), "" past the end */
    def line(line: Long): Predef.String = if (line >= 1 && line <= lines.length) lines((line - 1).toInt).trim else ""
  }

  def opt[T](o: org.sireum.Option[T]): Vector[T] = if (o.isEmpty.value) Vector() else Vector(o.get)

  def sp(o: Long, l: Long): Span = Span(Z(o), Z(l))

  trait Fmt {
    def name: Predef.String

    def parse(text: Predef.String): Parsed

    /** the items an edit of token `t` may change beyond those whose extent holds it (the format's envelope) */
    def excused(p: Parsed, t: Tok): SSet[Int]

    /** whether an edit of `t` may change `it`'s attribution */
    def reattributes(p: Parsed, t: Tok, it: Item): Boolean

    /** the parents (their starts, in `p`) an edit of `t` may give `it` without the parser flagging it (the format's
      * envelope; its positions must still match); empty if none (Codex p6d #3: where it may go, not only whether) */
    def reparents(p: Parsed, t: Tok, it: Item): Seq[Long] = Seq()
  }

  def L(z: Z): Long = z.toLong

  def tiling(spans: Seq[Span], size: Z): Predef.String = {
    var pos = 0L
    for (sp <- spans.filter(x => L(x.length) > 0).sortBy(_.offset.toLong)) {
      if (sp.offset.toLong != pos) return s"at ${sp.offset}: expected $pos"
      pos = sp.offset.toLong + sp.length.toLong
    }
    if (pos != size.toLong) s"covered to $pos of $size" else ""
  }

  def inRange(x: Span, size: Z): Boolean = L(x.offset) >= 0 && L(x.length) >= 0 && L(x.offset) + L(x.length) <= L(size)

  /** whether `it`'s extent holds the edit `[o, o + l)` (an insertion, `l` 0: strictly inside it) */
  def holds(it: Item, o: Long, l: Long): Boolean = it.start < o + l && it.end > o || (l == 0 && it.start < o && it.end > o)

  def toksOf(spans: Seq[(Span, Predef.String)]): Vector[Tok] =
    spans.filter(x => L(x._1.length) > 0).map(x => Tok(L(x._1.offset), L(x._1.length), x._2)).toVector

  def done(items: Vector[Item], toks: Vector[Tok], tile: Predef.String, bad: Vector[Predef.String], r: Reporter,
           st: SourceText, text: Predef.String): Parsed =
    Parsed(items, toks, tile, bad.mkString(", "), L(r.errors.size).toInt, r.errors.elements.map(_.text.value).toVector, st, text)

  /** the items whose `start` is on line `line` (1-based) */
  def onLine(p: Parsed, line: Long): SSet[Int] =
    p.items.indices.filter(k => L(p.st.lineOf(Z(p.items(k).start))) == line).toSet

  /** descendants of the containers whose own opener is at `o`: items within their extent */
  def openedAt(p: Parsed, o: Long): SSet[Int] = {
    val cs = p.items.filter(_.delims.contains(o))
    p.items.indices.filter(k => cs.exists(c => p.items(k).start >= c.start && p.items(k).end <= c.end)).toSet
  }

  object XmlF extends Fmt {
    val name = "xml"

    def parse(text: Predef.String): Parsed = {
      val r = Reporter.create
      val st = SourceText.create(None(), String(text))
      val idx = XmlSyntax.parse(st, r)
      val items = Vector.newBuilder[Item]
      var bad = Vector[Predef.String]()
      for (nd <- idx.nodes.elements) {
        if (!inRange(nd.span, st.size) || L(nd.parent) >= L(nd.id)) bad :+= s"node ${nd.id}"
        // (a parent contains its child, Codex p6d #3)
        if (L(nd.parent) >= 0 && !(L(idx.nodes(nd.parent).span.offset) <= L(nd.span.offset) && L(nd.span.end) <= L(idx.nodes(nd.parent).span.end)))
          bad :+= s"node ${nd.id} outside its parent"
        val par: (Long, Long) = if (L(nd.parent) >= 0) (L(idx.nodes(nd.parent).span.offset), L(idx.nodes(nd.parent).span.end)) else (-1L, -1L)
        if (nd.kind == XmlNodeKind.Element) {
          val as = nd.attributes.elements.map(a => idx.attributes(a))
          items += Item(desc = s"tag ${nd.name} ${as.map(a => s"${a.name}=${a.value}").mkString(" ")}",
            start = L(nd.startTagSpan.offset), end = L(nd.startTagSpan.end),
            pos = Vector(L(nd.nameSpan.offset), L(nd.nameSpan.end), L(nd.startTagSpan.end)) ++
              as.flatMap(a => Vector(L(a.nameSpan.offset)) ++ opt(a.rawSpanOpt).map(x => L(x.end))),
            attr = "", group = -1, uncertain = nd.uncertain.value, delims = SSet(), parent = par,
            extent = (L(nd.span.offset), L(nd.span.end)))
          items += Item(desc = s"extent ${nd.name}", start = L(nd.span.offset), end = L(nd.span.end),
            pos = Vector(L(nd.span.offset), L(nd.span.end)) ++ opt(nd.endTagSpanOpt).map(x => L(x.offset)),
            attr = "", group = -1, uncertain = nd.uncertain.value, delims = SSet(), parent = par,
            extent = (L(nd.span.offset), L(nd.span.end)))
        } else if (nd.kind != XmlNodeKind.Text) {
          items += Item(desc = s"${nd.kind} ${nd.name} ${nd.value}", start = L(nd.span.offset), end = L(nd.span.end),
            pos = Vector(L(nd.span.offset), L(nd.span.end)), attr = "", group = -1, uncertain = nd.uncertain.value,
            delims = SSet(), parent = par)
        }
      }
      for (a <- idx.attributes.elements if L(a.element) < 0 || L(a.element) >= L(idx.nodes.size)) bad :+= s"attribute ${a.id}"
      done(items.result(), toksOf(idx.tokens.tokens.elements.map(t => (t.span, t.kind.toString))),
        tiling(idx.tokens.tokens.elements.map(_.span) ++ idx.tokens.trivia.elements.map(_.span), st.size), bad, r, st, text)
    }

    def excused(p: Parsed, t: Tok): SSet[Int] = SSet()

    def reattributes(p: Parsed, t: Tok, it: Item): Boolean = false

    /** a start tag destroyed (its `<` or its name edited, not an attribute): its element is gone, and its direct
      * children are read in its parent (Codex p6c #3: only they; what is under its intact child elements keeps its
      * parents; p6d #3: in that parent only, the top level (-1) for the root) */
    override def reparents(p: Parsed, t: Tok, it: Item): Seq[Long] =
      p.items.filter(e => e.desc.startsWith("tag ") && (t.offset == e.start || (t.offset >= e.pos(0) && t.end <= e.pos(1))) &&
        it.parent == e.extent).map(_.parent._1)
  }

  object JsonF {
    /** the starts of the containers of `p` whose extent holds `[o, e)` */
    def holding(p: Parsed, o: Long, e: Long): Seq[Long] =
      p.items.filter(c => c.desc.startsWith("extent ") && c.extent._1 <= o && c.extent._2 >= e).map(_.extent._1)
  }

  case class JsonF(mode: JsonMode.Type) extends Fmt {
    val name = s"json-$mode"

    def parse(text: Predef.String): Parsed = {
      val r = Reporter.create
      val st = SourceText.create(None(), String(text))
      val idx = JsonSyntax.parse(st, mode, r)
      val items = Vector.newBuilder[Item]
      var bad = Vector[Predef.String]()
      for (v <- idx.values.elements) {
        if (!inRange(v.span, st.size) || L(v.parent) >= L(v.id)) bad :+= s"value ${v.id}"
        // (a container contains its member or element, key included, Codex p6d #3)
        val vStart = opt(v.keySpanOpt).headOption.map(k => L(k.offset)).getOrElse(L(v.span.offset))
        if (L(v.parent) >= 0 && !(L(idx.values(v.parent).span.offset) <= vStart && L(v.span.end) <= L(idx.values(v.parent).span.end)))
          bad :+= s"value ${v.id} outside its parent"
        val ks = opt(v.keySpanOpt)
        val key = ks.map(k => idx.source.text(k).value).mkString
        val keyPos = ks.flatMap(k => Vector(L(k.offset), L(k.end)))
        val start = ks.headOption.map(k => L(k.offset)).getOrElse(L(v.span.offset))
        val par: (Long, Long) = if (L(v.parent) >= 0) (L(idx.values(v.parent).span.offset), L(idx.values(v.parent).span.end)) else (-1L, -1L)
        if (v.kind == JsonValueKind.Object || v.kind == JsonValueKind.Array) {
          items += Item(desc = s"open ${v.kind} $key", start = start, end = L(v.span.offset) + 1,
            pos = keyPos :+ L(v.span.offset), attr = "", group = -1, uncertain = v.uncertain.value, delims = SSet(), parent = par,
            extent = (L(v.span.offset), L(v.span.end)))
          items += Item(desc = s"extent ${v.kind}", start = L(v.span.offset), end = L(v.span.end),
            pos = Vector(L(v.span.offset), L(v.span.end)), attr = "", group = -1, uncertain = v.uncertain.value,
            delims = SSet(L(v.span.offset)), parent = par, extent = (L(v.span.offset), L(v.span.end)))
        } else {
          items += Item(desc = s"${v.kind} $key ${idx.source.text(v.span)}", start = start, end = L(v.span.end),
            pos = keyPos ++ Vector(L(v.span.offset), L(v.span.end)), attr = "", group = -1, uncertain = v.uncertain.value,
            delims = SSet(), parent = par)
        }
      }
      val n = L(idx.values.size)
      for (k <- idx.values.indices if L(idx.firstChild(k)) >= n || L(idx.nextSibling(k)) >= n) bad :+= s"links $k"
      done(items.result(), toksOf(idx.tokens.tokens.elements.map(t => (t.span, t.kind.toString))),
        tiling(idx.tokens.tokens.elements.map(_.span) ++ idx.tokens.trivia.elements.map(_.span), st.size), bad, r, st, text)
    }

    def excused(p: Parsed, t: Tok): SSet[Int] = openedAt(p, t.offset)


    def reattributes(p: Parsed, t: Tok, it: Item): Boolean = false

    /** an opener or closer lost or added: the next closer closes another container than the one it closed (a parent
      * early), so what follows may be read in another container (the AADL grids' rule for a lost `{`, Phase 5); only
      * what was in a container holding the edit (Codex p6c #3: members of intact later containers keep their parents),
      * and only into a container holding it (p6d #3: not an unrelated, already closed one) */
    override def reparents(p: Parsed, t: Tok, it: Item): Seq[Long] =
      if ((t.kind == "LBrace" || t.kind == "LBracket" || t.kind == "RBrace" || t.kind == "RBracket") && it.start > t.offset &&
        it.parent._1 >= 0 && it.parent._1 <= t.offset && it.parent._2 >= t.end) JsonF.holding(p, t.offset, t.end)
      else Seq()
  }

  object TomlF extends Fmt {
    val name = "toml"

    def parse(text: Predef.String): Parsed = {
      val r = Reporter.create
      val st = SourceText.create(None(), String(text))
      val idx = TomlSyntax.parse(st, r)
      val items = Vector.newBuilder[Item]
      var bad = Vector[Predef.String]()
      def isContainer(v: TomlValue): Boolean = v.kind == TomlValueKind.Array || v.kind == TomlValueKind.InlineTable
      for (k <- idx.keys.elements) {
        if (L(k.value) < 0 || L(k.value) >= L(idx.values.size) || !inRange(k.keySpan, st.size)) bad :+= s"key ${k.id}"
        else {
          val v = idx.values(k.value)
          items += Item(desc = s"key ${idx.source.text(k.keySpan)} ${v.kind}", start = L(k.keySpan.offset),
            end = if (isContainer(v)) L(v.span.offset) + 1 else L(v.span.end),
            pos = Vector(L(k.keySpan.offset), L(k.keySpan.end), L(v.span.offset)) ++
              (if (isContainer(v)) Vector() else Vector(L(v.span.end))),
            attr = k.path.elements.mkString("."), group = L(k.header), uncertain = false, delims = SSet())
        }
      }
      for (v <- idx.values.elements) {
        if (!inRange(v.span, st.size) || L(v.parent) >= L(v.id)) bad :+= s"value ${v.id}"
        if (isContainer(v)) {
          items += Item(desc = s"extent ${v.kind}", start = L(v.span.offset), end = L(v.span.end),
            pos = Vector(L(v.span.offset), L(v.span.end)), attr = "", group = -1, uncertain = v.uncertain.value,
            delims = SSet(L(v.span.offset)))
        }
        if (L(v.parent) >= 0 && idx.values(v.parent).kind == TomlValueKind.Array && !isContainer(v)) {
          items += Item(desc = s"element ${v.kind} ${idx.source.text(v.span)}", start = L(v.span.offset), end = L(v.span.end),
            pos = Vector(L(v.span.offset), L(v.span.end)), attr = "", group = -1, uncertain = false, delims = SSet())
        }
      }
      for (h <- idx.headers.elements) {
        items += Item(desc = s"header ${idx.source.text(h.span)}", start = L(h.span.offset), end = L(h.span.end),
          pos = Vector(L(h.span.offset), L(h.span.end), L(h.keySpan.offset)), attr = h.path.elements.mkString("."),
          group = L(h.id), uncertain = false, delims = SSet())
      }
      done(items.result(), toksOf(idx.tokens.elements.map(t => (t.span, t.kind.toString))),
        tiling(idx.tokens.elements.map(_.span) ++ idx.trivia.elements.map(_.span), st.size), bad, r, st, text)
    }

    /** TOML's envelope is a line: damage in a line may lose what starts on it; a newline lost joins the next line to
      * this one (what starts on it is read as damage). A container's later lines (a multi-line array's elements) are
      * excused only when the edit destroys its boundary: the edit is before it on its line (its key, its `=`, the newline
      * before it), or is its opener. Damage inside the container (an element) excuses no other line's elements. */
    def excused(p: Parsed, t: Tok): SSet[Int] = {
      val line = L(p.st.lineOf(Z(t.offset)))
      val lines: SSet[Int] = onLine(p, line) ++ (if (t.kind == "Newline") onLine(p, line + 1) else SSet())
      val broken = lines.map(p.items(_)).filter(c => c.delims.nonEmpty && (t.offset < c.start || c.delims.contains(t.offset)))
      lines ++ p.items.indices.filter(k => broken.exists(c => p.items(k).start >= c.start && p.items(k).end <= c.end)) ++
        openedAt(p, t.offset)
    }

    /** a header damaged, or joined to the line before it (the newline before it lost): the keys under it may be read
      * in another table */
    def reattributes(p: Parsed, t: Tok, it: Item): Boolean = {
      val line = L(p.st.lineOf(Z(t.offset)))
      val hs = p.items.filter(h => h.desc.startsWith("header ") &&
        ((h.start <= t.offset && h.end >= t.end) || (t.kind == "Newline" && L(p.st.lineOf(Z(h.start))) == line + 1)))
      hs.exists(h => it.group == h.group)
    }
  }

  case class RosF(kind: RosInterfaceKind.Type) extends Fmt {
    val name = s"ros-$kind"

    def parse(text: Predef.String): Parsed = {
      val r = Reporter.create
      val st = SourceText.create(None(), String(text))
      val idx = RosInterface.parse(st, kind, r)
      var bad = Vector[Predef.String]()
      val items = idx.entries.elements.map { e =>
        if (!inRange(e.lineSpan, st.size)) bad :+= s"entry ${e.id}"
        Item(desc = s"${if (e.isConstant.value) "constant" else "field"} ${e.typeText} ${e.name} ${opt(e.valueSpanOpt).map(v => idx.source.text(v).value).mkString}",
          start = L(e.lineSpan.offset), end = L(e.lineSpan.end),
          pos = Vector(L(e.typeSpan.offset), L(e.nameSpan.offset), L(e.lineSpan.end)) ++ opt(e.valueSpanOpt).map(v => L(v.offset)),
          attr = s"section ${e.section}", group = L(e.section), uncertain = false, delims = SSet())
      }.toVector
      done(items, toksOf(idx.tokens.elements.map(t => (t.span, t.kind.toString))),
        tiling(idx.tokens.elements.map(_.span) ++ idx.trivia.elements.map(_.span), st.size), bad, r, st, text)
    }

    /** a line at a time: a newline lost joins the next line's entry to this one's */
    def excused(p: Parsed, t: Tok): SSet[Int] =
      if (t.kind == "Newline") onLine(p, L(p.st.lineOf(Z(t.offset)))) ++ onLine(p, L(p.st.lineOf(Z(t.offset))) + 1)
      else SSet()

    /** a separator lost or damaged, or joined to the line next to it (a newline lost): the later entries are in another
      * section */
    def reattributes(p: Parsed, t: Tok, it: Item): Boolean = {
      val line = L(p.st.lineOf(Z(t.offset)))
      it.start > t.offset && (t.kind == "Separator" || (t.kind == "Newline" && (p.line(line) == "---" || p.line(line + 1) == "---")))
    }
  }

  def cpLen(s: Predef.String): Long = s.codePointCount(0, s.length).toLong

  def cpReplace(s: Predef.String, cpOffset: Long, cpLength: Long, by: Predef.String): Predef.String = {
    val b = s.offsetByCodePoints(0, cpOffset.toInt)
    val e = s.offsetByCodePoints(b, cpLength.toInt)
    s.substring(0, b) + by + s.substring(e)
  }

  /** The items of `orig` an edit at `[o, o + l)` (by `repl`) must keep, missing or changed in `edited`: those not
    * holding the edit nor `excused`, with their positions shifted, the same description, and the same attribution
    * unless the format excuses it; and either the same parent (shifted) and not newly uncertain, or flagged uncertain
    * with a parent whose extent holds the edit (an element or container recovery closed: which of its children are its
    * own is not known, and the parser says so). A parent change the parser does not flag is a failure, unless the new
    * parent is one the format's envelope (`reparent`) names, or (Codex p6d #3) a container the parser flags (one
    * recovery made or closed) whose extent holds the edit, or a container with no counterpart in `orig` (made by
    * recovery or by the edit's own text) that the parser flags or whose extent holds the edit. An intact container
    * of `orig` the edit is not in (an earlier, closed sibling) is never a valid new parent. */
  def compare(f: Fmt, orig: Parsed, edited: Parsed, o: Long, l: Long, repl: Predef.String, excused: SSet[Int],
              reattr: Item => Boolean, reparent: Item => Seq[Long] = _ => Seq()): Vector[Predef.String] = {
    val shift = cpLen(repl) - l
    def mapped(p: Long): Long = if (p >= o + l && (l > 0 || p > o)) p + shift else p
    val have = edited.items.groupBy(i => (i.desc, i.pos))
    val editEnd = o + cpLen(repl)
    // (the edited containers by start, with their extents and whether the parser flags them; the original containers'
    // starts, shifted)
    val containers: scala.collection.immutable.Map[Long, ((Long, Long), Boolean)] =
      edited.items.filter(c => c.extent._1 >= 0).map(c => c.extent._1 -> (c.extent, c.uncertain)).toMap
    val origStarts: scala.collection.immutable.Set[Long] = orig.items.filter(_.extent._1 >= 0).map(c => mapped(c.extent._1)).toSet
    var r = Vector[Predef.String]()
    for (k <- orig.items.indices if !excused.contains(k) && !holds(orig.items(k), o, l) && !orig.items(k).uncertain) {
      val it = orig.items(k)
      val parent = if (it.parent._1 < 0) -1L else mapped(it.parent._1)
      def holdsEdit(x: (Long, Long)): Boolean = x._1 >= 0 && x._1 <= editEnd && x._2 >= o
      // (the original structure decides, not the candidate's own parent, Codex p6c #3: an item's parent or uncertainty
      // may change only where its original parent's extent, or its own element's or container's, holds the edit)
      val origParent = (if (it.parent._1 < 0) -1L else mapped(it.parent._1), if (it.parent._2 < 0) -1L else mapped(it.parent._2))
      val origExtent = (if (it.extent._1 < 0) -1L else mapped(it.extent._1), if (it.extent._2 < 0) -1L else mapped(it.extent._2))
      val affected = holdsEdit(origParent) || holdsEdit(origExtent)
      val dests = reparent(it).map(mapped)
      def validDest(x: Long): Boolean = dests.contains(x) || containers.get(x).exists { case (ext, flag) =>
        val made = !origStarts.contains(x)
        (flag && (made || holdsEdit(ext))) || (made && holdsEdit(ext))
      }
      def parentOk(c: Item): Boolean =
        if (c.parent._1 == parent) !c.uncertain || affected
        else affected && (c.uncertain || validDest(c.parent._1))
      have.get((it.desc, it.pos.map(mapped))) match {
        case scala.Some(cands) =>
          if (!cands.exists(c => parentOk(c) && (c.attr == it.attr || reattr(it)))) {
            val c = cands.head
            r :+= s"${it.desc} at ${it.start}: " + (if (!parentOk(c)) s"${if (c.uncertain) "uncertain" else "certain"}, parent at ${c.parent._1}, not $parent" else s"attributed to ${c.attr}, not ${it.attr}")
          }
        case _ => r :+= s"${it.desc} at ${it.start}: lost or moved"
      }
    }
    r
  }

  /** Negative checks of the comparison (Codex p6c #3, p6d #3): wrong edited records it must reject. An XML attribute
    * value edited, with an intact child element's item moved to the root, still certain; a JSON `]` deleted, with a
    * member of an intact later object moved to the root; an XML start tag's `<` deleted, with its child moved into an
    * earlier, closed sibling (not the destroyed element's parent); a JSON `}` deleted, with a member moved into an
    * intact closed object (not a container holding the edit). */
  def negatives(): Vector[Predef.String] = {
    var r = Vector[Predef.String]()
    def moved(f: Fmt, src: Predef.String, at: Long, len: Long, repl: Predef.String, which: Item => Boolean,
              root: Item => Boolean, label: Predef.String): Unit = {
      val orig = f.parse(src)
      val e = f.parse(cpReplace(src, at, len, repl))
      val to = e.items.find(root).get.extent
      assert(e.items.exists(which), label)
      val bad = e.copy(items = e.items.map(c => if (which(c)) c.copy(parent = to, uncertain = false) else c))
      val t = orig.toks.find(t => t.offset == at).get
      // (the real records pass: the rejection is the wrong parent's)
      val real = compare(f, orig, e, at, len, repl, f.excused(orig, t), it => f.reattributes(orig, t, it), it => f.reparents(orig, t, it))
      if (real.nonEmpty) r :+= s"$label: the real records fail: ${real.mkString("; ")}"
      if (compare(f, orig, bad, at, len, repl, f.excused(orig, t), it => f.reattributes(orig, t, it), it => f.reparents(orig, t, it)).isEmpty)
        r :+= s"$label: a wrong parent was accepted"
    }
    val xv = cp(xmlFixture, "\"p\" priority")
    moved(XmlF, xmlFixture, xv, 3, "!", c => c.desc.startsWith("tag program_image"), c => c.desc.startsWith("tag system"),
      "xml attribute value")
    val jb = cp(jsonFixture, "null]") + 4
    moved(JsonF(JsonMode.Strict), jsonFixture, jb, 1, "", c => c.desc.startsWith("open Array \"a\""),
      c => c.desc.startsWith("open Object") && c.parent._1 < 0, "json ]")
    val xs = "<r><z/><a><b/></a></r>"
    moved(XmlF, xs, cp(xs, "<a>"), 1, "", c => c.desc.startsWith("tag b ") || c.desc == "extent b", c => c.desc.startsWith("tag z "),
      "xml start tag, into a closed sibling")
    val js = "{\"a\":{\"b\":1},\"x\":{},\"c\":2}"
    moved(JsonF(JsonMode.Strict), js, cp(js, "1}") + 1, 1, "", c => c.desc.startsWith("Num \"c\""),
      c => c.desc.startsWith("open Object \"x\""), "json }, into a closed object")
    r
  }

  /** a grid: each token deleted, or replaced by `!`; returns the edits and their failures */
  def grid(f: Fmt, src: Predef.String): (Int, Vector[Predef.String]) = {
    val orig = f.parse(src)
    assert(orig.errors == 0 && orig.lossless == "", (f.name, orig.lossless))
    var n = 0
    var fails = Vector[Predef.String]()
    for (t <- orig.toks; repl <- Seq("", "!")) {
      val text = cpReplace(src, t.offset, t.length, repl)
      val e = f.parse(text)
      n += 1
      val where = s"${f.name}: ${t.kind} '${orig.st.text(sp(t.offset, t.length)).value.replace("\n", "\\n")}' at ${t.offset} ${if (repl == "") "deleted" else "replaced"}"
      if (e.lossless.nonEmpty || e.invariant.nonEmpty) fails :+= s"$where: ${e.lossless} ${e.invariant}"
      for (m <- compare(f, orig, e, t.offset, t.length, repl, f.excused(orig, t), it => f.reattributes(orig, t, it),
        it => f.reparents(orig, t, it)))
        fails :+= s"$where: $m"
    }
    (n, fails)
  }

  /** damage inserted at `at` (strictly inside one item): reported, lossless, and every item not holding it kept */
  def inside(f: Fmt, src: Predef.String, at: Long, damage: Predef.String, msg: Predef.String): Vector[Predef.String] = {
    val orig = f.parse(src)
    val text = cpReplace(src, at, 0, damage)
    val e = f.parse(text)
    val where = s"${f.name}: '${damage.take(20).replace("\n", "\\n")}' at $at"
    var r = Vector[Predef.String]()
    if (e.lossless.nonEmpty || e.invariant.nonEmpty) r :+= s"$where: ${e.lossless} ${e.invariant}"
    if (e.errors == 0 && msg != "-") r :+= s"$where: no error"
    else if (msg.nonEmpty && msg != "-" && !e.msgs.exists(_.contains(msg))) r :+= s"$where: no '$msg' among ${e.msgs.take(3).mkString("; ")}"
    // (an opener or closer in JSON damage: what follows may be read in another container, as in the grids)
    val reparent: Item => Seq[Long] = it =>
      if (f.isInstanceOf[JsonF] && damage.exists(c => "{}[]".contains(c)) && it.start >= at) JsonF.holding(orig, at, at) else Seq()
    r ++ compare(f, orig, e, at, 0, damage, SSet(), _ => false, reparent).map(m => s"$where: $m")
  }

  def cp(s: Predef.String, sub: Predef.String, from: Int = 0): Long = {
    val j = s.indexOf(sub, from)
    assert(j >= 0, sub)
    s.codePointCount(0, j).toLong
  }

  val xmlFixture: Predef.String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<!DOCTYPE system>
      |<!-- Do not edit this file as it will be overwritten if HAMR codegen is rerun -->
      |<system xmlns:x="urn:x">
      |  <memory_region name="m" size="0x1000" />
      |  <protection_domain name="p" priority="1">
      |    <program_image path="p.elf" />
      |    <!-- BEGIN MARKER k -->
      |    <map mr="m" vaddr="0x1" perms='rw' setvar_vaddr="v" />
      |    <!-- END MARKER k -->
      |    <x:e a='1'>text &amp; more<![CDATA[c]]><?pi d?></x:e>
      |  </protection_domain>
      |  <channel>
      |    <end pd="p" id="0" />
      |  </channel>
      |</system>
      |""".stripMargin

  val jsonFixture: Predef.String =
    """{
      |  "_comment": "Do not edit this file as it will be overwritten if HAMR codegen is rerun",
      |  "name": "x",
      |  "n": -1.5e3,
      |  "flags": [true, false, null],
      |  "nested": {"a": [1, {"b": "c"}], "e": {}},
      |  "s": "esc \" \\ \\u00e9 é",
      |  "last": 0
      |}
      |""".stripMargin

  val jsoncFixture: Predef.String =
    """// colcon-style settings
      |{
      |  /* block */ "names": {
      |    "pkg": {"cmake-args": ["-DX=1",]}, // trailing comma
      |  },
      |}
      |""".stripMargin

  val tomlFixture: Predef.String =
    """# Do not edit this file as it will be overwritten if HAMR codegen is rerun
      |title = "t"
      |[package]
      |name = "p"
      |version = "0.1.0"
      |
      |[dependencies]
      |log = "0.4"
      |sel4 = { git = "https://x", features = ["a"], optional = true }
      |data = { path = "../data" }
      |# BEGIN MARKER R2U2
      |r2u2_core = "=4.2.4"
      |# END MARKER R2U2
      |
      |[dependencies.serde]
      |version = "1"
      |features = [
      |  "derive",  # one
      |  "std",
      |]
      |
      |[[bin]]
      |name = "a"
      |x.y = 1979-05-27T07:32:00Z
      |'lit' = '''
      |ml'''
      |nums = [0x1F, 1_000, 6.5e-3, inf]
      |""".stripMargin

  val rosFixture: Predef.String =
    """# Do not edit this file as it will be overwritten if HAMR codegen is rerun
      |# doc of a
      |int32 a
      |string<=10 s "d"  # trailing
      |uint8 K=1
      |pkg/T[<=3] t
      |---
      |float64[] xs [1.0, 2.0]
      |string EMPTY=
      |---
      |bool done
      |""".stripMargin

  val formats: Seq[(Fmt, Predef.String)] = Seq(XmlF -> xmlFixture, JsonF(JsonMode.Strict) -> jsonFixture,
    JsonF(JsonMode.Jsonc) -> jsoncFixture, TomlF -> tomlFixture, RosF(RosInterfaceKind.Action) -> rosFixture)

  def read(f: java.io.File): Predef.String = new Predef.String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8")

  def corpus(exts: Seq[Predef.String], max: Int): Vector[Predef.String] = corpusFiles(exts, max).map(read)

  /** the corpus files (resources only) whose names end with one of `exts`, smaller than `max` bytes, sorted */
  def corpusFiles(exts: Seq[Predef.String], max: Long): Vector[java.io.File] = {
    val files = scala.collection.mutable.ArrayBuffer[java.io.File]()
    val skip = scala.collection.immutable.Set(".git", "target", "build", "install", "log", "out", "CMakeFiles", "slang-build", ".idea")
    val seen = scala.collection.mutable.HashSet[Predef.String]()
    def rec(d: java.io.File): Unit = if (seen.add(d.getCanonicalPath)) {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) { if (!skip.contains(e.getName)) rec(e) }
        else if (exts.exists(x => e.getName.endsWith(x)) && e.length() < max) files += e
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value))
    files.toVector
  }

  val tests = Tests {

    * - {
      // criterion 1: a seeded fuzz of each format, at least 1,000 mutations each (truncations, deletions, insertions
      // of delimiters, Unicode, and NUL) over the fixtures and corpus files; every mutation parses, stays lossless, and
      // keeps the index's links and spans in range
      val rnd = new scala.util.Random(20261223L)
      val common = Vector("\u0000", "\ufeff", "\u00e9", "\ud83d\ude00", "\r", "\r\n", "\n", " ", "\t", "\"", "'", "\\")
      val inserts: SMap[Predef.String, Vector[Predef.String]] = SMap(
        "xml" -> Vector("<", ">", "/>", "</", "</a>", "<a>", "<!--", "-->", "<![CDATA[", "]]>", "<?", "?>", "<!DOCTYPE x [",
          "]", "&", "&amp;", "&#", "&#x41;", ";", "=", "xmlns:p='u'", "p:", ":", "<?xml version='1.0'?>"),
        "json" -> Vector("{", "}", "[", "]", ":", ",", "\"a\":", "true", "nul", "-", "1e", "0.", "\\u", "\\uD800", "//", "/*",
          "*/", "#", "\"_comment\":"),
        "toml" -> Vector("[", "]", "[[", "]]", "{", "}", "=", ",", ".", "#", "\"\"\"", "'''", "a = ", "0x", "1979-", "T",
          ":", "inf", "\\u", "_", "[a]\n", "[[a]]\n"),
        "ros" -> Vector("---\n", "#", "=", "[", "]", "[<=", "<=", "/", "pkg/", "int32 ", "string ", "A", "_", "-1"))
      def seeds(f: Fmt, fixture: Predef.String): Vector[Predef.String] = {
        val exts = f.name match {
          case "xml" => Seq(".xml", ".system")
          case n if n.startsWith("json") => Seq(".json", "colcon.meta")
          case "toml" => Seq(".toml")
          case _ => Seq(".msg", ".srv", ".action")
        }
        fixture +: corpus(exts, 8000).take(20)
      }
      var total = 0
      for ((f, fixture) <- formats) {
        val sample = seeds(f, fixture)
        val ins = inserts(f.name.takeWhile(_ != '-')) ++ common
        var n = 0
        var crashes = Vector[Predef.String]()
        var bad = Vector[Predef.String]()
        val t0 = System.nanoTime
        val per = 1000 / sample.size + 1
        for (text <- sample; _ <- 0 until per) {
          val len = cpLen(text)
          val m: Predef.String = rnd.nextInt(3) match {
            case 0 => text.substring(0, text.offsetByCodePoints(0, rnd.nextInt(len.toInt + 1)))
            case 1 if len > 0 =>
              val at = rnd.nextInt(len.toInt)
              cpReplace(text, at, math.min(1 + rnd.nextInt(8), len - at), "")
            case _ => cpReplace(text, rnd.nextInt(len.toInt + 1), 0, ins(rnd.nextInt(ins.size)))
          }
          n += 1
          try {
            val p = f.parse(m)
            if (p.lossless.nonEmpty || p.invariant.nonEmpty) bad :+= s"${p.lossless} ${p.invariant}"
          } catch {
            case scala.util.control.NonFatal(e) => crashes :+= s"$e ${e.getStackTrace.take(4).mkString(" ")}"
            case e: StackOverflowError => crashes :+= s"$e"
          }
        }
        total += n
        println(s"[datarecovery] fuzz ${f.name}: mutations=$n over ${sample.size} files, crashes=${crashes.size}, bad=${bad.size}, ${(System.nanoTime - t0) / 1000000} ms")
        for (c <- crashes.take(5)) println(s"[datarecovery] CRASH $c")
        for (c <- bad.take(5)) println(s"[datarecovery] BAD $c")
        assert(n >= 1000 && crashes.isEmpty && bad.isEmpty, f.name)
      }
      assert(total >= 5000)
    }

    * - {
      // criterion 3, grids: each token of a fixture with every construct is deleted, or replaced by `!`. The result is
      // lossless and parses; every item not holding the edited token is kept exactly (spans
      // shifted), not uncertain, and attributed as before. Excused by the envelopes: a container's members when its
      // opener is lost (JSON, TOML), the next line's items when a newline is lost (TOML, ROS 2), and the table or
      // section of what follows a damaged header (TOML) or separator (ROS 2)
      var all = negatives()
      for (x <- all) println(s"[datarecovery]   NEGATIVE $x")
      for ((f, src) <- formats) {
        val (n, fails) = grid(f, src)
        println(s"[datarecovery] grid ${f.name}: $n edits, ${fails.size} failures")
        for (x <- fails.take(15)) println(s"[datarecovery]   $x")
        all ++= fails
      }
      assert(all.isEmpty)
    }

    * - {
      // criterion 3, inside the envelope: lexically closed damage inside one item, a missing or extra delimiter the
      // item's boundary bounds, excessive nesting, and an equal-length edit; every other item kept exactly
      var fails = Vector[Predef.String]()
      // XML: inside `protection_domain`'s content (after `<program_image … />`), and inside `<map …>`'s start tag
      val xc = cp(xmlFixture, "\n    <!-- BEGIN")
      for ((d, m) <- Seq("</nope>" -> "closes no open element", "a < b & c" -> "bare", "<open>" -> "not closed",
        "<d>" * 300 + "</d>" * 299 -> "not closed", "<b x='1' x='2'/>" -> "Duplicate", "&#0;" -> "does not allow"))
        fails ++= inside(XmlF, xmlFixture, xc, d, m)
      val xt = cp(xmlFixture, " vaddr=\"0x1\"")
      for ((d, m) <- Seq(" !" -> "Unexpected", " =" -> "attribute name", " q" -> "no value", " r=1" -> "without quotes"))
        fails ++= inside(XmlF, xmlFixture, xt, d, m)
      // JSON: inside `nested`'s object, after its `{`
      val jc = cp(jsonFixture, " \"e\": {}")
      for ((d, m) <- Seq("!!, " -> "", "], " -> "closes nothing", ",, " -> "Expected a key", "{\"x\": 1, " -> "Expected a key",
        "\"k\": " + "[" * 100 + " " -> "Not closed before a member", "\"k\": " + "[" * 300 + "]" * 300 + ", " -> "-",
        "\"k\" 1, " -> "Expected ':'", "\"k\": [1 2], " -> "Expected ','", ": 1, " -> "Expected a key", "\"k\": \"x\": 1}, " -> "Expected '{'"))
        fails ++= inside(JsonF(JsonMode.Strict), jsonFixture, jc, d, m)
      // TOML: inside `name = "p"`, after `=`
      val tc = cp(tomlFixture, " \"p\"")
      for ((d, m) <- Seq(" !" -> "", " ]" -> "", " {a=1" -> "Unclosed inline table", " [1, 2\n" -> "Unclosed array",
        " " + "[" * 300 -> "too deep", " 1979-13-45" -> "Not a TOML value", " \"\\q\"" -> "invalid escape", " [1, !, 2]" -> "Expected a value"))
        fails ++= inside(TomlF, tomlFixture, tc, d, m)
      // ROS 2: inside `int32 a`, after the type
      val rc = cp(rosFixture, "int32 a") + 5
      for ((d, m) <- Seq(" !x" -> "field name", "[" -> "malformed type", "[0]" -> "malformed type", " a = " -> "upper case", "<=" -> "malformed type"))
        fails ++= inside(RosF(RosInterfaceKind.Action), rosFixture, rc, d, m)
      // equal-length edits: an attribute's `=`, a JSON `:`, a TOML `=`, a ROS 2 constant's `=` each made `!`
      def same(f: Fmt, src: Predef.String, at: Long): Unit = {
        val o = f.parse(src)
        val e = f.parse(cpReplace(src, at, 1, "!"))
        if (e.errors == 0 || e.lossless.nonEmpty) fails :+= s"${f.name}: equal-length edit at $at"
        fails ++= compare(f, o, e, at, 1, "!", SSet(), _ => false)
      }
      same(XmlF, xmlFixture, cp(xmlFixture, "=\"0x1\""))
      same(JsonF(JsonMode.Strict), jsonFixture, cp(jsonFixture, ": -1.5e3"))
      same(TomlF, tomlFixture, cp(tomlFixture, "= \"0.1.0\""))
      same(RosF(RosInterfaceKind.Action), rosFixture, cp(rosFixture, "=1"))
      for (x <- fails.take(20)) println(s"[datarecovery] inside: $x")
      assert(fails.isEmpty)
    }

    * - {
      // criterion 3, outside the envelope: damage that runs to the end of the input (an unterminated comment, CDATA
      // section, attribute value, block comment, multi-line string) inserted before one item. The parser ends, the
      // tokens stay lossless, the damage is reported, the items wholly before it are intact, none after it survives
      // as exact, and the containers it was in are uncertain
      def outside(f: Fmt, src: Predef.String, at: Long, damage: Predef.String, drop: Char, msg: Predef.String): Vector[Predef.String] = {
        val orig = f.parse(src)
        // (the later closers of the damage's kind removed, so nothing after can close it)
        val tail = src.substring(src.offsetByCodePoints(0, at.toInt)).filter(_ != drop)
        val text = src.substring(0, src.offsetByCodePoints(0, at.toInt)) + damage + tail
        val e = f.parse(text)
        val where = s"${f.name}: '$damage' at $at"
        var r = Vector[Predef.String]()
        if (e.lossless.nonEmpty || e.invariant.nonEmpty) r :+= s"$where: ${e.lossless} ${e.invariant}"
        if (!e.msgs.exists(_.contains(msg))) r :+= s"$where: no '$msg' among ${e.msgs.take(3).mkString("; ")}"
        val have = e.items.groupBy(i => (i.desc, i.pos))
        for (it <- orig.items if it.end <= at && !have.contains((it.desc, it.pos))) r :+= s"$where: ${it.desc} before the damage lost"
        for (it <- e.items if it.start > at && !it.uncertain && !it.desc.startsWith("extent")) r :+= s"$where: ${it.desc} after the damage reported"
        for (it <- e.items if it.desc.startsWith("extent") && it.start < at && it.end > at && !it.uncertain) r :+= s"$where: ${it.desc} holding the damage not uncertain"
        r
      }
      var fails = Vector[Predef.String]()
      val xa = cp(xmlFixture, "    <map")
      fails ++= outside(XmlF, xmlFixture, xa, "<!-- ", '>', "Unterminated comment")
      fails ++= outside(XmlF, xmlFixture, xa, "<![CDATA[ ", '>', "Unterminated CDATA")
      fails ++= outside(XmlF, xmlFixture, xa, "<z q=\"", '"', "Unterminated attribute value")
      fails ++= outside(XmlF, xmlFixture, xa, "<?pi ", '>', "Unterminated processing instruction")
      fails ++= outside(JsonF(JsonMode.Jsonc), jsoncFixture, cp(jsoncFixture, "\"pkg\""), "/* ", '/', "Unterminated block comment")
      fails ++= outside(JsonF(JsonMode.Strict), jsonFixture, cp(jsonFixture, "\"s\""), "/* ", '/', "Unterminated block comment")
      fails ++= outside(TomlF, tomlFixture, cp(tomlFixture, "log ="), "m = \"\"\"", '"', "Unterminated multi-line string")
      fails ++= outside(TomlF, tomlFixture, cp(tomlFixture, "log ="), "m = '''", '\'', "Unterminated multi-line string")
      for (x <- fails.take(20)) println(s"[datarecovery] outside: $x")
      assert(fails.isEmpty)
      // ROS 2 has nothing that spans lines: an unterminated quote affects its own line only
      val r = RosF(RosInterfaceKind.Action)
      val bad = inside(r, rosFixture, cp(rosFixture, "\"d\""), "\"", "")
      assert(bad.isEmpty || bad.forall(!_.contains("lost")), bad)
    }

    * - {
      // criterion 6: the round trip of tokens and trivia reproduces the input exactly, with Unicode, NUL, a BOM, CRLF,
      // a bare CR, unterminated constructs, and EOF trivia; every corpus file of each format re-encodes to its bytes
      val extras = Seq("\ufeff", "\u0000", "\ud83d\ude00", "e\u0301", "\r\n", "\r", "  \t")
      def roundTrip(f: Fmt, text: Predef.String): Predef.String = {
        val p = f.parse(text)
        if (p.lossless.nonEmpty) s"${f.name}: ${p.lossless}" else ""
      }
      var fails = Vector[Predef.String]()
      for ((f, src) <- formats; x <- extras) {
        val variants = Seq(x + src, src.replace("\n", "\r\n"), src + x, src.substring(0, src.length / 2) + x,
          src.replace("\"", "\"" + x), src.replace("=", "=" + x))
        for (v <- variants) {
          val m = roundTrip(f, v)
          if (m.nonEmpty) fails :+= m
          // the concatenated slices re-encode to the input's UTF-8 bytes
          val p = f.parse(v)
          val spans = (p.toks.map(t => (t.offset, t.length)) ++ triviaOf(f, v)).sortBy(_._1)
          val back = spans.map(s => p.st.text(sp(s._1, s._2)).value).mkString
          if (!java.util.Arrays.equals(back.getBytes("UTF-8"), v.getBytes("UTF-8"))) fails :+= s"${f.name}: bytes differ"
        }
      }
      // the corpus: every file's bytes
      var files = 0
      for ((f, exts) <- Seq[(Fmt, Seq[Predef.String])](XmlF -> Seq(".xml"), JsonF(JsonMode.Strict) -> Seq(".json"),
        TomlF -> Seq(".toml"), RosF(RosInterfaceKind.Message) -> Seq(".msg")); file <- corpusFiles(exts, 2000000)) {
        files += 1
        val text = read(file)
        val p = f.parse(text)
        val spans = (p.toks.map(t => (t.offset, t.length)) ++ triviaOf(f, text)).sortBy(_._1)
        val back = spans.map(s => p.st.text(sp(s._1, s._2)).value).mkString
        if (back != text) fails :+= s"${f.name}: a corpus file does not round-trip"
      }
      println(s"[datarecovery] round trip: ${formats.size * extras.size * 6} variants, $files corpus files, ${fails.size} failures")
      for (x <- fails.take(10)) println(s"[datarecovery]   $x")
      assert(files > 1000 && fails.isEmpty)
    }

    * - {
      // nesting limits and criterion 9: deep nesting and long sequences parse in time linear in their size, without
      // recursion; the lookups (`children`, `pointer`, `cargoDependencies`, `fields`) are linear too; the largest AIR
      // file's parse rate is recorded
      def time(f: () => Unit): Long = {
        f()
        (1 to 5).map { _ =>
          val t0 = System.nanoTime
          f()
          System.nanoTime - t0
        }.min
      }
      def scales(label: Predef.String, gen: Int => Predef.String, run: Predef.String => Any): Unit = {
        val s1 = gen(2000)
        val s8 = gen(16000)
        val t1 = time(() => run(s1))
        val t8 = time(() => run(s8))
        val r = t8.toDouble / math.max(t1, 1)
        println(f"[datarecovery] scaling $label: 2000 ${t1 / 1000}us, 16000 ${t8 / 1000}us, ratio $r%.1f")
        // (8 times the size: linear takes 8 times as long, quadratic 64; 24 leaves room for a loaded machine)
        assert(t8 < t1 * 24 + 5000000, s"$label: 8 times the size took $r times as long (linear: 8)")
      }
      def xml(s: Predef.String): XmlIndex = XmlSyntax.parse(SourceText.create(None(), String(s)), Reporter.create)
      def json(s: Predef.String): JsonIndex = JsonSyntax.parse(SourceText.create(None(), String(s)), JsonMode.Strict, Reporter.create)
      def toml(s: Predef.String): TomlIndex = TomlSyntax.parse(SourceText.create(None(), String(s)), Reporter.create)
      def ros(s: Predef.String): RosInterfaceIndex = RosInterface.parse(SourceText.create(None(), String(s)), RosInterfaceKind.Message, Reporter.create)
      scales("xml siblings", k => "<r>" + (0 until k).map(i => s"<e a='$i'>t&amp;$i</e>").mkString + "</r>", s => xml(s))
      scales("xml depth", k => "<d>" * k + "</d>" * k, s => xml(s))
      scales("xml unclosed", k => "<r>" + "<d>" * k + "</r>", s => xml(s))
      scales("xml mismatched end tags", k => "<r>" + "<d>" * k + "</x>" * k + "</r>", s => xml(s))
      scales("xml attributes", k => "<r " + (0 until k).map(i => s"a$i='$i'").mkString(" ") + "/>", s => xml(s))
      scales("xml children lookup", k => "<r>" + "<e/>" * k + "</r>", s => { val i = xml(s); i.children(i.rootElement); i.path(String("r/e")) })
      scales("json array", k => "[" + (0 until k).map(i => s"{\"k$i\": [$i, \"s\"]}").mkString(",") + "]", s => json(s))
      scales("json depth", k => "[" * k + "]" * k, s => json(s))
      scales("json unclosed", k => "{\"a\": " + "[" * k, s => json(s))
      scales("json mismatched closers", k => "[" + "{" * k + "]" * k, s => json(s))
      scales("json children and pointer", k => "[" + (0 until k).map(_.toString).mkString(",") + "]",
        s => { val i = json(s); i.children(i.roots(0)); i.pointer(String(s"/${s.length / 8}")) })
      scales("toml keys", k => (0 until k).map(i => s"k$i = \"v$i\" # c\n").mkString, s => toml(s))
      scales("toml tables", k => (0 until k).map(i => s"[t$i]\na = $i\n").mkString, s => toml(s))
      scales("toml arrays of tables", k => (0 until k).map(i => s"[[t]]\na = $i\n").mkString, s => toml(s))
      scales("toml long array", k => "a = [" + (0 until k).map(i => s"$i").mkString(",\n") + "]\n", s => toml(s))
      scales("toml unclosed arrays", k => (0 until k).map(i => s"a$i = [1, 2\n").mkString, s => toml(s))
      scales("toml cargo dependencies", k => "[dependencies]\n" + (0 until k).map(i => s"d$i = { version = \"1\", features = [\"f\"] }\n").mkString,
        s => toml(s).cargoDependencies)
      scales("ros fields", k => (0 until k).map(i => s"# doc\nint32 f$i 0\n").mkString, s => { val i = ros(s); i.fields(0); i.constants })
      // repeated lookups on a built index (Codex p6b #16): N lookups, timed apart from the parse
      def lookups[I](label: Predef.String, build: Int => I, run: (I, Int) => Unit): Unit = {
        val (i1, i8) = (build(2000), build(16000))
        val t1 = time(() => run(i1, 2000))
        val t8 = time(() => run(i8, 16000))
        val r = t8.toDouble / math.max(t1, 1)
        println(f"[datarecovery] scaling $label: 2000 ${t1 / 1000}us, 16000 ${t8 / 1000}us, ratio $r%.1f")
        assert(t8 < t1 * 24 + 5000000, s"$label: 8 times the lookups took $r times as long (linear: 8)")
      }
      lookups[XmlIndex]("xml elements(name) lookups", k => xml("<r>" + (0 until k).map(i => s"<e$i/>").mkString + "</r>"),
        (i, k) => for (j <- 0 until k) assert(i.elements(String(s"e$j")).size == 1))
      lookups[TomlIndex]("toml value(path) lookups", k => toml((0 until k).map(i => s"k$i = $i\n").mkString),
        (i, k) => for (j <- 0 until k) assert(i.value(String(s"k$j")).size == 1))
      lookups[JsonIndex]("json member lookups", k => json("{" + (0 until k).map(i => s"\"k$i\": $i").mkString(",") + "}"),
        (i, k) => for (j <- 0 until k) assert(i.member(i.roots(0), String(s"k$j")).size == 1))
      // (ROS 2 `field(name)`, Codex p6d #8: N distinct fields, N queries; a name in several sections, in their order)
      lookups[RosInterfaceIndex]("ros field(name) lookups", k => ros((0 until k).map(i => s"int32 f$i\n").mkString),
        (i, k) => for (j <- 0 until k) assert(i.field(String(s"f$j")).size == 1))
      val rsv = RosInterface.parse(SourceText.create(None(), String("int32 a\nint32 b\n---\nint32 a\n---\nint32 a\n")), RosInterfaceKind.Action, Reporter.create)
      assert(rsv.field(String("a")).elements.map(e => L(e.section)) == Seq(0L, 1L, 2L))
      // distinct positional markers closed in reverse order (Codex p6b #14: the shared marker scanner)
      val phrase = " - additions within these tags will be preserved when re-running Codegen"
      scales("toml positional markers", k => ((0 until k) ++ (0 until k).reverse).map(i => s"# M$i$phrase\n").mkString, s => {
        val i = toml(s)
        assert(L(i.markers.size) * 2 == s.count(_ == '\n'))
      })
      // the MSD projection (Codex p6b #15): many memory regions, many maps
      def msd(s: Predef.String): Any = org.sireum.hamr.codegen.microkit.plugins.reporting.MsdLegacyProjection.project(xml(s), Os.cwd, Reporter.create)
      scales("msd memory regions", k => "<system>" + (0 until k).map(i => s"<memory_region name='m$i' size='0x1000'/>").mkString + "</system>", s => msd(s))
      scales("msd maps", k => "<system><protection_domain name='a' domain='d'><program_image path='a.elf'/>" +
        (0 until k).map(i => s"<map mr='m$i' vaddr='0x$i' perms='rw'/>").mkString + "</protection_domain></system>", s => msd(s))
      // the MSD projection on deep nesting (Codex p6b #1): no recursion
      val deepMsd = "<system>" + "<protection_domain name='p' domain='d'><program_image path='p.elf'/>" * 100000 + "</protection_domain>" * 100000 + "</system>"
      msd(deepMsd)
      // deep values parse whole, no stack overflow; TOML's nesting limit is reported
      // the data nesting limit (§4; owner, 2026-12-23): beyond `maxDataNesting` (10,000) the content is skipped to its
      // matching closer, reported, as one recovered region; a larger limit reads 200,000 levels whole, without recursion
      val (dx, dj) = ("<d>" * 200000 + "</d>" * 200000 + "<!--after-->", "[[" + "[" * 200000 + "]" * 200000 + ", 1]]")
      val xr = Reporter.create
      val xd = XmlSyntax.parse(SourceText.create(None(), String(dx)), xr)
      assert(L(xd.nodes.size) == 10002L && xr.errors.elements.exists(_.text.value.contains("nested too deep")) &&
        xd.regions.elements.exists(r => r.reason.value == "nested too deep") && xd.nodes.elements.last.kind == XmlNodeKind.Comment)
      val jr = Reporter.create
      val jd = JsonSyntax.parse(SourceText.create(None(), String(dj)), JsonMode.Strict, jr)
      assert(jr.errors.elements.exists(_.text.value.contains("Nested too deep")) && jd.values.elements.exists(v => v.kind == JsonValueKind.Num))
      // the skip matches as the parser does (Codex p6c #1, #2, #4), with a limit of 1
      val one = org.sireum.hamr.codegen.common.parsers.ParserLimits.default(maxDataNesting = 1)
      val x1 = XmlSyntax.parseWith(SourceText.create(None(), String("<r><a><b</b><leak/></a><keep/></r>")), one, Reporter.create)
      val leak = x1.elements(String("leak"))
      assert(leak.isEmpty && x1.elements(String("keep")).size == 1 && x1.elements(String("keep"))(0).parent == x1.rootElement &&
        x1.elements(String("a"))(0).uncertain.value)
      val x2 = XmlSyntax.parseWith(SourceText.create(None(), String("<r><x><a></x><keep/></r>")), one, Reporter.create)
      assert(x2.elements(String("keep")).size == 1 && x2.elements(String("keep"))(0).parent == x2.rootElement)
      val j1 = JsonSyntax.parseWith(SourceText.create(None(), String("[{],1},2]")), JsonMode.Strict, one, Reporter.create)
      assert(!j1.values.elements.exists(v => v.kind == JsonValueKind.Num && L(v.parent) >= 0 && !v.uncertain.value &&
        j1.values(v.parent).kind == JsonValueKind.Array && L(j1.values(v.parent).span.offset) == 0L && j1.source.text(v.span).value == "1"))
      val jr3 = Reporter.create
      val j2 = JsonSyntax.parseWith(SourceText.create(None(), String("{\"a\":\"b\":1}")), JsonMode.Strict, one, jr3)
      assert(jr3.errors.elements.exists(_.text.value.contains("Nested too deep")) && j2.values.elements.count(_.kind == JsonValueKind.Object) == 2 &&
        j2.values(Z(1)).uncertain.value && L(j2.values(Z(1)).parent) == 0L && !j2.values.elements.exists(_.kind == JsonValueKind.Num))
      // (what the skipped container holds is not read into an outer one, Codex p6d #1, #2: a closer matching nothing, in
      // or out, is skipped with the content; an object missing its `{` is skipped through the `}` that closes it)
      for (src <- Seq("{\"a\":{],\"leak\":1}}", "{\"a\":\"b\":{\"leak\":1}}", "{\"a\":\"b\":{\"leak\":1},\"c\":2},\"keep\":3}")) {
        val jl = JsonSyntax.parseWith(SourceText.create(None(), String(src)), JsonMode.Strict, one, Reporter.create)
        assert(!jl.values.elements.exists(v => opt(v.keySpanOpt).exists(k => jl.source.text(k).value == "\"leak\"")), src)
        assert(!src.contains("keep") || jl.values.elements.exists(v => opt(v.keySpanOpt).exists(k => jl.source.text(k).value == "\"keep\"") &&
          L(v.parent) == 0L), src)
      }
      val big = org.sireum.hamr.codegen.common.parsers.ParserLimits.default(maxDataNesting = 300000)
      val xr2 = Reporter.create
      assert(L(XmlSyntax.parseWith(SourceText.create(None(), String(dx)), big, xr2).nodes.size) == 200001L && !xr2.hasError.value)
      val jr2 = Reporter.create
      assert(L(JsonSyntax.parseWith(SourceText.create(None(), String(dj)), JsonMode.Strict, big, jr2).values.size) == 200003L && !jr2.hasError.value)
      val tr = Reporter.create
      TomlSyntax.parse(SourceText.create(None(), String("a = " + "[" * 200000 + "]" * 200000 + "\nb = 1\n")), tr)
      assert(tr.errors.elements.exists(_.text.value.contains("too deep")))
      // AIR: the largest instance model's parse rate (DF5)
      val airs = corpusFiles(Seq("_Instance.json"), 100000000L).sortBy(-_.length).take(1)
      for (a <- airs.map(read)) {
        val s = String(a)
        val t = time(() => JsonSyntax.parse(SourceText.create(None(), s), JsonMode.Strict, Reporter.create))
        println(f"[datarecovery] AIR: ${a.length / 1000000.0}%.1f M chars in ${t / 1000000} ms (${a.length / 1000.0 / math.max(t / 1000000, 1)}%.0f k chars/ms)")
      }
    }
  }

  /** the trivia spans of `text` under format `f` (for the round trip) */
  def triviaOf(f: Fmt, text: Predef.String): Seq[(Long, Long)] = {
    val st = SourceText.create(None(), String(text))
    val r = Reporter.create
    val tv = f match {
      case XmlF => XmlSyntax.parse(st, r).tokens.trivia
      case JsonF(m) => JsonSyntax.parse(st, m, r).tokens.trivia
      case TomlF => TomlSyntax.parse(st, r).trivia
      case RosF(k) => RosInterface.parse(st, k, r).trivia
    }
    tv.elements.filter(t => L(t.span.length) > 0).map(t => (L(t.span.offset), L(t.span.length)))
  }
}
