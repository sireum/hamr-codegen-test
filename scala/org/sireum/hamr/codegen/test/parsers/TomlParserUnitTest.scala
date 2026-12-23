package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{EditPolicy, RegionKind, SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.toml._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 6 fixtures for the TOML parser (`RobustParsers-requirements.md` §7.6, `RobustParsers-phase6-plan.md`), and a
  * first sweep of the corpus's TOML. */
class TomlParserUnitTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  def parse(src: Predef.String): (TomlIndex, Reporter) = {
    val r = Reporter.create
    (TomlSyntax.parse(SourceText.create(None(), String(src)), r), r)
  }

  def noErrors(r: Reporter): Unit = assert(!r.hasError.value, r.messages)

  def text(idx: TomlIndex, sp: Span): Predef.String = idx.source.text(sp).value

  def tiles(idx: TomlIndex): Predef.String = {
    val spans = (idx.tokens.elements.map(_.span) ++ idx.trivia.elements.map(_.span)).filter(_.length > 0).sortBy(_.offset.toLong)
    var pos = 0L
    for (sp <- spans) {
      if (sp.offset.toLong != pos) return s"at ${sp.offset}: expected $pos"
      pos = sp.offset.toLong + sp.length.toLong
    }
    if (pos != idx.source.size.toLong) s"covered to $pos of ${idx.source.size}" else ""
  }

  def one(idx: TomlIndex, path: Predef.String): TomlKey = {
    val ks = idx.value(String(path))
    assert(ks.size == 1, s"$path: ${ks.size}")
    ks(0)
  }

  def kindOf(idx: TomlIndex, path: Predef.String): TomlValueKind.Type = idx.values(one(idx, path).value).kind

  val cargo: Predef.String =
    """# This file will not be overwritten if HAMR codegen is rerun
      |
      |[package]
      |name = "producer"   # a comment after a value
      |version = "0.1.0"
      |edition = "2021"
      |
      |[dependencies]
      |log = "0.4"
      |sel4 = { git = "https://github.com/seL4/rust-sel4", features = ["single-threaded"], optional = true, tag="v5.0.0" }
      |data = { path = "../data" }
      |# BEGIN MARKER R2U2 CARGO DEPENDENCIES
      |r2u2_core = "=4.2.4"
      |# END MARKER R2U2 CARGO DEPENDENCIES
      |
      |[dependencies.serde]
      |version = "1"
      |features = [
      |  "derive",  # one
      |  "std",
      |]
      |
      |[target.'cfg(not(unix))'.dependencies]
      |winapi.version = "0.3"
      |
      |[lib]
      |path = "src/lib.rs"
      |""".stripMargin

  val tests = Tests {

    * - {
      // a Cargo manifest: tables, inline tables, a sub-table, dotted keys, a multi-line array, markers, the policy
      val (idx, r) = parse(cargo)
      noErrors(r)
      assert(tiles(idx) == "")
      assert(idx.string(one(idx, "package.name").value) == String("producer"))
      val sel4 = one(idx, "dependencies.sel4")
      assert(idx.values(sel4.value).kind == TomlValueKind.InlineTable && text(idx, sel4.keySpan) == "sel4")
      assert(kindOf(idx, "dependencies.sel4.optional") == TomlValueKind.Boolean)
      assert(idx.values(one(idx, "dependencies.serde.features").value).kind == TomlValueKind.Array)
      assert(idx.value(String("dependencies.serde.features.[1]")).isEmpty) // (array elements are values, not keys)
      assert(one(idx, "dependencies.serde.version").header == idx.headersOf(String("dependencies.serde"))(0).id)
      val wv = one(idx, "target.\"cfg(not(unix))\".dependencies.winapi.version")
      assert(idx.string(wv.value) == String("0.3"))
      // (another spelling of the same path finds the same key)
      assert(one(idx, "target.'cfg(not(unix))'.dependencies.winapi.version").id == wv.id)
      assert(idx.table(String("lib")).size == 1 && idx.table(String("")).isEmpty)
      val deps = idx.cargoDependencies.elements
      val names = deps.map(_.name.value)
      assert(names == Seq("log", "sel4", "data", "r2u2_core", "serde", "winapi"), names)
      val s4 = deps.find(_.name == String("sel4")).get
      assert(text(idx, s4.gitOpt.get) == "\"https://github.com/seL4/rust-sel4\"" && s4.versionOpt.isEmpty &&
        text(idx, s4.featuresOpt.get) == "[\"single-threaded\"]")
      assert(text(idx, deps.find(_.name == String("data")).get.pathOpt.get) == "\"../data\"")
      val se = deps.find(_.name == String("serde")).get
      assert(text(idx, se.nameSpan) == "serde" && text(idx, se.versionOpt.get) == "\"1\"")
      val w = deps.find(_.name == String("winapi")).get
      assert(w.table == String("target.cfg(not(unix)).dependencies") && text(idx, w.nameSpan) == "winapi")
      assert(text(idx, deps.find(_.name == String("log")).get.versionOpt.get) == "\"0.4\"")
      assert(idx.markers.size == 1 && idx.markers(0).id == String("MARKER R2U2 CARGO DEPENDENCIES"))
      assert(idx.policyHeaders.size == 1 && idx.policyHeaders(0).policy == EditPolicy.SafeToEdit)
    }

    * - {
      // TOML 1.0.0 beyond what codegen emits: arrays of tables, quoted keys, strings, numbers, dates
      val src = "[[bin]]\nname = 'a'\n[[bin]]\nname = 'b'\n\"q.k\" = 1\n\n[s]\n" +
        "b = \"t\\u00e9\\n\"\nl = 'C:\\x'\nmb = \"\"\"\nline \\\n   joined\"\"\"\nml = '''\nraw\\n'''\n" +
        "q = \"\"\"a\"\"\"\"\"\nh = 0xDEAD_beef\no = 0o755\nbi = 0b1010\ni = -1_000\nf = 6.626e-34\nni = -inf\nna = nan\n" +
        "d = 1979-05-27\nt = 07:32:00.999\ndt = 1979-05-27 07:32:00\nodt = 1979-05-27T07:32:00-07:00\nz = 1979-05-27T07:32:00Z\n" +
        "arr = [ [1, 2], [\"a\", 'b'], { x = 1 } ]\n"
      val (idx, r) = parse(src)
      noErrors(r)
      assert(tiles(idx) == "")
      assert(idx.string(one(idx, "bin.[1].name").value) == String("b") && idx.value(String("bin.[1].\"q.k\"")).size == 1)
      assert(idx.headersOf(String("bin")).size == 2)
      assert(idx.string(one(idx, "s.b").value) == String("t\u00e9\n") && idx.string(one(idx, "s.l").value) == String("C:\\x"))
      assert(idx.string(one(idx, "s.mb").value) == String("line joined") && idx.string(one(idx, "s.ml").value) == String("raw\\n"))
      assert(idx.string(one(idx, "s.q").value) == String("a\"\""))
      for ((k, v) <- Seq("h" -> TomlValueKind.Integer, "o" -> TomlValueKind.Integer, "bi" -> TomlValueKind.Integer,
        "i" -> TomlValueKind.Integer, "f" -> TomlValueKind.Float, "ni" -> TomlValueKind.Float, "na" -> TomlValueKind.Float,
        "d" -> TomlValueKind.LocalDate, "t" -> TomlValueKind.LocalTime, "dt" -> TomlValueKind.LocalDateTime,
        "odt" -> TomlValueKind.OffsetDateTime, "z" -> TomlValueKind.OffsetDateTime))
        assert(kindOf(idx, s"s.$k") == v, k)
      assert(text(idx, idx.values(one(idx, "s.dt").value).span) == "1979-05-27 07:32:00")
      assert(idx.value(String("s.arr.[2].x")).size == 1)
    }

    * - {
      // semantic errors and recovery: reported, entries kept, lossless
      def check(src: Predef.String, msg: Predef.String, f: TomlIndex => Boolean): Unit = {
        val (idx, r) = parse(src)
        assert(r.hasError.value, s"$src: no error")
        assert(r.errors.elements.exists(_.text.value.contains(msg)), (src, r.errors))
        assert(tiles(idx) == "", src)
        assert(f(idx), src)
      }
      check("a = 1\na = 2\n", "defined twice", idx => idx.value(String("a")).size == 2)
      check("[t]\n[t]\n", "defined twice", idx => idx.headers.size == 2)
      check("a = 1\n[a.b]\n", "is a value", _ => true)
      check("a = {x = 1}\na.y = 2\n", "inline table", idx => idx.value(String("a.y")).size == 1)
      check("[a]\nb.c = 1\n[a.b]\n", "dotted keys", _ => true)
      check("a = [1, 2\nb = 3\n", "Unclosed array", idx => idx.value(String("b")).size == 1 &&
        idx.values.elements.exists(v => v.kind == TomlValueKind.Array && v.uncertain.value))
      check("a = {x = 1\nb = 3\n", "Unclosed inline table", idx => idx.value(String("b")).size == 1)
      check("a 1\nb = 2\n", "Expected '='", idx => idx.value(String("b")).size == 1 &&
        idx.regions.elements.exists(_.kind == RegionKind.Recovered))
      check("a = 1 2\nb = 2\n", "end of the line", idx => idx.value(String("b")).size == 1)
      check("a = 01\nb = 1979-13\n", "Not a TOML value", idx => kindOf(idx, "a") == TomlValueKind.Invalid)
      check("a = \"x\nb = 2\n", "Unterminated string", idx => idx.value(String("b")).size == 1)
      check("[a\nb = 2\n", "Expected ']'", idx => idx.value(String("a.b")).size == 1)
      check("a = {x = 1,}\n", "trailing comma", _ => true)
      check("a = \"\"\"never closed\n", "Unterminated multi-line", _ => true)
      // deep nesting: bounded
      check("a = " + "[" * 300 + "]" * 300 + "\n", "too deep", _ => true)
    }

    * - {
      // Codex p6a: array recovery at quoted keys, bracketed values inside arrays, escapes, control characters, date
      // and time ranges, inline tables in arrays and dotted keys inside inline tables
      def check(src: Predef.String, msg: Predef.String, f: TomlIndex => Boolean): Unit = {
        val (idx, r) = parse(src)
        assert(r.errors.elements.exists(_.text.value.contains(msg)), (src, r.errors))
        assert(tiles(idx) == "", src)
        assert(f(idx), src)
      }
      def ok(src: Predef.String): TomlIndex = {
        val (idx, r) = parse(src)
        noErrors(r)
        assert(tiles(idx) == "", src)
        idx
      }
      check("bad=[1\n\"keep\"=2\n", "Unclosed array", idx => idx.value(String("keep")).size == 1)
      check("bad=[1\n[t]\nk=2\n", "Unclosed array", idx => idx.value(String("t.k")).size == 1)
      val nested = ok("a=[\n[1]\n]\nb=[\n[1.5],\n[true],\n[\"s\"]\n]\n")
      assert(nested.values.elements.count(v => v.kind == TomlValueKind.Array) == 6 && nested.value(String("b")).size == 1)
      check("x=\"\\q\"\n", "invalid escape", _ => true)
      check("x=\"\\uD800\"\n", "not a Unicode scalar value", _ => true)
      check("x=\"\\U00110000\"\n", "not a Unicode scalar value", _ => true)
      check("x=\"\\u12\"\n", "hexadecimal digits", _ => true)
      check("\"\\q\"=1\n", "invalid escape", idx => idx.keys.size == 1)
      check("x=\"a\u0001b\"\n", "control character", _ => true)
      check("x='a\u007fb'\n", "control character", _ => true)
      check("x=\"\"\"a\\ b\"\"\"\n", "does not end the line", _ => true)
      ok("x=\"\"\"a\\  \n  b\"\"\"\ny='''\r\nl\tm'''\nz=\"\\U0001F600\"\n")
      check("d=2023-02-29\n", "Not a TOML value", idx => kindOf(idx, "d") == TomlValueKind.Invalid)
      check("t=99:99:99\n", "Not a TOML value", _ => true)
      check("d=1979-13-99T25:00:00+99:99\n", "Not a TOML value", _ => true)
      check("d=1979-05-27T07:32:00+24:00\n", "Not a TOML value", _ => true)
      val dates = ok("a=2024-02-29\nb=2000-02-29\nc=1979-12-31T23:59:60Z\nd=23:59:59.5\ne=1979-04-30 00:00:00-23:59\n")
      assert(kindOf(dates, "a") == TomlValueKind.LocalDate && kindOf(dates, "e") == TomlValueKind.OffsetDateTime)
      check("d=1900-02-29\n", "Not a TOML value", _ => true)
      check("a=[{x=1,x=2}]\n", "defined twice", idx => idx.value(String("a.[0].x")).size == 2)
      ok("a=[{x=1},{x=2}]\n")
      check("a={x=1,x.y=2}\n", "is a value", idx => idx.value(String("a.x.y")).size == 1)
      ok("a={x.y=1,x.z=2}\n")
      // Codex p6b #3: a quoted key ending in a backslash ends on its line
      check("\"bad\\\nkeep=1\nlast=2\n", "Unterminated quoted key", idx => idx.value(String("keep")).size == 1 && idx.value(String("last")).size == 1)
      // Codex p6b #5: a quoted key holding U+001F is not the dotted key around it
      val us = ok("\"a\\u001Fb\"=1\na.b=2\n")
      assert(us.keys.size == 2 && us.value(String("a.b")).size == 1)
    }

    * - {
      // criterion 7: headers, keys (dotted, quoted), and every value kind's span, after a character outside the BMP
      val src = "# \ud83d\ude00\n[ a . \"b c\" ]\nx . 'y' = 1  # after\ns = \"\"\"m\"\"\"\nar = [1,\n  2]\nit = { k = 'v' }\n[[aot]]\n"
      val (idx, r) = parse(src)
      noErrors(r)
      val h = idx.headers(0)
      assert(text(idx, h.span) == "[ a . \"b c\" ]" && text(idx, h.keySpan) == "a . \"b c\"" && h.path == ISZ(String("a"), String("b c")))
      val xy = one(idx, "a.\"b c\".x.y")
      assert(text(idx, xy.keySpan) == "x . 'y'" && xy.segmentSpans.elements.map(sp => text(idx, sp)) == Seq("x", "'y'"))
      assert(text(idx, idx.values(xy.value).span) == "1" && xy.header == h.id)
      assert(text(idx, idx.values(one(idx, "a.\"b c\".s").value).span) == "\"\"\"m\"\"\"")
      val ar = idx.values(one(idx, "a.\"b c\".ar").value)
      assert(text(idx, ar.span) == "[1,\n  2]" && idx.values.elements.count(_.parent == ar.id) == 2)
      val it = one(idx, "a.\"b c\".it")
      assert(text(idx, idx.values(it.value).span) == "{ k = 'v' }" && one(idx, "a.\"b c\".it.k").inline == it.value)
      assert(text(idx, idx.headers(1).span) == "[[aot]]" && idx.headers(1).isArray.value && idx.headers(1).path == ISZ(String("aot"), String("[0]")))
      assert(idx.source.pos(h.span).beginLine == 2 && idx.source.pos(h.span).beginColumn == 1 && h.span.offset == 4)
    }

    * - {
      // the corpus's TOML (with `results/`): no error, lossless
      val roots = Seq(testRoot / "resources", testRoot / "results").filter(_.exists)
      val files = scala.collection.mutable.ArrayBuffer[java.io.File]()
      val seen = scala.collection.mutable.HashSet[Predef.String]()
      val skip = scala.collection.immutable.Set(".git", "target", "build", "install", "log", "out", "CMakeFiles", "slang-build", ".idea")
      def rec(d: java.io.File): Unit = if (seen.add(d.getCanonicalPath)) {
        val es = d.listFiles()
        if (es != null) for (e <- es.sortBy(_.getName)) {
          if (e.isDirectory) { if (!skip.contains(e.getName)) rec(e) }
          else if (e.getName.endsWith(".toml")) files += e
        }
      }
      roots.foreach(r => rec(new java.io.File(r.value.value)))
      var bad = Vector[Predef.String]()
      var deps = 0
      val t0 = System.nanoTime
      for (f <- files) {
        val s = new Predef.String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8")
        val (idx, r) = parse(s)
        deps += idx.cargoDependencies.size.toInt
        val t = tiles(idx)
        if (r.hasError.value || t.nonEmpty) bad = bad :+ s"${f.getPath}: $t ${r.errors.elements.take(2).mkString("; ")}"
      }
      println(s"[tomlunit] corpus: ${files.size} files, $deps Cargo dependencies, ${bad.size} with errors, ${(System.nanoTime - t0) / 1000000} ms")
      for (b <- bad.take(20)) println(s"[tomlunit]   $b")
      assert(files.size > 500 && bad.isEmpty)
    }
  }
}
