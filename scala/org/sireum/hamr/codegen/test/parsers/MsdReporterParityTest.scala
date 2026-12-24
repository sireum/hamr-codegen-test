package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.xml.XmlSyntax
import org.sireum.hamr.codegen.microkit.plugins.reporting.MSDContainers._
import org.sireum.hamr.codegen.microkit.plugins.reporting.{MsdLegacyProjection, Parsers_Ext}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.{Level, Position, Reporter}
import org.sireum.test.TestSuite

/** Criterion 5 for the MSD adapter, after the Phase 9 switch-over (`RobustParsers-phase9-msd-plan.md`): the old reader
  * (`MSDParser`, SAX) is deleted, and its results on the parity corpus and the fixtures are frozen as the baseline
  * (`resources/msd-baseline`, DS1; its `approved.md` gives the provenance and the approved differences). Parity is
  * regression against it: every baseline input, projected by `MsdLegacyProjection` over the robust XML index, gives
  * what the old reader gave (M1, M3–M5: every element, attribute value, kind, and the order), except for positions (M2,
  * DF1 (b)):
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
  * Each input must give exactly its approved categories. Tampered projections (an element dropped, renamed, or
  * reordered, an attribute changed, a begin moved) fail the replay; damaged inputs the old reader rejected are projected
  * with warnings; `parseMSD` is the robust reader, with no selector and no note. The generator that wrote the baseline
  * (with the old reader) is kept in the review archive, `phase9-msd/MsdReporterParityTest-with-generator.scala`. */
class MsdReporterParityTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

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

  /** an element of the old reader's system as the baseline keeps it: what it is, and its begin and end lines and
    * columns (the old reader's offsets and lengths are 0) */
  case class OldEl(what: Predef.String, beginLine: Long, beginColumn: Long, endLine: Long, endColumn: Long)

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

  /** the differences between the old reader's elements `a` of `text`, as the frozen baseline keeps them, and the
    * projection's `n`: (category, example) */
  def compareEls(text: Predef.String, a: Vector[OldEl], n: system): Vector[(Predef.String, Predef.String)] = {
    val b = flatten(n)
    // (Codex p9a #2: another element count, kind, or order is `structure`, never approved; then each element on its own:
    // a value differing only where the robust value keeps a DTD-defined entity reference as written is `content`, the
    // one approved content difference, any other `content mismatch`; positions are checked on every element)
    def kind(w: Predef.String): Predef.String = w.split(' ')(0)
    if (a.size != b.size || a.zip(b).exists(p => kind(p._1.what) != kind(p._2.what))) {
      val k = a.indices.find(i => i >= b.size || kind(a(i).what) != kind(b(i).what)).getOrElse(a.size)
      return Vector(("structure", s"element $k: '${a.lift(k).map(_.what).getOrElse("")}' vs '${b.lift(k).map(_.what).getOrElse("")}'"))
    }
    val contents = for ((x, y) <- a.zip(b) if x.what != y.what)
      yield (if (entityKept(x.what, y.what)) "content" else "content mismatch", s"'${x.what}' vs '${y.what}'")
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
    r ++= contents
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
          val old = (x.beginLine, x.beginColumn)
          if (old != predicted) r += (("begin", s"${x.what}: old $old, its rule gives $predicted, robust ${lineCol(src.start)}"))
          else if (lt != src.start) r += ((if (byStart.contains(lt)) "legacy: same-line tag" else "legacy: another '<'", s"${x.what}: old $old, robust ${lineCol(src.start)}"))
          // the end: the old one just after the `>` (SAX's locator), the robust one the `>` itself (DF1 (b))
          val (gl, gc) = lineCol(src.end - 1)
          if ((x.endLine, x.endColumn) != ((gl, gc + 1)))
            r += (("end", s"${x.what}: old ${x.endLine}:${x.endColumn}, robust ${y.pos.endLine}:${y.pos.endColumn}"))
        case _ => r += (("robust position not its own element's", s"${x.what} at offset $off"))
      }
    }
    r.result()
  }

  /** whether the robust element `now` differs from the old `old` only where it keeps an entity reference (one SAX
    * expanded from a DTD; the five predefined ones are decoded by both) as written: `now` has at least one `&name;`,
    * and `old` is `now` with each of them replaced by some non-empty text */
  def entityKept(old: Predef.String, now: Predef.String): Boolean = {
    val sb = new java.lang.StringBuilder("(?s)")
    var last = 0
    var refs = 0
    for (m <- "&[A-Za-z_:][A-Za-z0-9_:.-]*;".r.findAllMatchIn(now)) {
      sb.append(java.util.regex.Pattern.quote(now.substring(last, m.start))).append(".+?")
      last = m.end
      refs += 1
    }
    sb.append(java.util.regex.Pattern.quote(now.substring(last)))
    refs > 0 && java.util.regex.Pattern.compile(sb.toString).matcher(old).matches()
  }

  val allowed: scala.collection.immutable.Set[Predef.String] = scala.collection.immutable.Set("legacy: same-line tag", "legacy: another '<'")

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

  /** the differential fixtures (each read by the old reader, in the baseline), by name */
  def diffFixtures: Vector[(Predef.String, Predef.String)] = Vector(
    "plain" -> msd(pdBody),
    "crlf" -> msd(pdBody).replace("\n", "\r\n"),
    "entities" -> msd(pdBody.replace("perms=\"rw\"", "perms=\"r&amp;w&#x21;\"")),
    "comment-after" -> msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /> <!-- <x> -->")),
    "same-line" -> msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\" /><irq irq=\"34\" id=\"3\" />")),
    "comment-before" -> msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<!-- c --> <irq irq=\"33\" id=\"2\" />")),
    // (two channel children not named `end`, Codex p6b #7)
    "channel-names" -> msd(pdBody.replace("<end pd=\"a\" id=\"0\" />", "<a pd=\"a\" id=\"0\" />")),
    // (a DTD-defined entity, Codex p6b #6: SAX expands it, the robust reader keeps it as written and warns)
    "dtd-entity" -> msd(pdBody.replace("name=\"mr_2\"", "name=\"&n;\"")).replace("<system ", "<!DOCTYPE system [<!ENTITY n \"mr_2\">]>\n<system "))

  /** the damage fixtures the old reader rejected (in the baseline), by name, with the warning the projection gives */
  def damageFixtures: Vector[(Predef.String, Predef.String, Predef.String)] = Vector(
    ("unknown", msd(pdBody + "\n  <extra/>"), "Unexpected element 'extra'"),
    ("missing-attr", msd(pdBody.replace(" size=\"0x2_000\"", "")), "no one attribute 'size'"),
    ("channel", msd(pdBody.replace("    <end pd=\"pacer\" id=\"1\" />\n", "")), "two children"),
    ("no-image", msd(pdBody.replace("<program_image path=\"pacer.elf\" />", "")), "no program_image"),
    ("no-vcpu", msd(pdBody.replace("<vcpu id=\"0\" />", "")), "without a vcpu"),
    ("no-schedule", msd(pdBody).replace("<xi:include href=\"microkit.schedule.xml\" />", ""), "no static schedule"),
    ("unclosed", msd(pdBody.replace("<irq irq=\"33\" id=\"2\" />", "<irq irq=\"33\" id=\"2\">")), "not closed"),
    ("root", "<other/>", "Expected the root element 'system'"))

  def fx(name: Predef.String): Predef.String = diffFixtures.find(_._1 == name).get._2

  def dx(name: Predef.String): (Predef.String, Predef.String) = damageFixtures.find(_._1 == name).map(x => (x._2, x._3)).get

  // ---------------------------------------------------------------------- Phase 9: the frozen baseline (§8 step 8)

  /** the frozen baseline of the old reader (`RobustParsers-phase9-msd-plan.md`, DS1): `manifest.tsv`,
    * `inputs/<id>.system.txt` and `inputs/<id>.schedule.txt`, `old-values.txt`, `approved.md` */
  val baselineDir: Os.Path = testRoot / "resources" / "msd-baseline"

  def sha256(s: Predef.String): Predef.String =
    java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")).map(b => f"$b%02x").mkString

  /** the `href` of a description's `xi:include`, if it has one (where its schedule file is, beside it) */
  def hrefOf(text: Predef.String): scala.Option[Predef.String] =
    """<xi:include\s[^>]*href\s*=\s*["']([^"']*)["']""".r.findFirstMatchIn(text).map(_.group(1))

  /** a field of the baseline's line formats, unescaped (`\t`, `\n`, `\r`, `\\`) */
  def unesc(s: Predef.String): Predef.String = {
    val b = new java.lang.StringBuilder
    var i = 0
    while (i < s.length) {
      if (s.charAt(i) == '\\' && i + 1 < s.length) {
        b.append(s.charAt(i + 1) match { case 't' => '\t' case 'n' => '\n' case 'r' => '\r' case c => c })
        i += 2
      } else { b.append(s.charAt(i)); i += 1 }
    }
    b.toString
  }

  /** one input of the baseline: its id, file name, text, schedule (`href` and text, when its file exists), and labels */
  case class BInput(id: Predef.String, file: Predef.String, text: Predef.String, href: scala.Option[Predef.String],
                    schedule: scala.Option[Predef.String], labels: Vector[Predef.String])

  def idOf(text: Predef.String, schedule: scala.Option[Predef.String]): Predef.String =
    s"${sha256(text).take(16)}-${schedule.map(sha256(_).take(8)).getOrElse("none")}"

  /** writes `b`'s input into `dir` (the description, and its schedule at its `href`); the description's path */
  def place(b: BInput, dir: Os.Path): Os.Path = {
    dir.mkdirAll()
    for (h <- b.href; t <- b.schedule) { val sf = dir / h; sf.up.mkdirAll(); sf.writeOver(String(t)) }
    val f = dir / b.file
    f.writeOver(String(b.text))
    f
  }

  /** the baseline's old values: by id, the file, whether the old reader read it, its elements, the approved
    * categories with their counts, and its error */
  case class BOld(file: Predef.String, read: Boolean, els: Vector[OldEl], approved: scala.collection.immutable.Map[Predef.String, Int], error: Predef.String)

  def readOld(f: Os.Path): scala.collection.immutable.Map[Predef.String, BOld] = {
    val r = scala.collection.mutable.LinkedHashMap[Predef.String, BOld]()
    var cur = ""
    for (line <- f.read.value.split("\n") if line.nonEmpty) {
      // (a `#` line: `# <id>`, the file name, and the outcome)
      val a = if (line.startsWith("# ")) "#" +: line.drop(2).split("\t", -1) else line.split("\t", -1)
      a(0) match {
        case "#" => cur = a(1); r(cur) = BOld(unesc(a(2)), a(3) == "read", Vector(), scala.collection.immutable.Map(), "")
        case "E" => r(cur) = r(cur).copy(els = r(cur).els :+ OldEl(unesc(a(5)), a(1).toLong, a(2).toLong, a(3).toLong, a(4).toLong))
        case "A" => r(cur) = r(cur).copy(approved = r(cur).approved + (unesc(a(1)) -> a(2).toInt))
        case "X" => r(cur) = r(cur).copy(error = unesc(a(1)))
      }
    }
    r.toMap
  }

  /** the baseline's frozen counts (`approved.md`): its inputs, those the old reader read, and their elements; a baseline
    * that lost an input, or a record, no longer has them (Codex p9a #1) */
  val frozenInputs: Int = 55
  val frozenRead: Int = 42
  val frozenElements: Int = 2078

  /** Replays the baseline in `dir` (each input placed under `tmp`): the failures, and the counts of inputs, of those the
    * old reader read, and of their elements. The manifest and the old values must both be there, with unique ids, the
    * same ids, file names, and outcomes, and the frozen counts; every input must match its hashes and give exactly its
    * approved categories (or, rejected by the old reader, be read or warned on); the seven tamperings of the plain and
    * the DTD-entity fixtures must each fail. */
  def replay(dir: Os.Path, tmp: Os.Path): (Vector[Predef.String], Int, Int, Int) = {
    if (!(dir / "manifest.tsv").exists || !(dir / "old-values.txt").exists)
      return (Vector(s"the baseline at $dir lacks its manifest or its old values"), 0, 0, 0)
    val olds = readOld(dir / "old-values.txt")
    val rows = (dir / "manifest.tsv").read.value.split("\n").drop(1).filter(_.nonEmpty).map(_.split("\t", -1)).toVector
    var fails = Vector[Predef.String]()
    val ids = rows.map(_(0))
    if (ids.distinct.size != ids.size) fails :+= "the manifest repeats an id"
    if (ids.toSet != olds.keySet) fails :+= s"the manifest and the old values differ in ids: ${(ids.toSet -- olds.keySet) ++ (olds.keySet -- ids.toSet)}"
    var read = 0
    var elements = 0
    for (a <- rows if olds.contains(a(0))) {
      val (id, sysSha, file, href, schedSha, outcome) = (a(0), a(1), unesc(a(2)), a(3), a(4), a(5))
      val old = olds(id)
      if (old.file != file || (if (old.read) "read" else "rejected") != outcome) fails :+= s"$id: the manifest and the old values differ"
      val text = (dir / "inputs" / s"$id.system.txt").read.value
      val sched = if (schedSha == "-") scala.None else scala.Some((dir / "inputs" / s"$id.schedule.txt").read.value)
      if (sha256(text) != sysSha || sched.map(sha256).getOrElse("-") != schedSha) fails :+= s"$id: an input differs from its hash"
      val f = place(BInput(id, file, text, if (href == "-") scala.None else scala.Some(unesc(href)), sched, Vector()), tmp / id)
      val (nOpt, rr) = robust(f, text)
      // (a syntax error only in damage the old reader rejected: `parseMSD` passes those on as warnings)
      if (old.read && rr.messages.elements.exists(_.level == Level.Error)) fails :+= s"$id: an error"
      if (old.read) {
        read += 1
        elements += old.els.size
        nOpt match {
          case scala.Some(n) =>
            val cats = compareEls(text, old.els, n).groupBy(_._1).map(p => (p._1, p._2.size))
            if (cats != old.approved) fails :+= s"$id: categories $cats, approved ${old.approved}"
          case _ => fails :+= s"$id: no projection"
        }
      } else if (nOpt.isEmpty && !rr.messages.elements.exists(_.level == Level.Warning)) fails :+= s"$id: none, silently"
    }
    if (rows.size != frozenInputs || read != frozenRead || elements != frozenElements)
      fails :+= s"${rows.size} inputs, $read read, $elements elements; frozen: $frozenInputs, $frozenRead, $frozenElements"
    // (the replay detects tampering: the plain and the DTD-entity fixtures' projections, tampered, against their frozen
    // values; for the DTD-entity fixture, against its approved categories, Codex p9a #2)
    for (name <- Seq("plain", "dtd-entity")) {
      val text = fx(name)
      val id = idOf(text, scala.Some(schedule))
      olds.get(id) match {
        case scala.Some(old) =>
          val pf = place(BInput(id, "microkit.system", text, hrefOf(text), scala.Some(schedule), Vector()), tmp / s"negative-$name")
          val n = robust(pf, text)._1.get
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
          for ((t, k) <- tampered.zipWithIndex
               if compareEls(text, old.els, t).groupBy(_._1).map(p => (p._1, p._2.size)) == old.approved)
            fails :+= s"$name: tampering $k not detected"
        case _ => fails :+= s"$name: not in the baseline"
      }
    }
    (fails, rows.size, read, elements)
  }

  val tests = Tests {

    * - {
      // the replay (Phase 9): the projection of every baseline input gives exactly its approved categories against the
      // old reader's frozen values; on those the old reader rejected, it reads or warns; tampered projections differ;
      // a baseline missing its manifest, a row, or an input's record fails (Codex p9a #1)
      val tmp = Os.tempDir()
      try {
        val (fails, rows, read, elements) = replay(baselineDir, tmp / "replay")
        println(s"[msdreplay] $rows inputs; the old reader read $read ($elements elements); ${fails.size} failures")
        for (x <- fails.take(20)) println(s"[msdreplay]   $x")
        assert(fails.isEmpty)
        // (the replay itself rejects a damaged baseline)
        def broken(name: Predef.String, damage: Os.Path => Unit): Unit = {
          val d = tmp / name
          baselineDir.copyOverTo(d)
          damage(d)
          assert(replay(d, tmp / s"$name-replay")._1.nonEmpty, s"a baseline with $name replays")
        }
        val firstRead = (baselineDir / "manifest.tsv").read.value.split("\n").find(_.split("\t", -1).lift(5).contains("read")).get
        val firstId = firstRead.split("\t")(0)
        def dropRow(d: Os.Path): Unit =
          (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.split("\n").filter(_ != firstRead).mkString("", "\n", "\n")))
        def dropOld(d: Os.Path): Unit = {
          val ls = (d / "old-values.txt").read.value.split("\n").toVector
          val k = ls.indexWhere(_.startsWith(s"# $firstId\t"))
          val e = ls.indexWhere(_.startsWith("# "), k + 1)
          (d / "old-values.txt").writeOver(String((ls.take(k) ++ (if (e < 0) Vector() else ls.drop(e))).mkString("", "\n", "\n")))
        }
        broken("no manifest", d => (d / "manifest.tsv").remove())
        broken("no old values", d => (d / "old-values.txt").remove())
        broken("a row dropped", dropRow)
        broken("a record dropped", dropOld)
        broken("a row and its record dropped", d => { dropRow(d); dropOld(d) })
        broken("an outcome changed", d => (d / "manifest.tsv").writeOver(String((d / "manifest.tsv").read.value.replace(firstRead, firstRead.replace("\tread\t", "\trejected\t")))))
      } finally tmp.removeAll()
    }

    * - {
      // differential fixtures: each gives exactly its categories against the old reader's frozen values
      val tmp = Os.tempDir()
      try {
        val olds = readOld(baselineDir / "old-values.txt")
        def cats(name: Predef.String): scala.collection.immutable.Set[Predef.String] = {
          val text = fx(name)
          val f = fixture(tmp, name, text)
          val n = robust(f, text)._1.getOrElse(sys.error(s"$name: no projection"))
          val d = compareEls(text, olds(idOf(text, scala.Some(schedule))).els, n)
          // (the comparison's details, when a fixture gives a category it should not)
          for ((c, e) <- d if !allowed.contains(c)) println(s"[msdparity] fixture $name: $c: $e")
          d.map(_._1).toSet
        }
        assert(cats("plain").isEmpty)
        assert(cats("crlf").isEmpty)
        assert(cats("entities").isEmpty)
        assert(cats("comment-after") == scala.collection.immutable.Set("legacy: another '<'"))
        assert(cats("same-line") == scala.collection.immutable.Set("legacy: same-line tag"))
        assert(cats("comment-before").isEmpty)
        // two channel children not named `end` were read by both (Codex p6b #7), the robust reader warning
        assert(cats("channel-names").isEmpty)
        val chText = fx("channel-names")
        assert(robust(fixture(tmp, "channel-names-2", chText), chText)._2.messages.elements.exists(_.text.value.contains("not 'end'")))
        // a DTD-defined entity (Codex p6b #6): SAX expanded it, the robust reader (no DTD processing, a later layer)
        // keeps it as written and warns; the one documented difference in content
        val dtd = fx("dtd-entity")
        val (dn, dr) = robust(fixture(tmp, "dtd-entity", dtd), dtd)
        assert(olds(idOf(dtd, scala.Some(schedule))).els.exists(_.what == "memory_region mr_2 0x2_000") &&
          flatten(dn.get).exists(_.what == "memory_region &n; 0x2_000"))
        assert(dr.messages.elements.exists(_.text.value.contains("not expanded (no DTD processing)")))
        assert(cats("dtd-entity") == scala.collection.immutable.Set("content"))
      } finally tmp.removeAll()
    }

    * - {
      // damage the old reader rejected (in the baseline): the projection warns and goes on (no exception); a syntax error
      // is recovered
      val tmp = Os.tempDir()
      try {
        def proj(name: Predef.String, text: Predef.String, msg: Predef.String): system = {
          val f = fixture(tmp, name, text)
          val (n, r) = robust(f, text)
          assert(r.messages.elements.exists(m => m.text.value.contains(msg)), (name, r.messages))
          n.getOrElse(sys.error(s"$name: no projection"))
        }
        def projD(name: Predef.String): system = proj(name, dx(name)._1, dx(name)._2)
        assert(projD("unknown").memoryRegions.size == 2)
        assert(projD("missing-attr").memoryRegions(1).size == String(""))
        assert(projD("channel").channels.isEmpty)
        assert(projD("no-image").protectionDomains(1).program_image == String(""))
        assert(projD("no-vcpu").protectionDomains(1).virtual_machines.size == 1)
        assert(projD("no-schedule").protectionDomains.size == 2)
        val broken = projD("unclosed")
        assert(broken.protectionDomains(0).protection_domains(0).maps.size == 2 && broken.memoryRegions.size == 2)
        // a root other than `system`: a warning and none
        val f = fixture(tmp, "root", dx("root")._1)
        val (n, r) = robust(f, dx("root")._1)
        assert(n.isEmpty && r.messages.elements.exists(_.text.value.contains(dx("root")._2)))
      } finally tmp.removeAll()
    }

    * - {
      // `parseMSD` (Phase 9, DS2, DS3): the robust reader, with no note; a leftover selector setting is ignored
      val tmp = Os.tempDir()
      try {
        val f = fixture(tmp, "parse", fx("plain"))
        def run(v: scala.Option[Predef.String]): (org.sireum.Option[system], Reporter) = {
          for (x <- v) System.setProperty("org.sireum.hamr.codegen.parsers.msd", x)
          val r = Reporter.create
          try (Parsers_Ext.parseMSD(f, f.up, r), r) finally System.clearProperty("org.sireum.hamr.codegen.parsers.msd")
        }
        val (d, dr) = run(scala.None)
        val (l, lr) = run(scala.Some("legacy"))
        assert(d.nonEmpty.value && l.nonEmpty.value && L(d.get.pos.length) > 0 && L(l.get.pos.length) > 0)
        assert(flatten(d.get).map(_.what) == flatten(l.get).map(_.what))
        assert(dr.messages.isEmpty && lr.messages.isEmpty, (dr.messages, lr.messages))
      } finally tmp.removeAll()
    }
  }
}
