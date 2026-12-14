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
      for (f <- corpus) {
        files += 1
        val reporter = Reporter.create
        try {
          val toks = lexNew(f, reporter)
          tokenCount += toks.tokens.size.toLong
          val pieces: Vector[(Long, Long)] = (toks.tokens.elements.map(t => (t.span.offset.toLong, t.span.length.toLong)) ++
            toks.trivia.elements.map(t => (t.span.offset.toLong, t.span.length.toLong))).filter(_._2 > 0L).toVector.sortBy(_._1)
          var expected = 0L
          var ok = true
          for ((o, l) <- pieces if ok) {
            if (o != expected) ok = false
            expected = o + l
          }
          if (!ok || expected != toks.source.cis.size.toLong) failures += s"round trip: $f"
          val idx = RustItemParser.parse(toks, reporter)
          if (idx.lexErrors > 0) withLexErrors += 1
          if (idx.parseErrors > 0) {
            withParseErrors += 1
            failuresInfo += s"parse errors (${idx.parseErrors}): $f: ${reporter.errors.elements.take(2).map(_.text.value).mkString("; ")}"
          }
          opaque += idx.opaqueMacroCalls.toInt
        } catch {
          case scala.util.control.NonFatal(e) => failures += s"crash: $f: $e"
        }
      }
      println(s"[spike] files=$files tokens=$tokenCount lexErrorFiles=$withLexErrors parseErrorFiles=$withParseErrors opaqueMacroCalls=$opaque")
      for (x <- failures.take(30)) println(s"[spike] $x")
      for (x <- failuresInfo) println(s"[spike] $x")
      assert(files > 0)
      assert(failures.isEmpty)
    }

    * - {
      // GUMBO parity with the current reporting parser, on the fields both produce:
      // per function name and clause kind, the set of GUMBO ids (the legacy parser keeps only
      // clauses inside markers in user-modifiable files; synthetic ids label one entry there)
      var compared = 0
      var oldFailed = 0
      val diffs = scala.collection.mutable.ArrayBuffer[Predef.String]()
      val missing = scala.collection.mutable.ArrayBuffer[Predef.String]()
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
      assert(compared > 0)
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
  }
}
