package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{EditPolicy, MarkerForm, RegionKind, SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.xml._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 6 fixtures for the XML parser (`RobustParsers-requirements.md` §7.4, `RobustParsers-phase6-plan.md`), and a
  * first sweep of the corpus's XML. */
class XmlParserUnitTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def parse(src: Predef.String): (XmlIndex, Reporter) = {
    val r = Reporter.create
    (XmlSyntax.parse(SourceText.create(None(), String(src)), r), r)
  }

  def noErrors(r: Reporter): Unit = assert(!r.hasError.value, r.messages)

  def text(idx: XmlIndex, sp: Span): Predef.String = idx.source.text(sp).value

  def cp(s: Predef.String, sub: Predef.String, from: Int = 0): Long = {
    val j = s.indexOf(sub, from)
    assert(j >= 0, sub)
    s.codePointCount(0, j).toLong
  }

  def one(idx: XmlIndex, name: Predef.String): XmlNode = {
    val es = idx.elements(String(name))
    assert(es.size == 1, s"$name: ${es.size}")
    es(0)
  }

  /** the tokens and trivia tile the source: "" or where they do not */
  def tiles(idx: XmlIndex): Predef.String = {
    val spans = (idx.tokens.tokens.elements.map(_.span) ++ idx.tokens.trivia.elements.map(_.span)).filter(_.length > 0)
      .sortBy(_.offset.toLong)
    var pos = 0L
    for (sp <- spans) {
      if (sp.offset.toLong != pos) return s"at ${sp.offset}: expected $pos"
      pos = sp.offset.toLong + sp.length.toLong
    }
    if (pos != idx.source.size.toLong) s"covered to $pos of ${idx.source.size}" else ""
  }

  val msd: Predef.String =
    """<?xml version="1.0" encoding="UTF-8"?>
      |<system xmlns:xi="http://www.w3.org/2001/XInclude">
      |  <!-- Content between markers will be preserved if codegen is rerun -->
      |  <!-- the included <domains> element must precede every <protection_domain> -->
      |  <xi:include href="microkit.schedule.xml" />
      |  <protection_domain name="t_MON" domain="domain_1">
      |    <program_image path="t_MON.elf" />
      |    <protection_domain name="t" domain="domain_1" id="1">
      |      <program_image path="t.elf" />
      |      <map mr="t_mr"
      |           vaddr="0x10_000_000"
      |           perms="rw"
      |           setvar_vaddr="p_queue_1"
      |      />
      |
      |      <!-- BEGIN CONTENT MARKER t -->
      |      <map mr="user" vaddr="0x20_000_000" perms="r" />
      |      <!-- END CONTENT MARKER t -->
      |    </protection_domain>
      |  </protection_domain>
      |  <memory_region name="t_mr" size="0x1_000" />
      |  <channel>
      |    <end pd="t" id="0" />
      |    <end pd="u" id="1" />
      |  </channel>
      |</system>
      |""".stripMargin

  val tests = Tests {

    * - {
      // a Microkit system description: elements, attributes, namespaces, markers, edit policy, lookups
      val (idx, r) = parse(msd)
      noErrors(r)
      assert(tiles(idx) == "")
      val sys = idx.nodes(idx.rootElement)
      assert(sys.name == String("system") && text(idx, sys.span).startsWith("<system ") && text(idx, sys.span).endsWith("</system>"))
      assert(text(idx, sys.endTagSpanOpt.get) == "</system>")
      val inc = one(idx, "xi:include")
      assert(inc.prefix == String("xi") && inc.local == String("include") && inc.namespace == String("http://www.w3.org/2001/XInclude"))
      assert(inc.endTagSpanOpt.isEmpty && inc.contentSpanOpt.isEmpty && text(idx, inc.span) == "<xi:include href=\"microkit.schedule.xml\" />")
      assert(idx.attributeValue(inc.id, String("href")) == Some(String("microkit.schedule.xml")))
      // a multi-line start tag: the element from its `<` through its `/>`; each value inside its quotes
      val m = idx.path(String("system/protection_domain[@name='t_MON']/protection_domain[@name='t']/map"))
      assert(m.size == 2)
      assert(text(idx, m(0).span).startsWith("<map mr=\"t_mr\"\n") && text(idx, m(0).span).endsWith("p_queue_1\"\n      />"))
      val sv = idx.attribute(m(0).id, String("setvar_vaddr"))(0)
      assert(text(idx, sv.valueSpanOpt.get) == "p_queue_1" && text(idx, sv.rawSpanOpt.get) == "\"p_queue_1\"" &&
        text(idx, sv.nameSpan) == "setvar_vaddr" && sv.value == String("p_queue_1"))
      assert(idx.source.pos(m(0).span).beginLine == 10 && idx.source.pos(m(0).span).endLine == 14)
      // markers and the edit policy
      assert(idx.headers.size == 1 && idx.headers(0).policy == EditPolicy.InvertedMarkers)
      val regs = idx.markerRegion(String("CONTENT MARKER t"))
      assert(regs.size == 1 && idx.nodes(regs(0).enclosing).name == String("protection_domain") &&
        idx.attributeValue(regs(0).enclosing, String("name")) == Some(String("t")))
      assert(regs(0).elements.size == 1 && idx.attributeValue(regs(0).elements(0), String("mr")) == Some(String("user")))
      // markup inside a comment is a comment's
      assert(idx.elements(String("domains")).isEmpty && idx.elements(String("protection_domain")).size == 2)
      assert(idx.childElements(sys.id, String("channel")).size == 1 && idx.textOf(one(idx, "memory_region").id) == String(""))
      assert(idx.elementAt(cp(msd, "vaddr=\"0x20")).get.name == String("map"))
      assert(idx.path(String("system/nothing")).isEmpty && idx.path(String("[bad")).isEmpty)
    }

    * - {
      // package.xml: a PI, text, ROS 2 positional markers (identical lines), a CRLF copy
      val src = "<?xml version=\"1.0\"?>\n<?xml-model href=\"http://download.ros.org/schema/package_format3.xsd\" schematypens=\"http://www.w3.org/2001/XMLSchema\"?>\n" +
        "<package format=\"3\">\n  <name>p</name>\n  <version>0.0.0</version>\n" +
        "  <!-- Additions within these tags will be preserved when re-running Codegen -->\n  <depend>rclcpp</depend>\n" +
        "  <!-- Additions within these tags will be preserved when re-running Codegen -->\n</package>\n"
      for (s <- Seq(src, src.replace("\n", "\r\n"))) {
        val (idx, r) = parse(s)
        noErrors(r)
        assert(tiles(idx) == "")
        val pis = idx.nodes.elements.filter(_.kind == XmlNodeKind.PI)
        assert(pis.size == 1 && pis(0).name == String("xml-model") && ops.StringOps(pis(0).value).startsWith("href="))
        assert(idx.nodes.elements.count(_.kind == XmlNodeKind.XmlDecl) == 1)
        assert(idx.textOf(one(idx, "name").id) == String("p") && idx.textOf(one(idx, "version").id) == String("0.0.0"))
        assert(idx.markers.size == 1 && idx.markers(0).form == MarkerForm.Positional && idx.markers(0).endSpanOpt.nonEmpty)
      }
    }

    * - {
      // references, CDATA, DOCTYPE, single quotes, logical values
      val src = "<!DOCTYPE a [ <!ENTITY e \"x\"> ]>\n<a v='1 &lt; 2 &amp;&#65;&#x42;' w=\"a\tb\nc\">t &gt; &e; <![CDATA[<raw & stuff>]]></a>"
      val (idx, r) = parse(src)
      noErrors(r)
      val a = one(idx, "a")
      assert(idx.attributeValue(a.id, String("v")) == Some(String("1 < 2 &AB")) && idx.attributeValue(a.id, String("w")) == Some(String("a b c")))
      assert(idx.textOf(a.id) == String("t > &e; <raw & stuff>"))
      assert(idx.nodes.elements.exists(_.kind == XmlNodeKind.Doctype))
      // without a DOCTYPE an undeclared entity is an error
      assert(parse("<a>&e;</a>")._2.hasError.value)
    }

    * - {
      // recovery: each case parses, reports, and keeps the rest
      def check(src: Predef.String, msg: Predef.String, f: XmlIndex => Boolean): Unit = {
        val (idx, r) = parse(src)
        assert(r.hasError.value, s"$src: no error")
        assert(r.errors.elements.exists(_.text.value.contains(msg)), (src, r.errors))
        assert(tiles(idx) == "", src)
        assert(f(idx), src)
      }
      // a mismatched end tag closes up to its element; the skipped one is uncertain
      check("<a><b><c></c></a><d/>", "'b' is not closed", idx => one(idx, "b").uncertain.value && !one(idx, "a").uncertain.value &&
        one(idx, "c").parent == one(idx, "b").id && one(idx, "d").parent == -1)
      // an end tag matching nothing is an Error node with a recovered region
      check("<a></x><b/></a>", "closes no open element", idx => idx.nodes.elements.exists(_.kind == XmlNodeKind.Error) &&
        idx.regions.elements.exists(_.kind == RegionKind.Recovered) && one(idx, "b").parent == one(idx, "a").id)
      // unclosed at the end of the input
      check("<a><b>", "not closed (at the end of the input)", idx => one(idx, "a").uncertain.value && one(idx, "b").uncertain.value)
      // a bare `<` and `&` in text
      check("<a>1 < 2</a>", "bare '<'", idx => idx.textOf(one(idx, "a").id) == String("1 < 2"))
      check("<a>R&D</a>", "bare '&'", idx => idx.textOf(one(idx, "a").id) == String("R&D"))
      // an unquoted value, a missing value, a duplicate
      check("<a x=1 y z='2' z='3'/>", "without quotes", idx => idx.attributeValue(one(idx, "a").id, String("x")) == Some(String("1")) &&
        idx.attribute(one(idx, "a").id, String("z")).size == 2)
      // a start tag missing its `>`
      check("<a <b/></a>", "Expected '>'", idx => one(idx, "a").uncertain.value && one(idx, "b").parent == one(idx, "a").id)
      // an unterminated comment runs to the end
      check("<a/><!-- x", "Unterminated comment", idx => idx.nodes.elements.last.kind == XmlNodeKind.Comment)
      // an unbound prefix, two roots, text outside the root
      check("<p:a/>", "not declared", _ => true)
      check("<a/><b/>", "second root", _ => true)
      check("<a/>x", "outside the root", _ => true)
    }

    * - {
      // Codex p6a: DOCTYPE subsets, logical values, declarations and PIs, names and characters, namespaces, markers
      def check(src: Predef.String, msg: Predef.String): Unit = {
        val (idx, r) = parse(src)
        assert(r.errors.elements.exists(_.text.value.contains(msg)), (src, r.errors))
        assert(tiles(idx) == "", src)
      }
      def ok(src: Predef.String): XmlIndex = {
        val (idx, r) = parse(src)
        noErrors(r)
        assert(tiles(idx) == "", src)
        idx
      }
      // a bracket or quote in a comment or PI of the internal subset does not count
      assert(ok("<!DOCTYPE r [<!-- [ ' --><?p ] \" ?>]><r/>").rootElement >= 0)
      // CDATA, comments, and PIs normalize line ends
      val v = ok("<r><![CDATA[a\r\nb\rc]]><!--x\r\ny--><?p d\r\ne?></r>")
      assert(v.nodes.elements.map(_.value.value).toSeq.containsSlice(Seq("a\nb\nc", "x\ny", "d\ne")))
      // a long character reference decodes; a huge one saturates and is reported
      assert(ok("<r>&#" + "0" * 40 + "65;</r>").textOf(0) == String("A"))
      assert(ok("<r a='&#" + "0" * 40 + "65;'/>").attributeValue(0, String("a")) == Some(String("A")))
      check("<r>&#99999999999999999999;</r>", "does not allow")
      // declarations and PI targets
      check("<?xml?><r/>", "needs a version")
      check("<?xml nonsense?><r/>", "Unexpected 'nonsense'")
      check("<?xml encoding='UTF-8'?><r/>", "must start with 'version'")
      check("<?xml version='1.0' standalone='yes' encoding='UTF-8'?><r/>", "out of order")
      check("<?xml version='2.0'?><r/>", "Invalid version")
      check("<?xml version='1.0' standalone='maybe'?><r/>", "Invalid standalone")
      check("<?XML?><r/>", "reserved")
      check("<r><?a:b?></r>", "with ':'")
      ok("<?xml version='1.1' encoding=\"ISO-8859-1\" standalone='no' ?><r><?xml-stylesheet href='a'?></r>")
      // names, literal characters, attribute references
      check("<\u00b7/>", "bare '<'")
      check("<r>a\u0000b</r>", "does not allow")
      check("<r a=\"&\"/>", "bare '&'")
      check("<r a=\"&#xZ;\"/>", "bare '&'")
      ok("<\u00e9l\u00b7x a\u0300='1'/>")
      // namespaces
      check("<r xmlns:xml=\"urn:wrong\"/>", "can only be bound")
      check("<r xmlns:p=\"\" p:x=\"1\"/>", "cannot be undeclared")
      check("<r xmlns:a=\"u\" xmlns:b=\"u\" a:x=\"1\" b:x=\"2\"/>", "namespace and local name repeat")
      check("<r xmlns:xmlns=\"u\"/>", "cannot be declared")
      check("<r xmlns:p=\"http://www.w3.org/XML/1998/namespace\"/>", "cannot be bound")
      check("<r xmlns=\"http://www.w3.org/2000/xmlns/\"/>", "default namespace")
      check("<a:b:c xmlns:a='u'/>", "not a qualified name")
      check("<r :x='1'/>", "not a qualified name")
      ok("<r xmlns:xml=\"http://www.w3.org/XML/1998/namespace\" xml:lang=\"en\" xmlns:a=\"u\" a:x=\"1\" x=\"2\"/>")
      // Codex p6b #4: the children of an element recovery closed are uncertain (they may be its parent's)
      val (oi, or) = parse("<r><a/><open><b/></r>")
      assert(or.hasError.value && one(oi, "b").uncertain.value && one(oi, "b").parent == one(oi, "open").id && !one(oi, "a").uncertain.value)
      // markers: the whole line, a leading BOM, nested positional markers
      assert(ok("<r>\n<!-- BEGIN X --><e/>\n<!-- END X -->\n</r>").markers.isEmpty)
      val bom = ok("\ufeff<!-- BEGIN X -->\n<r/>\n<!-- END X -->\n")
      assert(bom.markers.size == 1 && bom.markers(0).endSpanOpt.nonEmpty)
      val phrase = " - additions within these tags will be preserved when re-running Codegen "
      val pos = ok(Seq("A", "B", "B", "A").map(k => s"<!-- $k$phrase-->").mkString("<r>\n", "\n", "\n</r>\n"))
      assert(pos.markers.size == 2 && pos.markers.elements.forall(_.endSpanOpt.nonEmpty), pos.markers)
    }

    * - {
      // criterion 7: the spans of every node kind and of attributes, after a character outside the BMP (code points)
      val src = "<?xml version=\"1.0\"?>\n<!DOCTYPE r>\n<!-- \ud83d\ude00 a\n   comment -->\n" +
        "<r xmlns=\"urn:d\" xmlns:p=\"urn:p\" a='1'>\n  <p:e x = \"v\">t&amp;u</p:e><![CDATA[c]]><?pi data?>\n" +
        "  <x/> <!-- BEGIN after -->\n</r>\n"
      val (idx, r) = parse(src)
      noErrors(r)
      def nodeOf(k: XmlNodeKind.Type): XmlNode = idx.nodes.elements.find(_.kind == k).get
      assert(text(idx, nodeOf(XmlNodeKind.XmlDecl).span) == "<?xml version=\"1.0\"?>" && nodeOf(XmlNodeKind.XmlDecl).name == String("xml"))
      assert(text(idx, nodeOf(XmlNodeKind.Doctype).span) == "<!DOCTYPE r>")
      val c = nodeOf(XmlNodeKind.Comment)
      assert(text(idx, c.span) == "<!-- \ud83d\ude00 a\n   comment -->" && text(idx, c.contentSpanOpt.get) == " \ud83d\ude00 a\n   comment ")
      val root = one(idx, "r")
      assert(root.namespace == String("urn:d") && text(idx, root.nameSpan) == "r" && root.span.offset.toLong == cp(src, "<r "))
      assert(text(idx, root.startTagSpan) == "<r xmlns=\"urn:d\" xmlns:p=\"urn:p\" a='1'>" && text(idx, root.endTagSpanOpt.get) == "</r>")
      assert(text(idx, root.contentSpanOpt.get).startsWith("\n  <p:e") && text(idx, root.contentSpanOpt.get).endsWith("-->\n"))
      val a = idx.attribute(root.id, String("a"))(0)
      assert(text(idx, a.nameSpan) == "a" && text(idx, a.valueSpanOpt.get) == "1" && text(idx, a.rawSpanOpt.get) == "'1'" && a.namespace == String(""))
      val e = one(idx, "p:e")
      assert(e.namespace == String("urn:p") && text(idx, e.span) == "<p:e x = \"v\">t&amp;u</p:e>" && text(idx, e.contentSpanOpt.get) == "t&amp;u")
      val t = idx.nodes(idx.children(e.id)(0))
      assert(t.kind == XmlNodeKind.Text && text(idx, t.span) == "t&amp;u" && t.value == String("t&u"))
      val x = idx.attribute(e.id, String("x"))(0)
      assert(text(idx, x.nameSpan) == "x" && text(idx, x.valueSpanOpt.get) == "v" && x.namespace == String(""))
      val cd = nodeOf(XmlNodeKind.CData)
      assert(text(idx, cd.span) == "<![CDATA[c]]>" && text(idx, cd.contentSpanOpt.get) == "c" && cd.value == String("c"))
      val pi = nodeOf(XmlNodeKind.PI)
      assert(text(idx, pi.span) == "<?pi data?>" && text(idx, pi.nameSpan) == "pi" && pi.value == String("data"))
      // (a comment after an element on its line is no marker)
      assert(idx.markers.isEmpty)
      val p = idx.source.pos(e.span)
      assert(p.beginLine == 6 && p.beginColumn == 3)
    }

    * - {
      // the corpus's XML (by content: a `<` first), with the codegen output of the test suites: no error, lossless
      val roots = Seq(testRoot / "resources", testRoot / "results").filter(_.exists)
      val files = scala.collection.mutable.ArrayBuffer[java.io.File]()
      val seen = scala.collection.mutable.HashSet[Predef.String]()
      val skip = scala.collection.immutable.Set(".git", "target", "build", "install", "log", "out", "CMakeFiles", "slang-build", ".idea")
      def rec(d: java.io.File): Unit = if (seen.add(d.getCanonicalPath)) {
        val es = d.listFiles()
        if (es != null) for (e <- es.sortBy(_.getName)) {
          if (e.isDirectory) { if (!skip.contains(e.getName)) rec(e) }
          else if ((e.getName.endsWith(".xml") || e.getName.endsWith(".system")) && e.length() > 0) files += e
        }
      }
      roots.foreach(r => rec(new java.io.File(r.value.value)))
      var xml = 0
      var bad = Vector[Predef.String]()
      val t0 = System.nanoTime
      for (f <- files) {
        val s = new Predef.String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8")
        if (s.dropWhile(c => c == '﻿' || c.isWhitespace).startsWith("<")) {
          xml += 1
          val (idx, r) = parse(s)
          val t = tiles(idx)
          if (r.hasError.value || t.nonEmpty) bad = bad :+ s"${f.getPath}: ${t} ${r.errors.elements.take(2).mkString("; ")}"
        }
      }
      println(s"[xmlunit] corpus: ${files.size} files named .xml or .system, $xml XML, ${bad.size} with errors, ${(System.nanoTime - t0) / 1000000} ms")
      for (b <- bad.take(20)) println(s"[xmlunit]   $b")
      assert(xml > 1000 && bad.isEmpty)
    }
  }
}
