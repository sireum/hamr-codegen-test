package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.aadl.{AadlIndex, AadlSymbol, AadlSymbolKind, AadlSyntax}
import org.sireum.hamr.codegen.microkit.plugins.reporting.{AadlLegacyProjection, Parsers_Ext, ReportUtil}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{Level, Reporter}
import org.sireum.test.TestSuite

/** Phase 5 step 7 (`RobustParsers-phase5-plan.md`, criterion 5 for AADL): on every model directory of the test
  * resources the old scanner (`ReportUtil.parseAadl`) reads, and on differential fixtures, `AadlLegacyProjection` of the
  * robust index gives what the old scanner gives, except in the categories the compatibility matrix (A1–A6) and the
  * decisions DA1 and DA2 list:
  *  - every classifier begins one line later, on its header's own line (DA1 (b)), and ends on the same line;
  *  - a GUMBO subclause the old scanner ended at a later annex's `**};` in the same classifier ends at its own (DA2 (b));
  *  - a subclause named `GUMBO` in another case is read (DA2 (b));
  *  - classifiers the old scanner does not read (A2: other categories, other spellings, a header not first on its line);
  *  - a package declared in several files, or a classifier declared twice, is ambiguous (the old scanner keeps the last).
  * Library annexes are listed, not compared (A5); iteration order is not compared (A6). */
class AadlReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** the old scanner on `m`, or none if it halts */
  def old(m: Os.Path): scala.Option[Map[String, ReportUtil.ModelPackageReport]] = {
    System.setProperty("org.sireum.silenthalt", "true")
    try scala.Some(ReportUtil.parseAadl(m, m)) catch { case _: Throwable => scala.None }
    finally System.setProperty("org.sireum.silenthalt", "false")
  }

  def robust(m: Os.Path): (Vector[(Os.Path, AadlIndex)], ReportUtil.ModelReport) = {
    val files = Parsers_Ext.aadlFiles(m).elements.toVector.map(f =>
      (f, AadlSyntax.parse(SourceText.create(Some(m.relativize(f).value), f.read), Reporter.create)))
    (files, AadlLegacyProjection.project(ISZ(files: _*), m, m))
  }

  def lines(p: org.sireum.message.Position): Predef.String = s"${p.uriOpt.getOrElse(String("?"))}:${p.beginLine}-${p.endLine}"

  /** compares the model directory `m`; `add(category, example)`; `tamper` changes the projection first (for the
    * negative tests) */
  def compare(m: Os.Path, add: (Predef.String, Predef.String) => Unit,
              tamper: ReportUtil.ModelReport => ReportUtil.ModelReport = r => r): Boolean = {
    val o = old(m) match {
      case scala.Some(r) => r
      case _ => return false
    }
    val (files, n0) = robust(m)
    val n = tamper(n0)
    val ms = m.name.value
    /** the classifier symbols named `name` (in any case: `anyCase`) of package `pkg`, with their files' indexes */
    def classifier(pkg: Predef.String, name: Predef.String, anyCase: Boolean = false): Vector[(AadlIndex, AadlSymbol)] =
      for ((_, idx) <- files; p <- idx.symbols.elements if p.kind == AadlSymbolKind.Package && p.name.value == pkg;
           c <- idx.symbols.elements if c.owner == p.id && c.isClassifier.value &&
             (if (anyCase) c.name.value.equalsIgnoreCase(name) else c.name.value == name)) yield (idx, c)
    /** the GUMBO subclauses of classifier `c` */
    def gumbo(idx: AadlIndex, c: AadlSymbol): Vector[AadlSymbol] =
      idx.annex(c.id, String("gumbo")).elements.toVector.filter(_.kind == AadlSymbolKind.AnnexSubclause)
    /** the trimmed text of the line `offset` is on */
    def lineText(idx: AadlIndex, offset: Z): Predef.String = {
      val b = idx.source.lineStartOf(offset)
      var e = b
      while (e < idx.source.size && idx.source.cis(e).value != '\n') e = e + Z(1)
      idx.source.text(org.sireum.hamr.codegen.common.parsers.Span(b, e - b)).value.trim
    }
    /** the trimmed text of 1-based line `line` */
    def lineNo(idx: AadlIndex, line: Z): Predef.String = lineText(idx, idx.source.lineStarts(line - Z(1)))
    /** whether the old scanner would start a classifier at `c`'s header: a `system`, `thread`, or `data` classifier
      * (not a `thread group`), spelled in lower case, first on its line */
    def oldReads(idx: AadlIndex, c: AadlSymbol): Boolean = {
      val l = lineText(idx, c.span.offset)
      val cat = c.category.value
      idx.source.onlyIndentBefore(c.span.offset).value && (cat == "system" || cat == "thread" || cat == "data") &&
        l.startsWith(s"$cat ")
    }
    /** the old scanner's extent of a classifier ran past its one-line declaration `c` to a later line containing
      * `end <name>` (it looks for the end only after the header's line) */
    def oneLine(idx: AadlIndex, c: AadlSymbol, oldEnd: Z): Boolean =
      idx.source.lineOf(c.span.offset) == idx.source.lineOf(c.span.offset + c.span.length - Z(1)) &&
        oldEnd > idx.source.lineOf(c.span.offset) && lineNo(idx, oldEnd).toLowerCase.contains(s"end ${c.name.value.toLowerCase}")
    for ((pkgName, op) <- o.entries.elements) {
      val pn = pkgName.value
      n.packages.get(pkgName) match {
        case Some(np) =>
          for ((cName, oc) <- op.components.entries.elements) {
            val cn = cName.value
            np.components.get(cName) match {
              case Some(nc) =>
                val ex = s"$ms $pn::$cn old ${lines(oc.pos)} new ${lines(nc.pos)}"
                if (oc.pos.uriOpt != nc.pos.uriOpt) add("classifier file differs", ex)
                else if (nc.pos.beginLine == oc.pos.beginLine + Z(1) && nc.pos.endLine == oc.pos.endLine)
                  add("= classifier: on its header's line (DA1), same end", "")
                else if (nc.pos.beginLine == oc.pos.beginLine + Z(1) && classifier(pn, cn).exists { case (idx, c) =>
                  idx.source.lineOf(c.span.offset) == nc.pos.beginLine && oneLine(idx, c, oc.pos.endLine) })
                  add("~ old: a one-line classifier read on to a later `end <name>` line", ex)
                else add("classifier position differs", ex)
                val syms = classifier(pn, cn)
                (oc.annexSubclauses.get(String("GUMBO")), nc.annexSubclauses.get(String("GUMBO"))) match {
                  case (None(), None()) =>
                  case (Some(og), Some(ng)) =>
                    val gex = s"$ms $pn::$cn GUMBO old ${lines(og)} new ${lines(ng)}"
                    if (og.uriOpt == ng.uriOpt && og.beginLine == ng.beginLine && og.endLine == ng.endLine)
                      add("= GUMBO subclause equal", "")
                    else if (og.uriOpt == ng.uriOpt && og.beginLine == ng.beginLine && ng.endLine < og.endLine &&
                      // (the old end is a later annex's: another annex of the classifier ends on that line)
                      syms.exists { case (idx, c) =>
                        idx.owned(c.id, (k: AadlSymbolKind.Type) => k == AadlSymbolKind.AnnexSubclause).elements.exists(a =>
                          a.lower.value != "gumbo" && idx.source.lineOf(a.span.offset + a.span.length - 1) == og.endLine) })
                      add("~ DA2: the old scanner ended the GUMBO subclause at a later annex's **};", gex)
                    else add("GUMBO subclause differs", gex)
                  case (None(), Some(ng)) =>
                    if (syms.exists { case (idx, c) => gumbo(idx, c).exists(a => a.category.value != "GUMBO") })
                      add("~ DA2: a GUMBO subclause named in another case", s"$ms $pn::$cn")
                    else add("GUMBO subclause added", s"$ms $pn::$cn ${lines(ng)}")
                  case (Some(og), None()) =>
                    if (ops.ISZOps(nc.ambiguousAnnexes).contains(String("GUMBO"))) add("~ ambiguous: several GUMBO subclauses", s"$ms $pn::$cn")
                    else add("GUMBO subclause missing", s"$ms $pn::$cn ${lines(og)}")
                }
              case _ =>
                if (ops.ISZOps(np.ambiguous).contains(cName) && classifier(pn, cn, anyCase = true).size > 1)
                  add("~ ambiguous: a classifier declared twice", s"$ms $pn::$cn")
                else add("classifier missing", s"$ms $pn::$cn ${lines(oc.pos)}")
            }
          }
          for ((cName, _) <- np.components.entries.elements if op.components.get(cName).isEmpty) {
            val syms = classifier(pn, cName.value)
            /** `c`'s header is inside the extent the old scanner gave a one-line classifier before it */
            def swallowed(idx: AadlIndex, c: AadlSymbol): Boolean = {
              val h = idx.source.lineOf(c.span.offset)
              op.components.entries.elements.exists { case (on, oc) =>
                oc.pos.beginLine < h && h <= oc.pos.endLine && classifier(pn, on.value).exists { case (idx2, c2) =>
                  (idx2 eq idx) && oneLine(idx2, c2, oc.pos.endLine) }
              }
            }
            if (syms.nonEmpty && syms.forall { case (idx, c) => !oldReads(idx, c) })
              add("~ A2: a classifier the old scanner does not read", "")
            else if (syms.nonEmpty && syms.forall { case (idx, c) => swallowed(idx, c) })
              add("~ old: a classifier inside the extent of a one-line classifier before it", s"$ms $pn::${cName.value}")
            else add("classifier added", s"$ms $pn::${cName.value}")
          }
        case _ =>
          if (ops.ISZOps(n.ambiguous).contains(pkgName) &&
            files.map { case (_, idx) => idx.symbols.elements.count(p => p.kind == AadlSymbolKind.Package && p.name.value == pn) }.sum > 1)
            add("~ ambiguous: a package declared in several files", s"$ms $pn")
          else add("package missing", s"$ms $pn")
      }
    }
    for ((pkgName, _) <- n.packages.entries.elements if o.get(pkgName).isEmpty) add("package added", s"$ms ${pkgName.value}")
    true
  }

  def aadl(pkg: Predef.String, body: Predef.String): Predef.String =
    s"package $pkg\npublic\n  with Base_Types;\n$body\nend $pkg;\n"

  val thread: Predef.String =
    "  thread producer\n    features\n      a: out data port Base_Types::Integer;\n" +
      "    annex GUMBO {**\n      integration\n        guarantee g1: a > 0;\n    **};\n  end producer;\n\n" +
      "  thread implementation producer.i\n  end producer.i;\n"

  /** differential fixtures: model directories (file name and contents), each with the categories it must give (beyond
    * `=`) */
  val fixtures: Vector[(Predef.String, Vector[(Predef.String, Predef.String)], scala.collection.immutable.Set[Predef.String])] = Vector(
    ("plain", Vector("p.aadl" -> aadl("P", thread)), scala.collection.immutable.Set()),
    ("crlf", Vector("p.aadl" -> aadl("P", thread).replace("\n", "\r\n")), scala.collection.immutable.Set()),
    ("later_annex", Vector("p.aadl" -> aadl("P",
      "  thread t\n    annex GUMBO {**\n      integration\n        guarantee g1: T;\n    **};\n" +
        "    annex EMV2 {**\n      use types ErrorLibrary;\n    **};\n  end t;\n")),
      scala.collection.immutable.Set("~ DA2: the old scanner ended the GUMBO subclause at a later annex's **};")),
    ("gumbo_case", Vector("p.aadl" -> aadl("P",
      "  thread t\n    annex gumbo {**\n      integration\n        guarantee g1: T;\n    **};\n  end t;\n")),
      scala.collection.immutable.Set("~ DA2: a GUMBO subclause named in another case")),
    ("categories", Vector("p.aadl" -> aadl("P",
      // (`thread group g` last: the old scanner reads it as a thread `group` whose end it never finds, and reads nothing
      // after it)
      "  process pr\n  end pr;\n  THREAD Up\n  end Up;\n  device d\n  end d;\n  thread t\n  end t;\n" +
        "  thread group g\n  end g;\n")),
      scala.collection.immutable.Set("~ A2: a classifier the old scanner does not read")),
    ("one_line", Vector("p.aadl" -> aadl("P",
      "  system s end s;\n  system implementation s.i\n  end s.i;\n  thread t\n  end t;\n")),
      scala.collection.immutable.Set("~ old: a one-line classifier read on to a later `end <name>` line",
        "~ old: a classifier inside the extent of a one-line classifier before it")),
    ("two_files", Vector("a.aadl" -> aadl("P", thread), "b.aadl" -> aadl("P", "  thread q\n  end q;\n")),
      scala.collection.immutable.Set("~ ambiguous: a package declared in several files")),
    ("twice", Vector("p.aadl" -> aadl("P", "  thread t\n  end t;\n  thread T\n  end T;\n")),
      scala.collection.immutable.Set("~ ambiguous: a classifier declared twice")))

  def writeModel(dir: Os.Path, files: Vector[(Predef.String, Predef.String)]): Unit = {
    dir.mkdirAll()
    for ((n, s) <- files) (dir / n).writeOver(String(s))
  }

  val tests = Tests {

    * - {
      val root = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((name, files, allowed) <- fixtures) {
        val m = root / name
        writeModel(m, files)
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
        if (!compare(m, (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })) failures += s"$name: the old scanner rejects it"
        val bad = got.filter(k => !k.startsWith("=") && !allowed.contains(k))
        val missing = allowed.filter(k => !got.contains(k))
        if (bad.nonEmpty || missing.nonEmpty) failures += s"$name: unexpected ${bad.mkString(", ")}; missing ${missing.mkString(", ")}; ${ex.take(4).mkString("; ")}"
        if (name != "two_files" && name != "twice" && !got.exists(_.startsWith("="))) failures += s"$name: nothing compared equal"
      }
      root.removeAll()
      assert(failures.isEmpty, failures.mkString("\n"))
    }

    * - {
      // the categories need the particular fact: a projection with a moved end, a dropped subclause, or a dropped
      // classifier is a difference
      val root = Os.tempDir()
      val m = root / "plain"
      writeModel(m, Vector("p.aadl" -> aadl("P", thread)))
      def run(t: ReportUtil.ModelReport => ReportUtil.ModelReport): scala.collection.mutable.TreeSet[Predef.String] = {
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        assert(compare(m, (k, _) => got += k, t))
        got
      }
      def onComponent(f: ReportUtil.ModelComponentReport => scala.Option[ReportUtil.ModelComponentReport]): ReportUtil.ModelReport => ReportUtil.ModelReport =
        r => r(packages = Map.empty[String, ReportUtil.ModelPackageReport] ++ ISZ(r.packages.entries.elements.map(e =>
          (e._1, e._2(components = Map.empty[String, ReportUtil.ModelComponentReport] ++
            ISZ(e._2.components.entries.elements.flatMap(c => f(c._2).map(x => (c._1, x))): _*)))): _*))
      def moved(p: org.sireum.message.Position, d: Int): org.sireum.message.Position =
        org.sireum.message.FlatPos(uriOpt = p.uriOpt, beginLine32 = conversions.Z.toU32(p.beginLine),
          beginColumn32 = conversions.Z.toU32(0), endLine32 = conversions.Z.toU32(p.endLine + Z(d)),
          endColumn32 = conversions.Z.toU32(0), offset32 = conversions.Z.toU32(0), length32 = conversions.Z.toU32(0))
      assert(run(onComponent(c => scala.Some(c(pos = moved(c.pos, 1))))).contains("classifier position differs"))
      assert(run(onComponent(c => scala.Some(c(annexSubclauses = Map.empty)))).contains("GUMBO subclause missing"))
      assert(run(onComponent(c => if (c.annexSubclauses.isEmpty) scala.Some(c) else scala.None)).contains("classifier missing"))
      // a GUMBO end moved earlier with no later annex in the classifier is not the DA2 category
      assert(run(onComponent(c => scala.Some(c(annexSubclauses = Map.empty[String, org.sireum.message.Position] ++
        ISZ(c.annexSubclauses.entries.elements.map(e => (e._1, moved(e._2, -1))): _*))))).contains("GUMBO subclause differs"))
      root.removeAll()
    }

    * - {
      // the selector (DA4) and the readers' behavior on what the old scanner halts on: a file with two packages
      val root = Os.tempDir()
      val m = root / "two"
      writeModel(m, Vector("p.aadl" -> (aadl("P", thread) + aadl("Q", "  thread q\n  end q;\n"))))
      val prop = Parsers_Ext.aadlParserProperty
      try {
        System.setProperty(prop, "legacy")
        val r1 = Reporter.create
        val l = Parsers_Ext.parseAadlModel(m, m, r1)
        assert(l.packages.isEmpty && !r1.hasError && r1.messages.elements.exists(_.level == Level.Warning))
        System.setProperty(prop, "robust")
        val r2 = Reporter.create
        val n = Parsers_Ext.parseAadlModel(m, m, r2)
        assert(n.packages.get(String("P")).nonEmpty && n.packages.get(String("Q")).nonEmpty && !r2.hasError)
        assert(r2.messages.elements.exists(_.text.value.contains("robust parser")), r2.messages)
        // (the header on line 4 (the old scanner: 3), `end producer;` on 11, the subclause on 7 to 10)
        val c = n.packages.get(String("P")).get.components.get(String("producer")).get
        val g = c.annexSubclauses.get(String("GUMBO")).get
        assert(c.pos.beginLine == Z(4) && c.pos.endLine == Z(11) && g.beginLine == Z(7) && g.endLine == Z(10), (c.pos, g))
        System.setProperty(prop, "bogus")
        val r3 = Reporter.create
        assert(Parsers_Ext.aadlParser(r3) == "legacy" && r3.messages.elements.exists(_.text.value.contains("Unknown AADL parser")))
        // a syntax error is a warning, and the recovered classifier is uncertain
        System.setProperty(prop, "robust")
        val m2 = root / "damaged"
        // (a classifier missing its `end t;`: the next classifier's header ends it)
        writeModel(m2, Vector("p.aadl" -> aadl("P", "  thread t\n    features\n      a: out data port;\n  thread u\n  end u;\n")))
        val r4 = Reporter.create
        val d = Parsers_Ext.parseAadlModel(m2, m2, r4)
        assert(!r4.hasError && r4.messages.elements.exists(w => w.level == Level.Warning && w.posOpt.nonEmpty))
        assert(d.packages.get(String("P")).get.components.get(String("t")).get.uncertain.value)
      } finally System.clearProperty(prop)
      root.removeAll()
    }

    * - {
      val counts = scala.collection.mutable.TreeMap[Predef.String, Int]()
      val examples = scala.collection.mutable.HashMap[Predef.String, Vector[Predef.String]]()
      def add(k: Predef.String, e: Predef.String): Unit = {
        counts(k) = counts.getOrElse(k, 0) + 1
        if (e.nonEmpty && examples.getOrElse(k, Vector()).size < 3) examples(k) = examples.getOrElse(k, Vector()) :+ e
      }
      // the model directories, as the system report reads them (`parseAadl` walks one)
      val models = (testRoot / "resources" / "models").list.elements.filter(_.isDir.value)
        .flatMap(_.list.elements.filter(_.isDir.value)).toVector
      var compared = 0
      for (m <- models) if (compare(m, add)) compared += 1
      println(s"[aadlparity] models=${models.size} compared=$compared (the old scanner halts on ${models.size - compared})")
      for ((k, v) <- counts) println(s"[aadlparity] $k: $v${examples.get(k).map(e => s"  e.g. ${e.mkString(" | ")}").getOrElse("")}")
      val bad = counts.keys.filter(k => !k.startsWith("=") && !k.startsWith("~"))
      assert(compared > 100 && bad.isEmpty, bad.mkString(", "))
      assert(counts.getOrElse("= classifier: on its header's line (DA1), same end", 0) > 1000 &&
        counts.getOrElse("= GUMBO subclause equal", 0) > 50)
    }
  }
}
