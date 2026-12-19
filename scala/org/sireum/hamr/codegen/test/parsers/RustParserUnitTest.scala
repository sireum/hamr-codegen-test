package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{Span, SyntaxNode}
import org.sireum.hamr.codegen.common.parsers.rust._
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Focused checks of the Rust/Verus parser (items, bodies, bindings) on small inline sources. */
class RustParserUnitTest extends TestSuite {

  def parse(src: Predef.String): (RustIndex, Reporter) = {
    val reporter = Reporter.create
    (RustItemParser.parseText(None(), String(src), reporter), reporter)
  }

  def text(idx: RustIndex, sp: Span): Predef.String = idx.source.text(sp).value

  def fn(idx: RustIndex, path: Predef.String): RustItem = {
    val fs = idx.fnsByPath(String(path))
    assert(fs.size == 1, s"expected one fn $path, found ${fs.size}: ${idx.functions.elements.map(_.pathString.value)}")
    fs(0)
  }

  def gumboIds(f: RustItem, kw: Predef.String): Vector[Predef.String] =
    f.clauses.elements.toVector.filter(_.keyword.value == kw).flatMap(_.entries.elements.flatMap(_.gumboOpt match {
      case Some(g) => Vector(g.id.value)
      case _ => Vector()
    }))

  val tests = Tests {

    * - {
      // recovery: a garbage item between two functions leaves both intact
      val (idx, reporter) = parse("fn a() {}\n@@ junk junk ;\nfn b(x: u8) -> u8 { x }\n")
      assert(reporter.hasError)
      assert(idx.functions.size == 2)
      assert(text(idx, fn(idx, "b").nameSpanOpt.get) == "b")
      assert(fn(idx, "b").retText == String("u8"))
    }

    * - {
      // unterminated block comment: never halts, lossless, diagnosed
      val (idx, reporter) = parse("fn a() {}\n/* open comment\nfn b() {}\n")
      assert(reporter.hasError)
      assert(idx.functions.size == 1)
    }

    * - {
      // empty `ensures` (only a placeholder comment) before the body; `@` before the body
      val src =
        """verus! {
          |  pub fn initialize(api: &mut Api)
          |    ensures
          |      // PLACEHOLDER MARKER INITIALIZATION ENSURES
          |  {
          |    log("x");
          |  }
          |  fn get(value: &Ghost<u8>) -> (res: u8)
          |    ensures
          |      res == value@
          |  {
          |    0
          |  }
          |  pub fn timeTriggered(api: &mut Api)
          |    requires
          |      // BEGIN MARKER TIME TRIGGERED REQUIRES
          |      // assume AADL_Requirement
          |      //   All outgoing event ports must be empty
          |      old(api).a.is_none(),
          |      old(api).b.is_none(),
          |      // END MARKER TIME TRIGGERED REQUIRES
          |      // assume other
          |      x > 0,
          |  { }
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(!reporter.hasError)
      assert(idx.functions.size == 3)
      val init = fn(idx, "initialize")
      assert(init.clauses.size == 1 && init.clauses(0).entries.isEmpty)
      assert(init.bodySpanOpt.nonEmpty)
      val get = fn(idx, "get")
      assert(text(idx, get.clauses(0).entries(0).span) == "res == value@")
      val tt = fn(idx, "timeTriggered")
      // the synthetic id labels both entries up to the END marker; `other` labels the third
      val entries = tt.clauses(0).entries
      assert(entries.size == 3)
      assert(entries(0).gumboOpt.get.id == String("AADL_Requirement") && entries(0).gumboOpt.get.synthetic)
      assert(entries(1).gumboOpt.get.id == String("AADL_Requirement"))
      assert(entries(2).gumboOpt.get.id == String("other") && !entries(2).gumboOpt.get.synthetic)
      assert(entries(0).gumboOpt.get.description == ISZ(String("All outgoing event ports must be empty")))
      assert(entries(0).markerOpt == Some(String("MARKER TIME TRIGGERED REQUIRES")))
      assert(entries(2).markerOpt.isEmpty)
      assert(tt.clauses(0).entries(0).span.length > 0)
      assert(idx.placeholders.size == 1)
      assert(idx.gumboClauses(String("timeTriggered"), String("AADL_Requirement")).size == 2)
    }

    * - {
      // GUMBO comment inside an entry expression (bridge API style)
      val src =
        """verus! {
          |  fn get(&mut self) -> (res: Option<u8>)
          |    ensures
          |      res == value@,
          |      (res.is_none() ||
          |        // assume integrationX
          |        //   the value is positive
          |        //   when present
          |        res.unwrap() > 0),
          |  { self.api.get() }
          |}
          |""".stripMargin
      val (idx, _) = parse(src)
      assert(gumboIds(fn(idx, "get"), "ensures") == Vector("integrationX"))
      // the description lines that follow an id inside an expression are kept (review p1 #16)
      val g = fn(idx, "get").clauses.elements.flatMap(_.entries.elements).flatMap(_.gumboOpt.toIS.elements).head
      assert(g.description.elements.map(_.value) == Vector("the value is positive", "when present"))
    }

    * - {
      // attribute form, typed named return, impl path, generic closer `>>`
      val src =
        """impl d1p_dst {
          |  #[verus_spec(r: u8 =>
          |    requires
          |      // guarantee pre
          |      old(api).ack.is_none(),
          |    ensures
          |      // BEGIN MARKER TIME TRIGGERED ENSURES
          |      // guarantee latch
          |      //   record what arrives
          |      final(api).val.is_some() ==>
          |        (final(self).latest == final(api).val.unwrap()),
          |      // END MARKER TIME TRIGGERED ENSURES
          |  )]
          |  pub fn timeTriggered<API: Full_Api<Vec<u8>>>(&mut self, api: &mut Application_Api<API>) -> u8 { 0 }
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(!reporter.hasError)
      val tt = fn(idx, "<d1p_dst>::timeTriggered")
      assert(tt.clauses.size == 2 && tt.clauses(0).form == SpecForm.Attribute)
      assert(gumboIds(tt, "ensures") == Vector("latch"))
      val e = tt.clauses(1).entries(0)
      assert(text(idx, e.span) == "final(api).val.is_some() ==>\n        (final(self).latest == final(api).val.unwrap())")
      assert(tt.params.size == 2)
      assert(text(idx, tt.params(1).nameSpanOpt.get) == "api")
      assert(idx.markers.size == 1 && idx.markers(0).endSpanOpt.nonEmpty)
    }

    * - {
      // positional (ROS 2) markers pair by order; keyword markers; unclosed marker warns
      val src =
        """# not rust, but comments are what matter
          |// Additions within these tags will be preserved when re-running Codegen
          |fn a() {}
          |// Additions within these tags will be preserved when re-running Codegen
          |// BEGIN STATE VARS
          |verus! { struct S { pub ghost x: u8, y: Vec<u8> } }
          |// END STATE VARS
          |// BEGIN never closed
          |""".stripMargin.replace("# not rust, but comments are what matter\n", "")
      val (idx, reporter) = parse(src)
      val forms = idx.markers.elements.map(m => (m.form.string.value, m.endSpanOpt.nonEmpty.value)).toVector.sorted
      assert(forms == Vector(("Keyword", false), ("Keyword", true), ("Positional", true)))
      assert(reporter.warnings.size == 1)
      val s = idx.allItems.elements.find(_.kind == RustItemKind.Struct).get
      assert(s.fields.size == 2 && s.fields(0).mode == String("ghost") && s.fields(1).name == String("y"))
    }

    * - {
      // GUMBOX doc ids: id lines, title-line case id, section, sharing
      val src =
        """/** I-Assm: Integration constraint on consumer's incoming event data port p
          |  *
          |  * assume integrationP
          |  *   a descriptor that mentions assume x
          |  */
          |pub fn I_Assm_p(p: u8) -> bool { true }
          |
          |/** I-Assm: Integration constraint on consumer's incoming event data port p
          |  *
          |  * assume integrationP
          |  */
          |pub fn I_Assm_Guard_p(p: Option<u8>) -> bool { true }
          |
          |/** guarantee caseA
          |  *   descriptor
          |  */
          |pub fn compute_case_caseA() -> bool { true }
          |""".stripMargin
      val (idx, _) = parse(src)
      val ds = idx.docIds.elements.map(d => (d.section.value, d.kind.value, d.id.value, d.ownerPath(0).value))
      assert(ds == Vector(("I-Assm", "assume", "integrationP", "I_Assm_p"), ("I-Assm", "assume", "integrationP", "I_Assm_Guard_p"),
        ("Case", "guarantee", "caseA", "compute_case_caseA")))
    }

