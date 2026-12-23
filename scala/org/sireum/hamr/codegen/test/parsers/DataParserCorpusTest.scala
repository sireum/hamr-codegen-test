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
  }
}
