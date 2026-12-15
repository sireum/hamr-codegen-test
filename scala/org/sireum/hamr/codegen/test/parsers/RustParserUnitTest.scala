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
      s"${i.kind} ${i.pathString.value} at=${i.span.offset.toInt - base}:${i.span.end.toInt - base} name=${i.nameSpanOpt.map(n => (n.offset.toInt - base).toString)} vis=${i.vis.value} quals=${i.qualifiers.elements.map(_.value)} attrs=${i.attrs.elements.map(_.path.value)} " +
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
        "#[inline] fn f6() -> tracked proof_fn(u8) -> tracked T { }", "const exec fn f7() requires true { }")
    val nexts = Vector("fn next(p: u8) { 1 }", "#[verus_spec(requires p > 0)] pub fn next(p: u8) { 1 }",
        "pub open spec fn next(p: u8) -> bool { 1 }", "proof fn next(p: u8) requires p > 0 { 1 }", "unsafe fn next(p: u8) { 1 }",
        "pub const exec fn next() { 1 }", "extern \"C\" fn next() { 1 }", "impl Z { fn next(p: u8) { 1 } }", "unsafe impl Z for Y { }",
        "const NX: u8 = 2;", "static NX: u8 = 2;", "struct NX { n: u8 }", "pub struct NX(u8);", "enum NX { A }", "trait NX { }", "type NX = u8;", "use n::x;",
        "mod nx { }", "extern \"C\" { fn next(); }", "broadcast group nx { a }", "macro_rules! nx { () => {} }")

    * - {
      // Deletion grid: delete each non-delimiter token of each kind of item, with each kind of item
      // after it, at the top level, in an impl, and in a function body. The next item must survive
      // exactly, and losing or changing anything must be diagnosed.
      var cases = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for ((ctx, pre, post) <- Vector(("top level", "", ""), ("impl", "impl Q { ", " }"), ("body", "fn o() { ", " }"));
           next <- nexts) {
        val tail = s" $next fn last() {}"
        def run(src: Predef.String): (Vector[Predef.String], RustIndex, Reporter) = {
          val (idx, r) = parse(s"verus!{ $pre$src$post }")
          (sigs(idx, 8 + pre.length + src.length - tail.length).drop(if (pre == "") 0 else 1), idx, r)
        }
        val (ref, _, refR) = run(tail)
        assert(!refR.hasError, s"$ctx: $next: ${errs(refR)}")
        for (item <- items) {
          val (whole, _, wr) = run(item + tail)
          assert(!wr.hasError && whole.takeRight(ref.size) == ref, s"$ctx: $item $next: ${errs(wr)}")
          val toks = RustLexer.lex(org.sireum.hamr.codegen.common.parsers.SourceText.create(None(), String(item)), Reporter.create)
          for (t <- toks.tokens.elements if t.span.length > Z(0) && !"()[]{}".contains(t.text.value) || t.text.value == "") if (t.span.length > Z(0)) {
            cases += 1
            val m = item.substring(0, t.span.offset.toInt) + " " + item.substring(t.span.end.toInt)
            val (got, idx, r) = run(m + tail)
            if (got.takeRight(ref.size) != ref) failures += s"$ctx: next item changed: [$m] [$next]"
            if (r.hasError.value != idx.regions.elements.exists(_.kind == org.sireum.hamr.codegen.common.parsers.RegionKind.Recovered) && !r.hasError.value)
              failures += s"$ctx: region without a diagnostic: [$m]"
            // fewer items than expected, without a diagnostic (`use a::b;` without its `use` is a valid
            // statement in a body, as is a macro call)
            val validStmt = item.startsWith("foo") || m.trim.matches("[a-zA-Z0-9_:]+\\s*;")
            if (!r.hasError.value && got.size < ref.size + (if (ctx == "body" && validStmt) 0 else 1)) failures += s"$ctx: silent loss: [$m] [$next]"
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
      assert(fn(idx, "f").qualifiers.elements.map(_.value) == Vector("const", "exec") && fn(idx, "f").vis.value == "pub")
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
          |  spec fn s() -> bool { &&& forall|x: u8| A &&& exists|y: u8| (&&& B &&& C) }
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
        ("attribute", s"#[verus_spec(\n$contract)]\npub fn f(x: u8) { let a = 1; }\npub fn after() { }\n", 150),
        ("macro", s"verus! {\npub fn f(x: u8)\n$contract{ let a = 1; }\npub fn after() { }\n}\n", 600))) {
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
        ("struct S(u8,, u16);", ""), ("enum E { A(u8 u8), B }", ""), ("enum E { A = 1 B }", ""), ("use a::{b c};", ""), ("type X = <A as B C>::D;", ""),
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
          |  fn t(tracked x: X) -> (tracked r: (A, B)) { let tracked (a, Tracked(b)) = x; let ghost &c = d; let tracked = 1; let ghost: u8 = 2; r }
          |  fn u() -> (Tracked(s): Tracked<S>) { s }
          |  broadcast use g, h::i,;
          |}
          |vstd::prelude::verus! { fn v() requires w { } }
          |fn o() { a(); vstd::prelude::verus! { fn p() { verus! { fn q() ensures w { } } } } #[x] ::vstd::verus! { fn s() { } } let y = 1; }
          |fn bare() -> A + {}
          |""".stripMargin)
      assert(!r.hasError, errs(r))
      assert(idx.locals(String("t")).elements.map(b => (b.name.value, b.mode.value)) ==
        Vector(("a", "tracked"), ("b", "tracked"), ("c", "ghost"), ("tracked", ""), ("ghost", "")), idx.locals(String("t")))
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
        ("entries", n => "verus! { fn f() ensures\n" + "f(a,\n// guarantee a\nb),\n" * n + "{} }"), ("literals", n => "fn f() { " + "S { a: " * 100 + "x " * n + " }"))) {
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
        ("x as ", "", "fn() -> ", ""), ("a ==> ", ""), ("#[a] (", ")"), ("impl S { fn f() {", "} }"), ("const A: u8 = if x { ", "};"), ("use ", ";", "a::{", "}")).map {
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
  }
}
