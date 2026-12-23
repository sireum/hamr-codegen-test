package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText}
import org.sireum.hamr.codegen.common.parsers.aadl._
import org.sireum.hamr.codegen.common.parsers.gumbo.{GumboLexer, GumboTokenKind}
import org.sireum.hamr.codegen.microkit.plugins.reporting.ReportUtil
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

import scala.collection.parallel.CollectionConverters._

/** The recorded AADL corpus run (`RobustParsers-requirements.md` §10 criteria 1, 2, and 9 for AADL and GUMBO;
  * `RobustParsers-phase5-plan.md` step 6). Corpora: every `.aadl` file of the test resources (INSPECTA-models
  * included); the AADL checkouts under `~/devel/git` when they exist (CASE, AGREE, gumbo-case-studies,
  * gumbox-case-studies, HAMR-Examples, hamr-tutorials); and the OSATE installation's own AADL, when it is there (the
  * examples plugin's files and the `.aadl` entries of its plugin jars: the predeclared property sets, the EMV2 and
  * Behavior Annex libraries, HAMR's property sets). The expected-result bundles hold no AADL. Each file parses without a
  * crash and without an error (lexical, AADL, or GUMBO), except the files with real syntax errors OSATE rejects too
  * (`knownDefects`), where exactly those lines are reported. Each corpus prints a manifest (`[aadlcorpus] manifest`): its
  * roots and their revisions, files, bytes, and tokens, the tokens parsed and those in opaque (property values, annex
  * bodies other than GUMBO, by annex), recovered, and uncertain regions, the declarations by kind and the GUMBO clauses
  * by kind, and an inventory (each input's SHA-256 and counts). The OSATE oracle (DA3 (b): OSATE's own declaration
  * model compared declaration by declaration) runs outside the test, from the review archive. Time grows linearly with
  * the size of a file; the benchmark (criterion 9) records whole-corpus and largest-file times (median, min, max after
  * warm-up), a generated 10,000-line file against the one-second target, the old scanner (`ReportUtil.parseAadl`) on the
  * models it reads, and lookup latency on a built index. */
class AadlParserCorpusTest extends TestSuite {

  type SMap[K, V] = scala.collection.immutable.Map[K, V]
  val SMap: scala.collection.immutable.Map.type = scala.collection.immutable.Map

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** the kekinian checkout (the test root is `hamr/codegen/jvm/src/test`) */
  val sireumHome: Os.Path = testRoot.up.up.up.up.up

  val gitHome: Os.Path = Os.home / "devel" / "git"

  val externalRoots: Seq[Predef.String] =
    Seq("CASE", "AGREE", "gumbo-case-studies", "gumbox-case-studies", "HAMR-Examples", "hamr-tutorials")

  /** the OSATE installation's plugins directory, if there is one */
  val osatePlugins: scala.Option[Os.Path] = Seq(sireumHome / "bin" / "mac" / "osate.app" / "Contents" / "Eclipse" / "plugins",
    sireumHome / "bin" / "linux" / "osate" / "plugins", sireumHome / "bin" / "win" / "osate" / "plugins").find(_.exists)

