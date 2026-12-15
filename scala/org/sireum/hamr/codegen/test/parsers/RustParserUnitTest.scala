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
          |struct S { pub ghost x: u8, y: Vec<u8> }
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
      assert(f.qualifiers == ISZ(String("open"), String("spec")) && f.inVerus)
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
          |    let b = v.len() > 0 && x is Some && e->Ipv4_0.p == 1 &&& true;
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
        "proof_fn<F>[Copy, Once](tracked S) -> tracked S", "spec_fn(u8) -> bool", "fn(u8) -> proof_fn() -> tracked T")) {
        val (idx, r) = parse(s"verus! { axiom fn f(tracked g: $ty) -> $ty ensures true; }".replace("g: tracked ", "g: "))
        assert(!r.hasError, s"$ty: ${errs(r)}")
        assert(fn(idx, "f").retText.value == ty && fn(idx, "f").clauses.size == 1, ty)
      }
      val (_, r) = parse("verus! { fn f() -> ; }")
      assert(r.hasError)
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
  }
}