    * - {
      // verus! is transparent; modules and traits nest paths; spec modes are qualifiers
      val src =
        """mod m {
          |  verus! {
          |    pub open spec fn f(x: int) -> int { x }
          |    pub trait T { fn g(&self); }
          |  }
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(!reporter.hasError)
      val f = fn(idx, "m::f")
      assert(f.publish == String("open") && f.mode == String("spec") && f.qualifiers.isEmpty && f.inVerus)
      assert(idx.fnsByPath(String("m::T::g")).size == 1)
    }

    * - {
      // unclosed `{`: diagnosed, later items marked uncertain (review P1-1)
      val (idx, reporter) = parse("impl X {\n  fn a() {}\n\nfn b() {}\n")
      assert(reporter.hasError)
      assert(idx.functions.elements.forall(_.uncertain))
      assert(idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Uncertain))
      val (idx2, rep2) = parse("fn a() {\n  let x = 1;\n\nfn b() {}\n")
      assert(rep2.hasError && fn(idx2, "a").uncertain)
    }

    * - {
      // `#[verus_spec(` missing its `)` stays inside the attribute (review P1-2)
      val src =
        """#[verus_spec(requires x > 0]
          |fn f() {}
          |#[verus_spec(ensures
          |    // guarantee G1
          |    r == 1,
          |)]
          |fn h() -> u8 { 1 }
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(reporter.hasError)
      assert(gumboIds(fn(idx, "f"), "requires").isEmpty)
      assert(gumboIds(fn(idx, "h"), "ensures") == Vector("G1"))
    }

    * - {
      // indented description lines are not ids or markers (review P1-3)
      val src =
        """verus! {
          |  fn f()
          |    requires
          |      // assume a1
          |      //   assume nothing
          |      //   END state is latched
          |      x > 0,
          |  { }
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(reporter.warnings.isEmpty && idx.markers.isEmpty)
      val e = fn(idx, "f").clauses(0).entries(0)
      assert(e.gumboOpt.get.id == String("a1"))
      assert(e.gumboOpt.get.description == ISZ(String("assume nothing"), String("END state is latched")))
    }

    * - {
      // a where clause with `Fn(u8)` is not a tuple struct; nesting limit; byte-order mark
      val (idx, reporter) = parse("struct S<T> where T: Fn(u8) { a: T }\nfn after() {}\n")
      assert(!reporter.hasError && idx.functions.size == 1)
      assert(idx.allItems.elements.find(_.kind == RustItemKind.Struct).get.fields.size == 1)
      val deep = ("mod m {" * 200) + ("}" * 200)
      val (_, rep2) = parse(deep)
      assert(rep2.hasError)
      val (idx3, rep3) = parse("\uFEFFfn bom() {}\n")
      assert(!rep3.hasError && idx3.functions.size == 1)
    }

    * - {
      // a doc comment after an attribute still owns the function's doc ids (review P3)
      val src =
        """#[verifier::external_body]
          |/** I-Assm: integration
          |  *
          |  * assume p1
          |  */
          |pub fn I_Assm_p(p: u8) -> bool { true }
          |""".stripMargin
      val (idx, _) = parse(src)
      assert(idx.docIds.size == 1 && idx.docIds(0).id == String("p1"))
    }

    * - {
      // Phase 1: bindings and scopes in bodies
      val src =
        """fn f((a, b): (u8, u8), mut c: Vec<Vec<u8>>, s: &mut S) -> u8 {
          |  let x = a;
          |  let x = x + 1;
          |  let Point { x: px, y: ref py, .. } = p;
          |  let v = Vec::<Vec<u8>>::new();
          |  let Some(w) = opt else { return 0; };
          |  if let Some(z) = opt { z } else { 0 };
          |  if x == (S { a: 1 }).a { }
          |  while let Some(q) = it.next() { }
          |  for (i, e) in v.iter().enumerate() { }
          |  let cl = |m: u8, n| m + n;
          |  match t { Ok(k) | Err(k) if k > 0 => k, _ => 0 };
          |  'outer: loop { break 'outer 1; }
          |  fn nested() {}
          |  c.len() as u8
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(!reporter.hasError, reporter.errors.elements.map(e => s"${e.posOpt.map(_.beginLine).getOrElse(Z(0))}: ${e.text.value}").mkString("; "))
      val ps = idx.parameters(String("f")).elements.map(_.name.value)
      assert(ps == Vector("a", "b", "c", "s"))
      assert(idx.parameters(String("f")).elements.find(_.name == String("c")).get.mutable.value)
      val ls = idx.locals(String("f")).elements.map(b => (b.name.value, b.kind.string.value))
      val names = ls.map(_._1)
      assert(names.count(_ == "x") == 2) // shadowing preserved
      for (n <- Vector("px", "py", "v", "w", "z", "q", "i", "e", "cl", "m", "n", "k")) assert(names.contains(n), s"missing $n in $names")
      assert(!names.contains("Point") && !names.contains("y") && !names.contains("u8") && !names.contains("Ok"))
      assert(ls.contains(("z", "IfLet")) && ls.contains(("q", "WhileLet")) && ls.contains(("i", "For")) && ls.contains(("m", "ClosureParam")))
      assert(ls.count(_ == (("k", "MatchArm"))) == 2)
      assert(idx.fnsByPath(String("f::nested")).size == 1)
      val k = idx.locals(String("f")).elements.find(_.name == String("k")).get
      val art = idx.symbolAt(k.nameSpan.offset).get
      assert(art.kind == RustArtifactKind.Binding && art.scopeOpt.nonEmpty && art.scopeOpt.get.kind == ScopeKind.MatchArm)
    }

    * - {
      // Phase 1: Verus body syntax that parses without errors
      val src =
        """verus! {
          |  fn g(v: &Vec<u8>) -> (r: u8)
          |    ensures r == 0 ==> v@.len() == 0,
          |  {
          |    let ghost s = v@;
          |    proof { assert(s.len() >= 0); }
          |    assert(forall|i: int| 0 <= i < s.len() ==> s[i] >= 0);
          |    for x in it: v.iter()
          |      invariant x >= 0,
          |    { }
          |    let b = v.len() > 0 && x is Some && e->Ipv4_0.p == 1;
          |    0
          |  }
          |}
          |""".stripMargin
      val (idx, reporter) = parse(src)
      assert(!reporter.hasError, reporter.errors.elements.map(_.text.value).mkString("; "))
      val s = idx.locals(String("g")).elements.find(_.name == String("s")).get
      assert(s.mode == String("ghost"))
    }

    // ---------------------------------------------------------------- Codex review p1 regressions

    def errs(r: Reporter): Vector[Predef.String] = r.errors.elements.toVector.map(_.text.value)

    def body(idx: RustIndex, path: Predef.String): SyntaxNode[RustNodeKind.Type] = fn(idx, path).body.get.nodeOpt.get

    def kinds(n: SyntaxNode[RustNodeKind.Type]): Vector[Predef.String] = n.children.elements.toVector.map(_.kind.string.value)

    * - {
      // #1: every recursive path is under the nesting budget (no stack overflow)
      val n = 5000
      val srcs = Vector(
        "fn f() { let " + "(" * n + "x" + ")" * n + " = v; }",
        "fn f() { " + "if a {} else " * n + "{} }",
        "fn f() { let y = " + "#[a] " * n + "1; }",
        "fn f() { " + "{" * n + "}" * n + " }",
        "fn f() { let t: " + "&" * n + "u8 = x; }",
        "fn f() { if let Some(x) = o " + "&& a " * n + "{} }")
      for (src <- srcs) {
        val (idx, r) = try parse(src) catch { case e: StackOverflowError => fail(s"stack overflow: ${src.take(40)}") }
        assert(idx.functions.size == 1)
        val deep = idx.regions.elements.exists(_.reason == String("nesting limit"))
        assert(deep == r.hasError.value, s"${src.take(30)}: ${errs(r).take(2)}")
      }
    }

    * - {
      // #2: skipped tokens in arrays, indexes, and arguments are diagnosed and recorded
      for (src <- Vector("fn f() { [1 2]; }", "fn f() { a[i j]; }", "fn f() { g(1 2); }", "fn f() { S { a: 1 2 }; }")) {
        val (idx, r) = parse(src)
        assert(r.hasError, src)
        assert(idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Recovered), src)
      }
    }

    * - {
      // #2: a damaged signature resynchronizes at the next item; an unclosed struct is uncertain
      val (idx, r) = parse("fn a() junk fn b() { 1 }\nfn c() {}\n")
      assert(r.hasError)
      assert(idx.functions.elements.map(_.name.value).toVector == Vector("a", "b", "c"))
      assert(fn(idx, "b").bodySpanOpt.nonEmpty && !fn(idx, "b").uncertain.value)
      val (idx2, _) = parse("struct S { x: u8\n")
      assert(idx2.items(0).kind == RustItemKind.Struct && idx2.items(0).uncertain.value)
      // damage confined to a body leaves later items exact
      val (idx3, r3) = parse("fn a() { g(; }\nfn b() {}\n")
      assert(r3.hasError && !fn(idx3, "b").uncertain.value)
    }

    * - {
      // #3: generic closers split from following operators
      val (idx, r) = parse("fn f() { let x: Vec<u8>=v; let y = f::<u8>>1; let z: Vec<Vec<u8>>= w; }")
      assert(!r.hasError, errs(r))
      val stmts = body(idx, "f").children.elements
      assert(kinds(stmts(0)) == Vector("PatIdent", "Type", "PathExpr"))
      assert(text(idx, stmts(0).children(1).span) == "Vec<u8>")
      assert(stmts(1).children(1).kind == RustNodeKind.Binary)
      assert(text(idx, stmts(2).children(1).span) == "Vec<Vec<u8>>")
      // shifts and comparisons still recombine
      val (_, r2) = parse("fn f() { a >>= 1; b = c >> 2 >= d; }")
      assert(!r2.hasError, errs(r2))
      // `<<` opening two generic lists (qualified-path argument); Verus `-> tracked T`
      val (idx3, r3) = parse(
        """fn next(&mut self) -> Option<<I as Iterator>::Item> { Map::<<K as View>::V, u8>::empty() }
          |verus! { fn t(tracked x: u8) -> tracked Pair<(int, int), int> { x } }
          |""".stripMargin)
      assert(!r3.hasError, errs(r3))
      assert(fn(idx3, "next").retText == String("Option<<I as Iterator>::Item>"))
    }

    * - {
      // #4: a cast type does not absorb the next operand; #5: the earlier statement boundary rule
      val (idx, r) = parse("fn f() { let y = x as u8 + 1; if true {} (|| {})(); match x {} - 1; }")
      assert(!r.hasError, errs(r))
      val stmts = body(idx, "f").children.elements
      val init = stmts(0).children(1)
      assert(init.kind == RustNodeKind.Binary && init.children(0).kind == RustNodeKind.Cast)
      assert(stmts.size == 5, stmts.map(_.kind))
      // `.` and `?` continue a block-like statement
      val (idx2, r2) = parse("fn f() { match x { _ => v }.len(); }")
      assert(!r2.hasError && body(idx2, "f").children.size == 1)
    }

    * - {
      // #6: non-associative chains
      val (_, r) = parse("verus! { fn f() { a <==> b <==> c; } }")
      assert(r.hasError)
      val (_, r2) = parse("fn f() { a..b..c; }")
      assert(r2.hasError)
      val (_, r3) = parse("verus! { fn f() { a <==> (b <==> c); x == y ==> z ==> w; } }")
      assert(!r3.hasError, errs(r3))
      // Verus chained comparisons stay legal
      val (_, r4) = parse("verus! { fn f() { assert(0 <= i < n); } }")
      assert(!r4.hasError, errs(r4))
    }

    * - {
      // #7: bindings from pattern structure; receiver and bodyless parameters
      val (idx, r) = parse(
        """fn f(p: &mut u8) { let c = |(x, y): (u8, u8)| x; let &mut z = p; let ref mut w = q; let mut m = 0; }
          |trait T { fn g(&self, a: u8); fn h(mut self, (b, _): (u8, u8)); }
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      val ls = idx.locals(String("f")).elements.map(b => (b.name.value, b.mutable.value))
      assert(ls.map(_._1).toSet == scala.collection.immutable.Set("c", "x", "y", "z", "w", "m"), ls)
      assert(ls.toSet.contains(("z", false)) && ls.toSet.contains(("w", false)) && ls.toSet.contains(("m", true)))
      assert(idx.parameters(String("T::g")).elements.map(_.name.value) == Vector("self", "a"))
      val h = idx.parameters(String("T::h")).elements.map(b => (b.name.value, b.mutable.value))
      assert(h == Vector(("self", true), ("b", false)))
    }

    * - {
      // #8: symbolAt picks the block scope of a function-body local, and returns the artifact
      val src = "fn f(a: u8) { let x = 0; }"
      val (idx, _) = parse(src)
      val off = src.indexOf("x =")
      val art = idx.symbolAt(off).get
      assert(art.kind == RustArtifactKind.Binding && art.bindingOpt.get.name == String("x"))
      val sc = art.scopeOpt.get
      assert(sc.kind == ScopeKind.Block && idx.bindings(sc.id, String("x")).size == 1)
      assert(idx.symbolAt(src.indexOf("a:")).get.kind == RustArtifactKind.Binding)
      assert(idx.symbolAt(src.indexOf("u8")).get.kind == RustArtifactKind.Param)
    }

    * - {
      // #9: clause entries are whole expressions (generic-argument commas do not split them)
      val src = "verus! { fn f() requires p::<u8, u16>(), q(a, b) ensures r, { } }"
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      val req = fn(idx, "f").clauses.elements.find(_.keyword == String("requires")).get
      assert(req.entries.elements.map(e => text(idx, e.span)) == Vector("p::<u8, u16>()", "q(a, b)"))
      // a trailing comma before a bodyless function's `;`
      val (idx2, r2) = parse("verus! { trait T { spec fn d(&self) -> nat ensures d > 0, ; } }")
      assert(!r2.hasError, errs(r2))
      assert(fn(idx2, "T::d").clauses(0).entries.size == 1)
    }

    * - {
      // #11: markers only on whole lines; positional markers pair identical lines
      val pos1 = "// USER INIT - additions within these tags will be preserved when re-running Codegen"
      val pos2 = "// USER COMPUTE - additions within these tags will be preserved when re-running Codegen"
      val (idx, _) = parse(s"fn f() {} // BEGIN X\nfn g() {} // END X\n$pos1\n$pos2\n$pos2\n")
      assert(!idx.markers.elements.exists(_.id == String("X")))
      val closed = idx.markers.elements.filter(_.endSpanOpt.nonEmpty)
      assert(closed.size == 1 && closed(0).id.value.contains("USER COMPUTE"))
      // an indented description line is never a marker or header
      val (idx2, _) = parse("//   BEGIN Y\n//   END Y\n//   Do not edit this file as it will be overwritten\n")
      assert(idx2.markers.isEmpty && idx2.headers.isEmpty)
    }

    * - {
      // #17: Rust whitespace is Pattern_White_Space
      val (idx, r) = parse("fn\u200Ef() {}\u0085fn\u200Fg() {}")
      assert(!r.hasError, errs(r))
      assert(idx.functions.size == 2)
    }

    // ---------------------------------------------------------------- Codex review p2 regressions

    * - {
      // #1: an item directly after a damaged one survives, whatever the damaged item is
      for (bad <- Vector("fn a()", "fn a", "fn", "fn a() -> u8", "fn a() where T: X", "use a::b", "mod m", "type A = u8",
        "struct S", "struct S(u8)", "struct", "trait T", "impl S", "const C: u8 = 1", "static X: u8")) {
        val (idx, r) = parse(s"$bad fn b() { 1 }\nfn c() {}\n")
        assert(r.hasError, bad)
        val bs = idx.functions.elements.filter(_.name.value == "b")
        assert(bs.size == 1 && bs.head.bodySpanOpt.nonEmpty && idx.fnsByPath(String("c")).size == 1, s"$bad: ${idx.allItems.elements.map(i => (i.kind, i.name))}")
      }
      // fn-pointer and `impl` types in headers are not item starts
      val (_, r) = parse("type F = fn(u8) -> u8; type G = unsafe extern \"C\" fn(); const C: fn() = g; impl T for fn(u8) {} struct S<F> where F: Fn(u8) { f: F }")
      assert(!r.hasError, errs(r))
    }

    * - {
      // #2: proof_fn types and `tracked` return modes, nested ones included
      for (ty <- Vector("tracked proof_fn[Copy]() -> u8", "proof_fn<P>() -> u8", "proof_fn() -> tracked T",
        "proof_fn[Copy, Once](tracked s: S) -> tracked S", "proof_fn<'a>[Send](S)", "spec_fn(u8) -> bool", "spec_fn(x: u8, u8) -> bool", "FnSpec(x: u8)", "fn(u8) -> proof_fn() -> tracked T")) {
        val (idx, r) = parse(s"verus! { axiom fn f(tracked g: $ty) -> $ty ensures true; }".replace("g: tracked ", "g: "))
        assert(!r.hasError, s"$ty: ${errs(r)}")
        assert(fn(idx, "f").retText.value == ty && fn(idx, "f").clauses.size == 1, ty)
      }
      for (bad <- Vector("fn f() -> ;", "fn f(g: fn(u8) -> ) { }", "fn f() -> & { }", "fn f() -> impl { }", "fn f() -> *const { }",
        "fn f() -> spec_fn { }", "fn f() -> proof_fn<F>[Copy, Once](tracked S) { }", "fn f() -> spec_fn(u8 u8) { }"))
        assert(parse(s"verus! { $bad }")._2.hasError, bad)
    }

    * - {
      // #3: the earlier boundary rule in match-arm bodies
      val (idx, r) = parse("fn f(x: bool) { match x { true => {} (false) => {} } match y { A => { a }.b(), B => if c {} else {} C => 1 } }")
      assert(!r.hasError, errs(r))
      val ms = body(idx, "f").children.elements.map(_.children(0))
      assert(ms.map(_.children.size) == Vector(Z(3), Z(4)))
    }

    * - {
      // #4: a bare block followed by a comma is a clause entry, wherever it is in the list
      val (idx, r) = parse("verus! { fn f() requires true, { true }, {} fn g() requires { true }, { false }, ensures { true }, { 1 } }")
      assert(!r.hasError, errs(r))
      def entries(p: Predef.String) = fn(idx, p).clauses.elements.map(_.entries.elements.map(e => text(idx, e.span)).toVector).toVector
      assert(entries("f") == Vector(Vector("true", "{ true }")))
      assert(entries("g") == Vector(Vector("{ true }", "{ false }"), Vector("{ true }")))
      assert(text(idx, fn(idx, "f").bodySpanOpt.get) == "{}" && text(idx, fn(idx, "g").bodySpanOpt.get) == "{ 1 }")
    }

    * - {
      // #8, #9: one nesting budget through nested items, and opaque regions from return types
      def blocks(n: Int, in: Predef.String) = "{" * n + in + "}" * n
      def limited(src: Predef.String): Boolean = {
        val (idx, r) = parse(src)
        val has = idx.regions.elements.exists(_.reason == String("nesting limit"))
        assert(has == r.hasError.value, errs(r).take(3))
        has
      }
      assert(!limited(s"fn f() { ${blocks(20, s"fn g() { ${blocks(20, "")} }")} }"))
      assert(limited(s"fn f() { ${blocks(40, s"fn g() { ${blocks(40, "")} }")} }"))
      assert(limited("fn f() -> " + "fn() -> " * 129 + "u8 {}"))
    }

    // ---------------------------------------------------------------- Claude review of the p2 fixes

    /** every item with everything recorded about its header, for comparing parses; positions count from
      * `base`, so that items after an edit compare equal */
    def sigs(idx: RustIndex, base: Int): Vector[Predef.String] = idx.allItems.elements.toVector.map(i =>
      s"${i.kind} ${i.pathString.value} at=${i.span.offset.toInt - base}:${i.span.end.toInt - base} name=${i.nameSpanOpt.map(n => (n.offset.toInt - base).toString)} vis=${i.vis.value} quals=${i.qualifiers.elements.map(_.value)} ${i.publish.value} ${i.isBroadcast} ${i.mode.value} variants=${i.variants.elements.map(v => (v.name.value, v.shape.name.value, v.fields.elements.map(x => (x.name.value, x.mode.value, x.typeText.value)), v.discriminantOpt.map(d => text(idx, d))))} paths=${i.paths.elements.map(_.text.value)} layout=${i.layoutOpt} attrs=${i.attrs.elements.map(_.path.value)} " +
        s"params=${i.params.elements.map(q => (q.patternText.value, q.typeText.value, q.tracked.value, q.nameSpanOpt.map(n => (n.offset.toInt - base).toString)))} ret=${i.retText.value} fields=${i.fields.elements.map(q => text(idx, q.span))} self=${i.selfType.value} trait=${i.traitOpt} " +
        s"clauses=${i.clauses.elements.map(c => (c.keyword.value, c.entries.elements.map(e => text(idx, e.span))))} body=${i.bodySpanOpt.map(b => text(idx, b))}")

    // every kind of item, and what may follow it
    val items = Vector("use a::b;", "extern crate c;", "const A: u8 = 1;", "static B: u8 = 1;", "type T = Vec<u8>;", "struct S1;",
        "struct S2(u8, Vec<u8>);", "struct S3<T> { a: Vec<u8>, b: u8 }", "enum E<T> { A, B(u8) }", "union U { a: u8 }",
        "trait Tr: X { fn q(&self) -> u8; }", "impl<T> Tr for S3<T> { fn q(&self) -> u8 { 1 } }", "mod m;", "mod m2 { }",
        "macro_rules! mm { () => {} }", "foo!(a);", "foo! { a }",
        "fn f1<T>(x: Vec<u8>, y: u8) -> Vec<u8> where T: X<u8> requires x > 0, y == 1, ensures true, { x }",
        "pub open spec fn f2(x: u8) -> bool { x > 0 }", "proof fn f3() ensures f(1), decreases 3 { }", "uninterp spec fn f4(x: u8) -> bool;",
        "fn f5(x: u8) recommends x > 0 decreases x { }", "broadcast use a::b;", "broadcast group gg { a, b }",
        "assume_specification[ f ](x: u8) -> u8 ensures true;", "exec const K: u8 ensures K == 1 { 1 }",
        "#[inline] fn f6() -> tracked proof_fn(u8) -> tracked T { }", "const exec fn f7() requires true { }",
        "fn f8(x: u8) -> (r: u8) by(nonlinear_arith) with a: A, tracked b: B -> c: C atomically (au) { type P, (p: A) -> (q: B), requires p, ensures q, outer_mask any, inner_mask [m] } " +
          "requires x recommends x via g ensures #![trigger h(r)] r returns x decreases x when x via g opens_invariants any / [o] no_unwind when x { x }",
        "proof fn f9() { assert(a) by(bit_vector) requires b; assert forall|x: u8| c(x) implies d by { } let c = |y: u8| -> (z: u8) requires y ensures z { y }; for i in it: w invariant i ensures e decreases i { } a is V; }",
        "global size_of usize == 8;", "global layout S is size == 8, align == 4;", "pub enum E2<T> { A, B(u8, tracked T), C { ghost a: int } }", "pub struct S4(ghost int, pub T);", "broadcast use { a::b, c };",
        "pub open(in crate::a) spec fn f11(x: int) -> (r: int) { x }", "broadcast proof fn f12() ensures true { }", "assume_specification<T>[ <T as A>::b::<T> ](x: T) -> (r: T) requires x;",
        "fn f10() { let v = g(x) atomically loop |u| -> (t: T) invariant t ensures t { u(x) }; while let Some(y) = v invariant v matches Some(k) ==> k { } }")
    val nexts = Vector("fn next(p: u8) { 1 }", "#[verus_spec(requires p > 0)] pub fn next(p: u8) { 1 }",
        "pub open spec fn next(p: u8) -> bool { 1 }", "proof fn next(p: u8) requires p > 0 { 1 }", "unsafe fn next(p: u8) { 1 }",
        "pub const exec fn next() { 1 }", "extern \"C\" fn next() { 1 }", "impl Z { fn next(p: u8) { 1 } }", "unsafe impl Z for Y { }",
        "const NX: u8 = 2;", "static NX: u8 = 2;", "struct NX { n: u8 }", "pub struct NX(u8);", "enum NX { A }", "trait NX { }", "type NX = u8;", "use n::x;",
        "mod nx { }", "global size_of nx == 1;", "axiom fn next();", "extern \"C\" { fn next(); }", "broadcast group nx { a }", "macro_rules! nx { () => {} }")

    * - {
      // Deletion grid: delete each non-delimiter token of each kind of item, with each kind of item
      // after it, at the top level, in an impl, and in a function body. The next item must survive
      // exactly, and losing or changing anything must be diagnosed.
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((ctx, pre, post) <- Vector(("top level", "", ""), ("impl", "impl Q { ", " }"), ("body", "fn o() { ", " }"));
           next <- nexts) {
        val tail = s" $next fn last() {}"
        def run(src: Predef.String): (Vector[Predef.String], RustIndex, Vector[Predef.String]) = {
          val (idx, r) = parse(s"verus!{ $pre$src$post }")
          // (where an item is has its own errors, which must not stand in for those of the damage)
          val errors = r.errors.elements.toVector.map(_.text.value).filterNot(e => e.startsWith("This item cannot be in") || e.startsWith("Verus does not read an item"))
          (sigs(idx, 8 + pre.length + src.length - tail.length).drop(if (pre == "") 0 else 1), idx, errors)
        }
        val (ref, _, refR) = run(tail)
        assert(refR.isEmpty, s"$ctx: $next: $refR")
        for (item <- items) {
          val (whole, _, wr) = run(item + tail)
          assert(wr.isEmpty && whole.takeRight(ref.size) == ref, s"$ctx: $item $next: $wr")
          val toks = RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(item)), Reporter.create)
          for (t <- toks.tokens.elements if t.span.length > Z(0) && !"()[]{}".contains(t.text.value) || t.text.value == "") if (t.span.length > Z(0)) {
            cases += 1
            val m = item.substring(0, t.span.offset.toInt) + " " + item.substring(t.span.end.toInt)
            val (got, idx, r) = run(m + tail)
            if (got.takeRight(ref.size) != ref) failures += s"$ctx: next item changed: [$m] [$next]"
            if (r.nonEmpty != idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Recovered) && r.isEmpty)
              failures += s"$ctx: region without a diagnostic: [$m]"
            // fewer items than expected, without a diagnostic (`use a::b;` without its `use` is a valid
            // statement in a body, as is a macro call)
            val validStmt = item.startsWith("foo") || m.trim.matches("[a-zA-Z0-9_:]+\\s*;")
            if (r.isEmpty && got.size < ref.size + (if (ctx == "body" && validStmt) 0 else 1)) failures += s"$ctx: silent loss: [$m] [$next]"
          }
        }
      }
      println(s"[unit] deletion grid: cases=$cases failures=${failures.size}")
      assert(cases > 10000 && failures.isEmpty, failures.take(10).mkString("\n"))
    }

    * - {
      // unclosed generic lists: diagnosed, and nothing else is lost
      val (idx, r) = parse("mod m { fn a() -> Vec<u8 { 1 } fn b(x: Vec<u8, y: u8) {} fn c() { g(a::<u8, b); } }")
      assert(errs(r).count(_ == "Unclosed generic argument list") == 3, errs(r))
      assert(idx.functions.elements.map(_.name.value).toVector == Vector("a", "b", "c") && fn(idx, "m::a").bodySpanOpt.nonEmpty)
      assert(idx.parameters(String("m::b")).elements.map(_.name.value) == Vector("x", "y"))
      val (idx2, r2) = parse("struct S { a: Vec<u8, b: u8 } enum E { A(Vec<u8), B }")
      assert(errs(r2).size == 2 && idx2.items(0).fields.elements.map(_.name.value) == Vector("a", "b"), errs(r2))
      // closed ones, with braces, defaults, shifts, and comparisons around them
      val ok = """impl<const N: usize> T for S<{ N }> { fn f() {} }
        |struct S<const N: usize = { 1 }> { x: u8 }
        |fn g<F>() where F: X<{ 1 }, Item = Vec<u8>> { if a < b { c::<u8>(1 << 2, d > e) } }
        |fn h<A>(x: u8) -> u8 where A: invariant::Alignment { 1 }
        |""".stripMargin
      val (idx3, r3) = parse(ok)
      assert(!r3.hasError, errs(r3))
      assert(fn(idx3, "<T for S<{ N }>>::f").bodySpanOpt.nonEmpty)
    }

    * - {
      // nested items end where top-level ones do, and the statements after them survive
      val (idx, r) = parse(
        """verus! { fn o() {
          |  #![allow(x)]
          |  fn g() -> Box<dyn I<Item = u8>> { 1 }
          |  m!(a);
          |  impl<T> A for B where T: I<Item = u8> { fn q() {} }
          |  fn f() requires true, { true }, { 1 }
          |  let z = 1;
          |} }
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(idx.locals(String("o")).elements.map(_.name.value) == Vector("z"))
      assert(fn(idx, "o").children.elements.map(_.kind.string.value) == Vector("Fn", "Impl", "Fn"))
      assert(text(idx, fn(idx, "o::f").bodySpanOpt.get) == "{ 1 }")
    }

    * - {
      // valid syntax that was misread: `const exec fn`, `!is`, proof closures, half-open patterns,
      // attributed arms, inner attributes in a match, destructuring assignment, specifications
      val (idx, r) = parse(
        """verus! {
          |pub const exec fn f(x: u8) -> u8 requires x > 0 { x }
          |assume_specification<T>[ a::<T>::b ](x: T) -> u8 requires match x { A => true }, ensures y;
          |fn g() {
          |  assert(t !is That && u !has w);
          |  h(proof_fn[Copy] |tracked x: u8| -> tracked u8 { x }, for<'a> |y: &'a u8| y);
          |  match x { #![allow(x)] ..=-1 => 1, 5.. => 2, ..7 => 3, [a, .., b] => 4, true => #[a] {} (false) => {} }
          |  S { a, .. } = s;
          |} }
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(fn(idx, "f").qualifiers.elements.map(_.value) == Vector("const") && fn(idx, "f").mode.value == "exec" && fn(idx, "f").vis.value == "pub")
      assert(idx.items(1).kind == RustItemKind.AssumeSpecification && idx.items(1).clauses.size == 2)
    }

    // ---------------------------------------------------------------- Claude review of the header rewrite

    * - {
      // Edit grid: at every position of every kind of item, insert, delete, or replace a token,
      // delimiters included, with each kind of item after it. The next item is either exactly what it
      // was, or the damage is reported and the item is gone or not presented as exact: an item that
      // is wrong but exact, or lost without an uncertain region, fails.
      val inserts = Vector("}", "{", ")", "(", "]", "[", ",", ";", "<", ">", "|", "=", "::", "->", ":", "&", "#", "x", "'a", "1")
      var cases = 0
      var intact = 0
      var flagged = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((ctx, pre, post) <- Vector(("top level", "", ""), ("impl", "impl Q { ", " }"), ("body", "fn o() { ", " }")); next <- nexts) {
        // `last` shows that parsing goes on after the next item
        val tail = s"\n$next\nfn last() {}"
        def run(src: Predef.String): (Vector[(Predef.String, RustItem)], RustIndex, Reporter) = {
          val (idx, r) = parse(s"verus!{ $pre$src$post }")
          (sigs(idx, 8 + pre.length + src.length - tail.length).zip(idx.allItems.elements).drop(if (pre == "") 0 else 1), idx, r)
        }
        val ref = run(tail)._1.map(_._1)
        for (item <- items) {
          val toks = RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(item)), Reporter.create)
            .tokens.elements.filter(_.span.length > Z(0)).map(t => (t.span.offset.toInt, t.span.end.toInt)).toVector
          val edits = toks.map(t => (t._1, t._2, " ")) ++
            (toks.map(_._1) :+ item.length).flatMap(o => inserts.map(x => (o, o, s" $x "))) ++
            toks.flatMap(t => Vector(",", "}", ")", "{").map(x => (t._1, t._2, s" $x ")))
          for ((a, b, x) <- edits) {
            cases += 1
            val m = item.substring(0, a) + x + item.substring(b)
            val (got, idx, r) = run(m + tail)
            if (got.takeRight(ref.size).map(_._1) == ref) intact += 1
            else {
              val at = 8 + pre.length + m.length // where the next item starts, after `verus!{ `
              val covered = idx.regions.elements.exists(g => g.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Uncertain &&
                g.span.offset.toInt <= at + 1 && at < g.span.end.toInt)
              // whatever is there instead, or is now around it, is not presented as exact
              val exact = got.filter { case (sig, i) => !i.uncertain.value && i.span.end.toInt > at + 1 && !ref.contains(sig) }
              if (r.hasError.value && covered && exact.isEmpty) flagged += 1
              else if (exact.nonEmpty) failures += s"$ctx: [$m] [$next] wrong but exact: ${exact.head._1.take(160)}"
              else failures += s"$ctx: [$m] [$next] errors=${errs(r).take(2)} covered=$covered"
            }
          }
        }
      }
      println(s"[unit] edit grid: cases=$cases intact=$intact flaggedUncertain=$flagged failures=${failures.size}")
      for (f <- failures.groupBy(_.takeWhile(_ != ']')).toVector.sortBy(-_._2.size).take(40)) println(s"[unit] GRID ${f._2.size} x ${f._2.head}")
      assert(cases > 300000 && failures.isEmpty)
    }

    * - {
      // items in constant initializers are indexed, and damage in them is reported
      val (idx, r) = parse("const _: () = { fn f() { } impl A for B { fn g(x: u8) { let y = x; } } }; static S: fn() = { fn h() {} h };")
      assert(!r.hasError, errs(r))
      assert(idx.functions.elements.map(_.pathString.value).toVector == Vector("_::f", "_::<A for B>::g", "S::h"))
      assert(idx.locals(String("_::<A for B>::g")).elements.map(_.name.value) == Vector("y"))
      assert(parse("const _: () = { fn f() { let x = ; } };")._2.hasError)
      // scope ids stay unique across initializers and functions
      val ids = idx.allScopes.elements.map(_.id)
      assert(ids.distinct.size == ids.size)
    }

    * - {
      // what an incomplete item may not take from the next one
      for (half <- Vector("pub fn", "uninterp spec fn f() ->", "fn f() requires x ==", "use a::", "mod", "const A: u8 =", "struct", "impl",
        "trait", "type T =", "static S:", "fn f() -> a::", "fn f() where T: a::", "fn f() { let x =", "fn f() { let x:", "const A:")) {
        val close = if (half.contains("{")) " }" else ""
        // (`-> impl Z { … }` is a whole function)
        for (next <- nexts :+ "#[a] pub proof fn next() { 1 }" if !(half.endsWith("->") && next.startsWith("impl"))) {
          val (idx, r) = parse(s"verus! { $half\n$next$close\n fn last() { } }")
          val (ref, _) = parse(s"verus! { $next\n fn last() { } }")
          assert(r.hasError, half)
          // names and kinds, qualifiers, visibility, and attributes of the next item, wherever it is nested
          def head(i: RustItem) = (i.kind, i.name.value, i.vis.value, i.qualifiers.elements.map(_.value), i.attrs.elements.map(_.path.value), i.clauses.size)
          val (got, want) = (idx.allItems.elements.map(head), ref.allItems.elements.map(head))
          assert(want.diff(got).isEmpty, s"[$half] [$next]: lost ${want.diff(got)} from $got")
        }
      }
    }

    * - {
      // valid syntax the second review found misread
      val (idx, r) = parse(
        """::a::b! { x }
          |struct S(pub (crate::Foo, u8), pub(crate) u8);
          |extern "C" { fn v(x: *const u8, args: ...); }
          |fn f(tracked: u8, #[case] input: &str) {
          |  m! { a } *self = 1;
          |  m! { b }.c()?;
          |  || -> u8 { 1 }();
          |  match z { Some(a) if let Some(b) = g(a) => b, Self => 1, Some(box [c, box d]) => 2 }
          |}
          |verus! {
          |  spec fn s() -> bool { &&& forall|x: u8| A &&& exists|y: u8| { &&& B &&& C } }
          |  fn t() {
          |    let g = move proof_fn |x: u8| x;
          |    h(|i| -> (r: bool) requires i == 5 && { true } ensures r == if i { a } else { b }, { i < 10 }, for<'a> async move |q: &'a u8| q);
          |    while i < n invariant forall|k: int| 0 <= k < i ==> v[k], ({ i <= n }), decreases n - i, { i = i + 1; }
          |  }
          |}
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(idx.items(0).kind == RustItemKind.MacroCall && idx.items(0).name.value == "::a::b")
      assert(fn(idx, "f").params.elements.map(p => (p.patternText.value, p.tracked.value, p.nameSpanOpt.nonEmpty.value)) == Vector(("tracked", false, true), ("input", false, true)))
      val ls = idx.locals(String("f")).elements.map(_.name.value)
      assert(ls == Vector("a", "b", "c", "d"), ls)
      assert(body(idx, "f").children.size == Z(5), kinds(body(idx, "f")))
      // the two quantifiers are siblings
      val q = body(idx, "s").children(0).children(0)
      assert(q.kind == RustNodeKind.BulletList && kinds(q) == Vector("Quantifier", "Quantifier"))
      assert(idx.locals(String("t")).elements.map(_.name.value) == Vector("x", "g", "i", "q", "k"), idx.locals(String("t")).elements.map(_.name.value))
    }

    * - {
      // a missing `let`-statement terminator, comma, or `|` loses nothing after it
      val (idx, r) = parse("fn f(a: u8 b: u8) { let x = 1\n let y = |p: u8 x + 1; let z = 2, let w = 3; fn g() {} } struct S { pub c: u8 d: u8 }")
      assert(r.hasError)
      assert(idx.parameters(String("f")).elements.map(_.name.value) == Vector("a", "b"))
      val ls = idx.locals(String("f")).elements.map(_.name.value)
      assert(Vector("x", "y", "z", "w").forall(ls.contains), ls)
      assert(idx.fnsByPath(String("f::g")).size == 1 && idx.items(1).fields.elements.map(_.name.value) == Vector("c", "d"))
      // a hopeless file reports a bounded number of errors, and counts all
      val (idx2, r2) = parse("fn f<a " * 20000)
      assert(r2.errors.size <= Z(10001) && idx2.parseErrors > Z(20000))
    }

    * - {
      // Damage in a contract: one token of it is deleted, replaced, or inserted, in both forms. An
      // entry whose GUMBO id is lost is never lost silently, and entries away from the damage survive
      // (an unbalanced bracket may take some along; the bound keeps that from growing).
      val entries = Vector("old(api).a.is_some()", "(x ==> y)", "a.b() == 1", "forall|i: int| 0 <= i < n ==> #[trigger] v[i] == 0",
        "if c { p } else { q }", "!done", "match m { A => b, _ => c }", "final(self).z@ == Some(3)")
      val contract = entries.zipWithIndex.map { case (e, i) =>
        (if (i == 0) " requires\n" else if (i == 4) " ensures\n" else "") + s"  // guarantee g$i\n  //   d$i\n  $e,\n"
      }.mkString
      /** owner, clause, label with description, text, offset, and marker of every labelled entry, in order */
      case class Rec(owner: Predef.String, clause: Predef.String, id: Predef.String, desc: Predef.String, txt: Predef.String, at: Int, marker: Boolean, exact: Boolean)
      def labels(src: Predef.String): (Vector[Rec], scala.Boolean) = {
        val (idx, r) = parse(src)
        (for (i <- idx.allItems.elements.toVector; c <- i.clauses.elements; e <- c.entries.elements; g <- e.gumboOpt match { case Some(x) => Vector(x); case _ => Vector() })
          yield Rec(i.pathString.value, c.keyword.value, g.id.value, g.description.elements.map(_.value).mkString, text(idx, e.span), e.span.offset.toInt, e.markerOpt.nonEmpty.value, !i.uncertain.value),
          r.hasError.value || r.warnings.nonEmpty.value)
      }
      for ((form, src, limit) <- Vector(
        ("attribute", s"#[verus_spec(\n$contract)]\npub fn f(x: u8) { let a = 1; }\npub fn after() { }\n", 110),
        ("macro", s"verus! {\npub fn f(x: u8)\n$contract{ let a = 1; }\npub fn after() { }\n}\n", 510))) {
        val (base, baseErr) = labels(src)
        assert(base.map(b => (b.owner, b.clause, b.id, b.desc, b.marker)) ==
          Vector.tabulate(8)(i => ("f", if (i < 4) "requires" else "ensures", s"g$i", s"d$i", false)) && !baseErr, base)
        val (lo, hi) = (src.indexOf(" requires"), src.indexOf(if (form == "macro") "{ let a" else ")]"))
        var silent = Vector[Predef.String]()
        var wrong = Vector[Predef.String]()
        var othersLost = 0
        var cases = 0
        for (t <- RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(src)), Reporter.create).tokens.elements
             if t.kind != RustTokenKind.Eof && t.span.offset.toInt >= lo && t.span.offset.toInt < hi) {
          val (a, b) = (t.span.offset.toInt, t.span.end.toInt)
          val edits = Vector(("del", "", b)) ++
            Vector(",", ";", "{", "}", "(", ")", "==>", "&&", "ident", "|", "<", "fn", "requires", "=").filter(_ != t.text.value).map(w => ("rep", w, b)) ++
            Vector(",", ";", "{", "}", "(", ")", "ident", "ensures", "|", "let", "<", "==").map(w => ("ins", w + " ", a))
          for ((op, w, to) <- edits) {
            cases += 1
            val (got, reported) = labels(src.substring(0, a) + w + src.substring(to))
            def edit = s"$op '$w' at '${t.text.value}' ($a)"
            if (!reported && !base.map(_.id).toSet.subsetOf(got.map(_.id).toSet)) {
              silent = silent :+ edit
            }
            // one entry per label, in source order, and with its function, unless the owner is uncertain
            // (an extra `]` ends the attribute, so its entries are with a damaged item) or
            // the edit declares another function (`fn old(api)`)
            if (got.map(_.id).distinct.size != got.size || got.map(_.at) != got.map(_.at).sorted || (w != "fn" && got.exists(g => g.exact && g.owner != "f"))) {
              wrong = wrong :+ edit
            }
            // Entries of which neither the text nor its label is next to the edit are exactly what they
            // were. An inserted or removed clause keyword moves the entries after it to another clause.
            val delta = w.length - (to - a)
            val moves = Vector(w.trim, if (to > a) t.text.value else "").exists(x => x == "requires" || x == "ensures")
            val away = base.filter(q => !(a <= q.at + q.txt.length && a >= q.at - 42)).filter { q =>
              val shifted = if (q.at > a) q.copy(at = q.at + delta) else q
              !got.exists(g => g.copy(exact = true, clause = if (moves) shifted.clause else g.clause) == shifted)
            }
            if (away.nonEmpty) {
              othersLost += 1
            }
          }
        }
        println(s"[unit] contract grid ($form): cases=$cases othersLost=$othersLost silent=${silent.size}")
        assert(silent.isEmpty, silent.take(5))
        assert(wrong.isEmpty, wrong.take(5))
        assert(othersLost <= limit)
      }
    }

    * - {
      // typical slips in a contract keep every other entry, in both forms
      def ids(src: Predef.String): (Vector[Predef.String], Reporter) = {
        val (idx, r) = parse(src)
        (gumboIds(fn(idx, "f"), "requires") ++ gumboIds(fn(idx, "f"), "ensures"), r)
      }
      def both(c: Predef.String) = Vector(s"#[verus_spec($c)] fn f(x: u8) {}", s"verus! { fn f(x: u8) $c {} }")
      // a missing comma, also where the two entries together are a call
      for (src <- both("ensures\n// guarantee a\nold(api).x.is_some()\n// guarantee b\n(y == 1),") ++ both("ensures\n// guarantee a\nx == 1\n// guarantee b\ny == 1,") ++
        both("ensures\n// guarantee a\nx == 1,,\n// guarantee b\ny == 1,") ++ both("ensures\n// guarantee a\nf(x,\n// guarantee b\ny == 1,") ++
        both("ensures\n// guarantee a\nx == 1),\n// guarantee b\ny == 1,")) {
        val (got, r) = ids(src)
        assert(r.hasError && got == Vector("a", "b"), src + got)
      }
      // a misspelled or missing first keyword leaves the next clause
      for (c <- Vector("require\n// assume a\nx > 0,", "\n// assume a\nx > 0,", "r "); src <- both(s"$c ensures\n// guarantee g\nr == 1,")) {
        val (got, r) = ids(src)
        assert(r.hasError && got == Vector("g"), src + got)
      }
      // conjuncts with their own comments are one valid entry; the ids it cannot have are warned about
      for (src <- both("ensures\n// guarantee a\n(x == 1)\n&& // case b\n(y == 1),")) {
        val (got, r) = ids(src)
        assert(!r.hasError && r.warnings.size == Z(1) && got == Vector("a"), src + got)
      }
      // an entry whose neighbor was deleted without its comment; each comment that labels nothing is named
      for ((c, want, n) <- Vector(("ensures\n// guarantee a\n// guarantee b\ntrue,", Vector("b"), 1), ("ensures\n// guarantee a\n// guarantee b\n", Vector(), 2),
        ("ensures\n// guarantee a\nx,\n// guarantee b\n// guarantee c\n", Vector("a"), 2)); src <- both(c)) {
        val (got, r) = ids(src)
        assert(!r.hasError && r.warnings.size == Z(n) && got == want, src + got + r.warnings)
      }
      for (src <- both("requires\n// assume a\nx > 0,\n// assume b\nensures y,")) {
        val (got, r) = ids(src)
        assert(!r.hasError && r.warnings.size == Z(1) && got == Vector("a"), src + got)
      }
      // only indented lines directly after the id describe it
      val (idx, _) = parse("verus! { fn f() ensures\n// guarantee a\n//   one\n//   two\n// a note\n//   three\nx, {} }")
      assert(fn(idx, "f").clauses(0).entries(0).gumboOpt.get.description.elements.map(_.value) == Vector("one", "two"))
    }

    * - {
      // repeated constructs never multiply errors or time: each token is parsed once
      val words = Vector("fn", "f", "x", ",", ";", ":", "::", "(", ")", "[", "]", "{", "}", "<", ">", "=>", "->", "|", "||", "&&", "=", "==>", "&&&", "#[a]", "!", "..",
        "'a", "1", "let", "if", "else", "match", "while", "loop", "for", "in", "move", "impl", "const", "requires", "ensures", "invariant", "decreases", "forall", "assert", "by", "proof")
      val prefixes = Vector("fn f() { ", "verus!{ fn f() { ", "verus!{ fn f() requires ", "#[verus_spec(requires ", "fn f(", "struct S { ", "impl ", "const A: u8 = ", "type T = ")
      val rnd = new scala.util.Random(20261215)
      val motifs = Vector("loop invariant ", "|x| requires ", "Vec<", "fn(", "[u8; ", "(a: ") ++
        Vector.fill(6000)(Vector.fill(1 + rnd.nextInt(5))(words(rnd.nextInt(words.size))).mkString("", " ", " "))
      for ((m, i) <- motifs.zipWithIndex; p <- if (i < 6) prefixes else Vector(prefixes(rnd.nextInt(prefixes.size)))) {
        val src = p + m * (if (i < 6) 60 else 14)
        val (idx, _) = parse(src)
        assert(idx.errorCount <= Z(4) * idx.tokens.tokens.size + Z(20), src.take(200))
      }
    }

    * - {
      // scopes: for each binding, its name, kind, the text of its scope, and the kind of the parent scope
      val src = "fn f(a: u8) { let b = a; match b { c if let Some(d) = c => d, _ => 0 }; if let Some(e) = b { e } else { let g = 1; } " +
        "while let Some(h) = b { let i = h; } for j in b { j } let k = |l| l; const D: u8 = { let m = 1; m }; fn n(o: u8) { o } let Some(p) = b else { return }; }"
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      val scopes = idx.allScopes.elements.map(sc => (sc.id, sc)).toMap
      val got = idx.allBindings.elements.map { b =>
        val sc = scopes(b.scope)
        (b.name.value, b.kind.name.value, text(idx, sc.span).takeWhile(_ != ' '), scopes.get(sc.parent).map(_.kind.name.value).getOrElse("-"))
      }.toSet
      val want = Predef.Set(("a", "Param", "(a:", "-"), ("b", "Let", "{", "Function"), ("c", "MatchArm", "c", "Block"), ("d", "IfLet", "c", "Block"),
        ("e", "IfLet", "if", "Block"), ("g", "Let", "{", "Block"), ("h", "WhileLet", "while", "Block"), ("i", "Let", "{", "Loop"),
        ("j", "For", "for", "Block"), ("k", "Let", "{", "Function"), ("l", "ClosureParam", "|l|", "Block"), ("m", "Let", "{", "-"),
        ("o", "Param", "(o:", "-"), ("p", "Let", "{", "Function"))
      assert(got == want, s"missing ${want.diff(got)} extra ${got.diff(want)}")
      // the `else` of an `if let` does not see its binding
      val e = idx.allBindings.elements.find(_.name.value == "e").get
      assert(!text(idx, scopes(e.scope).span).contains("else"))
      // an item nested in a function does not see the function's scopes
      val at = idx.symbolAt(Z(src.indexOf("D: u8"))).get
      assert(at.item.pathString.value == "f::D" && at.scopeOpt.forall(sc => text(idx, sc.span).startsWith("{ let m")))
    }

    * - {
      // damage inside a closed group is diagnosed, and the neighbors of the damage are kept
      def names(src: Predef.String): Vector[Predef.String] = {
        val (idx, r) = parse(src)
        assert(r.hasError, s"accepted silently: $src")
        val i = idx.items(0)
        (if (i.kind == RustItemKind.Fn) idx.parameters(i.pathString).elements.map(_.name.value) else i.fields.elements.map(_.name.value)).toVector
      }
      for ((src, want) <- Vector(
        ("fn f(a: u8, b) {}", "a b"), ("fn f(a: , c: u8) {}", "a c"), ("fn f(a:) {}", "a"), ("fn f(,a: u8) {}", "a"), ("fn f(a: u8,, b: u8) {}", "a b"),
        ("fn f(&mut self x: u8, y: u8) {}", "self x y"), ("fn f(a: u8 mut b: u8) {}", "a b"), ("fn f(a: u8; b: u8) {}", "a b"), ("fn f(a: b: u8) {}", "a b"),
        ("fn f(a: Vec<u8 u8>, b: u8) {}", "a b"), ("fn f(a: (u8 u8), b: [u8 4]) {}", "a b"), ("fn f(a: fn(u8 u8), b: u8) {}", "a b"),
        ("fn f(a: impl Tr, b: u8 { let q = 1; }", "a b"), ("fn f<, T>(a: T) {}", "a"),
        ("struct S { a: u8 = b: Vec<T> }", "a b"), ("struct S { a: u8; b: u8, c: u8 }", "a b c"), ("struct S { a: u8 #[x] pub b: u8 }", "a b"),
        ("use;", ""), ("use a::;", ""), ("use a::{b::, c};", ""), ("extern crate;", ""), ("fn f<const N>(a: u8) {}", "a"),
        ("struct S(u8,, u16);", "0 1"), ("enum E { A(u8 u8), B }", ""), ("enum E { A = 1 B }", ""), ("use a::{b c};", ""), ("type X = <A as B C>::D;", ""),
        ("fn f() { assert!(a) let y = 1; }", ""), ("fn f() { async { } y }", ""), ("fn f() { let c = |x: | x; }", ""))) {
        assert(names(src).mkString(" ") == want, src)
      }
      assert(parse("verus! { fn f() { if x invariant y { } } }")._2.hasError)
      assert(parse("verus! { fn f() -> (r s: u8) { 1 } }")._2.hasError)
    }

    * - {
      // an unclosed group ends with its statement
      for (s1 <- Vector("foo(1;", "let a = v[1;", "let s = S { a: 1;", "x.m(1, g(2;", "let t = (1;")) {
        val (idx, r) = parse(s"fn f() { $s1 let y = 2; let z = g(y); if let Some(w) = z { w } }")
        assert(r.hasError)
        val ls = idx.locals(String("f")).elements.map(_.name.value)
        assert(Vector("y", "z", "w").forall(ls.contains), s"$s1: $ls")
      }
    }

    * - {
      // valid syntax the checks inside types, generic lists, and groups must accept
      val (idx, r) = parse(
        """use a::{self, b::{c as d, *}, ::e, f as _,};
          |type A<'a, T: ?Sized + 'a = u8, const N: usize = 3> = Vec<Option<<T as B>::C>, -1, { N + 1 }, 'a, Item = u8, Item: D, dyn E + 'a>;
          |type F = (for<'a> fn(_: &'a u8, b: [u8; { let q = 1; q }], ...) -> u8, (u8,), (), (dyn G + H), fn(), Fn(u8, impl I) -> !);
          |enum E { X = 1 + 2, Y(u8, (u8, u8),), Z { a: u8, }, }
          |const fn k<T: const P + [const] Q + async R()>(self: Box<Self>, (a, b): (u8, u8), &c: &u8, d @ S { .. }: S,) where T:, for<'a> &'a T: U<'a>, {}
          |fn m() { a.0(1); b.1.0; m! { x } m![y]; unsafe { z } w }
          |verus! {
          |  fn t(tracked x: X) -> (tracked r: (A, B)) { let tracked (a, Tracked(b)) = x; let ghost &c = d; r }
          |  fn u() -> ((Tracked(s)): Tracked<S>) { s }
          |  broadcast use g, h::i,;
          |}
          |vstd::prelude::verus! { fn v() requires w { } }
          |fn o() { a(); vstd::prelude::verus! { fn p() { verus! { fn q() ensures w { } } } } #[x] ::vstd::verus! { fn s() { } } let y = 1; }
          |fn bare() -> A + {}
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(idx.locals(String("t")).elements.map(b => (b.name.value, b.mode.value)) ==
        Vector(("a", "tracked"), ("b", "tracked"), ("c", "ghost")), idx.locals(String("t")))
      assert(fn(idx, "v").clauses.size == Z(1) && fn(idx, "v").inVerus)
      assert(Vector("o::p", "o::p::q", "o::s").forall(f => fn(idx, f).inVerus.value) && idx.locals(String("o")).size == Z(1))
      val call = body(idx, "m").children(0).children(0)
      assert(call.kind == RustNodeKind.Call && call.children(0).kind == RustNodeKind.Field)
      // a doc comment's `*/` is not part of an id
      assert(parse("/** guarantee foo*/\nfn g() {}")._1.docIds.elements.map(_.id.value) == Vector("foo"))
    }

    * - {
      // time grows linearly: 16 times the input may take 64 times as long (quadratic would be 256)
      def ms(src: Predef.String): Double = (0 until 3).map { _ => val t = System.nanoTime; parse(src); (System.nanoTime - t) / 1e6 }.min
      for ((name, f) <- Vector[(Predef.String, Int => Predef.String)](
        ("pattern prefixes", n => "fn f(a: u8 " + "mut " * n + "z) {}"), ("attributes", n => "fn f(a: u8 " + "#[a] " * n + "z) {}"),
        ("label warnings", n => "#[verus_spec(ensures\n// guarantee a\n)]\nfn f() {}\n" * n), ("description", n => "verus! { fn f() ensures\n// guarantee a\n" + "//   d\n" * n + "x {} }"),
        ("labels", n => "verus! { fn f() ensures\n" + "// guarantee a\n" * n + "x {} }"), ("impl types", n => "fn f(" + "a: impl Tr + " * n + "{}"),
        ("entries", n => "verus! { fn f() ensures\n" + "f(a,\n// guarantee a\nb),\n" * n + "{} }"), ("literals", n => "fn f() { " + "S { a: " * 100 + "x " * n + " }"),
        ("invariant names", n => "verus! { struct_with_invariants!{ struct L { a: u64 } spec fn wf(&self) -> bool { invariant on a with (" + (0 until n).map("b" + _).mkString(", ") +
          ") forall |" + (0 until n).map("q" + _ + ": int").mkString(", ") + "| is (" + (0 until n).map("p" + _ + ": u64").mkString(", ") + ") { true } } } }"))) {
        val (small, large) = (ms(f(2000)), ms(f(32000)))
        assert(large < 64 * (small max 5.0), s"$name: $small ms, then $large ms for 16 times the input")
      }
      // a file of characters that are no tokens: bounded reports, all counted, in linear time
      val (idx, r) = parse("\u00a7" * 200000)
      assert(r.errors.size <= Z(10002) && idx.lexErrors == Z(200000))
    }

    * - {
      // nesting to the limit fits the default stack of a JVM thread (1 MB), for every recursive construct:
      // each is nested 400 times and closed, and must reach the limit
      val constructs = Vector(("(", ")"), ("[", "]"), ("{", "}"), ("if x {", "}"), ("match x { _ => ", "}"), ("|a| ", ""), ("&", ""), ("-", ""), ("S { a: ", "}"), ("f(", ")"),
        ("x[", "]"), ("while a { ", "}"), ("loop { ", "}"), ("return ", ""), ("a = ", ""), ("a.b(", ")"), ("let x: ", ";", "Vec<", ">"), ("let x: ", ";", "(", ",)"),
        ("let x: ", ";", "[", "]"), ("let x: ", ";", "A<B: C<", ">>"), ("let x: ", ";", "fn(", ")"), ("let x: ", ";", "<T as A<u8, ", ">>::B"), ("let x: ", ";", "spec_fn(", ")"),
        ("&&& ", ""), ("forall|x| ", ""), ("while a invariant (", ") { }"), ("const A: u8 = {", "};"), ("fn f() {", "}"), ("let ", " = y;", "P(", ")"), ("let ", " = y;", "(", ",)"),
        ("x as ", "", "fn() -> ", ""), ("a ==> ", ""), ("#[a] (", ")"), ("impl S { fn f() {", "} }"), ("const A: u8 = if x { ", "};"), ("use ", ";", "a::{", "}"),
        // the step 9 macros, with blocks and with expressions
        ("seq![", "]"), ("map![1 => ", "]"), ("calc! { (==) 1; { ", "} 2; }"), ("calc! { (==) ", "; { } 2; }", "(", ")"), ("assert_by_contradiction!(a, { ", "});"),
        ("open_atomic_invariant!(i => x => { ", "});"), ("open_atomic_update!(au, x => { ", "});"), ("atomic_with_ghost!(a => load(); ghost g => { ", "});"),
        ("atomic_with_ghost!(", " => load(); ghost g => { });", "(", ")"), ("assert_seqs_equal!(a, a, i => { ", "});"), ("assert_seqs_equal!(", ", a);", "(", ")")).map {
        case (o: Predef.String, c: Predef.String) => ("", "", o, c)
        case (p: Predef.String, q: Predef.String, o: Predef.String, c: Predef.String) => (p, q, o, c)
      }
      for ((p, q, o, c) <- constructs) {
        var result: Predef.String = "did not finish"
        val t = new Thread(null, () => {
          result = try {
            val (idx, _) = parse(s"verus! { fn f() { $p${o * 400}y${c * 400}$q } }")
            if (idx.regions.elements.exists(_.reason == String("nesting limit"))) "" else "did not reach the limit"
          } catch { case e: Throwable => e.toString }
        }, "nesting", 1024L * 1024L)
        t.start()
        t.join()
        assert(result == "", s"$p$o: $result")
      }
    }

    // ---------------------------------------------------------------- Phase 2

    /** the names visible in scope `id`, also those declared later in a block */
    def visible(idx: RustIndex, id: Z): Predef.Set[Predef.String] = {
      val scopes = idx.visibleScopes(id).elements.toSet
      idx.allBindings.elements.filter(b => scopes(b.scope)).map(_.name.value).toSet
    }

    /** the names visible at the first `at` in the source, in order */
    def seesAt(idx: RustIndex, at: Predef.String): Predef.String = {
      val src = text(idx, Span(0, idx.source.cis.size))
      visible(idx, idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id).toVector.sorted.mkString(" ")
    }

    * - {
      // step 1: every contract is kept with its owner, and each entry sees what Verus lets it see
      val contract = "requires\n// assume x\nexists|z: int| z == a, ensures forall|w: int| w > a"
      val body = "{ let c = |p: u8| -> (r: u8) requires p > 0 ensures p < 9 { p }; let l = 1;"
      val (idx, r) = parse(s"""verus! {
        |fn g(a: u8) -> (r: u8) $contract $body
        |  for i in 0..3 invariant_except_break i < 9, invariant
        |    // invariant inv
        |    i < 3, ensures a > 0 { while a > 1 invariant a > 2 { loop invariant a > 3 { } } } }
        |exec const K: u8 ensures K == 1 { 1 }
        |assume_specification[ h ](x: u8) requires x > 0;
        |}
        |#[verus_spec(r => $contract)] fn g2(a: u8) -> u8 { }
        |""".stripMargin)
      assert(!r.hasError && r.warnings.isEmpty, errs(r))
      def of(cs: ISZ[Clause]) = for (c <- cs.elements.toVector; e <- c.entries.elements)
        yield (c.context.name.value, text(idx, c.ownerSpan), c.keyword.value, text(idx, e.span), visible(idx, e.scope).toVector.sorted.mkString(" "))
      val g = fn(idx, "g")
      assert(of(g.clauses) == Vector(("Signature", "fn", "requires", "exists|z: int| z == a", "a"), ("Signature", "fn", "ensures", "forall|w: int| w > a", "a r")), of(g.clauses))
      // the `ensures` of a `for` do not see its pattern
      assert(of(g.innerClauses) == Vector(("Closure", "|", "requires", "p > 0", "a c l p"), ("Closure", "|", "ensures", "p < 9", "a c l p r"),
        ("For", "for", "invariant_except_break", "i < 9", "a c i l"), ("For", "for", "invariant", "i < 3", "a c i l"), ("For", "for", "ensures", "a > 0", "a c l"),
        ("While", "while", "invariant", "a > 2", "a c i l"), ("Loop", "loop", "invariant", "a > 3", "a c i l")), of(g.innerClauses))
      assert(g.innerClauses(3).entries(0).gumboOpt.map(_.id.value) == Some("inv"))
      // the attribute form gives the same contract, in the same scopes
      val g2 = fn(idx, "g2")
      def noForm(cs: ISZ[Clause]) = of(cs).map(c => (c._3, c._4, c._5))
      assert(noForm(g2.clauses) == noForm(g.clauses) && g2.clauses.elements.forall(_.form == SpecForm.Attribute) && gumboIds(g2, "requires") == Vector("x"))
      assert(of(idx.items(1).clauses) == Vector(("Constant", "const", "ensures", "K == 1", "")) && of(idx.items(2).clauses).map(_._5) == Vector("x"))
      // quantified variables are bound in both forms, and entries have trees
      assert(idx.allBindings.elements.filter(_.kind == BindingKind.Quantifier).map(_.name.value) == Vector("z", "w", "z", "w"))
      assert((g.clauses ++ g.innerClauses ++ g2.clauses).elements.forall(_.entries.elements.forall(_.nodeOpt.nonEmpty.value)))
      // the innermost artifact at an offset in a closure's contract, and in an attribute
      val src = idx.source.text(Span(0, idx.source.cis.size)).value
      val at = idx.symbolAt(Z(src.indexOf("p > 0"))).get
      assert(at.kind == RustArtifactKind.ClauseEntry && text(idx, at.entryOpt.get.span) == "p > 0" && at.clauseOpt.get.context == ClauseContext.Closure)
      val at2 = idx.symbolAt(Z(src.lastIndexOf("== a"))).get
      assert(at2.item.name.value == "g2" && visible(idx, at2.scopeOpt.get.id) == Predef.Set("a", "z"))
    }

    * - {
      // step 2: what a contract or proof holds that is not parsed yet is a recorded region (step 8 parses `proof!`, step 9
      // `calc!` and `seq!`)
      val (idx, r) = parse(
        """verus! {
          |proof fn f(x: int) requires x > 0 recommends x > 1 via g decreases x when x > 0 via h opens_invariants none, no_unwind
          |{ calc! { (==) x; { } x; } let s = seq![1, 2]; assert(forall|i: int| #[trigger] s[i] == 0 && #[verifier::x] a); other!(a); }
          |}
          |#[verus_spec(ensures true)] fn e() { proof! { lemma(); } set![1]; }
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      val got = idx.regions.elements.filter(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque).map(_.reason.value).toVector
      assert(got == Vector("expression attribute"), got)
    }

    /** an expression tree as `Kind(children)`, with the text of leaves */
    def tree(idx: RustIndex, n: SyntaxNode[RustNodeKind.Type]): Predef.String =
      if (n.children.isEmpty) (if (n.kind == RustNodeKind.PathExpr || n.kind == RustNodeKind.Literal || n.kind == RustNodeKind.PatIdent) text(idx, n.span) else n.kind.name.value)
      else n.children.elements.map(tree(idx, _)).mkString(s"${n.kind.name.value}(", " ", ")")

    /** the statements of `proof fn f() { src }` */
    def stmts(src: Predef.String): (Vector[Predef.String], RustIndex, Reporter) = {
      val (idx, r) = parse(s"verus! { proof fn f() { $src } }")
      (body(idx, "f").children.elements.map(c => tree(idx, c)).toVector, idx, r)
    }

    * - {
      // step 3: Verus statements and expressions
      val (got, idx, r) = stmts(
        """assert(a); assert(a) by { b(); } assert(a) by(bit_vector) requires b, c; assert(a) by (nonlinear_arith) requires b { c }
          |assert forall|x: int, y| #![trigger g(x), h(y)] #![auto] a implies b by { c } assume(a); reveal(f); reveal_with_fuel(m::g::<T>, 2); hide(h);
          |assert(forall|i: int| #![trigger s[i]] #[trigger] t(i) == 1); a is V; a !is V; a has b; *final(x) == 1; a->0; x@ = 1;
          |g(1) atomically |u| { h(u) }; x.g(2) atomically loop |u,| -> (q: T) invariant q, ensures u { };
          |match x { A => assert(b) by { } C => assert(d), }
          |let z = a matches P(v) ==> v ==> b || c;
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      val want = Vector("ExprStmt(Assert(a))", "ExprStmt(Assert(a Block(ExprStmt(Call(b)))))", "ExprStmt(Assert(a))", "ExprStmt(Assert(a Block(ExprStmt(c))))",
        "ExprStmt(AssertForall(Trigger(Call(g x) Call(h y)) Trigger a b Block(ExprStmt(c))))", "ExprStmt(Assume(a))", "ExprStmt(Reveal(f))", "ExprStmt(Reveal(m::g::<T> 2))",
        "ExprStmt(Reveal(h))", "ExprStmt(Assert(Quantifier(Closure(Trigger(Index(s i)) Binary(Trigger(Call(t i)) 1)))))", "ExprStmt(Is(a V))", "ExprStmt(Is(a V))",
        "ExprStmt(Has(a b))", "ExprStmt(Binary(Unary(Final(x)) 1))", "ExprStmt(Field(a))", "ExprStmt(Assign(View(x) 1))", "ExprStmt(Call(g 1 Atomically(Block(ExprStmt(Call(h u))))))",
        "ExprStmt(MethodCall(x 2 Atomically(Block)))")
      for ((g, w) <- got.zip(want)) assert(g == w)
      assert(got.size == want.size + 2 && got.last == "LetStmt(z Matches(a PatTupleStruct(v) Binary(v Binary(b c))))", got.last)
      val f = fn(idx, "f")
      assert(f.innerClauses.elements.map(c => (c.context.name.value, c.keyword.value, c.entries.size.toInt)).toVector ==
        Vector(("Assert", "requires", 2), ("Assert", "requires", 1), ("Atomically", "invariant", 1), ("Atomically", "ensures", 1)))
      assert(idx.locals(String("f")).elements.map(b => (b.name.value, b.kind.name.value)).toVector == Vector(("x", "Quantifier"), ("y", "Quantifier"), ("i", "Quantifier"),
        ("u", "UpdateFn"), ("u", "UpdateFn"), ("q", "AtomicUpdate"), ("A", "MatchArm"), ("C", "MatchArm"), ("v", "Matches"), ("z", "Let")), idx.locals(String("f")))
    }

    * - {
      // what sees the names of a `matches` pattern: the rest of `==>`, of `&&`, or of a list of bullets
      val (idx, r) = parse("verus! { spec fn f() -> bool { &&& a matches P(x) ==> g1(x) &&& h1 &&& b matches Q(y) &&& g2(y) &&& g3(y) } spec fn g() -> bool { c matches R(z) && g4(z) || h2 } }")
      assert(!r.hasError, errs(r))
      val src = text(idx, Span(0, idx.source.cis.size))
      def sees(at: Predef.String) = visible(idx, idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id)
      assert(sees("g1") == Predef.Set("x") && sees("h1").isEmpty && sees("g2") == Predef.Set("y") && sees("g3") == Predef.Set("y") && sees("g4") == Predef.Set("z") && sees("h2").isEmpty)
      // an assertion's proof sees the variables of its `forall`, and nothing after it does
      val (idx2, _) = parse("verus! { proof fn f() { assert forall|x: int| a implies b(x) by { c(x); } d(); } }")
      val src2 = text(idx2, Span(0, idx2.source.cis.size))
      def sees2(at: Predef.String) = visible(idx2, idx2.symbolAt(Z(src2.indexOf(at))).get.scopeOpt.get.id)
      assert(sees2("b(x)") == Predef.Set("x") && sees2("c(x)") == Predef.Set("x") && sees2("d()").isEmpty)
    }

    * - {
      // precedence, loosest to tightest: for each two neighbors, the tighter one is the operand
      val levels = Vector("=", "..", "<==>", "<==", "==>", "||", "&&", "=~~=", "|", "^", "&", "<<", "+", "*")
      for ((lo, hi) <- levels.zip(levels.tail)) {
        val node = if (lo == "=") "Assign" else if (lo == "..") "Range" else "Binary"
        val inner = if (hi == "..") "Range" else "Binary"
        val (after, _, r1) = stmts(s"a $lo b $hi c;")
        val (before, _, r2) = stmts(s"a $hi b $lo c;")
        assert(!r1.hasError && after == Vector(s"ExprStmt($node(a $inner(b c)))"), s"a $lo b $hi c: $after ${errs(r1)}")
        // (a range is the operand of nothing, and an assignment's target is read first)
        if (hi != "..") assert(!r2.hasError && before == Vector(s"ExprStmt($node($inner(a b) c))"), s"a $hi b $lo c: $before ${errs(r2)}")
      }
      for ((src, want) <- Vector(("a * b as T;", "Binary(a Cast(b Type))"), ("a as T is V;", "Is(Cast(a Type) V)"), ("a + b is V;", "Binary(a Is(b V))"), ("-a is V;", "Is(Unary(a) V)"),
        ("a has b + c;", "Binary(Has(a b) c)"), ("a ==> b ==> c;", "Binary(a Binary(b c))"), ("a <== b <== c;", "Binary(Binary(a b) c)"), ("0 <= i < n;", "Binary(Binary(0 i) n)"),
        ("a === b !== c;", "Binary(Binary(a b) c)"), ("(a !~~= b);", "Paren(Binary(a b))"), ("forall|x| a ==> b;", "Quantifier(Closure(Binary(a b)))"), ("!a ==> b@.c;", "Binary(Unary(a) Field(View(b)))"))) {
        val (got, _, r) = stmts(src)
        assert(!r.hasError && got == Vector(s"ExprStmt($want)"), s"$src: $got ${errs(r)}")
      }
    }

    * - {
      // what Verus rejects is diagnosed, and the statement after it survives
      for (bad <- Vector("assert(a) requires b;", "assert(a) by;", "assert(a) by requires b { }", "assert(a, b);", "assert();", "assume(a, b);", "assert forall|x| a;", "assert forall a by { }", "assert forall|tracked x| a by { }",
        "assert forall|x| a by;", "reveal();", "reveal(f, 3);", "reveal_with_fuel(f, 1, 2);", "a is P::Q;", "a is;", "a is P(x);", "a <==> b <==> c;", "(&&& a &&& b);", "&&& a &&& (b matches P &&& c);",
        "forall|x| #![foo] a;", "forall|x| #[trigger(x)] a;", "g() atomically { };", "g() atomically |u| invariant a { };", "g() atomically |u| ;", "a matches;")) {
        val (got, idx, r) = stmts(s"$bad let after = 1;")
        assert(r.hasError && idx.locals(String("f")).elements.exists(_.name.value == "after"), s"$bad: $got")
      }
    }

    * - {
      // HotSpot interprets a method of more than 8000 bytes of bytecode forever (HugeMethodLimit), so one that
      // runs for every token or operand must stay below that; nothing else shows when it does not
      def u2(b: Array[Byte], i: Int) = ((b(i) & 0xff) << 8) | (b(i + 1) & 0xff)
      def u4(b: Array[Byte], i: Int) = (u2(b, i) << 16) | u2(b, i + 2)
      /** name and code size of each method in a class file */
      def codeSizes(b: Array[Byte]): Vector[(Predef.String, Int)] = {
        var i = 10
        val utf = scala.collection.mutable.HashMap[Int, Predef.String]()
        var c = 1
        while (c < u2(b, 8)) {
          b(i).toInt match {
            case 1 => utf(c) = new Predef.String(b, i + 3, u2(b, i + 1), "UTF-8"); i += 3 + u2(b, i + 1)
            case 5 | 6 => i += 9; c += 1
            case 7 | 8 | 16 | 19 | 20 => i += 3
            case 15 => i += 4
            case _ => i += 5
          }
          c += 1
        }
        i += 6
        i += 2 + 2 * u2(b, i)
        val r = scala.collection.mutable.ArrayBuffer[(Predef.String, Int)]()
        for (isMethod <- Vector(false, true)) {
          val n = u2(b, i)
          i += 2
          for (_ <- 0 until n) {
            val name = utf(u2(b, i + 2))
            val attrs = u2(b, i + 6)
            i += 8
            for (_ <- 0 until attrs) {
              if (isMethod && utf(u2(b, i)) == "Code") r += ((name, u4(b, i + 10)))
              i += 6 + u4(b, i + 2)
            }
          }
        }
        r.toVector
      }
      for (cls <- Vector("RustBodyParser", "RustBodyParser$", "RustItemParser", "RustItemParser$", "RustStream", "RustStream$", "RustLexer$", "RustIndex")) {
        val in = classOf[RustIndex].getResourceAsStream(s"$cls.class")
        val sizes = try codeSizes(in.readAllBytes()) finally in.close()
        assert(sizes.nonEmpty && sizes.forall(_._2 < 7500), s"$cls: ${sizes.filter(_._2 >= 7500)}")
      }
    }

    * - {
      // step 4: return names are visible in `ensures` only, also for closures and in the attribute form
      val (idx, r) = parse("""verus! {
        |fn f(a: u8) -> (tracked r: u8) requires q0 ensures q1, default_ensures q2, returns q3 { let c = proof_fn[Once, Copy] |tracked (x, y): (A, B), z: C| -> (o: u8) requires q4 ensures q5 { q6 }; q7 }
        |assume_specification[ h ](b: u8) -> ((m, n): (A, B)) requires q8 ensures q9;
        |}
        |#[verus_spec(s => requires t0, ensures t1)] fn g(d: u8) -> u8 { t2 }
        |#[verus_spec(s: u8 => ensures t3)] fn h(e: u8) -> u8 { 1 }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      val src = text(idx, Span(0, idx.source.cis.size))
      def sees(at: Predef.String) = visible(idx, idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id).toVector.sorted.mkString(" ")
      for ((at, want) <- Vector(("q0", "a"), ("q1", "a r"), ("q2", "a r"), ("q3", "a"), ("q4", "a c x y z"), ("q5", "a c o x y z"), ("q6", "a c x y z"), ("q7", "a c"), ("q8", "b"), ("q9", "b m n"),
        ("t0", "d"), ("t1", "d s"), ("t2", "d"), ("t3", "e s"))) assert(sees(at) == want, s"$at: ${sees(at)}")
      val bs = idx.allBindings.elements.map(b => (b.name.value, b.kind.name.value, b.mode.value)).toVector
      assert(Vector(("r", "Return", "tracked"), ("x", "ClosureParam", "tracked"), ("y", "ClosureParam", "tracked"), ("z", "ClosureParam", ""), ("o", "Return", ""), ("m", "Return", "")).forall(bs.contains), bs)
      // a proof closure is marked, with its options
      val clo = body(idx, "f").children(0).children(1)
      assert(clo.kind == RustNodeKind.Closure && clo.children(0).kind == RustNodeKind.ProofFn && text(idx, clo.children(0).span) == "proof_fn[Once, Copy]")
    }

    * - {
      // function-value types and closures: what Verus accepts, in its parser or in the macros after it
      for (ok <- Vector("spec_fn()", "spec_fn(x: u8, u8,) -> bool", "FnSpec(A)", "proof_fn()", "proof_fn<'a>(A)", "proof_fn<T>(tracked A) -> tracked B", "proof_fn<'a, T>(x: A, tracked y: B)",
        "proof_fn[](A)", "proof_fn[Once](A)", "proof_fn[Mut, Copy, Send, Sync, ReqEns<F<A, B>>,](A)", "for<'a> fn(&'a u8, ...) -> u8", "fn(a: u8) -> proof_fn() -> tracked A")) {
        val (_, r) = parse(s"verus! { axiom fn f(x: $ok) -> $ok; }")
        assert(!r.hasError, s"$ok: ${errs(r)}")
      }
      for (bad <- Vector("spec_fn", "spec_fn(tracked A)", "spec_fn(tracked x: A)", "spec_fn(A, ...)", "spec_fn(A) -> tracked B", "spec_fn(A) -> (r: B)", "for<'a> spec_fn(&'a A)", "proof_fn<A, B>(A)",
        "proof_fn<T, 'a>(A)", "proof_fn<T>[Once](A)", "proof_fn[Once, Mut](A)", "proof_fn[Copy, Copy](A)", "proof_fn[Foo](A)", "proof_fn[a::Once](A)", "proof_fn[ReqEns](A)", "proof_fn[ReqEns<A, B>](A)",
        "proof_fn[,](A)", "proof_fn(A) -> (r: B)", "for<'a> proof_fn(&'a A)", "fn(A) -> (r: B)", "fn(A) -> tracked B", "F<dyn Fn(A) -> tracked B>")) {
        val (idx, r) = parse(s"verus! { axiom fn f(x: $bad, y: u8); fn next() {} }")
        assert(r.hasError, s"accepted: $bad")
        assert(idx.parameters(String("f")).elements.map(_.name.value) == Vector("x", "y") && idx.fnsByPath(String("next")).size == 1, bad)
      }
      // (in proof code, as here, a closure that is not `proof_fn` has no `tracked` arguments: Verus at the pin)
      for (ok <- Vector("forall|tracked x| x", "proof_fn |tracked #[a] x: A, y| x", "move proof_fn[Mut] |x| -> tracked A { x }", "proof_fn[ReqEns<A>] |x| x", "|x| ensures a, b { x }", "|ghost| ghost", "async move || x")) {
        val (_, _, r) = stmts(s"let c = $ok;")
        assert(!r.hasError, s"$ok: ${errs(r)}")
      }
      for (bad <- Vector("|tracked x| x", "|ghost x| x", "proof_fn |#[a] tracked x| x", "|x| -> tracked A { x }", "proof_fn[ReqEns<A>] |x| requires a { x }", "proof_fn[Foo] |x| x", "|x| requires a x")) {
        val (_, idx, r) = stmts(s"let c = $bad; let after = 1;")
        assert(r.hasError && idx.locals(String("f")).elements.exists(_.name.value == "after"), bad)
      }
      // `ghost` and `tracked` are no patterns
      for (bad <- Vector("let (ghost a, b) = c;", "let S { tracked x } = c;", "match c { tracked x => 1 }")) assert(stmts(bad)._3.hasError, bad)
      for (ok <- Vector("let ghost (a, b) = c;", "let tracked S { x } = c;", "let (Ghost(a), Tracked(b)) = c;")) assert(!stmts(ok)._3.hasError, ok)
    }

    /** each clause of `cs` as `keyword: entries | part entry`, with the attributes of entries and group triggers */
    def clauseText(idx: RustIndex, cs: ISZ[Clause]): Vector[Predef.String] = {
      def e(x: ClauseEntry) = x.attrs.elements.map(a => s"<${a.path.value}>").mkString + text(idx, x.span)
      cs.elements.toVector.map(c => c.keyword.value + (if (c.triggers.isEmpty) "" else s"(${c.triggers.size} triggers)") + ": " + c.entries.elements.map(e).mkString(" ; ") +
        c.parts.elements.map(q => s" | ${q.keyword.value} ${e(q.entry)}").mkString)
    }

    * - {
      // step 5: every clause of a function with its parts, the same in both forms
      val contract = "by(nonlinear_arith) with x: A, tracked Tracked(y): Tracked<B>, -> z: C, w: D requires a, { b }, c recommends d, via e ensures #![trigger f(x)] #![auto] #![verifier::proof_note(\"n\")] f(x) == z, " +
        "#[verifier::custom_err(\"m\")] g default_ensures h returns i decreases j, k when l via m opens_invariants any / [n, o], no_unwind when p"
      val want = Vector("by: nonlinear_arith", "with: x: A ; Tracked(y): Tracked<B> | -> z: C | -> w: D", "requires: a ; { b } ; c", "recommends: d | via e", "ensures(2 triggers): <verifier::proof_note>f(x) == z ; <verifier::custom_err>g",
        "default_ensures: h", "returns: i", "decreases: j ; k | when l | via m", "opens_invariants: any / [n, o]", "no_unwind:  | when p")
      for (src <- Vector(s"verus! { fn t(q: u8) -> (r: u8) $contract { } }", s"#[verus_spec(r => $contract)] fn t(q: u8) -> u8 { }")) {
        val (idx, r) = parse(src)
        assert(!r.hasError, s"$src: ${errs(r)}")
        // (the mode of an input is not part of its pattern)
        assert(clauseText(idx, fn(idx, "t").clauses).map(_.replace("tracked Tracked", "Tracked")) == want, clauseText(idx, fn(idx, "t").clauses))
        def sees(at: Predef.String) = visible(idx, idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id).toVector.sorted.mkString(" ")
        // (Verus ignores `with` in the macro form, so its names are visible nowhere there)
        assert(Vector("a, {", "f(x) ==", "g default", "i decr", "p").map(a => sees(if (a == "p") "p" + (if (src.startsWith("verus")) " { }" else ")]") else a)) ==
          (if (src.startsWith("verus")) Vector("q", "q r", "q r", "q", "q") else Vector("q x y", "q r w x y z", "q r w x y z", "q x y", "q x y")))
        assert(idx.regions.isEmpty)
      }
    }

    * - {
      // atomic specs (inventory §4.B): clauses, and what each part sees
      val (idx, r) = parse("""verus! { fn t(q: u8) -> (r: u8)
        |atomically (au) { type P, (a: A, b: B) -> (c: C), requires q0, ensures q1 outer_mask any, inner_mask [m], }, requires q2 ensures q3 { q4 }
        |fn u() atomically (au) { } ensures q5 { } }""".stripMargin)
      assert(!r.hasError, errs(r))
      val t = fn(idx, "t")
      assert(clauseText(idx, t.clauses) == Vector("atomically: au | type P | ( a: A | ( b: B | -> c: C", "requires: q2", "ensures: q3"))
      assert(clauseText(idx, t.innerClauses) == Vector("requires: q0", "ensures: q1", "outer_mask: any", "inner_mask: [m]") && t.innerClauses.elements.forall(_.context == ClauseContext.AtomicSpec))
      val src = text(idx, Span(0, idx.source.cis.size))
      def sees(at: Predef.String) = visible(idx, idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id).toVector.sorted.mkString(" ")
      // (the clauses in the block become methods of a predicate, which get the parameters and permissions only)
      for ((at, want) <- Vector(("q0", "a b q"), ("q1", "a b c q"), ("any", "q"), ("[m]", "q"), ("q2", "au q"), ("q3", "a au b c q r"), ("q4", "au q"), ("q5", "au"))) assert(sees(at) == want, s"$at: ${sees(at)}")
    }

    * - {
      // the order of clauses and what each owner may have (inventory §4.B-§4.E); a clause in the wrong place is
      // diagnosed and still recorded, and what follows the contract survives
      val idx0 = fn(stmts("assert(a) by(bit_vector) requires b; let c = |x| requires d { }; loop decreases e { }")._2, "f")
      def has(src: Predef.String): (Predef.Set[Predef.String], Boolean, RustIndex) = {
        val (idx, r) = parse(s"verus! { $src fn next() { } }")
        ((for (i <- idx.allItems.elements; c <- i.clauses.elements ++ i.innerClauses.elements) yield c.keyword.value).toSet, r.hasError.value, idx)
      }
      val fns = Vector("by(bit_vector)", "with x: A", "atomically (u) { }", "requires a", "recommends a", "ensures a", "default_ensures a", "returns a", "decreases a", "opens_invariants any", "no_unwind")
      val loops = Vector("invariant_except_break a", "invariant a", "invariant_ensures a", "ensures a", "decreases a")
      for ((order, pre, post) <- Vector((fns, "fn t()", "{ }"), (loops, "fn t() { while x", "{ } }"), (loops, "fn t() { loop", "{ } }"), (loops.filter(!_.startsWith("invariant_ensures")), "fn t() { for x in y", "{ } }"),
        (Vector("requires a", "ensures a"), "fn t() { let c = |x|", "{ }; }"), (Vector("requires a", "ensures a", "default_ensures a", "returns a", "opens_invariants any", "no_unwind"), "assume_specification[ t ]()", ";"));
           i <- order.indices; j <- order.indices if i != j) {
        val (ks, bad, idx) = has(s"$pre ${order(i)} ${order(j)} $post")
        assert(bad == (i > j), s"$pre ${order(i)} ${order(j)}")
        assert(Vector(i, j).forall(k => ks(order(k).takeWhile(c => c != ' ' && c != '('))) && idx.fnsByPath(String("next")).size == 1, s"$pre ${order(i)} ${order(j)}: $ks")
      }
      for ((ok, src) <- Vector((false, "fn t() invariant a { }"), (false, "fn t() { for x in y invariant_ensures a { } }"), (false, "fn t() { let c = |x| decreases a { }; }"), (false, "fn t() { loop requires a { } }"),
        (false, "const C: u8 requires a { 1 }"), (true, "exec const C: u8 ensures a { 1 }"), (false, "const C: u8 ensures a { 1 }"), (false, "assume_specification[ t ]() recommends a;"), (false, "fn t() requires a requires b { }"), (false, "fn t() decreases a via b when c { }"),
        (false, "fn t() recommends a when b { }"), (false, "fn t() { while x decreases a when b { } }"), (false, "fn t() no_unwind a { }"), (false, "fn t() opens_invariants { }"), (false, "fn t() opens_invariants a, b { }"),
        (true, "fn t() opens_invariants if a { [b] } else { c } { }"), (false, "fn t() by { }"), (false, "fn t() by(a, b) { }"), (false, "fn t() with x { }"), (false, "fn t() { while a ensures #![auto] b { } }"),
        (false, "fn t() atomically (u) requires a { }"), (false, "fn t() atomically (u) { type P (a: A) } { }"), (false, "fn t() atomically (u) { -> (a: A) } { }"), (false, "fn t() atomically (u) { ensures a requires b } { }"),
        (false, "fn t() atomically (u) { recommends a } { }"), (true, "fn t() decreases a, b via f { }"), (true, "fn t() requires { }"), (false, "fn t(when: u8, via: u8) requires when > via { }"), (true, "fn t(with: u8, by: u8) requires with > by { }"))) {
        val (_, bad, idx) = has(src)
        assert(bad != ok, src)
        assert(idx.fnsByPath(String("next")).size == 1, src)
      }
      // assertions and closures keep their clauses too
      assert(idx0.innerClauses.elements.map(c => (c.context.name.value, c.keyword.value)).toVector == Vector(("Assert", "requires"), ("Closure", "requires"), ("Loop", "decreases")))
    }

    /** clauses as `keyword: entry #id; …`, of the contract and then of those inside it */
    def labelled(i: RustItem, idx: RustIndex): Vector[Predef.String] =
      (i.clauses.elements ++ i.innerClauses.elements).toVector.map(c => s"${c.keyword.value}: " + c.entries.elements.map(e =>
        text(idx, e.span).replaceAll("\\s*// [^\n]*\n\\s*", " ").trim + e.gumboOpt.map(g => s" #${g.id.value}").getOrElse("")).mkString("; "))

    * - {
      // an operand, a type, or a comma that is missing costs neither the next clause nor its ids
      for ((src, want) <- Vector(
        ("fn f() requires a ==>\n ensures\n // guarantee g\n b,\n // guarantee h\n c { }", Vector("requires: a ==>", "ensures: b #g; c #h")),
        ("fn f() ->\n requires\n // assume a\n a, ensures c { }", Vector("requires: a #a", "ensures: c")),
        ("fn f() with x:\n requires\n // assume a\n a > 0 { }", Vector("with: x:", "requires: a > 0 #a")),
        ("fn f<T>() where T\n requires\n // assume a\n a { }", Vector("requires: a #a")),
        ("fn f() requires f.requires((x,)), y == 1\n // guarantee b\n z { }", Vector("requires: f.requires((x,)); y == 1; z #b")),
        ("fn f() atomically (au) { P, (a: A) -> (c: C), requires\n // assume a1\n x, ensures y } ensures z { }", Vector("atomically: au", "ensures: z", "requires: x #a1", "ensures: y")),
        ("fn f() atomically (au) { requires q0, { q1 }, ensures b } { }", Vector("atomically: au", "requires: q0; { q1 }", "ensures: b")),
        ("fn f() atomically (au) { (a A) -> (c: C), requires b +, ensures\n // guarantee d\n d } ensures z { }", Vector("atomically: au", "ensures: z", "requires: b +", "ensures: d #d")),
        ("fn f() { let mut i = 0\n while i < n invariant\n // invariant inv\n i <= n, { s1(); }\n assert(a) by { s2(); }\n s3(); }", Vector("invariant: i <= n #inv")),
        ("proof fn f() { assert(a) by(bit_vector) requires b,\n let z = 1; loop invariant c { } }", Vector("requires: b", "invariant: c")),
        ("fn f() requires\n // assume a\n let a, b let, ensures\n // guarantee c\n c { }", Vector("requires: let a #a; b let", "ensures: c #c")),
        ("fn f() { for v in it: 0..id n invariant\n // invariant c\n a { } loop x y decreases b { } }", Vector("invariant: a #c", "decreases: b")),
        ("fn f() { while x invariant a b) c decreases\n // invariant d\n e { } }", Vector("invariant: a b; c", "decreases: e #d")),
        ("fn f() { while x invariant { a } { b(); } }", Vector("invariant: { a }")),
        ("exec const C: u8 ensures C > 1 = 1;", Vector("ensures: C > 1")))) {
        val (idx, r) = parse(s"verus! { $src fn next() { } }")
        assert(r.hasError, s"accepted: $src")
        assert(labelled(idx.allItems(0), idx) == want, s"$src: ${labelled(idx.allItems(0), idx)}")
        assert(idx.fnsByPath(String("next")).size == 1, src)
      }
    }

    * - {
      // GUMBO ids (§5.4) with the constructs of contracts: an id belongs to the innermost entry around it
      for ((src, want) <- Vector(
        ("fn f() ensures forall|x| (|y: u8| -> (r: u8) requires\n // assume inner\n a ensures b { y })(x) { }", Vector("ensures: forall|x| (|y: u8| -> (r: u8) requires a ensures b { y })(x)", "requires: a #inner", "ensures: b")),
        ("fn f() ensures ({ proof fn g() requires\n // assume x\n a { } b }), c { }", Vector("ensures: ({ proof fn g() requires a { } b }); c")),
        ("fn f() ensures\n // guarantee g\n #![trigger a]\n a { }", Vector("ensures: a #g")),
        ("fn f() ensures #![trigger a]\n // guarantee g\n a { }", Vector("ensures: a #g")),
        ("fn f() requires f(a,\n // assume x\n b), d { }", Vector("requires: f(a, b) #x; d")),
        ("fn f() requires forall|i: int| #![trigger f(i)]\n // assume s\n 0 <= i { }", Vector("requires: forall|i: int| #![trigger f(i)] 0 <= i #s")),
        ("fn f() atomically (u) { requires\n // assume x\n a, ensures\n // guarantee y\n b } ensures\n // guarantee z\n c { }", Vector("atomically: u", "ensures: c #z", "requires: a #x", "ensures: b #y")))) {
        val (idx, r) = parse(s"verus! { $src }")
        assert(!r.hasError && r.warnings.isEmpty, s"$src: ${errs(r)} ${r.warnings}")
        assert(labelled(idx.allItems(0), idx) == want, s"$src: ${labelled(idx.allItems(0), idx)}")
      }
      // one that labels nothing is reported, and a comment outside of contracts is none
      for ((src, n) <- Vector(("spec fn f() decreases n\n // case split\n when n >= 0 { }", 1), ("fn f() requires a\n // assume b\n { }", 1), ("fn f() {\n // case split\n a(); }", 0),
        ("proof fn f() { assert(a) by(bit_vector) requires\n // assume b\n { } }", 1), ("fn f() { while a invariant b\n // case c\n { } }", 1), ("fn f() requires |x| requires\n // assume b\n c { d } { }", 0))) {
        val (_, r) = parse(s"verus! { $src }")
        assert(!r.hasError && r.warnings.size == Z(n), s"$src: ${errs(r)} ${r.warnings}")
      }
    }

    * - {
      // what the parts of contracts see, and what loops see
      val (idx, r) = parse("""verus! {
        |fn f(p: u8) -> (r: u8) ensures #![verifier::proof_note("n")] #![trigger half(q0)] q1 { }
        |fn g(x: u8) { for x in it: q2(x) invariant q3 ensures q4 { q5 } }
        |}
        |#[verus_spec((a, b) => with i: A -> o: B requires q6, ensures q7)] fn h() -> (u8, u8) { q8 }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      for ((at, want) <- Vector(("q0", "p r"), ("q1", "p r"), ("q2", "x"), ("q3", "it x"), ("q4", "it x"), ("q5", "it x"), ("q6", "i"), ("q7", "a b i o"), ("q8", "i"))) assert(seesAt(idx, at) == want, s"$at: ${seesAt(idx, at)}")
      // the `x` at q2 and q4 is the parameter, that at q3 and q5 the loop's
      def kindOfX(at: Predef.String) = {
        val ids = idx.visibleScopes(idx.symbolAt(Z(text(idx, Span(0, idx.source.cis.size)).indexOf(at))).get.scopeOpt.get.id).elements
        ids.iterator.flatMap(s => idx.allBindings.elements.filter(b => b.scope == s && b.name == String("x"))).next().kind.name.value
      }
      assert(Vector("q2", "q3", "q4", "q5").map(kindOfX) == Vector("Param", "For", "Param", "For"))
      assert(idx.erasedArguments(String("h")).elements.map(b => (b.name.value, b.kind.name.value)).toVector == Vector(("i", "WithInput"), ("o", "WithOutput")))
      // the mode and type of an argument of `with`
      val (idx2, _) = parse("verus! { fn f() with tracked x: Tracked<A>, y: B { } }")
      assert(fn(idx2, "f").clauses(0).entries.elements.map(e => (e.mode.value, e.typeText.value)).toVector == Vector(("tracked", "Tracked<A>"), ("", "B")))
    }

    * - {
      // what Verus takes as a name or an operand where a contract could go on, and what it rejects
      for (ok <- Vector("fn f() { let a = |by| by + 1; let b = |x| invariant(x); }", "proof fn f() { assert forall || a by { } }", "fn f() opens_invariants { a } { }", "fn f(with: u8) requires with > 1 { }",
        "fn f() -> (tracked (Tracked(r)): T) { }", "fn f() opens_invariants any / [a] { }", "exec const C: u8 ensures C > 1 { 1 }", "fn f() where T: { }",
        "fn f() with (a, b): T { }", "fn f(with: F) requires with(a) { }", "fn f() ensures #[a::b(c)] d, #![verifier::e] g { }")) {
        val (_, r) = parse(s"verus! { $ok }")
        assert(!r.hasError, s"$ok: ${errs(r)}")
      }
      for (bad <- Vector("fn f() -> (Tracked(r): T) { }", "fn f() -> (mut r: T) { }", "fn f() -> (_: T) { }", "fn f() { let tracked = 1; }", "fn f() opens_invariants any / b { }", "proof fn f() { reveal(f(x)); }",
        "proof fn f() { assert(a,); }", "exec const C: u8 ensures C > 1;", "fn f() ensures #![, g(x)] a { }", "fn f() ensures #[b c] a { }", "fn f() with x: A -> tracked y: B { }")) {
        val (idx, r) = parse(s"verus! { $bad fn next() { } }")
        assert(r.hasError, s"accepted: $bad")
        assert(idx.fnsByPath(String("next")).size == 1, bad)
      }
      assert(parse("#[verus_spec(r: Vec<u8> => ensures a)] fn f() -> Vec<u8> { }")._2.hasError)
    }

    * - {
      // contracts in attributes are read wherever they are (step 8), also in `cfg_attr`
      val (idx, r) = parse("""fn f() { #[verus_spec(invariant a)] while x { } #[verus_spec(with b)] let y = h(1); #[cfg_attr(v, verus_spec(invariant a))] loop { } g(#[verus_spec(requires c)] |z: u8| -> u8 { z }); match w { _ => 1 } }
        |#[cfg_attr(v, verus_spec(ensures a))] fn k() { }
        |#[vstd::prelude::verus_spec(ensures a)] fn l() { }
        |verus! { broadcast group g { a, b } assume_specification[ h::<T> ](x: u8); }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(!idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque), idx.regions)
      assert(fn(idx, "f").innerClauses.elements.map(c => s"${c.context.name.value} ${c.keyword.value} ${c.form.name.value}").toVector ==
        Vector("While invariant Attribute", "Call with Attribute", "Loop invariant Attribute", "Closure requires Attribute"), fn(idx, "f").innerClauses)
      assert(Vector("k", "l").forall(fn(idx, _).clauses.size == Z(1)))
    }

    * - {
      // Phase 2 grid: one-token edits of a source with every construct of contracts. An id that is lost, moved to
      // another owner, clause, or entry, or on two entries needs an error or a warning in the edited item; an edit of no bracket changes
      // nothing in the other items; and without a label, only its entry changes.
      val src =
        """verus! {
          |fn f(q: u8) -> (r: u8)
          |  by(bit_vector) with x: A, Tracked(y): Tracked<B> -> z: C
          |  atomically (au) { type P, (a: A, b: B) -> (c: C), requires
          |    // assume a1
          |    q0, 
          |    // assume a2
          |    q1 ensures
          |    // guarantee a3
          |    q2, outer_mask any, inner_mask [m, n], }
          |  requires
          |    // assume b1
          |    q3,
          |    // assume b2
          |    ({ q4 })
          |  recommends q5 via w
          |  ensures #![trigger f(x)]
          |    // guarantee b3
          |    q6 matches Some(s) ==> s,
          |    // guarantee b4
          |    forall|i: int| 0 <= i ==> #[trigger] q7[i],
          |  decreases q8, q9 when d via e
          |  opens_invariants any / [o]
          |  no_unwind when u
          |{ s1(); }
          |fn g() {
          |  s2();
          |  assert(t) by(bit_vector) requires
          |    // assume c1
          |    t1 { s3(); }
          |  assert(t2) by { s4(); }
          |  assert forall|j: int| t3 implies t4 by { s5(); }
          |  reveal_with_fuel(h, 3); hide(h);
          |  let k = l(t5) atomically loop |up| -> (rr: T) invariant
          |    // invariant c2
          |    t6, ensures t7 { s6(); };
          |  proof { let c = proof_fn[Once] |tracked v: V| -> tracked U requires
          |    // assume c3
          |    t8, ensures t9 { s7() }; }
          |  for v in it: 0..n invariant
          |    // invariant c4
          |    v is A, { s8(); }
          |  calc! { (==) a; { s11(); } b; }
          |  assert_seqs_equal!(a, b, i => { s12(); });
          |  open_atomic_invariant!(i => x => { s13(); });
          |  s9();
          |}
          |exec const K: u8 ensures K > 1 { 1 }
          |assume_specification[ m::n ](x: T) -> (rs: T) requires
          |  // assume d1
          |  x1 ensures x2;
          |proof fn h() ensures
          |  #![trigger (proof_fn |y: u8| requires
          |    // assume e1
          |    y1 { y })]
          |  // guarantee e2
          |  (|y: u8| requires
          |    // assume e3
          |    y2 { y })(1)
          |{ }
          |#[verus_spec]
          |fn k2(t: u8) {
          |  #[verus_spec(invariant
          |    // invariant f1
          |    z1, ensures z0)]
          |  loop { s11(); }
          |  let c = #[verus_spec(r => requires
          |    // assume f2
          |    z2)] |p: u8| -> u8 { p };
          |  proof_with!(Tracked(t));
          |  s12(t);
          |}
          |fn last() { s10(); }
          |}
          |""".stripMargin
      /** an entry with an id: the item, what the clause belongs to, the clause, and the start of the entry */
      case class Rec(id: Predef.String, item: Predef.String, owner: Predef.String, clause: Predef.String, entry: Predef.String)
      def ids(s: Predef.String): (Vector[Rec], Vector[Int], Boolean) = {
        val (idx, r) = parse(s)
        (for (i <- idx.allItems.elements.toVector; c <- i.clauses.elements ++ i.innerClauses.elements; e <- c.entries.elements; g <- e.gumboOpt match { case Some(x) => Vector(x); case _ => Vector() })
          yield Rec(g.id.value, s"${i.kind} ${i.pathString.value}", s"${c.form} ${c.context} ${text(idx, c.ownerSpan)}", c.keyword.value, text(idx, e.span).replaceAll("//[^\n]*", "").replaceAll("\\s+", " ")),
          // (the lines that have an error or a warning)
          r.messages.elements.toVector.map(m => m.posOpt match { case Some(p) => p.beginLine.toInt; case _ => 0 }), idx.fnsByPath(String("last")).nonEmpty.value)
      }
      val (base, baseErr, _) = ids(src)
      assert(base.size == src.linesIterator.count(_.trim.startsWith("// ")) && base.map(_.id).distinct.size == base.size && baseErr.isEmpty, base)
      val byId = base.map(r => r.id -> r).toMap
      val (lo, hi) = (src.indexOf("fn f("), src.lastIndexOf("fn last"))
      val starts = Vector("fn f(", "fn g(", "exec const K", "assume_specification", "proof fn h(", "#[verus_spec]\nfn k2", "fn last").map(src.indexOf(_))
      // where the names of items, the words that own clauses, and the names of verus_spec attributes are: an edit there
      // renames them, which may move or drop the ids under them
      val nameSpans: Vector[(Int, Int)] = {
        val idx = parse(src)._1
        idx.allItems.elements.toVector.flatMap(i => i.nameSpanOpt match {
          case Some(sp) => Vector((sp.offset.toInt, sp.end.toInt))
          case _ => Vector()
        }) ++ idx.allItems.elements.toVector.flatMap(i => (i.clauses.elements ++ i.innerClauses.elements).map(c => (c.ownerSpan.offset.toInt, c.ownerSpan.end.toInt))) ++
          "verus_spec".r.findAllMatchIn(src).map(m => (m.start, m.end)).toVector
      }
      // where each entry with an id is: an edit in it may change its text
      val entrySpan: scala.collection.immutable.Map[Predef.String, (Int, Int)] = {
        val (idx, _) = parse(src)
        (for (i <- idx.allItems.elements.toVector; c <- i.clauses.elements ++ i.innerClauses.elements; e <- c.entries.elements; g <- e.gumboOpt match { case Some(x) => Vector(x); case _ => Vector() })
          yield g.id.value -> (e.span.offset.toInt, e.span.end.toInt)).toMap
      }
      // where the names of verus_spec attributes are: an edit there makes another attribute, which rustc resolves, and
      // whose payload is no contract, so the ids in it are gone
      val specSpans: Vector[(Int, Int)] = "verus_spec".r.findAllMatchIn(src).map(m => (m.start, m.end)).toVector
      def itemAt(o: Int): Int = starts.lastIndexWhere(_ <= o)
      val itemOfId = base.map(r => r.id -> itemAt(src.indexOf(s" ${r.id}\n"))).toMap
      var silent = Vector[Predef.String]()
      var twice = Vector[Predef.String]()
      var others = Vector[Predef.String]()
      var (cases, lost, lostLast) = (0, 0, 0)
      for (t <- RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(src)), Reporter.create).tokens.elements
           if t.kind != RustTokenKind.Eof && t.span.offset.toInt >= lo && t.span.offset.toInt < hi) {
        val (a, b) = (t.span.offset.toInt, t.span.end.toInt)
        for ((w, to) <- Vector(("", b), ("let", b), ("requires", b), ("{", b), (")", b), (";", b), (", ", a), ("} ", a), ("ensures ", a), ("| ", a), ("x ", a), ("let ", a))) {
          cases += 1
          val (got, messages, last) = ids(src.substring(0, a) + w + src.substring(to))
          def edit = s"'$w' at '${t.text.value}' ($a)"
          if (got.map(_.id).distinct.size != got.size) twice = twice :+ edit
          val gone = base.filter(r => !got.exists(_.id == r.id))
          if (gone.nonEmpty) lost += 1
          // the item, the owner, the clause, and the entry of an id stay, unless the edit is in that entry
          // (an edit at the name of an item renames it)
          val renames = nameSpans.exists(sp => sp._1 <= b && a <= sp._2 + 1)
          val moved = got.filter(g => byId.get(g.id).exists(r => (r.item != g.item && !renames) || r.owner != g.owner || r.clause != g.clause ||
            (r.entry != g.entry && !entrySpan.get(r.id).exists(sp => sp._1 <= b && a <= sp._2))))
          val bracket = "()[]{}".exists(c => w.contains(c)) || Vector("(", ")", "[", "]", "{", "}").contains(src.substring(a, b))
          // the lines of the item that has the edit, and of the first word of the next one
          val until = starts.lift(itemAt(a) + 1).getOrElse(src.length)
          def lineOf(o: Int) = src.substring(0, o).count(_ == '\n') + 1
          // (an unbalanced bracket is reported where that shows)
          val near = if (bracket) messages.nonEmpty else messages.exists(l => lineOf(starts(itemAt(a))) <= l && l <= lineOf(until))
          // (a rename may move ids, but only that of a verus_spec attribute may lose them without a message)
          val respec = specSpans.exists(sp => sp._1 <= b && a <= sp._2 + 1)
          if (!near && ((gone.nonEmpty && !respec) || (moved.nonEmpty && !renames && !(w.trim == "ensures" || w == "requires" || t.text.value == "requires" || t.text.value == "ensures" || t.text.value == "invariant")))) silent = silent :+ s"$edit: ${gone.map(_.id)} $moved"
          if (!bracket) {
            val rest = base.filter(r => itemOfId(r.id) != itemAt(a))
            // (an edit of the first word of an item can give it to the one before)
            if (!starts.contains(a) && !rest.forall(got.contains)) others = others :+ s"$edit: ${rest.filterNot(got.contains)}"
          }
          if (!last) lostLast += 1
        }
      }
      // without its comment, an entry has no id and nothing else changes
      for (r <- base) {
        val at = src.lastIndexOf("//", src.indexOf(s" ${r.id}\n"))
        val (got, reported, _) = ids(src.substring(0, at) + src.substring(src.indexOf("\n", at)))
        assert(got == base.filter(_ != r) && reported.isEmpty, r)
      }
      println(s"[unit] phase 2 grid: cases=$cases lost=$lost lostLast=$lostLast silent=${silent.size} twice=${twice.size} others=${others.size}")
      assert(silent.isEmpty, silent.take(5))
      assert(twice.isEmpty, twice.take(5))
      assert(others.isEmpty, others.take(5))
      // (most are brackets without their counterpart, which take what follows along; lower it, never raise it)
      assert(lost <= 1579 && lostLast <= 434, s"$lost $lostLast")
    }

    * - {
      // step 6: where `Ghost(x)` and `Tracked(x)` declare `x` in that mode: as a whole parameter or input of `with`,
      // and anywhere in an initialized `let`, but not in other patterns or outside of Verus
      val (idx, r) = parse("""verus! {
        |fn f(Tracked(a): Tracked<A>, Ghost(mut b): Ghost<B>, (Tracked(c), d): (C, D), tracked e: E, Tracked::<F>(X): Tracked<F>, vstd::Tracked(g): G)
        |  with Ghost(h): Ghost<H>, tracked i: I -> j: Tracked<J>
        |{
        |  let (k, Tracked(mut l)) = k0; let tracked (Ghost(m), n, S { o: Tracked(p), q }) = m0; let Tracked(ref t) = t0; let Ghost(u @ v) = u0; let Tracked(w); let Tracked(Y) = y0;
        |  match z { Tracked(aa) => { } } let ab = |Tracked(ac): T| ac; let Tracked(ad, ae) = ad0; let Wrapped(Ghost(af)) = af0 else { return; };
        |}
        |}
        |fn g(Tracked(a): Tracked<A>) { let Tracked(b) = c; }
        |#[verus_spec(with Tracked(y): Tracked<B>)] fn h() { }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      def modes(p: Predef.String) = idx.allItems.elements.find(_.pathString.value == p).get.body.get.bindings.elements.map(b => s"${b.name.value}:${if (b.mode.value == "") "-" else b.mode.value}${if (b.mutable.value) " mut" else ""}${if (b.maybeConstant.value) " constant?" else ""}").toVector.mkString(", ")
      assert(modes("f") == "a:tracked, b:ghost mut, c:-, d:-, e:tracked, X:tracked, g:-, h:ghost, i:tracked, j:-, k:-, l:tracked mut, m:ghost, n:tracked, p:tracked, q:tracked, t:-, u:-, v:-, w:-, Y:tracked, " +
        "aa:-, ac:-, ab:-, ad:-, ae:-, af:ghost", modes("f"))
      assert(modes("g") == "a:-, b:-" && modes("h") == "y:tracked", modes("g") + modes("h"))
    }

    * - {
      // verdicts of Verus itself at the pin (`verus --no-verify`, parser and macros) on small programs; those it
      // rejects only because a name is unknown, or for types, count as accepted
      for (ok <- Vector(
          "verus! { proof fn f() {} }",
          "#[verus_spec(r => ensures true)] fn f() {}",
          "#[verus_spec(r => ensures r == ())] fn f() {}",
          "#[verus_spec(r => ensures r == ())] fn f() -> () {}",
          "verus! { exec fn f() opens_invariants { vstd::iset::ISet::empty() } {} }",
          "verus! { exec const C: u8 ensures ({ true }), { 1 } }",
          "verus! { fn f(Tracked(x): Tracked<u8>) -> (x: u8) { 0 } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![trigger] p(x)); } }",
          "verus! { fn f() with x: u8 { } }",
          "verus! { fn f() with x: u8 -> y: u8 { } }",
          "verus! { fn f(a: u8) with x: u8 requires x == 1 { } }",
          "#[verus_spec(with x: u8)] fn f() { }",
          "#[verus_spec(with x: Tracked<u8> -> y: Tracked<u8> requires true)] fn f() { proof_with!{|= Tracked::assume_new()} }",
          "verus! { fn f() { let Tracked(x); } }",
          "#[verus_spec(atomically (au) { (x: Tracked<u8>) -> (y: Tracked<u8>), requires true } ensures true)] fn f() { }",
          "#[verus_spec(atomically (au) { (x: Tracked<u8>) -> (y: Tracked<u8>), } ensures au == au)] fn f() { }",
          "#[verus_spec(atomically (au) { (x: Tracked<u8>) -> (y: Tracked<u8>), } ensures y == y)] fn f() { }",
          "verus! { fn f() { let c = |x: u8| -> (x: u8) ensures true { x }; } }",
          "#[verus_spec(with Tracked(x): Tracked<u8> -> x: Tracked<u8>)] fn f() -> u8 { 1 }",
          "#[verus_spec(x => ensures true)] fn f(x: u8) { }",
          "#[verus_spec(r => ensures r == 1)] const C: u8 = 1;",
          "#[verus_spec(r => ensures true)] const C: u8 = 1;",
          "#[verus_spec(r => with -> z: Tracked<u8> ensures r == ())] fn f() { }",
          "verus! { exec fn f() opens_invariants #[a] any { } }",
          "verus! { exec fn f() opens_invariants [1int, 2int,] { } }",
          "verus! { exec fn f() opens_invariants any, { } }",
          "verus! { exec fn f() opens_invariants any / [1int], { } }",
          "verus! { trait T { exec fn f() opens_invariants { vstd::iset::ISet::empty() }; } }",
          "verus! { type F = proof_fn(#[a] u8); }",
          "verus! { type F = fn(#[a] u8); }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![trigger()] p(x)); } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![auto()] p(x)); } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() ensures #![trigger] true { } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![trigger (p(x))] p(x)); } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![trigger p(x),] p(x)); } }",
          "verus! { proof fn f() by(integer_ring) { } }",
          "#[cfg_attr(verus_spec, verus_spec(ensures true))] fn f() {}",
          "#[verus_spec(ensures ({ proof fn g() {} true }))] fn f() {}",
          "fn f() { for | k in 0..1 { } }",
          "verus! { fn f() { match 1 { | k => { } } } }",
          "verus! { fn f() { let hide = 1; } }",
          "verus! { fn f() { assert!(true); } }",
          "#[verus_spec(by(unknown) ensures true)] fn f() { }",
          "verus! { fn f() { let x = hide; } }",
          "verus! { fn f() { let x = reveal::g(); } }",
          "verus! { fn f() { let x = assert; } }",
          "verus! { fn f() { let x = assume; } }",
          "verus! { fn f() { let x = y.hide; y.hide(); y.assert(); } }",
          "verus! { fn f(hide: u8) { } }",
          "verus! { fn assert() { } }",
          "verus! { fn hide() { } }",
          "fn f() { let x = 0x3e; let y = 3_u8; let z = 1e5; let w = 1e_5; }",
          "verus! { spec fn f(a: u8) -> u8 recommends true, decreases a { a } }",
          "verus! { fn f() atomically (requires) { } { } }",
          "verus! { fn f() { g(hide, 1); } }",
          "verus! { fn f() { let x = 1 + hide; } }",
          "verus! { fn f() { proof::g(); } }",
          "fn f(a: bool) { match a { _ if let y = 1 && a => { } _ => { } } }"))
        assert(!parse(ok)._2.hasError, s"rejected: $ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector(
          "verus! { exec fn f(p: u8) opens_invariants any + 3 {} }",
          "verus! { exec fn f() opens_invariants [1int; 2] {} }",
          "verus! { exec const C: u8 ensures { true }, { 1 } }",
          "verus! { proof fn f() { assert(true) by(unknown); } }",
          "verus! { proof fn f() { assert(true) by(compute) requires true; } }",
          "verus! { proof fn f() { assert(true) by(compute_only) {} } }",
          "verus! { proof fn f() decreases (1int, 2int) {} }",
          "verus! { proof fn f() decreases () {} }",
          "verus! { fn f() { loop decreases (1int, 2int) { break; } } }",
          "verus! { fn f(x: u8) -> (x: u8) { 0 } }",
          "verus! { fn f((x, y): (u8, u8)) -> (x: u8) { 0 } }",
          "verus! { type F = proof_fn<3>(); }",
          "verus! { type F = spec_fn(#[a] u8); }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #[trigger()] p(x)); } }",
          "verus! { proof fn f() by(unknown) { } }",
          "verus! { proof fn f() by(compute) { } }",
          "verus! { fn f() -> (Tracked(r): Tracked<u8>) { loop {} } }",
          "verus! { fn f() -> (mut r: u8) { 0 } }",
          "verus! { fn f() { let tracked = 1; } }",
          "verus! { fn f() { assert(true,); } }",
          "verus! { fn f(when: u8, via: u8) requires when > via { } }",
          "verus! { assume_specification[ u8::is_ascii ](x: &u8) -> (x: bool); }",
          "#[verus_spec(with x: Tracked<u8> -> x: Tracked<u8>)] fn f() -> u8 { 1 }",
          "#[verus_spec(x => with x: Tracked<u8>)] fn f() -> u8 { 1 }",
          "#[verus_spec(x => ensures true)] fn f(x: u8) -> u8 { 1 }",
          "verus! { exec fn f() opens_invariants none + 1 { } }",
          "verus! { exec fn f() opens_invariants [1int] + 1 { } }",
          "verus! { type F = proof_fn<{3}>(); }",
          "verus! { type F = proof_fn<Item = u8>(); }",
          "verus! { type F = proof_fn<'static, 3>(); }",
          "verus! { type F = spec_fn(u8) -> tracked u8; }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #![foo] p(x)); } }",
          "verus! { spec fn p(x: int) -> bool { true } proof fn f() { assert(forall|x: int| #[trigger = 1] p(x)); } }",
          "verus! { proof fn f() { assert(true) by(integer_ring); } }",
          "verus! { fn f() { let ghost: u8 = 1; } }",
          "verus! { fn f() { while true invariant (1int, 2int) == (1int, 2int) decreases 1int, (2int, 3int) { } } }",
          "verus! { fn f(tracked: u8) { } }",
          "verus! { fn f() { let c = |tracked: u8| 1; } }",
          "verus! { proof fn f() { let c = |tracked| 1int; } }",
          "verus! { proof fn f() { assert(forall|tracked: u8| true); } }",
          "verus! { fn f() { let | k = 1; } }",
          "fn f() { let | k = 1; }",
          "verus! { fn f() { for | k in 0..1 { } } }",
          "verus! { fn f() { let x = final; } }",
          "fn f() { let x = 3ensures; }",
          "fn f() { let x = 3e; let y = 3e+; let z = 3e_; }",
          "verus! { fn f(a: u8) requires true, recommends true { } }",
          "verus! { fn f(a: u8) ensures true, requires true { } }",
          "verus! { fn f(a: u8) ensures true, recommends true { } }",
          "#[verus_spec(requires true, recommends true)] fn f() { }",
          "verus! { fn f() { } ; fn g() { } }",
          "fn f() { } ; fn g() { }",
          "impl S { fn f() { } ; } struct S;",
          "struct S; impl S { fn f() { } } trait T { fn g(); ; }",
          "verus! { fn f(x: <u8>) { } }",
          "fn f(x: <u8>) { }",
          "verus! { assume_specification[ u8::is_ascii ]((x): &u8) -> bool; }",
          "verus! { assume_specification[ u8::is_ascii ](_: &u8) -> bool; }",
          "verus! { proof fn f() { assert(forall|x: int| #![verifier::foo] x == x); } }",
          "verus! { proof fn f() { assert(#[a b] true); } }",
          "verus! { proof fn f() { #[a b] let x = 1; } }",
          "fn f(a: bool) { let x = a && let y = 1; }",
          "fn f(a: bool) { if (let y = 1) { } }",
          "fn f(a: bool) { if a || let y = 1 { } }",
          "verus! { proof fn f() { assert(true) by(compute,); } }",
          "verus! { fn f() { hide; } }",
          "verus! { fn f() { hide + 1; } }",
          "verus! { fn f() { reveal; } }",
          "verus! { fn f() { assert; } }",
          "verus! { fn f() { assume; } }",
          "verus! { fn f() { assert = 1; } }",
          "verus! { fn f() { hide::g(); } }",
          "verus! { fn f() { hide.g(); } }",
          "verus! { fn f() { hide!(); } }",
          "verus! { fn f() { if c { hide } } }",
          "verus! { fn f() { let x = { hide }; } }",
          "verus! { fn f() { assert + 1; } }",
          "verus! { fn f() { #[a(b)] hide; } }",
          "fn f(a: bool) { if !let y = 1 { } }"))
        assert(parse(bad)._2.hasError, s"accepted: $bad")
    }

    * - {
      // which of several declarations with one name is meant, as `builtin_macros` nests them
      def declOf(src: Predef.String, at: Predef.String, name: Predef.String): Predef.String = {
        val (idx, r) = parse(src)
        assert(!r.hasError, errs(r))
        val ids = idx.visibleScopes(idx.symbolAt(Z(src.indexOf(at))).get.scopeOpt.get.id).elements
        ids.iterator.flatMap(s => idx.allBindings.elements.filter(b => b.scope == s && b.name == String(name))).nextOption().map(b => s"${b.kind}${if (b.mode.value == "") "" else "/" + b.mode.value}").getOrElse("none")
      }
      val atomic = "verus! { fn f(p: u8) -> (r: u8) atomically (au) { (p: u8) -> (r: u8), requires Q0, ensures Q1, outer_mask Q2 } requires Q3 ensures Q4 { Q5 } }"
      assert(Vector("Q0", "Q1", "Q2", "Q3", "Q4", "Q5").map(declOf(atomic, _, "p")) == Vector("Param", "Param", "Param", "Param", "AtomicPerm", "Param"))
      assert(declOf(atomic, "Q1", "r") == "AtomicPerm" && declOf(atomic, "Q4", "r") == "AtomicPerm" && declOf(atomic, "Q5", "au") == "AtomicUpdate/tracked" && declOf(atomic, "Q1", "au") == "none")
      assert(declOf("verus! { fn f() { g() atomically |u| -> (au) { Q1; }; } }", "Q1", "au") == "AtomicUpdate/ghost")
      // the name of a return value needs one; `with` counts in attributes only, `atomically` in the macro form only
      for ((src, want) <- Vector(("#[verus_spec(r => ensures Q1)] fn f() { }", "none"), ("#[verus_spec(r => ensures Q1)] fn f() -> () { }", "Return"), ("#[verus_spec(r => with -> z: T ensures Q1)] fn f() { }", "Return"),
        ("#[verus_spec(r => ensures Q1)] const C: u8 = 1;", "none"), ("#[verus_spec(with r: T ensures Q1)] fn f() { }", "WithInput"), ("verus! { fn f() with r: T ensures Q1 { } }", "none"),
        ("#[verus_spec(atomically (r) { (a: A), } ensures Q1)] fn f() { }", "none"))) assert(declOf(src, "Q1", "r") == want, src)
      // an item in the contract of an attribute is Verus code, one in the body is not
      val (idx, r) = parse("#[verus_spec(ensures { proof fn g() { } true },)] fn f() { fn h() { } }")
      assert(!r.hasError && fn(idx, "f::g").inVerus && !fn(idx, "f::h").inVerus, errs(r))
    }

    * - {
      // step 7: items, with the verdicts of Verus itself at the pin (see above); and what nightly Rust or an
      // attribute macro accepts
      for (ok <- Vector("const trait T { }", "const unsafe trait T { }", "const impl T for S { }", "#[rustc_intrinsic] fn f();", "#[m] const C: u8;",
          // an attribute around it can remove it or supply what is missing
          "#[cfg(any())] mod m { fn f(); }", "#[m] impl S { fn f(); const C: u8; }", "#[cfg(any())] extern \"C\" { fn f() { } }", "#[cfg(any())] safe fn f() { }", "#[cfg(any())] unsafe static S: u8 = 1;",
          "mod m { #![cfg(any())] fn f(); }", "verus! { #[cfg(any())] mod m { proof fn f(); } }", "verus! { #[cfg(any())] impl S { pub spec fn f() -> bool { true } } }", "#[cfg(any())] mod m { verus! { proof fn f(); } }",
          "verus! { proof const C: u8 ensures true { 1 } }", "trait R { verus! { spec const C: u8 = 1; } }", "trait R { verus! { broadcast group g { } } }", "verus! { fn g() ensures ::core::primitive::u8::MAX == 255u8 { } }",
          "pub(in crate::a) fn f() { }")) assert(!parse(ok)._2.hasError, ok)
      for (ok <- Vector(
          "verus! { pub open const spec fn f() -> int { 1 } }",
          "verus! { broadcast proof fn f() ensures true { } }",
          "verus! { broadcast axiom fn f() ensures true; }",
          "verus! { const unsafe fn f() { } }",
          "verus! { spec(checked) fn f() -> int { 1 } }",
          "verus! { pub open(crate) spec fn f() -> int { 1 } }",
          "verus! { pub open(in crate) spec fn f() -> int { 1 } }",
          "verus! { pub open(in crate::a) spec fn f() -> int { 1 } }",
          "verus! { pub open(super) spec fn f() -> int { 1 } }",
          "verus! { pub spec fn f() -> int; }",
          "verus! { spec fn f() -> int; }",
          "verus! { uninterp spec fn f() -> int; }",
          "verus! { axiom fn f(); }",
          "verus! { fn f(); }",
          "verus! { exec fn f(); }",
          "verus! { trait T { proof fn f(); spec fn g() -> int; fn h(); exec fn i(); } }",
          "verus! { trait T { broadcast proof fn f(); } }",
          "verus! { spec const C: int = 1; }",
          "verus! { pub open spec const C: int = 1; }",
          "verus! { proof const C: int = 1; }",
          "verus! { exec static S: u8 = 1; }",
          "verus! { trait T { const C: u8; } }",
          "verus! { struct S; impl S { spec const C: int = 1; exec const D: u8 ensures D == 1 { 1 } } }",
          "verus! { ghost struct S { a: int } }",
          "verus! { tracked struct S(int); }",
          "verus! { exec struct S { a: u8 } }",
          "verus! { ghost enum E { A } }",
          "verus! { struct S { ghost a: int, tracked b: int, exec c: u8, pub ghost d: int } }",
          "verus! { struct S(ghost int, pub tracked int, u8); }",
          "verus! { enum E { A { ghost a: int, tracked b: int }, B(ghost int, tracked int), C = 3, D } }",
          "verus! { enum E { pub A } }",
          "verus! { enum E { A { pub a: u8 } } }",
          "verus! { enum E { A(pub u8) } }",
          "verus! { closed spec fn f() -> int { 1 } }",
          "verus! { trait T { spec fn g() -> int { 1 } } }",
          "verus! { pub trait T { open spec fn g() -> int { 1 } } }",
          "verus! { trait T { uninterp spec fn g() -> int; } }",
          "verus! { global size_of usize == 4; }",
          "verus! { global size_of usize == 8; }",
          "verus! { global size_of Vec<u8> == 24; }",
          "verus! { struct S { a: u8 } global layout S is size == 1, align == 1; }",
          "verus! { struct S { a: u8 } global layout S is size == 1; }",
          "verus! { #[a(b)] global size_of usize == 8; }",
          "verus! { mod m { global size_of usize == 8; } }",
          "verus! { fn global() { } }",
          "verus! { fn f() { let global = 1; global + 1; } }",
          "verus! { fn f() { broadcast use a; } }",
          "verus! { fn f() { broadcast proof fn g() ensures true { } } }",
          "verus! { fn f() { spec fn g() -> int { 1 } } }",
          "verus! { fn f() { proof fn g() { } } }",
          "verus! { fn f() { spec const C: int = 1; } }",
          "verus! { fn f() { exec const C: u8 = 1; } }",
          "verus! { fn f() { ghost struct S { } } }",
          "verus! { fn f() { tracked enum E { A } } }",
          "verus! { fn f() { pub open spec fn g() -> int { 1 } } }",
          "verus! { fn f() { pub axiom fn g(); } }",
          "verus! { fn f() { pub broadcast group g { a } } }",
          "verus! { fn f() { #[a(b)] proof fn g() { } } }",
          "verus! { fn f() { const fn g() { } unsafe fn h() { } } }",
          "verus! { fn f() { const spec fn g() -> int { 1 } } }",
          "verus! { proof fn g() ensures true { } broadcast group h { #[cfg(a)] g } }",
          "verus! { broadcast group h { } }",
          "verus! { broadcast group h { a::b::<T> } }",
          "verus! { broadcast group h { Self::a } }",
          "verus! { broadcast group h { <T as U>::a } }",
          "verus! { struct S; impl S { broadcast group h { } } }",
          "verus! { assume_specification[ u8 ](x: &u8); }",
          "verus! { assume_specification[ crate::a::b ](x: &u8); }",
          "verus! { assume_specification[ Self::b ](x: &u8); }",
          "verus! { assume_specification[ <T>::b::c ](x: &u8); }",
          "verus! { struct S; impl S { vstd::prelude::verus_impl! { fn f() { } } } }",
          "verus! { struct S(ghost::T); }",
          "struct S { ghost: u8, tracked: u8, exec: u8 }",
          "verus! { union U { a: u8 } }",
          "verus! { const proof fn f() { } }",
          "verus! { extern \"C\" proof fn f() { } }",
          "verus! { unsafe exec fn f() { } }",
          "verus! { pub open const C: u8 = 1; }",
          "verus! { pub closed spec const C: int = 1; }",
          "verus! { pub spec const C: int = 1; }",
          "verus! { spec(checked) const C: int = 1; }",
          "extern \"C\" { fn f(); static S: u8; }",
          "extern fn f() { }",
          "unsafe extern \"C\" { safe fn f(); unsafe fn g(); }",
          "trait T { unsafe fn f(); const fn g(); async fn h(); }",
          "verus! { struct S; trait T { fn f(); } impl T for S { open spec fn g() -> int { 1 } fn f() { } } }",
          "verus! { pub struct S; impl S { pub open spec fn f() -> int { 1 } } }",
          "verus! { pub axiom fn f(); }",
          "verus! { trait T { uninterp spec fn f() -> int; } }",
          "verus! { trait T { closed spec fn f() -> int { 1 } } }",
          "verus! { trait T { proof fn f() { } } }",
          "verus! { exec static S: u8 ensures S == 1 { 1 } }",
          "verus! { struct S; impl S { pub open spec const C: int = 1; } }",
          "verus! { fn f() { let x = 1; broadcast use a; let y = 2; } }",
          "verus! { use vstd::prelude::*; broadcast use {vstd::group_vstd_default, a}; }",
          "verus! { broadcast use vstd::group_vstd_default, a; }",
          "verus! { broadcast use {}; }",
          "verus! { broadcast use a::<u8>::b; }",
          "verus! { broadcast use {a,}; }",
          "verus! { broadcast use <T>::b; }",
          "verus! { broadcast use {#[cfg(a)] a, b}; }",
          "verus! { broadcast group h { #[cfg(a)] g, k } }",
          "verus! { assume_specification<T: Clone>[ a::b::<T> ](x: T) where T: Copy; }",
          "verus! { pub assume_specification[ a::b ]; }",
          "verus! { global size_of usize == 0x8; }",
          "verus! { global layout usize is size == 8, align == 8; }"))
        assert(!parse(ok)._2.hasError, s"rejected: $ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector(
          "verus! { pub const open spec fn f() -> int { 1 } }",
          "verus! { spec open spec fn f() -> int { 1 } }",
          "verus! { spec open fn f() -> int { 1 } }",
          "verus! { open open spec fn f() -> int { 1 } }",
          "verus! { open closed spec fn f() -> int { 1 } }",
          "verus! { open uninterp spec fn f() -> int; }",
          "verus! { broadcast open spec fn f() -> int { 1 } }",
          "verus! { broadcast spec fn f() -> int { 1 } }",
          "verus! { broadcast fn f() { } }",
          "verus! { proof broadcast fn f() { } }",
          "verus! { unsafe const fn f() { } }",
          "verus! { async const fn f() { } }",
          "verus! { unsafe async fn f() { } }",
          "verus! { extern \"C\" unsafe fn f() { } }",
          "verus! { open proof fn f() { } }",
          "verus! { closed exec fn f() { } }",
          "verus! { open fn f() { } }",
          "verus! { uninterp proof fn f(); }",
          "verus! { proof spec fn f() { } }",
          "verus! { exec proof fn f() { } }",
          "verus! { spec(unchecked) fn f() -> int { 1 } }",
          "verus! { proof(checked) fn f() { } }",
          "verus! { pub open(a) spec fn f() -> int { 1 } }",
          "verus! { pub closed(crate) spec fn f() -> int { 1 } }",
          "verus! { pub spec fn f() -> int { 1 } }",
          "verus! { uninterp spec fn f() -> int { 1 } }",
          "verus! { proof fn f(); }",
          "verus! { axiom fn f() { } }",
          "verus! { trait T { proof fn f(); axiom fn g(); } }",
          "verus! { struct S; impl S { proof fn f(); } }",
          "verus! { axiom const C: int = 1; }",
          "verus! { uninterp spec const C: int; }",
          "verus! { const spec C: int = 1; }",
          "verus! { broadcast const C: u8 = 1; }",
          "verus! { spec static S: u8 = 1; }",
          "verus! { static exec S: u8 = 1; }",
          "verus! { const C: u8; }",
          "verus! { const C: u8 ensures C == 1 { 1 } }",
          "verus! { trait T { const C: u8 ensures C == 1; } }",
          "verus! { trait T { spec const C: int; } }",
          "verus! { spec struct S { a: u8 } }",
          "verus! { ghost union U { a: u8 } }",
          "verus! { ghost fn f() { } }",
          "verus! { ghost trait T { } }",
          "verus! { struct S { spec a: u8 } }",
          "verus! { struct S { ghost pub d: int } }",
          "verus! { enum E { ghost A } }",
          "verus! { struct S { ghost: u8, tracked: u8 } }",
          "verus! { global size_of u8 = 1; }",
          "verus! { global size_of == 4; }",
          "verus! { global size_of usize == N; }",
          "verus! { global size_of usize == 8 }",
          "verus! { struct S { a: u8 } global layout S is align == 1; }",
          "verus! { struct S { a: u8 } global layout S is size == 1, align == 1,; }",
          "verus! { struct S { a: u8 } global layout S is size == 1 align == 1; }",
          "verus! { struct S { a: u8 } global layout S is length == 1; }",
          "verus! { struct S { a: u8 } global layout S size == 1; }",
          "verus! { global foo usize == 8; }",
          "verus! { global; }",
          "verus! { pub global size_of usize == 8; }",
          "verus! { fn f() { global size_of usize == 8; } }",
          "verus! { struct S; impl S { global size_of usize == 8; } }",
          "global size_of usize == 8;",
          "verus! { fn f() { proof const C: u8 = 1; } }",
          "verus! { fn f() { exec static C: u8 = 1; } }",
          "verus! { fn f() { exec struct S { } } }",
          "verus! { fn f() { exec fn g() { } } }",
          "verus! { fn f() { axiom fn g(); } }",
          "verus! { fn f() { uninterp spec fn g() -> int; } }",
          "verus! { fn f() { open spec fn g() -> int { 1 } } }",
          "verus! { fn f() { broadcast axiom fn g() ensures true; } }",
          "verus! { fn f() { broadcast group g { a } } }",
          "verus! { fn f() { assume_specification[ u8::is_ascii ](x: &u8) -> bool; } }",
          "verus! { fn f() { spec(checked) fn g() -> int { 1 } } }",
          "verus! { fn f() { unsafe proof fn g() { } } }",
          "verus! { broadcast group h { a b } }",
          "verus! { broadcast group h { 1 } }",
          "verus! { trait T { broadcast group h { } } }",
          "verus! { assume_specification[ ](x: &u8); }",
          "verus! { assume_specification[ a::b, ](x: &u8); }",
          "verus! { assume_specification[ a b ](x: &u8); }",
          "verus! { assume_specification[ a<u8>::b ](x: &u8); }",
          "verus! { assume_specification[ a.b ](x: &u8); }",
          "verus! { assume_specification[ a::b() ](x: &u8); }",
          "verus! { assume_specification a(x: &u8); }",
          "verus! { struct S(tracked<u8>); }",
          "verus! { struct S { exec: u8 } }",
          "verus! { struct S { pub ghost: u8 } }",
          "verus! { exec union U { a: u8 } }",
          "verus! { async proof fn f() { } }",
          "verus! { async spec fn f() -> int { 1 } }",
          "verus! { unsafe spec fn f() -> int { 1 } }",
          "verus! { pub uninterp spec const C: int = 1; }",
          "verus! { exec const C: u8; }",
          "const C: u8;",
          "static S: u8;",
          "fn f();",
          "struct S; impl S { fn f(); }",
          "struct S; impl S { const C: u8; }",
          "mod m { fn f(); }",
          "fn g() { fn f(); }",
          "extern \"C\" { const C: u8; }",
          "extern \"C\" { fn f() { } }",
          "struct S; impl S { struct T; }",
          "trait T { struct U; }",
          "trait T { static U: u8; }",
          "trait T { use a; }",
          "extern \"C\" { struct U; }",
          "unsafe const fn f() { }",
          "async const fn f() { }",
          "const const fn f() { }",
          "unsafe struct S;",
          "const struct S;",
          "async struct S;",
          "unsafe mod m { }",
          "unsafe enum E { }",
          "extern \"C\" struct S;",
          "safe fn f() { }",
          "verus! { struct S; impl S { pub spec fn f() -> int { 1 } } }",
          "verus! { pub(crate) spec fn f() -> int { 1 } }",
          "verus! { mod m { proof fn f(); } }",
          "verus! { extern \"C\" { proof fn f(); } }",
          "verus! { static S: u8 ensures S == 1 { 1 } }",
          "verus! { struct S; impl S { const C: u8 ensures true { 1 } } }",
          "verus! { struct S; impl S { global layout S is size == 0; } }",
          "verus! { trait T { assume_specification[ a ](); } }",
          "verus! { struct S; impl S { assume_specification[ a ](); } }",
          "verus! { struct S; impl S { broadcast use a; } }",
          "verus! { trait T { broadcast use a; } }",
          "verus! { pub broadcast use a; }",
          "verus! { fn f() { pub broadcast use a; } }",
          "verus! { broadcast use a::{b, c}; }",
          "verus! { broadcast use a::*; }",
          "verus! { broadcast use {a::{b}}; }",
          "verus! { broadcast use; }",
          "verus! { broadcast use {a}, b; }",
          "verus! { broadcast use a as b; }",
          "verus! { assume_specification [a::b] (x: u8) -> u8 requires true recommends true; }",
          "verus! { assume_specification[ a::b<u8> ](x: &u8); }",
          "verus! { assume_specification[ a::b ](x: &u8) { } }",
          "verus! { spec assume_specification[ a::b ](x: &u8); }",
          "verus! { unsafe assume_specification[ a::b ](x: &u8); }",
          "verus! { global size_of usize == 8usize; }",
          "verus! { global size_of (u8, u8) == 2; }",
          "verus! { global size_of [u8; 2] == 2; }",
          "verus! { global layout usize is align == 8, size == 8; }",
          "verus! { global layout usize is size == 8, size == 8; }")) {
        val (idx, r) = parse(s"$bad fn next() { }")
        assert(r.hasError, s"accepted: $bad")
        assert(idx.fnsByPath(String("next")).size == 1, bad)
      }
    }

    * - {
      // step 7: what the index has of items
      val (idx, r) = parse("""verus! {
        |pub open(in crate::a) const spec fn f(tracked x: X) -> (tracked r: Tracked<T>) { x }
        |broadcast proof fn g() -> ((a, mut b): (A, B)) ensures true { }
        |unsafe extern "C" exec fn h() -> tracked T { }
        |spec(checked) fn i() -> T { x } uninterp spec fn j();
        |pub closed spec const K: int = 1;
        |tracked struct S<T> { pub ghost a: Vec<T>, pub(crate) tracked b: T, c: u8 }
        |struct T1(pub ghost int, T); struct U1;
        |ghost enum E { A, B(u8, ghost int), #[x] C { tracked a: T } , D = 1 + 2 }
        |broadcast group G { a::b, #[cfg(x)] Self::c::<T>, } broadcast use { d, e }; broadcast use f::g, h;
        |pub assume_specification<T>[ <Vec<T> as A>::b::<T> ](x: T) -> (r: T) ensures r == x;
        |global layout S is size == 0x10, align == 8; global size_of usize == 8;
        |struct V; impl V { verus_impl! { proof fn k() { } } }
        |}
        |""".stripMargin)
      assert(!r.hasError && !idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque), errs(r))
      def head(n: Predef.String) = { val i = fn(idx, n); (i.vis.value, i.publish.value, i.qualifiers.elements.map(_.value).mkString(" "), i.isBroadcast.value, i.mode.value) }
      assert(head("f") == (("pub", "open(in crate::a)", "const", false, "spec")) && head("g") == (("", "", "", true, "proof")) && head("h") == (("", "", "unsafe extern \"C\"", false, "exec")) &&
        head("i") == (("", "", "", false, "spec(checked)")) && head("j") == (("", "uninterp", "", false, "spec")) && head("<V>::k")._5 == "proof", Vector("f", "g", "h", "i", "j").map(head))
      def ret(n: Predef.String) = fn(idx, n).retOpt.map(x => (x.text.value, x.patternText.value, x.typeText.value, x.tracked.value, x.nameSpanOpt.map(s => text(idx, s)).getOrElse("")))
      assert(ret("f").get == (("(tracked r: Tracked<T>)", "r", "Tracked<T>", true, "r")) && ret("g").get == (("((a, mut b): (A, B))", "(a, mut b)", "(A, B)", false, "")) &&
        ret("h").get == (("tracked T", "", "T", true, "")) && ret("j").isEmpty, (ret("f"), ret("g"), ret("h")))
      def item(n: Predef.String) = idx.items.elements.find(_.name.value == n).get
      def fields(fs: ISZ[RustField]) = fs.elements.map(x => s"${x.vis.value} ${x.mode.value} ${x.name.value}: ${x.typeText.value} @${text(idx, x.nameSpan)}".trim.replaceAll(" +", " ")).toVector
      assert(item("K").mode.value == "spec" && item("K").publish.value == "closed" && item("S").mode.value == "tracked" && item("E").mode.value == "ghost" && item("U1").fields.isEmpty)
      assert(fields(item("S").fields) == Vector("pub ghost a: Vec<T> @a", "pub(crate) tracked b: T @b", "c: u8 @c") && fields(item("T1").fields) == Vector("pub ghost 0: int @int", "1: T @T"), fields(item("S").fields) ++ fields(item("T1").fields))
      assert(item("E").variants.elements.map(v => (v.name.value, v.shape.name.value, fields(v.fields), v.discriminantOpt.map(d => text(idx, d)).getOrElse(""))).toVector ==
        Vector(("A", "Unit", Vector(), ""), ("B", "Tuple", Vector("0: u8 @u8", "ghost 1: int @int"), ""), ("C", "Struct", Vector("tracked a: T @a"), ""), ("D", "Unit", Vector(), "1 + 2")), item("E").variants)
      def paths(k: RustItemKind.Type) = idx.items.elements.filter(_.kind == k).map(_.paths.elements.map(x => (x.text.value, text(idx, x.span))).toVector).toVector
      assert(paths(RustItemKind.BroadcastGroup) == Vector(Vector(("a::b", "a::b"), ("Self::c::<T>", "Self::c::<T>"))) &&
        paths(RustItemKind.BroadcastUse).map(_.map(_._2)) == Vector(Vector("d", "e"), Vector("f::g", "h")))
      val as = idx.items.elements.find(_.kind == RustItemKind.AssumeSpecification).get
      assert(as.name.value == "<Vec<T> as A>::b::<T>" && text(idx, as.nameSpanOpt.get) == as.name.value && as.retOpt.get.patternText.value == "r" && as.vis.value == "pub", as.name)
      assert(idx.items.elements.filter(_.kind == RustItemKind.GlobalLayout).map(_.layoutOpt.get).map(l => (l.isLayout.value, l.typeText.value, l.size.value, l.alignOpt.map(_.value).getOrElse(""))).toVector ==
        Vector((true, "S", "0x10", "8"), (false, "usize", "8", "")))
      // the innermost artifact in a variant and its fields
      val src = text(idx, Span(0, idx.source.cis.size))
      val (v, w) = (idx.symbolAt(Z(src.indexOf("C { tracked"))).get, idx.symbolAt(Z(src.indexOf("tracked a: T }"))).get)
      assert(v.kind == RustArtifactKind.Variant && v.variantOpt.get.name.value == "C" && w.kind == RustArtifactKind.Field && w.fieldOpt.get.name.value == "a" && w.variantOpt.get.name.value == "C")
    }

    // ---------------------------------------------------------------- Claude review of step 7

    * - {
      // what rustc and Verus reject in the head of an item, also where an attribute could rewrite it
      for (bad <- Vector("enum E { B(::) }", "struct S { x: 'a }", "struct S<A+: B>;", "pub(in) fn f() { }", "pub(in a b) fn f() { }", "struct S<T> where : B { x: T }", "#![no_std] fn f();",
        "#[verus_spec(requires true)] #[verus_spec(ensures true)] fn f() { }", "verus! { #[cfg(any())] fn g() { axiom fn f(); } }", "verus! { #[cfg(any())] open closed spec fn f(); }", "#[inline] fn f();",
        "verus! { enum E { A, C { fn a: T }, D } }", "verus! { pub open(in a) spec fn f() -> int { 1 } }", "verus! { pub open(in crate::, a) spec fn f() -> int { 1 } }",
        "verus! { exec const C: u8 ensures true { 1 }; }", "trait Q<T> = P where T: R { }", "fn f() { m::<{ let = ; }>(); }", "enum E { A = { fn g() { let = ; } 3 } }", "fn f(x: [u8; { fn g() { let = ; } 3 }]) { }")) assert(parse(bad)._2.hasError, s"accepted: $bad")
      // damage before and inside an item neither takes it away nor leaves it exact
      def all(src: Predef.String): (Vector[Predef.String], RustIndex, Reporter) = {
        val (idx, r) = parse(src)
        (idx.allItems.elements.toVector.map(i => s"${i.kind} ${i.vis.value} ${i.mode.value} ${i.pathString.value}${if (i.uncertain.value) "?" else ""}".replaceAll(" +", " ") + labelled(i, idx).map(" [" + _ + "]").mkString), idx, r)
      }
      for ((src, want) <- Vector(
        ("#[verus_spec(requires\n// assume r\na > 0)]\npbu fn f(a: u8) { }", Vector("Fn f? [requires: a > 0 #r]")),
        ("#[verus_spec(requires\n// assume r\na > 0)];\nfn f(a: u8) { }", Vector("Fn f? [requires: a > 0 #r]")),
        ("verus! { pub sepc fn f() { } fn g() { } }", Vector("Fn pub f?", "Fn g")), ("verus! { prof fn f() { } }", Vector("Fn f?")), ("fn e() { }\nx\nfn f() { }", Vector("Fn e", "Error ", "Fn f")),
        ("verus! { struct S { x: u8\nfn g() requires\n// assume r\na, { } fn h() { } }", Vector("Struct S?", "Fn g? [requires: a #r]", "Fn h?")),
        ("verus! { enum E { A { x: u8, B }\nfn g() { } fn h() { } }", Vector("Enum E?", "Fn g?", "Fn h?")), ("mod m { union U { x: u8\nfn g() { } fn h() { } }", Vector("Module m?", "Union m::U?", "Fn m::g?", "Fn m::h?")),
        ("verus! { broadcast use { a::b, c::d;\nfn g() { } fn h() { } }", Vector("BroadcastUse ?", "Fn g?", "Fn h?")), ("verus! { broadcast group k { a::b,\nfn g() { } fn h() { } }", Vector("BroadcastGroup k?", "Fn g?", "Fn h?")),
        ("verus! { proof fn p() ensures\n// guarantee g\n#![verifier::proof_note(\"x\")\na > 1,\n{ }\nfn z() requires\n// assume r\na, { }\nfn y() { } }", Vector("Fn proof p? [ensures:  #g]", "Fn z? [requires: a #r]", "Fn y?")),
        ("verus! { proof fn p() ensures #![trigger f(a)\nfn z() { } fn y() { } }", Vector("Fn proof p? [ensures: ]", "Fn z?", "Fn y?")))) {
        val (got, _, r) = all(src)
        assert(r.hasError && got == want, s"$src: $got")
      }
    }

    * - {
      // ids: in contracts with other delimiters, of items in every kind of clause, and after a trailing comma
      for ((src, want) <- Vector(
        ("#[verus_spec { requires\n// assume x\na }] fn f() { }", Vector("requires: a #x")), ("#[verus_spec[ requires\n// assume x\na ]] fn f() { }", Vector("requires: a #x")),
        ("verus! { fn f() ensures\n// guarantee x\n::core::a == 1, b { } }", Vector("ensures: ::core::a == 1 #x; b")))) {
        val (idx, r) = parse(src)
        assert(!r.hasError && r.warnings.isEmpty && labelled(idx.allItems(0), idx) == want, s"$src: ${errs(r)} ${labelled(idx.allItems(0), idx)}")
      }
      val (idx, r) = parse("verus! { assume_specification[ b ](x: u8) requires\n// assume a1\n({ spec fn g() -> bool recommends\n// assume a2\ntrue { true } g() }); exec const K: u8 ensures\n// guarantee k\nK > 1 { 2 } }")
      assert(!r.hasError && r.warnings.isEmpty && idx.allItems.elements.map(_.pathString.value).toVector == Vector("b", "b::g", "K"), errs(r))
      // an id is found by the path of any item with a contract
      assert(Vector(("b", "a1"), ("b::g", "a2"), ("K", "k"), ("b", "a2")).map { case (p, id) => idx.gumboClauses(String(p), String(id)).size.toInt } == Vector(1, 1, 1, 0))
      for ((src, n) <- Vector(("fn f() { loop invariant a,\n// invariant x\ndecreases b,\n// invariant y\n{ } }", 2), ("fn f() { let c = |x: u8| requires a,\n// assume x\n{ x }; }", 1), ("proof fn f() { assert(a) by(bit_vector) requires b,\n// assume x\n; }", 1),
        ("const C: u8 = {\n// case one\n1 };", 0), ("exec const C: u8 ensures a,\n// case one\n{ 1 }", 1), ("static S: u8 =\n// case one\n1;", 0))) {
        val (_, r) = parse(s"verus! { $src }")
        assert(!r.hasError && r.warnings.size == Z(n), s"$src: ${errs(r)} ${r.warnings}")
      }
      // and in attributes with any delimiter, also in `cfg_attr` and on loops
      for ((src, want) <- Vector(("#[cfg_attr(all(), verus_spec { requires\n// assume x\na })] fn f() { }", Vector("requires: a #x")),
        ("#[verus_spec] fn f() { #[verus_spec[invariant\n// invariant y\na]] loop { } }", Vector("invariant: a #y")))) {
        val (idx, r) = parse(src)
        assert(!r.hasError && r.warnings.isEmpty && labelled(idx.allItems(0), idx) == want, s"$src: ${errs(r)} ${labelled(idx.allItems(0), idx)}")
      }
    }

    * - {
      // what a user of the index asks: generics, types, shapes, heads, attributes of containers, and normalized names
      val (idx, r) = parse("""#![no_std] #![allow(x)]
        |pub(crate) unsafe fn f<'a, T: Tr<u8> + 'a, const N: usize = 3>(x: T) -> u8 where T: X { 1 }
        |struct A; struct B(u8); struct C { } static mut D: Vec<u8> = e; type F<T> = Vec<T>; const G: [u8; { const fn h() -> usize { 2 } h() }] = i;
        |impl<T> ! Send for S < T /* c */,u8 > { #![doc = "x"] fn j() { } }
        |verus! { spec /* c */ ( checked ) fn k() -> u8 { 1 } pub open ( in crate :: a ) spec fn l() -> u8 { 1 } }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      def item(n: Predef.String) = idx.allItems.elements.find(_.name.value == n).get
      assert(idx.attrs.elements.map(_.path.value).toVector == Vector("no_std", "allow") && item("f").attrs.isEmpty)
      assert(item("f").generics.elements.map(g => (g.name.value, g.isConst.value, g.text.value, text(idx, g.nameSpan))).toVector ==
        Vector(("'a", false, "'a", "'a"), ("T", false, "T: Tr<u8> + 'a", "T"), ("N", true, "const N: usize = 3", "N")), item("f").generics)
      assert(text(idx, item("f").headSpan) == "pub(crate) unsafe fn f<'a, T: Tr<u8> + 'a, const N: usize = 3>(x: T) -> u8 where T: X")
      assert(Vector("A", "B", "C").map(item(_).shapeOpt.get.name.value) == Vector("Unit", "Tuple", "Struct"))
      assert(item("D").qualifiers.elements.map(_.value) == Vector("mut") && Vector("D", "F", "G").map(item(_).typeText.value) == Vector("Vec<u8>", "Vec<T>", "[u8; { const fn h() -> usize { 2 } h() }]"))
      assert(item("h").pathString.value == "G::h" && item("k").mode.value == "spec(checked)" && item("l").publish.value == "open(in crate::a)", item("l").publish)
      val i = idx.items.elements.find(_.kind == RustItemKind.Impl).get
      assert(i.isNegativeImpl.value && i.traitOpt.get.value == "Send" && i.selfType.value == "S<T, u8>" && i.attrs.elements.map(a => (a.path.value, a.isInner.value)).toVector == Vector(("doc", true)) &&
        i.generics.elements.map(_.name.value) == Vector("T") && item("j").pathString.value == "<!Send for S<T, u8>>::j", (i.attrs, item("j").pathString))
    }
    * - {
      // step 8: the attribute form on loops, closures, calls, and locals, proof macros, and verus_verify, with the
      // verdicts of Verus itself at the pin (each with `use vstd::prelude::*;` and `#![feature(proc_macro_hygiene)]`)
      for (ok <- Vector(
        "#[cfg_attr(all(), inline, verus_spec(requires zz))] fn f() { }",
        "#[cfg_attr(all(), verus_spec(requires zz))] fn f() { }",
        "#[verifier(external_body, opaque)] fn f() { }",
        "#[verus_spec(ensures { true }, true)] const C: u8 = 1;",
        "#[verus_spec(opens_invariants { vstd::iset::ISet::empty() })] fn f() { }",
        "#[verus_spec(requires { true },)] fn f() { }",
        "#[verus_spec(requires true)] const C: u8 = 1;",
        "#[verus_spec(returns 1u8 decreases 1int when true)] const S: u8 = 1;",
        "#[verus_spec(with Tracked(a): zz -> b: zz ensures a == b)] const S: u8 = 1;",
        "#[verus_spec] fn f() { #[cfg_attr(all(), verus_spec(invariant zz))] loop { } }",
        "#[verus_spec] fn f() { #[verus_spec()] loop { } }",
        "#[verus_spec] fn f() { #[verus_spec(ensures x == x)] for x in 0..3 { } }",
        "#[verus_spec] fn f() { #[verus_spec(invariant true,)] loop { } }",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] #[verus_spec(decreases 1int)] loop { } }",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] #[verus_spec] for x in 0..3 { } }",
        "#[verus_spec] fn f() { #[verus_spec(invariant x == x)] for x in 0..3 { } }",
        "#[verus_spec] fn f() { #[verus_spec(it => ensures it == it)] for x in 0..3 { } }",
        "#[verus_spec] fn f() { #[verus_spec(it => invariant it == it)] loop { } }",
        "#[verus_spec] fn f() { #[verus_spec(it => invariant true)] for x in 0..3 { let it = 1; } }",
        "#[verus_spec] fn f() { #[verus_spec(it => invariant true)] while true { } }",
        "#[verus_spec] fn f() { #[verus_spec(requires true)] |x: u8| -> u8 { 1 } }",
        "#[verus_spec] fn f() { #[verus_spec(with => (Ghost(z), (Tracked(w), q)))] let y = g(1); proof! { z; w; q; } }",
        "#[verus_spec] fn f() { #[verus_spec(with => Ghost(mut z))] let y = g(1); proof! { z; } }",
        "#[verus_spec] fn f() { #[verus_spec(with => Ghost(z))] g(1); proof! { z; } }",
        "#[verus_spec] fn f() { #[verus_spec(with => Ghost(z))] let y = g(z); }",
        "#[verus_spec] fn f() { #[verus_spec(with => S(z))] let y = g(1); proof! { z; } }",
        "#[verus_spec] fn f() { #[verus_spec(with => z)] let y = g(1); proof! { z; } }",
        "#[verus_spec] fn f() { #[verus_spec(with |= Ghost(w))] let y = 1; }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] 'a: { } }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] { 1 } }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] 1 }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] m! { } }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] return 1 }",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] x; }",
        "#[verus_spec] fn f() { #[verus_spec(with a ==> b)] g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with p: Tracked(a), q: Ghost(b))] S { c: 1 }; }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a) => _ |= Ghost(w))] let y = g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a) => Ghost(z))] let y = g(1); proof! { assert(z == z); } }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a), => _)] g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a),)] g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] #[verus_spec(with Tracked(a))] g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] g(1) + 1; }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] g(1)??; }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] let y = x.g(1); }",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] Self::g(); }",
        "#[verus_spec] fn f() { #[verus_spec(with)] g(1); }",
        "#[verus_spec] fn f() { foo::proof_with!(Tracked(a)); loop { } }",
        "#[verus_spec] fn f() { g(1, #[verus_spec(with Tracked(a))] h()); }",
        "#[verus_spec] fn f() { if true { proof_with!(Tracked(a)); } g(1); }",
        "#[verus_spec] fn f() { let c = #[verus_spec(by(bit_vector))] |x: u8| -> u8 { x }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(r => ensures r == x)] |x: u8| -> u8 { r }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(r => requires r == r)] |x: u8| -> u8 { x }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(r: u8 => ensures r == x)] |x: u8| { x }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(r: u8 => ensures true)] |x| x; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(requires true)] |(x, y): (u8, u8)| -> u8 { 1 }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(requires true)] |mut x| -> u8 { 1 }; }",
        "#[verus_spec] fn f() { let c = #[verus_spec(requires x > 0 ensures x > 0)] |x: u8| -> u8 { x }; }",
        "#[verus_spec] fn f() { let x = #[verus_spec(ensures #![trigger g(1)] true)] |x: u8| -> u8 { 1 }; }",
        "#[verus_spec] fn f() { let x = #[verus_spec(requires true)] |Tracked(x): u8| -> u8 { 1 }; }",
        "#[verus_spec] fn f() { let x = #[verus_spec(with Tracked(a))] g(1) + 1; }",
        "#[verus_spec] fn f() { let x = 1 + #[verus_spec(with Tracked(a))] g(1); }",
        "#[verus_spec] fn f() { let y = { proof_decl! { let ghost x = 1int; } 1 }; }",
        "#[verus_spec] fn f() { match 1 { _ => #[verus_spec(with Tracked(a))] g(1), } }",
        "#[verus_spec] fn f() { proof_decl! { { let ghost q = 1int; } } proof! { assert(q == 1); } }",
        "#[verus_spec] fn f() { proof_decl! { if true { } let ghost x: int = 1; } proof! { assert(x == 1); } }",
        "#[verus_spec] fn f() { proof_decl! { let ghost a = 1int; } #[verus_spec(with => a)] let y = g(1); }",
        "#[verus_spec] fn f() { proof_decl! { let ghost x = 1int; fn k() { } } k(); }",
        "#[verus_spec] fn f() { proof_decl! { let ghost x; let tracked y = 1int; x = 2; } proof! { assert(x == y); } }",
        "#[verus_spec] fn f() { proof_decl! { let tracked Tracked(b) = c; } proof! { b; } }",
        "#[verus_spec] fn f() { proof_decl! { proof_with!(+); } }",
        "#[verus_spec] fn f() { proof_decl!(let ghost x = 1int;); proof! { x; } }",
        "#[verus_spec] fn f() { proof_with! { |= Ghost(x) } 1 }",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } ; g(1); }",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } g(1); }",
        "#[verus_spec] fn f() { proof_with!(); loop { } }",
        "#[verus_spec] fn f() { proof_with!(|= Ghost(1int)); if true { } }",
        "#[verus_spec] fn f() { proof_with!(p: Tracked(a)); let x = S { c: 1 }; }",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)); #[allow(unused)] g(1); }",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)); g(1); }",
        "#[verus_spec] fn f() { proof! { assert(true) } g(); }",
        "#[verus_spec] fn f() { proof! { let x = 1int; } proof! { assert(x == 1); } }",
        "#[verus_spec] fn f() { proof! { let x; x = 1; } }",
        "#[verus_spec] fn f() { vstd::prelude::proof! { assert(zz); } vstd::prelude::proof_with! { + } g(1); }",
        "#[verus_spec] fn f(o: Option<u8>) { #[verus_spec(invariant x == x)] while let Some(x) = o { } }",
        "#[verus_spec] fn f(y: u8) { #[verus_spec(with p: Ghost(a) , |= w)] S { c: 1 }; }",
        "#[verus_verify()] struct S { a: u8 }",
        "#[verus_verify(dual_spec(g), open, closed)] fn f() -> u8 { 1 }",
        "#[verus_verify(dual_spec)] fn f() -> u8 { 1 }",
        "#[verus_verify(external_body)] fn f() { }",
        "#[verus_verify(reject_recursive_types(T), external)] struct S<T>(T);",
        "#[verus_verify(rlimit(2), spinoff_prover)] fn f() { }",
        "#[verus_verify] mod m { }",
        "#[verus_verify] trait T { fn f() { proof_with!(Tracked(a)); loop { } } }",
        "fn f() { { proof_decl! { let ghost x = 1int; } } proof! { assert(x == 1); } }",
        "fn f() { #[verus_spec(invariant true)] loop { proof_with!(Tracked(a)); loop { } } }",
        "fn f() { proof_with! { Tracked(a) } loop { } }",
        "trait T { #[verus_spec(with Tracked(a): Tracked<u8>)] fn f() { } }",
        "verus! { fn f() { #[verus_spec(invariant true)] loop { } } }",
        "verus! { fn f() { proof_decl! { let ghost x = 1int; } assert(x == 1); } }",
        "verus! { fn f() { proof_with!(Tracked(a)); loop { } } }")) assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector(
        "#[cfg_attr(all(), verus_spec)] fn f() { proof_with!(Tracked(a)); loop { } } ",
        "#[verus_spec(atomically (u) { (a: u8) -> (b: u8), requires { true } })] fn f() { } ",
        "#[verus_spec(decreases 1int when true returns 1u8)] const S: u8 = 1; ",
        "#[verus_spec(invariant true)] fn f() { } ",
        "#[verus_spec(requires { true } ensures true)] fn f() { } ",
        "#[verus_spec(requires true, { true })] fn f() { } ",
        "#[verus_spec(requires true)] macro_rules! m { () => { } } ",
        "#[verus_spec] #[verus_verify] fn f() { } ",
        "#[verus_spec] const C: u8 = { proof_with!(Tracked(a)); loop { } }; ",
        "#[verus_spec] fn f() { #[verus_spec((a, b) => invariant true)] for x in 0..3 { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant { true }, true)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant &&& true &&& true)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] #[verus_spec(decreases 1int)] for x in 0..3 { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] #[verus_spec(invariant_except_break true)] for x in 0..3 { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant true)] loop { }.g(); } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant x: true)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(invariant_except_break true invariant true)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(r: u8 => invariant true)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(requires true)] let y = g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with &&& a)] g(); } ",
        "#[verus_spec] fn f() { #[verus_spec(with => *x)] g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with => Tracked(x.y))] g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= Ghost(1int))] { 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] -g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] [1]; } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] if true { }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] loop { } } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] match 1 { _ => {} }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with |= w)] unsafe { }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with 0: Ghost(a))] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with a: g(1))] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with p: crate::Ghost(1))] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with p: Ghost(a), q)] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with p: Tracked(a))] g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with p)] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a) => Ghost(z))] let y; } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a) requires true)] g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] -g(1); } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] (g(1)) } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] { g(1) } } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] <u8>::g(); } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] if true { } } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] m!(); } ",
        "#[verus_spec] fn f() { #[verus_spec(with Tracked(a))] S { c: 1 }; } ",
        "#[verus_spec] fn f() { #[verus_spec] #[verus_spec(invariant true)] for x in 0..3 { } } ",
        "#[verus_spec] fn f() { #[verus_spec] let x = 1; } ",
        "#[verus_spec] fn f() { fn k() { proof_with!(Tracked(a)); loop { } } } ",
        "#[verus_spec] fn f() { let c = #[verus_spec((x, z) => ensures true)] |x: u8| -> (u8, u8) { (1, 1) }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(default_ensures true)] |x: u8| -> u8 { x }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(no_unwind)] |x: u8| -> u8 { x }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(r: Vec<u8> => ensures true)] |x| x; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(requires true)] |_| -> u8 { 1 }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(requires true)] |x: u8| -> u8 { proof_with!(Tracked(a)); loop { } }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(returns 1u8)] |x: u8| -> u8 { x }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec(x => ensures true)] |(x, y): (u8, u8)| -> u8 { 1 }; } ",
        "#[verus_spec] fn f() { let c = #[verus_spec] |x: u8| { x }; } ",
        "#[verus_spec] fn f() { let ghost x = 1; } ",
        "#[verus_spec] fn f() { let x = #[verus_spec(requires true)] |(x, y)| -> u8 { 1 }; } ",
        "#[verus_spec] fn f() { let x = proof_with!(Tracked(a)); g(1); } ",
        "#[verus_spec] fn f() { mod m { fn k() { proof_with!(Tracked(a)); loop { } } } } ",
        "#[verus_spec] fn f() { proof_decl! { ghost x = 1; } } ",
        "#[verus_spec] fn f() { proof_decl! { let Tracked(x) = y; } } ",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } #[verus_spec(with Tracked(a))] let x = g(1); } ",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } let x = 1; } ",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } loop { } } ",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) } proof_with! { Ghost(b) } g(1); } ",
        "#[verus_spec] fn f() { proof_with! { Tracked(a) }; ; g(1); } ",
        "#[verus_spec] fn f() { proof_with!(|= w); ; } ",
        "#[verus_spec] fn f() { proof_with!(|= w); m!{} } ",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)) g(1); } ",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)); g(1) + 1; } ",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)); let x; } ",
        "#[verus_spec] fn f() { proof_with!(Tracked(a)); return g(1); } ",
        "#[verus_spec] fn f() { proof_with!(with Tracked(a)); g(1); } ",
        "#[verus_spec] fn f() { proof! { x &&& y } } ",
        "#[verus_spec] fn f() { struct S; impl S { fn k() { proof_with!(Tracked(a)); loop { } } } } ",
        "#[verus_spec] mod m { } ",
        "#[verus_spec] trait T { } ",
        "#[verus_spec] use a::b; ",
        "#[verus_verify(a::b)] struct S { a: u8 } ",
        "#[verus_verify(dual_spec, open)] struct S { a: u8 } ",
        "#[verus_verify(dual_spec(a::b))] fn f() -> u8 { 1 } ",
        "#[verus_verify(foo)] fn f() { } ",
        "#[verus_verify(rlimit(2) spinoff_prover)] fn f() { } ",
        "#[verus_verify] const C: u8 = { proof_with!(Tracked(a)); loop { } }; ",
        "#[verus_verify] impl S { fn f() { proof_with! { Tracked(a) } loop { } } } struct S; ",
        "extern \"C\" { #[verus_spec(with Tracked(a): Tracked<u8>)] fn f(); } ",
        "fn f() { let c = #[verus_spec(requires true)] |x: u8| -> u8 { proof_with!(Tracked(a)); loop { } }; } ",
        "fn f() { proof! { let x = ; } } ",
        "fn f(#[verus_spec] x: u8) { } ",
        "struct S { #[verus_spec] x: u8 } ",
        "trait T { #[verus_spec(with Tracked(a): Tracked<u8>)] fn f(); } ",
        "verus! { #[verifier(a::b)] fn f() { } } ",
        "verus! { #[verifier] fn f() { } } ",
        "verus! { fn f() { #[verus_spec(with Tracked(a))] let x = 1; } } ")) assert(parse(bad)._2.hasError, s"accepted: $bad")
    }


    * - {
      // step 8: what the clauses in attributes on loops and closures see; they are in the order of the source
      val src = """#[verus_spec] fn f(o: Option<u8>) {
        |  #[verus_spec(it => invariant Q1 ensures Q2)] for x in 0..3 { Q3; }
        |  #[verus_spec(invariant Q4 ensures Q5)] while let Some(y) = o { }
        |  let c = #[verus_spec(r => requires Q6 ensures Q7)] |p: u8| -> u8 { Q8 };
        |  #[verus_spec(invariant Q9)] while { let d = #[verus_spec(requires Q10)] |q: u8| -> u8 { q }; d(1) > 0 } { }
        |}""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      // the iterator's name is visible in the loop's clauses and body, its pattern not in `ensures` (a `let` is visible in all of its block)
      assert(Vector("Q1", "Q2", "Q3", "Q4", "Q5", "Q6", "Q7", "Q8").map(seesAt(idx, _)) ==
        Vector("c it o x", "c it o", "c it o x", "c o y", "c o y", "c o p", "c o p r", "c o p"), Vector("Q1", "Q2", "Q3", "Q4", "Q5", "Q6", "Q7", "Q8").map(seesAt(idx, _)))
      assert(idx.allBindings.elements.exists(b => b.name.value == "it" && b.kind == BindingKind.Iterator && b.mode.value == "ghost"))
      assert(fn(idx, "f").innerClauses.elements.map(c => s"${text(idx, c.ownerSpan)} ${c.keyword.value}").toVector ==
        Vector("for invariant", "for ensures", "while invariant", "while ensures", "| requires", "| ensures", "while invariant", "| requires"), fn(idx, "f").innerClauses)
      // both forms give a loop the same clauses
      val (idx2, r2) = parse("verus! { fn g(a: u8) { loop invariant a > 0, decreases a { } } }\n#[verus_spec] fn h(a: u8) { #[verus_spec(invariant a > 0 decreases a)] loop { } }")
      def plain(p: Predef.String) = fn(idx2, p).innerClauses.elements.map(c => (c.context.name.value, c.keyword.value, c.entries.elements.map(e => text(idx2, e.span)).toVector)).toVector
      assert(!r2.hasError && plain("g") == plain("h") && fn(idx2, "h").innerClauses.elements.forall(_.form == SpecForm.Attribute), (errs(r2), plain("g"), plain("h")))
    }

    * - {
      // step 8: `with` on calls and locals, and the proof macros; what each declares, and what is a use
      val src = """#[verus_spec] fn f(t: u8) {
        |  #[verus_spec(with Tracked(t), Ghost(1) => (Ghost(z), w) |= Ghost(v))] let y = g(Q1);
        |  proof_with!(Tracked(t) => Ghost(u)); let e = g(1);
        |  proof_with!(Tracked(t) => Ghost(n)); g(1);
        |  #[verus_spec(with p: Ghost(1))] S { a: 1 };
        |  proof_decl! { let ghost a = 1int; assert(Q2); { let ghost q = 1int; } }
        |  proof! { let b = 1int; Q3; }
        |  Q4;
        |}
        |fn k() { proof_with!(+); g(1); }""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      // only `Ghost(x)` and `Tracked(x)` in the results of a `let` declare: `z` and `u`, in the block, before the `let`
      assert(seesAt(idx, "Q1") == "a e t u y z" && seesAt(idx, "Q4") == "a e t u y z", (seesAt(idx, "Q1"), seesAt(idx, "Q4")))
      assert(Vector("z", "u").forall(x => idx.allBindings.elements.exists(b => b.name.value == x && b.kind == BindingKind.Let && b.mode.value == "ghost")))
      assert(seesAt(idx, "Q2") == "a e t u y z" && seesAt(idx, "Q3") == "a b e t u y z", (seesAt(idx, "Q2"), seesAt(idx, "Q3")))
      // each `with` is a clause of the call, its arguments or fields are entries, and its results parts
      assert(clauseText(idx, fn(idx, "f").innerClauses) == Vector("with: Tracked(t) ; Ghost(1) | => (Ghost(z), w) | |= Ghost(v)", "with: Tracked(t) | => Ghost(u)",
        "with: Tracked(t) | => Ghost(n)", "with: Ghost(1)"), clauseText(idx, fn(idx, "f").innerClauses))
      assert(fn(idx, "f").innerClauses.elements.forall(c => c.context == ClauseContext.Call && c.form == SpecForm.Attribute))
      // outside the code of an attribute `proof_with!` does nothing
      assert(fn(idx, "k").innerClauses.isEmpty && idx.regions.elements.exists(_.reason.value == "proof_with outside verus_spec"))
      // `verus_verify` on an impl gives `proof_with!` to its functions, on a module not
      for ((src, bad) <- Vector(("#[verus_verify] impl S { fn f() { proof_with!(Tracked(a)); loop { } } }", true),
        ("#[verus_verify] mod m { fn f() { proof_with!(Tracked(a)); loop { } } }", false),
        ("#[verus_spec] fn f() { mod m { fn k() { proof_with!(Tracked(a)); loop { } } } }", true),
        ("fn f() { let c = #[verus_spec(requires true)] |x: u8| -> u8 { proof_with!(Tracked(a)); loop { } }; }", true))) assert(parse(src)._2.hasError.value == bad, src)
    }

    * - {
      // step 8: rules found by one-token edits judged by Verus, which hold for any Rust: suffixes of numbers, the
      // conditions of `cfg` and the attributes of `cfg_attr`, what follows the arguments of an attribute, `..=` without
      // an end, keywords as names, and the arguments of `verus_verify`
      for (ok <- Vector("fn f() { let a = 1u8 + 2i128 + 3usize + 0x1f + 0xffu8 + 0b1u8 + 0o7i8; let b = 1.5f32 + 2f64 + 1e3 + 1e-3f64 + 1_000.0 + 0.0e+00 + 0e9 + 1.0f16 + 2f128; }",
          "verus! { spec fn f() -> int { 1int + 2nat as int } }", "#[cfg(all(unix, not(target_os = \"linux\"), any(test, doc)))] fn f() { }",
          "#[cfg(true)] fn f() { }", "#[cfg_attr(feature = \"x\", derive(Debug), allow(dead_code),)] struct S;", "#[cfg_attr(docsrs, doc(cfg(feature = \"x\")))] fn f() { }",
          "#[doc = \"x\"] #[rustfmt::skip] #[path(a)] fn f() { }", "fn f() { match 1 { 1u8..=3 => { } _ => { } } let r = 1..; let s = ..=2; }",
          "#[verus_verify(rlimit(2), spinoff_prover)] fn f() { }", "#[verus_verify(rlimit(infinity))] fn f() { }", "#[verus_verify(rlimit = 2)] fn f() { }",
          "#[verus_verify(rlimit(2, ))] fn f() { }", "fn f(self: u8, Self(x): S) { }")) assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector("fn f() { let a = 0id; }", "verus! { fn f() requires 1id > 0 { } }", "#[verus_spec] fn f() { proof! { assert(1id > 0); } }", "fn f() { let a = 1int; }", "fn f() { let a = 1.5u8; }", "fn f() { let a = 1e3u8; }", "fn f() { match 1 { 0x1i33 => { } } }",
          "#[cfg((), x)] fn f() { }", "#[cfg(all= ())] fn f() { }", "#[cfg(a = b)] fn f() { }", "#[cfg(fn())] fn f() { }", "#[cfg_attr(all(); x)] fn f() { }",
          "#[cfg_attr(all(), , x)] fn f() { }", "#[cfg_attr(all(), x(1);)] fn f() { }", "#[x(1); ] fn f() { }", "#[verus_spec = (ensures true)] fn f() { }",
          "fn f() { for k in 0..= { } }", "fn f() { let x = ..=; }", "fn f() { let mut fn = 0; }", "fn f() { S { fn: 1 }; }", "fn f() { S { , c: 1 }; }",
          "#[verus_verify(rlimit())] fn f() { }", "#[verus_verify(rlimit(a))] fn f() { }", "#[verus_verify(rlimit= (2))] fn f() { }",
          "#[verus_spec] fn f() { let c = #[verus_spec(r: => ensures true)] |p: u8| p; }", "#[verus_spec] fn f() { proof_with! { |= | Ghost(1u8) } g(1); }")) assert(parse(bad)._2.hasError, s"accepted: $bad")
    }

    * - {
      // speed: files parsed in parallel give what each gives alone, in their order, whatever the number of cores
      val files = ISZ((for (i <- 0 until 40) yield (Some(String(s"f$i.rs")): Option[String],
        String(s"// BEGIN m$i\n/** guarantee g$i */\nfn f$i(x: u8) -> u8 { x }\n// END m$i\n${if (i % 7 == 0) "fn bad(" else ""}"))): _*)
      def digest(r: (RustIndex, ISZ[org.sireum.message.Message])): Predef.String =
        s"${r._1.allItems.elements.map(i => s"${i.pathString.value}${i.clauses.elements.map(_.keyword.value)}${i.innerClauses.elements.map(_.keyword.value)}${i.uncertain}")}|${r._1.markers.size}|${r._1.docIds.elements.map(_.id.value)}|" +
          s"${r._1.allScopes.elements.map(x => (x.id.toInt, x.parent.toInt, x.span.offset.toInt))}|${r._1.allBindings.elements.map(x => (x.name.value, x.scope.toInt, x.kind.string.value))}|" +
          s"${r._1.regions.elements.map(_.reason.value)}|${r._2.elements.map(m => s"${m.posOpt} ${m.text}")}"
      val one = files.elements.map(f => digest(RustItemParser.parseFile(f._1, f._2)))
      for (cores <- Vector(1, 2, 4, 0)) assert(RustItemParser.parseFiles(files, Z(cores)).elements.map(digest) == one, cores)
      assert(one(0).contains("f0") && one(0).contains("g0") && one(7).contains("Unclosed"), one(7))
      // the messages are those a caller's reporter gets (the parser's record holds a copy of it in Slang code)
      val r = org.sireum.message.Reporter.create
      RustItemParser.parseText(files(7)._1, files(7)._2, r)
      assert(RustItemParser.parseFile(files(7)._1, files(7)._2)._2.elements.map(_.text.value) == r.messages.elements.map(_.text.value) && r.messages.size > 1, r.messages)
    }

    * - {
      // Codex review p5: each finding that a run shows
      def ids(idx: RustIndex): Vector[Predef.String] = for (i <- idx.allItems.elements.toVector; c <- i.clauses.elements ++ i.innerClauses.elements; e <- c.entries.elements;
        g <- e.gumboOpt match { case Some(g) => Vector(g.id.value); case _ => Vector() }) yield s"${i.name.value}/${c.keyword.value}:$g"
      // 1: a constant's attribute is read after its value, and a label stays with one entry
      val (i1, r1) = parse("#[verus_spec(ensures ({\n while false invariant\n // invariant inner\n true\n {}\n true\n}))]\nconst C: u8 = {\n #[verus_spec(invariant true ensures true decreases 0)]\n while false {}\n 0\n};")
      assert(ids(i1) == Vector("C/invariant:inner") && !r1.hasError, (ids(i1), errs(r1)))
      assert(i1.allItems(0).innerClauses.elements.map(_.keywordSpan.offset.toInt).toVector.sorted == i1.allItems(0).innerClauses.elements.map(_.keywordSpan.offset.toInt).toVector)
      // 2: contracts and their scopes in a field's type and a discriminant are kept
      val (i2, r2) = parse("struct S {\n a: [u8; {\n #[verus_spec(invariant\n // invariant inv\n true)]\n while false {}\n 0\n }],\n}\nenum E { A = { let x = 1; x } }")
      assert(ids(i2) == Vector("S/invariant:inv") && !r2.hasError && i2.allBindings.elements.exists(_.name.value == "x"), (ids(i2), errs(r2)))
      // 3: an item nested in a closure with verus_spec has that closure's context
      val (i3, _) = parse("fn outer() {\n let _ = #[verus_spec] || -> () {\n fn nested() {\n proof_with!(=> Ghost(z));\n let _ = g();\n }\n };\n}")
      assert(!i3.regions.elements.exists(_.reason.value == "proof_with outside verus_spec") && i3.allBindings.elements.exists(_.name.value == "z"))
      // 4: proof_with! in an attribute's payload has no effect
      assert(!parse("#[verus_spec]\nfn f() {\n #[verus_spec(invariant ({\n proof_with!(Ghost(0));\n true\n }))]\n while false {}\n}")._2.hasError)
      // (and the nested items in source order, Claude review p6 finding 2: `inner_fn`'s label is not also the constant's)
      val (i1b, r1b) = parse("#[verus_spec(ensures ({\n fn inner_fn() ensures\n // guarantee g_in\n true\n {}\n true\n}))]\nconst C: u8 = {\n fn v1() {}\n 0\n};")
      assert(ids(i1b) == Vector("inner_fn/ensures:g_in") && !r1b.hasError && i1b.allItems.elements.map(_.name.value).toVector == Vector("C", "inner_fn", "v1"), (ids(i1b), errs(r1b)))
      // 5: the item after a damaged prefix is uncertain, also nested in a body (Claude review p6 finding 4)
      for (src <- Vector("verus! {\n pub unsafe exex fn f() {}\n}", "fn outer() {\n pub exex fn f() {}\n}", "verus! {\n fn outer() {\n  pub open spex fn f() -> int { 1 }\n }\n}"))
        assert(parse(src)._1.allItems.elements.exists(i => i.name.value == "f" && i.uncertain.value), src)
      assert(!parse("fn outer() {\n junk + ;\n fn f() {}\n}")._1.allItems.elements.exists(i => i.name.value == "f" && i.uncertain.value))
      assert(!parse("@@ junk ;\nfn b() { }")._1.allItems.elements.exists(i => i.name.value == "b" && i.uncertain.value))
      // 6: a label before the first keyword of a statement's contract is reported
      assert(parse("fn f() {\n #[verus_spec(\n // invariant lost\n invariant true\n )]\n loop {}\n}")._2.warnings.elements.exists(_.text.value.contains("lost")))
      // 9, 10: nightly cfg predicates and Rust 2015 names
      for (ok <- Vector("#![feature(cfg_version)]\n#[cfg(version(\"1.42\"))]\nfn f() {}", "#[cfg(accessible(::std::x))] fn f() { }", "fn f() {\n let mut async = 0; let try = 1; S { await: 1 };\n}"))
        assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
      // 11: an attribute nested past the limit is reported
      val deep = "#[" + "cfg_attr(all(), " * 140 + "a b" + ")" * 140 + "] fn f() {}"
      assert(parse(deep)._2.errors.elements.exists(_.text.value.startsWith("Nesting deeper")))
    }
    * - {
      // step 9: the Verus macros with Verus code (§4.J), with the verdicts of Verus itself at the pin (its macros imported
      // from `calc_macro`, `invariant`, `atomic_ghost`, `atomic`, `seq_lib`, `set_lib`, `map`, `multiset`, `pervasive`)
      // (Claude review p6, findings 6 and 10, judged with `vstd::imap`, `iset`, and `iset_lib` imported as well)
      for (ok <- Vector(
        "verus! { proof fn f(c: OpenInvariantCredit, i: AtomicInvariant<u8,u8,u8>) { open_atomic_invariant!(c => i => inner => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_atomic_invariant!(&i => inner => { }); } }",
        "verus! { fn f(i: LocalInvariant<u8,u8,u8>) { open_local_invariant!(&i => inner => { }); } }",
        "verus! { proof fn f(c: Tracked<OpenInvariantCredit>, i: AtomicInvariant<u8,u8,u8>) { open_atomic_invariant_in_proof!(c => &i => inner => { }); } }",
        "verus! { proof fn f(a: bool) { let _ = vstd::assert_by_contradiction!(a, { }); } }",
        "verus! { proof fn f(a: bool, x: u8) { match x { _ => vstd::assert_by_contradiction!(a, { }), } } }",
        "verus! { proof fn f(a: bool) { vstd::assert_by_contradiction!(a, { }); } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _> } spec fn wf(&self) -> bool { invariant on a is (tracked v: u64, g: u64) { true } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _> } spec fn wf(&self) -> bool { invariant on a forall || is (v: u64, g: u64) { true } } } }",
        "verus! { proof fn f() { calc!{ (==) 1int; { } 1int; } } }",
        "verus! { proof fn f(s: Seq<int>) { assert_seqs_equal!(s, s); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>) { atomic_with_ghost!(a => load(); update prev -> next; ghost g => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>) { atomic_with_ghost!(a => load(); returning ret; ghost g => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>) { atomic_with_ghost!(a => load(); g => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { assert_maps_equal!(m, b, k: Seq::<int> => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { assert_maps_equal!(m, b, k: int => { }); } }",
        "verus! { proof fn f(m: Map<(int,int),int>) { assert_maps_equal!(m, m, k: (int, int) => { }); } }",
        "verus! { proof fn f(m: Map<&'static u8,int>) { assert_maps_equal!(m, m, k: &u8 => { }); } }",
        "#[verus_spec] fn f() { proof! { let s = seq![1int, 2]; } }",
        "#[verus_spec] fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner => { }); }",
        "fn f() { let s = seq![1, 2]; }",
        "verus! { fn f(a: &PAtomicU64, Tracked(g): Tracked<u64>) { let r = atomic_with_ghost!(a => load(); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(*a => load(); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => compare_exchange(1, 2); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => fetch_add(1); g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => fetch_add(1); update prev -> next; returning ret; ghost g => { prev; next; ret; g; }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => fetch_max(1); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); ghost g => { } ); r; } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); ghost g => { }); g; } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); ghost g => { let g = 1; }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => no_op(); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => store(1,); ghost g => { }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { let r = peek_atomic_update!(au, x => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { let r = try_open_atomic_update!(au, x => { Ok(x) }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, _ => { }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, (x, y) => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, mut x => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, Some(x) => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, x => { x }); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { let x = open_atomic_invariant!(i => inner => { 1 }); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(&i => inner => { let x = 1; }); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner => { }); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner => { inner; }); inner; } }",
        "verus! { fn f(i: &LocalInvariant<u8, u8, u8>) { open_local_invariant!(i => inner => { }); } }",
        "verus! { proof fn f() { assert(seq![1int, 2] =~= seq![1int, 2]); } }",
        "verus! { proof fn f() { calc! { ((==)) 1int; { } 1int; } } }",
        "verus! { proof fn f() { calc! { (<=) 1int; (==) { } 1int; (<) { } 2int; } } }",
        "verus! { proof fn f() { calc! { (<==>) true; (==) { } true; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; ((==)) { } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { } 1int; { } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { } 1int; }; } }",
        "verus! { proof fn f() { calc! { (==) 1int; { 1int } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { calc! { (==) 1int; { } 1int; } } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { let x = 1int; } x; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; {} 1int; {} 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; == { } 1int; } } }",
        "verus! { proof fn f() { calc! { (==) seq![1int]; { } seq![1int]; } } }",
        "verus! { proof fn f() { calc! { (==>) true; (<==>) { } true; } } }",
        "verus! { proof fn f() { calc! { (==>) true; { } true; } } }",
        "verus! { proof fn f() { calc! { (>) 2int; (>=) { } 1int; (==) { } 1int; } } }",
        "verus! { proof fn f() { calc! { (>=) 2int; (>) { } 1int; } } }",
        "verus! { proof fn f() { calc! { == 1int; { } 1int; } } }",
        "verus! { proof fn f() { calc!((==) 1int; { } 1int;); } }",
        "verus! { proof fn f() { let s = imap![1int => 2int]; let t = iset![1int]; } }",
        "verus! { proof fn f() { let s = map![1int => 2int, 3 => 4]; } }",
        "verus! { proof fn f() { let s = map![1int => 2int,]; let t = map![]; } }",
        "verus! { proof fn f() { let s = seq!(1int, 2int); let t = seq!{1int}; } }",
        "verus! { proof fn f() { let s = seq![]; } }",
        "verus! { proof fn f() { let s = seq![1int, 2,]; } }",
        "verus! { proof fn f() { let s = seq![1int; 3]; } }",
        "verus! { proof fn f() { let s = seq![forall|i: int| i == i]; } }",
        "verus! { proof fn f() { let s = seq![seq![1int], seq![2int]]; let m = map![1int => seq![2int]]; } }",
        "verus! { proof fn f() { let s = set![1int, 2]; } }",
        "verus! { proof fn f(a: bool) { assert_by_contradiction!(a, { }); } }",
        "verus! { proof fn f(a: bool) { assert_by_contradiction!(a, { assume(false); }); } }",
        "verus! { proof fn f(a: bool) { vstd::assert_by_contradiction!(a, { assume(false); }); } }",
        "verus! { proof fn f(a: IMap<int, int>, b: IMap<int, int>) { assert_imaps_equal!(a == b); } }",
        "verus! { proof fn f(a: IMap<int, int>, b: IMap<int, int>) { assert_imaps_equal!(a, b, x: int => { }); } }",
        "verus! { proof fn f(a: ISet<int>, b: ISet<int>) { assert_isets_equal!(a == b); assert_isets_equal!(a, b, x: int => { }); } }",
        "verus! { proof fn f(a: Map<int, int>, b: Map<int, int>) { assert_maps_equal!(a, b, k => { assert(a[k] == b[k]); }); } }",
        "verus! { proof fn f(a: Multiset<int>, b: Multiset<int>) { assert_multisets_equal!(a, b, x: int => { }); } }",
        "verus! { proof fn f(a: Multiset<int>, b: Multiset<int>) { assert_multisets_equal!(a, b); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a == b, i => { assert(a[i] == b[i]); }); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a == b); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, a => { }); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, i => { assert(a[i] == b[i]); }); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, i => { i; }); i; } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal![a, b]; assert_seqs_equal!{a, b}; } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a == b, x => { }); } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a == b, x: int => { }); } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a == b); } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a, b, x: int => { }); } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a, b,); } }",
        "verus! { proof fn f(tracked au: AtomicUpdate<u8, u8, u8>) { open_atomic_update_in_proof!(au, x => { x }); } }",
        "verus! { proof fn f(tracked au: AtomicUpdate<u8, u8, u8>) { try_open_atomic_update_in_proof!(au, x => { x }); peek_atomic_update_in_proof!(au, x => { x }); } }",
        "verus! { proof fn f(tracked i: &AtomicInvariant<u8, u8, u8>, tracked c: OpenInvariantCredit) { open_atomic_invariant_in_proof!(c => i => inner => { }); } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ pub struct L<T> { pub a: AtomicU64<_, u64, _>, pub b: u64 } pub open spec fn wf(&self) -> bool { invariant on a with (b) is (v: u64, g: u64) { v == g && b == 0 } predicate { self.b == 0 } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, b: u64 } spec fn wf(&self) -> bool { invariant on a with (b) forall |i: int| where (i > 0) specifically (i) is (v: u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant a (v: u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a forall |i: int, j: int| is (v: u64, g: u64) { v == g && i == j } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } } } impl L { fn f(&self) { assert(self.wf()); } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { x } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } #[verifier::opaque] pub closed spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } } } }",
        "struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } } }")) assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector(
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => fetch_add(); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => frob(1); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load() ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); ghost (g) => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); ghost g => { }, ); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); returning (r); ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); returning ret; update prev -> next; ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); update prev -> next; ghost g => { }; ); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(); update prev; ghost g => { }); } }",
        "verus! { fn f(a: &PAtomicU64) { let r = atomic_with_ghost!(a => load(1); ghost g => { }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au => x => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, x => { x }, ); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, x => x); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, x | y => { x }); } }",
        "verus! { fn f(au: AtomicUpdate<u8, u8, u8>) { open_atomic_update!(au, x); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => (a, b) => { }); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner => { }, ); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner => inner); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => inner); } }",
        "verus! { fn f(i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant!(i => mut inner => { }); } }",
        "verus! { proof fn f() { calc! { (!=) 1int; { } 2int; } } }",
        "verus! { proof fn f() { calc! { (<) 1int; (<=) { } 1int; (>) { } 0int; } } }",
        "verus! { proof fn f() { calc! { (<==>) true; (==>) { } true; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; (==) 1int; } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { } 1int } } }",
        "verus! { proof fn f() { calc! { (==) 1int; { } 1int; (==) } } }",
        "verus! { proof fn f() { calc! { (==) 1int; } } }",
        "verus! { proof fn f() { let s = map![1int => 2int => 3int]; } }",
        "verus! { proof fn f() { let s = map![1int => 2int, 3]; } }",
        "verus! { proof fn f() { let s = map![1int, 2int]; } }",
        "verus! { proof fn f() { let s = seq![@1int]; } }",
        "verus! { proof fn f() { let s = seq![1int +]; } }",
        "verus! { proof fn f() { let s = seq![1int => 2]; } }",
        "verus! { proof fn f() { let s = seq![1int, 2; 3]; } }",
        "verus! { proof fn f() { let s = seq![1int, 2int;]; } }",
        "verus! { proof fn f() { let s = seq![1int,, 2]; } }",
        "verus! { proof fn f() { let s = seq![1int; 3,]; } }",
        "verus! { proof fn f() { let s = seq![1int: int]; } }",
        "verus! { proof fn f() { let s = seq![x &&& y]; } }",
        "verus! { proof fn f() { let s = set![1int, mut]; } }",
        "verus! { proof fn f() { let s = set![1int; 2]; } }",
        "verus! { proof fn f() { let x = calc! { (==) 1int; { } 1int; }; } }",
        "verus! { proof fn f(a: bool) { vstd::assert_by_contradiction!(a, { }, 1); } }",
        "verus! { proof fn f(a: bool) { vstd::assert_by_contradiction!(a, assume(false)); } }",
        "verus! { proof fn f(a: bool) { vstd::assert_by_contradiction!(a); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a == b,); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, (i, j) => { }); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, i => { }, ); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, i => a); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a, b, i: int => { }); } }",
        "verus! { proof fn f(a: Seq<int>, b: Seq<int>) { assert_seqs_equal!(a); } }",
        "verus! { proof fn f(a: Set<int>, b: Set<int>) { assert_sets_equal!(a, b, x => { },); } }",
        "verus! { proof fn f(tracked i: &AtomicInvariant<u8, u8, u8>) { open_atomic_invariant_in_proof!(i => inner => { }); } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(x: u8) -> bool { invariant on a is (v: u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, v: u64) { v == v } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is ((v, w): u64, g: u64) { v == g } } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { v == g } bogus } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } } }",
        "verus! { struct_with_invariants!{ spec fn wf(&self) -> bool { predicate { true } } struct L { a: u64 } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a forall |i: int| is (i: u64, g: u64) { true } } } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_atomic_invariant!(c => &i => inner => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_local_invariant!(c => &i => inner => { }); } }",
        "verus! { proof fn f(i: AtomicInvariant<u8,u8,u8>) { open_atomic_invariant!(&i => inner => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { proof { open_atomic_invariant!(&i => inner => { }); } } }",
        "verus! { fn f(i: AtomicInvariant<u8,u8,u8>) { proof { open_atomic_invariant_in_proof!(&i => inner => { }); } } }",
        "verus! { fn f(i: Tracked<AtomicInvariant<u8,u8,u8>>) { assert(true) by { open_atomic_invariant!(i.borrow() => inner => { }); } } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { atomic_with_ghost!(a => load(); update => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { atomic_with_ghost!(a => load(); returning => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { atomic_with_ghost!(a => load(); ghost _ => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { atomic_with_ghost!(a => load(); update _ -> next; ghost g => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { assert_maps_equal!(m, m, _ => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_atomic_invariant!(&i => _ => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { assert_maps_equal!(m, b, k: Seq<int> => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_atomic_update!(au, ref x => { }); } }",
        "verus! { fn f(a: AtomicU64<_, u64, _>, i: AtomicInvariant<u8,u8,u8>, c: OpenInvariantCredit, m: Map<int,int>, b: Map<int,int>, au: AtomicUpdate<u8,u8,u8>, s: Seq<int>) { open_atomic_update!(au, x @ _ => { }); } }",
        "verus! { proof fn f() { calc!((==) 1int; { } 1int) } }",
        "verus! { proof fn f() { calc!((==) 1int; { } 1int;) } }",
        "verus! { proof fn f(s: Seq<int>) { assert_seqs_equal!(s, s) } }",
        "verus! { struct_with_invariants!{ struct L(AtomicU64<_, u64, _>); spec fn wf(&self) -> bool { predicate { true } } } }",
        "verus! { proof fn f() { calc!{ (==) 1int; { } 1int } } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, } spec fn wf(&self) -> bool { invariant on a forall |i| is (v: u64, g: u64) { true } } } }")) assert(parse(bad)._2.hasError, s"accepted: $bad")
    }


    * - {
      // step 9: what the macros declare for their blocks, and nothing outside them (a `let` is visible in all of its block)
      val src = """verus! { proof fn f(a: Seq<int>, b: Seq<int>, m: Map<int, int>) {
        |  assert_seqs_equal!(a, b, i => { Q1; });
        |  assert_maps_equal!(m, m, k: int => { Q2; });
        |  calc! { (==) a; { let w = 1int; Q3; } b; }
        |  Q4;
        |}
        |fn g(c: u8, au: AtomicUpdate<u8, u8, u8>, p: &PAtomicU64) {
        |  open_atomic_invariant!(&c => inner => { Q5; });
        |  open_atomic_update!(au, (x, y) => { Q6; });
        |  let r = atomic_with_ghost!(p => fetch_add(1); update prev -> next; returning ret; ghost g => { Q7; });
        |  Q8;
        |}
        |}""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      assert(Vector("Q1", "Q2", "Q3", "Q4", "Q5", "Q6", "Q7", "Q8").map(seesAt(idx, _)) == Vector("a b i m", "a b k m", "a b m w", "a b m", "au c inner p r", "au c p r x y",
        "au c g next p prev r ret", "au c p r"), Vector("Q1", "Q2", "Q3", "Q4", "Q5", "Q6", "Q7", "Q8").map(seesAt(idx, _)))
      // (as vstd declares them: `let (guard, mut x)`, `let ghost prev`, `let tracked (mut perm, mut g)`)
      assert(idx.allBindings.elements.filter(_.kind == BindingKind.Macro).map(b => s"${b.name.value}:${b.mode.value}${if (b.mutable.value) ":mut" else ""}").toVector ==
        Vector("i:", "k:", "inner:tracked:mut", "x:", "y:", "prev:ghost", "next:ghost", "ret:ghost", "g:tracked:mut"), idx.allBindings.elements.filter(_.kind == BindingKind.Macro))
      assert(!idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque))
      // outside Verus code a macro of the same name is another crate's: not parsed, no error
      assert(!parse("fn f() { let s = seq![1 2 3]; calc!(anything at all); }")._2.hasError)
    }

    * - {
      // step 9: struct_with_invariants! is a struct and a method of it, whose invariant declarations bind their names as
      // `struct_decl_inv.rs` expands them: `where` and `specifically` are in the method, with the bound variables, and the
      // predicate is the body of a function without `self`, with the names after `with`, the bound variables, and the parameters
      val src = """verus! {
        |struct_with_invariants!{
        |  pub struct Lock<T> { pub a: AtomicU64<_, u64, _>, pub b: u64 }
        |  pub open spec fn wf(&self) -> bool {
        |    invariant on a with (b) forall |i: int| where (Q1) specifically (Q4) is (v: u64, g: u64) { Q2 }
        |    predicate { Q3 }
        |  }
        |}
        |}""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      assert(idx.allItems.elements.map(i => s"${i.kind} ${i.pathString.value} ${i.mode.value}").toVector.filter(!_.startsWith("MacroCall")) == Vector("Struct Lock ", "Fn <Lock<T>>::wf spec"),
        idx.allItems.elements.map(_.pathString))
      assert(Vector("Q1", "Q4", "Q2", "Q3").map(seesAt(idx, _)) == Vector("i self", "i self", "b g i v", "self"), Vector("Q1", "Q4", "Q2", "Q3").map(seesAt(idx, _)))
      assert(fn(idx, "<Lock<T>>::wf").fields.isEmpty && idx.allItems.elements.exists(i => i.name.value == "Lock" && i.fields.size == 2))
    }

    * - {
      // step 9: rules found by one-token edits judged by Verus, and a declaration loop that must always advance
      for (bad <- Vector("verus! { proof fn f() { assert(forall(true)); } }", "verus! { proof fn f() { let x = exists(1); } }",
          "verus! { struct_with_invariants!{ struct L { a: u64, b: u64 } spec fn wf(&self) -> bool { invariant on a with (,) is (v: u64) { true } } } }",
          "verus! { struct_with_invariants!{ struct L { a: u64 } spec fn wf(&self) -> bool { invariant on a is (v: u64, , g: u64) { true } } } }",
          "verus! { struct_with_invariants!{ struct L { a: u64 } spec fn wf(&self) -> bool { invariant on a forall |i: int| where (i > 0, ) is (v: u64) { true } } } }",
          "verus! { struct_with_invariants!{ struct L { a: u64 } spec fn wf(&self) -> bool { predicate invariant on a is (v: u64) { true } predicate } } }"))
        assert(parse(bad)._2.hasError, s"accepted: $bad")
      for (ok <- Vector("fn f() { let x = forall(1); }", "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, b: u64 } spec fn wf(&self) -> bool { invariant on a with (b,) is (v: u64, g: u64,) { true } } } }"))
        assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
    }

    * - {
      // step 10: the lookups of §5.5, syntactic and in source order
      val src = """struct S<T> { a: u8, b: Vec<T> }
        |union U { x: u8 }
        |enum E { A, B(u8), C { c: u16 } }
        |trait Tr { fn m(&self); fn n(&self) { } }
        |impl<T> S<T> { fn m(&self) { let q = 1; } }
        |impl<T: Clone> Tr for S<T> { fn m(&self) { } }
        |impl Tr for U { fn m(&self) { } }
        |// BEGIN M1
        |fn marked() { }
        |// END M1
        |/** guarantee g1
        |  */
        |fn gx(p: u8) { }
        |verus! { fn h(x: u8) ensures
        |  // guarantee d1
        |  x > 0,
        |  // guarantee d1
        |  x > 1, { } }
        |""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      assert(idx.structs.elements.map(_.name.value).toVector == Vector("S", "U") && idx.enums.size == Z(1) && idx.traits.size == Z(1) && idx.impls.size == Z(3))
      assert(idx.getImpl(String("S < T >"), None(), None()).size == Z(1) && idx.getImpl(String("S<T>"), Some(String("Tr")), None()).size == Z(1) &&
        idx.getImpl(String("S<T>"), Some(String("Tr")), Some(String("T : Clone"))).size == Z(1) && idx.getImpl(String("S<T>"), Some(String("Tr")), Some(String("T"))).isEmpty)
      assert(idx.implsForType(String("S<T>")).size == Z(2) && idx.implMethod(String("S<T>"), String("m")).elements.map(_.pathString.value).toVector == Vector("<S<T>>::m", "<Tr for S<T>>::m"))
      assert(idx.traitMethod(String("Tr"), String("n")).size == Z(1) && idx.traitMethod(String("Tr"), String("z")).isEmpty)
      assert(idx.fields(String("S")).elements.flatMap(_._2.elements).map(_.name.value).toVector == Vector("a", "b") && idx.fields(String("E::C")).elements.flatMap(_._2.elements).map(_.name.value).toVector == Vector("c") &&
        idx.field(String("E::B"), String("0")).size == Z(1) && idx.fields(String("Nope")).isEmpty)
      assert(idx.marker(String("M1")).size == Z(1) && idx.marker(String("M2")).isEmpty)
      assert(idx.gumboDocOwners(String("g1")).elements.map(_.name.value).toVector == Vector("gx"))
      val (one, n) = idx.gumboClause(String("h"), String("d1"))
      assert(one.isEmpty && n == Z(2))
      val syms = idx.allSymbols.elements.map(x => s"${x.name.value}:${x.artifact}").toVector
      assert(Vector("S:Item", "S::a:Field", "E::C::c:Field", "E::B:Variant", "<S<T>>::m::q:Binding", "gx::p:Binding", "h::x:Binding").forall(syms.contains), syms)
    }

    * - {
      // step 10: what Verus generates (§5.5 `Derived`), with the names its macros give, which a run of Verus confirmed
      val (idx, r) = parse("""verus! { pub fn foo_bar2() atomically (au) { (a: u8) -> (b: u8), } { }
        |pub fn get_HTTP_code() atomically (au) { (a: u8) -> (b: u8), } { }
        |pub fn a1b() atomically (au) { (a: u8) -> (b: u8), } { }
        |pub fn f() atomically (au) { type Q, (a: u8) -> (b: u8), } { }
        |impl S { fn m() atomically (au) { (a: u8) -> (b: u8), } { } }
        |struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _>, b: u64 } spec fn wf(&self) -> bool { invariant on a is (v: u64, g: u64) { true } } } }
        |#[verus_verify(dual_spec)] fn foo() -> u8 { 1 }
        |#[verus_verify(dual_spec(bar))] fn baz() -> u8 { 1 }
        |#[verus_spec(with Tracked(a): Tracked<u8>)] fn qux() { }
        |""".stripMargin)
      assert(!r.hasError, errs(r))
      val got = idx.derived.elements.map(d => s"${d.kind} ${(d.path.elements.map(_.value)).mkString("::")} <- ${d.sourcePath.elements.map(_.value).mkString("::")}").toVector
      assert(got == Vector("AtomicPredicate FooBar2AtomicUpdatePredicate <- foo_bar2", "AtomicPredicate GetHttpCodeAtomicUpdatePredicate <- get_HTTP_code",
        "AtomicPredicate A1BAtomicUpdatePredicate <- a1b", "AtomicPredicate Q <- f", "AtomicPredicate MAtomicUpdatePredicate <- <S>::m",
        "FieldTypeAlias FieldType_L_a <- L", "FieldTypeAlias FieldType_L_b <- L", "InvariantPredicate InvariantPredicate_auto_L_a <- L",
        "DualSpec __VERUS_SPEC_foo <- foo", "DualSpec bar <- baz", "VerifiedFunction _VERUS_VERIFIED_qux <- qux"), got)
      // derived names are no declarations
      assert(!idx.allSymbols.elements.exists(_.name.value.contains("AtomicUpdatePredicate")) && idx.derivedNamed(String("bar")).size == Z(1) && idx.derivedFrom(String("L")).size == Z(3))
    }

    * - {
      // Claude review p6: each finding that a run shows
      def derived(idx: RustIndex): Vector[Predef.String] = idx.derived.elements.toVector.map(d => s"${d.name.value} ${d.path.elements.map(_.value).mkString("::")} ${d.uncertain.value}")
      // 3: a damaged relation of calc! records the rest of the argument
      val s3 = "verus! {\nfn f(a: Seq<int>) {\n calc! { (=) a; { while true invariant\n // invariant lostinside\n true, { } } a; }\n}\n}"
      val (i3, r3) = parse(s3)
      val at = s3.indexOf("lostinside")
      assert(r3.hasError && i3.regions.elements.exists(g => g.span.offset.toInt <= at && at < g.span.end.toInt), i3.regions)
      // 5: struct_with_invariants! without a struct: its function's path is not known
      val (i5, _) = parse("verus! {\nstruct_with_invariants!{\n pub strct Lock { pub a: AtomicU64<_, u64, _>, pub b: u64 }\n pub open spec fn wf(&self) -> bool {\n  invariant on a is (v: u64, g: u64) { v == g }\n }\n}\n}")
      assert(fn(i5, "wf").uncertain.value)
      // 7, 8: the predicate type is at the top of the verus! invocation; a damaged source gives uncertain records
      val (i7, _) = parse("verus! { mod m { pub fn foo(x: u8) atomically (au) {} { } }\nfn outer() { fn inner(x: u8) atomically (au) {} { } }\nfn bad() atomically (au) { type , } {} }")
      assert(derived(i7) == Vector("FooAtomicUpdatePredicate FooAtomicUpdatePredicate false", "InnerAtomicUpdatePredicate InnerAtomicUpdatePredicate false",
        "BadAtomicUpdatePredicate BadAtomicUpdatePredicate true"), derived(i7))
      val (i8, _) = parse("verus! {\nstruct_with_invariants!{\n pub struct Lock { pub a: AtomicU64<_, u64, _>, pub b: u64\n pub open spec fn wf(&self) -> bool {\n  invariant on a is (v: u64, g: u64) { v == g }\n }\n}\n}")
      assert(derived(i8).nonEmpty && derived(i8).forall(_.endsWith("true")), derived(i8))
      // 12: the owner of a doc comment is that item, not another with its path; negative impls implement nothing;
      // the target of assume_specification is no declaration
      val (i12, _) = parse("/** Compute Entrypoint Contract\n  * guarantee X\n  */\n#[cfg(a)]\npub fn f() -> bool { true }\n#[cfg(not(a))]\npub fn f() -> bool { false }\n" +
        "verus! {\npub trait Tr {}\npub struct S;\nimpl Tr for S {}\nimpl !Tr for S {}\npub assume_specification<T> [ core::mem::swap::<T> ] (a: &mut T, b: &mut T);\n}")
      assert(i12.gumboDocOwners(String("X")).size == Z(1) && i12.gumboDocOwners(String("X"))(0).span.offset < i12.functions(1).span.offset)
      assert(i12.getImpl(String("S"), Some(String("Tr")), None()).elements.map(_.isNegativeImpl.value).toVector == Vector(false) && i12.implsForType(String("S")).size == Z(2))
      assert(!i12.allSymbols.elements.exists(_.name.value == "core::mem::swap::<T>"))
      // 13: struct_with_invariants! outside verus!, which wraps its output in verus! itself
      val (i13, r13) = parse("struct_with_invariants!{ pub struct Lock { pub a: u64 } pub open spec fn wf(&self) -> bool { predicate { self.a > 0 } } }\nfn use_it(l: Lock) -> u64 { l.a }")
      assert(!r13.hasError && i13.structs.elements.exists(_.name.value == "Lock") && i13.fields(String("Lock")).size == Z(1) && i13.fields(String("Lock"))(0)._2.size == Z(1), errs(r13))
    }

    * - {
      // Claude review p7, 1: an uncertain item gives uncertain derived records, also when it is uncertain because it runs
      // into damage, and also in a struct_with_invariants! that is not a struct and a function. 1,000 single-token edits
      // of a source with every kind of derived record.
      val (i1, _) = parse("verus! {\n#[verus_spec(with Tracked(x): Tracked<u8>)]\nfn f() {}\nfn g() -> u8 atomically (au) { type P, (x: u8) -> (y: u8), } { 0 }\n)\n}")
      assert(i1.derived.size == Z(2) && i1.derived.elements.forall(_.uncertain.value), i1.derived)
      val src =
        """verus! {
struct_with_invariants!{
    pub struct Lock {
        pub a: AtomicU64<_, u64, _>,
        pub b: u64,
    }
    pub open spec fn wf(&self) -> bool {
        invariant on a with (b) forall |i: int| where (i > 0) specifically (i) is (v: u64, g: u64) {
            // guarantee G1
            v == g && b == 0 }
        predicate { self.b == 0 }
    }
}
proof fn f(a: Seq<int>, b: Seq<int>, m: Map<int, int>, Tracked(c): Tracked<OpenInvariantCredit>, i: &AtomicInvariant<u8, u8, u8>) {
    let s = seq![1int, 2int, 3int];
    let t = set![1int, 2int];
    let n = map![1int => 2int, 3int => 4int];
    let u = seq![0int; 3];
    assert_seqs_equal!(s, s, i => { assert(s[i] == s[i]); });
    assert_maps_equal!(m, m, k: int => { });
    assert_by_contradiction!(true, { assert(false); });
    open_atomic_invariant!(c => i => inner => { let x = 1u8; });
    calc! {
        (<=)
        1int; (==) { assert(true); }
        1int; (<) { }
        2int;
    }
}
fn g(i: &AtomicInvariant<u8, u8, u8>) -> (r: u8)
    atomically (au) { type FooPred, (x: u8) -> (y: u8), requires x > 0, ensures y > 0, }
{
    open_atomic_invariant!(i => inner => { let x = 1u8; });
    let r = atomic_with_ghost!(a => fetch_add(1); update prev -> next; returning ret; ghost g => { assert(prev == next); });
    open_atomic_update!(au, p => { p });
    0
}
#[verus_verify(dual_spec(spec_h))]
#[verus_spec(r => requires x > 0 ensures r > 0)]
fn h(x: u8) -> u8 { x }
#[verus_spec(with Tracked(t): Tracked<u8>)]
fn k() {}
}
"""
      val toks = RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(src)), Reporter.create).tokens.elements.toVector.filter(_.kind != RustTokenKind.Eof)
      val words = Vector("{", "}", "(", ")", "[", "]", ";", ",", "=>", "|", "<", ">", "fn", "ghost", "tracked", "invariant", "predicate", "update", "type", "#", "!", "x")
      val rnd = new scala.util.Random(20261218L)
      var bad = Vector[Predef.String]()
      for (_ <- 0 until 1000) {
        val t = toks(rnd.nextInt(toks.size))
        val (o, e) = (t.span.offset.toInt, t.span.end.toInt)
        val w = words(rnd.nextInt(words.size))
        val m = rnd.nextInt(3) match {
          case 0 => src.substring(0, o) + src.substring(e)
          case 1 => src.substring(0, o) + w + " " + src.substring(o)
          case _ => src.substring(0, o) + w + src.substring(e)
        }
        val (idx, _) = parse(m)
        val unc = idx.allItems.elements.filter(_.uncertain.value).map(i => (i.path, i.span)).toSet
        for (d <- idx.derived.elements if !d.uncertain.value && unc.contains((d.sourcePath, d.sourceSpan))) bad :+= s"${d.name.value} in: $m"
      }
      assert(bad.isEmpty, bad.take(3))
      // 4: cfg-gated alternatives are separate candidates; the fields and symbols of an uncertain item say so
      val (i4, _) = parse("#[cfg(feature = \"a\")]\nstruct S { x: u8 }\n#[cfg(not(feature = \"a\"))]\nstruct S { x: u16, y: u8 }\nstruct T { a: u8 \nfn g() {}")
      assert(i4.fields(String("S")).elements.map(o => o._2.elements.map(f => s"${f.name.value}:${f.typeText.value}").mkString(",")).toVector == Vector("x:u8", "x:u16,y:u8"))
      assert(i4.field(String("S"), String("y")).size == Z(1) && i4.fields(String("T")).elements.forall(_._1.uncertain.value))
      assert(i4.allSymbols.elements.filter(_.name.value.startsWith("T")).forall(_.uncertain.value) && !i4.allSymbols.elements.exists(x => x.name.value == "S::x" && x.uncertain.value))
      // 5: a type macro and a qualified path are expressions as the macro reads the element type (Verus judged each)
      for ((t, ok) <- Seq("tk!(Option<u8>)" -> true, "<S as T>::A" -> true, "<Vec<u8> as T>::A" -> true, "Option::<u8>" -> true, "Option<u8>" -> false,
        "(Option<u8>, u8)" -> false, "<S as T>::A<u8>" -> false)) {
        val (_, r5) = parse(s"verus! { proof fn f(a: Map<u8, u8>, b: Map<u8, u8>) { assert_maps_equal!(a, b, k: $t => { }); } }")
        assert(r5.hasError.value != ok, s"$t: ${errs(r5)}")
      }
    }

    * - {
      // Codex review p8, 1-3, each program judged by the pinned Verus (true: accepted, or rejected only for a mode, which is
      // left to Verus): the arguments of seq!, assert_*_equal!, assert_by_contradiction!, and calc! are ghost code wherever
      // the macro is; the invariant and atomic-update macros make the invariant or update ghost and the block as their form;
      // atomic_with_ghost! makes its operands exec and its block ghost; Ghost and Tracked are wrappers only as one segment
      // with one argument; a turbofish in an element type holds types.
      val programs = Vector[(Predef.String, Boolean)](
        ("verus! { fn f(Tracked(c): Tracked<OpenInvariantCredit>, Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { let s = seq![{ open_local_invariant!(c => inv => x => {}); 0u8 }]; } }", true),
        ("verus! { fn f(Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { let s = seq![{ open_local_invariant!(inv => x => {}); 0u8 }]; } }", false),
        ("verus! { fn f(Tracked(c): Tracked<OpenInvariantCredit>, Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { let s = set![{ open_local_invariant!(c => inv => x => {}); 0u8 }]; } }", true),
        ("verus! { fn f() { let s = seq![(|tracked x: u8| x)(1u8)]; } }", false),
        ("verus! { fn f(Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { open_local_invariant!(inv => x => { let g = |tracked y: u8| y; }); } }", true),
        ("verus! { fn f(Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { open_local_invariant!({ let g = |tracked y: u8| y; inv } => x => { }); } }", false),
        ("verus! { proof fn f(Tracked(c): Tracked<OpenInvariantCredit>, Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { open_local_invariant!(c => inv => x => { let g = |tracked y: u8| y; }); } }", false),
        ("verus! { fn f() { let g = Ghost::<_>::new(|tracked x: u8| x); } }", true),
        ("verus! { fn f() { let g = ::Ghost(|tracked x: u8| x); } }", false),
        ("verus! { fn f() { let g = Ghost::<u8>(|tracked x: u8| x); } }", false),
        ("verus! { fn f() { let g = Ghost(|tracked x: u8| x, 1); } }", true),
        ("verus! { fn f() { let g = Ghost(|tracked x: u8| x,); } }", false),
        ("struct S; trait T { type A; } impl T for S { type A = u8; }\nverus! { proof fn f(a: Map<Option<Option<u8>>, u8>, b: Map<Option<Option<u8>>, u8>) { assert_maps_equal!(a, b, k: Option::<Option<u8>> => {}); } }", true),
        ("struct S; trait T { type A; } impl T for S { type A = u8; }\nverus! { proof fn f(a: Map<Option<Option<u8>>, u8>, b: Map<Option<Option<u8>>, u8>) { assert_maps_equal!(a, b, k: Option::<Option<u8>>::A => {}); } }", true),
        ("verus! { fn f(x: &AtomicU64<(), u64, ()>) { let r = atomic_with_ghost!(x => load(); ghost g => { let h = |tracked y: u8| y; }); } }", false),
        ("verus! { fn f(x: &AtomicU64<(), u64, ()>) { let r = atomic_with_ghost!(x => store({ let h = |tracked y: u8| y; 1u64 }); ghost g => { }); } }", true),
        ("verus! { proof fn f(tracked au: AtomicUpdate<u8, u8, ()>) { open_atomic_update!(au, p => { let h = |tracked y: u8| y; p }); } }", false),
        ("verus! { fn f(tracked au: AtomicUpdate<u8, u8, ()>) { open_atomic_update!(au, p => { let h = |tracked y: u8| y; p }); } }", true),
        ("verus! { proof fn f(Tracked(c): Tracked<OpenInvariantCredit>, Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { vstd::assert_by_contradiction!(true, { open_local_invariant!(c => inv => x => {}); }); } }", true),
        ("verus! { proof fn f(Tracked(c): Tracked<OpenInvariantCredit>, Tracked(inv): Tracked<&LocalInvariant<(), u8, ()>>) { vstd::assert_by_contradiction!(true, { open_local_invariant!(inv => x => {}); }); } }", false))
      val wrong = for ((p, ok) <- programs; (_, r) = parse(p) if r.hasError.value == ok) yield s"${if (ok) "rejected" else "accepted"}: $p ${errs(r)}"
      assert(wrong.isEmpty, wrong.mkString("\n"))
    }

    * - {
      // Criterion 7, position spot checks (Phase 3, step 8): the name, item, and body spans of a representative item of every
      // indexed kind, and of fields, variants, parameters, locals, shadowing, destructuring, and duplicate impl methods. An
      // item's span starts at its attributes (not its doc comment); a tuple field is named by position, at its type. The
      // spans are pinned by offset and length as well as text.
      val src = Vector(
        "use a::b;",
        "extern crate c;",
        "/// doc",
        "#[inline]",
        "pub const A: u8 = 1;",
        "static B: u8 = 2;",
        "type T = Vec<u8>;",
        "pub struct S { pub a: u8, b: Vec<u8> }",
        "struct P(u8, pub u16);",
        "enum E { X, Y(u8), Z { z: u8 } }",
        "union U { u: u8 }",
        "trait Tr { fn q(&self) -> u8; }",
        "impl S { fn m(&self) {} fn m(&self, k: u8) {} }",
        "mod md { fn inner() {} }",
        "macro_rules! mm { () => {} }",
        "foo!(a);",
        "extern \"C\" { fn ext(x: u8); }",
        "verus! {",
        "pub open spec fn sp(x: u8) -> bool { x > 0 }",
        "proof fn pf(t: (u8, u8)) ensures true { let (a, b) = t; let a = a; }",
        "broadcast group bg { sp }",
        "broadcast use bg;",
        "assume_specification[ f ](x: u8) -> u8;",
        "global size_of usize == 8;",
        "}",
        "fn g(x: u8, (y, z): (u8, u8)) -> u8 { let x = x + 1; let x = x * 2; let Some(w) = Some(y) else { return 0; }; x + w + z }").mkString("\n")
      val (idx, r) = parse(src)
      assert(!r.hasError, errs(r))
      // (offset and length with the text, so that two spans with the same text are told apart)
      def t(s: Span): Predef.String = s"${s.offset}+${s.length} " + idx.source.text(s).value.replace("\n", "\\n")
      def lc(o: Z): Predef.String = s"${idx.source.lineOf(o)}:${idx.source.columnOf(o)}"
      val got = idx.allItems.elements.toVector.flatMap { i =>
        Vector(s"${i.kind} ${i.pathString} | span[${t(i.span)}] | name[${i.nameSpanOpt.map(t).getOrElse("-")}] | body[${i.bodySpanOpt.map(t).getOrElse("-")}]") ++
          i.fields.elements.map(f => s"   field ${f.name} name[${t(f.nameSpan)}] span[${t(f.span)}]") ++
          i.variants.elements.map(v => s"   variant ${v.name} name[${t(v.nameSpan)}] span[${t(v.span)}]") ++
          i.params.elements.map(p => s"   param [${p.patternText}] span[${t(p.span)}] name[${p.nameSpanOpt.map(t).getOrElse("-")}]") ++
          (i.body match {
            case Some(b) => b.bindings.elements.map(x => s"   binding ${x.name} ${x.kind} at ${lc(x.nameSpan.offset)} name[${t(x.nameSpan)}] pattern[${t(x.patternSpan)}] scope ${x.scope}")
            case _ => Vector()
          })
      }
      val expected = Vector(
        "Use  | span[0+9 use a::b;] | name[-] | body[-]",
        "ExternCrate  | span[10+15 extern crate c;] | name[-] | body[-]",
        "Const A | span[34+30 #[inline]\\npub const A: u8 = 1;] | name[54+1 A] | body[-]",
        "Static B | span[65+17 static B: u8 = 2;] | name[72+1 B] | body[-]",
        "TypeAlias T | span[83+17 type T = Vec<u8>;] | name[88+1 T] | body[-]",
        "Struct S | span[101+38 pub struct S { pub a: u8, b: Vec<u8> }] | name[112+1 S] | body[114+25 { pub a: u8, b: Vec<u8> }]",
        "   field a name[120+1 a] span[116+9 pub a: u8]",
        "   field b name[127+1 b] span[127+10 b: Vec<u8>]",
        "Struct P | span[140+22 struct P(u8, pub u16);] | name[147+1 P] | body[-]",
        "   field 0 name[149+2 u8] span[149+2 u8]",
        "   field 1 name[157+3 u16] span[153+7 pub u16]",
        "Enum E | span[163+32 enum E { X, Y(u8), Z { z: u8 } }] | name[168+1 E] | body[170+25 { X, Y(u8), Z { z: u8 } }]",
        "   variant X name[172+1 X] span[172+1 X]",
        "   variant Y name[175+1 Y] span[175+5 Y(u8)]",
        "   variant Z name[182+1 Z] span[182+11 Z { z: u8 }]",
        "Union U | span[196+17 union U { u: u8 }] | name[202+1 U] | body[204+9 { u: u8 }]",
        "   field u name[206+1 u] span[206+5 u: u8]",
        "Trait Tr | span[214+31 trait Tr { fn q(&self) -> u8; }] | name[220+2 Tr] | body[223+22 { fn q(&self) -> u8; }]",
        "Fn Tr::q | span[225+18 fn q(&self) -> u8;] | name[228+1 q] | body[-]",
        "   param [&self] span[230+5 &self] name[231+4 self]",
        "   binding self Param at 12:18 name[231+4 self] pattern[230+5 &self] scope 0",
        "Impl  | span[246+47 impl S { fn m(&self) {} fn m(&self, k: u8) {} }] | name[-] | body[253+40 { fn m(&self) {} fn m(&self, k: u8) {} }]",
        "Fn <S>::m | span[255+14 fn m(&self) {}] | name[258+1 m] | body[267+2 {}]",
        "   param [&self] span[260+5 &self] name[261+4 self]",
        "   binding self Param at 13:16 name[261+4 self] pattern[260+5 &self] scope 1",
        "Fn <S>::m | span[270+21 fn m(&self, k: u8) {}] | name[273+1 m] | body[289+2 {}]",
        "   param [&self] span[275+5 &self] name[276+4 self]",
        "   param [k] span[282+5 k: u8] name[282+1 k]",
        "   binding self Param at 13:31 name[276+4 self] pattern[275+5 &self] scope 3",
        "   binding k Param at 13:37 name[282+1 k] pattern[282+1 k] scope 3",
        "Module md | span[294+24 mod md { fn inner() {} }] | name[298+2 md] | body[301+17 { fn inner() {} }]",
        "Fn md::inner | span[303+13 fn inner() {}] | name[306+5 inner] | body[314+2 {}]",
        "MacroRules mm | span[319+28 macro_rules! mm { () => {} }] | name[332+2 mm] | body[-]",
        "MacroCall foo | span[348+8 foo!(a);] | name[-] | body[-]",
        "ExternBlock  | span[357+29 extern \"C\" { fn ext(x: u8); }] | name[-] | body[368+18 { fn ext(x: u8); }]",
        "Fn ext | span[370+14 fn ext(x: u8);] | name[373+3 ext] | body[-]",
        "   param [x] span[377+5 x: u8] name[377+1 x]",
        "   binding x Param at 17:21 name[377+1 x] pattern[377+1 x] scope 7",
        "Fn sp | span[396+44 pub open spec fn sp(x: u8) -> bool { x > 0 }] | name[413+2 sp] | body[431+9 { x > 0 }]",
        "   param [x] span[416+5 x: u8] name[416+1 x]",
        "   binding x Param at 19:21 name[416+1 x] pattern[416+1 x] scope 8",
        "Fn pf | span[441+68 proof fn pf(t: (u8, u8)) ensures true { let (a, b) = t; let a = a; }] | name[450+2 pf] | body[479+30 { let (a, b) = t; let a = a; }]",
        "   param [t] span[453+11 t: (u8, u8)] name[453+1 t]",
        "   binding t Param at 20:13 name[453+1 t] pattern[453+1 t] scope 10",
        "   binding a Let at 20:46 name[486+1 a] pattern[485+6 (a, b)] scope 12",
        "   binding b Let at 20:49 name[489+1 b] pattern[485+6 (a, b)] scope 12",
        "   binding a Let at 20:61 name[501+1 a] pattern[501+1 a] scope 12",
        "BroadcastGroup bg | span[510+25 broadcast group bg { sp }] | name[526+2 bg] | body[-]",
        "BroadcastUse  | span[536+17 broadcast use bg;] | name[-] | body[-]",
        "AssumeSpecification f | span[554+39 assume_specification[ f ](x: u8) -> u8;] | name[576+1 f] | body[-]",
        "   param [x] span[580+5 x: u8] name[580+1 x]",
        "   binding x Param at 23:27 name[580+1 x] pattern[580+1 x] scope 13",
        "GlobalLayout  | span[594+26 global size_of usize == 8;] | name[-] | body[-]",
        "Fn g | span[623+121 fn g(x: u8, (y, z): (u8, u8)) -> u8 { let x = x + 1; let x = x * 2; let Some(w) = Some(y) else { return 0; }; x + w + z }] | name[626+1 g] | body[659+85 { let x = x + 1; let x = x * 2; let Some(w) = Some(y) else { return 0; }; x + w + z }]",
        "   param [x] span[628+5 x: u8] name[628+1 x]",
        "   param [(y, z)] span[635+16 (y, z): (u8, u8)] name[-]",
        "   binding x Param at 26:6 name[628+1 x] pattern[628+1 x] scope 14",
        "   binding y Param at 26:14 name[636+1 y] pattern[635+6 (y, z)] scope 14",
        "   binding z Param at 26:17 name[639+1 z] pattern[635+6 (y, z)] scope 14",
        "   binding x Let at 26:43 name[665+1 x] pattern[665+1 x] scope 15",
        "   binding x Let at 26:58 name[680+1 x] pattern[680+1 x] scope 15",
        "   binding w Let at 26:78 name[700+1 w] pattern[695+7 Some(w)] scope 15")
      assert(got == expected, got.zipAll(expected, "", "").filter(p => p._1 != p._2).take(5))
      // and the comment metadata (criterion 7's markers): an edit-policy header, a keyword and a positional marker pair, a
      // placeholder, and a GUMBO id with its description on the clause entry it labels
      val src2 = Vector(
        "// Do not edit this file as it will be overwritten if codegen is rerun",
        "verus! {",
        "fn f(x: u8) -> (r: u8)",
        "  requires",
        "    // BEGIN MARKER F REQUIRES",
        "    // assume A1",
        "    //   x is positive",
        "    x > 0,",
        "    // END MARKER F REQUIRES",
        "{",
        "  // Additions within these tags will be preserved when re-running Codegen",
        "  let y = x;",
        "  // Additions within these tags will be preserved when re-running Codegen",
        "  // PLACEHOLDER MARKER BODY",
        "  y",
        "}",
        "}").mkString("\n")
      val (idx2, r2) = parse(src2)
      assert(!r2.hasError, errs(r2))
      def t2(s: Span): Predef.String = s"${idx2.source.lineOf(s.offset)}:${idx2.source.columnOf(s.offset)} " + idx2.source.text(s).value.replace("\n", "\\n")
      val got2 = idx2.headers.elements.toVector.map(h => s"header ${h.policy} [${t2(h.span)}]") ++
        idx2.markers.elements.map(m => s"marker ${m.form} '${m.id}' begin[${t2(m.beginSpan)}] end[${m.endSpanOpt.map(t2).getOrElse("-")}]") ++
        idx2.placeholders.elements.map(p => s"placeholder '${p.id}' [${t2(p.span)}]") ++
        (for (i <- idx2.allItems.elements; c <- i.clauses.elements; e <- c.entries.elements) yield
          s"entry ${c.keyword} [${t2(e.span)}] gumbo ${e.gumboOpt.map(g => s"${g.kind} ${g.id} id[${t2(g.idSpan)}] description ${g.description.elements.mkString("|")}").getOrElse("-")} marker ${e.markerOpt.getOrElse("-")}")
      val expected2 = Vector(
        "header DoNotEdit [1:1 // Do not edit this file as it will be overwritten if codegen is rerun]",
        "marker Keyword 'MARKER F REQUIRES' begin[5:5 // BEGIN MARKER F REQUIRES] end[9:5 // END MARKER F REQUIRES]",
        "marker Positional 'Additions within these tags will be preserved when re-running Codegen' begin[11:3 // Additions within these tags will be preserved when re-running Codegen] end[13:3 // Additions within these tags will be preserved when re-running Codegen]",
        "placeholder 'MARKER BODY' [14:3 // PLACEHOLDER MARKER BODY]",
        "entry requires [8:5 x > 0] gumbo Assume A1 id[6:5 // assume A1] description x is positive marker MARKER F REQUIRES")
      assert(got2 == expected2, got2.zipAll(expected2, "", "").filter(p => p._1 != p._2).take(5))
      // a `*/` inside a GUMBOX descriptor (requirements §5.4) ends the doc comment early: what follows it is reported as no
      // item and recovered, the function after it is exact, and the comment's id stays in the index, owned by no function
      val src3 = Vector(
        "/** guarantee G1",
        "  *   the rate is a */ b",
        "  */",
        "pub fn compute_case_G1(x: u8) -> bool {",
        "  x > 0",
        "}",
        "pub fn after() -> bool { true }").mkString("\n")
      val (idx3, r3) = parse(src3)
      def t3(s: Span): Predef.String = s"${idx3.source.lineOf(s.offset)}:${idx3.source.columnOf(s.offset)}@${s.offset}+${s.length} " + idx3.source.text(s).value.replace("\n", "\\n")
      val got3 = r3.messages.elements.toVector.map(m => s"MSG ${m.level} ${m.posOpt.map(q => s"${q.beginLine}:${q.beginColumn}").getOrElse("")} ${m.text}") ++
        idx3.docIds.elements.map(d => s"docid ${d.kind} '${d.id}' section ${d.section} id[${t3(d.idSpan)}] owner ${d.ownerPath.elements.mkString("::")} ownerSpan[${t3(d.ownerSpan)}]") ++
        idx3.allItems.elements.map(i => s"item ${i.kind} ${i.pathString} uncertain=${i.uncertain} span[${t3(i.span)}]") ++
        idx3.regions.elements.map(g => s"region ${g.kind} ${g.reason} [${t3(g.span)}]")
      val expected3 = Vector(
        "MSG Error 2:24 Expected an item, found 'b'",
        "docid guarantee 'G1' section Case id[1:1@0+39 /** guarantee G1\\n  *   the rate is a */] owner  ownerSpan[2:24@40+6 b\\n  */]",
        "item Error  uncertain=false span[2:24@40+6 b\\n  */]",
        "item Fn compute_case_G1 uncertain=false span[4:1@47+49 pub fn compute_case_G1(x: u8) -> bool {\\n  x > 0\\n}]",
        "item Fn after uncertain=false span[7:1@97+31 pub fn after() -> bool { true }]",
        "region Recovered item recovery [2:24@40+6 b\\n  */]")
      assert(got3 == expected3, got3.zipAll(expected3, "", "").filter(p => p._1 != p._2).take(5))
      assert(idx3.gumboDocOwners(String("G1")).isEmpty)
    }

    * - {
      // Paired fixtures (exit criterion): the macro form and the attribute form of one contract give the same index but for
      // the recorded form, for each owner and clause kind: functions (every clause, and an atomic spec), constants, statics,
      // `while`, `loop`, `for` with its iterator, and closures. Calls have no macro form: `proof_with!` and `verus_spec(with …)`
      // are paired. The view of an owner: its clauses by keyword (the forms order them differently), and for each entry and part
      // its text, id, mode, type, and what it sees, its tree and what `symbolAt` gives at each offset, relative to the entry's
      // start, and `gumboClause` for each id. Verus at the pin accepts all 20 sources (a name that is unknown aside).
      def vis(idx: RustIndex, s: Option[Scope]): Predef.String = s match {
        case Some(sc) => val ss = idx.visibleScopes(sc.id).elements.toSet; idx.allBindings.elements.filter(b => ss(b.scope)).map(_.name.value).distinct.sorted.mkString(" ")
        case _ => "-"
      }
      def scopeOf(idx: RustIndex, id: Z): Option[Scope] = idx.allScopes.elements.find(_.id == id) match { case scala.Some(s) => Some(s); case _ => None() }
      def view(idx: RustIndex, path: Predef.String): Vector[Predef.String] = {
        val it = idx.allItems.elements.find(_.pathString.value == path).get
        def tree(n: org.sireum.hamr.codegen.common.parsers.SyntaxNode[RustNodeKind.Type], base: Int): Vector[Predef.String] =
          s"${n.kind}@${n.span.offset.toInt - base}+${n.span.length}" +: n.children.elements.toVector.flatMap(tree(_, base))
        def entry(e: ClauseEntry, tag: Predef.String): Vector[Predef.String] = {
          val base = e.span.offset.toInt
          val head = s"  $tag '${text(idx, e.span).replaceAll("\\s+", " ")}' id=${e.gumboOpt.map(_.id.value)} mode=${e.mode.value} type=${e.typeText.value} sees=[${vis(idx, scopeOf(idx, e.scope))}]"
          var last = ""
          val at = scala.collection.mutable.ArrayBuffer[Predef.String]()
          for (k <- 0 until e.span.length.toInt) {
            val d = idx.symbolAt(Z(base + k)) match {
              case Some(a) => s"${a.kind} own=${a.entryOpt.map(_.span == e.span)} b=${a.bindingOpt.map(b => s"${b.name.value}/${b.kind}/${b.nameSpan.offset.toInt - base}")} sees=[${vis(idx, a.scopeOpt)}]"
              case _ => "none"
            }
            if (d != last) { at += s"    @$k $d"; last = d }
          }
          (head +: (e.nodeOpt match { case Some(n) => tree(n, base); case _ => Vector() }).map("    " + _)) ++ at
        }
        val cs = (it.clauses.elements ++ it.innerClauses.elements).toVector.map { c =>
          s"${c.context} ${c.keyword.value} owner='${text(idx, c.ownerSpan)}' triggers=${c.triggers.size}" +:
            (c.entries.elements.toVector.flatMap(entry(_, "entry")) ++ c.parts.elements.toVector.flatMap(q => entry(q.entry, s"part ${q.keyword.value}")))
        }
        val ids = for (c <- (it.clauses.elements ++ it.innerClauses.elements).toVector; e <- c.entries.elements.toVector; g <- (e.gumboOpt match { case Some(x) => Vector(x); case _ => Vector() }))
          yield { val (one, n) = idx.gumboClause(String(path), g.id); s"gumboClause(${g.id.value}) = ${one.map(x => s"${x._1.value} '${text(idx, x._2.span)}'")} of $n" }
        cs.sortBy(_.head).flatten ++ ids
      }
      val pairs: Vector[(Predef.String, Predef.String, Predef.String, Predef.String)] = Vector(
        ("function", "f",
          "verus! { fn f(q: u8, x: u8) -> (r: u8) by(nonlinear_arith) requires\n// assume fa\nq > 0, { q }, q > 3 recommends q > 1, via v ensures #![trigger g(x)] #![auto]\n// guarantee fb\ng(x) == r, default_ensures r > 0 returns q decreases q, x when q > 0 via w opens_invariants any / [q, x] no_unwind when q > 2 { q } }",
          "#[verus_spec(r => by(nonlinear_arith) requires\n// assume fa\nq > 0, { q }, q > 3 recommends q > 1, via v ensures #![trigger g(x)] #![auto]\n// guarantee fb\ng(x) == r, default_ensures r > 0 returns q decreases q, x when q > 0 via w opens_invariants any / [q, x] no_unwind when q > 2)] fn f(q: u8, x: u8) -> u8 { q }"),
        ("atomic spec", "f",
          "verus! { fn f(q: u8) -> (r: u8) atomically (au) { type P, (a: u8) -> (b: u8), requires\n// assume aa\na > q, ensures b > a, outer_mask any, inner_mask [q], } { q } }",
          "#[verus_spec(r => atomically (au) { type P, (a: u8) -> (b: u8), requires\n// assume aa\na > q, ensures b > a, outer_mask any, inner_mask [q], })] fn f(q: u8) -> u8 { q }"),
        ("constant", "K", "verus! { exec const K: u8 ensures\n// guarantee ka\nK > 0, { 1 } }", "#[verus_spec(ensures\n// guarantee ka\nK > 0)] const K: u8 = 1;"),
        ("static", "S", "verus! { exec static S: u8 ensures\n// guarantee sa\nS > 0, { 1 } }", "#[verus_spec(ensures\n// guarantee sa\nS > 0)] static S: u8 = 1;"),
        ("while", "f",
          "verus! { fn f(a: u8, o: Option<u8>) { while let Some(y) = o invariant_except_break\n// invariant wa\ny > 1, invariant a > y, ensures a > 3, decreases a, { } } }",
          "#[verus_spec] fn f(a: u8, o: Option<u8>) { #[verus_spec(invariant a > y, invariant_except_break\n// invariant wa\ny > 1, ensures a > 3, decreases a)] while let Some(y) = o { } }"),
        ("loop", "f",
          "verus! { fn f(a: u8) { loop invariant_except_break\n// invariant la\na > 1, invariant a > 2, ensures a > 3, decreases a, { } } }",
          "#[verus_spec] fn f(a: u8) { #[verus_spec(invariant a > 2, invariant_except_break\n// invariant la\na > 1, ensures a > 3, decreases a)] loop { } }"),
        ("for", "f",
          "verus! { fn f(a: u8) { for x in it: 0..a invariant_except_break\n// invariant ra\nx > 1, invariant it.pos > x, ensures a > 3, decreases a, { } } }",
          "#[verus_spec] fn f(a: u8) { #[verus_spec(it => invariant it.pos > x, invariant_except_break\n// invariant ra\nx > 1, ensures a > 3, decreases a)] for x in 0..a { } }"),
        ("closure", "f",
          "verus! { fn f(a: u8) { let c = |p: u8| -> (r: u8) requires\n// assume ca\np > a, ensures r > p, { p }; } }",
          "#[verus_spec] fn f(a: u8) { let c = #[verus_spec(r => requires\n// assume ca\np > a, ensures r > p)] |p: u8| -> u8 { p }; }"),
        ("call on a let", "f",
          "#[verus_spec] fn f(t: u8) { proof_with!(Tracked(t), Ghost(1) => (Ghost(z), w) |= Ghost(v)); let y = g(t); }",
          "#[verus_spec] fn f(t: u8) { #[verus_spec(with Tracked(t), Ghost(1) => (Ghost(z), w) |= Ghost(v))] let y = g(t); }"),
        ("call", "f",
          "#[verus_spec] fn f(t: u8) { proof_with!(Tracked(t) => Ghost(n)); g(t); }",
          "#[verus_spec] fn f(t: u8) { #[verus_spec(with Tracked(t) => Ghost(n))] g(t); }")
  )
      for ((name, path, m, t) <- pairs) {
        val ((im, rm), (it, rt)) = (parse(m), parse(t))
        assert(!rm.hasError && !rt.hasError, (name, errs(rm), errs(rt)))
        val (vm, vt) = (view(im, path), view(it, path))
        // (each has an id, but calls: `with` has no labels)
        assert(vm == vt && (name.startsWith("call") || vm.exists(_.contains("id=Some"))), (name, vm.diff(vt), vt.diff(vm)))
        // (only the recorded form differs)
        def forms(idx: RustIndex) = idx.allItems.elements.toVector.flatMap(i => (i.clauses.elements ++ i.innerClauses.elements).map(_.form)).distinct
        if (!name.startsWith("call")) assert(forms(im) == Vector(SpecForm.Macro) && forms(it) == Vector(SpecForm.Attribute), (name, forms(im), forms(it)))
      }
    }

    * - {
      // The productions of inventory §4 with few verdicts of their own (plan, "Production mapping"): per-entry attributes,
      // the struct-literal restriction in clause heads and loop conditions, `choose`, an outer `#[trigger]`, chained and
      // non-associative comparisons, `->`, `final`, `old`, casts to `int` and `nat`, `is`, `matches`, `has`, `@`, extended
      // equality, a leading `&&&`, `#[via_fn]`, `tracked` closure arguments (in ghost code, of `proof_fn` closures only), `proof_fn`
      // closures, a call-site `atomically`, and the function types `FnSpec`, `spec_fn`, and `proof_fn`, with the verdicts of
      // Verus itself at the pin. Step 11 added the rules its rerun of the edits judged by Verus found: `reveal_with_fuel`
      // with its fuel, names as parameters of `assume_specification` and of invariant declarations, `-> (tracked x: T)`,
      // a trait after `impl` and after `as`, a type as the default of a type parameter,
      // and a clause keyword after `T:` in a where clause, which Verus reads as a bound. (A `proof_fn` closure in exec code is
      // left to Verus, as is whether code is ghost.)
      for (ok <- Vector(
        "verus! { fn f(r: u8) ensures #![verifier::proof_note(\"n\")] r > 0 { } }",
        "verus! { fn f(r: u8) ensures #[verifier::custom_err(\"m\")] r > 0 { } }",
        "#[verus_spec(ensures #![verifier::proof_note(\"n\")] r > 0)] fn f(r: u8) { }",
        "verus! { proof fn f() { let x = choose|i: int| i > 0; } }",
        "verus! { proof fn f() { let (x, y) = choose|i: int, j: int| i > j; } }",
        "verus! { proof fn f(s: Seq<int>) { assert(forall|i: int| #[trigger] s[i] == 0 ==> true); } }",
        "verus! { proof fn f(a: int, b: int, c: int) { assert(a <= b < c ==> a < c); } }",
        "verus! { enum E { V { x: u8 } } proof fn f(e: E) { assert(e->x == 0); } }",
        "verus! { fn f(x: &mut u8) ensures *final(x) == 1 { *x = 1; } }",
        "verus! { fn f(x: &mut u8) ensures *final(x) == *old(x) { } }",
        "verus! { proof fn f(x: u8) { assert(x as int >= 0 && x as nat >= 0); } }",
        "verus! { enum E { A, B } proof fn f(e: E) { assert(e is A || !(e is B)); } }",
        "verus! { enum E { A(u8), B } proof fn f(e: E) { assert(e matches E::A(x) ==> x > 0); } }",
        "verus! { proof fn f(s: Set<int>) { assert(s has 1 ==> true); } }",
        "verus! { proof fn f(v: Vec<u8>) { assert(v@.len() >= 0); } }",
        "verus! { proof fn f(a: Seq<int>) { assert(a =~= a); assert(a =~~= a); } }",
        "verus! { spec fn f(x: nat) -> nat decreases x via v { 0 } #[via_fn] proof fn v(x: nat) { } }",
        "verus! { proof fn f() { let c = proof_fn|x: u8| -> u8 { x }; } }",
        "verus! { proof fn f() { let c = proof_fn[Copy]|x: u8| -> u8 { x }; } }",
        "verus! { fn g(x: u8) -> u8 atomically (au) { (a: u8) -> (b: u8), } { x } fn f() { g(1) atomically |u| { }; } }",
        "verus! { spec fn f(g: FnSpec(u8) -> u8) -> u8 { g(1) } }",
        "verus! { spec fn f(g: spec_fn(u8) -> u8) -> u8 { g(1) } }",
        "verus! { proof fn f(tracked g: proof_fn(tracked u8) -> u8) { } }",
        "verus! { fn f() { let c = |tracked x| x; } }",
        "verus! { struct Foo { a: u8 } fn f(x: Foo) requires x == (Foo { a: 5 }) { } }",
        "verus! { struct Foo { a: u8 } proof fn f(x: Foo) { assert(x == Foo { a: 5 }); } }",
        "verus! { spec fn h() -> int { 1 } proof fn f() { reveal_with_fuel(h, 3) < hide(h); } }",
        "verus! { spec fn h() -> int { 1 } proof fn f() { reveal(h) | hide(h); } }",
        "verus! { #[cfg_attr = (all())] fn f() { } }",
        "verus! { fn f() requires ensures true { } }",
        "fn f() { let m!() = 1; }",
        "verus! { proof fn f(m: Map<int, int>) { assert_maps_equal!(m, m, k: int => { }); } }",
        "verus! { fn f(ghost: u8) { } }",
        "verus! { proof fn f() { let c = |ghost| ghost; } }",
        "verus! { fn f() { ghost!{ } } }",
        "verus! { fn f() { foo!{ } } }",
        "verus! { foo!{ struct L { a: u8 } } }",
        "verus! { fn f<T>() where T: ensures { } }",
        "verus! { fn f<T>() where T: { } }",
        "verus! { proof fn f() ensures #![trigger requires(1)] true { } }",
        "verus! { spec fn requires2(x: int) -> bool { true } proof fn f() ensures #![trigger requires2(1)] true { } }"))
        assert(!parse(ok)._2.hasError, s"$ok: ${errs(parse(ok)._2)}")
      for (bad <- Vector(
        "verus! { fn f(r: u8) ensures r > #![verifier::proof_note(\"n\")] 0 { } }",
        "verus! { proof fn f() { let x = choose(i: int) i > 0; } }",
        "verus! { proof fn f(a: bool, b: bool) { assert(&&& a &&& b ==> a); } }",
        "verus! { proof fn f(a: bool, b: bool) { assert(a <==> b <==> a); } }",
        "verus! { proof fn f(a: int) { assert(a is 1); } }",
        "verus! { proof fn f() { let c = |tracked x: u8| -> u8 { x }; } }",
        "verus! { proof fn f(tracked g: proof_fn<'static, ()>[Copy](u8) -> tracked u8) { } }",
        "verus! { proof fn f() { let c = |tracked x| x; } }",
        "verus! { spec fn f() -> int { let c = |tracked x: int| x; 1 } }",
        "verus! { struct Foo { a: u8 } fn f(x: Foo) requires x == Foo { a: 5 } { } }",
        "verus! { struct Foo { a: u8 } fn f(x: Foo) ensures x == Foo { a: 5 }, { } }",
        "verus! { struct Foo { a: u8 } fn f(x: Foo) { while x == Foo { a: 5 } invariant true { } } }",
        "verus! { struct Foo { a: u8 } fn f(x: Foo) { while true invariant x == Foo { a: 5 }, { } } }",
        "verus! { spec fn h() -> int { 1 } proof fn f() { reveal_with_fuel(h, ); } }",
        "verus! { spec fn h() -> int { 1 } proof fn f() { reveal(h) hide(h); } }",
        "verus! { pub assume_specification[ core::mem::swap::<u8> ](&&&x: &mut u8, y: &mut u8); }",
        "verus! { pub assume_specification[ core::mem::swap::<u8> ]((x, z): &mut u8, y: &mut u8); }",
        "verus! { fn f(x: u8) -> (tracked : u8) { x } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _> } spec fn wf(&self) -> bool { invariant on a is (ghost: u64, g: u64) { true } } } }",
        "verus! { trait Q<T> {} struct S<T>(T); impl<T> &Q<T> for S<T> {} }",
        "verus! { trait A { type B; } fn f<T: A>() { let x: <T as >::B; } }",
        "verus! { fn f<N: u8 = 3>() { } }",
        "verus! { fn f() { } ; fn g() { } }",
        "verus! { fn f<T>() where T: requires true { } }",
        "verus! { fn f(tracked: u8) { } }",
        "verus! { fn f() { let ghost = 1u8; } }",
        "verus! { struct_with_invariants!{ struct L { a: AtomicU64<_, u64, _> } spec fn wf(&self) -> bool { invariant on a is (tracked: u64, g: u64) { true } } } }"))
        assert(parse(bad)._2.hasError, s"accepted: $bad")
    }

    * - {
      // found by the Phase 2 oracle: a `let` right after the parenthesis of `proof_decl!(…)` is declared in the block too
      // (Verus at the pin accepts `x` in the later `proof!`)
      for (src <- Vector("#[verus_spec] fn f() { proof_decl!(let ghost x = 1int;); proof! { Q1; } }", "#[verus_spec] fn f() { proof_decl! { let ghost x = 1int; } proof! { Q1; } }")) {
        val (idx, r) = parse(src)
        assert(!r.hasError && seesAt(idx, "Q1") == "x", (src, seesAt(idx, "Q1"), errs(r)))
      }
    }
  }
}
