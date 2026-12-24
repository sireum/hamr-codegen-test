package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.hamr.codegen.microkit.plugins.reporting.CContainers
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

import scala.collection.parallel.CollectionConverters._

/** The recorded C corpus run (`RobustParsers-requirements.md` §10 criteria 1, 2, and 9 for C; `RobustParsers-phase4-plan.md`
  * steps 8 and 11). Corpora: every `.c`/`.h` file of the test resources; the generated C inside the expected-result
  * bundles (`expected/<suite>/<test>.json`); the codegen output the suites leave under `results/` when it is there; and
  * the sDDF and Microkit checkouts under `~/devel/git` when they exist. Each parses without a crash and without a parse
  * error, except the files with real syntax errors in branches no configuration compiles (`knownDefects`), where exactly
  * those lines are reported. Each corpus prints a manifest (`[ccorpus] manifest`): its roots and their revisions, files,
  * bytes, and tokens, the files left out with their reasons, the tokens parsed and those in opaque, recovered, and
  * uncertain regions, and the opaque regions by reason (what is not parsed). On the files the Microkit reporter reads
  * (`components/T/src/T.c`), every function and variable the old scanner records (its frozen files, since the Phase 9
  * switch-over) is in the index with that name. Time
  * grows linearly with the size of a file, the number of branches of a group, the nesting of groups, and the length of an
  * `#elif` chain; the benchmark (criterion 9) records whole-corpus and largest-file times (median, min, max after
  * warm-up), a generated 10,000-line file against the one-second target, and lookup
  * latency on a built index. Files that are not C are left out by path (`exclusion`). */
class CParserCorpusTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** why a `.c`/`.h` file is not C, if it is not */
  def exclusion(p: Predef.String): scala.Option[Predef.String] =
    if (p.contains("/c++/") || p.contains("/plugin/include/") || p.contains("/googletest/")) scala.Some("C++ headers")
    // (the ROS 2 strict builds under `results/` fetch RapidCheck, a C++ library, with CMake's FetchContent)
    else if (p.contains("/_deps/")) scala.Some("CMake FetchContent downloads (RapidCheck), C++ despite `.h`")
    else if (p.endsWith("_temp.c")) scala.Some("seL4 build preprocessor inputs (linker script, bitfield specs)")
    else if (p.endsWith("__rosidl_typesupport_fastrtps_c.h")) scala.Some("rosidl FastRTPS headers, C++ despite `.h`")
    else scala.None

  def notC(p: Predef.String): Boolean = exclusion(p).nonEmpty

  /** the C files under `root` and the files left out, each with its reason */
  def walkWith(root: Os.Path): (Vector[Predef.String], Vector[(Predef.String, Predef.String)]) = {
    val skip = scala.collection.immutable.Set("target", ".git", "out")
    val r = scala.collection.mutable.ArrayBuffer[Predef.String]()
    val ex = scala.collection.mutable.ArrayBuffer[(Predef.String, Predef.String)]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName) if !java.nio.file.Files.isSymbolicLink(e.toPath)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName)) rec(e)
        } else if (e.getName.endsWith(".c") || e.getName.endsWith(".h")) exclusion(e.getPath) match {
          case scala.Some(why) => ex += ((e.getPath, why))
          case _ => r += e.getPath
        }
      }
    }
    if (root.exists) rec(new java.io.File(root.value.value))
    (r.toVector, ex.toVector)
  }

  def walk(root: Os.Path): Vector[Predef.String] = walkWith(root)._1

  def read(path: Predef.String): Predef.String =
    new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8")

  /** the git revision of the repository at or above `dir` (with ` (modified)` when its tree differs), or why not */
  def revision(dir: Os.Path): Predef.String = {
    def git(args: Predef.String*): Predef.String = try {
      val pb = new java.lang.ProcessBuilder((Seq("git", "-C", dir.value.value) ++ args): _*).redirectErrorStream(true)
      val pr = pb.start()
      val out = new Predef.String(pr.getInputStream.readAllBytes(), "UTF-8").trim
      if (pr.waitFor() == 0) out else ""
    } catch { case _: Throwable => "" }
    val head = git("rev-parse", "--short=12", "HEAD")
    if (head.isEmpty) "not a git checkout"
    else if (git("status", "--porcelain", "--untracked-files=no", ".").nonEmpty) s"$head (modified)" else head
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

  /** per file: (path, SHA-256 of its text, UTF-8 bytes, tokens, symbols, errors (lexer, directive, and parser) and the
    * first few, their lines, regions by kind and the tokens in them (each token in one category: recovered, else
    * opaque, else uncertain, else parsed), guessed symbols, ambiguities, the opaque regions' reasons) */
  case class Result(path: Predef.String, sha: Predef.String, bytes: Int, tokens: Long, symbols: Int, errors: Int, firstErrors: Seq[Predef.String],
                    errorLines: scala.collection.immutable.Set[Int], opaque: Int, recovered: Int, uncertain: Int,
                    opaqueTokens: Long, recoveredTokens: Long, uncertainTokens: Long, guessed: Int, ambiguities: Int,
                    opaqueReasons: Seq[Predef.String])

  /** the reason of a region without its own text (`conditional branch not parsed (§6.2): #if A` gives its first part) */
  def reasonKind(reason: Predef.String): Predef.String = {
    val i = reason.indexOf(": ")
    if (i >= 0) reason.substring(0, i) else reason
  }

  def parseText(path: Predef.String, text: Predef.String): Result = {
    val r = Reporter.create
    val idx = CSyntax.parse(SourceText.create(Some(String(path)), String(text)), r)
    // (every error: the lexer's and the directives' too, Codex p4c 11)
    val pe = r.errors.elements
    val rs = idx.regions.elements
    val offs = idx.tokens.tokens.elements.filter(_.kind != CTokenKind.Eof).map(_.span.offset.toLong).toArray
    // each token's category, by precedence: 3 recovered, 2 opaque, 1 uncertain, 0 parsed
    val cat = new Array[Int](offs.length)
    def mark(kind: RegionKind.Type, c: Int): Unit =
      for (g <- rs if g.kind == kind) {
        val a = g.span.offset.toLong
        val b = a + g.span.length.toLong
        var i = java.util.Arrays.binarySearch(offs, a) match { case x if x >= 0 => x; case x => -x - 1 }
        while (i < offs.length && offs(i) < b) {
          if (cat(i) < c) cat(i) = c
          i += 1
        }
      }
    mark(RegionKind.Uncertain, 1)
    mark(RegionKind.Opaque, 2)
    mark(RegionKind.Recovered, 3)
    val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
    val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString
    Result(path = path, sha = sha, bytes = bytes.length, tokens = offs.length.toLong, symbols = idx.symbols.size.toInt,
      errors = pe.size, firstErrors = pe.take(3).map(m => m.posOpt match {
        case Some(pos) => s"${pos.beginLine}:${pos.beginColumn} ${m.kind}: ${m.text}"
        case _ => s"${m.kind}: ${m.text}"
      }),
      errorLines = pe.flatMap(m => m.posOpt match {
        case Some(pos) => Seq(pos.beginLine.toInt)
        case _ => Seq(-1)
      }).toSet,
      opaque = rs.count(_.kind == RegionKind.Opaque), recovered = rs.count(_.kind == RegionKind.Recovered),
      uncertain = rs.count(_.kind == RegionKind.Uncertain), opaqueTokens = cat.count(_ == 2).toLong,
      recoveredTokens = cat.count(_ == 3).toLong, uncertainTokens = cat.count(_ == 1).toLong,
      guessed = idx.symbols.elements.count(_.guessed.value), ambiguities = idx.ambiguities.size.toInt,
      opaqueReasons = rs.filter(_.kind == RegionKind.Opaque).map(g => reasonKind(g.reason.value)))
  }

  def parseFile(path: Predef.String): Result = parseText(path, read(path))

  /** where the inventories go: `-Dorg.sireum.hamr.codegen.ccorpus.inventory=<dir>`, else the git-ignored
    * `results/ccorpus-inventory` (always written, Codex p4d 10) */
  val inventoryDir: scala.Option[Predef.String] = scala.Some(scala.Option(System.getProperty("org.sireum.hamr.codegen.ccorpus.inventory"))
    .getOrElse((testRoot / "results" / "ccorpus-inventory").value.value))

  /** parses `files` (with their texts when given, for bundle entries: label and text), prints the counts and the
    * manifest, and fails on any error or crash but the known defects. The inventory lists every input with its SHA-256
    * and counts, and every file left out with its reason; its digest is printed, and the file written to
    * `inventoryDir` when set */
  def run(label: Predef.String, files: Vector[Predef.String], roots: Seq[(Predef.String, Os.Path)] = Seq(),
          excluded: Vector[(Predef.String, Predef.String)] = Vector(),
          texts: Vector[(Predef.String, Predef.String)] = Vector()): Unit = {
    val t0 = System.nanoTime
    // (in parallel across files; the results are reported in path order)
    val inputs: Vector[(Predef.String, scala.Option[Predef.String])] =
      if (texts.nonEmpty) texts.map(e => (e._1, scala.Some(e._2))) else files.map(f => (f, scala.None))
    val rs = inputs.par.map(f => try (f._2 match {
      case scala.Some(t) => parseText(f._1, t)
      case _ => parseFile(f._1)
    }) catch {
      case e: Throwable => Result(path = f._1, sha = "", bytes = 0, tokens = 0, symbols = 0, errors = -1, firstErrors = Seq(s"CRASH $e"),
        errorLines = scala.collection.immutable.Set(), opaque = 0, recovered = 0, uncertain = 0, opaqueTokens = 0,
        recoveredTokens = 0, uncertainTokens = 0, guessed = 0, ambiguities = 0, opaqueReasons = Seq())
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
    // the manifest (criterion 2)
    val toks = rs.map(_.tokens).sum
    val (ot, rt, ut) = (rs.map(_.opaqueTokens).sum, rs.map(_.recoveredTokens).sum, rs.map(_.uncertainTokens).sum)
    def pct(n: Long): Predef.String = f"${if (toks == 0) 0.0 else 100.0 * n / toks}%.2f%%"
    for ((name, root) <- roots) println(s"[ccorpus] manifest $label: root $name ${root.value} at ${revision(root)}")
    // (disjoint: a token is recovered, else opaque, else uncertain, else parsed)
    println(s"[ccorpus] manifest $label: files=${rs.size} bytes=${rs.map(_.bytes.toLong).sum} tokens=$toks " +
      s"parsedTokens=${toks - ot - rt - ut} (${pct(toks - ot - rt - ut)}) uncertainTokens=$ut (${pct(ut)}) " +
      s"opaqueTokens=$ot (${pct(ot)}) recoveredTokens=$rt (${pct(rt)}) errorFiles=${rs.count(_.errors != 0)} " +
      s"knownDefectFiles=$defects")
    for ((why, n) <- excluded.groupBy(_._2).map(e => (e._1, e._2.size)).toVector.sortBy(_._1))
      println(s"[ccorpus] manifest $label: left out $n files: $why")
    // the inventory (Codex p4c 13): what exactly was parsed, so the counts can be reproduced
    val inventory = (rs.map(x => s"${x.path}\t${x.sha}\t${x.bytes}\t${x.tokens}\t${x.tokens - x.opaqueTokens - x.recoveredTokens - x.uncertainTokens}\t" +
      s"${x.uncertainTokens}\t${x.opaqueTokens}\t${x.recoveredTokens}\t${x.errors}") ++
      excluded.sortBy(_._1).map(e => s"${e._1}\tleft out\t${e._2}")).mkString("", "\n", "\n")
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(inventory.getBytes(java.nio.charset.StandardCharsets.UTF_8))
      .map(b => f"${b & 0xff}%02x").mkString
    println(s"[ccorpus] manifest $label: inventory ${rs.size + excluded.size} lines, sha256 $digest" +
      inventoryDir.map(d => s", written to $d/$label.tsv").getOrElse(""))
    for (d <- inventoryDir) {
      java.nio.file.Files.createDirectories(java.nio.file.Paths.get(d))
      java.nio.file.Files.write(java.nio.file.Paths.get(d, s"$label.tsv"), inventory.getBytes(java.nio.charset.StandardCharsets.UTF_8))
    }
    val reasons = rs.flatMap(_.opaqueReasons).groupBy(x => x).map(e => (e._1, e._2.size)).toVector.sortBy(e => (-e._2, e._1))
    for ((why, n) <- reasons) println(s"[ccorpus] manifest $label: opaque $n: $why")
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
      val (files, ex) = walkWith(testRoot / "resources")
      run("resources", files, Seq(("test resources", testRoot / "resources")), ex)
    }

    * - {
      // the generated C that is not on disk: the expected-result bundles (§10, corpus construction)
      val entries = ParserCorpus.bundleEntries(testRoot, Vector(".c", ".h"))
      // (each entry by its bundle's path and its own: no two may share a label, Codex p4c 10)
      assert(entries.nonEmpty && entries.map(_._1).distinct.size == entries.size, "bundle entry labels are not unique")
      run("bundles", entries.map(_._1), Seq(("test resources", testRoot / "resources")), Vector(), entries)
    }

    * - {
      // the codegen output the suites leave under `results/` (git-ignored, there after a run of the suites)
      val (files, ex) = walkWith(testRoot / "results")
      if (files.isEmpty) println("[ccorpus] results: no codegen output under results/; skipped")
      else run("results", files, Seq(("test results", testRoot / "results")), ex)
    }

    * - {
      val home = Os.home / "devel" / "git"
      val (s, sx) = walkWith(home / "sddf")
      val (m, mx) = walkWith(home / "microkit")
      val ex = sx ++ mx
      if (s.isEmpty && m.isEmpty) println("[ccorpus] sDDF+Microkit: not checked out; skipped")
      else run("sDDF+Microkit", s ++ m, Seq(("sDDF", home / "sddf"), ("Microkit", home / "microkit")), ex)
    }

    * - {
      // criterion 9 (§4 protocol): two warm-up rounds, then five timed ones (median, min, max); the spike's lex + top-level
      // scan and the old reporting scanner (on the files it accepts) for comparison
      def stats(ns: Seq[Long]): Predef.String = {
        val v = ns.sorted
        s"median ${v(v.size / 2) / 1000000} ms (min ${v.head / 1000000}, max ${v.last / 1000000})"
      }
      def rounds(f: () => Unit): Seq[Long] = {
        f()
        f()
        (0 until 5).map { _ =>
          val t0 = System.nanoTime
          f()
          System.nanoTime - t0
        }
      }
      val files = walk(testRoot / "resources")
      val bytes = files.map(f => new java.io.File(f).length).sum
      val newAll = rounds(() => files.foreach(f => CSyntax.parse(SourceText.create(Some(String(f)), String(read(f))), Reporter.create)))
      val spikeAll = rounds(() => files.foreach(f => CTopLevel.scan(CLexer.lex(SourceText.create(Some(String(f)), String(read(f))), Reporter.create))))
      println(s"[ccorpus] bench resources (${files.size} files, $bytes bytes, one thread, incl. reads): new lex+parse+index " +
        s"${stats(newAll)}; spike lex+scan ${stats(spikeAll)}")
      // (the old scanner's timing ended with the Phase 9 switch-over: its last numbers, 0.76 s against 2.6 s for the new
      // parser on the 3,530 files it accepted, are in RobustParsers-phase9-c-plan.md)
      // the largest file and a generated 10,000-line file, no I/O
      val home = Os.home / "devel" / "git"
      val all = files ++ walk(home / "sddf") ++ walk(home / "microkit")
      val big = all.maxBy(f => new java.io.File(f).length)
      val bigText = String(read(big))
      val bigT = rounds(() => CSyntax.parse(SourceText.create(None(), bigText), Reporter.create))
      println(s"[ccorpus] bench largest file $big (${bigText.value.count(_ == '\n')} lines, ${bigText.size} chars): ${stats(bigT)}")
      val comp = files.filter(f => f.contains("/components/") && f.endsWith(".c")).maxBy(f => new java.io.File(f).length)
      val unit = read(comp)
      val lines = unit.count(_ == '\n')
      val gen = String(Vector.fill(scala.math.max(1, 10000 / scala.math.max(1, lines)) + 1)(unit).mkString("\n"))
      val genT = rounds(() => CSyntax.parse(SourceText.create(None(), gen), Reporter.create))
      println(s"[ccorpus] bench generated ${gen.value.count(_ == '\n')} lines (copies of $comp): ${stats(genT)}")
      assert(genT.sorted.apply(2) < 1000000000L, "a 10,000-line generated file takes a second or more")
      // lookups on a built index (memoized tables built by the first call): of the ten largest test-resource files, the
      // one with the most symbols that has named tags
      val (lookupFile, idx) = files.sortBy(f => -new java.io.File(f).length).take(10)
        .map(f => (f, CSyntax.parse(SourceText.create(None(), String(read(f))), Reporter.create)))
        .filter(_._2.symbols.elements.exists(x => x.isTag.value && x.name.value.nonEmpty)).maxBy(_._2.symbols.size.toInt)
      println(s"[ccorpus] bench lookups on $lookupFile (${idx.symbols.size} symbols)")
      val syms = idx.symbols.elements.toVector
      val names = syms.filter(_.name.value.nonEmpty).map(_.name).distinct.take(1000)
      val offsets = syms.map(_.nameSpan.offset).take(1000)
      val tags = syms.filter(s => s.isTag.value && s.name.value.nonEmpty).map(_.name).distinct.take(200)
      def perCall(label: Predef.String, n: Int, f: Int => Unit): Unit = {
        f(0)
        val ts = (0 until 5).map { _ =>
          val t0 = System.nanoTime
          var i = 0
          while (i < n) { f(i); i += 1 }
          (System.nanoTime - t0) / n
        }.sorted
        println(s"[ccorpus] bench lookup $label: median ${ts(2)} ns per call (min ${ts.head}, max ${ts.last}; $n calls a round)")
        assert(ts(2) < 1000000L, s"$label: a lookup took a millisecond or more")
      }
      perCall("function(name)", 100000, i => idx.function(names(i % names.size)))
      perCall("global(name)", 100000, i => idx.global(names(i % names.size)))
      perCall("symbolAt(offset)", 100000, i => idx.symbolAt(offsets(i % offsets.size)))
      perCall("bindings(file scope, name)", 100000, i => idx.bindings(Z(0), names(i % names.size)))
      assert(tags.nonEmpty)
      perCall("fields(tag)", 20000, i => idx.fields(tags(i % tags.size)))
    }

    * - {
      // what the reporter looks up in a component's C file (`components/T/src/T.c`): each function and variable the old
      // scanner records is found by the index's lookups. Since the Phase 9 switch-over (DC7) the old scanner's files
      // are its frozen ones: the baseline's inputs labelled as component files (`CReporterParityTest`)
      val base = CReporterParityTest.baselineDir
      val component = "(^|/)components/([^/]+)/src/([^/]+)\\.c$".r
      val comps = (base / "manifest.tsv").read.value.split("\n").drop(1).filter(_.nonEmpty).map(_.split("\t", -1)).toVector
        .filter(a => a(4).split(" \\| ").exists(l => component.findFirstMatchIn(l).exists(m => m.group(2) == m.group(3))))
      var checked = 0
      var frozen = 0
      val missing = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (a <- comps) {
        val c = s"${a(0)} (${CReporterParityTest.unesc(a(2))})"
        val text = (base / "inputs" / s"${a(0)}.c.txt").read.value
        CReporterParityTest.frozenOpt(text) match {
          case scala.Some(cf) =>
            frozen += 1
            val idx = CSyntax.parse(SourceText.create(Some(String(CReporterParityTest.unesc(a(2)))), String(text)), Reporter.create)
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
      println(s"[ccorpus] component files: ${comps.size} distinct in the baseline (${frozen} read by the old scanner), old scanner's names checked: $checked, missing: ${missing.size}")
      assert(comps.nonEmpty && frozen > 0 && checked > 0 && missing.isEmpty, missing.take(10).mkString("\n"))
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
