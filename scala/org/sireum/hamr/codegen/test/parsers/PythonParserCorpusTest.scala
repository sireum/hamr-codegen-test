package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.python._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

import scala.collection.parallel.CollectionConverters._

/** Phase 7 (`RobustParsers-phase7-plan.md`, step 7 for Python): criterion 2 for Python, `RobustParsers-requirements.md`
  * §10. Every `.py` file of the test resources (generated ROS 2 nodes and launch files, the INSPECTA models' `meta.py`
  * and `sdfgen_helper.py`, the test harness), of `results/` (when the suites have run), of the expected-result bundles,
  * and of CPython 3.12's standard library (DP3; the directory in the `python312.lib` system property or `PYTHON312_LIB`,
  * else Homebrew's; skipped when absent) parses without a crash and without an error, except the listed known defects
  * (files CPython rejects too). Each corpus prints a manifest (`[pycorpus] manifest`): its files, bytes, tokens, the
  * tokens in opaque regions by reason, and the error files. The benchmark (criterion 9) records whole-corpus and
  * largest-file times (median, min, max after warm-up), a generated 10,000-line file against the one-second target, and
  * lookup latency. The oracle (CPython's `ast`, DP2) runs outside the test, from the review archive. */
class PythonParserCorpusTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def walk(root: java.io.File, skipBuild: Boolean): Vector[Predef.String] = {
    val skip = scala.collection.immutable.Set("target", ".git", "out", "__pycache__") ++
      (if (skipBuild) scala.collection.immutable.Set("build", "install", "log") else scala.collection.immutable.Set[Predef.String]())
    val r = scala.collection.mutable.ArrayBuffer[Predef.String]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName) if !java.nio.file.Files.isSymbolicLink(e.toPath)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName)) rec(e)
        } else if (e.getName.endsWith(".py")) r += e.getPath
      }
    }
    if (root.exists) rec(root)
    r.toVector
  }

  def read(path: Predef.String): Predef.String =
    new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8")

  /** files CPython 3.12 rejects too (its own tests of bad syntax), by path suffix, with why */
  val knownDefects: Vector[(Predef.String, Predef.String)] = Vector(
    ("test/test_lib2to3/data/py2_test_grammar.py", "Python 2 grammar (CPython rejects it)"))

  case class Result(label: Predef.String, bytes: Long, tokens: Long, opaque: Long, errors: Int, symbols: Int,
                    opaqueByReason: scala.collection.immutable.Map[Predef.String, Long], messages: Vector[Predef.String])

  def parseText(label: Predef.String, text: Predef.String): Result = {
    val r = Reporter.create
    val idx = PythonSyntax.parse(SourceText.create(Some(String(label)), String(text)), r)
    val toks = idx.tokens.tokens.elements
    val real = toks.filter(t => t.span.length > Z(0) && t.kind != PyTokenKind.Newline)
    // (tokens in opaque regions, by each region's reason; regions do not overlap within a statement)
    val opaques = idx.regions.elements.filter(_.kind == RegionKind.Opaque).toVector
    val byReason = scala.collection.mutable.Map[Predef.String, Long]()
    var opaqueTokens = 0L
    val starts = real.map(_.span.offset.toLong).toArray
    for (o <- opaques) {
      val b = o.span.offset.toLong
      val e = b + o.span.length.toLong
      val lo = java.util.Arrays.binarySearch(starts, b) match { case i if i >= 0 => i case i => -i - 1 }
      var k = lo
      var n = 0L
      while (k < starts.length && starts(k) < e) { n += 1; k += 1 }
      opaqueTokens += n
      byReason(o.reason.value) = byReason.getOrElse(o.reason.value, 0L) + n
    }
    Result(label, text.length.toLong, real.size.toLong, opaqueTokens, r.errors.size.toInt, idx.symbols.size.toInt,
      byReason.toMap, r.errors.elements.take(3).map(m => s"${m.posOpt.map(_.beginLine.toString).getOrElse("?")}: ${m.text}").toVector)
  }

  def run(name: Predef.String, inputs: Vector[(Predef.String, Predef.String)]): Unit = {
    assert(inputs.nonEmpty, s"$name: no files")
    val results = inputs.par.map { case (l, t) => parseText(l, t) }.seq.toVector
    val bytes = results.map(_.bytes).sum
    val tokens = results.map(_.tokens).sum
    val opaque = results.map(_.opaque).sum
    val reasons = scala.collection.mutable.Map[Predef.String, Long]()
    for (r <- results; (k, v) <- r.opaqueByReason) reasons(k) = reasons.getOrElse(k, 0L) + v
    val errorFiles = results.filter(_.errors > 0)
    val (known, unknown) = errorFiles.partition(r => knownDefects.exists(d => r.label.endsWith(d._1)))
    println(s"[pycorpus] $name: files=${results.size} bytes=$bytes tokens=$tokens symbols=${results.map(_.symbols).sum} " +
      f"opaqueTokens=$opaque (${if (tokens > 0) 100.0 * opaque / tokens else 0.0}%.2f%%) errorFiles=${errorFiles.size} knownDefectFiles=${known.size}")
    for ((k, v) <- reasons.toVector.sortBy(-_._2)) println(s"[pycorpus] manifest $name: opaque $v tokens: $k")
    for (r <- unknown.take(20)) println(s"[pycorpus] ERROR ${r.label}: ${r.messages.mkString("; ")}")
    assert(unknown.isEmpty, s"$name: ${unknown.size} files with errors")
  }

  def stdlib: java.io.File = new java.io.File(scala.Option(System.getProperty("python312.lib"))
    .orElse(scala.Option(System.getenv("PYTHON312_LIB")))
    .getOrElse("/opt/homebrew/opt/python@3.12/Frameworks/Python.framework/Versions/3.12/lib/python3.12"))

  val tests = Tests {

    * - {
      val files = walk(new java.io.File((testRoot / "resources").value.value), skipBuild = true)
      run("resources", files.map(f => (f, read(f))))
    }

    * - {
      // the codegen output the suites leave under `results/` (git-ignored, there after a run of the suites; the ROS 2
      // build and install trees included, as they hold copies of the generated packages)
      val files = walk(new java.io.File((testRoot / "results").value.value), skipBuild = false)
      if (files.isEmpty) println("[pycorpus] results: no codegen output under results/; skipped")
      else run("results", files.flatMap(f => try scala.Some((f, read(f))) catch { case _: java.io.IOException => scala.None }))
    }

    * - {
      // the generated Python that is not on disk: the expected-result bundles
      val entries = ParserCorpus.bundleEntries(testRoot, Vector(".py"))
      if (entries.isEmpty) println("[pycorpus] bundles: no Python entries")
      else run("bundles", entries)
    }

    * - {
      // CPython 3.12's standard library (DP3), site-packages left out
      if (!stdlib.exists) println(s"[pycorpus] stdlib: not at $stdlib; skipped")
      else {
        val files = walk(stdlib, skipBuild = false).filter(!_.contains("/site-packages/"))
        run("stdlib 3.12", files.map(f => (f, read(f))))
      }
    }

    * - {
      // criterion 9 (the §4 protocol): medians and tails of timed rounds after warm-up, one thread, excluding I/O
      def rounds(f: () => Unit): Vector[Long] = {
        for (_ <- 0 until 2) f()
        (0 until 5).map { _ => val t0 = System.nanoTime; f(); System.nanoTime - t0 }.toVector
      }
      def stats(xs: Vector[Long]): Predef.String = {
        val s = xs.sorted
        s"median ${s(s.size / 2) / 1000000} ms (min ${s.head / 1000000}, max ${s.last / 1000000})"
      }
      val files = walk(new java.io.File((testRoot / "resources").value.value), skipBuild = true)
      val sources = files.map(f => SourceText.create(Some(String(f)), String(read(f))))
      val all = rounds(() => sources.foreach(s => PythonSyntax.parse(s, Reporter.create)))
      println(s"[pycorpus] bench resources (${files.size} files, ${sources.map(_.size.toLong).sum} chars, one thread, no I/O): ${stats(all)}")
      val big = sources.maxBy(_.size.toLong)
      val bigT = rounds(() => PythonSyntax.parse(big, Reporter.create))
      println(s"[pycorpus] bench largest file ${big.uriOpt.get} (${big.lineStarts.size} lines, ${big.size} chars): ${stats(bigT)}")
      val gen = files.filter(_.endsWith("_base_src.py")).maxBy(f => new java.io.File(f).length)
      val unit = read(gen)
      val lines = unit.count(_ == '\n')
      val tenK = SourceText.create(None(), String(Vector.fill(scala.math.max(1, 10000 / scala.math.max(1, lines)) + 1)(unit).mkString("\n")))
      val genT = rounds(() => PythonSyntax.parse(tenK, Reporter.create))
      println(s"[pycorpus] bench generated ${tenK.lineStarts.size} lines (copies of $gen): ${stats(genT)}")
      assert(genT.sorted.apply(2) < 1000000000L, "a 10,000-line generated file takes a second or more")
      // lookup latency on a built index
      val idx = PythonSyntax.parse(big, Reporter.create)
      val classes = idx.classes.elements.toVector
      val fns = idx.symbols.elements.filter(_.kind == PySymbolKind.Function).toVector
      def perCall(label: Predef.String, n: Int, f: Int => Unit): Unit = {
        val ts = rounds(() => { var i = 0; while (i < n) { f(i); i += 1 } })
        println(f"[pycorpus] bench lookup $label: median ${ts.sorted.apply(2).toDouble / n}%.0f ns per call")
      }
      if (classes.nonEmpty) perCall("methods(class)", 100000, i => idx.methods(classes(i % classes.size).id))
      if (fns.nonEmpty) perCall("function(path)", 20000, i => idx.function(idx.pathOf(fns(i % fns.size).id)))
      perCall("symbolAt(offset)", 100000, i => idx.symbolAt(Z(i % big.size.toInt)))
    }
  }
}
