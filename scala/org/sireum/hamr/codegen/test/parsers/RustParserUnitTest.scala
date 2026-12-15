package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.Span
import org.sireum.hamr.codegen.common.parsers.rust._
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Focused checks of the Phase 0 Rust/Verus item-level parser on small inline sources. */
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
          |        res.unwrap() > 0),
          |  { self.api.get() }
          |}
          |""".stripMargin
      val (idx, _) = parse(src)
      assert(gumboIds(fn(idx, "get"), "ensures") == Vector("integrationX"))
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
      val (_, scopeOpt) = idx.symbolAt(k.nameSpan.offset)
      assert(scopeOpt.nonEmpty && scopeOpt.get.kind == ScopeKind.MatchArm)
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
  }
}