  /** the `.aadl` files under `root` (symbolic links followed, each directory once) */
  def walk(root: Os.Path): Vector[Predef.String] = {
    val skip = scala.collection.immutable.Set(".git", "target", "out")
    val seen = scala.collection.mutable.HashSet[Predef.String]()
    val r = scala.collection.mutable.ArrayBuffer[Predef.String]()
    def rec(d: java.io.File): Unit = if (seen.add(d.getCanonicalPath)) {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!skip.contains(e.getName)) rec(e)
        } else if (e.getName.endsWith(".aadl")) r += e.getPath
      }
    }
    if (root.exists) rec(new java.io.File(root.value.value))
    r.toVector
  }

  def read(path: Predef.String): Predef.String =
    new Predef.String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8")

  /** the OSATE installation's AADL: (label, text) of the examples plugin's files and of the plugin jars' entries */
  def osateEntries(plugins: Os.Path): Vector[(Predef.String, Predef.String)] = {
    val dir = new java.io.File(plugins.value.value)
    val files = dir.listFiles().toVector.sortBy(_.getName)
    val loose = files.filter(f => f.isDirectory && f.getName.startsWith("org.osate.examples_"))
      .flatMap(f => walk(Os.path(f.getPath))).map(p => (p, read(p)))
    val jarred = files.filter(f => f.getName.endsWith(".jar")).flatMap { j =>
      val z = new java.util.zip.ZipFile(j)
      try {
        import scala.jdk.CollectionConverters._
        z.entries().asScala.filter(e => !e.isDirectory && e.getName.endsWith(".aadl")).toVector.sortBy(_.getName).map { e =>
          (s"${j.getName}!/${e.getName}", new Predef.String(z.getInputStream(e).readAllBytes(), "UTF-8"))
        }
      } finally z.close()
    }
    loose ++ jarred
  }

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

  /** files with real syntax errors, which OSATE rejects too: the path suffix, the lines the parser reports, and why */
  val knownDefects: Vector[(Predef.String, scala.collection.immutable.Set[Int], Predef.String)] = Vector(
    ("HAMR-Examples/art-experiments-temp-control-simple-temp/aadl/packages/TempControlSoftwareSystem.aadl",
      scala.collection.immutable.Set(286), "GUMBO of an older grammar: `invariants:` with a colon"),
    ("HAMR-Examples/temp-control-simple-temp/aadl/packages/TempControlSoftwareSystem.aadl",
      scala.collection.immutable.Set(274), "GUMBO of an older grammar: `invariants:` with a colon"),
    ("HAMR-Examples/art-experiments-temp-control-simple-temp/aadl/packages/TempSensor.aadl",
      scala.collection.immutable.Set(26, 29, 30, 32, 33, 36, 75, 76, 80, 81, 133),
      "GUMBO of an older grammar: a `defs` library, `integration:` and `initialize:` with colons, `invariant` clauses"),
    ("HAMR-Examples/temp-control-simple-temp/aadl/packages/TempSensor.aadl",
      scala.collection.immutable.Set(26, 29, 30, 32, 33, 36, 75, 76, 80, 81, 133),
      "GUMBO of an older grammar: a `defs` library, `integration:` and `initialize:` with colons, `invariant` clauses"),
    ("HAMR-Examples/contract-examples/aadl/packages/ProdConsPeriodicZ01.aadl", scala.collection.immutable.Set(13),
      "GUMBO of an older grammar: `integration:` with a colon"))

  def knownDefect(path: Predef.String): scala.Option[scala.collection.immutable.Set[Int]] =
    knownDefects.find(d => path.endsWith("/" + d._1)).map(_._2)

  /** per file: (path, SHA-256 of its text, UTF-8 bytes, tokens, declarations by kind, GUMBO clauses by kind, errors
    * (lexical, AADL, GUMBO) and the first few, their lines, recovered regions (AADL and GUMBO), uncertain declarations,
    * the tokens in recovered, opaque, and uncertain regions (each token in one category: recovered, else opaque, else
    * uncertain, else parsed), and the opaque tokens by reason; the same for the GUMBO layer, each GUMBO annex's own
    * tokens (an annex body is one AADL token): recovered, else opaque (its expressions: predicates, function bodies,
    * `modifies` lists), else uncertain, else parsed, Codex p5d #7) */
  case class Result(path: Predef.String, sha: Predef.String, bytes: Int, tokens: Long, kinds: SMap[Predef.String, Int],
                    clauses: SMap[Predef.String, Int], errors: Int, firstErrors: Seq[Predef.String],
                    errorLines: scala.collection.immutable.Set[Int], recovered: Int, uncertain: Int,
                    recoveredTokens: Long, opaqueTokens: Long, uncertainTokens: Long, opaqueReasons: SMap[Predef.String, Long],
                    gumboTokens: Long = 0, gumboRecoveredTokens: Long = 0, gumboOpaqueTokens: Long = 0,
                    gumboUncertainTokens: Long = 0)

  def parseText(path: Predef.String, text: Predef.String): Result = {
    val r = Reporter.create
    val idx = AadlSyntax.parse(SourceText.create(Some(String(path)), String(text)), r)
    val es = r.errors.elements
    val toks = idx.tokens.tokens.elements.filter(_.kind != AadlTokenKind.Eof)
    val offs = toks.map(_.span.offset.toLong).toArray
    // each token's category, by precedence: 3 recovered, 2 opaque, 1 uncertain, 0 parsed
    val cat = new Array[Int](offs.length)
    val reason = new Array[Predef.String](offs.length)
    def mark(a: Long, b: Long, c: Int, why: Predef.String, only: Int => Boolean): Unit = {
      var i = java.util.Arrays.binarySearch(offs, a) match { case x if x >= 0 => x; case x => -x - 1 }
      while (i < offs.length && offs(i) < b) {
        if (cat(i) < c && only(i)) {
          cat(i) = c
          reason(i) = why
        }
        i += 1
      }
    }
    val syms = idx.symbols.elements
    for (s <- syms if s.uncertain.value) mark(s.span.offset.toLong, (s.span.offset + s.span.length).toLong, 1, "", _ => true)
    for (s <- syms) s.valueSpanOpt match {
      case Some(v) if s.kind == AadlSymbolKind.PropertyAssociation || s.kind == AadlSymbolKind.PropertyConstant =>
        mark(v.offset.toLong, (v.offset + v.length).toLong, 2, "property value", _ => true)
      case _ =>
    }
    // (a GUMBO annex's body is read by the GUMBO parser; another annex's body is one opaque token)
    for (s <- syms if s.isAnnex.value && s.lower.value != "gumbo")
      mark(s.span.offset.toLong, (s.span.offset + s.span.length).toLong, 2, s"annex ${s.lower.value} body",
        i => toks(i).kind == AadlTokenKind.Annex)
    for (g <- idx.regions.elements if g.kind == RegionKind.Recovered)
      mark(g.span.offset.toLong, (g.span.offset + g.span.length).toLong, 3, "", _ => true)
    val gumboRecovered = idx.gumbo.elements.map(_._2.regions.size.toInt).sum
    // the GUMBO layer: each annex's tokens, by the same precedence
    var (gTok, gRec, gOpq, gUnc) = (0L, 0L, 0L, 0L)
    for ((_, ga) <- idx.gumbo.elements) {
      val gts = GumboLexer.lex(source = idx.source, body = ga.body, dialect = ga.dialect, reporter = Reporter.create)
        .tokens.elements.filter(_.kind != GumboTokenKind.Eof)
      val goffs = gts.map(_.span.offset.toLong).toArray
      val gcat = new Array[Int](goffs.length)
      def gmark(a: Long, b: Long, c: Int): Unit = {
        var i = java.util.Arrays.binarySearch(goffs, a) match { case x if x >= 0 => x; case x => -x - 1 }
        while (i < goffs.length && goffs(i) < b) {
          if (gcat(i) < c) gcat(i) = c
          i += 1
        }
      }
      for (c <- ga.clauses.elements if c.uncertain.value) gmark(c.span.offset.toLong, (c.span.offset + c.span.length).toLong, 1)
      for (c <- ga.clauses.elements; e <- c.exprs.elements) gmark(e.offset.toLong, (e.offset + e.length).toLong, 2)
      for (g <- ga.regions.elements if g.kind == RegionKind.Recovered) gmark(g.span.offset.toLong, (g.span.offset + g.span.length).toLong, 3)
      gTok += goffs.length
      gRec += gcat.count(_ == 3)
      gOpq += gcat.count(_ == 2)
      gUnc += gcat.count(_ == 1)
    }
    val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
    val sha = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString
    Result(path = path, sha = sha, bytes = bytes.length, tokens = offs.length.toLong,
      kinds = syms.groupBy(_.kind.toString).map(e => (e._1, e._2.size)),
      clauses = idx.gumbo.elements.flatMap(_._2.clauses.elements).groupBy(_.kind.toString).map(e => (e._1, e._2.size)),
      errors = es.size, firstErrors = es.take(3).map(m => m.posOpt match {
        case Some(pos) => s"${pos.beginLine}:${pos.beginColumn} ${m.kind}: ${m.text}"
        case _ => s"${m.kind}: ${m.text}"
      }),
      errorLines = es.flatMap(m => m.posOpt match {
        case Some(pos) => Seq(pos.beginLine.toInt)
        case _ => Seq(-1)
      }).toSet,
      recovered = idx.regions.elements.count(_.kind == RegionKind.Recovered) + gumboRecovered,
      uncertain = syms.count(_.uncertain.value), recoveredTokens = cat.count(_ == 3).toLong,
      opaqueTokens = cat.count(_ == 2).toLong, uncertainTokens = cat.count(_ == 1).toLong,
      opaqueReasons = cat.indices.filter(cat(_) == 2).groupBy(reason(_)).map(e => (e._1, e._2.size.toLong)),
      gumboTokens = gTok, gumboRecoveredTokens = gRec, gumboOpaqueTokens = gOpq, gumboUncertainTokens = gUnc)
  }

  def crash(path: Predef.String, e: Throwable): Result =
    Result(path = path, sha = "", bytes = 0, tokens = 0, kinds = SMap(), clauses = SMap(), errors = -1,
      firstErrors = Seq(s"CRASH $e"), errorLines = scala.collection.immutable.Set(), recovered = 0, uncertain = 0,
      recoveredTokens = 0, opaqueTokens = 0, uncertainTokens = 0, opaqueReasons = SMap())

  /** where the inventories go: `-Dorg.sireum.hamr.codegen.aadlcorpus.inventory=<dir>`, else the git-ignored
    * `results/aadlcorpus-inventory` */
  val inventoryDir: Predef.String = scala.Option(System.getProperty("org.sireum.hamr.codegen.aadlcorpus.inventory"))
    .getOrElse((testRoot / "results" / "aadlcorpus-inventory").value.value)

  /** parses `inputs` (label, text when not a file), in parallel (results in label order); prints the counts, the
    * manifest, and the inventory's digest (the inventory written to `inventoryDir`); fails on any error or crash but the
    * known defects */
  def run(label: Predef.String, inputs: Vector[(Predef.String, scala.Option[Predef.String])],
          roots: Seq[(Predef.String, Predef.String)]): Vector[Result] = {
    val t0 = System.nanoTime
    val rs = inputs.par.map(f => try parseText(f._1, f._2.getOrElse(read(f._1))) catch {
      case e: Throwable => crash(f._1, e)
    }).seq.sortBy(_.path)
    val ms = (System.nanoTime - t0) / 1000000
    // (a known defect must be reported on exactly its lines)
    val bad = rs.filter(r => r.errors != 0 && !knownDefect(r.path).contains(r.errorLines) || r.errors == 0 && knownDefect(r.path).nonEmpty)
    val defects = rs.count(r => knownDefect(r.path).nonEmpty)
    def sum(f: Result => SMap[Predef.String, Int]): Vector[(Predef.String, Int)] =
      rs.flatMap(f(_).toVector).groupBy(_._1).map(e => (e._1, e._2.map(_._2).sum)).toVector.sortBy(_._1)
    val kinds = sum(_.kinds)
    println(s"[aadlcorpus] $label: files=${rs.size} bytes=${rs.map(_.bytes.toLong).sum} declarations=${kinds.map(_._2).sum} " +
      s"gumboClauses=${rs.map(_.clauses.values.sum).sum} errorFiles=${bad.size} recovered=${rs.map(_.recovered).sum} " +
      s"uncertain=${rs.map(_.uncertain).sum} knownDefectFiles=$defects ms=$ms")
    for (b <- bad.take(20)) println(s"[aadlcorpus]   ${b.path}: ${b.errors} ${b.firstErrors.mkString("; ")}")
    for ((name, root) <- roots) println(s"[aadlcorpus] manifest $label: root $name $root")
    val toks = rs.map(_.tokens).sum
    val (ot, rt, ut) = (rs.map(_.opaqueTokens).sum, rs.map(_.recoveredTokens).sum, rs.map(_.uncertainTokens).sum)
    def pct(n: Long): Predef.String = f"${if (toks == 0) 0.0 else 100.0 * n / toks}%.2f%%"
    // (disjoint: a token is recovered, else opaque, else uncertain, else parsed)
    println(s"[aadlcorpus] manifest $label: files=${rs.size} bytes=${rs.map(_.bytes.toLong).sum} tokens=$toks " +
      s"parsedTokens=${toks - ot - rt - ut} (${pct(toks - ot - rt - ut)}) uncertainTokens=$ut (${pct(ut)}) " +
      s"opaqueTokens=$ot (${pct(ot)}) recoveredTokens=$rt (${pct(rt)}) errorFiles=${rs.count(_.errors != 0)} " +
      s"knownDefectFiles=$defects")
    val reasons = rs.flatMap(_.opaqueReasons.toVector).groupBy(_._1).map(e => (e._1, e._2.map(_._2).sum)).toVector
      .sortBy(e => (-e._2, e._1))
    for ((why, n) <- reasons) println(s"[aadlcorpus] manifest $label: opaque $n tokens: $why")
    val gt = rs.map(_.gumboTokens).sum
    val (gr, go, gu) = (rs.map(_.gumboRecoveredTokens).sum, rs.map(_.gumboOpaqueTokens).sum, rs.map(_.gumboUncertainTokens).sum)
    def gpct(n: Long): Predef.String = f"${if (gt == 0) 0.0 else 100.0 * n / gt}%.2f%%"
    println(s"[aadlcorpus] manifest $label: GUMBO layer tokens=$gt parsedTokens=${gt - gr - go - gu} (${gpct(gt - gr - go - gu)}) " +
      s"uncertainTokens=$gu (${gpct(gu)}) opaqueTokens=$go (${gpct(go)}, expressions) recoveredTokens=$gr (${gpct(gr)})")
    println(s"[aadlcorpus] manifest $label: declarations ${kinds.map(e => s"${e._1}=${e._2}").mkString(" ")}")
    println(s"[aadlcorpus] manifest $label: GUMBO clauses ${sum(_.clauses).map(e => s"${e._1}=${e._2}").mkString(" ")}")
    val inventory = rs.map(x => s"${x.path}\t${x.sha}\t${x.bytes}\t${x.tokens}\t${x.tokens - x.opaqueTokens - x.recoveredTokens - x.uncertainTokens}\t" +
      s"${x.uncertainTokens}\t${x.opaqueTokens}\t${x.recoveredTokens}\t${x.kinds.values.sum}\t${x.clauses.values.sum}\t${x.errors}")
      .mkString("", "\n", "\n")
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(inventory.getBytes(java.nio.charset.StandardCharsets.UTF_8))
      .map(b => f"${b & 0xff}%02x").mkString
    java.nio.file.Files.createDirectories(java.nio.file.Paths.get(inventoryDir))
    java.nio.file.Files.write(java.nio.file.Paths.get(inventoryDir, s"$label.tsv"), inventory.getBytes(java.nio.charset.StandardCharsets.UTF_8))
    println(s"[aadlcorpus] manifest $label: inventory ${rs.size} lines, sha256 $digest, written to $inventoryDir/$label.tsv")
    assert(rs.nonEmpty && bad.isEmpty, s"$label: ${bad.size} files with errors or crashes")
    rs
  }

  def parse(text: Predef.String): AadlIndex = AadlSyntax.parse(SourceText.create(None(), String(text)), Reporter.create)

  /** the time to parse `src` (best of 3) */
  def time(src: Predef.String): Long = {
    val s = String(src)
    (1 to 3).map { _ =>
      val t0 = System.nanoTime
      AadlSyntax.parse(SourceText.create(None(), s), Reporter.create)
      System.nanoTime - t0
    }.min
  }

  val tests = Tests {

    * - {
      val root = testRoot / "resources"
      val rs = run("resources", walk(root).map(f => (f, scala.None)), Seq(("test resources", s"${root.value} at ${revision(root)}")))
      // (INSPECTA-models is part of it)
      assert(rs.exists(_.path.contains("/INSPECTA-models/")) && rs.size >= 300)
    }

    * - {
      val present = externalRoots.map(n => (n, gitHome / n)).filter(_._2.exists)
      if (present.isEmpty) println("[aadlcorpus] external: no AADL checkouts under ~/devel/git; skipped")
      else run("external", present.toVector.flatMap(e => walk(e._2)).map(f => (f, scala.None)),
        present.map(e => (e._1, s"${e._2.value} at ${revision(e._2)}")))
    }

    * - {
      osatePlugins match {
        case scala.Some(plugins) =>
          val entries = osateEntries(plugins)
          // (no two entries may share a label)
          assert(entries.nonEmpty && entries.map(_._1).distinct.size == entries.size)
          run("OSATE", entries.map(e => (e._1, scala.Some(e._2))), Seq(("OSATE plugins", plugins.value.value)))
        case _ => println("[aadlcorpus] OSATE: no OSATE installation under bin/; skipped")
      }
    }

    * - {
      // criterion 9 (§4 protocol): two warm-up rounds, then five timed ones (median, min, max)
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
      val newAll = rounds(() => files.foreach(f => AadlSyntax.parse(SourceText.create(Some(String(f)), String(read(f))), Reporter.create)))
      println(s"[aadlcorpus] bench resources (${files.size} files, $bytes bytes, one thread, incl. reads): new lex+parse+index+GUMBO ${stats(newAll)}")
      // the old scanner reads a model directory (`parseAadl` walks it); the models it reads without failing, and the new
      // parser on their files
      val models = (testRoot / "resources" / "models").list.elements.filter(_.isDir.value)
        .flatMap(_.list.elements.filter(_.isDir.value)).toVector
      System.setProperty("org.sireum.silenthalt", "true")
      val accepted = try models.filter(m => try { ReportUtil.parseAadl(m, m); true } catch { case _: Throwable => false })
        finally System.setProperty("org.sireum.silenthalt", "false")
      val acceptedFiles = accepted.flatMap(m => walk(m))
      val oldT = rounds(() => accepted.foreach(m => ReportUtil.parseAadl(m, m)))
      val newT = rounds(() => acceptedFiles.foreach(f => AadlSyntax.parse(SourceText.create(Some(String(f)), String(read(f))), Reporter.create)))
      println(s"[aadlcorpus] bench the ${accepted.size} of ${models.size} models the old scanner reads (${acceptedFiles.size} files, " +
        s"incl. reads and its walk): new ${stats(newT)}; old ${stats(oldT)}")
      // the largest file of every corpus, and a generated 10,000-line file, no I/O
      val all = files ++ externalRoots.flatMap(n => walk(gitHome / n))
      val big = all.maxBy(f => new java.io.File(f).length)
      val bigText = String(read(big))
      val bigT = rounds(() => AadlSyntax.parse(SourceText.create(None(), bigText), Reporter.create))
      println(s"[aadlcorpus] bench largest file $big (${bigText.value.count(_ == '\n')} lines, ${bigText.size} chars): ${stats(bigT)}")
      val gumboFile = files.filter(f => read(f).contains("annex GUMBO")).maxBy(f => new java.io.File(f).length)
      val unit = read(gumboFile)
      val lines = unit.count(_ == '\n')
      val gen = String(Vector.fill(scala.math.max(1, 10000 / scala.math.max(1, lines)) + 1)(unit).mkString("\n"))
      val genT = rounds(() => AadlSyntax.parse(SourceText.create(None(), gen), Reporter.create))
      println(s"[aadlcorpus] bench generated ${gen.value.count(_ == '\n')} lines (copies of $gumboFile): ${stats(genT)}")
      assert(genT.sorted.apply(2) < 1000000000L, "a 10,000-line generated file takes a second or more")
      // lookups on a built index (memoized tables built by the first call): the resource file with the most declarations
      val (lookupFile, idx) = files.sortBy(f => -new java.io.File(f).length).take(10).map(f => (f, parse(read(f))))
        .maxBy(_._2.symbols.size.toInt)
      val syms = idx.symbols.elements.toVector
      val pkg = syms.find(_.kind == AadlSymbolKind.Package).map(_.name.value).getOrElse("")
      val classifiers = syms.filter(_.isClassifier.value)
      val qnames = classifiers.map(c => String(s"$pkg::${c.name.value}")).take(1000)
      val ids = classifiers.map(_.id).take(1000)
      val offsets = syms.map(_.nameSpan.offset).take(1000)
      println(s"[aadlcorpus] bench lookups on $lookupFile (${syms.size} declarations, ${classifiers.size} classifiers)")
      def perCall(label: Predef.String, n: Int, f: Int => Unit): Unit = {
        f(0)
        val ts = (0 until 5).map { _ =>
          val t0 = System.nanoTime
          var i = 0
          while (i < n) { f(i); i += 1 }
          (System.nanoTime - t0) / n
        }.sorted
        println(s"[aadlcorpus] bench lookup $label: median ${ts(2)} ns per call (min ${ts.head}, max ${ts.last}; $n calls a round)")
        assert(ts(2) < 1000000L, s"$label: a lookup took a millisecond or more")
      }
      assert(qnames.nonEmpty)
      perCall("component(P::T)", 100000, i => idx.component(qnames(i % qnames.size)))
      perCall("features(classifier)", 100000, i => idx.features(ids(i % ids.size)))
      perCall("properties(owner)", 100000, i => idx.properties(ids(i % ids.size)))
      perCall("symbolAt(offset)", 100000, i => idx.symbolAt(offsets(i % offsets.size)))
      // GUMBO: the resource file with the most clauses
      val (gf, gidx) = files.filter(f => read(f).contains("annex GUMBO")).map(f => (f, parse(read(f))))
        .maxBy(_._2.gumbo.elements.map(_._2.clauses.size.toInt).sum)
      val gids = gidx.gumbo.elements.flatMap(g => g._2.clauses.elements.filter(_.hasId.value)
        .map(c => (gidx.symbols(g._1).owner, c.name))).toVector
      println(s"[aadlcorpus] bench GUMBO lookups on $gf (${gids.size} clauses with ids)")
      assert(gids.nonEmpty)
      perCall("gumboClause(owner, id)", 100000, i => gidx.gumboClause(gids(i % gids.size)._1, gids(i % gids.size)._2))
    }

    * - {
      // criterion 9: time grows linearly with size (one file repeated k times: a file may hold several packages; best
      // of 3 runs each)
      val files = walk(testRoot / "resources")
      val sample = files.filter(f => read(f).contains("annex GUMBO")).maxBy(f => new java.io.File(f).length)
      val base = read(sample)
      def timeK(k: Int): Long = time(Vector.fill(k)(base).mkString("\n"))
      timeK(8)
      val t8 = timeK(8)
      val t64 = timeK(64)
      println(f"[aadlcorpus] scaling ($sample, ${base.length} chars): x8 ${t8 / 1000}us, x64 ${t64 / 1000}us, ratio ${t64.toDouble / t8}%.1f")
      assert(t64 < t8 * 16, s"x64 took ${t64.toDouble / t8} times x8 (linear: 8)")
    }
  }
}
