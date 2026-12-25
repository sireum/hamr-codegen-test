package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.aadl.{AadlIndex, AadlLexer, AadlSymbol, AadlSymbolKind, AadlSyntax, AadlToken, AadlTokenKind}
import org.sireum.hamr.codegen.microkit.plugins.reporting.{AadlLegacyProjection, Parsers_Ext, ReportLookup, ReportUtil}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{FlatPos, Level, Position, Reporter}
import org.sireum.test.TestSuite

/** Criterion 5 for the AADL report, after the Phase 9 switch-over (`RobustParsers-phase9-aadl-plan.md`): the old
  * scanner (`ReportUtil.parseAadl`) is deleted, and its results on Phase 5's parity corpus (the model directories of the
  * test resources) and on the differential fixtures are frozen as the baseline (`resources/aadl-baseline`, DA6; its
  * `approved.md` gives the provenance and the approved differences). Parity is regression against it, by Phase 5's
  * comparison (`RobustParsers-phase5-plan.md`, step 7): every baseline input, projected by `AadlLegacyProjection` over
  * the robust index, gives what the old scanner gave, except in the categories the compatibility matrix (A1–A6) and the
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
  * ambiguity has several declarations in the source. The projection as a whole must also agree with the source's
  * tokens on its own (DA9). Each input gives exactly its approved categories with their counts. Then the fixtures, each
  * with its categories, the tampering negatives, the qualified-package lookups, and the one reader's behavior. */
class AadlReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def robust(m: Os.Path): (Vector[(Os.Path, AadlIndex)], ReportUtil.ModelReport) = {
    val files = Parsers_Ext.aadlFiles(m).elements.toVector.map(f =>
      (f, AadlSyntax.parse(SourceText.create(Some(m.relativize(f).value), f.read), Reporter.create)))
    (files, AadlLegacyProjection.project(ISZ(files: _*), m, m))
  }


  /** compares the model directory `m` with `o`, the old scanner's result on it; `add(category, example)`; `tamper`
    * changes the projection first (for the negative tests) */
  def compareWith(m: Os.Path, o: Map[String, ReportUtil.ModelPackageReport], add: (Predef.String, Predef.String) => Unit,
                  tamper: ReportUtil.ModelReport => ReportUtil.ModelReport = r => r): Unit = {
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
    // the projection as a whole, against the source's tokens on their own (DA9)
    sourceModel(files, m).check(n, ms, add)
  }

  /** a classifier as the source declares it: its file (relative to the model directory), its header's line, the line of
    * the `;` of its `end <name> ;`, and its GUMBO subclauses (the `annex` line, the body's last line) */
  case class SrcClassifier(uri: Predef.String, begin: Z, end: Z, gumbos: Vector[(Z, Z)])

  /** The model directory as its files' tokens declare it, independently of the projection (`AadlLexer`; strings,
    * comments, and annex bodies are single tokens or trivia): each package declaration (case-folded, with its count),
    * and, within each package's own extent (from `package <name>` to its `end <name> ;`, the last before the next
    * package, as a classifier may share the package's name), its classifiers by
    * case-folded name, each declaration's record. A classifier header is a declaration boundary (the file's start, or
    * after `;`, `public`, or `private`), its category words, and its name. */
  case class SrcModel(packages: scala.collection.immutable.Map[Predef.String, Int],
                      classifiers: scala.collection.immutable.Map[Predef.String, scala.collection.immutable.Map[Predef.String, Vector[SrcClassifier]]]) {

    /** Checks the projection `n` against the source (Phase 9, DA9, as after the Codex p9b and p9c reviews; Codex p9d
      * #1: each classifier against its own package's declaration): every package the source declares is in it once,
      * or reported ambiguous when declared in several places; in a package declared once, every classifier the source
      * declares is in it, or reported ambiguous when declared more than once (in any case), and nothing else; each
      * classifier is at its own declaration (file, header line, end line), with as many GUMBO subclauses as the source
      * has (one: projected where the source has it; several: ambiguous, none projected; none: none). */
    def check(n: ReportUtil.ModelReport, ms: Predef.String, add: (Predef.String, Predef.String) => Unit): Unit = {
      val projPackages = (n.packages.keys.elements.map(_.value.toLowerCase) ++ n.ambiguous.elements.map(_.value.toLowerCase)).toVector
      val ambPackages = n.ambiguous.elements.map(_.value.toLowerCase).toSet
      if (projPackages.distinct.size != projPackages.size || projPackages.toSet != packages.keySet ||
        packages.exists { case (k, c) => (c > 1) != ambPackages.contains(k) })
        add("projection: packages not the source's", s"$ms source ${packages.toVector.sorted} projection ${projPackages.sorted}")
      for ((pkgName, np) <- n.packages.entries.elements) {
        val pn = pkgName.value
        val src = classifiers.getOrElse(pn.toLowerCase, scala.collection.immutable.Map())
        val proj = np.components.keys.elements.map(_.value.toLowerCase).toVector
        val amb = np.ambiguous.elements.map(_.value.toLowerCase).toVector
        val ok = proj.distinct.size == proj.size && (proj ++ amb).distinct.size == proj.size + amb.distinct.size &&
          src.forall { case (k, ds) => if (ds.size > 1) amb.contains(k) else proj.contains(k) } &&
          (proj ++ amb).forall(src.contains)
        if (!ok) add("projection: classifiers not the source's", s"$ms $pn source ${src.toVector.map(e => s"${e._1}:${e._2.size}").sorted} projection ${proj.sorted} ambiguous ${amb.sorted}")
        for ((cName, nc) <- np.components.entries.elements) {
          val at = src.get(cName.value.toLowerCase) match {
            case scala.Some(Vector(d)) =>
              val g = nc.annexSubclauses.get(String("GUMBO"))
              val gAmb = ops.ISZOps(nc.ambiguousAnnexes).contains(String("GUMBO"))
              nc.pos.uriOpt == Some(String(d.uri)) && nc.pos.beginLine == d.begin && nc.pos.endLine == d.end &&
                nc.annexSubclauses.keys.elements.forall(_ == String("GUMBO")) && (d.gumbos match {
                  case Vector() => g.isEmpty && !gAmb
                  case Vector((b, e)) => g.nonEmpty && !gAmb && g.get.uriOpt == Some(String(d.uri)) && g.get.beginLine == b && g.get.endLine == e
                  case _ => g.isEmpty && gAmb
                })
            case _ => false
          }
          if (!at) add("projection: a classifier or its GUMBO subclause not where the source has it", s"$ms $pn::${cName.value} ${lines(nc.pos)}")
        }
      }
    }
  }

  /** the source model of the model directory `m` with the files `files` (`SrcModel`) */
  def sourceModel(files: Vector[(Os.Path, AadlIndex)], m: Os.Path): SrcModel = {
    val catWords = scala.collection.immutable.Set("abstract", "bus", "data", "device", "memory", "process", "processor",
      "subprogram", "system", "thread", "virtual", "group", "feature", "implementation", "type")
    def nameAt(ts: Vector[AadlToken], j: Int): scala.Option[(Predef.String, Int)] =
      if (j >= ts.size || ts(j).kind != AadlTokenKind.Ident) scala.None
      else {
        var nm = ts(j).lower.value
        var k = j + 1
        while (k + 1 < ts.size && (ts(k).isPunct(String(".")).value || ts(k).isPunct(String("::")).value) &&
          ts(k + 1).kind == AadlTokenKind.Ident) {
          nm = s"$nm${ts(k).text.value}${ts(k + 1).lower.value}"
          k += 2
        }
        scala.Some((nm, k))
      }
    def boundary(ts: Vector[AadlToken], i: Int): Boolean =
      i == 0 || ts(i - 1).isPunct(String(";")).value || ts(i - 1).isWord(String("public")).value ||
        ts(i - 1).isWord(String("private")).value
    /** the index of the `;` of the first `end <name> ;` at or after `from` */
    def endOf(ts: Vector[AadlToken], from: Int, name: Predef.String): scala.Option[Int] =
      (from until ts.size).find(k => ts(k).isWord(String("end")).value && nameAt(ts, k + 1).exists(x =>
        x._1 == name && x._2 < ts.size && ts(x._2).isPunct(String(";")).value)).map(k => nameAt(ts, k + 1).get._2)
    val pkgCount = scala.collection.mutable.Map[Predef.String, Int]()
    val cls = scala.collection.mutable.Map[Predef.String, scala.collection.mutable.Map[Predef.String, Vector[SrcClassifier]]]()
    for ((f, idx) <- files) {
      val ts = AadlLexer.lex(idx.source, Reporter.create).tokens.elements.toVector.filter(_.kind != AadlTokenKind.Eof)
      def line(t: AadlToken): Z = idx.source.lineOf(t.span.offset)
      def lastLine(t: AadlToken): Z = idx.source.lineOf(t.span.offset + t.span.length - Z(1))
      val uri = m.relativize(f).value.value
      val starts = ts.indices.filter(i => ts(i).isWord(String("package")).value && (i == 0 || ts(i - 1).isPunct(String(";")).value))
      for ((i, si) <- starts.zipWithIndex; (pn, after) <- nameAt(ts, i + 1)) {
        pkgCount(pn) = pkgCount.getOrElse(pn, 0) + 1
        // (the package's own `end <name> ;`: the last before the next package, as a classifier may share its name)
        val next = if (si + 1 < starts.size) starts(si + 1) else ts.size
        val until = (after until next).filter(k => ts(k).isWord(String("end")).value && nameAt(ts, k + 1).exists(x =>
          x._1 == pn && x._2 < next && ts(x._2).isPunct(String(";")).value)).lastOption.getOrElse(next)
        val cs = cls.getOrElseUpdate(pn, scala.collection.mutable.Map())
        for (h <- after until until if boundary(ts, h)) {
          var j = h
          while (j < until && ts(j).kind == AadlTokenKind.Ident && catWords.contains(ts(j).lower.value)) j += 1
          if (j > h) nameAt(ts, j).foreach { case (cn, ca) =>
            endOf(ts, ca, cn).filter(_ < until).foreach { e =>
              val gs = (ca until e - 2).filter(k => ts(k).isWord(String("annex")).value && ts(k + 1).isWord(String("gumbo")).value &&
                ts(k + 2).kind == AadlTokenKind.Annex).map(k => (line(ts(k)), lastLine(ts(k + 2)))).toVector
              cs(cn) = cs.getOrElse(cn, Vector()) :+ SrcClassifier(uri, line(ts(h)), line(ts(e)), gs)
            }
          }
        }
      }
    }
    SrcModel(pkgCount.toMap, cls.map { case (k, v) => (k, v.toMap) }.toMap)
  }

  def lines(p: org.sireum.message.Position): Predef.String = s"${p.uriOpt.getOrElse(String("?"))}:${p.beginLine}-${p.endLine}"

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

  // ---------------------------------------------------------------------- Phase 9: the frozen baseline (§8 step 8)

  /** the frozen baseline of the old scanner (`RobustParsers-phase9-aadl-plan.md`, DA6): `manifest.tsv`, `models.tsv`,
    * `files/<id>.aadl.txt`, `old-values.txt`, `approved.md` */
  val baselineDir: Os.Path = testRoot / "resources" / "aadl-baseline"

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

  /** The old scanner's result as the baseline holds it, completely, one line per record in the maps' order: `P` a package, then its `L` library
    * annexes (annex name, position), its `Y` ambiguous names, and its `K` classifiers (name, position, `uncertain`),
    * each followed by its `G` subclauses (annex name, position), `U` uncertain and `Z` ambiguous annex names; `/` ends
    * the package. The baseline's writer (the Phase 9 generator, archived with the old scanner) wrote it; the replay
    * checks that each frozen result is written back to the same lines. */
  def serialize(o: Map[String, ReportUtil.ModelPackageReport]): Vector[Predef.String] = {
    val b = Vector.newBuilder[Predef.String]
    for ((pn, pk) <- o.entries.elements) {
      b += s"P\t${esc(pn.value)}"
      for ((a, x) <- pk.libraryAnnexes.entries.elements) b += s"L\t${esc(a.value)}\t${posS(x)}"
      for (y <- pk.ambiguous.elements) b += s"Y\t${esc(y.value)}"
      for ((cn, c) <- pk.components.entries.elements) {
        b += s"K\t${esc(cn.value)}\t${posS(c.pos)}\t${c.uncertain}"
        for ((a, x) <- c.annexSubclauses.entries.elements) b += s"G\t${esc(a.value)}\t${posS(x)}"
        for (a <- c.uncertainAnnexes.elements) b += s"U\t${esc(a.value)}"
        for (a <- c.ambiguousAnnexes.elements) b += s"Z\t${esc(a.value)}"
      }
      b += "/"
    }
    b.result()
  }

  /** `serialize`'s inverse */
  def deserialize(ls: Vector[Predef.String]): Map[String, ReportUtil.ModelPackageReport] = {
    def bool(x: Predef.String): B = x match { case "true" => T case "false" => F case _ => sys.error(s"not a B: $x") }
    var r = Map.empty[String, ReportUtil.ModelPackageReport]
    var pkg: Predef.String = null
    var libs = Map.empty[String, Position]
    var ambs = ISZ[String]()
    var comps = Map.empty[String, ReportUtil.ModelComponentReport]
    var cur: Predef.String = null
    var cc: ReportUtil.ModelComponentReport = null
    def flush(): Unit = if (cur != null) { comps = comps + String(cur) ~> cc; cur = null }
    for (l <- ls) {
      val a = l.split("\t", -1)
      a(0) match {
        case "P" if a.length == 2 && pkg == null => pkg = unesc(a(1)); libs = Map.empty; ambs = ISZ(); comps = Map.empty
        case "L" if a.length == 3 && pkg != null && cur == null => libs = libs + String(unesc(a(1))) ~> posR(a(2))
        case "Y" if a.length == 2 && pkg != null && cur == null => ambs = ambs :+ String(unesc(a(1)))
        case "K" if a.length == 4 && pkg != null =>
          flush()
          cur = unesc(a(1))
          cc = ReportUtil.ModelComponentReport(pos = posR(a(2)), annexSubclauses = Map.empty, uncertain = bool(a(3)),
            uncertainAnnexes = ISZ(), ambiguousAnnexes = ISZ())
        case "G" if a.length == 3 && cur != null => cc = cc(annexSubclauses = cc.annexSubclauses + String(unesc(a(1))) ~> posR(a(2)))
        case "U" if a.length == 2 && cur != null => cc = cc(uncertainAnnexes = cc.uncertainAnnexes :+ String(unesc(a(1))))
        case "Z" if a.length == 2 && cur != null => cc = cc(ambiguousAnnexes = cc.ambiguousAnnexes :+ String(unesc(a(1))))
        case "/" if a.length == 1 && pkg != null =>
          flush()
          r = r + String(pkg) ~> ReportUtil.ModelPackageReport(components = comps, libraryAnnexes = libs, ambiguous = ambs)
          pkg = null
        case _ => sys.error(s"not a record: $l")
      }
    }
    if (pkg != null) sys.error("a package without its end")
    r
  }

  /** a model directory's `.aadl` files as the reader lists them (`Parsers_Ext.aadlFiles`), with their relative paths */
  def modelFiles(m: Os.Path): Vector[(Predef.String, Predef.String)] =
    Parsers_Ext.aadlFiles(m).elements.toVector.map(f => (m.relativize(f).value.value, f.read.value))

  def fileId(text: Predef.String): Predef.String = sha256(text).take(16)

  /** a model input's id: its files' relative paths and contents */
  def modelId(fs: Vector[(Predef.String, Predef.String)]): Predef.String =
    sha256(fs.sortBy(_._1).map { case (r, t) => s"$r\u0000${sha256(t)}" }.mkString("\n")).take(16)

  /** the categories of Phase 5's comparison of the projection of `m` against `old`, with their counts */
  def categories(m: Os.Path, old: Map[String, ReportUtil.ModelPackageReport],
                 tamper: ReportUtil.ModelReport => ReportUtil.ModelReport = r => r): scala.collection.immutable.Map[Predef.String, Int] = {
    val c = scala.collection.mutable.TreeMap[Predef.String, Int]()
    compareWith(m, old, (k, _) => c(k) = c.getOrElse(k, 0) + 1, tamper)
    c.toMap
  }

  /** the baseline's old values: by id, whether the old scanner read the input, its serialized result, the approved
    * categories with their counts, and its error */
  case class BOld(read: Boolean, lines: Vector[Predef.String], approved: scala.collection.immutable.Map[Predef.String, Int], error: Predef.String)

  def readOld(f: Os.Path): scala.collection.immutable.Map[Predef.String, BOld] = {
    val r = scala.collection.mutable.LinkedHashMap[Predef.String, BOld]()
    var cur = ""
    for (line <- f.read.value.split("\n") if line.nonEmpty) {
      if (line.startsWith("# ")) {
        val a = line.drop(2).split("\t", -1)
        cur = a(0)
        r(cur) = BOld(a(1) == "read", Vector(), scala.collection.immutable.Map(), "")
      } else if (line.startsWith("A\t")) {
        val a = line.split("\t", -1)
        r(cur) = r(cur).copy(approved = r(cur).approved + (unesc(a(1)) -> a(2).toInt))
      } else if (line.startsWith("E\t")) r(cur) = r(cur).copy(error = unesc(line.drop(2)))
      else r(cur) = r(cur).copy(lines = r(cur).lines :+ line)
    }
    r.toMap
  }

  /** the baseline's frozen counts (`approved.md`): its inputs, those the old scanner read, their serialized lines, and
    * the distinct files */
  val frozenInputs: Int = 86
  val frozenRead: Int = 85
  val frozenLines: Int = 2251
  val frozenFiles: Int = 289

  /** the old scanner's frozen result for the model with files `fs` (an input of the baseline) */
  lazy val frozenOlds: scala.collection.immutable.Map[Predef.String, BOld] = readOld(baselineDir / "old-values.txt")

  def frozen(fs: Vector[(Predef.String, Predef.String)]): Map[String, ReportUtil.ModelPackageReport] = frozenOlds.get(modelId(fs)) match {
    case scala.Some(o) if o.read => deserialize(o.lines)
    case _ => sys.error(s"not read in the baseline: ${fs.map(_._1)}")
  }

  /** compares the model directory `m` (with the files `fs`, an input of the baseline) with the old scanner's frozen
    * result for it */
  def compare(m: Os.Path, fs: Vector[(Predef.String, Predef.String)], add: (Predef.String, Predef.String) => Unit,
              tamper: ReportUtil.ModelReport => ReportUtil.ModelReport = r => r): Unit =
    compareWith(m, frozen(fs), add, tamper)

  /** tampered projections the replay must reject: each package dropped in turn, each classifier dropped in turn, the
    * first classifier renamed, its begin and its end each moved a line, each GUMBO subclause dropped in turn and moved a
    * line, a classifier's GUMBO subclause given to another classifier */
  def tamperings(r: ReportUtil.ModelReport): Vector[ReportUtil.ModelReport] = {
    type CR = ReportUtil.ModelComponentReport
    def lines(p: Position, b: Z, e: Z): Position = FlatPos(uriOpt = p.uriOpt, beginLine32 = conversions.Z.toU32(b),
      beginColumn32 = conversions.Z.toU32(p.beginColumn), endLine32 = conversions.Z.toU32(e), endColumn32 = conversions.Z.toU32(p.endColumn),
      offset32 = conversions.Z.toU32(p.offset), length32 = conversions.Z.toU32(p.length))
    val pkgs = r.packages.entries.elements.toVector
    def withPkg(k: Int, p: ReportUtil.ModelPackageReport): ReportUtil.ModelReport =
      r(packages = Map.empty[String, ReportUtil.ModelPackageReport] ++ ISZ(pkgs.updated(k, (pkgs(k)._1, p)): _*))
    val comps: Vector[(Int, Int)] = for (k <- pkgs.indices.toVector; j <- pkgs(k)._2.components.entries.elements.indices) yield (k, j)
    def withComps(k: Int, cs: Vector[(String, CR)]): ReportUtil.ModelReport =
      withPkg(k, pkgs(k)._2(components = Map.empty[String, CR] ++ ISZ(cs: _*)))
    def cs(k: Int): Vector[(String, CR)] = pkgs(k)._2.components.entries.elements.toVector
    pkgs.indices.toVector.map(k => r(packages = Map.empty[String, ReportUtil.ModelPackageReport] ++ ISZ(pkgs.patch(k, Nil, 1): _*))) ++
      comps.map { case (k, j) => withComps(k, cs(k).patch(j, Nil, 1)) } ++
      comps.take(1).flatMap { case (k, j) =>
        val (n, c) = cs(k)(j)
        Vector(withComps(k, cs(k).updated(j, (String("renamed"), c))),
          withComps(k, cs(k).updated(j, (n, c(pos = lines(c.pos, c.pos.beginLine + Z(1), c.pos.endLine))))),
          withComps(k, cs(k).updated(j, (n, c(pos = lines(c.pos, c.pos.beginLine, c.pos.endLine + Z(1)))))))
      } ++
      comps.filter { case (k, j) => cs(k)(j)._2.annexSubclauses.nonEmpty }.flatMap { case (k, j) =>
        val (n, c) = cs(k)(j)
        val g = c.annexSubclauses.entries.elements.head
        Vector(withComps(k, cs(k).updated(j, (n, c(annexSubclauses = Map.empty)))),
          withComps(k, cs(k).updated(j, (n, c(annexSubclauses = Map.empty[String, Position] + g._1 ~> lines(g._2, g._2.beginLine + Z(1), g._2.endLine)))))) ++
          cs(k).indices.find(i => i != j && cs(k)(i)._2.annexSubclauses.isEmpty).map(i =>
            withComps(k, cs(k).updated(i, (cs(k)(i)._1, cs(k)(i)._2(annexSubclauses = c.annexSubclauses))))).toVector
      }
  }

  /** the projections with one classifier given the position (and subclauses) of a same-named classifier (in any case)
    * of another package, for each such pair (Codex p9d #1) */
  def crossPackage(r: ReportUtil.ModelReport): Vector[ReportUtil.ModelReport] = {
    val pkgs = r.packages.entries.elements.toVector
    for (k <- pkgs.indices.toVector; (cn, c) <- pkgs(k)._2.components.entries.elements.toVector;
         k2 <- pkgs.indices if k2 != k; (cn2, c2) <- pkgs(k2)._2.components.entries.elements.toVector
         if cn2.value.equalsIgnoreCase(cn.value) && (c2.pos.uriOpt != c.pos.uriOpt || c2.pos.beginLine != c.pos.beginLine)) yield {
      val comps = pkgs(k)._2.components.entries.elements.toVector.map(e => if (e._1 == cn) (cn, c(pos = c2.pos, annexSubclauses = c2.annexSubclauses)) else e)
      r(packages = Map.empty[String, ReportUtil.ModelPackageReport] ++ ISZ(pkgs.updated(k, (pkgs(k)._1, pkgs(k)._2(components =
        Map.empty[String, ReportUtil.ModelComponentReport] ++ ISZ(comps: _*)))): _*))
    }
  }

  /** Replays the baseline in `dir` (each input placed under `tmp`): the failures, and the counts of inputs, of those the
    * old scanner read, of their serialized lines, and of the distinct files. The manifest, the models, and the old values
    * must all be there, with unique ids, the same ids and outcomes, the files they name, and the frozen counts; every
    * file must match its id, and every input give exactly its approved categories with their counts, its old values
    * reading back to the same records, and a classifier moved to a same-named one of another package must change them
    * (or, rejected by the old scanner, its projection must agree with the source on its own, and each of its
    * tamperings must not); the tamperings of the fixtures' projections must each change the categories. */
  def replay(dir: Os.Path, tmp: Os.Path): (Vector[Predef.String], Int, Int, Int, Int) = {
    if (!(dir / "manifest.tsv").exists || !(dir / "models.tsv").exists || !(dir / "old-values.txt").exists)
      return (Vector(s"the baseline at $dir lacks its manifest, its models, or its old values"), 0, 0, 0, 0)
    val olds = readOld(dir / "old-values.txt")
    def tsv(f: Os.Path): Vector[Array[Predef.String]] = f.read.value.split("\n").drop(1).filter(_.nonEmpty).map(_.split("\t", -1)).toVector
    val rows = tsv(dir / "manifest.tsv")
    val modRows = tsv(dir / "models.tsv")
    var fails = Vector[Predef.String]()
    val ids = rows.map(_(0))
    if (ids.distinct.size != ids.size) fails :+= "the manifest repeats an id"
    // (a model directory without `.aadl` files has no rows in the models)
    if (ids.toSet != olds.keySet || rows.filter(_(2) != "0").map(_(0)).toSet != modRows.map(_(0)).toSet)
      fails :+= s"the manifest, the models, and the old values differ in ids"
    val fileIds = modRows.map(_(2)).distinct
    for (f <- fileIds) {
      val p = dir / "files" / s"$f.aadl.txt"
      if (!p.exists) fails :+= s"file $f missing" else if (fileId(p.read.value) != f) fails :+= s"file $f differs from its id"
    }
    var read = 0
    var lines = 0
    var crossChecked = 0
    var rejectedTampered = 0
    for (a <- rows if olds.contains(a(0))) {
      val (id, outcome, n) = (a(0), a(1), a(2).toInt)
      val old = olds(id)
      if ((if (old.read) "read" else "rejected") != outcome) fails :+= s"$id: the manifest and the old values differ"
      val fs = modRows.filter(_(0) == id).map(x => (unesc(x(1)), x(2)))
      val m = tmp / id
      m.mkdirAll()
      val texts = for ((r, f) <- fs) yield {
        val t = (dir / "files" / s"$f.aadl.txt").read.value
        (m / r).up.mkdirAll()
        (m / r).writeOver(String(t))
        (r, t)
      }
      if (fs.size != n || modelId(texts) != id) fails :+= s"$id: its files differ from its id"
      if (old.read) {
        read += 1
        lines += old.lines.size
        val cats = try {
          val o = deserialize(old.lines)
          if (serialize(o) != old.lines) fails :+= s"$id: its old values do not read back to the same records"
          categories(m, o)
        } catch { case e: Throwable => scala.collection.immutable.Map(s"an exception: $e" -> 1) }
        if (cats != old.approved) {
          val diff = (cats.keySet ++ old.approved.keySet).filter(k => cats.get(k) != old.approved.get(k)).take(4)
          fails :+= s"$id (${a(3).take(80)}): ${diff.map(k => s"$k ${old.approved.getOrElse(k, 0)} -> ${cats.getOrElse(k, 0)}").mkString("; ")}"
        }
        // (a classifier given the position of a same-named one in another package is a difference, Codex p9d #1; the
        // first such pair of each input, as each check projects the model again)
        val (_, nw) = robust(m)
        for (t <- crossPackage(nw).take(1)) {
          crossChecked += 1
          val o = deserialize(old.lines)
          if (categories(m, o, _ => t) == old.approved) fails :+= s"$id: a classifier at another package's same-named one not detected"
        }
      } else {
        // what the old scanner rejected: the projection against the source on its own, and its tamperings each a
        // difference (Codex p9d #2)
        try {
          val (files, nw) = robust(m)
          val src = sourceModel(files, m)
          def problems(r: ReportUtil.ModelReport): Vector[Predef.String] = {
            val b = Vector.newBuilder[Predef.String]
            src.check(r, id, (k, e) => b += s"$k: $e")
            b.result()
          }
          val ps = problems(nw)
          if (ps.nonEmpty) fails :+= s"$id (rejected by the old scanner): ${ps.take(3).mkString("; ")}"
          for ((t, k) <- (tamperings(nw) ++ crossPackage(nw)).zipWithIndex) {
            rejectedTampered += 1
            if (problems(t).isEmpty) fails :+= s"$id (rejected by the old scanner): tampering $k not detected"
          }
        } catch { case e: Throwable => fails :+= s"$id: the projection throws on what the old scanner rejected: $e" }
      }
    }
    // (the negatives must have run: on the inputs with same-named classifiers in two packages, and on what the old
    // scanner rejected)
    if (crossChecked == 0 || (rows.exists(_(1) == "rejected") && rejectedTampered == 0))
      fails :+= s"the negatives did not run: $crossChecked cross-package, $rejectedTampered on rejected inputs"
    println(s"[aadlreplay] negatives: cross-package on $crossChecked inputs, $rejectedTampered tamperings of rejected inputs")
    if (rows.size != frozenInputs || read != frozenRead || lines != frozenLines || fileIds.size != frozenFiles)
      fails :+= s"${rows.size} inputs, $read read, $lines lines, ${fileIds.size} files; frozen: $frozenInputs, $frozenRead, $frozenLines, $frozenFiles"
    // (the replay detects tampering: the fixtures' projections, tampered, against their frozen values)
    for ((name, fs, _) <- fixtures) {
      val id = modelId(fs)
      olds.get(id) match {
        case scala.Some(old) if old.read =>
          val m = tmp / s"negative-$id"
          writeModel(m, fs)
          val o = deserialize(old.lines)
          for ((t, k) <- tamperings(robust(m)._2).zipWithIndex)
            if (categories(m, o, _ => t) == old.approved) fails :+= s"$name: tampering $k not detected"
        case _ => fails :+= s"$name: not read in the baseline"
      }
    }
    (fails, rows.size, read, lines, fileIds.size)
  }

  val tests = Tests {

    * - {
      // the replay (Phase 9 step 2): every baseline input, projected, gives exactly its approved categories against the
      // old scanner's frozen result; a damaged baseline fails
      val bdir = baselineDir
      assert(bdir.exists, s"no baseline at $bdir")
      locally {
        val tmp = Os.tempDir()
        try {
          val (fails, rows, read, lines, files) = replay(bdir, tmp / "replay")
          println(s"[aadlreplay] $rows inputs ($files files); the old scanner read $read ($lines lines); ${fails.size} failures")
          for (x <- fails.take(20)) println(s"[aadlreplay]   $x")
          assert(fails.isEmpty)
          def broken(name: Predef.String, damage: Os.Path => Unit): Unit = {
            val d = tmp / name.replace(' ', '-')
            bdir.copyOverTo(d)
            damage(d)
            assert(replay(d, tmp / s"${name.replace(' ', '-')}-replay")._1.nonEmpty, s"a baseline with $name replays")
          }
          val firstRead = (bdir / "manifest.tsv").read.value.split("\n").find(_.split("\t", -1).lift(1).contains("read")).get
          val firstId = firstRead.split("\t")(0)
          def dropRow(d: Os.Path): Unit =
            (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.split("\n").filter(_ != firstRead).mkString("", "\n", "\n")))
          def dropOld(d: Os.Path): Unit = {
            val ls = (d / "old-values.txt").read.value.split("\n").toVector
            val k = ls.indexWhere(_ == s"# $firstId\tread")
            val e = ls.indexWhere(_.startsWith("# "), k + 1)
            (d / "old-values.txt").writeOver(String((ls.take(k) ++ (if (e < 0) Vector() else ls.drop(e))).mkString("", "\n", "\n")))
          }
          def dropModelFile(d: Os.Path): Unit = {
            val ls = (d / "models.tsv").read.value.split("\n").toVector
            val k = ls.indexWhere(_.startsWith(s"$firstId\t"))
            (d / "models.tsv").writeOver(String(ls.patch(k, Nil, 1).mkString("", "\n", "\n")))
          }
          broken("no manifest", d => (d / "manifest.tsv").remove())
          broken("no models", d => (d / "models.tsv").remove())
          broken("no old values", d => (d / "old-values.txt").remove())
          broken("a row dropped", dropRow)
          broken("a record dropped", dropOld)
          broken("a row and its record dropped", d => { dropRow(d); dropOld(d) })
          broken("a model's file dropped", dropModelFile)
          broken("an outcome changed", d => (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.replace(firstRead, firstRead.replace("\tread\t", "\trejected\t")))))
        } finally tmp.removeAll()
      }
    }

    * - {
      val root = Os.tempDir()
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((name, files, allowed) <- fixtures) {
        val m = root / name
        writeModel(m, files)
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        val ex = scala.collection.mutable.ArrayBuffer[Predef.String]()
        compare(m, files, (k, e) => { got += k; if (!k.startsWith("=")) ex += s"$k: $e" })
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
      val plain = fixtures.find(_._1 == "plain").get._2
      writeModel(m, plain)
      def run(t: ReportUtil.ModelReport => ReportUtil.ModelReport): scala.collection.mutable.TreeSet[Predef.String] = {
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        compare(m, plain, (k, _) => got += k, t)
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
        val fs = fixtures.find(_._1 == fixture).get._2
        if (!m.exists) writeModel(m, fs)
        val got = scala.collection.mutable.TreeSet[Predef.String]()
        compare(m, fs, (k, _) => got += k, t)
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
      // the one reader (since the Phase 9 switch-over; a leftover selector setting is ignored, DA7): a file with two
      // packages, which the old scanner halted on, is read; a syntax error is a warning and the recovered classifier
      // uncertain; no note
      val root = Os.tempDir()
      val m = root / "two"
      writeModel(m, Vector("p.aadl" -> (aadl("P", thread) + aadl("Q", "  thread q\n  end q;\n"))))
      val prop = "org.sireum.hamr.codegen.parsers.aadl"
      try {
        System.setProperty(prop, "legacy")
        val r2 = Reporter.create
        val n = Parsers_Ext.parseAadlModel(m, m, r2)
        assert(n.packages.get(String("P")).nonEmpty && n.packages.get(String("Q")).nonEmpty && !r2.hasError)
        assert(r2.messages.isEmpty, r2.messages)
        // (the header on line 4 (the old scanner: 3), `end producer;` on 11, the subclause on 7 to 10)
        val c = n.packages.get(String("P")).get.components.get(String("producer")).get
        val g = c.annexSubclauses.get(String("GUMBO")).get
        assert(c.pos.beginLine == Z(4) && c.pos.endLine == Z(11) && g.beginLine == Z(7) && g.endLine == Z(10), (c.pos, g))
        val m2 = root / "damaged"
        // (a classifier missing its `end t;`: the next classifier's header ends it)
        writeModel(m2, Vector("p.aadl" -> aadl("P", "  thread t\n    features\n      a: out data port;\n  thread u\n  end u;\n")))
        val r4 = Reporter.create
        val d = Parsers_Ext.parseAadlModel(m2, m2, r4)
        assert(!r4.hasError && r4.messages.elements.exists(w => w.level == Level.Warning && w.posOpt.nonEmpty))
        assert(!r4.messages.elements.exists(_.text.value.contains("robust parser")), r4.messages)
        assert(d.packages.get(String("P")).get.components.get(String("t")).get.uncertain.value)
      } finally System.clearProperty(prop)
      root.removeAll()
    }
  }
}
