package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.rust.{RustIndex, RustItemKind, RustItemParser, SpecForm}
import org.sireum.hamr.codegen.microkit.plugins.reporting.RustContainers._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{ReportLookup, RustLegacyProjection}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{FlatPos, Position, Reporter}
import org.sireum.test.TestSuite

/** Criterion 5 for the Rust reporter, after the Phase 9 switch-over (`RobustParsers-phase9-rust-plan.md`): the old
  * reporting scanner (`RustParser`) is deleted, and its results on Phase 3's parity corpus and the differential fixtures
  * are frozen as the baseline (`resources/rust-baseline`, DR1; its `approved.md` gives the provenance and the approved
  * differences). Parity is regression against it, by Phase 3's comparison (`RobustParsers-phase3-plan.md`): every
  * baseline input, projected by `RustLegacyProjection` over the robust index, gives what the old scanner gave (items,
  * names, map orders, fields, functions, GUMBO clause ids, positions), but for the differences the compatibility matrix
  * allows, each checked against the construct that allows it, and exactly the approved categories with their counts.
  * Every new position is also checked on its own: its line and column agree with its offset, it starts and ends where
  * the legacy extent does (D1), and a clause position is the one D2 gives from the index. Then the fixtures, each with
  * its categories, and the reporter's guarded lookups. */
class RustReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def index(f: Os.Path): RustIndex = RustItemParser.parseText(Some(f.up.relativize(f).value), f.read, Reporter.create)

  def p(x: org.sireum.message.Position): Predef.String =
    s"${x.beginLine}:${x.beginColumn}-${x.endLine}:${x.endColumn}@${x.offset}+${x.length}"

  /** Compares one file; `add(category, example)` gets every comparison, `=` for equal ones, `~` for allowed differences,
    * and anything else for a failure. */
  def compare(f: Os.Path, old: RustFile, nw: RustFile, idx: RustIndex, um: B, add: (Predef.String, Predef.String) => Unit): Unit = {
    val fs = f.value.value
    val cis = idx.source.cis
    def text(a: Int, b: Int): Predef.String = new Predef.String(cis.elements.slice(scala.math.max(0, a), scala.math.min(cis.size.toInt, b)).map(_.value.toChar).toArray)
    def lineText(l: Int): Predef.String = {
      val a = (idx.source.lineStarts(Z(l - 1))).toInt
      var b = a
      while (b < cis.size.toInt && cis(Z(b)).value != '\n') b += 1
      text(a, b)
    }
    def line(x: org.sireum.message.Position): Predef.String = {
      val l = x.beginLine.toInt
      if (l >= 1 && l <= idx.source.lineStarts.size.toInt) lineText(l) else ""
    }
    def key(i: RustItem): Predef.String = i match {
      case x: RustFn => s"fn ${x.name}"
      case x: RustStruct => s"struct ${x.name}"
      case x: RustImpl => s"impl ${x.name} ${x.genericParam}"
      case x: RustTrait => s"trait ${x.name}"
      case _: RustExtern => "extern"
      case x: RustConst => s"const ${x.name}"
      case _ => "?"
    }
    // the index's top-level function named `name` whose span holds `offset`
    def idxFn(name: Predef.String, offset: Int): scala.Option[org.sireum.hamr.codegen.common.parsers.rust.RustItem] =
      idx.allItems.elements.find(i => i.kind == RustItemKind.Fn && i.name.value == name && i.span.offset.toInt <= offset && offset < i.span.end.toInt)

    /** A new position on its own: line and column agree with the offsets; it starts at a word that starts the legacy
      * extent and ends at a `}` or `;` (D1), and holds the item's name. */
    def validNew(what: Predef.String, name: Predef.String, n: org.sireum.message.Position): Boolean = {
      val (o, e) = (n.offset.toInt, (n.offset + n.length).toInt)
      val coords = idx.source.lineOf(Z(o)) == Z(n.beginLine.toInt) && idx.source.columnOf(Z(o)) == Z(n.beginColumn.toInt) &&
        idx.source.lineOf(Z(e)) == Z(n.endLine.toInt) && idx.source.columnOf(Z(e)) == Z(n.endColumn.toInt)
      val starts = what match {
        case "fn" => Seq("pub", "open", "spec", "const", "exec", "fn")
        case "const" => Seq("pub", "const")
        case "struct" => Seq("struct")
        case "impl" => Seq("impl")
        case "trait" => Seq("trait")
        case "extern" => Seq("extern")
        case _ => Seq("")
      }
      val head = text(o, o + 8)
      val ends = e < cis.size.toInt && (cis(Z(e)).value == '}' || cis(Z(e)).value == ';')
      coords && starts.exists(w => head.startsWith(w)) && ends && text(o, e).contains(name)
    }

    def posCmp(what: Predef.String, word: Predef.String, name: Predef.String, o: org.sireum.message.Position, n: org.sireum.message.Position): Unit = {
      // (D1: a position whose line does not show its item drifted in the old scanner)
      val cal = line(o).contains(name) && line(o).contains(word)
      val oEnd = (o.offset + o.length).toInt
      if (what != "field" && !validNew(what, name, n)) add(s"$what: new position not a legacy extent", s"$fs $name new ${p(n)}")
      else if (p(o) == p(n)) add(s"= $what positions equal", "")
      else if (!cal) add(s"~ $what: old position drifted", s"$fs $name")
      else if (o.endLine.toInt == 0) add(s"~ $what: old position unfinished (a struct without braces)", s"$fs $name")
      else if (what == "extern" && line(o).contains("extern crate")) add("~ extern: the old scanner starts it at an earlier `extern crate`", fs)
      else if (o.offset == n.offset && oEnd < (n.offset + n.length).toInt && oEnd < cis.size.toInt && cis(Z(oEnd)).value == ';')
        add(s"~ $what: old scanner ended at a ';' inside it", s"$fs $name")
      else add(s"$what position differs", s"$fs $name old ${p(o)} new ${p(n)}")
    }

    def fnCmp(o: RustFn, n: RustFn): Unit = {
      posCmp("fn", "fn", o.name.value, o.pos, n.pos)
      val nItem = idxFn(n.name.value, n.pos.offset.toInt)
      for ((ob, nb, kw) <- Seq((o.requires, n.requires, "requires"), (o.ensures, n.ensures, "ensures"))) {
        val oc = ob match { case Some(b) => b.gumboClauses.elements.toVector; case _ => Vector() }
        val nc = nb match { case Some(b) => b.gumboClauses.elements.toVector; case _ => Vector() }
        val (oi, ni) = (oc.map(_.id.value.trim), nc.map(_.id.value))
        // the index's labelled entries of this function's `kw` clauses
        val entries = nItem.toVector.flatMap(_.clauses.elements.filter(_.keyword.value == kw)).flatMap(c => c.entries.elements.map(e => (c, e)))
          .filter(_._2.gumboOpt.nonEmpty)
        // what the projection must give, derived from the index on its own, whatever the old scanner gives: the entries
        // with an id comment (inside markers in a user-modifiable file), one per id comment, each at its D2 position
        val expected = {
          var lastId = -1
          entries.filter(x => !um.value || x._2.markerOpt.nonEmpty).filter { x =>
            val o = x._2.gumboOpt.get.idSpan.offset.toInt
            val keep = o != lastId
            lastId = o
            keep
          }.map(_._2)
        }
        if (ni != expected.map(_.gumboOpt.get.id.value)) add("projected clause ids not the index's", s"$fs ${o.name} $kw new $ni")
        else for ((y, e) <- nc.zip(expected)) {
          val g = e.gumboOpt.get
          if (y.pos.offset.toInt != g.idSpan.offset.toInt + 2 || (y.pos.offset + y.pos.length).toInt != e.span.end.toInt)
            add("projected clause position not the D2 one", s"$fs ${o.name} ${y.id} new ${p(y.pos)}")
        }
        if (oi != ni) {
          // matrix row 18: this function's `#[verus_spec(…)]` contracts are read now
          if (oi.isEmpty && entries.nonEmpty && entries.forall(_._1.form == SpecForm.Attribute))
            add("~ clause ids: attribute-form contract now read", s"$fs ${o.name} $kw")
          // the old scanner knows only `// BEGIN MARKER …` regions
          else if (oi.isEmpty && um.value && entries.nonEmpty && entries.forall(x => x._2.markerOpt.exists(m => !m.value.startsWith("MARKER "))))
            add("~ clause ids: a marker form the old scanner does not know", s"$fs ${o.name} $kw")
          // §5.4: after an entry that ends with white space before its comma, the old scanner runs on past the comma and
          // swallows the next id comment; each id it lacks must follow such an entry
          else if (oi.forall(ni.contains) && ni.filter(oi.contains) == oi && ni.zipWithIndex.forall { case (id, k) =>
            oi.contains(id) || (k > 0 && entries.lift(k - 1).exists { case (_, e) =>
              val after = text(e.span.end.toInt, e.span.end.toInt + 40)
              after.headOption.exists(_.isWhitespace) && after.dropWhile(c => c.isWhitespace && c != '\n').startsWith(",") })
          }) add("~ clause ids: the old scanner swallows the id after an entry ending in white space before its comma", s"$fs ${o.name} $kw")
          else add("clause ids differ", s"$fs ${o.name} $kw old $oi new $ni")
        } else for ((x, y) <- oc.zip(nc)) {
          // D2 from the index: the id comment's text (after `//`) through the end of the entry it labels
          val d2 = entries.exists { case (_, e) =>
            val g = e.gumboOpt.get
            g.id.value == y.id.value && y.pos.offset.toInt == g.idSpan.offset.toInt + 2 && (y.pos.offset + y.pos.length).toInt == e.span.end.toInt
          }
          val coords = idx.source.lineOf(y.pos.offset) == Z(y.pos.beginLine.toInt) && idx.source.columnOf(y.pos.offset) == Z(y.pos.beginColumn.toInt) &&
            idx.source.lineOf(y.pos.offset + y.pos.length - 1) == Z(y.pos.endLine.toInt) && idx.source.columnOf(y.pos.offset + y.pos.length - 1) == Z(y.pos.endColumn.toInt)
          if (!d2 || !coords) add("clause position not the D2 one", s"$fs ${o.name} ${x.id} new ${p(y.pos)}")
          else if (x.pos.beginLine != y.pos.beginLine || x.pos.beginColumn != y.pos.beginColumn) add("clause begin differs", s"$fs ${o.name} ${x.id} old ${p(x.pos)} new ${p(y.pos)}")
          else if (x.pos.endLine == y.pos.endLine && x.pos.endColumn == y.pos.endColumn) add("= clause begin and end equal", "")
          else add("~ clause end corrected", s"$fs ${o.name} ${x.id}")
        }
      }
    }
    def mapCmp[T](what: Predef.String, om: Map[String, T], nm: Map[String, T])(f: (T, T) => Unit): Unit = {
      val (on, nn) = (om.keys.elements.map(_.value).toVector, nm.keys.elements.map(_.value).toVector)
      if (on != nn) add(s"$what differ", s"$fs old $on new $nn")
      for (k <- on if nn.contains(k)) f(om.get(String(k)).get, nm.get(String(k)).get)
    }

    // the items, aligned in order (a longest common subsequence of their keys)
    val ok = old.items.elements.toVector
    val nk = nw.items.elements.toVector
    val (os, ns) = (ok.map(key), nk.map(key))
    val lcs = Array.ofDim[Int](os.size + 1, ns.size + 1)
    for (i <- os.indices.reverse; j <- ns.indices.reverse)
      lcs(i)(j) = if (os(i) == ns(j)) lcs(i + 1)(j + 1) + 1 else scala.math.max(lcs(i + 1)(j), lcs(i)(j + 1))
    var (i, j) = (0, 0)
    val pairs = scala.collection.mutable.ArrayBuffer[(RustItem, RustItem)]()
    val oldOnly = scala.collection.mutable.ArrayBuffer[RustItem]()
    val newOnly = scala.collection.mutable.ArrayBuffer[RustItem]()
    while (i < os.size || j < ns.size) {
      if (i < os.size && j < ns.size && os(i) == ns(j)) { pairs += ((ok(i), nk(j))); i += 1; j += 1 }
      else if (j < ns.size && (i >= os.size || lcs(i)(j + 1) >= lcs(i + 1)(j))) { newOnly += nk(j); j += 1 }
      else { oldOnly += ok(i); i += 1 }
    }
    if (oldOnly.nonEmpty || newOnly.nonEmpty) {
      // matrix row 10: the old scanner reads `extern "C" fn` and `extern crate` as extern blocks, starting at their
      // `extern`. Each construct is matched by that start (Codex p9b #1: a count let a lost function pass): every new
      // item the old scanner lacks must be such a function, with an old extern block starting at its `extern`; every
      // extern block the old scanner has more must start at the `extern` of such a function or of an `extern crate`.
      def externAt(i: org.sireum.hamr.codegen.common.parsers.rust.RustItem): Int = {
        val k = text(i.span.offset.toInt, i.span.end.toInt).indexOf("extern")
        if (k < 0) -1 else i.span.offset.toInt + k
      }
      val newExternStarts: Vector[scala.Option[Int]] = newOnly.toVector.map {
        case n: RustFn => idxFn(n.name.value, n.pos.offset.toInt).filter(_.qualifiers.elements.exists(_.value.startsWith("extern"))).map(externAt)
        case _ => scala.None
      }
      val oldExternStarts = ok.collect { case x: RustExtern => x.pos.offset.toInt }.toSet
      val crateStarts = idx.items.elements.filter(_.kind == RustItemKind.ExternCrate).map(externAt).toSet
      val fnsExplained = newExternStarts.forall(_.exists(oldExternStarts.contains))
      val blocksExplained = oldOnly.forall {
        case x: RustExtern => crateStarts.contains(x.pos.offset.toInt) || newExternStarts.contains(scala.Some(x.pos.offset.toInt))
        case _ => false
      }
      if (fnsExplained && blocksExplained)
        add("~ items: extern fn or extern crate read as an extern block by the old scanner", fs)
      else add("items differ", s"$fs old-only ${oldOnly.map(key).take(6)} new-only ${newOnly.map(key).take(6)}")
      // (a function only the projection has is checked on its own, as a paired one is: Phase 9, found by the replay's
      // tampering of a new-only function's position)
      for (n <- newOnly) n match {
        case n: RustFn if !validNew("fn", n.name.value, n.pos) => add("fn: new-only position not a legacy extent", s"$fs ${n.name} new ${p(n.pos)}")
        case _ =>
      }
    }
    for ((o, n) <- pairs) (o, n) match {
      case (o: RustFn, n: RustFn) => fnCmp(o, n)
      case (o: RustStruct, n: RustStruct) =>
        posCmp("struct", "struct", o.name.value, o.pos, n.pos)
        val on = o.fields.keys.elements.map(_.value).toVector
        val nn = n.fields.keys.elements.map(_.value).toVector
        // matrix row 2: the old scanner records only `pub` fields
        if (!on.forall(nn.contains)) add("fields missing", s"$fs ${o.name} old $on new $nn")
        else if (nn.exists(x => !on.contains(x))) add("~ fields: non-pub fields now visible", s"$fs ${o.name}")
        if (on.filter(nn.contains) != nn.filter(on.contains)) add("field order differs", s"$fs ${o.name} old $on new $nn")
        for (k <- on if nn.contains(k)) posCmp("field", "", k, o.fields.get(String(k)).get.pos, n.fields.get(String(k)).get.pos)
      case (o: RustImpl, n: RustImpl) => posCmp("impl", "impl", "", o.pos, n.pos); mapCmp("impl methods", o.methods, n.methods)(fnCmp)
      case (o: RustTrait, n: RustTrait) => posCmp("trait", "trait", o.name.value, o.pos, n.pos); mapCmp("trait methods", o.methods, n.methods)(fnCmp)
      case (o: RustExtern, n: RustExtern) => posCmp("extern", "extern", "", o.pos, n.pos); mapCmp("extern methods", o.methods, n.methods)(fnCmp)
      case (o: RustConst, n: RustConst) => posCmp("const", "const", o.name.value, o.pos, n.pos)
      case _ =>
    }
    // the reporter's maps over the whole file (when the item lists agree; else the items differ above)
    if (oldOnly.isEmpty && newOnly.isEmpty) {
      val (of, nf) = (old.functions.keys.elements.map(_.value).toVector, nw.functions.keys.elements.map(_.value).toVector)
      if (of != nf) add("functions map differs", s"$fs old ${of.take(5)} new ${nf.take(5)}")
      if (old.externs.size != nw.externs.size) add("extern count differs", s"$fs old ${old.externs.size} new ${nw.externs.size}")
    }
  }

  /** differential fixtures (plan step 2): small generated-style files, each with the categories it must give (and none
    * outside `=` and those) */
  val fixtures: Vector[(Predef.String, Predef.String, scala.collection.immutable.Set[Predef.String])] = Vector(
    ("lf.rs", "verus! {\nimpl T {\n  pub fn f(x: u8)\n    requires\n      // assume A1\n      g(x, 1),\n      // assume A2\n      x > 0\n    ensures\n      // guarantee G1\n      if (x > 0) { true } else { false },\n  {\n  }\n}\n}\n", scala.collection.immutable.Set[Predef.String]("~ clause end corrected")),
    ("crlf.rs", "verus! {\r\nimpl T {\r\n  pub fn f(x: u8)\r\n    requires\r\n      // assume A1\r\n      x > 0,\r\n      // assume A2\r\n      x < 9,\r\n  {\r\n  }\r\n}\r\n}\r\n", scala.collection.immutable.Set[Predef.String]()),
    ("space_comma.rs", "verus! {\nimpl T {\n  pub fn f(x: u8)\n    requires\n      // assume A1\n      x > 0 ,\n      // assume A2\n      x < 9,\n  {\n  }\n}\n}\n",
      scala.collection.immutable.Set[Predef.String]("~ clause ids: the old scanner swallows the id after an entry ending in white space before its comma")),
    ("markers_app.rs", "verus! {\nimpl T {\n  pub fn f(x: u8)\n    requires\n      // assume OUT\n      x > 1,\n      // BEGIN MARKER R\n      // assume IN\n      x > 0,\n      // END MARKER R\n  {\n  }\n}\n}\n", scala.collection.immutable.Set[Predef.String]()),
    ("dup.rs", "impl T {\n  pub fn m(&self) {}\n  pub fn m(&self, k: u8) {}\n}\npub struct S {\n    pub a: u8,\n    b: u8,\n    pub c: u8 /* , */,\n    pub d: u8, // e, f\n}\n", scala.collection.immutable.Set[Predef.String]("~ fields: non-pub fields now visible")),
    ("quals.rs", "pub (crate) fn f() {}\npub(crate) fn g() {}\npub open spec fn h() -> bool { true }\n", scala.collection.immutable.Set[Predef.String]()),
    ("externs.rs", "extern crate alloc;\nextern \"C\" {\n  fn e(x: u8);\n}\nextern \"C\" fn x() {}\nfn y() {}\n", scala.collection.immutable.Set[Predef.String]("~ items: extern fn or extern crate read as an extern block by the old scanner",
      "~ extern: the old scanner starts it at an earlier `extern crate`")),
    ("qualified_verus.rs", "vstd::prelude::verus! { fn hidden() {} }\nverus! { fn seen() {} }\n", scala.collection.immutable.Set[Predef.String]()),
    // an attribute-form contract: the old scanner reads none, the projection gives the index's id at its D2 position
    ("attr_form.rs", "verus! {\nimpl T {\n  #[verus_spec(\n    ensures\n      // guarantee G\n      true,\n  )]\n  pub fn f() {\n  }\n}\n}\n",
      scala.collection.immutable.Set[Predef.String]("~ clause ids: attribute-form contract now read")))

  // ---------------------------------------------------------------------- Phase 9: the frozen baseline (§8 step 8)

  /** the frozen baseline of the old scanner (`RobustParsers-phase9-rust-plan.md`, DR1): `manifest.tsv`,
    * `inputs/<id>.rs.txt`, `old-values.txt`, `approved.md` */
  val baselineDir: Os.Path = testRoot / "resources" / "rust-baseline"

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

  /** The old scanner's `RustFile` as the baseline holds it, completely, one line per record (every field, the maps in their order with their
    * keys): `F` a function (its `Q` blocks with their `C` clauses after it), `K` a constant, `D` a field, `S`/`I`/`T`/`X`
    * a struct, impl, trait, or extern block up to its `/`. The baseline's writer (the Phase 9 generator, archived with
    * the old scanner) wrote it; the replay checks that each frozen file is written back to the same lines. */
  def serialize(rf: RustFile): Vector[Predef.String] = {
    val b = Vector.newBuilder[Predef.String]
    def fn(key: Predef.String, f: RustFn): Unit = {
      b += Vector("F", esc(key), esc(f.name.value), f.visibility.name.value, f.isConst.toString, f.isOpen.toString, f.kind.name.value, posS(f.pos)).mkString("\t")
      for ((which, vb) <- Seq(("requires", f.requires), ("ensures", f.ensures)) if vb.nonEmpty.value) {
        b += s"Q\t$which\t${vb.get.isRequiresBlock}"
        for (c <- vb.get.gumboClauses.elements) b += s"C\t${esc(c.id.value)}\t${posS(c.pos)}"
      }
    }
    def const(key: Predef.String, c: RustConst): Unit = b += Vector("K", esc(key), esc(c.name.value), c.visibility.name.value, posS(c.pos)).mkString("\t")
    def methods(m: Map[String, RustFn]): Unit = for (e <- m.entries.elements) fn(e._1.value, e._2)
    def consts(m: Map[String, RustConst]): Unit = for (e <- m.entries.elements) const(e._1.value, e._2)
    for (item <- rf.items.elements) item match {
      case f: RustFn => fn("-", f)
      case c: RustConst => const("-", c)
      case x: RustStruct =>
        b += s"S\t${esc(x.name.value)}\t${posS(x.pos)}"
        for (e <- x.fields.entries.elements)
          b += Vector("D", esc(e._1.value), esc(e._2.name.value), e._2.visibility.name.value, e._2.isGhost.toString, posS(e._2.pos)).mkString("\t")
        consts(x.constants); b += "/"
      case x: RustImpl =>
        val gp = if (x.genericParam.isEmpty.value) "-\t-" else s"${esc(x.genericParam.get.paramId.value)}\t${esc(x.genericParam.get.traitId.value)}"
        b += s"I\t${esc(x.name.value)}\t$gp\t${posS(x.pos)}"
        methods(x.methods); consts(x.constants); b += "/"
      case x: RustTrait => b += s"T\t${esc(x.name.value)}\t${posS(x.pos)}"; methods(x.methods); consts(x.constants); b += "/"
      case x: RustExtern => b += s"X\t${esc(x.name.value)}\t${posS(x.pos)}"; methods(x.methods); consts(x.constants); b += "/"
      case x => sys.error(s"an item the baseline format does not know: $x")
    }
    b.result()
  }

  /** `serialize`'s inverse */
  def deserialize(ls: Vector[Predef.String]): RustFile = {
    var i = 0
    def f(l: Predef.String): Array[Predef.String] = l.split("\t", -1)
    def bool(x: Predef.String): B = if (x == "true") T else if (x == "false") F else sys.error(s"not a B: $x")
    def fn(): (Predef.String, RustFn) = {
      val a = f(ls(i)); i += 1
      var req: Option[VerusBlock] = None()
      var ens: Option[VerusBlock] = None()
      while (i < ls.size && ls(i).startsWith("Q\t")) {
        val q = f(ls(i)); i += 1
        val cs = scala.collection.mutable.ArrayBuffer[GumboClause]()
        while (i < ls.size && ls(i).startsWith("C\t")) { val c = f(ls(i)); cs += GumboClause(String(unesc(c(1))), posR(c(2))); i += 1 }
        val vb = VerusBlock(bool(q(2)), ISZ(cs.toSeq: _*))
        if (q(1) == "requires") req = Some(vb) else ens = Some(vb)
      }
      (unesc(a(1)), RustFn(name = String(unesc(a(2))), visibility = Visibility.byName(String(a(3))).get, isConst = bool(a(4)),
        isOpen = bool(a(5)), kind = RustFnKind.byName(String(a(6))).get, requires = req, ensures = ens, pos = posR(a(7))))
    }
    def const(): (Predef.String, RustConst) = {
      val a = f(ls(i)); i += 1
      (unesc(a(1)), RustConst(name = String(unesc(a(2))), visibility = Visibility.byName(String(a(3))).get, pos = posR(a(4))))
    }
    def body(): (Map[String, RustFn], Map[String, RustConst], Map[String, RustField]) = {
      var ms = Map.empty[String, RustFn]
      var cs = Map.empty[String, RustConst]
      var fs = Map.empty[String, RustField]
      while (ls(i) != "/") {
        if (ls(i).startsWith("F\t")) { val (k, v) = fn(); ms = ms + ((String(k), v)) }
        else if (ls(i).startsWith("K\t")) { val (k, v) = const(); cs = cs + ((String(k), v)) }
        else if (ls(i).startsWith("D\t")) {
          val a = f(ls(i)); i += 1
          fs = fs + ((String(unesc(a(1))), RustField(name = String(unesc(a(2))), visibility = Visibility.byName(String(a(3))).get,
            isGhost = bool(a(4)), pos = posR(a(5)))))
        } else sys.error(s"a line the baseline format does not know: ${ls(i)}")
      }
      i += 1
      (ms, cs, fs)
    }
    val items = scala.collection.mutable.ArrayBuffer[RustItem]()
    while (i < ls.size) {
      val a = f(ls(i))
      a(0) match {
        case "F" => items += fn()._2
        case "K" => items += const()._2
        case "S" => i += 1; val (_, cs, fs) = body(); items += RustStruct(name = String(unesc(a(1))), fields = fs, constants = cs, pos = posR(a(2)))
        case "I" =>
          i += 1
          val (ms, cs, _) = body()
          val gp: Option[GenericParam] = if (a(2) == "-") None() else Some(GenericParam(String(unesc(a(2))), String(unesc(a(3)))))
          items += RustImpl(genericParam = gp, name = String(unesc(a(1))), methods = ms, constants = cs, pos = posR(a(4)))
        case "T" => i += 1; val (ms, cs, _) = body(); items += RustTrait(name = String(unesc(a(1))), methods = ms, constants = cs, pos = posR(a(2)))
        case "X" => i += 1; val (ms, cs, _) = body(); items += RustExtern(name = String(unesc(a(1))), methods = ms, constants = cs, pos = posR(a(2)))
        case x => sys.error(s"a line the baseline format does not know: ${ls(i)}")
      }
    }
    RustFile(ISZ(items.toSeq: _*))
  }

  /** whether a file is read as user-modifiable (only clauses inside markers), as the reporter reads `<T>_app.rs` */
  def isApp(name: Predef.String): B = name.endsWith("_app.rs")

  def idOf(text: Predef.String, name: Predef.String): Predef.String = s"${sha256(text).take(16)}-${if (isApp(name).value) "app" else "gen"}"

  /** the categories of Phase 3's comparison of the projection of `f` (text `text`) against `old`, with their counts */
  def categories(f: Os.Path, old: RustFile, um: B): scala.collection.immutable.Map[Predef.String, Int] = {
    val idx = index(f)
    val m = scala.collection.mutable.TreeMap[Predef.String, Int]()
    compare(f, old, RustLegacyProjection.project(idx, Some(f.up.relativize(f).value), um), idx, um, (k, _) => m(k) = m.getOrElse(k, 0) + 1)
    m.toMap
  }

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

  // ------------------------------------------------- GUMBO parity on the raw index (Codex p9b #2)

  type IItem = org.sireum.hamr.codegen.common.parsers.rust.RustItem
  type CE = org.sireum.hamr.codegen.common.parsers.rust.ClauseEntry

  /** the totals of `gumboParity` over the baseline, and its failures */
  class GStats {
    var owners, calibrated, skewed, collapsed, hidden, externs, pairs, attributeFormOnly, nonMarkerKeywordRegions, swallowed = 0
    val failures: scala.collection.mutable.ArrayBuffer[Predef.String] = scala.collection.mutable.ArrayBuffer[Predef.String]()
    def totals: Vector[Int] = Vector(owners, calibrated, skewed, collapsed, hidden, externs, pairs, attributeFormOnly, nonMarkerKeywordRegions, swallowed)
  }

  /** GUMBO parity of the raw index against the old scanner's (frozen) file: Phase 0's comparison (the spike test's,
    * before the switch-over), which reads the index's clause entries as the parser gives them, not as the projection
    * gives them (it collapses entries sharing an id comment). Functions are matched inside their enclosing declaration:
    * legacy top-level functions, impls (named by the trait or type after `impl`), traits, and extern blocks must align
    * one to one, in source order, with the new ones outside modules and function bodies (which the legacy scanner does
    * not index; those are counted). Inside a matched container both sides must have the same method names; where the
    * new side has several of one name, the legacy map kept the last, which is the one compared. Per owner and clause
    * kind, the ordered sequence of non-synthetic ids must be equal, and synthetic ids present in the same clauses.
    * Spans: where the legacy position is calibrated (the text of its line declares the function), the function's name
    * must be on that line, each old id position must lie in the new id comment and the old clause end in the new
    * entry. Legacy positions drift after constructs the old scanner skips: counted as skewed. Two exclusions the spike
    * test's corpus did not have, both in Phase 3's matrix and in the fixtures: the items inside a `verus!` the old
    * scanner does not recognize (a qualified `vstd::prelude::verus!`; the projection's `visibleItems`) are hidden, and
    * an id the old scanner swallows after an entry ending in white space before its comma is counted as swallowed. */
  def gumboParity(f: Os.Path, old: RustFile, idx: RustIndex, userModifiable: B, st: GStats): Unit = {
    case class Cont(key: Predef.String, hidden: Boolean, fns: Vector[IItem])
    def head(t: Predef.String): Predef.String = "[A-Za-z0-9_]+".r.findFirstIn(t).getOrElse("")
    val synthetic = scala.collection.immutable.Set("AADL_Requirement", "Monitor_Requirement")
    val failures = st.failures
    // legacy containers; a top-level function is a container of its own
    val olds: Vector[(Predef.String, Vector[RustFn])] = old.items.elements.toVector.flatMap {
      case fn: RustFn => Vector((s"fn ${fn.name.value}", Vector(fn)))
      case i: RustImpl => Vector((s"impl ${head(i.name.value)}", i.methods.values.elements.toVector))
      case t: RustTrait => Vector((s"trait ${t.name.value}", t.methods.values.elements.toVector))
      case e: RustExtern => Vector(("extern", e.methods.values.elements.toVector))
      case _ => Vector()
    }
    val src = idx.source
    val textLines = src.text(org.sireum.hamr.codegen.common.parsers.Span(0, src.cis.size)).value.split("\n", -1)
    def fnLine(name: Predef.String) = ("\\bfn\\s+" + java.util.regex.Pattern.quote(name) + "\\b").r
    val news = scala.collection.mutable.ArrayBuffer[Cont]()
    // (the top-level items inside a `verus!` the old scanner does not recognize are hidden)
    val seen = RustLegacyProjection.Projector(idx, None(), userModifiable).visibleItems.elements.map(_.span.offset.toLong).toSet
    def walk(is: Vector[IItem], hid0: Boolean, top: Boolean = false): Unit = for ((i, at) <- is.zipWithIndex) {
      val hid = hid0 || (top && !seen.contains(i.span.offset.toLong))
      val kids = i.children.elements.toVector
      val fns = kids.filter(_.kind == RustItemKind.Fn)
      i.kind match {
        // the legacy scanner reads `extern` up to the next `{` as an extern block: so `extern "C" fn f() {` is one
        // without methods, and `extern crate c;` takes the brace of the next item that has one (merging with it when
        // that is an extern block)
        case RustItemKind.Fn if i.qualifiers.elements.exists(_.value.startsWith("extern")) =>
          news += Cont("extern", hid, Vector()); st.externs += 1; walk(kids, true)
        case RustItemKind.ExternCrate =>
          st.externs += 1
          if (!is.drop(at + 1).find(x => src.text(x.span).value.contains("{")).exists(_.kind == RustItemKind.ExternBlock))
            news += Cont("extern", hid, Vector())
        case RustItemKind.Fn => news += Cont(s"fn ${i.name.value}", hid, Vector(i)); walk(kids, true)
        case RustItemKind.Impl =>
          val t = i.traitOpt match { case Some(x) => x.value; case _ => i.selfType.value }
          news += Cont(s"impl ${head(t)}", hid, fns)
          for (k <- fns) walk(k.children.elements.toVector, true)
        case RustItemKind.Trait =>
          news += Cont(s"trait ${i.name.value}", hid, fns)
          for (k <- fns) walk(k.children.elements.toVector, true)
        case RustItemKind.ExternBlock => news += Cont("extern", hid, fns)
        case RustItemKind.Module => walk(kids, true)
        case _ =>
      }
    }
    walk(idx.items.elements.toVector, false, top = true)
    // the legacy scanner indexes nothing inside modules or bodies, so those never align
    val visible = news.filterNot(_.hidden)
    st.hidden += news.size - visible.size

    // the old ids are the new ones less some, each after an entry ending in white space before its comma (matrix: the
    // old scanner swallows the id after such an entry)
    def swallows(oi: Vector[Predef.String], ni: Vector[(Predef.String, CE)]): Boolean = {
      var k = 0
      var ok = true
      for ((id, j) <- ni.map(_._1).zipWithIndex) {
        if (k < oi.size && oi(k) == id) k += 1
        else ok = ok && j > 0 && {
          val e = ni(j - 1)._2
          val len: Z = if (src.cis.size - e.span.end < 40) src.cis.size - e.span.end else 40
          val after = src.text(org.sireum.hamr.codegen.common.parsers.Span(e.span.end, len)).value
          after.headOption.exists(_.isWhitespace) && after.dropWhile(c => c.isWhitespace && c != '\n').startsWith(",")
        }
      }
      ok && k == oi.size
    }

    def cmp(ofn: RustFn, nfn: IItem): Unit = {
      st.owners += 1
      // calibrated by the text alone, so a wrong new span cannot excuse itself
      val ol = ofn.pos.beginLine.toInt
      val cal = ol >= 1 && ol <= textLines.length && fnLine(ofn.name.value).findFirstIn(textLines(ol - 1)).nonEmpty
      if (cal) {
        st.calibrated += 1
        if (src.lineOf(nfn.nameSpanOpt.get.offset) != ofn.pos.beginLine)
          failures += s"$f: ${nfn.pathString.value}: name on line ${src.lineOf(nfn.nameSpanOpt.get.offset)}, legacy and text say $ol"
      } else st.skewed += 1
      for ((kw, blockOpt) <- Vector(("requires", ofn.requires), ("ensures", ofn.ensures))) {
        val oldCl: Vector[GumboClause] = blockOpt match {
          case Some(b) => b.gumboClauses.elements.toVector
          case _ => Vector()
        }
        val newClauses = nfn.clauses.elements.toVector.filter(_.keyword.value == kw)
        val newEntries = newClauses
          .flatMap(_.entries.elements.toVector).filter(e => !userModifiable.value || e.markerOpt.nonEmpty)
          .flatMap(e => e.gumboOpt match {
            case Some(g) => Vector((g, e))
            case _ => Vector()
          })
        // the legacy scanner does not read `#[verus_spec(…)]` clauses
        val attrOnly = oldCl.isEmpty && newEntries.nonEmpty && newClauses.forall(_.form == SpecForm.Attribute)
        // nor markers other than `BEGIN MARKER …` (older generated files: `BEGIN COMPUTE ENSURES …`)
        val legacyMarker = userModifiable.value && oldCl.isEmpty && newEntries.nonEmpty &&
          newEntries.forall(x => !x._2.markerOpt.map(_.value.startsWith("MARKER ")).getOrElse(true))
        val oldReal = oldCl.filter(c => !synthetic.contains(c.id.value.trim))
        val newReal = newEntries.filter(x => !synthetic.contains(x._1.id.value.trim))
        val where = s"$f: ${nfn.pathString.value} $kw"
        if (attrOnly) st.attributeFormOnly += 1
        else if (legacyMarker) st.nonMarkerKeywordRegions += 1
        else if (oldReal.map(_.id.value.trim) != newReal.map(_._1.id.value.trim) && swallows(oldReal.map(_.id.value.trim), newReal.map(x => (x._1.id.value.trim, x._2))))
          st.swallowed += 1
        else if (oldReal.map(_.id.value.trim) != newReal.map(_._1.id.value.trim))
          failures += s"$where: ids old=${oldReal.map(_.id.value.trim)} new=${newReal.map(_._1.id.value.trim)}"
        else if (cal) for ((oc, (g, e)) <- oldReal.zip(newReal)) {
          st.pairs += 1
          val idOff = oc.pos.offset
          val endOff = oc.pos.offset + oc.pos.length
          if (!(g.idSpan.offset <= idOff && idOff < g.idSpan.offset + g.idSpan.length))
            failures += s"$where: id ${g.id.value}: old id position $idOff outside the id comment ${g.idSpan}"
          if (!(e.span.offset <= endOff && endOff <= e.span.offset + e.span.length))
            failures += s"$where: id ${g.id.value}: old clause end $endOff outside the entry ${e.span}"
        }
        val oldSyn = oldCl.map(_.id.value.trim).filter(x => synthetic.contains(x)).toSet
        val newSyn = newEntries.map(_._1.id.value.trim).filter(x => synthetic.contains(x)).toSet
        if (!attrOnly && !legacyMarker && oldSyn != newSyn) failures += s"$where: synthetic ids old=$oldSyn new=$newSyn"
      }
    }

    var n = 0
    def skipNew(): Unit = {
      failures += s"$f: new '${visible(n).key}' has no legacy counterpart"
      n += 1
    }
    for ((key, ofns) <- olds) {
      val at = visible.indexWhere(_.key == key, n)
      if (at < 0) failures += s"$f: legacy '$key' has no new counterpart"
      else {
        while (n < at) skipNew()
        val byName = visible(n).fns.groupBy(_.name.value)
        val oldNames = ofns.map(_.name.value)
        if (oldNames.toSet != byName.keySet)
          failures += s"$f: $key: methods old=${oldNames.sorted} new=${byName.keys.toVector.sorted}"
        for (o <- ofns; ns <- byName.get(o.name.value)) {
          if (ns.size > 1) st.collapsed += 1
          cmp(o, ns.maxBy(_.span.offset.toLong))
        }
        n += 1
      }
    }
    while (n < visible.size) skipNew()
  }

  /** the index with its first labelled, non-synthetic clause entry (inside a marker when `um`: one the comparison reads)
    * replaced by `g`'s entries (a negative of
    * `gumboParity`); none when the index has no such entry */
  def mutateEntry(idx: RustIndex, um: B, g: CE => Vector[CE]): scala.Option[RustIndex] = {
    val synthetic = scala.collection.immutable.Set("AADL_Requirement", "Monitor_Requirement")
    var done = false
    def item(i: IItem): IItem = {
      val cs = i.clauses.elements.toVector.map { c =>
        val es = c.entries.elements.toVector
        val k = if (done) -1 else es.indexWhere(e => e.gumboOpt.nonEmpty && !synthetic.contains(e.gumboOpt.get.id.value.trim) &&
          (!um.value || e.markerOpt.nonEmpty))
        if (k < 0) c else { done = true; c(entries = ISZ(es.patch(k, g(es(k)), 1): _*)) }
      }
      i(clauses = ISZ(cs: _*), children = ISZ(i.children.elements.toVector.map(item): _*))
    }
    val r = idx(items = ISZ(idx.items.elements.toVector.map(item): _*))
    if (done) scala.Some(r) else scala.None
  }

  /** `gumboParity`'s frozen totals over the baseline (owners, calibrated, skewed, collapsed, hidden, externs, pairs,
    * attribute-form only, unrecognized markers, swallowed ids): a change is reviewed as the approved categories are */
  val frozenGumbo: Vector[Int] = Vector(12542, 12414, 128, 1, 429, 225, 343, 47, 1, 1)

  /** the baseline's frozen counts (`approved.md`): its inputs, those the old scanner read, and their serialized lines; a
    * baseline that lost an input, or a record, no longer has them */
  val frozenInputs: Int = 1319
  val frozenRead: Int = 1226
  val frozenLines: Int = 26155

  /** tampered projections the replay must reject: items reordered or dropped, a function renamed, a position moved, a
    * clause id changed, a field dropped */
  def tamperings(rf: RustFile): Vector[RustFile] = {
    val items = rf.items.elements.toVector
    def at(k: Int, x: RustItem): RustFile = RustFile(ISZ(items.updated(k, x): _*))
    val fnK = items.indexWhere(_.isInstanceOf[RustFn])
    val implK = items.indexWhere(i => i.isInstanceOf[RustImpl] && i.asInstanceOf[RustImpl].methods.nonEmpty.value)
    val structK = items.indexWhere(i => i.isInstanceOf[RustStruct] && i.asInstanceOf[RustStruct].fields.nonEmpty.value)
    def moved(x: Position): Position = posR(posS(x).split("\\|", -1).updated(5, (x.offset.toLong + 1).toString).mkString("|"))
    Vector(
      if (items.size > 1) scala.Some(RustFile(ISZ(items.reverse: _*))) else scala.None,
      if (items.nonEmpty) scala.Some(RustFile(ISZ(items.drop(1): _*))) else scala.None,
      if (fnK >= 0) scala.Some(at(fnK, items(fnK).asInstanceOf[RustFn](name = String("renamed")))) else scala.None,
      if (fnK >= 0) scala.Some(at(fnK, items(fnK).asInstanceOf[RustFn](pos = moved(items(fnK).pos)))) else scala.None,
      if (implK >= 0) {
        val im = items(implK).asInstanceOf[RustImpl]
        val e = im.methods.entries(0)
        val fn = e._2
        val changed: scala.Option[RustFn] =
          if (fn.requires.nonEmpty.value && fn.requires.get.gumboClauses.nonEmpty.value)
            scala.Some(fn(requires = Some(fn.requires.get(gumboClauses = fn.requires.get.gumboClauses(0 ~> fn.requires.get.gumboClauses(0)(id = String("X9")))))))
          else scala.Some(fn(pos = moved(fn.pos)))
        changed.map(c => at(implK, im(methods = im.methods + ((e._1, c)))))
      } else scala.None,
      if (structK >= 0) {
        val st = items(structK).asInstanceOf[RustStruct]
        scala.Some(at(structK, st(fields = st.fields - ((st.fields.entries(0)._1, st.fields.entries(0)._2)))))
      } else scala.None).flatten ++
      // each top-level function dropped in turn (Codex p9b #1: in `externs.rs`, the `extern "C" fn` too)
      items.indices.filter(k => items(k).isInstanceOf[RustFn]).map(k => RustFile(ISZ(items.patch(k, Nil, 1): _*)))
  }

  /** Replays the baseline in `dir` (each input placed under `tmp`): the failures, and the counts of inputs, of those the
    * old scanner read, and of their serialized lines. The manifest and the old values must both be there, with unique
    * ids, the same ids, file names, and outcomes, and the frozen counts; every input must match its hash and give
    * exactly its approved categories with their counts, its old values reading back to the same records (or, rejected by
    * the old scanner, be projected without an exception); the tamperings of the fixtures must each change the categories. */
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
    val gs = new GStats
    for (a <- rows if olds.contains(a(0))) {
      val (id, sha, name, outcome) = (a(0), a(1), unesc(a(2)), a(3))
      val old = olds(id)
      if (old.file != name || (if (old.read) "read" else "rejected") != outcome) fails :+= s"$id: the manifest and the old values differ"
      val text = (dir / "inputs" / s"$id.rs.txt").read.value
      if (sha256(text) != sha) fails :+= s"$id: the input differs from its hash"
      val d = tmp / id
      d.mkdirAll()
      val f = d / name
      f.writeOver(String(text))
      val um = isApp(name)
      if (old.read) {
        read += 1
        lines += old.lines.size
        val cats = try {
          val rf = deserialize(old.lines)
          if (serialize(rf) != old.lines) fails :+= s"$id: its old values do not read back to the same records"
          gumboParity(f, rf, index(f), um, gs)
          categories(f, rf, um)
        } catch { case e: Throwable => scala.collection.immutable.Map(s"an exception: $e" -> 1) }
        if (cats != old.approved) {
          val diff = (cats.keySet ++ old.approved.keySet).filter(k => cats.get(k) != old.approved.get(k)).take(4)
          fails :+= s"$id ($name): ${diff.map(k => s"$k ${old.approved.getOrElse(k, 0)} -> ${cats.getOrElse(k, 0)}").mkString("; ")}"
        }
      } else {
        try RustLegacyProjection.projectReport(index(f), Some(f.up.relativize(f).value), um)
        catch { case e: Throwable => fails :+= s"$id: the projection throws on what the old scanner rejected: $e" }
      }
    }
    for (x <- gs.failures.take(20)) fails :+= s"GUMBO parity: $x"
    if (gs.failures.size > 20) fails :+= s"GUMBO parity: ${gs.failures.size - 20} more"
    println(s"[rustreplay] GUMBO parity totals ${gs.totals.mkString(", ")} (owners, calibrated, skewed, collapsed, hidden, externs, pairs, attribute-form only, unrecognized markers, swallowed)")
    if (gs.totals != frozenGumbo) fails :+= s"GUMBO parity totals ${gs.totals}; frozen: $frozenGumbo"
    if (rows.size != frozenInputs || read != frozenRead || lines != frozenLines)
      fails :+= s"${rows.size} inputs, $read read, $lines lines; frozen: $frozenInputs, $frozenRead, $frozenLines"
    // (the replay detects tampering: the fixtures' projections, tampered, against their frozen values)
    var mutated = Vector[Predef.String]()
    for ((name, src, _) <- fixtures) {
      val id = idOf(src, name)
      olds.get(id) match {
        case scala.Some(old) if old.read =>
          val d = tmp / s"negative-$id"
          d.mkdirAll()
          val f = d / name
          f.writeOver(String(src))
          val idx = index(f)
          val um = isApp(name)
          val nw = RustLegacyProjection.project(idx, Some(f.up.relativize(f).value), um)
          // (and the raw index, mutated, against the old file: an entry duplicated, its bounds or its id comment moved)
          val rf = deserialize(old.lines)
          val base = new GStats
          gumboParity(f, rf, idx, um, base)
          if (base.failures.nonEmpty) fails :+= s"$name: GUMBO parity ${base.failures.head}"
          if (base.pairs > 0) {
            val S = org.sireum.hamr.codegen.common.parsers.Span
            for ((what, g) <- Vector[(Predef.String, CE => Vector[CE])](
              ("an entry duplicated", (e: CE) => Vector(e, e)),
              ("an entry's bounds moved", (e: CE) => Vector(e(span = S(e.span.end + 1, e.span.length)))),
              ("an entry's id comment moved", (e: CE) => Vector(e(gumboOpt = Some(e.gumboOpt.get(idSpan = S(e.gumboOpt.get.idSpan.end + 1, e.gumboOpt.get.idSpan.length)))))))) {
              mutateEntry(idx, um, g) match {
                case scala.Some(m) =>
                  mutated :+= name
                  val st = new GStats
                  gumboParity(f, rf, m, um, st)
                  if (st.failures.isEmpty) fails :+= s"$name: GUMBO parity: $what not detected"
                case _ => fails :+= s"$name: no entry to mutate"
              }
            }
          }
          for ((t, k) <- tamperings(nw).zipWithIndex) {
            val m = scala.collection.mutable.TreeMap[Predef.String, Int]()
            compare(f, deserialize(old.lines), t, idx, um, (c, _) => m(c) = m.getOrElse(c, 0) + 1)
            if (m.toMap == old.approved) fails :+= s"$name: tampering $k not detected"
          }
        case _ => fails :+= s"$name: not read in the baseline"
      }
    }
    // (the index mutations must have run: on the fixtures with calibrated clause pairs, a user-modifiable one included)
    if (!mutated.contains("lf.rs") || !mutated.contains("markers_app.rs")) fails :+= s"the index mutations ran only on ${mutated.distinct}"
    (fails, rows.size, read, lines)
  }

  val tests = Tests {

    * - {
      // the replay (Phase 9 step 2): every baseline input, projected, gives exactly its approved categories against the
      // old scanner's frozen file; a damaged baseline fails
      assert(baselineDir.exists, s"no baseline at $baselineDir")
      locally {
        val tmp = Os.tempDir()
        try {
          val (fails, rows, read, lines) = replay(baselineDir, tmp / "replay")
          println(s"[rustreplay] $rows inputs; the old scanner read $read ($lines lines); ${fails.size} failures")
          for (x <- fails.take(20)) println(s"[rustreplay]   $x")
          assert(fails.isEmpty)
          def broken(name: Predef.String, damage: Os.Path => Unit): Unit = {
            val d = tmp / name.replace(' ', '-')
            baselineDir.copyOverTo(d)
            damage(d)
            assert(replay(d, tmp / s"${name.replace(' ', '-')}-replay")._1.nonEmpty, s"a baseline with $name replays")
          }
          val firstRead = (baselineDir / "manifest.tsv").read.value.split("\n").find(_.split("\t", -1).lift(3).contains("read")).get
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
      // differential fixtures: each gives exactly its categories against the old scanner's frozen values
      val olds = readOld(baselineDir / "old-values.txt")
      val dir = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      try for ((name, src, allowed) <- fixtures) {
        val f = dir / name
        f.writeOver(String(src))
        olds.get(idOf(src, name)) match {
          case scala.Some(old) if old.read =>
            val idx = index(f)
            val um = isApp(name)
            val got = scala.collection.mutable.TreeSet[Predef.String]()
            val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
            compare(f, deserialize(old.lines), RustLegacyProjection.project(idx, Some(f.up.relativize(f).value), um), idx, um,
              (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })
            val bad = got.filter(k => !k.startsWith("=") && !allowed.contains(k))
            val missing = allowed.filter(k => !got.contains(k))
            if (bad.nonEmpty || missing.nonEmpty) failures += s"$name: unexpected ${bad.mkString(", ")}; missing ${missing.mkString(", ")}; ${ex.take(4).mkString("; ")}"
          case _ => failures += s"$name: not read in the baseline"
        }
      } finally dir.removeAll()
      assert(failures.isEmpty, failures.mkString("\n"))
    }

    * - {
      // the guarded lookups (plan step 4): missing and ambiguous give a warning and no link, uncertain a warning and the
      // link; the projection's keys for cfg-gated duplicates (ambiguous) and for items near damage (uncertain)
      val src = "#[cfg(a)]\nfn d() {}\n#[cfg(not(a))]\nfn d() {}\nimpl T {\n  #[cfg(a)] fn initialize() {}\n  #[cfg(not(a))] fn initialize() {}\n}\n" +
        "pub struct S { pub a: u8, pub a: u16 }\nfn ok() {}\nfn broken( { }\n"
      val idx = RustItemParser.parseText(Some(String("x.rs")), String(src), Reporter.create)
      val rf = RustLegacyProjection.projectReport(idx, Some(String("x.rs")), F)
      assert(rf.isAmbiguous(String("fn d")) && rf.isAmbiguous(String("impl T::initialize")) && rf.isAmbiguous(String("struct S::a")), rf.ambiguous)
      assert(!rf.isAmbiguous(String("fn ok")) && rf.uncertain.elements.exists(_.value.startsWith("fn broken")), rf.uncertain)
      def check(key: Predef.String, value: Option[Int], linked: Boolean, warns: Int): Unit = {
        val r = Reporter.create
        val got = ReportLookup.guard(rf, String("x.rs"), String(key), value, r)
        assert(got.nonEmpty.value == linked && r.warnings.size == warns, s"$key: $got ${r.warnings}")
      }
      check("fn d", Some(1), false, 1)
      check("fn ok", Some(1), true, 0)
      check("fn missing", None(), false, 1)
      check(rf.uncertain.elements.find(_.value.startsWith("fn broken")).get.value, Some(1), true, 1)
      // a GUMBO clause by id: none, one, or several
      val fn = RustFn(name = String("f"), visibility = Visibility.Public, isConst = F, isOpen = F, kind = RustFnKind.Rust,
        requires = Some(VerusBlock(T, ISZ(GumboClause(String("A"), rf.file.items(0).pos), GumboClause(String("B"), rf.file.items(0).pos),
          GumboClause(String("B"), rf.file.items(0).pos)))), ensures = None(), pos = rf.file.items(0).pos)
      // a C function or variable by name (Phase 4 step 0): one candidate is linked, none or several are not
      for ((cands, linked) <- Seq(ISZ[Int]() -> false, ISZ(1) -> true, ISZ(1, 2) -> false)) {
        val r = Reporter.create
        assert(ReportLookup.unique(cands = cands, what = String("the C function get_p"), path = String("T.c"), reporter = r).nonEmpty.value == linked && r.warnings.size == (if (linked) 0 else 1), cands)
      }
      for ((id, linked) <- Seq("A" -> true, "B" -> false, "C" -> false)) {
        val r = Reporter.create
        assert(ReportLookup.clausePos(fn, T, String(id), String("x.rs"), r).nonEmpty.value == linked && r.warnings.size == (if (linked) 0 else 1), id)
      }
    }
  }
}
