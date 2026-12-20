package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{CContainers, CParser}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

import scala.collection.parallel.CollectionConverters._

/** The recorded C corpus run (`RobustParsers-requirements.md` §10 criteria 1, 2, and 9 for C; `RobustParsers-phase4-plan.md`
  * step 8): every `.c`/`.h` file of the test resources, and of the sDDF and Microkit checkouts under `~/devel/git` when
  * they exist, parses without a crash and without a parse error, except the files with real syntax errors in branches
  * no configuration compiles (`knownDefects`), where exactly those lines are reported; the opaque, recovered, and uncertain regions, guesses,
  * and ambiguities are counted. On the files the Microkit reporter reads (`components/T/src/T.c`), every function and
  * variable the old scanner records is in the index with that name. Time grows linearly with the size of a file, the
  * number of branches of a group, the nesting of groups, and the length of an `#elif` chain. Files that are not C are left out by path: C++ headers (`/c++/`, GCC's
  * `plugin/include`, googletest) and the seL4 build's `*_temp.c` preprocessor inputs (a linker script, bitfield specs). */
class CParserCorpusTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def notC(p: Predef.String): Boolean =
    p.contains("/c++/") || p.contains("/plugin/include/") || p.contains("/googletest/") || p.endsWith("_temp.c")

  def walk(root: Os.Path): Vector[Predef.String] = {
    val skip = scala.collection.immutable.Set("target", ".git", "out")
    val r = scala.collection.mutable.ArrayBuffer[Predef.String]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName) if !java.nio.file.Files.isSymbolicLink(e.toPath)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName)) rec(e)
        } else if ((e.getName.endsWith(".c") || e.getName.endsWith(".h")) && !notC(e.getPath)) r += e.getPath
      }
    }
    if (root.exists) rec(new java.io.File(root.value.value))
    r.toVector
  }

  /** source files with real syntax errors, in branches no configuration of theirs compiles (Codex p4b 7: the parser no
    * longer drops such a branch silently): the path suffix, the lines the parser reports, and the defect */
  val knownDefects: Vector[(Predef.String, scala.collection.immutable.Set[Int], Predef.String)] = Vector(
    ("network/ipstacks/lwip/src/netif/ppp/ipv6cp.c", scala.collection.immutable.Set(212, 214, 396, 398),
      "lwIP's PPP_OPTIONS code: `setifaceid(char **arg));`, `void *));`, `void (*printer)(void *, char *, ...));` " +
        "(398: the K&R body after the damaged parameter declarations)"),
    ("network/ipstacks/lwip/test/unit/lwip_check.h", scala.collection.immutable.Set(50),
      "lwIP's LWIP_UNITTESTS_LIB prototype `int lwip_unittests_run(void)` without its `;`"))

  def knownDefect(path: Predef.String): scala.Option[scala.collection.immutable.Set[Int]] =
    knownDefects.find(d => path.endsWith("/" + d._1)).map(_._2)

  /** per file: (path, bytes, symbols, parse errors and the first few, their lines, regions by kind, guessed symbols,
    * ambiguities) */
  case class Result(path: Predef.String, bytes: Int, symbols: Int, errors: Int, firstErrors: Seq[Predef.String],
                    errorLines: scala.collection.immutable.Set[Int], opaque: Int, recovered: Int, uncertain: Int,
                    guessed: Int, ambiguities: Int)

  def parseFile(path: Predef.String): Result = {
    val text = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8")
    val r = Reporter.create
    val idx = CSyntax.parse(SourceText.create(Some(String(path)), String(text)), r)
    val pe = r.errors.elements.filter(_.kind.value == "CParser")
    val rs = idx.regions.elements
    Result(path = path, bytes = text.length, symbols = idx.symbols.size.toInt, errors = pe.size,
      firstErrors = pe.take(3).map(m => s"${m.posOpt.get.beginLine}:${m.posOpt.get.beginColumn} ${m.text}"),
      errorLines = pe.map(_.posOpt.get.beginLine.toInt).toSet,
      opaque = rs.count(_.kind == RegionKind.Opaque), recovered = rs.count(_.kind == RegionKind.Recovered),
      uncertain = rs.count(_.kind == RegionKind.Uncertain), guessed = idx.symbols.elements.count(_.guessed.value),
      ambiguities = idx.ambiguities.size.toInt)
  }

  def run(label: Predef.String, files: Vector[Predef.String]): Unit = {
    val t0 = System.nanoTime
    // (in parallel across files; the results are reported in path order)
    val rs = files.par.map(f => try parseFile(f) catch {
      case e: Throwable => Result(path = f, bytes = 0, symbols = 0, errors = -1, firstErrors = Seq(s"CRASH $e"),
        errorLines = scala.collection.immutable.Set(), opaque = 0, recovered = 0, uncertain = 0, guessed = 0, ambiguities = 0)
    }).seq.sortBy(_.path)
    val ms = (System.nanoTime - t0) / 1000000
    // (a known defect must be reported on exactly its lines)
    val bad = rs.filter(r => r.errors != 0 && !knownDefect(r.path).contains(r.errorLines) || r.errors == 0 && knownDefect(r.path).nonEmpty)
    val defects = rs.count(r => knownDefect(r.path).nonEmpty)
    println(f"[ccorpus] $label: files=${rs.size} bytes=${rs.map(_.bytes.toLong).sum} symbols=${rs.map(_.symbols.toLong).sum} " +
      f"errorFiles=${bad.size} opaque=${rs.map(_.opaque).sum} recovered=${rs.map(_.recovered).sum} " +
      f"uncertain=${rs.map(_.uncertain).sum} guessedSymbols=${rs.map(_.guessed.toLong).sum} " +
      f"ambiguities=${rs.map(_.ambiguities).sum} knownDefectFiles=$defects ms=$ms")
    for (b <- bad.take(20)) println(s"[ccorpus]   ${b.path}: ${b.errors} ${b.firstErrors.mkString("; ")}")
    assert(bad.isEmpty, s"$label: ${bad.size} files with parse errors or crashes")
  }

  /** the time to parse `src` (best of 3) */
  def time(src: Predef.String): Long = {
    val s = String(src)
    (1 to 3).map { _ =>
      val t0 = System.nanoTime
      CSyntax.parse(SourceText.create(None(), s), Reporter.create)
      System.nanoTime - t0
    }.min
  }

  /** `gen(k)` at sizes 512 and 4,096 (after a warm-up): the larger takes less than 16 times as long (linear: 8) */
  def scales(label: Predef.String, gen: Int => Predef.String): Unit = {
    time(gen(512))
    val t1 = time(gen(512))
    val t8 = time(gen(4096))
    val r = t8.toDouble / t1
    println(f"[ccorpus] scaling $label: 512 ${t1 / 1000}us, 4096 ${t8 / 1000}us, ratio $r%.1f")
    assert(t8 < t1 * 16, s"$label: 8 times the size took $r times as long (linear: 8)")
  }

  val tests = Tests {

    * - {
      run("resources", walk(testRoot / "resources"))
    }

    * - {
      val home = Os.home / "devel" / "git"
      val files = walk(home / "sddf") ++ walk(home / "microkit")
      if (files.isEmpty) println("[ccorpus] sDDF+Microkit: not checked out; skipped")
      else run("sDDF+Microkit", files)
    }

    * - {
      // what the reporter looks up in a component's C file: each function and variable the old scanner records
      val comps = walk(testRoot / "resources").filter { p =>
        val f = new java.io.File(p)
        f.getParentFile.getName == "src" && f.getParentFile.getParentFile.getParentFile.getName == "components" &&
          f.getName == f.getParentFile.getParentFile.getName + ".c"
      }
      var checked = 0
      val missing = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (c <- comps) {
        val old: scala.Option[CContainers.CFile] =
          try scala.Some(CParser.parse(Os.path(c), Os.path(c).up, Reporter.create)) catch { case _: Throwable => scala.None }
        old match {
          case scala.Some(cf) =>
            val text = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(c)), "UTF-8")
            val idx = CSyntax.parse(SourceText.create(Some(String(c)), String(text)), Reporter.create)
            for (item <- cf.items.elements) item match {
              case m: CContainers.CMethod =>
                checked += 1
                if (idx.functionDefinition(m.identifier).isEmpty) missing += s"$c: function ${m.identifier}"
              case v: CContainers.CField =>
                checked += 1
                if (idx.global(v.identifier).isEmpty) missing += s"$c: variable ${v.identifier}"
              case _ =>
            }
          case _ =>
        }
      }
      println(s"[ccorpus] component files: ${comps.size}, old scanner's names checked: $checked, missing: ${missing.size}")
      assert(comps.nonEmpty && checked > 0 && missing.isEmpty, missing.take(10).mkString("\n"))
    }

    * - {
      // criterion 9 (Codex p4a 15): linear in the number of branches of a group, the nesting of groups, and the length
      // of an `#elif` chain
      scales("branches", k => "#if A\ntypedef int " + (0 until k).map(i => s"T$i").mkString(", ") + ";\n" +
        ("#elif B\n" * k) + "#endif\n")
      scales("nesting", k => ("#if A\n" * k) + (0 until k).map(i => s"int v$i;\n").mkString + ("#endif\n" * k))
      scales("elif chain", k => "#if C0\nint x0;\n" + (1 until k).map(i => s"#elif C$i\nint x$i;\n").mkString + "#endif\n")
    }

    * - {
      // criterion 9: time grows linearly with size (one file repeated k times, best of 3 runs each)
      val unit = (testRoot / "resources").value.value
      val sample = walk(testRoot / "resources").find(_.endsWith(".c")).get
      val base = new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(sample)), "UTF-8")
      def time(k: Int): Long = {
        val src = String(Vector.fill(k)(base).mkString("\n"))
        (1 to 3).map { _ =>
          val t0 = System.nanoTime
          CSyntax.parse(SourceText.create(None(), src), Reporter.create)
          System.nanoTime - t0
        }.min
      }
      time(8)
      val t8 = time(8)
      val t64 = time(64)
      println(f"[ccorpus] scaling ($sample, ${base.length} chars): x8 ${t8 / 1000}us, x64 ${t64 / 1000}us, ratio ${t64.toDouble / t8}%.1f")
      assert(unit.nonEmpty && t64 < t8 * 16, s"x64 took ${t64.toDouble / t8} times x8 (linear: 8)")
    }
  }
}
