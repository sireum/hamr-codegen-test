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
      // GUMBO parity with the current reporting parser, on the fields both produce:
      // per function name and clause kind, the set of GUMBO ids (the legacy parser keeps only
      // clauses inside markers in user-modifiable files; synthetic ids label one entry there)
      var compared = 0
      var oldFailed = 0
      val diffs = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val missing = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val multiplicity = scala.collection.mutable.ArrayBuffer[Predef.String]()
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
            def oldFns: Vector[RustContainers.RustFn] = old.items.elements.toVector.flatMap {
              case fn: RustContainers.RustFn => Vector(fn)
              case i: RustContainers.RustImpl => i.methods.values.elements.toVector
              case t: RustContainers.RustTrait => t.methods.values.elements.toVector
              case e: RustContainers.RustExtern => e.methods.values.elements.toVector
              case _ => Vector()
            }
            val oldIds: scala.collection.immutable.Set[(Predef.String, Predef.String, Predef.String)] = oldFns.flatMap { fn =>
              def ids(bo: Option[RustContainers.VerusBlock], k: Predef.String): Vector[(Predef.String, Predef.String, Predef.String)] = bo match {
                case Some(b) => b.gumboClauses.elements.toVector.map(c => (fn.name.value, k, c.id.value.trim))
                case _ => Vector()
              }
              ids(fn.requires, "requires") ++ ids(fn.ensures, "ensures")
            }.toSet
            val idx = RustItemParser.parse(lexNew(f, Reporter.create), Reporter.create)
            val newIds: scala.collection.immutable.Set[(Predef.String, Predef.String, Predef.String)] = idx.functions.elements.flatMap { fn =>
              fn.clauses.elements.filter(c => c.keyword.value == "requires" || c.keyword.value == "ensures").flatMap { c =>
                c.entries.elements.filter(e => !userModifiable || e.markerOpt.nonEmpty).flatMap(e => e.gumboOpt match {
                  case Some(g) => Vector((fn.name.value, c.keyword.value, g.id.value.trim))
                  case _ => Vector()
                })
              }
            }.toSet
            // multiplicity of non-synthetic ids per function and clause kind must match exactly
            // (catches an id attached to a second entry); synthetic ids label several entries by design
            def counts(v: Vector[(Predef.String, Predef.String, Predef.String)]) =
              v.filter(x => x._3 != "AADL_Requirement" && x._3 != "Monitor_Requirement").groupBy(identity).view.mapValues(_.size).toMap
            val oldCounts = counts(oldFns.flatMap { fn =>
              def ids(bo: Option[RustContainers.VerusBlock], k: Predef.String): Vector[(Predef.String, Predef.String, Predef.String)] = bo match {
                case Some(b) => b.gumboClauses.elements.toVector.map(c => (fn.name.value, k, c.id.value.trim))
                case _ => Vector()
              }
              ids(fn.requires, "requires") ++ ids(fn.ensures, "ensures")
            })
            val newCounts = counts(idx.functions.elements.toVector.flatMap { fn =>
              fn.clauses.elements.toVector.filter(c => c.keyword.value == "requires" || c.keyword.value == "ensures").flatMap { c =>
                c.entries.elements.toVector.filter(e => !userModifiable || e.markerOpt.nonEmpty).flatMap(e => e.gumboOpt match {
                  case Some(g) => Vector((fn.name.value, c.keyword.value, g.id.value.trim))
                  case _ => Vector()
                })
              }
            })
            for ((k, n) <- oldCounts if newCounts.getOrElse(k, 0) != n) multiplicity += s"$f: $k old=$n new=${newCounts.getOrElse(k, 0)}"
            if (oldIds != newIds) {
              if ((oldIds -- newIds).nonEmpty) {
                missing += s"$f\n    only old: ${(oldIds -- newIds).toList.sorted.take(8)}\n    only new: ${(newIds -- oldIds).toList.sorted.take(8)}"
              }
              diffs += s"$f\n    only new: ${(newIds -- oldIds).toList.sorted.take(8)}"
            }
          case _ => oldFailed += 1
        }
      }
      println(s"[spike] GUMBO parity: compared=$compared oldParserFailed=$oldFailed differing=${diffs.size} newMissesOldIds=${missing.size}")
      for (d <- missing) println(s"[spike] MISSING $d")
      for (d <- diffs) println(s"[spike] EXTRA $d")
      for (d <- multiplicity) println(s"[spike] MULTIPLICITY $d")
      assert(compared > 0)
      assert(missing.isEmpty && multiplicity.isEmpty)
    }

    * - {
      // GUMBOX / contracts.rs doc ids (inventory §A)
      var gumbox = 0
      val counts = scala.collection.mutable.Map[Predef.String, Int]().withDefaultValue(0)
      for (f <- corpus if f.name.value.endsWith("_GUMBOX.rs") || f.name.value == "contracts.rs") {
        gumbox += 1
        val idx = RustItemParser.parse(lexNew(f, Reporter.create), Reporter.create)
        for (d <- idx.docIds.elements) counts(s"${f.name.value.endsWith("_GUMBOX.rs")}/${d.section.value}/${d.kind.value}") += 1
      }
      println(s"[spike] doc-id files=$gumbox")
      for ((k, v) <- counts.toList.sorted) println(s"[spike]   $k: $v")
      assert(gumbox > 0)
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
          RustItemParser.parseText(None(), t, Reporter.create).functionsByPath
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
      // vstd and Verus examples at the pinned commit (d17fbd0), when extracted to the directory in
      // the `verus.corpus` system property (or VERUS_CORPUS); item level only (Phase 0)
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
          for (f <- files) {
            val reporter = Reporter.create
            val toks = lexNew(f, reporter)
            val err = ParserCorpus.lossless(
              toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
              toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
            if (err.nonEmpty) lossy += 1
            val idx = RustItemParser.parse(toks, reporter)
            if (idx.errorCount > 0) {
              errFiles += 1
              errs += s"${f.value.value.substring(dir.length)}: ${reporter.errors.elements.take(2).map(_.text.value).mkString("; ")}"
            }
          }
          println(s"[spike] verus d17fbd0 vstd+examples: files=${files.size} lossy=$lossy filesWithErrors=$errFiles")
          for (e <- errs.take(40)) println(s"[spike] VERUS $e")
          assert(files.nonEmpty && lossy == 0)
        case _ => println("[spike] verus corpus not supplied (verus.corpus / VERUS_CORPUS); skipped")
      }
    }
  }
}
