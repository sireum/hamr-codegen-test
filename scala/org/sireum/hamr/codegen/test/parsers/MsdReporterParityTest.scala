package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.xml.XmlSyntax
import org.sireum.hamr.codegen.common.util.test.{ITestResource, TestJSON}
import org.sireum.hamr.codegen.microkit.plugins.reporting.MSDContainers._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{MSDParser, MsdLegacyProjection, Parsers_Ext}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{Level, Position, Reporter}
import org.sireum.test.TestSuite

/** Phase 6 step 8 (`RobustParsers-phase6-plan.md`, criterion 5 for the MSD adapter): on every Microkit system
  * description of the test resources, of `results/`, and of the expected-result bundles (written out with their
  * schedule files) that the old reader (`MSDParser`, SAX) reads, and on differential fixtures, `MsdLegacyProjection`
  * of the robust XML index gives what the old reader gives (M1, M3–M5: every element, attribute value, kind, and the
  * order), except for positions (M2, DF1 (b)):
  *  - the end: the robust end is the end tag's `>` itself (inclusive), the old one SAX's locator just after it, so the
  *    end line is the same and the robust end column one less;
  *  - the begin: equal (the `<` of the start tag), except where the old reader's line-based search for the last `<`
  *    before a `>` picks another `<`: a `<` in a comment, text, or attribute after the tag on the line where the start
  *    tag ends (`legacy: another '<'`), or another start tag ending on that line (`legacy: same-line tag`). The source
  *    confirms each case (Codex p6b #9): an independent scan of the text (not the XML parser) finds each element's
  *    `<`, start-tag end, and end; the robust position must be its own element's (each used once), with the offset,
  *    length, lines, and columns of that span; and the old begin must be exactly what its rule gives (the last `<`
  *    before the last `>` on the line where the start tag ends), any other old begin being a difference;
  *  - the robust positions also carry offset and length (the old ones 0).
  * Negative tests (an element dropped, renamed, or reordered, an attribute changed, a begin moved) are differences;
  * damaged inputs the old reader rejects are projected with warnings; the selector picks the reader. */
class MsdReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def legacy(f: Os.Path): scala.Option[system] = {
    System.setProperty("org.sireum.silenthalt", "true")
    try {
      val r = Reporter.create
      val s = MSDParser.parse(f, f.up, r)
      if (r.hasError.value || s.isEmpty.value) scala.None else scala.Some(s.get)
    } catch { case _: Throwable => scala.None }
    finally System.setProperty("org.sireum.silenthalt", "false")
  }

  def robust(f: Os.Path, text: Predef.String): (scala.Option[system], Reporter) = {
    val r = Reporter.create
    val idx = XmlSyntax.parse(SourceText.create(Some(f.up.relativize(f).value), String(text)), r)
    val s = MsdLegacyProjection.project(idx, f.up, r)
    (if (s.isEmpty.value) scala.None else scala.Some(s.get), r)
  }

  /** an element of the system, flattened: what it is (positions left out) and its position */
  case class El(what: Predef.String, pos: Position)

  def flatten(s: system): Vector[El] = {
    val b = Vector.newBuilder[El]
    def o(x: org.sireum.Option[String]): Predef.String = if (x.isEmpty.value) "-" else x.get.value
    def mapEl(m: map): El = El(s"map ${m.mr} ${m.vaddr} ${m.perms} ${o(m.setvar_vaddr)}", m.pos)
    def pd(p: protection_domain): Unit = {
      b += El(s"protection_domain ${p.name} ${p.kind} ${p.schedulingDomain} ${o(p.optId)} ${p.program_image}", p.pos)
      for (m <- p.maps.elements) b += mapEl(m)
      for (i <- p.irqs.elements) b += El(s"irq ${i.irq} ${i.id}", i.pos)
      for (v <- p.virtual_machines.elements) {
        b += El(s"virtual_machine ${v.name}", v.pos)
        b += El(s"vcpu ${v.vcpu.id}", v.vcpu.pos)
        for (m <- v.maps.elements) b += mapEl(m)
      }
      for (c <- p.protection_domains.elements) pd(c)
      b += El(s"end of protection_domain ${p.name}", p.pos)
    }
    b += El("system", s.pos)
    b += El(s"domain_schedule ${s.domain_schedule.href}", s.domain_schedule.pos)
    for (p <- s.protectionDomains.elements) pd(p)
    for (m <- s.memoryRegions.elements) b += El(s"memory_region ${m.name} ${m.size}", m.pos)
    for (c <- s.channels.elements) {
      b += El("channel", c.pos)
      b += El(s"end ${c.end1.pd} ${c.end1.id}", c.end1.pos)
      b += El(s"end ${c.end2.pd} ${c.end2.id}", c.end2.pos)
    }
    b.result()
  }

  def L(z: Z): Long = z.toLong


  /** A source element found by an independent scan of `text` (not the XML parser): its name, the code-point offsets of
    * its `<`, of its start tag's end (just after its `>`), and of its end (just after its end tag's `>`, or its
    * empty-element tag's). Comments, CDATA sections, PIs, and declarations are skipped; quotes are respected in tags. */
  case class Src(name: Predef.String, start: Int, tagEnd: Int, end: Int)

  def scan(cps: Array[Int]): Vector[Src] = {
    val n = cps.length
    def at(i: Int, s: Predef.String): Boolean = i + s.length <= n && s.indices.forall(k => cps(i + k) == s.charAt(k).toInt)
    def find(i: Int, s: Predef.String): Int = { var j = i; while (j < n && !at(j, s)) j += 1; math.min(j + s.length, n) }
    /** just after the `>` that closes the tag starting at `i`, quotes respected */
    def tagClose(i: Int): Int = {
      var j = i
      var q = 0
      while (j < n && !(q == 0 && cps(j) == '>')) {
        if (q == 0 && (cps(j) == '"' || cps(j) == '\'')) q = cps(j) else if (q != 0 && cps(j) == q) q = 0
        j += 1
      }
      math.min(j + 1, n)
    }
    val r = scala.collection.mutable.ArrayBuffer[Src]()
    val stack = scala.collection.mutable.Stack[Int]()
    var i = 0
    while (i < n) {
      if (at(i, "<!--")) i = find(i + 4, "-->")
      else if (at(i, "<![CDATA[")) i = find(i + 9, "]]>")
      else if (at(i, "<?")) i = find(i + 2, "?>")
      else if (at(i, "<!")) i = tagClose(i)
      else if (at(i, "</")) {
        val e = tagClose(i)
        if (stack.nonEmpty) { val k = stack.pop(); r(k) = r(k).copy(end = e) }
        i = e
      } else if (cps(i) == '<') {
        var j = i + 1
        while (j < n && !Character.isWhitespace(cps(j)) && cps(j) != '>' && cps(j) != '/') j += 1
        val e = tagClose(i)
        val empty = e >= 2 && cps(e - 2) == '/'
        r += Src(new Predef.String(cps, i + 1, j - i - 1), i, e, if (empty) e else -1)
        if (!empty) stack.push(r.size - 1)
        i = e
      } else i += 1
    }
    r.toVector
  }

  /** the differences between the old reader's `o` and the projection's `n` of `text`: (category, example) */
  def compare(text: Predef.String, o: system, n: system): Vector[(Predef.String, Predef.String)] = {
    val a = flatten(o)
    val b = flatten(n)
    if (a.map(_.what) != b.map(_.what)) {
      val k = a.indices.find(i => i >= b.size || a(i).what != b(i).what).getOrElse(a.size)
      return Vector(("content", s"element $k: '${a.lift(k).map(_.what).getOrElse("")}' vs '${b.lift(k).map(_.what).getOrElse("")}'"))
    }
    val cps = text.codePoints.toArray
    val lineStarts = (0 +: cps.indices.filter(k => cps(k) == '\n').map(_ + 1)).toArray
    def lineCol(off: Int): (Long, Long) = {
      val l = java.util.Arrays.binarySearch(lineStarts, off) match { case k if k >= 0 => k case k => -k - 2 }
      ((l + 1).toLong, (off - lineStarts(l) + 1).toLong)
    }
    val srcs = scan(cps)
    val byStart = srcs.map(x => x.start -> x).toMap
    val used = scala.collection.mutable.HashSet[Int]()
    val r = Vector.newBuilder[(Predef.String, Predef.String)]
    for ((x, y) <- a.zip(b) if !x.what.startsWith("end of")) {
      val name = x.what.split(' ')(0) match { case "domain_schedule" => "xi:include" case w => w }
      // the robust position: its own element's `<` through its end, with offset, length, lines, and columns that agree
      val off = L(y.pos.offset).toInt
      byStart.get(off) match {
        // (a channel's two children are its ends whatever their names, as the old reader reads them)
        case scala.Some(src) if (src.name == name || name == "end") && used.add(off) =>
          if (L(y.pos.length) != (src.end - src.start).toLong) r += (("robust span", s"${x.what}: length ${y.pos.length}, the source ${src.end - src.start}"))
          if (lineCol(src.start) != ((L(y.pos.beginLine), L(y.pos.beginColumn))) || lineCol(src.end - 1) != ((L(y.pos.endLine), L(y.pos.endColumn))))
            r += (("robust lines and columns", s"${x.what} at $off"))
          // the old begin: the last `<` before the last `>` on the line where the start tag ends (its line-based search)
          val gtLine = lineCol(src.tagEnd - 1)._1.toInt
          val lineEnd = if (gtLine < lineStarts.length) lineStarts(gtLine) - 1 else cps.length
          var gt = lineEnd - 1
          while (gt >= lineStarts(gtLine - 1) && cps(gt) != '>') gt -= 1
          var lt = gt
          while (lt >= 0 && cps(lt) != '<') lt -= 1
          val predicted = lineCol(lt)
          val old = (L(x.pos.beginLine), L(x.pos.beginColumn))
          if (old != predicted) r += (("begin", s"${x.what}: old $old, its rule gives $predicted, robust ${lineCol(src.start)}"))
          else if (lt != src.start) r += ((if (byStart.contains(lt)) "legacy: same-line tag" else "legacy: another '<'", s"${x.what}: old $old, robust ${lineCol(src.start)}"))
          // the end: the old one just after the `>` (SAX's locator), the robust one the `>` itself (DF1 (b))
          val (gl, gc) = lineCol(src.end - 1)
          if ((L(x.pos.endLine), L(x.pos.endColumn)) != ((gl, gc + 1)))
            r += (("end", s"${x.what}: old ${x.pos.endLine}:${x.pos.endColumn}, robust ${y.pos.endLine}:${y.pos.endColumn}"))
        case _ => r += (("robust position not its own element's", s"${x.what} at offset $off"))
      }
    }
    r.result()
  }

  val allowed: scala.collection.immutable.Set[Predef.String] = scala.collection.immutable.Set("legacy: same-line tag", "legacy: another '<'")

  /** the Microkit system descriptions: on disk, and the bundles' (each bundle's XML entries written under `tmp`) */
  def descriptions(tmp: Os.Path): Vector[(Predef.String, Os.Path)] = {
    val r = scala.collection.mutable.ArrayBuffer[(Predef.String, Os.Path)]()
    val seen = scala.collection.mutable.HashSet[Predef.String]()
    val skip = scala.collection.immutable.Set(".git", "target", "build", "install", "log", "out", "CMakeFiles", "slang-build", ".idea")
    def rec(d: java.io.File, corpus: Predef.String): Unit = if (seen.add(d.getCanonicalPath)) {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) { if (!skip.contains(e.getName)) rec(e, corpus) }
        else if (e.getName.endsWith(".system")) {
          val t = new Predef.String(java.nio.file.Files.readAllBytes(e.toPath), "UTF-8")
          if (t.contains("<system")) r += ((corpus, Os.path(e.getPath)))
        }
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value), "resources")
    rec(new java.io.File((testRoot / "results").value.value), "results")
    var n = 0
    def bundles(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) { if (!java.nio.file.Files.isSymbolicLink(e.toPath)) bundles(e) }
        else if (e.getName.endsWith(".json")) TestJSON.toTestResult(String(new Predef.String(java.nio.file.Files.readAllBytes(e.toPath), "UTF-8"))) match {
          case Either.Left(tr) =>
            val xs = tr.map.entries.elements.collect { case (p, i: ITestResource) if p.value.endsWith(".xml") || p.value.endsWith(".system") => (p.value, i.content.value) }
            if (xs.exists(x => x._1.endsWith(".system") && x._2.contains("<system"))) {
              n += 1
              val dir = tmp / s"bundle-$n"
              for ((p, c) <- xs) {
                val f = dir / p
                f.up.mkdirAll()
                f.writeOver(String(c))
                if (p.endsWith(".system") && c.contains("<system")) r += (("bundles", f))
              }
            }
          case _ =>
        }
      }
    }
    bundles(new java.io.File((testRoot / "resources" / "expected").value.value))
    r.toVector
  }

  val schedule: Predef.String = "<domain_schedule>\n  <domain name=\"d\" length=\"10\" />\n</domain_schedule>\n"

  /** a fixture's description in a fresh directory with a schedule file; its path */
  def fixture(tmp: Os.Path, name: Predef.String, text: Predef.String): Os.Path = {
    val d = tmp / "fixtures" / name
    d.mkdirAll()
    (d / "microkit.schedule.xml").writeOver(String(schedule))
    val f = d / "microkit.system"
    f.writeOver(String(text))
    f
  }

  def msd(body: Predef.String): Predef.String =
    s"""<?xml version="1.0" encoding="UTF-8"?>
       |<system xmlns:xi="http://www.w3.org/2001/XInclude">
       |  <xi:include href="microkit.schedule.xml" />
       |$body
       |</system>
       |""".stripMargin

  val pdBody: Predef.String =
    """  <protection_domain name="a_MON" domain="domain_1">
      |    <program_image path="a_MON.elf" />
      |    <protection_domain name="a" domain="domain_1" id="1">
      |      <program_image path="a.elf" />
      |      <map mr="mr_1" vaddr="0x10_000_000" perms="rw" setvar_vaddr="p_queue_1" />
      |      <map mr="mr_2"
      |           vaddr="0x10_002_000"
      |           perms='r'
      |      />
      |      <irq irq="33" id="2" />
      |      <setvar symbol="s" region_paddr="mr_1" />
      |    </protection_domain>
      |  </protection_domain>
      |  <protection_domain name="pacer" domain="domain_0" id="3">
      |    <program_image path="pacer.elf" />
      |    <virtual_machine name="vm">
      |      <vcpu id="0" />
      |      <map mr="guest" vaddr="0x0" perms="rwx" />
      |    </virtual_machine>
      |  </protection_domain>
      |  <memory_region name="mr_1" size="0x1_000" />
      |  <memory_region name="mr_2" size="0x2_000" />
      |  <channel>
      |    <end pd="a" id="0" />
      |    <end pd="pacer" id="1" />
      |  </channel>""".stripMargin

  val tests = Tests {

    * - {
      // the corpus: every description the old reader reads is projected equally but for the listed categories
      val tmp = Os.tempDir()
      try {
        val ds = descriptions(tmp)
        var cats = scala.collection.immutable.Map[Predef.String, (Int, Predef.String)]()
        def add(c: Predef.String, e: Predef.String): Unit = cats = cats + (c -> ((cats.get(c).map(_._1).getOrElse(0) + 1, cats.get(c).map(_._2).getOrElse(e))))
        var read = scala.collection.immutable.Map[Predef.String, Int]()
        var oldFails = Vector[Predef.String]()
        var robustOnOldFails = 0
        var elements = 0
        for ((corpus, f) <- ds) {
          val text = f.read.value
          legacy(f) match {
            case scala.Some(o) =>
              read = read + (corpus -> (read.getOrElse(corpus, 0) + 1))
              val (nOpt, rr) = robust(f, text)
              assert(rr.messages.elements.forall(_.level != Level.Error), (f, rr.messages))
              nOpt match {
                case scala.Some(n) =>
                  elements += flatten(o).size
                  for ((c, e) <- compare(text, o, n)) add(c, s"${f.name}: $e")
                case _ => add("projection gives none", f.value.value)
              }
            case _ =>
              oldFails :+= s"$corpus ${f.value}"
              // (the robust reader on what the old one rejects: no exception; a system with warnings, or a warning and none)
              val (nOpt, rr) = robust(f, text)
              if (nOpt.isEmpty && !rr.messages.elements.exists(_.level == Level.Warning)) add("robust gives none silently", f.value.value)
              else robustOnOldFails += 1
          }
        }
        println(s"[msdparity] ${ds.size} descriptions (${ds.groupBy(_._1).map(p => s"${p._1} ${p._2.size}").mkString(", ")}); the old reader reads ${read.map(p => s"${p._1} ${p._2}").mkString(", ")}; $elements elements")
        println(s"[msdparity] the old reader fails on ${oldFails.size}; the robust reader reads or warns on $robustOnOldFails of them")
        for (f <- oldFails.take(20)) println(s"[msdparity]   the old reader fails: $f")
        for ((c, (k, e)) <- cats.toSeq.sortBy(_._1)) println(s"[msdparity]   $c: $k (e.g. $e)")
        assert(read.values.sum >= 60 && robustOnOldFails == oldFails.size && cats.keySet.subsetOf(allowed), cats)
      } finally tmp.removeAll()
    }

    * - {
      // differential fixtures: each gives exactly its categories
      val tmp = Os.tempDir()
      try {
        def cats(name: Predef.String, text: Predef.String): scala.collection.immutable.Set[Predef.String] = {
          val f = fixture(tmp, name, text)
          val o = legacy(f).getOrElse(sys.error(s"$name: the old reader fails"))
          val n = robust(f, text)._1.getOrElse(sys.error(s"$name: no projection"))
          val d = compare(text, o, n)
          // (the comparison's details, when a fixture gives a category it should not)
          for ((c, e) <- d if !allowed.contains(c)) println(s"[msdparity] fixture $name: $c: $e")
          d.map(_._1).toSet
        }
        assert(cats("plain", msd(pdBody)).isEmpty)
        assert(cats("crlf", msd(pdBody).replace("\n", "\r\n")).isEmpty)
        assert(cats("entities", msd(pdBody.replace("perms=\"rw\"", "perms=\"r&amp;w&#x21;\""))).isEmpty)
        assert(cats("comment-after", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /> <!-- <x> -->"))) ==
          scala.collection.immutable.Set("legacy: another '<'"))
        assert(cats("same-line", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /><irq irq=\"34\" id=\"3\" />"))) ==
          scala.collection.immutable.Set("legacy: same-line tag"))
        assert(cats("comment-before", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<!-- c --> <irq irq=\"33\" id=\"2\" />"))).isEmpty)
        // two channel children not named `end` are read by both (Codex p6b #7), the robust reader warning
        val chText = msd(pdBody.replace("<end pd=\"a\" id=\"0\" />", "<a pd=\"a\" id=\"0\" />"))
        assert(cats("channel-names", chText).isEmpty)
        assert(robust(fixture(tmp, "channel-names-2", chText), chText)._2.messages.elements.exists(_.text.value.contains("not 'end'")))
        // a DTD-defined entity (Codex p6b #6): SAX expands it, the robust reader (no DTD processing, a later layer) keeps
        // it as written and warns; the one documented difference in content
        val dtd = msd(pdBody.replace("name=\"mr_2\"", "name=\"&n;\"")).replace("<system ", "<!DOCTYPE system [<!ENTITY n \"mr_2\">]>\n<system ")
        val df = fixture(tmp, "dtd-entity", dtd)
        val (dn, dr) = robust(df, dtd)
        assert(flatten(legacy(df).get).exists(_.what == "memory_region mr_2 0x2_000") && flatten(dn.get).exists(_.what == "memory_region &n; 0x2_000"))
        assert(dr.messages.elements.exists(_.text.value.contains("not expanded (no DTD processing)")))
        // negative tests: each tampered projection differs
        val f = fixture(tmp, "negative", msd(pdBody))
        val o = legacy(f).get
        val n = robust(f, msd(pdBody))._1.get
        val pd0 = n.protectionDomains(0)
        val child = pd0.protection_domains(0)
        val tampered = Seq(
          n(memoryRegions = ISZ(n.memoryRegions(1))),
          n(protectionDomains = ISZ(n.protectionDomains(1), pd0)),
          n(protectionDomains = n.protectionDomains(0 ~> pd0(protection_domains = ISZ(child(maps = ISZ(child.maps(0))))))),
          n(protectionDomains = n.protectionDomains(0 ~> pd0(protection_domains = ISZ(child(maps = child.maps(0 ~> child.maps(0)(perms = String("r"))))))) ),
          n(protectionDomains = n.protectionDomains(0 ~> pd0(name = String("b_MON")))),
          n(channels = ISZ()),
          n(memoryRegions = n.memoryRegions(0 ~> n.memoryRegions(0)(pos = n.memoryRegions(1).pos))))
        for ((t, k) <- tampered.zipWithIndex) assert(compare(msd(pdBody), o, t).nonEmpty, k)
      } finally tmp.removeAll()
    }

    * - {
      // damage the old reader rejects: the projection warns and goes on (no exception); a syntax error is recovered
      val tmp = Os.tempDir()
      try {
        def proj(name: Predef.String, text: Predef.String, msg: Predef.String): system = {
          val f = fixture(tmp, name, text)
          assert(legacy(f).isEmpty, s"$name: the old reader reads it")
          val (n, r) = robust(f, text)
          assert(r.messages.elements.exists(m => m.text.value.contains(msg)), (name, r.messages))
          n.getOrElse(sys.error(s"$name: no projection"))
        }
        assert(proj("unknown", msd(pdBody + "\n  <extra/>"), "Unexpected element 'extra'").memoryRegions.size == 2)
        assert(proj("missing-attr", msd(pdBody.replace(" size=\"0x2_000\"", "")), "no one attribute 'size'").memoryRegions(1).size == String(""))
        assert(proj("channel", msd(pdBody.replace("    <end pd=\"pacer\" id=\"1\" />\n", "")), "two children").channels.isEmpty)
        assert(proj("no-image", msd(pdBody.replace("<program_image path=\"pacer.elf\" />", "")), "no program_image").protectionDomains(1).program_image == String(""))
        assert(proj("no-vcpu", msd(pdBody.replace("<vcpu id=\"0\" />", "")), "without a vcpu").protectionDomains(1).virtual_machines.size == 1)
        assert(proj("no-schedule", msd(pdBody).replace("<xi:include href=\"microkit.schedule.xml\" />", ""), "no static schedule").protectionDomains.size == 2)
        val broken = proj("unclosed", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\">")), "not closed")
        assert(broken.protectionDomains(0).protection_domains(0).maps.size == 2 && broken.memoryRegions.size == 2)
        // a root other than `system`: a warning and none
        val f = fixture(tmp, "root", "<other/>")
        val (n, r) = robust(f, "<other/>")
        assert(n.isEmpty && r.messages.elements.exists(_.text.value.contains("Expected the root element 'system'")))
      } finally tmp.removeAll()
    }

    * - {
      // the selector: legacy by default, robust on request (with its note), an unknown value warns and uses legacy
      val tmp = Os.tempDir()
      try {
        val f = fixture(tmp, "selector", msd(pdBody))
        def run(v: scala.Option[Predef.String]): (org.sireum.Option[system], Reporter) = {
          v match {
            case scala.Some(x) => System.setProperty(Parsers_Ext.msdParserProperty, x)
            case _ => System.clearProperty(Parsers_Ext.msdParserProperty)
          }
          val r = Reporter.create
          try (Parsers_Ext.parseMSD(f, f.up, r), r) finally System.clearProperty(Parsers_Ext.msdParserProperty)
        }
        val (l, lr) = run(scala.None)
        val (b, br) = run(scala.Some("robust"))
        val (u, ur) = run(scala.Some("bogus"))
        assert(l.nonEmpty.value && b.nonEmpty.value && u.nonEmpty.value)
        assert(!lr.messages.elements.exists(_.text.value.contains("robust parser")))
        assert(br.messages.elements.exists(_.text.value.contains("read with the robust parser")))
        assert(ur.messages.elements.exists(_.text.value.contains("Unknown MSD parser 'bogus'")))
        assert(flatten(l.get).map(_.what) == flatten(b.get).map(_.what) && L(b.get.pos.length) > 0 && L(l.get.pos.length) == 0)
      } finally tmp.removeAll()
    }
  }
}
