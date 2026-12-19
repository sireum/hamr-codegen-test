package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.rust.{RustIndex, RustItemKind, RustItemParser, SpecForm}
import org.sireum.hamr.codegen.microkit.plugins.reporting.RustContainers._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{ReportLookup, RustLegacyProjection, RustParser}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 3 parity (requirements §10 criterion 5, `RobustParsers-phase3-plan.md`): on every `.rs` file of the corpus that
  * the old reporting scanner accepts, and on differential fixtures, `RustLegacyProjection` of the robust index gives what
  * the old scanner gives (items, names, map orders, fields, functions, GUMBO clause ids, positions), but for the
  * differences the compatibility matrix allows, each checked against the construct that allows it. Every new position
  * is also checked on its own: its line and column agree with its offset, it starts and ends where the legacy extent
  * does (D1), and a clause position is the one D2 gives from the index. Then the reporter's guarded lookups. */
class RustReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  lazy val corpus: Vector[Os.Path] = {
    val roots = Vector(testRoot / "resources", testRoot / "results").filter(_.exists)
    val skip = scala.collection.immutable.Set("target", ".git", "out", "build")
    val r = scala.collection.mutable.ArrayBuffer[Os.Path]()
    def walk(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName) && !java.nio.file.Files.isSymbolicLink(e.toPath)) walk(e)
        } else if (e.getName.endsWith(".rs")) r += Os.path(e.getPath)
      }
    }
    for (root <- roots) walk(new java.io.File(root.value.value))
    r.toVector
  }

  /** the old scanner's result, or none when it reports an error or throws (as `Parsers_Ext.tryParse` treats it) */
  def legacy(f: Os.Path, userModifable: B): scala.Option[RustFile] = {
    val r = Reporter.create
    System.setProperty("org.sireum.silenthalt", "true")
    try {
      val x = RustParser.parse(f, f.up, userModifable, r)
      if (r.hasError.value) scala.None else scala.Some(x)
    } catch {
      case scala.util.control.NonFatal(_) => scala.None
    } finally System.setProperty("org.sireum.silenthalt", "false")
  }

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
    val oldOnly = scala.collection.mutable.ArrayBuffer[Predef.String]()
    val newOnly = scala.collection.mutable.ArrayBuffer[RustItem]()
    while (i < os.size || j < ns.size) {
      if (i < os.size && j < ns.size && os(i) == ns(j)) { pairs += ((ok(i), nk(j))); i += 1; j += 1 }
      else if (j < ns.size && (i >= os.size || lcs(i)(j + 1) >= lcs(i + 1)(j))) { newOnly += nk(j); j += 1 }
      else { oldOnly += os(i); i += 1 }
    }
    if (oldOnly.nonEmpty || newOnly.nonEmpty) {
      // matrix row 10: the old scanner reads `extern "C" fn` and `extern crate` as extern blocks; every new item it lacks
      // must be such a function, and every extern block it has more must come from one of them or an `extern crate`
      val externFns = newOnly.forall {
        case n: RustFn => idxFn(n.name.value, n.pos.offset.toInt).exists(_.qualifiers.elements.exists(_.value.startsWith("extern")))
        case _ => false
      }
      val crates = idx.items.elements.count(_.kind == RustItemKind.ExternCrate)
      if (externFns && oldOnly.forall(_ == "extern") && oldOnly.size <= newOnly.size + crates)
        add("~ items: extern fn or extern crate read as an extern block by the old scanner", fs)
      else add("items differ", s"$fs old-only ${oldOnly.take(6)} new-only ${newOnly.map(key).take(6)}")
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

  /** the old scanner and the projection on `f`; the categories of the comparison */
  def run(f: Os.Path, um: B, add: (Predef.String, Predef.String) => Unit): Boolean = legacy(f, um) match {
    case scala.Some(old) =>
      val idx = index(f)
      compare(f, old, RustLegacyProjection.project(idx, Some(f.up.relativize(f).value), um), idx, um, add)
      true
    case _ => false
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

  val tests = Tests {

    * - {
      val dir = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((name, src, allowed) <- fixtures) {
        val f = dir / name
        f.writeOver(String(src))
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
        if (!run(f, name.endsWith("_app.rs"), (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })) failures += s"$name: the old scanner rejects it"
        val bad = got.filter(k => !k.startsWith("=") && !allowed.contains(k))
        val missing = allowed.filter(k => !got.contains(k))
        if (bad.nonEmpty || missing.nonEmpty) failures += s"$name: unexpected ${bad.mkString(", ")}; missing ${missing.mkString(", ")}; ${ex.take(4).mkString("; ")}"
      }
      dir.removeAll()
      assert(failures.isEmpty, failures.mkString("\n"))
    }

    * - {
      val counts = scala.collection.mutable.TreeMap[Predef.String, Int]()
      val examples = scala.collection.mutable.HashMap[Predef.String, Vector[Predef.String]]()
      def add(k: Predef.String, e: Predef.String): Unit = {
        counts(k) = counts.getOrElse(k, 0) + 1
        if (examples.getOrElse(k, Vector()).size < 3) examples(k) = examples.getOrElse(k, Vector()) :+ e
      }
      var (compared, rejected) = (0, 0)
      for (f <- corpus) {
        if (run(f, f.name.value.endsWith("_app.rs"), add)) compared += 1 else rejected += 1
      }
      println(s"[parity] files=${corpus.size} compared=$compared (the old scanner rejects $rejected)")
      for ((k, v) <- counts) println(s"[parity] $k: $v")
      val failures = counts.keys.filter(k => !k.startsWith("=") && !k.startsWith("~")).toVector
      for (k <- failures; e <- examples(k)) println(s"[parity] FAIL $k: $e")
      assert(compared > 6000 && failures.isEmpty, failures)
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
