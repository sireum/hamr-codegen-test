package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.rust._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{RustContainers, RustParser}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 0 spike checks for the new Rust/Verus item-level parser (RobustParsers-requirements.md
  * §11, Phase 0): over every `.rs` file under the test resources and results, the token stream
  * round-trips, nothing crashes, GUMBO clause ids per function match the current reporting parser
  * on the fields both produce, and parse times are recorded against the current parser. */
class RustParserSpikeTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** every .rs file, found by a direct walk (ignore-aware tools skip generated output) */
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

  /** write `lines` to `<dir>/<name>.txt` when the `parsers.report` property (or `PARSERS_REPORT`)
    * names a directory */
  def report(name: Predef.String, lines: Vector[Predef.String]): Unit =
    scala.Option(System.getProperty("parsers.report")).orElse(scala.Option(System.getenv("PARSERS_REPORT"))).foreach { d =>
      java.nio.file.Files.write(java.nio.file.Paths.get(d, s"$name.txt"), lines.mkString("\n").getBytes("UTF-8"))
    }

  def lexNew(f: Os.Path, reporter: Reporter): RustTokens =
    RustLexer.lex(SourceText.create(Some(f.name), f.read), reporter)

  val tests = Tests {

    * - {
      // round trip + no crash
      var files = 0
      var withLexErrors = 0
      var withParseErrors = 0
      var opaque = 0
      var tokenCount = 0L
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val failuresInfo = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val errorHistogram = scala.collection.mutable.Map[Predef.String, Int]().withDefaultValue(0)
      for (f <- corpus) {
        files += 1
        val reporter = Reporter.create
        try {
          val toks = lexNew(f, reporter)
          tokenCount += toks.tokens.size.toLong
          val err = ParserCorpus.lossless(
            toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
            toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
          if (err.nonEmpty) failures += s"lossless: $f: $err"
          val idx = RustItemParser.parse(toks, reporter)
          if (idx.lexErrors > 0) withLexErrors += 1
          if (idx.parseErrors > 0) {
            withParseErrors += 1
            failuresInfo += s"parse errors (${idx.parseErrors}): $f: ${reporter.errors.elements.take(2).map(e => s"${e.posOpt.map(_.beginLine).getOrElse(Z(0))}: ${e.text.value}").mkString("; ")}"
            for (e <- reporter.errors.elements) errorHistogram(e.text.value.replaceAll("'[^']*'", "'_'")) += 1
          }
          opaque += idx.opaqueMacroCalls.toInt
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"crash: $f: $e"
        }
      }
      println(s"[spike] files=$files tokens=$tokenCount lexErrorFiles=$withLexErrors parseErrorFiles=$withParseErrors opaqueMacroCalls=$opaque")
      for (x <- failures.take(30)) println(s"[spike] $x")
      for (x <- failuresInfo.take(40)) println(s"[spike] $x")
      for ((m, n) <- errorHistogram.toList.sortBy(-_._2).take(25)) println(s"[spike] ERRORS $n x $m")
      assert(files > 0)
      assert(failures.isEmpty)
      assert(withLexErrors == 0 && withParseErrors == 0)
    }

    * - {
      // GUMBO parity with the current reporting parser (the legacy parser keeps only clauses inside
      // markers in user-modifiable files). Functions are matched inside their enclosing
      // declaration: legacy top-level functions, impls (named by the trait or type after `impl`),
      // traits, and extern blocks must align one to one, in source order, with the new ones outside
      // modules and function bodies (which the legacy scanner does not index; those are counted).
      // Inside a matched container both sides must have
      // the same method names; where the new side has several of one name, the legacy map kept the
      // last, which is the one compared. Per owner and clause kind, the ordered sequence of
      // non-synthetic ids must be equal, and synthetic ids present in the same clauses. Spans: where
      // the legacy position is calibrated (the text of its line declares the function), each old
      // id position must lie in the new id comment and the old clause end in the new entry. Legacy
      // positions drift after constructs the old scanner skips (TODO.md): counted as skewed.
      case class Cont(key: Predef.String, hidden: Boolean, fns: Vector[RustItem])
      def head(t: Predef.String): Predef.String = "[A-Za-z0-9_]+".r.findFirstIn(t).getOrElse("")
      var compared = 0
      var oldFailed = 0
      var owners = 0
      var calibrated = 0
      var skewed = 0
      var collapsed = 0
      var hidden = 0
      var externFns = 0
      var pairs = 0
      var attributeFormOnly = 0
      var nonMarkerKeywordRegions = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val synthetic = scala.collection.immutable.Set("AADL_Requirement", "Monitor_Requirement")
      for (f <- corpus) {
        val userModifiable = f.name.value.endsWith("_app.rs")
        val oldReporter = Reporter.create
        val oldOpt: Option[RustContainers.RustFile] =
          try {
            System.setProperty("org.sireum.silenthalt", "true")
            val r = RustParser.parse(f, f.up, userModifiable, oldReporter)
            if (oldReporter.hasError) None() else Some(r)
          } catch {
            case scala.util.control.NonFatal(_) => None()
          } finally System.setProperty("org.sireum.silenthalt", "false")
        oldOpt match {
          case Some(old) =>
            compared += 1
            // legacy containers; a top-level function is a container of its own
            val olds: Vector[(Predef.String, Vector[RustContainers.RustFn])] = old.items.elements.toVector.flatMap {
              case fn: RustContainers.RustFn => Vector((s"fn ${fn.name.value}", Vector(fn)))
              case i: RustContainers.RustImpl => Vector((s"impl ${head(i.name.value)}", i.methods.values.elements.toVector))
              case t: RustContainers.RustTrait => Vector((s"trait ${t.name.value}", t.methods.values.elements.toVector))
              case e: RustContainers.RustExtern => Vector(("extern", e.methods.values.elements.toVector))
              case _ => Vector()
            }
            val idx = RustItemParser.parse(lexNew(f, Reporter.create), Reporter.create)
            val src = idx.source
            val textLines = f.read.value.split("\n", -1)
            def fnLine(name: Predef.String) = ("\\bfn\\s+" + java.util.regex.Pattern.quote(name) + "\\b").r
            val news = scala.collection.mutable.ArrayBuffer[Cont]()
            def walk(is: Vector[RustItem], hid: Boolean): Unit = for ((i, at) <- is.zipWithIndex) {
              val kids = i.children.elements.toVector
              val fns = kids.filter(_.kind == RustItemKind.Fn)
              i.kind match {
                // the legacy scanner reads `extern` up to the next `{` as an extern block: so
                // `extern "C" fn f() {` is one without methods, and `extern crate c;` takes the
                // brace of the next item that has one (merging with it when that is an extern block)
                case RustItemKind.Fn if i.qualifiers.elements.exists(_.value.startsWith("extern")) =>
                  news += Cont("extern", hid, Vector()); externFns += 1; walk(kids, true)
                case RustItemKind.ExternCrate =>
                  externFns += 1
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
            walk(idx.items.elements.toVector, false)
            // the legacy scanner indexes nothing inside modules or bodies, so those never align
            val visible = news.filterNot(_.hidden)
            hidden += news.size - visible.size

            def compare(ofn: RustContainers.RustFn, nfn: RustItem): Unit = {
              owners += 1
              // calibrated by the text alone, so a wrong new span cannot excuse itself
              val ol = ofn.pos.beginLine.toInt
              val cal = ol >= 1 && ol <= textLines.length && fnLine(ofn.name.value).findFirstIn(textLines(ol - 1)).nonEmpty
              if (cal) {
                calibrated += 1
                if (src.lineOf(nfn.nameSpanOpt.get.offset) != ofn.pos.beginLine)
                  failures += s"$f: ${nfn.pathString.value}: name on line ${src.lineOf(nfn.nameSpanOpt.get.offset)}, legacy and text say $ol"
              } else skewed += 1
              for ((kw, blockOpt) <- Vector(("requires", ofn.requires), ("ensures", ofn.ensures))) {
                val oldCl: Vector[RustContainers.GumboClause] = blockOpt match {
                  case Some(b) => b.gumboClauses.elements.toVector
                  case _ => Vector()
                }
                val newClauses = nfn.clauses.elements.toVector.filter(_.keyword.value == kw)
                val newEntries = newClauses
                  .flatMap(_.entries.elements.toVector).filter(e => !userModifiable || e.markerOpt.nonEmpty)
                  .flatMap(e => e.gumboOpt match {
                    case Some(g) => Vector((g, e))
                    case _ => Vector()
                  })
                // the legacy scanner does not read `#[verus_spec(…)]` clauses (spike report §B)
                val attrOnly = oldCl.isEmpty && newEntries.nonEmpty && newClauses.forall(_.form == SpecForm.Attribute)
                // nor markers other than `BEGIN MARKER …` (older generated files: `BEGIN COMPUTE ENSURES …`)
                val legacyMarker = userModifiable && oldCl.isEmpty && newEntries.nonEmpty &&
                  newEntries.forall(x => !x._2.markerOpt.map(_.value.startsWith("MARKER ")).getOrElse(true))
                val oldReal = oldCl.filter(c => !synthetic.contains(c.id.value.trim))
                val newReal = newEntries.filter(x => !synthetic.contains(x._1.id.value.trim))
                val where = s"$f: ${nfn.pathString.value} $kw"
                if (attrOnly) attributeFormOnly += 1
                else if (legacyMarker) nonMarkerKeywordRegions += 1
                else if (oldReal.map(_.id.value.trim) != newReal.map(_._1.id.value.trim))
                  failures += s"$where: ids old=${oldReal.map(_.id.value.trim)} new=${newReal.map(_._1.id.value.trim)}"
                else if (cal) for ((oc, (g, e)) <- oldReal.zip(newReal)) {
                  pairs += 1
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
                  if (ns.size > 1) collapsed += 1
                  compare(o, ns.maxBy(_.span.offset.toLong))
                }
                n += 1
              }
            }
            while (n < visible.size) skipNew()
          case _ => oldFailed += 1
        }
      }
      println(s"[spike] GUMBO parity: compared=$compared oldParserFailed=$oldFailed owners=$owners calibrated=$calibrated " +
        s"skewedLegacyPositions=$skewed collapsedSameNamed=$collapsed inModulesOrBodies=$hidden externItemsReadAsBlocks=$externFns attributeFormOnly=$attributeFormOnly " +
        s"legacyUnrecognizedMarkers=$nonMarkerKeywordRegions spanPairs=$pairs failures=${failures.size}")
      report("parity", failures.toVector)
      for (d <- failures.take(20)) println(s"[spike] PARITY $d")
      assert(compared > 0 && pairs > 0)
      assert(failures.isEmpty)
      // the exclusions must stay what they are, so a regression cannot hide by moving owners there
      assert(oldFailed <= compared * 7 / 100 && skewed <= owners * 2 / 100 && hidden <= owners * 2 / 100 &&
        attributeFormOnly <= 80 && nonMarkerKeywordRegions <= 1 && collapsed == 0)
    }

    * - {
      // GUMBOX / contracts.rs doc ids (inventory §A) against an independent text oracle: each id in
      // a `/** … */` comment belongs to the next `fn` after the comment
      val comment = "(?s)/\\*\\*(?!/)(.*?)\\*/".r
      val title = "^\\s*guarantee\\s+(\\S+)".r
      val contract = "^\\s*(?:initialize|compute|integration)\\s+(assume|guarantee|case)\\s+(\\S+)".r
      val idLine = "(?m)^\\s*\\* (assume|assumes|guarantee)\\s+(\\S+)\\s*$".r
      val nextFn = "\\bfn\\s+([A-Za-z0-9_]+)".r
      var files = 0
      var ids = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (f <- corpus if f.name.value.endsWith("_GUMBOX.rs") || f.name.value == "contracts.rs") {
        files += 1
        val text = f.read.value
        val expected: Vector[(Predef.String, Predef.String, Predef.String)] = comment.findAllMatchIn(text).toVector.flatMap { m =>
          val body = m.group(1)
          // the owner by name and by the code-point offset of that name
          val owner = nextFn.findFirstMatchIn(text.substring(m.end)).map(x =>
            s"${x.group(1)}@${text.codePointCount(0, m.end + x.start(1))}").getOrElse("<none>")
          val heads = contract.findFirstMatchIn(body).map(x => (x.group(1), x.group(2)))
            .orElse(title.findFirstMatchIn(body).map(x => ("guarantee", x.group(1)))).toVector
          (heads ++ idLine.findAllMatchIn(body).map(x => (x.group(1), x.group(2)))).map(x => (x._1, x._2, owner))
        }
        val idx = RustItemParser.parse(lexNew(f, Reporter.create), Reporter.create)
        val actual = idx.docIds.elements.toVector.map(d => (d.kind.value, d.id.value,
          idx.functions.elements.filter(_.path == d.ownerPath).map(o => s"${o.name.value}@${o.nameSpanOpt.get.offset}").mkString("/")))
        ids += actual.size
        if (actual != expected) failures += s"$f: missing ${expected.diff(actual).take(3)} extra ${actual.diff(expected).take(3)}"
      }
      println(s"[spike] doc ids: files=$files ids=$ids failures=${failures.size}")
      report("docids", failures.toVector)
      for (x <- failures.take(20)) println(s"[spike] DOCID $x")
      assert(files > 0 && ids > 0)
      assert(failures.isEmpty)
    }

    * - {
      // timing baseline: whole corpus, new vs old (old only where it succeeds), after warm-up
      def timeNew(): Long = {
        val t0 = System.nanoTime
        for (f <- corpus) RustItemParser.parse(lexNew(f, Reporter.create), Reporter.create)
        System.nanoTime - t0
      }
      def timeOld(): Long = {
        val t0 = System.nanoTime
        System.setProperty("org.sireum.silenthalt", "true")
        try {
          for (f <- corpus) {
            try RustParser.parse(f, f.up, f.name.value.endsWith("_app.rs"), Reporter.create)
            catch { case scala.util.control.NonFatal(_) => }
          }
        } finally System.setProperty("org.sireum.silenthalt", "false")
        System.nanoTime - t0
      }
      for (_ <- 0 until 2) { timeNew(); timeOld() }
      val news = (0 until 5).map(_ => timeNew()).sorted
      val olds = (0 until 5).map(_ => timeOld()).sorted
      val bytes = corpus.map(_.size.toLong).sum
      println(s"[spike] timing over ${corpus.size} files, $bytes bytes (includes file reads): " +
        s"new median ${news(2) / 1000000} ms (min ${news.head / 1000000}, max ${news.last / 1000000}); " +
        s"old median ${olds(2) / 1000000} ms (min ${olds.head / 1000000}, max ${olds.last / 1000000})")
      // largest file, parse only (no I/O)
      val big = corpus.maxBy(_.size.toLong)
      val text = big.read
      def once(): Long = {
        val t0 = System.nanoTime
        RustItemParser.parseText(Some(big.name), text, Reporter.create)
        System.nanoTime - t0
      }
      for (_ <- 0 until 5) once()
      val bs = (0 until 9).map(_ => once()).sorted
      val lines = text.value.count(_ == '\n')
      println(s"[spike] largest file ${big.name} ($lines lines, ${big.size} bytes): median ${bs(4) / 1000} us, max ${bs.last / 1000} us")
      assert(true)
    }

    * - {
      // generated Rust inside the expected-result bundles: no crash, round trip, error counts
      val entries = ParserCorpus.bundleEntries(testRoot, Vector(".rs"))
      var lexErr = 0
      var parseErr = 0
      var tokens = 0L
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((label, content) <- entries) {
        try {
          val reporter = Reporter.create
          val toks = RustLexer.lex(SourceText.create(Some(String(label)), String(content)), reporter)
          tokens += toks.tokens.size.toLong
          val err = ParserCorpus.lossless(
            toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
            toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
          if (err.nonEmpty) failures += s"round trip: $label: $err"
          val idx = RustItemParser.parse(toks, reporter)
          if (idx.lexErrors > 0) lexErr += 1
          if (idx.parseErrors > 0) {
            parseErr += 1
            failures += s"parse errors: $label: ${reporter.errors.elements.take(2).map(_.text.value).mkString("; ")}"
          }
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"crash: $label: $e"
        }
      }
      println(s"[spike] bundles: rsEntries=${entries.size} tokens=$tokens lexErrorEntries=$lexErr parseErrorEntries=$parseErr")
      for (x <- failures.take(20)) println(s"[spike] $x")
      assert(entries.nonEmpty)
      assert(failures.isEmpty && lexErr == 0 && parseErr == 0)
    }

    * - {
      // scaling: the largest corpus file repeated 1, 2, 4, 8, 16 times (parse + index, no I/O)
      val big = corpus.maxBy(_.size.toLong)
      val text = big.read.value
      for (k <- Vector(1, 2, 4, 8, 16)) {
        val t = String(Vector.fill(k)(text).mkString("\n"))
        def once(): Long = {
          val t0 = System.nanoTime
          RustItemParser.parseText(None(), t, Reporter.create).fnsByPath(String("f"))
          System.nanoTime - t0
        }
        for (_ <- 0 until 3) once()
        val ts = (0 until 7).map(_ => once()).sorted
        val lines = t.value.count(_ == '\n') + 1
        println(f"[spike] scaling x$k%-2d $lines%6d lines ${t.value.length}%8d chars: median ${ts(3) / 1000}%7d us, max ${ts.last / 1000}%7d us, ${ts(3).toDouble / lines}%.0f ns/line")
      }
      // lookup latency on a built index: fnsByPath and gumboClauses, after the first (memoizing) call
      val idx = RustItemParser.parseText(None(), String(text), Reporter.create)
      val paths = idx.functions.elements.map(_.pathString).toVector
      idx.fnsByPath(paths.head)
      val n = 100000
      val t0 = System.nanoTime
      var found = 0L
      for (i <- 0 until n) found += idx.fnsByPath(paths(i % paths.size)).size.toLong
      val t1 = System.nanoTime
      for (i <- 0 until n) idx.gumboClauses(paths(i % paths.size), String("x"))
      val t2 = System.nanoTime
      println(f"[spike] lookups over ${paths.size} functions: fnsByPath ${(t1 - t0).toDouble / n}%.0f ns/call, gumboClauses ${(t2 - t1).toDouble / n}%.0f ns/call")
      assert(found >= n.toLong)
    }

    * - {
      // construction scaling on adversarial shapes (review p1 #10): N vs 4N must grow roughly
      // linearly (a quadratic accumulation would grow ~16x), measured after warm-up
      val marker = (i: Int) => s"// BEGIN M$i\nfn m$i() {}\n// END M$i\n"
      val shapes = Vector[(Predef.String, Int => Predef.String)](
        ("flat statements", n => "fn f() {\n" + ";\n" * n + "}\n"),
        ("flat let statements", n => "fn f() {\n" + "let x = 1;\n" * n + "}\n"),
        ("many items", n => "fn f() {}\n" * n),
        ("many fields", n => "struct S {\n" + (0 until n).map(i => s"  f$i: u8,\n").mkString + "}\n"),
        ("many markers", n => (0 until n).map(marker).mkString),
        ("malformed lines", n => "fn f() {\n" + "@ @ ;\n" * n + "}\n" + "@@ junk ;\n" * n),
        ("long && chain", n => "fn f() { if " + "a && " * n + "b {} }\n"),
        ("many clause entries", n => "verus! { fn f() requires " + "x > 0,\n" * n + " { } }\n"),
        // (Codex review p5, findings 7 and 8)
        ("cfg_attr arguments", n => "#[cfg_attr(all(), " + "allow(dead_code), " * n + "inline)] fn f() {}\n"),
        ("expression attributes", n => "fn f() { let _ = " + "#[verus_spec(with)] " * n + "g(); }\n"),
        ("attributed closures", n => "fn f() {\n" + "let _ = #[verus_spec(ensures true)] |x: u8| -> u8 { x };\n" * n + "}\n"),
        ("loop attributes", n => "#[verus_spec] fn f() { " + "#[verus_spec(invariant true)] " * n + "loop { } }\n"),
        // (Codex review p8, findings 4 and 6: uncertain items with a derived record among them, and the records of one item
        // with an error in each attribute)
        ("uncertain items", n => "#[verus_verify(dual_spec)] fn g() {}\n" + "fn f() {}\n" * n + ")\n"),
        ("dual_spec attributes", n => "#[verus_verify(dual_spec(s), bad)]\n" * n + "fn f() {}\n"))
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((label, gen) <- shapes) {
        def time(n: Int): Long = {
          val t = String(gen(n))
          def once(): Long = {
            val t0 = System.nanoTime
            val idx = RustItemParser.parseText(None(), t, Reporter.create)
            idx.fnsByPath(String("f"))
            idx.allBindings
            System.nanoTime - t0
          }
          for (_ <- 0 until 2) once()
          // the fastest of five runs: other load on the machine only adds time
          (0 until 5).map(_ => once()).min
        }
        val n = 5000
        val t1 = time(n)
        val t4 = time(4 * n)
        val ratio = t4.toDouble / scala.math.max(1L, t1).toDouble
        println(f"[spike] construction $label%-20s N=$n%d ${t1 / 1000}%7d us, 4N ${t4 / 1000}%7d us, ratio $ratio%.1f")
        if (ratio > 9.0) failures += f"$label: ratio $ratio%.1f"
      }
      // the lookup maps alone, built on first use, for repeated and for distinct names
      for ((label, gen, look) <- Vector[(Predef.String, Int => Predef.String, RustIndex => Unit)](
        ("repeated bindings", n => "fn f() {\n" + "let x = 1;\n" * n + "}\n", idx => idx.bindings(Z(1), String("x"))),
        ("distinct bindings", n => "fn f() {\n" + (0 until n).map(i => s"let x$i = 1;\n").mkString + "}\n", idx => idx.bindings(Z(1), String("x1"))),
        ("repeated functions", n => "fn f() {}\n" * n, idx => idx.fnsByPath(String("f"))),
        ("distinct functions", n => (0 until n).map(i => s"fn f$i() {}\n").mkString, idx => idx.fnsByPath(String("f1"))),
        // (Codex review p8, finding 5: `symbolAt` at every entry of one function with many clauses)
        ("symbolAt in one item", n => "verus! { proof fn f() {\n" + "loop invariant true { break; }\n" * n + "} }\n",
          idx => for (c <- idx.allItems(Z(0)).innerClauses; e <- c.entries) idx.symbolAt(e.span.offset)))) {
        def time(n: Int): Long = (0 until 5).map { _ =>
          val idx = RustItemParser.parseText(None(), String(gen(n)), Reporter.create)
          idx.allBindings
          idx.functions
          val t0 = System.nanoTime
          look(idx)
          System.nanoTime - t0
        }.min
        time(2000)
        val (t1, t4) = (time(10000), time(40000))
        val ratio = t4.toDouble / scala.math.max(1L, t1).toDouble
        println(f"[spike] lookup map $label%-20s N=10000 ${t1 / 1000}%7d us, 4N ${t4 / 1000}%7d us, ratio $ratio%.1f")
        if (ratio > 9.0) failures += f"$label: ratio $ratio%.1f"
      }
      assert(failures.isEmpty, failures.mkString("; "))
    }

    * - {
      // vstd and Verus examples at the pinned commit (d17fbd0), when extracted to the directory in
      // the `verus.corpus` system property (or VERUS_CORPUS). Phase 2 measures its progress here: files
      // with errors, and what is recognized but not parsed yet, by kind.
      val dirOpt = scala.Option(System.getProperty("verus.corpus")).orElse(scala.Option(System.getenv("VERUS_CORPUS")))
      dirOpt match {
        case scala.Some(dir) =>
          val files = {
            val r = scala.collection.mutable.ArrayBuffer[Os.Path]()
            def rec(d: java.io.File): Unit = {
              val es = d.listFiles()
              if (es != null) for (e <- es.sortBy(_.getName)) {
                if (e.isDirectory) rec(e) else if (e.getName.endsWith(".rs")) r += Os.path(e.getPath)
              }
            }
            rec(new java.io.File(dir))
            r.toVector
          }
          var errFiles = 0
          var lossy = 0
          val errs = scala.collection.mutable.ArrayBuffer[Predef.String]()
          val all = scala.collection.mutable.ArrayBuffer[Predef.String]()
          val unparsed = scala.collection.mutable.TreeMap[Predef.String, Int]().withDefaultValue(0)
          val unrecorded = scala.collection.mutable.ArrayBuffer[Predef.String]()
          var entries = 0
          for (f <- files) {
            val reporter = Reporter.create
            val toks = lexNew(f, reporter)
            val err = ParserCorpus.lossless(
              toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
              toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
            if (err.nonEmpty) lossy += 1
            val idx = RustItemParser.parse(toks, reporter)
            val opaque = idx.regions.elements.filter(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque)
            for (g <- opaque) unparsed(g.reason.value) += 1
            val opaqueAt = opaque.map(_.span.offset).toSet
            for (i <- idx.allItems.elements; c <- i.clauses.elements ++ i.innerClauses.elements; e <- c.entries.elements) {
              entries += 1
              // in a file without errors every entry has a whole tree (that of an argument of `with` is its pattern)
              def broken(n: org.sireum.hamr.codegen.common.parsers.SyntaxNode[RustNodeKind.Type]): Boolean = n.kind == RustNodeKind.Error || n.children.elements.exists(broken)
              if (idx.errorCount == 0 && !opaqueAt(e.span.offset) && (e.nodeOpt match { case Some(n) => broken(n) || (c.keyword.value != "with" && n.span.end != e.span.end); case _ => true })) unrecorded += s"$f: ${idx.source.text(e.span).value.take(60)}"
            }
            if (idx.errorCount > 0) {
              errFiles += 1
              errs += s"${f.value.value.substring(dir.length)}: ${reporter.errors.elements.take(2).map(_.text.value).mkString("; ")}"
              for (e <- reporter.errors.elements)
                all += s"${f.value.value.substring(dir.length)}:${e.posOpt.map(_.beginLine).getOrElse(Z(0))}: ${e.text.value}"
            }
          }
          println(s"[spike] verus d17fbd0 vstd+examples: files=${files.size} lossy=$lossy filesWithErrors=$errFiles")
          println(s"[spike] verus clause entries: $entries; not parsed yet: ${unparsed.map(u => s"${u._1} ${u._2}").mkString(", ")}")
          for (e <- errs.take(40)) println(s"[spike] VERUS $e")
          report("verus", all.toVector)
          assert(files.nonEmpty && lossy == 0)
          assert(unrecorded.isEmpty, unrecorded.take(3))
          // (70 at the start of Phase 2)
          assert(errFiles == 0)
        case _ => println("[spike] verus corpus not supplied (verus.corpus / VERUS_CORPUS); skipped")
      }
    }

    * - {
      // Phase 2 oracle (plan, "Oracle"): an independent resolver on syn and verus_syn at the pin, which reads the attribute
      // form with verus_syn's `SignatureSpecAttr`, `LoopSpec`, and `WithSpecOnExpr`, and the arguments of `calc!`,
      // `atomic_with_ghost!`, and `struct_with_invariants!` with the parsers of `builtin_macros` (`orc5`, in the review
      // archive). Each directory in the `parsers.oracle` system property (separated by the path separator) holds `files.txt` and the dump
      // `<i>.o` of its i-th file. Bindings (name, kind, mutability, mode), clause entries (span, keyword, the recorded owner,
      // and the scope around it), what each name use sees and resolves to, and the trees (node kinds and spans, but of
      // patterns, which the bindings compare) must agree, and only the files listed in `expectedErrors` may be left out for
      // an error here. The oracle
      // cannot see into `box` patterns (nightly, which syn keeps as tokens), and it binds the names of `with`, `by`, and
      // `atomically (au)` where they are entries here; a constant keeps only `ensures`. Our trees keep three shapes
      // otherwise: `&&x` is one reference and `x.0.0` one field access (the lexer's `&&` and `0.0` are one token each), and
      // the generic arguments of a turbofish are types; and a bodiless function has no block, where syn has one.
      scala.Option(System.getProperty("parsers.oracle")) match {
        case scala.Some(dirs) =>
          var (files, ours, bindings, entries, uses, nodes, shapes) = (0, 0, 0, 0, 0, 0, 0)
          // the files that syn accepts and this parser rejects, each for a reason recorded in the plan (step 11): nightly
          // syntax in rustc, and probes with `cfg_attr(any(), …)`; another one would leave the comparison unseen
          val expectedErrors = Vector("rustc_hir_analysis/src/check/compare_impl_item.rs", "rustc_mir_build/src/builder/matches/mod.rs",
            "rustc_mir_build/src/builder/custom/mod.rs", "rustc_mir_build/src/thir/pattern/check_match.rs", "orc5w/pr/5.rs", "orc5w/pr/7.rs")
          val diffs = scala.collection.mutable.ArrayBuffer[Predef.String]()
          val boxed = scala.collection.mutable.TreeSet[Predef.String]()
          val boxPattern = "(Some|Ok|Err)?\\(box |box \\[".r
          for (dir <- dirs.split(java.io.File.pathSeparator).toVector) {
            val list = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(dir, "files.txt")), "UTF-8").linesIterator.toVector
            for ((f, i) <- list.zipWithIndex if new java.io.File(s"$dir/$i.o").exists) {
              val O = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(s"$dir/$i.o")), "UTF-8").linesIterator.toVector
              if (!O.exists(x => x.startsWith("SYNERR") || x.startsWith("VERR"))) {
                val src = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(f)), "UTF-8")
                val r = Reporter.create
                val idx = RustItemParser.parseText(None(), String(src), r)
                if (r.hasError.value) { ours += 1; if (!expectedErrors.exists(x => f.endsWith(x))) diffs += s"$f: rejected here, not by the oracle: ${r.errors.elements.head.text.value}" } else {
                  files += 1
                  val d = scala.collection.mutable.ArrayBuffer[Predef.String]()
                  def line(o: Int): Int = src.codePoints().limit(o.toLong).filter(_ == '\n').count().toInt + 1
                  // bindings
                  val bs = idx.allBindings.elements.toVector.map(b => (b, b.nameSpan.offset.toInt))
                  val mine = bs.map { case (b, o) => s"B $o ${b.name.value} ${b.kind} ${b.mutable} ${b.mode.value}".trim }
                  val theirs = O.filter(_.startsWith("B ")).map(_.trim)
                  bindings += theirs.size
                  def multi(v: Vector[Predef.String]) = v.groupBy(identity).map(x => x._1 -> x._2.size)
                  val (cx, cy) = (multi(theirs), multi(mine))
                  for ((x, n) <- cx if cy.getOrElse(x, 0) < n) d += s"$f:${line(x.split(" ")(1).toInt)}: binding missing: $x"
                  for ((x, n) <- cy if cx.getOrElse(x, 0) < n) d += s"$f:${line(x.split(" ")(1).toInt)}: binding extra: $x"
                  // clause entries with their keywords, and the `when` and `via` parts, which the oracle takes as entries
                  // (`S Clause lo:hi parent`, then `K lo:hi keyword context:offset`)
                  val ok = O.filter(_.startsWith("K ")).map(_.trim.split(" "))
                  val oe = ok.map(w => s"K ${w(1)} ${w(2)}")
                  val skip = scala.collection.immutable.Set("with", "by", "atomically")
                  val ue = (for (it <- idx.allItems.elements.toVector; c <- it.clauses.elements ++ it.innerClauses.elements
                                 if !skip.contains(c.keyword.value) && !(c.context == ClauseContext.Constant && c.keyword.value != "ensures"); e <- c.entries.elements)
                    yield s"K ${e.span.offset}:${e.span.end} ${c.keyword.value}") ++
                    (for (it <- idx.allItems.elements.toVector; c <- it.clauses.elements ++ it.innerClauses.elements if c.context != ClauseContext.Constant;
                          q <- c.parts.elements if q.keyword.value == "when" || q.keyword.value == "via") yield s"K ${q.entry.span.offset}:${q.entry.span.end} ${q.keyword.value}")
                  entries += oe.size
                  val (eo, eu) = (multi(oe), multi(ue))
                  for ((x, n) <- eo if eu.getOrElse(x, 0) < n) d += s"$f:${line(x.split(" ")(1).split(":")(0).toInt)}: entry missing: $x"
                  for ((x, n) <- eu if eo.getOrElse(x, 0) < n) d += s"$f:${line(x.split(" ")(1).split(":")(0).toInt)}: entry extra: $x"
                  // the owner of each entry: the nearest scope around it that is not one a contract adds (a result, the names
                  // of `with`, an atomic spec's permissions, a loop's iterator), by its kind and start
                  val added = scala.collection.immutable.Set("Return", "With", "AtomicSpec", "AtomicUpdate", "LoopIterator", "Iterated", "Clause")
                  val oOwner = { val last = scala.collection.mutable.HashMap[Predef.String, (Predef.String, Predef.String)](); val r = scala.collection.mutable.ArrayBuffer[(Predef.String, Predef.String)]()
                    for (w <- O.filter(_.startsWith("S ")).map(_.trim.split(" "))) {
                      if (w(1) == "Clause") { var p = w(3); var k = last.get(p); while (k.exists(x => added.contains(x._1))) { p = k.get._2; k = last.get(p) }; r += (w(2) -> s"${k.map(_._1).getOrElse("-")} ${p.split(":")(0)}") }
                      last(w(2)) = (w(1), w(3)) }
                    r.toVector }
                  val scopeById = idx.allScopes.elements.toVector.map(x => x.id.toInt -> x).toMap
                  def owner(id: Int): Predef.String = { var o = scopeById.get(id).flatMap(x => scopeById.get(x.parent.toInt)); while (o.exists(x => added.contains(x.kind.toString))) o = scopeById.get(o.get.parent.toInt); o.map(x => s"${x.kind} ${x.span.offset}").getOrElse("- -") }
                  val uOwner = (for (it <- idx.allItems.elements.toVector; c <- it.clauses.elements ++ it.innerClauses.elements; e <- c.entries.elements ++ c.parts.elements.map(_.entry)) yield
                    s"${e.span.offset}:${e.span.end}" -> owner(e.scope.toInt)).groupBy(_._1).map(x => x._1 -> x._2.map(_._2).toSet)
                  for ((e, o) <- oOwner if !uOwner.getOrElse(e, scala.collection.immutable.Set[Predef.String]()).contains(o)) d += s"$f:${line(e.split(":")(0).toInt)}: the entry at $e belongs to $o, not ${uOwner.getOrElse(e, scala.collection.immutable.Set[Predef.String]()).mkString(", ")}"
                  // the owner the clause records: its context and the first token of `ownerSpan`, against the construct the oracle
                  // was in (`fn`, `atomically` of an atomic spec or a call, the loop's keyword, the closure's first token, `assert`,
                  // `const` or `static`, `assume_specification`)
                  val uRec = (for (it <- idx.allItems.elements.toVector; c <- it.clauses.elements ++ it.innerClauses.elements; e <- c.entries.elements ++ c.parts.elements.map(_.entry)) yield
                    s"${e.span.offset}:${e.span.end}" -> s"${c.context}:${c.ownerSpan.offset}").groupBy(_._1).map(x => x._1 -> x._2.map(_._2).toSet)
                  for (w <- ok if !uRec.getOrElse(w(1), scala.collection.immutable.Set[Predef.String]()).contains(w(3))) d += s"$f:${line(w(1).split(":")(0).toInt)}: the entry at ${w(1)} is recorded as ${uRec.getOrElse(w(1), scala.collection.immutable.Set[Predef.String]()).mkString(", ")}, not ${w(3)}"
                  // trees, from after leading attributes and doc comments on both sides
                  val cps = src.codePoints().toArray
                  def rr(lo: Int, e: Int): Predef.String = { var a = lo; var go = true
                    def ws(i0: Int): Int = { var i = i0; while (i < e && Character.isWhitespace(cps(i))) i += 1; i }
                    while (go) { var i = a
                      if (i + 2 < e && cps(i) == '/' && cps(i + 1) == '/' && (cps(i + 2) == '/' || cps(i + 2) == '!')) { while (i < e && cps(i) != '\n') i += 1; i = ws(i); if (i < e) a = i else go = false }
                      else if (i + 2 < e && cps(i) == '/' && cps(i + 1) == '*' && (cps(i + 2) == '*' || cps(i + 2) == '!')) { i += 2; while (i + 1 < e && !(cps(i) == '*' && cps(i + 1) == '/')) i += 1; i = ws(i + 2); if (i < e) a = i else go = false }
                      else if (i < e && cps(i) == '#') { i += 1; if (cps(i) == '!') i += 1
                        if (cps(i) == '[') { var dd = 0; var more = true; while (more && i < e) { if (cps(i) == '[') dd += 1 else if (cps(i) == ']') dd -= 1; i += 1; if (dd == 0) more = false }; i = ws(i); if (i < e) a = i else go = false } else go = false }
                      else go = false }
                    s"$a:$e" }
                  def shape(x: Predef.String): Boolean = { val w = x.split(" "); val ab = w(2).split(":"); val (lo, hi) = (ab(0).toInt, ab(1).toInt)
                    (w(1) == "Block" && cps(lo) != '{' && cps(lo) != '\'') || (w(1) == "Unary" && lo > 0 && cps(lo - 1) == '&' && cps(lo) == '&') ||
                      (w(1) == "Field" && hi + 1 < cps.length && cps(hi) == '.' && Character.isDigit(cps(hi + 1)) && Character.isDigit(cps(hi - 1))) || {
                      val before = new Predef.String(cps, scala.math.max(0, lo - 120), lo - scala.math.max(0, lo - 120)); val t = before.lastIndexOf("::<")
                      t >= 0 && !before.substring(t).contains(">") } }
                  val onlyOurs = scala.collection.immutable.Set("Type", "EmptyStmt", "Quantifier", "BulletList", "View", "Error", "Trigger", "Atomically", "ProofFn")
                  val ns = scala.collection.mutable.ArrayBuffer[Predef.String]()
                  for (it <- idx.allItems.elements) it.body match {
                    case Some(b) =>
                      val st = scala.collection.mutable.Stack[org.sireum.hamr.codegen.common.parsers.SyntaxNode[RustNodeKind.Type]]()
                      b.nodeOpt match { case Some(n) => st.push(n); case _ => }
                      for (c <- it.clauses.elements ++ it.innerClauses.elements; e <- c.entries.elements ++ (if (c.context == ClauseContext.Call) Vector() else c.parts.elements.toVector).map(_.entry)
                           if !(c.keyword.value == "with" && c.context != ClauseContext.Call) && c.keyword.value != "by" && c.keyword.value != "atomically" &&
                             !(c.context == ClauseContext.Constant && c.keyword.value != "ensures")) e.nodeOpt match { case Some(n) => st.push(n); case _ => }
                      while (st.nonEmpty) {
                        val n = st.pop()
                        if (!onlyOurs.contains(n.kind.toString) && !n.kind.toString.startsWith("Pat")) ns += s"N ${n.kind} ${rr(n.span.offset.toInt, n.span.end.toInt)}"
                        if (!(n.kind == RustNodeKind.Trigger && cps(n.span.offset.toInt + 1) == '!')) n.children.elements.foreach(st.push(_))
                      }
                    case _ =>
                  }
                  val on = O.filter(l => l.startsWith("N ") && !l.split(" ")(1).startsWith("Pat")).map { l => val w = l.trim.split(" "); val ab = w(2).split(":"); s"N ${w(1)} ${rr(ab(0).toInt, ab(1).toInt)}" }
                  nodes += on.size
                  val (no, nu) = (multi(on), multi(ns.toVector))
                  for ((x, n) <- no if nu.getOrElse(x, 0) < n) { if (shape(x)) shapes += 1 else d += s"$f:${line(x.split(" ")(2).split(":")(0).toInt)}: node missing: $x" }
                  for ((x, n) <- nu if no.getOrElse(x, 0) < n) d += s"$f:${line(x.split(" ")(2).split(":")(0).toInt)}: node extra: $x"
                  // what each name use sees (V) and resolves to (R)
                  val byScope = bs.groupBy(_._1.scope.toBigInt.toInt).map(x => x._1 -> x._2.map(_._2))
                  val sc = idx.allScopes.elements.toArray.map(s => (s.id.toInt, s.parent.toInt, s.sees.elements.map(_.toInt).toVector))
                  val pos = sc.map(_._1).zipWithIndex.toMap
                  val memo = scala.collection.mutable.HashMap[Int, scala.collection.immutable.Set[Int]]()
                  def vis(id: Int): scala.collection.immutable.Set[Int] = memo.getOrElseUpdate(id, if (id < 0) scala.collection.immutable.Set[Int]() else {
                    val s = sc(pos(id)); (byScope.getOrElse(id, Vector()) ++ s._3.flatMap(x => byScope.getOrElse(x, Vector()))).toSet ++ vis(s._2) })
                  val rs = O.filter(_.startsWith("R ")).map { l => val w = l.split(" ", -1); w(1).toInt -> (w(2), w(3).split(",").filter(_.nonEmpty).map(_.toInt).toSet) }.toMap
                  for (l <- O if l.startsWith("V ")) {
                    uses += 1
                    val w = l.split(" ", -1); val o = w(1).toInt; val want = w(2).split(",").filter(_.nonEmpty).map(_.toInt).toSet
                    val scOpt = idx.symbolAt(Z(o)) match { case Some(a) => a.scopeOpt; case _ => None() }
                    val got = scOpt match { case Some(s) => vis(s.id.toInt); case _ => scala.collection.immutable.Set[Int]() }
                    if (got != want) d += s"$f:${line(o)}: sees ${(got -- want).size} more, ${(want -- got).size} fewer at $o"
                    (rs.get(o), scOpt) match {
                      case (scala.Some((n, want2)), Some(s)) =>
                        val first = idx.visibleScopes(s.id).elements.iterator.map(x => bs.filter(b => b._1.scope == x && b._1.name == String(n)).map(_._2).toSet).find(_.nonEmpty).getOrElse(scala.collection.immutable.Set[Int]())
                        if (first != want2) d += s"$f:${line(o)}: $n resolves to ${first.mkString(",")}, not ${want2.mkString(",")}"
                      case _ =>
                    }
                  }
                  if (d.nonEmpty && boxPattern.findFirstIn(src).nonEmpty) boxed += f else diffs ++= d
                }
              }
            }
          }
          println(s"[spike] oracle: files=$files (ours with errors $ours) bindings=$bindings entries=$entries uses=$uses nodes=$nodes (kept otherwise $shapes) differences=${diffs.size}; files with box patterns, which the oracle cannot see into: ${boxed.size}")
          for (x <- diffs.take(20)) println(s"[spike] ORACLE $x")
          assert(files > 0 && diffs.isEmpty && boxed.size <= 1, diffs.take(5))
        case _ => println("[spike] oracle dumps not supplied (parsers.oracle); skipped")
      }
    }
  }
}
