package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.aadl.{AadlIndex, AadlLexer, AadlSymbol, AadlSymbolKind, AadlSyntax, AadlToken, AadlTokenKind}
import org.sireum.hamr.codegen.microkit.plugins.reporting.{AadlLegacyProjection, Parsers_Ext, ReportLookup, ReportUtil}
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
  * Library annexes are listed, not compared (A5); iteration order is not compared (A6). Each category is allowed only
  * when the source confirms the projection (Codex p5b #7; by the files' tokens, p5d #1, #2): a classifier position's
  * first line holds its header and its last the first `end <name> ;` after it, a GUMBO subclause's first line its
  * `annex gumbo` and its last its body's (within its classifier, as many subclauses as the source has), and an
  * ambiguity has several declarations in the source. */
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
    // The source checks read the files' tokens (`AadlLexer`, which the OSATE oracle ties to OSATE's own model): strings,
    // comments, and annex bodies are single tokens or trivia, so text inside them is never taken for a header or an
    // `end` (Codex p5d #1, #2)
    val lexed: Vector[(AadlIndex, Vector[AadlToken])] = files.map { case (_, idx) =>
      (idx, AadlLexer.lex(idx.source, Reporter.create).tokens.elements.toVector.filter(_.kind != AadlTokenKind.Eof)) }
    def lineOfTok(idx: AadlIndex, t: AadlToken): Z = idx.source.lineOf(t.span.offset)
    def lastLineOfTok(idx: AadlIndex, t: AadlToken): Z = idx.source.lineOf(t.span.offset + t.span.length - Z(1))
    /** the files (with their tokens) of position `p` */
    def fileOf(p: org.sireum.message.Position): Vector[(AadlIndex, Vector[AadlToken])] =
      lexed.filter { case (idx, _) => files.exists { case (f, i2) => (i2 eq idx) && AadlLegacyProjection.linePos(idx,
        org.sireum.hamr.codegen.common.parsers.Span(0, 0), f, m, m).uriOpt == p.uriOpt } }
    val catWords = scala.collection.immutable.Set("abstract", "bus", "data", "device", "memory", "process", "processor",
      "subprogram", "system", "thread", "virtual", "group", "feature", "implementation", "type")
    /** a name `T`, `T.i`, or `A::B` at token `j`, case-folded, and the index after it */
    def nameAt(ts: Vector[AadlToken], j: Int): scala.Option[(Predef.String, Int)] =
      if (j >= ts.size || ts(j).kind != AadlTokenKind.Ident) scala.None
      else {
        var n = ts(j).lower.value
        var k = j + 1
        while (k + 1 < ts.size && (ts(k).isPunct(String(".")).value || ts(k).isPunct(String("::")).value) &&
          ts(k + 1).kind == AadlTokenKind.Ident) {
          n = s"$n${ts(k).text.value}${ts(k + 1).lower.value}"
          k += 2
        }
        scala.Some((n, k))
      }
    /** whether token `i` starts a declaration: the file's first, or after `;`, `public`, or `private` */
    def boundary(ts: Vector[AadlToken], i: Int): Boolean =
      i == 0 || ts(i - 1).isPunct(String(";")).value || ts(i - 1).isWord(String("public")).value ||
        ts(i - 1).isWord(String("private")).value
    /** a classifier header for `name` (any case) at token `i`: its category words, then the name; the index after it */
    def headerAt(ts: Vector[AadlToken], i: Int, name: Predef.String): scala.Option[Int] = {
      if (!boundary(ts, i)) return scala.None
      var j = i
      while (j < ts.size && ts(j).kind == AadlTokenKind.Ident && catWords.contains(ts(j).lower.value)) j += 1
      if (j == i) return scala.None
      nameAt(ts, j) match {
        case scala.Some((n, k)) if n == name.toLowerCase => scala.Some(k)
        case _ => scala.None
      }
    }
    /** whether the source confirms `p` as classifier `name`'s position: a header for it on `p`'s first line, and the
      * first `end <name> ;` after it on `p`'s last */
    def classifierAt(p: org.sireum.message.Position, name: Predef.String): Boolean = fileOf(p).exists { case (idx, ts) =>
      ts.indices.exists(i => lineOfTok(idx, ts(i)) == p.beginLine && (headerAt(ts, i, name) match {
        case scala.Some(a) =>
          (a until ts.size).find(k => ts(k).isWord(String("end")).value && nameAt(ts, k + 1).exists(x =>
            x._1 == name.toLowerCase && x._2 < ts.size && ts(x._2).isPunct(String(";")).value))
            .exists(k => lineOfTok(idx, ts(nameAt(ts, k + 1).get._2)) == p.endLine)
        case _ => false
      }))
    }
    /** the GUMBO subclause headers in classifier position `c`: `annex gumbo` (any case) and its body token, each as
      * (the header's line, the body's last line, the name as written) */
    def gumboHeaders(c: org.sireum.message.Position): Vector[(Z, Z, Predef.String)] = fileOf(c).flatMap { case (idx, ts) =>
      (0 until ts.size - 2).filter(i => ts(i).isWord(String("annex")).value && ts(i + 1).isWord(String("gumbo")).value &&
        ts(i + 2).kind == AadlTokenKind.Annex && c.beginLine <= lineOfTok(idx, ts(i)) && lineOfTok(idx, ts(i)) <= c.endLine)
        .map(i => (lineOfTok(idx, ts(i)), lastLineOfTok(idx, ts(i + 2)), ts(i + 1).text.value))
    }
    /** whether the source confirms `g` as a GUMBO subclause's position within classifier position `c` */
    def gumboAt(g: org.sireum.message.Position, c: org.sireum.message.Position): Boolean =
      g.uriOpt == c.uriOpt && gumboHeaders(c).exists(h => h._1 == g.beginLine && h._2 == g.endLine)
    /** the files with a `package <pkg>` declaration (any case) */
    def packageFiles(pkg: Predef.String): Vector[AadlIndex] = lexed.filter { case (_, ts) =>
      ts.indices.exists(i => ts(i).isWord(String("package")).value && (i == 0 || ts(i - 1).isPunct(String(";")).value) &&
        nameAt(ts, i + 1).exists(_._1 == pkg.toLowerCase)) }.map(_._1)
    /** the classifier headers for `name` (any case) in the files of package `pkg` */
    def headersOf(pkg: Predef.String, name: Predef.String): Int = lexed.filter(x => packageFiles(pkg).exists(_ eq x._1))
      .map { case (_, ts) => ts.indices.count(i => headerAt(ts, i, name).nonEmpty) }.sum
    /** whether the source confirms the projection of classifier `name` (`nc`) and of its GUMBO subclauses: as many as
      * the source has (one: projected; several: ambiguous, none projected; none: none), each where the source has it */
    def projectedAt(name: Predef.String, nc: ReportUtil.ModelComponentReport): Boolean = {
      val n = gumboHeaders(nc.pos).size
      val g = nc.annexSubclauses.get(String("GUMBO"))
      val amb = ops.ISZOps(nc.ambiguousAnnexes).contains(String("GUMBO"))
      classifierAt(nc.pos, name) && nc.annexSubclauses.entries.elements.forall(e => gumboAt(e._2, nc.pos)) &&
        (if (n == 0) g.isEmpty && !amb else if (n == 1) g.nonEmpty && !amb else g.isEmpty && amb)
    }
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
                else if (nc.pos.beginLine == oc.pos.beginLine + Z(1) && nc.pos.endLine == oc.pos.endLine &&
                  classifierAt(nc.pos, cn))
                  add("= classifier: on its header's line (DA1), same end", "")
                else if (nc.pos.beginLine == oc.pos.beginLine + Z(1) && classifierAt(nc.pos, cn) &&
                  classifier(pn, cn).exists { case (idx, c) =>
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
                      gumboAt(ng, nc.pos) && gumboHeaders(nc.pos).size == 1 &&
                      // (the old end is a later annex's: another annex of the classifier ends on that line)
                      syms.exists { case (idx, c) =>
                        idx.owned(c.id, (k: AadlSymbolKind.Type) => k == AadlSymbolKind.AnnexSubclause).elements.exists(a =>
                          a.lower.value != "gumbo" && idx.source.lineOf(a.span.offset + a.span.length - 1) == og.endLine) })
                      add("~ DA2: the old scanner ended the GUMBO subclause at a later annex's **};", gex)
                    else add("GUMBO subclause differs", gex)
                  case (None(), Some(ng)) =>
                    if (gumboAt(ng, nc.pos) && gumboHeaders(nc.pos).size == 1 && gumboHeaders(nc.pos).exists(h => h._1 == ng.beginLine && h._3 != "GUMBO") &&
                      syms.exists { case (idx, c) => gumbo(idx, c).exists(a => a.category.value != "GUMBO") })
                      add("~ DA2: a GUMBO subclause named in another case", s"$ms $pn::$cn")
                    else add("GUMBO subclause added", s"$ms $pn::$cn ${lines(ng)}")
                  case (Some(og), None()) =>
                    if (ops.ISZOps(nc.ambiguousAnnexes).contains(String("GUMBO")) && gumboHeaders(nc.pos).size > 1) add("~ ambiguous: several GUMBO subclauses", s"$ms $pn::$cn")
                    else add("GUMBO subclause missing", s"$ms $pn::$cn ${lines(og)}")
                }
              case _ =>
                if (ops.ISZOps(np.ambiguous).contains(cName) && classifier(pn, cn, anyCase = true).size > 1 &&
                  headersOf(pn, cn) > 1)
                  add("~ ambiguous: a classifier declared twice", s"$ms $pn::$cn")
                else add("classifier missing", s"$ms $pn::$cn ${lines(oc.pos)}")
            }
          }
          for ((cName, nc) <- np.components.entries.elements if op.components.get(cName).isEmpty) {
            val syms = classifier(pn, cName.value)
            /** `c`'s header is inside the extent the old scanner gave a one-line classifier before it */
            def swallowed(idx: AadlIndex, c: AadlSymbol): Boolean = {
              val h = idx.source.lineOf(c.span.offset)
              op.components.entries.elements.exists { case (on, oc) =>
                oc.pos.beginLine < h && h <= oc.pos.endLine && classifier(pn, on.value).exists { case (idx2, c2) =>
                  (idx2 eq idx) && oneLine(idx2, c2, oc.pos.endLine) }
              }
            }
            if (syms.nonEmpty && syms.forall { case (idx, c) => !oldReads(idx, c) } && projectedAt(cName.value, nc))
              add("~ A2: a classifier the old scanner does not read", "")
            else if (syms.nonEmpty && syms.forall { case (idx, c) => swallowed(idx, c) } && projectedAt(cName.value, nc))
              add("~ old: a classifier inside the extent of a one-line classifier before it", s"$ms $pn::${cName.value}")
            else add("classifier added", s"$ms $pn::${cName.value}")
          }
        case _ =>
          if (ops.ISZOps(n.ambiguous).contains(pkgName) &&
            files.map { case (_, idx) => idx.symbols.elements.count(p => p.kind == AadlSymbolKind.Package && p.name.value == pn) }.sum > 1 &&
            packageFiles(pn).size > 1)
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
    // (an A2 classifier with a GUMBO subclause: a comment holding `end pr;`, and the annex header split over lines with
    // comments between its tokens)
    ("a2_gumbo", Vector("p.aadl" -> aadl("P",
      "  process pr\n    features -- end pr;\n      p: in data port;\n    properties\n      Source_Text => (\"end pr;\");\n" +
        "    annex -- the contract\n      -- (its name next)\n" +
        "      GUMBO\n      {**\n      integration\n        guarantee g1: T;\n    **};\n  end pr;\n  thread t\n  end t;\n")),
      scala.collection.immutable.Set("~ A2: a classifier the old scanner does not read")),
    // (a subclause on its classifier's header line)
    ("a2_inline", Vector("p.aadl" -> aadl("P",
      "  process pr annex GUMBO {** integration guarantee g1: T; **};\n  end pr;\n  thread t\n  end t;\n")),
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
      // each allowed category needs the source to confirm the projection (Codex p5b #7): a tampered projection on the
      // category's own fixture is a difference
      val root = Os.tempDir()
      def run(fixture: Predef.String, t: ReportUtil.ModelReport => ReportUtil.ModelReport): scala.collection.mutable.TreeSet[Predef.String] = {
        val m = root / fixture
        if (!m.exists) writeModel(m, fixtures.find(_._1 == fixture).get._2)
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        assert(compare(m, (k, _) => got += k, t))
        got
      }
      type Pos = org.sireum.message.Position
      def atLines(p: Pos, b: Z, e: Z): Pos =
        org.sireum.message.FlatPos(uriOpt = p.uriOpt, beginLine32 = conversions.Z.toU32(b),
          beginColumn32 = conversions.Z.toU32(0), endLine32 = conversions.Z.toU32(e),
          endColumn32 = conversions.Z.toU32(0), offset32 = conversions.Z.toU32(0), length32 = conversions.Z.toU32(0))
      def pkgs(r: ReportUtil.ModelReport, f: ReportUtil.ModelPackageReport => ReportUtil.ModelPackageReport): ReportUtil.ModelReport =
        r(packages = Map.empty[String, ReportUtil.ModelPackageReport] ++ ISZ(r.packages.entries.elements.map(e => (e._1, f(e._2))): _*))
      def comps(f: (String, ReportUtil.ModelComponentReport) => ReportUtil.ModelComponentReport): ReportUtil.ModelReport => ReportUtil.ModelReport =
        r => pkgs(r, p => p(components = Map.empty[String, ReportUtil.ModelComponentReport] ++
          ISZ(p.components.entries.elements.map(c => (c._1, f(c._1, c._2))): _*)))
      def gumbos(f: Pos => Pos): ReportUtil.ModelReport => ReportUtil.ModelReport = comps((_, c) =>
        c(annexSubclauses = Map.empty[String, Pos] ++ ISZ(c.annexSubclauses.entries.elements.map(e => (e._1, f(e._2))): _*)))
      def check(fixture: Predef.String, t: ReportUtil.ModelReport => ReportUtil.ModelReport, category: Predef.String,
                difference: Predef.String): Unit = {
        val clean = run(fixture, r => r)
        assert(clean.contains(category), (fixture, clean))
        val got = run(fixture, t)
        assert(!got.contains(category) && got.contains(difference), (fixture, got))
      }
      // DA2, a later annex: the GUMBO end moved to its begin line (still earlier than the old scanner's end)
      check("later_annex", gumbos(g => atLines(g, g.beginLine, g.beginLine)),
        "~ DA2: the old scanner ended the GUMBO subclause at a later annex's **};", "GUMBO subclause differs")
      // DA2, another case: the subclause moved to its classifier's header line, or its file changed
      check("gumbo_case", gumbos(g => atLines(g, g.beginLine - Z(1), g.endLine)),
        "~ DA2: a GUMBO subclause named in another case", "GUMBO subclause added")
      check("gumbo_case", gumbos(g => org.sireum.message.FlatPos(uriOpt = Some(String("elsewhere.aadl")),
        beginLine32 = conversions.Z.toU32(g.beginLine), beginColumn32 = conversions.Z.toU32(0),
        endLine32 = conversions.Z.toU32(g.endLine), endColumn32 = conversions.Z.toU32(0),
        offset32 = conversions.Z.toU32(0), length32 = conversions.Z.toU32(0))),
        "~ DA2: a GUMBO subclause named in another case", "GUMBO subclause added")
      // A2: an added classifier's position one line off
      check("categories", comps((_, c) => c(pos = atLines(c.pos, c.pos.beginLine + Z(1), c.pos.endLine))),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      // A2 with a subclause: the subclause dropped, its end on the comment holding `end pr;`, its subclause one line off
      check("a2_gumbo", comps((n, c) => if (n == String("pr")) c(annexSubclauses = Map.empty) else c),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      check("a2_gumbo", comps((n, c) => if (n == String("pr")) c(pos = atLines(c.pos, c.pos.beginLine, c.pos.beginLine + Z(1))) else c),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      check("a2_gumbo", gumbos(g => atLines(g, g.beginLine + Z(1), g.endLine)),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      // (its end on the line of the string holding `end pr;`; an inline subclause dropped)
      check("a2_gumbo", comps((n, c) => if (n == String("pr")) c(pos = atLines(c.pos, c.pos.beginLine, c.pos.beginLine + Z(4))) else c),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      check("a2_inline", comps((n, c) => if (n == String("pr")) c(annexSubclauses = Map.empty) else c),
        "~ A2: a classifier the old scanner does not read", "classifier added")
      // one-line classifiers: the one after it ending a line late
      check("one_line", comps((n, c) => if (n == String("s.i")) c(pos = atLines(c.pos, c.pos.beginLine, c.pos.endLine + Z(1))) else c),
        "~ old: a classifier inside the extent of a one-line classifier before it", "classifier added")
      check("one_line", comps((n, c) => if (n == String("s")) c(pos = atLines(c.pos, c.pos.beginLine, c.pos.endLine + Z(1))) else c),
        "~ old: a one-line classifier read on to a later `end <name>` line", "classifier position differs")
      // false ambiguity: a package, a classifier, a GUMBO subclause declared once, dropped and called ambiguous
      def falsely(r: ReportUtil.ModelReport): ReportUtil.ModelReport = r(packages = Map.empty, ambiguous = r.packages.keys)
      assert(run("plain", falsely).contains("package missing"))
      assert(run("plain", r => pkgs(r, p => p(components = Map.empty, ambiguous = p.components.keys))).contains("classifier missing"))
      assert(run("plain", comps((_, c) => if (c.annexSubclauses.isEmpty) c else
        c(annexSubclauses = Map.empty, ambiguousAnnexes = c.annexSubclauses.keys))).contains("GUMBO subclause missing"))
      root.removeAll()
    }

    * - {
      // a qualified package name (Codex p5b #1): the README's classifier path `P::Q::T.i` is package `P::Q` and
      // classifier `T.i`, and the robust reader's projection has both
      assert(ReportUtil.splitClassifier(ISZ(String("P"), String("Q"), String("T.i"))) == ((String("P::Q"), String("T.i"))))
      assert(ReportUtil.splitClassifier(ISZ(String("T"))) == ((String(""), String("T"))))
      assert(ReportUtil.splitClassifier(ISZ[String]()) == ((String(""), String(""))))
      val root = Os.tempDir()
      val m = root / "qualified"
      writeModel(m, Vector("pq.aadl" -> aadl("P::Q", thread)))
      val (_, n) = robust(m)
      val r = Reporter.create
      val (pn, cn) = ReportUtil.splitClassifier(ISZ(String("P"), String("Q"), String("producer.i")))
      val pkg = ReportLookup.aadlPackage(n, pn, r)
      assert(pkg.nonEmpty, r.messages)
      assert(ReportLookup.aadlClassifier(pkg.get, pn, cn, r).nonEmpty, r.messages)
      val t = ReportLookup.aadlClassifier(pkg.get, pn, String("producer"), r)
      assert(t.nonEmpty && ReportLookup.aadlSubclause(t.get, String("GUMBO"), "P::Q::producer", r).nonEmpty, r.messages)
      assert(r.messages.isEmpty, r.messages)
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
