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
  *    tag ends (`legacy: another '<'`), or another start tag ending on the same line (`legacy: same-line tag`). Each
  *    such category is allowed only when the source confirms it: the robust begin is the `<` of the element's own name,
  *    and the old begin is another `<` on the line where the start tag ends;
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


  /** the differences between the old reader's `o` and the projection's `n` of `text`: (category, example) */
  def compare(text: Predef.String, o: system, n: system): Vector[(Predef.String, Predef.String)] = {
    val a = flatten(o)
    val b = flatten(n)
    if (a.map(_.what) != b.map(_.what)) {
      val k = a.indices.find(i => i >= b.size || a(i).what != b(i).what).getOrElse(a.size)
      return Vector(("content", s"element $k: '${a.lift(k).map(_.what).getOrElse("")}' vs '${b.lift(k).map(_.what).getOrElse("")}'"))
    }
    val lines = text.split("\n", -1)
    // (where the robust index has an element begin)
    val begins = b.map(e => (L(e.pos.beginLine), L(e.pos.beginColumn))).toSet
    val r = Vector.newBuilder[(Predef.String, Predef.String)]
    for ((x, y) <- a.zip(b)) {
      val (ob, oc, nb, nc) = (L(x.pos.beginLine), L(x.pos.beginColumn), L(y.pos.beginLine), L(y.pos.beginColumn))
      val name = x.what.split(' ')(0) match { case "domain_schedule" => "xi:include" case "end" if !x.what.startsWith("end of") => "end" case w => w }
      val nLine = if (nb >= 1 && nb <= lines.length) lines((nb - 1).toInt) else ""
      // (the robust begin must be the `<` of the element's own name)
      val ownTag = !x.what.startsWith("end of") && nc >= 1 && nLine.length >= nc && nLine.substring((nc - 1).toInt).startsWith(s"<$name")
      if (!x.what.startsWith("end of") && !ownTag) r += (("robust begin not at its tag", s"${x.what} at $nb:$nc"))
      if (ob != nb || oc != nc) {
        val oLine = if (ob >= 1 && ob <= lines.length) lines((ob - 1).toInt) else ""
        val otherLt = oc >= 1 && oLine.length >= oc && oLine.charAt((oc - 1).toInt) == '<' && !(ob == nb && oc == nc)
        val tagStart = begins.contains((ob, oc))
        if (otherLt && ob >= nb) r += ((if (tagStart) "legacy: same-line tag" else "legacy: another '<'", s"${x.what}: old $ob:$oc, robust $nb:$nc"))
        else r += (("begin", s"${x.what}: old $ob:$oc, robust $nb:$nc"))
      }
      // the end: same line, the robust column one less (DF1 (b)); offset and length set
      if (L(x.pos.endLine) != L(y.pos.endLine) || L(x.pos.endColumn) != L(y.pos.endColumn) + 1)
        r += (("end", s"${x.what}: old ${L(x.pos.endLine)}:${L(x.pos.endColumn)}, robust ${L(y.pos.endLine)}:${L(y.pos.endColumn)}"))
      if (L(y.pos.length) == 0) r += (("no offset and length", x.what))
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
          compare(text, o, n).map(_._1).toSet
        }
        assert(cats("plain", msd(pdBody)).isEmpty)
        assert(cats("crlf", msd(pdBody).replace("\n", "\r\n")).isEmpty)
        assert(cats("entities", msd(pdBody.replace("perms=\"rw\"", "perms=\"r&amp;w&#x21;\""))).isEmpty)
        assert(cats("comment-after", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /> <!-- <x> -->"))) ==
          scala.collection.immutable.Set("legacy: another '<'"))
        assert(cats("same-line", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /><irq irq=\"34\" id=\"3\" />"))) ==
          scala.collection.immutable.Set("legacy: same-line tag"))
        assert(cats("comment-before", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<!-- c --> <irq irq=\"33\" id=\"2\" />"))).isEmpty)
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
        assert(proj("channel", msd(pdBody.replace("    <end pd=\"pacer\" id=\"1\" />\n", "")), "two 'end' children").channels.isEmpty)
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
