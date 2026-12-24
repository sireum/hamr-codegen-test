package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{Region, RegionKind, SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.xml._
import org.sireum.hamr.codegen.common.parsers.json._
import org.sireum.hamr.codegen.common.parsers.toml._
import org.sireum.hamr.codegen.common.parsers.rosmsg._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

import scala.collection.parallel.CollectionConverters._

/** The recorded corpus run of the Phase 6 data formats (`RobustParsers-requirements.md` §10 criterion 2,
  * `RobustParsers-phase6-plan.md` step 7). Corpora, for each of XML, JSON, TOML, and ROS 2 interface files:
  * `resources` (the test resources, INSPECTA-models included; the expected-result bundles are themselves JSON files
  * here), `results` (what the test suites generated, when present), and `bundles` (the generated files inside the
  * expected-result bundles, which are not on disk). XML is `.xml`, `.launch`, and a `.system` file that starts with
  * `<` (the others are OSATE property files); JSON is `.json` (strict, or JSONC under `.vscode/` and for `.jsonc`) and
  * `colcon.meta` (hash comments); TOML is `.toml`; ROS 2 interfaces are `.msg`, `.srv`, and `.action`, each read as its
  * kind. Every file parses without an error (`knownDefects` lists the exceptions: none) and losslessly. Each corpus
  * prints a manifest (`[datacorpus] manifest`): its files, bytes, and tokens, the tokens parsed and those in opaque
  * (an XML DOCTYPE's internal subset, the one construct §7.4 keeps opaque), recovered, and uncertain regions, and the
  * indexed items by kind. The oracles (DF2 (a): StAX and xmllint, Jackson, tomllib, rosidl fixtures) run outside the
  * test, from the review archive. */
class DataParserCorpusTest extends TestSuite {

  type SMap[K, V] = scala.collection.immutable.Map[K, V]

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** files with errors the format's own tools report too: (format, label) -> why */
  val knownDefects: SMap[(Predef.String, Predef.String), Predef.String] = scala.collection.immutable.Map()

  case class Input(fmt: Predef.String, mode: Predef.String, label: Predef.String, corpus: Predef.String, text: Predef.String)

  case class Outcome(input: Input, errors: Vector[Predef.String], tokens: Long, opaque: Long, recovered: Long,
                     uncertain: Long, items: SMap[Predef.String, Long], lossless: Predef.String)

  def formatOf(name: Predef.String, path: Predef.String, text: => Predef.String): scala.Option[(Predef.String, Predef.String)] = {
    if (name.endsWith(".xml") || name.endsWith(".launch")) scala.Some(("xml", ""))
    else if (name.endsWith(".system")) { if (text.stripPrefix("\ufeff").trim.startsWith("<")) scala.Some(("xml", "")) else scala.None } // (a BOM may come first)
    else if (name == "colcon.meta") scala.Some(("json", "HashComment"))
    else if (name.endsWith(".jsonc") || (name.endsWith(".json") && path.contains("/.vscode/"))) scala.Some(("json", "Jsonc"))
    else if (name.endsWith(".json")) scala.Some(("json", "Strict"))
    else if (name.endsWith(".toml")) scala.Some(("toml", ""))
    else if (name.endsWith(".msg")) scala.Some(("ros", "Message"))
    else if (name.endsWith(".srv")) scala.Some(("ros", "Service"))
    else if (name.endsWith(".action")) scala.Some(("ros", "Action"))
    else scala.None
  }

  def read(f: java.io.File): Predef.String = new Predef.String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8")

  def inputs: Vector[Input] = {
    val r = scala.collection.mutable.ArrayBuffer[Input]()
    val skip = scala.collection.immutable.Set(".git", "target", "build", "install", "log", "out", "CMakeFiles", "slang-build", ".idea")
    val seen = scala.collection.mutable.HashSet[Predef.String]()
    def rec(d: java.io.File, corpus: Predef.String): Unit = if (seen.add(d.getCanonicalPath)) {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) { if (!skip.contains(e.getName)) rec(e, corpus) }
        else {
          lazy val text = read(e)
          formatOf(e.getName, e.getPath, text) match {
            case scala.Some((f, m)) => r += Input(f, m, e.getPath.stripPrefix(testRoot.value.value + "/"), corpus, text)
            case _ =>
          }
        }
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value), "resources")
    rec(new java.io.File((testRoot / "results").value.value), "results")
    for ((label, content) <- ParserCorpus.bundleEntries(testRoot, Vector(".xml", ".launch", ".system", ".json", ".jsonc",
      "colcon.meta", ".toml", ".msg", ".srv", ".action"))) {
      val path = label.split("::").last
      formatOf(path.split('/').last, path, content) match {
        case scala.Some((f, m)) => r += Input(f, m, label, "bundles", content)
        case _ =>
      }
    }
    r.toVector
  }

  def L(z: Z): Long = z.toLong

  def regionTokens(regions: Seq[Region], toks: Seq[Span], kind: RegionKind.Type): Long = {
    val rs = regions.filter(_.kind == kind).map(g => (L(g.span.offset), L(g.span.offset) + L(g.span.length)))
    if (rs.isEmpty) 0L else toks.count(t => rs.exists(g => L(t.offset) >= g._1 && L(t.offset) < g._2 && L(t.length) > 0)).toLong
  }

  def tiling(spans: Seq[Span], size: Z): Predef.String = {
    var pos = 0L
    for (sp <- spans.filter(x => L(x.length) > 0).sortBy(x => L(x.offset))) {
      if (L(sp.offset) != pos) return s"at ${sp.offset}: expected $pos"
      pos = L(sp.offset) + L(sp.length)
    }
    if (pos != L(size)) s"covered to $pos of $size" else ""
  }

  def parse(in: Input): Outcome = {
    val r = Reporter.create
    val st = SourceText.create(None(), String(in.text))
    def errs: Vector[Predef.String] = r.errors.elements.map(m => s"${m.posOpt.map(p => p.beginLine.toString).getOrElse("?")}: ${m.text}").toVector
    in.fmt match {
      case "xml" =>
        val idx = XmlSyntax.parse(st, r)
        val toks = idx.tokens.tokens.elements.map(_.span)
        val opaque = idx.tokens.tokens.elements.count(t => t.kind == XmlTokenKind.Doctype && idx.source.text(t.span).value.contains("[")).toLong
        val els = idx.nodes.elements.count(_.kind == XmlNodeKind.Element).toLong
        Outcome(in, errs, toks.size.toLong, opaque, regionTokens(idx.regions.elements, toks, RegionKind.Recovered),
          regionTokens(idx.regions.elements, toks, RegionKind.Uncertain),
          scala.collection.immutable.Map("elements" -> els, "attributes" -> L(idx.attributes.size),
            "text" -> idx.nodes.elements.count(_.kind == XmlNodeKind.Text).toLong, "markers" -> L(idx.markers.size)),
          tiling(toks ++ idx.tokens.trivia.elements.map(_.span), st.size))
      case "json" =>
        val mode = if (in.mode == "HashComment") JsonMode.HashComment else if (in.mode == "Jsonc") JsonMode.Jsonc else JsonMode.Strict
        val idx = JsonSyntax.parse(st, mode, r)
        val toks = idx.tokens.tokens.elements.map(_.span)
        Outcome(in, errs, toks.size.toLong, 0, regionTokens(idx.regions.elements, toks, RegionKind.Recovered),
          regionTokens(idx.regions.elements, toks, RegionKind.Uncertain),
          scala.collection.immutable.Map("values" -> L(idx.values.size),
            "members" -> idx.values.elements.count(_.keySpanOpt.nonEmpty.value).toLong, "markers" -> L(idx.markers.size),
            "policy headers" -> L(idx.headers.size)),
          tiling(toks ++ idx.tokens.trivia.elements.map(_.span), st.size))
      case "toml" =>
        val idx = TomlSyntax.parse(st, r)
        val toks = idx.tokens.elements.map(_.span)
        Outcome(in, errs, toks.size.toLong, 0, regionTokens(idx.regions.elements, toks, RegionKind.Recovered),
          regionTokens(idx.regions.elements, toks, RegionKind.Uncertain),
          scala.collection.immutable.Map("keys" -> L(idx.keys.size), "values" -> L(idx.values.size),
            "headers" -> L(idx.headers.size), "cargo dependencies" -> L(idx.cargoDependencies.size),
            "markers" -> L(idx.markers.size)),
          tiling(toks ++ idx.trivia.elements.map(_.span), st.size))
      case _ =>
        val kind = if (in.mode == "Service") RosInterfaceKind.Service else if (in.mode == "Action") RosInterfaceKind.Action else RosInterfaceKind.Message
        val idx = RosInterface.parse(st, kind, r)
        val toks = idx.tokens.elements.map(_.span)
        Outcome(in, errs, toks.size.toLong, 0, regionTokens(idx.regions.elements, toks, RegionKind.Recovered), 0,
          scala.collection.immutable.Map("fields" -> idx.entries.elements.count(!_.isConstant.value).toLong,
            "constants" -> idx.entries.elements.count(_.isConstant.value).toLong, "policy headers" -> L(idx.headers.size)),
          tiling(toks ++ idx.trivia.elements.map(_.span), st.size))
    }
  }

  val tests = Tests {

    * - {
      val t0 = System.nanoTime
      val ins = inputs
      // (a manifest of the inputs, when asked for: format, label, SHA-256; the oracle run lists the same, Codex p6c #12)
      scala.Option(System.getenv("HAMR_DATACORPUS_MANIFEST")).foreach { m =>
        def sha(s: Predef.String): Predef.String = java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")).map(b => f"$b%02x").mkString
        val lines = ins.map(i => s"${i.fmt}\t${i.label}\t${sha(i.text)}").sorted
        java.nio.file.Files.write(java.nio.file.Paths.get(m), lines.mkString("", "\n", "\n").getBytes("UTF-8"))
        println(s"[datacorpus] manifest of ${lines.size} inputs written to $m")
      }
      val outs = ins.par.map(parse).seq.toVector
      var bad = Vector[Predef.String]()
      for (((fmt, corpus), os) <- outs.groupBy(o => (o.input.fmt, o.input.corpus)).toSeq.sortBy(_._1)) {
        val items = os.flatMap(_.items.toSeq).groupBy(_._1).map(p => s"${p._1} ${p._2.map(_._2).sum}").toSeq.sorted
        val modes = os.groupBy(_.input.mode).filter(_._1.nonEmpty).map(p => s"${p._1} ${p._2.size}").toSeq.sorted
        println(s"[datacorpus] manifest $fmt/$corpus: files ${os.size}${if (modes.nonEmpty) modes.mkString(" (", ", ", ")") else ""}, " +
          s"bytes ${os.map(_.input.text.getBytes("UTF-8").length.toLong).sum}, tokens ${os.map(_.tokens).sum}, " +
          s"parsed ${os.map(o => o.tokens - o.opaque - o.recovered).sum}, opaque ${os.map(_.opaque).sum}, " +
          s"recovered ${os.map(_.recovered).sum}, uncertain ${os.map(_.uncertain).sum}, " +
          s"with errors ${os.count(_.errors.nonEmpty)}; ${items.mkString(", ")}")
        for (o <- os) {
          val known = knownDefects.get((fmt, o.input.label))
          if (o.lossless.nonEmpty) bad :+= s"$fmt ${o.input.label}: not lossless: ${o.lossless}"
          if (o.errors.nonEmpty && known.isEmpty) bad :+= s"$fmt ${o.input.label}: ${o.errors.take(2).mkString("; ")}"
          if (o.errors.isEmpty && known.nonEmpty) bad :+= s"$fmt ${o.input.label}: a known defect no longer reported"
          if (o.recovered > 0 || o.uncertain > 0) if (known.isEmpty) bad :+= s"$fmt ${o.input.label}: recovery regions in a file without errors"
        }
      }
      println(s"[datacorpus] ${outs.size} files in ${(System.nanoTime - t0) / 1000000} ms, ${bad.size} failures")
      for (b <- bad.take(20)) println(s"[datacorpus]   $b")
      for (f <- Seq("xml", "json", "toml", "ros")) assert(outs.exists(o => o.input.fmt == f && o.input.corpus == "bundles") || f == "ros", f)
      assert(outs.size > 4000 && bad.isEmpty)
    }

    * - {
      // criterion 9 (the §4 protocol): medians and tails of timed rounds after warm-up, one thread, excluding I/O; input
      // bytes and tokens; the corpus per format, its largest file, a generated 10,000-line file against the one-second
      // target, the largest AIR model against its own target (one second per 10 MB, DF5), lookup latency on a built
      // index, the old MSD reader (SAX) against the robust one with its projection, and the deepest nesting
      val ins = inputs
      def nanos(f: () => Unit, rounds: Int = 7, warm: Int = 3): Vector[Long] = {
        for (_ <- 0 until warm) f()
        (0 until rounds).map { _ => val t0 = System.nanoTime; f(); System.nanoTime - t0 }.toVector.sorted
      }
      def ms(v: Long): Predef.String = f"${v / 1e6}%.1f ms"
      def med(v: Vector[Long]): Long = v(v.size / 2)
      println(s"[dataspeed] machine: ${System.getProperty("os.arch")} ${Runtime.getRuntime.availableProcessors} cores, Java ${System.getProperty("java.version")} (${System.getProperty("java.vm.name")}), -Xmx ${Runtime.getRuntime.maxMemory / (1L << 20)} MB")
      // (the parse alone, the source text made from the file's text included and the corpus checks left out; then the
      // parse with the lookup indexes the index builds once on first use, Codex p6c #11)
      def parseOnly(i: Input): Any = {
        val st = SourceText.create(None(), String(i.text))
        i.fmt match {
          case "xml" => XmlSyntax.parse(st, Reporter.create)
          case "json" => JsonSyntax.parse(st, if (i.mode == "HashComment") JsonMode.HashComment else if (i.mode == "Jsonc") JsonMode.Jsonc else JsonMode.Strict, Reporter.create)
          case "toml" => TomlSyntax.parse(st, Reporter.create)
          case _ => RosInterface.parse(st, if (i.mode == "Service") RosInterfaceKind.Service else if (i.mode == "Action") RosInterfaceKind.Action else RosInterfaceKind.Message, Reporter.create)
        }
      }
      def withIndexes(i: Input): Any = parseOnly(i) match {
        case x: XmlIndex => (x.byName, x.byChild, x.byExpandedName)
        case j: JsonIndex => j.byMember
        case t: TomlIndex => (t.byPath, t.byTable)
        case r: RosInterfaceIndex => r.byFieldName
        case o => o
      }
      for (fmt <- Seq("xml", "json", "toml", "ros")) {
        val fs = ins.filter(_.fmt == fmt)
        val bytes = fs.map(_.text.getBytes("UTF-8").length.toLong).sum
        val toks = fs.map(i => parse(i).tokens).sum
        val all = nanos(() => for (i <- fs) parseOnly(i), rounds = 5, warm = 2)
        val idx = nanos(() => for (i <- fs) withIndexes(i), rounds = 5, warm = 2)
        val big = fs.maxBy(_.text.length)
        val one = nanos(() => parseOnly(big))
        println(s"[dataspeed] $fmt corpus: ${fs.size} files, $bytes bytes, $toks tokens: parse median ${ms(med(all))}, max ${ms(all.last)} " +
          s"(${ms(med(all) * 1000 / math.max(1L, bytes / 1000))} per MB); with the lookup indexes median ${ms(med(idx))}; " +
          s"largest ${big.label} (${big.text.length} chars): median ${ms(med(one))}, max ${ms(one.last)}")
      }
      // generated 10,000-line files, one per format, against the one-second target
      val gen = Seq(
        Input("xml", "", "generated", "gen", "<system>\n" + (0 until 3333).map(i => s"  <memory_region name=\"m$i\" size=\"0x1000\" />\n  <!-- c$i -->\n  <protection_domain name=\"p$i\" domain=\"d\"><map mr=\"m$i\" vaddr=\"0x$i\" perms=\"rw\" /></protection_domain>\n").mkString + "</system>\n"),
        Input("json", "Strict", "generated", "gen", "{\n" + (0 until 9998).map(i => s"  \"k$i\": [$i, \"s$i\", {\"a\": true}]").mkString(",\n") + "\n}\n"),
        Input("toml", "", "generated", "gen", (0 until 2500).map(i => s"[t$i]\nname = \"n$i\"\nversion = \"1.$i\" # c\nfeatures = [\"a\", \"b\"]\n").mkString),
        Input("ros", "Message", "generated", "gen", (0 until 5000).map(i => s"# doc $i\nint32[<=4] f$i [1, 2]\n").mkString))
      for (g <- gen) {
        val t = nanos(() => parseOnly(g))
        println(s"[dataspeed] ${g.fmt} generated ${g.text.count(_ == '\n')} lines (${g.text.length} chars): median ${ms(med(t))}, max ${ms(t.last)}")
        assert(med(t) < 1000000000L, g.fmt)
      }
      // the largest AIR instance model (DF5: one second per 10 MB)
      val air = ins.filter(i => i.fmt == "json" && i.label.endsWith("_Instance.json")).maxBy(_.text.length)
      val ta = nanos(() => parseOnly(air), rounds = 5, warm = 2)
      val per10 = med(ta) * 10L * 1000000L / air.text.getBytes("UTF-8").length.toLong
      // (the target holds on a machine other work does not saturate: with a load average at or over the core count, the
      // timing is recorded with the load and not held to the target)
      val load = java.lang.management.ManagementFactory.getOperatingSystemMXBean.getSystemLoadAverage
      val cores = Runtime.getRuntime.availableProcessors
      println(f"[dataspeed] AIR ${air.label} (${air.text.getBytes("UTF-8").length} bytes): median ${ms(med(ta))}, min ${ms(ta.head)}, max ${ms(ta.last)}, ${ms(per10)} per 10 MB (target 1000 ms; load average $load%.1f on $cores cores${if (load >= cores) ": not held to the target" else ""})")
      if (load < cores) assert(per10 < 1000000000L)
      // lookup latency on a built index (median of 10,000 calls)
      def lat(label: Predef.String, f: Int => Unit): Unit = {
        for (k <- 0 until 2000) f(k)
        val v = (0 until 10000).map { k => val t0 = System.nanoTime; f(k); System.nanoTime - t0 }.toVector.sorted
        println(s"[dataspeed] lookup $label: median ${v(v.size / 2)} ns, p99 ${v(v.size * 99 / 100)} ns")
      }
      val bigMsd = ins.filter(i => i.fmt == "xml" && i.text.contains("<system")).maxBy(_.text.length)
      val xi = XmlSyntax.parse(SourceText.create(None(), String(bigMsd.text)), Reporter.create)
      val names = xi.nodes.elements.filter(_.isElement.value).map(_.name).distinct.toVector
      lat(s"xml elements(name) (${bigMsd.label}, ${xi.nodes.size} nodes)", k => xi.elements(names(k % names.size)))
      lat("xml path(system/protection_domain[@name=...])", k => xi.path(String("system/memory_region")))
      val ji = JsonSyntax.parse(SourceText.create(None(), String(air.text)), JsonMode.Strict, Reporter.create)
      lat(s"json pointer (AIR, ${ji.values.size} values)", k => ji.pointer(String("/components/0/identifier")))
      lat("json member (AIR root)", k => ji.member(ji.roots(0), String("components")))
      val bigToml = ins.filter(_.fmt == "toml").maxBy(_.text.length)
      val ti = TomlSyntax.parse(SourceText.create(None(), String(bigToml.text)), Reporter.create)
      val paths = ti.keys.elements.map(k => k.path.elements.map(p => "\"" + p.value.replace("\"", "\\\"") + "\"").mkString(".")).toVector
      lat(s"toml value(path) (${bigToml.label}, ${ti.keys.size} keys)", k => ti.value(String(paths(k % paths.size))))
      lat("toml cargoDependencies", _ => ti.cargoDependencies)
      // (ROS 2 interfaces, Codex p6d #8: `field(name)` through its index, on the largest corpus interface and the
      // generated one)
      for (ri <- Seq(ins.filter(_.fmt == "ros").maxBy(_.text.length), gen.filter(_.fmt == "ros").head)) {
        val rk = if (ri.mode == "Service") RosInterfaceKind.Service else if (ri.mode == "Action") RosInterfaceKind.Action else RosInterfaceKind.Message
        val rx = RosInterface.parse(SourceText.create(None(), String(ri.text)), rk, Reporter.create)
        val fns = rx.entries.elements.filter(!_.isConstant.value).map(_.name).distinct.toVector
        lat(s"ros field(name) (${ri.label}, ${rx.entries.size} entries)", k => rx.field(fns(k % fns.size)))
      }
      // the old MSD reader against the robust one, on the corpus descriptions the old one reads
      val msds = ins.filter(i => i.fmt == "xml" && i.corpus != "bundles" && i.text.contains("<system")).map(i => testRoot / i.label)
      def oldMsd(f: Os.Path): Unit = try { org.sireum.hamr.codegen.microkit.plugins.reporting.MSDParser.parse(f, f.up, Reporter.create) } catch { case _: Throwable => }
      val readable = msds.filter { f => try { org.sireum.hamr.codegen.microkit.plugins.reporting.MSDParser.parse(f, f.up, Reporter.create).nonEmpty.value } catch { case _: Throwable => false } }
      // (both with their file reads, as the reporter calls them, Codex p6c #11)
      val tOld = nanos(() => for (f <- readable) oldMsd(f), rounds = 5, warm = 2)
      val tNew = nanos(() => for (f <- readable) org.sireum.hamr.codegen.microkit.plugins.reporting.MsdLegacyProjection.project(
        XmlSyntax.parse(SourceText.create(Some(f.name), f.read), Reporter.create), f.up, Reporter.create), rounds = 5, warm = 2)
      println(s"[dataspeed] MSD (${readable.size} descriptions, each read from its file): old SAX reader median ${ms(med(tOld))}, robust parse and projection median ${ms(med(tNew))}")
      // the deepest nesting in the corpus (for the nesting limit, §4)
      def depthXml(i: Input): Int = {
        val idx = XmlSyntax.parse(SourceText.create(None(), String(i.text)), Reporter.create)
        val d = new Array[Int](idx.nodes.size.toInt)
        var m = 0
        for (nd <- idx.nodes.elements) { val k = nd.id.toInt; d(k) = if (L(nd.parent) >= 0) d(nd.parent.toInt) + 1 else 1; m = math.max(m, d(k)) }
        m
      }
      def depthJson(i: Input): Int = {
        val mode = if (i.mode == "HashComment") JsonMode.HashComment else if (i.mode == "Jsonc") JsonMode.Jsonc else JsonMode.Strict
        val idx = JsonSyntax.parse(SourceText.create(None(), String(i.text)), mode, Reporter.create)
        val d = new Array[Int](idx.values.size.toInt)
        var m = 0
        for (v <- idx.values.elements) { val k = v.id.toInt; d(k) = if (L(v.parent) >= 0) d(v.parent.toInt) + 1 else 1; m = math.max(m, d(k)) }
        m
      }
      val dx = ins.filter(_.fmt == "xml").map(i => (depthXml(i), i.label)).maxBy(_._1)
      val dj = ins.filter(_.fmt == "json").map(i => (depthJson(i), i.label)).maxBy(_._1)
      println(s"[dataspeed] deepest nesting: XML ${dx._1} (${dx._2}), JSON ${dj._1} (${dj._2})")
    }
  }
}
