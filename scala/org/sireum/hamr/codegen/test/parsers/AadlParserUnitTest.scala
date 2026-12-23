package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{SourceText, Span, TriviaKind}
import org.sireum.hamr.codegen.common.parsers.aadl._
import org.sireum.hamr.codegen.common.parsers.gumbo._
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 5 unit fixtures for the AADL and GUMBO parsers (`RobustParsers-requirements.md` §7.1, §7.11;
  * `RobustParsers-phase5-plan.md`). */
class AadlParserUnitTest extends TestSuite {

  def parse(src: Predef.String): (AadlIndex, Reporter) = {
    val r = Reporter.create
    (AadlSyntax.parse(SourceText.create(None(), String(src)), r), r)
  }

  def noErrors(r: Reporter): Unit = assert(!r.hasError.value, r.messages)

  def text(idx: AadlIndex, sp: Span): Predef.String = idx.source.text(sp).value

  def sym(idx: AadlIndex, kind: AadlSymbolKind.Type, name: Predef.String): AadlSymbol = {
    val c = idx.symbols.elements.filter(s => s.kind == kind && s.name.value == name)
    assert(c.size == 1, s"$kind $name: ${c.size}")
    c.head
  }

  def lineOf(idx: AadlIndex, off: Z): Int = idx.source.lineOf(off).toInt

  def gumbo(src: Predef.String, dialect: GumboDialect.Type, library: Boolean = false): (GumboAnnex, Reporter, SourceText) = {
    val r = Reporter.create
    val st = SourceText.create(None(), String(src))
    (GumboSyntax.parse(source = st, body = Span(0, st.size), dialect = dialect, isLibrary = if (library) T else F,
      uncertain = F, reporter = r), r, st)
  }

  val tests = Tests {

    * - {
      // §7.1 lexing: case-insensitive words keep their spelling; a string is scanned before comments (`--` inside one is
      // text); an annex body is one raw token; based numerals; the token stream is lossless, Unicode and NUL included
      val src = "PACKAGE p -- comment\nPublic\n  x: constant aadlstring => \"a -- not a comment\";\n" +
        "num => 16#FF_FF# + 1.5e3; café \u0000 😀\nannex Foo {** anything -- here; \"**}\" **};\nEND p;\n"
      val r = Reporter.create
      val t = AadlLexer.lex(SourceText.create(None(), String(src)), r)
      val toks = t.tokens.elements.filter(_.kind != AadlTokenKind.Eof)
      assert(toks.head.isWord("package") && toks.head.text.value == "PACKAGE")
      assert(toks.exists(x => x.kind == AadlTokenKind.Str && x.text.value == "\"a -- not a comment\""))
      assert(t.trivia.elements.count(_.kind == TriviaKind.LineComment) == 1)
      val annex = toks.filter(_.kind == AadlTokenKind.Annex)
      // (the body ends at the first `**}`, which here is inside a string: annex bodies are raw, as OSATE reads them)
      assert(annex.size == 1 && annex.head.text.value.startsWith("{** anything"), annex)
      assert(toks.exists(x => x.kind == AadlTokenKind.Number && x.text.value == "16#FF_FF#"))
      assert(toks.exists(x => x.kind == AadlTokenKind.Number && x.text.value == "1.5e3"))
      val pieces = (toks.map(x => (x.span.offset.toLong, x.span.length.toLong)) ++ t.trivia.elements.map(x => (x.span.offset.toLong, x.span.length.toLong))).sortBy(_._1)
      var pos = 0L
      for ((o, l) <- pieces) { assert(o == pos, (o, pos)); pos = o + l }
      assert(pos == t.source.size.toLong)
      // the NUL is reported, kept as trivia
      assert(r.errors.elements.exists(_.text.value.startsWith("Unexpected character")))
    }

    * - {
      // §7.1 declarations: a package with every section kind, a property set, classifiers of every category; spans
      val src =
        """package Pkg
          |public
          |  with Base_Types, Other::Sub;
          |  renames Other::Sub::all;
          |  feature group FG_Base
          |    features
          |      a: in data port Base_Types::Integer;
          |  end FG_Base;
          |  feature group FG_Inv
          |    inverse of FG_Base
          |  end FG_Inv;
          |  THREAD Producer
          |    features
          |      out_p: out event data port Base_Types::Integer_8 {Data_Size => 8 bits;};
          |      fg: feature group inverse of FG_Base;
          |      bus_a: requires bus access B.impl;
          |      on: in event port;
          |    flows
          |      src: flow source out_p;
          |    properties
          |      Dispatch_Protocol => Periodic;
          |      Period => 1000 ms applies to out_p;
          |  end Producer;
          |  thread implementation Producer.impl
          |    calls
          |      seq: { c1: subprogram S; };
          |  end Producer.impl;
          |  thread group TG
          |  end TG;
          |  virtual processor VP
          |  end VP;
          |  system S
          |  end S;
          |  system implementation S.impl extends S.base (p => thread Producer)
          |    subcomponents
          |      prod: thread Producer.impl;
          |      arr: data Base_Types::Integer_8[4];
          |    connections
          |      c1: port prod.out_p -> cons.in_p;
          |      c2: feature group a.fg <-> b.fg;
          |    flows
          |      e2e: end to end flow prod.src -> c1 -> cons.snk;
          |    modes
          |      m1: initial mode;
          |      m2: mode;
          |      t1: m1 -[ prod.out_p ]-> m2;
          |    properties
          |      Foo::Bar +=> 3 in modes (m1);
          |    annex Gumbo {**
          |      invariants
          |        inv I1: T;
          |    **};
          |  end S.impl;
          |private
          |  annex GUMBO {** functions def fn(): Base_Types::Boolean := T; **};
          |end Pkg;
          |
          |property set Props is
          |  with Base_Types;
          |  Kind: type enumeration (a, b);
          |  Size: aadlinteger applies to (all);
          |  Max: constant aadlinteger => 42;
          |end Props;
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val pkg = sym(idx, AadlSymbolKind.Package, "Pkg")
      assert(text(idx, pkg.span).startsWith("package Pkg") && text(idx, pkg.span).endsWith("end Pkg;"))
      assert(idx.owned(pkg.id, (k: AadlSymbolKind.Type) => k == AadlSymbolKind.With).size == 2)
      assert(sym(idx, AadlSymbolKind.Renames, "").detail.value.contains("Other::Sub::all"))
      // feature group types: `inverse of` at type level (synthetic: the corpus has none) and at feature level
      assert(sym(idx, AadlSymbolKind.FeatureGroupType, "FG_Inv").inverseOf.value == "FG_Base")
      val fg = sym(idx, AadlSymbolKind.Feature, "fg")
      assert(fg.category.value == "feature group" && fg.inverseOf.value == "FG_Base")
      // categories, any case, multi-word
      val prod = sym(idx, AadlSymbolKind.ComponentType, "Producer")
      assert(prod.category.value == "thread" && text(idx, prod.headerSpan) == "THREAD Producer")
      assert(sym(idx, AadlSymbolKind.ComponentType, "TG").category.value == "thread group")
      assert(sym(idx, AadlSymbolKind.ComponentType, "VP").category.value == "virtual processor")
      // features: direction and kind, classifier, inline properties owned by the feature
      val out = sym(idx, AadlSymbolKind.Feature, "out_p")
      assert(out.category.value == "out event data port" && out.classifier.value == "Base_Types::Integer_8")
      assert(idx.properties(out.id).map(_.name.value).elements == Seq("Data_Size"))
      assert(sym(idx, AadlSymbolKind.Feature, "bus_a").category.value == "requires bus access")
      // a GUMBO keyword (`on`) is an ordinary AADL identifier outside the annex
      assert(sym(idx, AadlSymbolKind.Feature, "on").category.value == "in event port")
      assert(sym(idx, AadlSymbolKind.FlowSpec, "src").category.value == "source")
      val period = idx.properties(prod.id).filter(_.name.value == "Period")
      assert(period.size == 1 && text(idx, period(0).valueSpanOpt.get) == "1000 ms" && period(0).detail.value == "applies to out_p")
      // calls, extends with prototype bindings, arrays, connections, end-to-end flows, modes, `+=>`
      assert(sym(idx, AadlSymbolKind.Call, "c1").owner == sym(idx, AadlSymbolKind.CallSequence, "seq").id)
      val simpl = sym(idx, AadlSymbolKind.ComponentImplementation, "S.impl")
      assert(simpl.extendsText.value == "S.base (p => thread Producer)")
      assert(sym(idx, AadlSymbolKind.Subcomponent, "arr").detail.value == "[4]")
      assert(sym(idx, AadlSymbolKind.Connection, "c1").detail.value == "prod.out_p -> cons.in_p")
      assert(sym(idx, AadlSymbolKind.Connection, "c2").category.value == "feature group")
      assert(sym(idx, AadlSymbolKind.EndToEndFlow, "e2e").detail.value == "prod.src -> c1 -> cons.snk")
      assert(sym(idx, AadlSymbolKind.ModeTransition, "t1").detail.value == "m1 -[ prod.out_p ]-> m2")
      val plus = idx.properties(simpl.id)
      assert(plus.size == 1 && plus(0).category.value == "+=>" && plus(0).detail.value == "in modes (m1)")
      // property sets
      assert(sym(idx, AadlSymbolKind.PropertyType, "Kind").owner == sym(idx, AadlSymbolKind.PropertySet, "Props").id)
      assert(text(idx, sym(idx, AadlSymbolKind.PropertyConstant, "Max").valueSpanOpt.get) == "42")
      assert(sym(idx, AadlSymbolKind.PropertyDefinition, "Size").detail.value.contains("applies to (all)"))
      // lookups: case-insensitive, qualified or not
      assert(idx.component(String("pkg::producer")).size == 1 && idx.implementation(String("PKG::PRODUCER.IMPL")).size == 1)
      assert(idx.featureGroupType(String("fg_inv")).size == 1 && idx.packageNamed(String("pkg")).size == 1)
      assert(idx.feature(prod.id, String("OUT_P")).size == 1 && idx.subcomponents(simpl.id).size == 2 && idx.connections(simpl.id).size == 2)
      // annexes: the name in any case; GUMBO read with its clauses
      assert(idx.annex(simpl.id, String("GUMBO")).size == 1 && idx.annex(pkg.id, String("gumbo")).size == 1)
      assert(idx.gumboClause(simpl.id, String("i1")).size == 1)
      assert(idx.symbolAt(out.nameSpan.offset).get.name.value == "out_p")
      // a classifier's span runs through `end … ;`; its header is its own line (DA1)
      assert(lineOf(idx, simpl.headerSpan.offset) == src.split("\n").indexWhere(_.contains("system implementation S.impl")) + 1)
    }

    * - {
      // §7.1 GUMBO, AADL dialect: every section and clause kind, ids and their spans, descriptors (multi-line, with `--`
      // inside), keywords in any case, payloads
      val src =
        """  STATE
          |    lastCmd: Base_Types::Boolean;
          |  functions
          |    @spec def fn(x: Base_Types::Integer): Base_Types::Boolean := assume x > 0; guarantee res; x > 1;
          |  INVARIANTS
          |    inv Inv1 "an invariant -- with dashes
          |             |  and a second line": T;
          |  integration
          |    assume A1: x >= 0;
          |    guarantee G1 "out": y >= 0;
          |  initialize
          |    modifies lastCmd;
          |    guarantee initG: lastCmd == F;
          |    infoflow flow0: from (), to (lastCmd);
          |  compute
          |    modifies lastCmd, other;
          |    assume ca: T;
          |    guarantee cg: T;
          |    compute_cases
          |      case c1 "first": assume a > 0; guarantee b > 0;
          |      case c2: guarantee b == 0;
          |    handle in_p:
          |      guarantee hg: T;
          |      cases
          |        case hc: guarantee T;
          |    infoflow flow1 "f": from (in_p, lastCmd), to (out_p);
          |  monitor
          |    guarantee mg: T;
          |    alert mg on alarm;
          |  composition sys {
          |    components
          |      a = top.a;
          |    ports
          |      pa = a.p;
          |    state
          |      sa = a.s;
          |    schema { split { sequence { a; b }, sequence { b; a } } }
          |    property P1 "base" { at x: T; }
          |    abstract property P2 :> P1, P0 { before y "pre": T; after z: F; }
          |  }
          |""".stripMargin
      val (g, r, st) = gumbo(src, GumboDialect.Aadl)
      noErrors(r)
      def one(k: GumboClauseKind.Type, name: Predef.String): GumboClause = {
        val c = g.clauses.elements.filter(x => x.kind == k && x.name.value == name)
        assert(c.size == 1, s"$k $name: ${c.size} ${g.clauses.elements.map(x => (x.kind, x.name)).mkString(", ")}")
        c.head
      }
      def t(sp: Span): Predef.String = st.text(sp).value
      assert(g.clauses.elements.count(_.kind == GumboClauseKind.Section) == 7)
      assert(one(GumboClauseKind.StateVar, "lastCmd").detail.value == "Base_Types::Boolean")
      val fn = one(GumboClauseKind.Function, "fn")
      assert(t(fn.exprs(0)) == "x > 1" && fn.detail.value == "(x: Base_Types::Integer): Base_Types::Boolean")
      val inv = one(GumboClauseKind.Invariant, "Inv1")
      assert(t(inv.descriptorSpanOpt.get).contains("-- with dashes") && t(inv.descriptorSpanOpt.get).contains("a second line"))
      assert(t(inv.nameSpan) == "Inv1" && t(inv.exprs(0)) == "T" && t(inv.span).endsWith("T;"))
      assert(one(GumboClauseKind.Assume, "A1").section.value == "integration")
      assert(one(GumboClauseKind.Guarantee, "initG").section.value == "initialize")
      val mods = g.clauses.elements.filter(_.kind == GumboClauseKind.Modifies)
      assert(mods.size == 2 && mods(1).exprs.elements.map(t) == Seq("lastCmd", "other"))
      val c1 = one(GumboClauseKind.Case, "c1")
      assert(c1.caseAssume.value && c1.exprs.elements.map(t) == Seq("a > 0", "b > 0") && t(c1.descriptorSpanOpt.get) == "\"first\"")
      val c2 = one(GumboClauseKind.Case, "c2")
      assert(!c2.caseAssume.value && c2.exprs.elements.map(t) == Seq("b == 0"))
      val h = one(GumboClauseKind.Handler, "in_p")
      assert(t(h.nameSpan) == "in_p" && one(GumboClauseKind.Guarantee, "hg").owner == h.id && one(GumboClauseKind.Case, "hc").owner == h.id)
      val fl = one(GumboClauseKind.InfoFlow, "flow1")
      assert(fl.fromEnds.elements.map(_._1.value) == Seq("in_p", "lastCmd") && fl.toEnds.elements.map(_._1.value) == Seq("out_p"))
      assert(fl.fromEnds.elements.forall(e => t(e._2) == e._1.value))
      assert(one(GumboClauseKind.InfoFlow, "flow0").fromEnds.isEmpty)
      val al = one(GumboClauseKind.Alert, "mg")
      assert(al.refs.elements.map(_._1.value) == Seq("mg", "alarm"))
      val comp = one(GumboClauseKind.Composition, "sys")
      assert(one(GumboClauseKind.ComponentAlias, "a").owner == comp.id && one(GumboClauseKind.PortAlias, "pa").refs(0)._1.value == "a.p")
      assert(one(GumboClauseKind.StateAlias, "sa").owner == comp.id)
      assert(g.clauses.elements.count(c => c.owner == one(GumboClauseKind.Schema, "schema").id) == 4)
      val p2 = one(GumboClauseKind.Property, "P2")
      assert(p2.isAbstract.value && p2.refs.elements.map(_._1.value) == Seq("P1", "P0"))
      val b = one(GumboClauseKind.Binding, "y")
      assert(b.detail.value == "before" && b.owner == p2.id && t(b.descriptorSpanOpt.get) == "\"pre\"")
      // lookups compare ids in any case in the AADL dialect; an alert is named by the guarantee it refers to, and is
      // found by `alerts`, not as a clause with that id (p5a 4)
      assert(g.clause(String("INV1")).size == 1)
      assert(g.clause(String("mg")).map(_.kind).elements == Seq(GumboClauseKind.Guarantee))
      assert(g.alerts(String("MG")).size == 1 && g.handlers(String("in_p")).size == 1 && g.bindings(String("y")).size == 1)
      // schema elements (p5a 10), function contracts (p5a 13), alias path spans (p5a 14)
      val refs = g.clauses.elements.filter(_.kind == GumboClauseKind.SchemaRef)
      assert(refs.map(r => (r.name.value, r.detail.value)) == Seq(("a", "split.sequence"), ("b", "split.sequence"), ("b", "split.sequence"), ("a", "split.sequence")))
      assert(fn.refs.elements.map(r => (r._1.value, t(r._2))) == Seq(("assume", "x > 0"), ("guarantee", "res")))
      assert(t(one(GumboClauseKind.PortAlias, "pa").refs(0)._2) == "a.p")
      // a section keyword after `.` or `::` inside an expression is a name (p5a 9)
      val (g2, r2, st2) = gumbo("  compute\n    guarantee g: mode == Phase.Initialize & x.monitor;\n", GumboDialect.Aadl)
      noErrors(r2)
      assert(st2.text(g2.clause(String("g"))(0).exprs(0)).value == "mode == Phase.Initialize & x.monitor")
    }

    * - {
      // §7.11 the SysML dialect: `//` and `//* … */` comments, a plain `/* */` an error, keywords case-sensitive,
      // unrestricted names, KerML expressions opaque; a library needs `library`
      val src = "  invariants // a comment\n    //* a block\n       comment */\n    inv I1 \"d\": '->:'(a, b) and (1 .. 3) -> forAll {in i; v#(i) > 0 [i32]};\n" +
        "  compute\n    compute_cases\n      case c1: assume x; guarantee if c ? a else b;\n"
      val (g, r, st) = gumbo(src, GumboDialect.Sysml)
      noErrors(r)
      val inv = g.clauses.elements.filter(_.kind == GumboClauseKind.Invariant)
      assert(inv.size == 1 && st.text(inv.head.exprs(0)).value.endsWith("[i32]}"))
      assert(g.clause(String("I1")).size == 1 && g.clause(String("i1")).isEmpty)
      val (_, r2, _) = gumbo("  INVARIANTS\n    inv I1: T;\n", GumboDialect.Sysml)
      assert(r2.hasError.value)
      val (_, r3, _) = gumbo("  invariants /* no */\n    inv I1: T;\n", GumboDialect.Sysml)
      assert(r3.errors.elements.exists(_.text.value.contains("not allowed")))
      val (lib, r4, _) = gumbo("library functions def f(): Boolean := true;", GumboDialect.Sysml, library = true)
      noErrors(r4)
      assert(lib.clauses.elements.count(_.kind == GumboClauseKind.Function) == 1)
    }

    * - {
      // recovery: a damaged item is an `Error` symbol and the items after it are read; a classifier missing its `end`
      // closes at the next classifier (reported, uncertain); a damaged GUMBO clause likewise
      val src = "package P\npublic\n  thread T\n    features\n      a: in data port X;\n      b in data port Y;\n" +
        "      c: out data port Z;\n  thread U\n    features\n      d: in event port;\n  end U;\nend P;\n"
      val (idx, r) = parse(src)
      assert(r.hasError.value)
      assert(idx.symbols.elements.exists(_.kind == AadlSymbolKind.Error))
      assert(sym(idx, AadlSymbolKind.Feature, "c").category.value == "out data port")
      assert(sym(idx, AadlSymbolKind.ComponentType, "T").uncertain.value)
      assert(!sym(idx, AadlSymbolKind.ComponentType, "U").uncertain.value && sym(idx, AadlSymbolKind.Feature, "d").owner == sym(idx, AadlSymbolKind.ComponentType, "U").id)
      val (g, rg, _) = gumbo("  invariants\n    inv I1 T;\n    inv I2: x;\n", GumboDialect.Aadl)
      assert(rg.hasError.value && g.clause(String("I2")).size == 1 && g.clauses.elements.exists(_.kind == GumboClauseKind.Error))
    }

    * - {
      // criterion 7: the name and whole spans of a representative item of every kind (p5a 12), GUMBO clauses read
      // through the AADL index in file coordinates
      val src =
        """package Pkg
          |public
          |  with Base_Types;
          |  feature group FG
          |    features
          |      a: in data port Base_Types::Integer;
          |  end FG;
          |  thread T
          |    prototypes
          |      pr: feature;
          |    features
          |      p: in event data port Base_Types::Integer {Queue_Size => 2;};
          |    flows
          |      fs: flow sink p;
          |    modes
          |      m1: initial mode;
          |      m2: mode;
          |      t1: m1 -[ p ]-> m2 {Prop => 1;};
          |    properties
          |      Period => 10 ms;
          |    annex GUMBO {**
          |      compute
          |        guarantee g1 "desc": T;
          |    **};
          |  end T;
          |  thread implementation T.i
          |    subcomponents
          |      s: data Base_Types::Integer [2][3];
          |    calls
          |      seq: { c: subprogram S; } {Prop => 2;};
          |    connections
          |      k: port s.x -> p;
          |  end T.i;
          |end Pkg;
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      def row(kind: AadlSymbolKind.Type, name: Predef.String, wholeStart: Predef.String, wholeEnd: Predef.String): Unit = {
        val sy = sym(idx, kind, name)
        assert(text(idx, sy.nameSpan) == name, (kind, name, text(idx, sy.nameSpan)))
        val w = text(idx, sy.span)
        assert(w.startsWith(wholeStart) && w.endsWith(wholeEnd), (kind, name, w))
        assert(!sy.uncertain.value, (kind, name))
      }
      row(AadlSymbolKind.With, "Base_Types", "with Base_Types", ";")
      row(AadlSymbolKind.FeatureGroupType, "FG", "feature group FG", "end FG;")
      row(AadlSymbolKind.Prototype, "pr", "pr: feature", ";")
      assert(sym(idx, AadlSymbolKind.Prototype, "pr").category.value == "feature")
      row(AadlSymbolKind.Feature, "p", "p: in event data port", "{Queue_Size => 2;};")
      row(AadlSymbolKind.FlowSpec, "fs", "fs: flow sink", "p;")
      row(AadlSymbolKind.Mode, "m1", "m1: initial mode", ";")
      row(AadlSymbolKind.ModeTransition, "t1", "t1: m1", "{Prop => 1;};")
      assert(idx.properties(sym(idx, AadlSymbolKind.ModeTransition, "t1").id).size == 1)
      row(AadlSymbolKind.PropertyAssociation, "Period", "Period =>", "10 ms;")
      row(AadlSymbolKind.AnnexSubclause, "GUMBO", "annex GUMBO", "**};")
      row(AadlSymbolKind.ComponentImplementation, "T.i", "thread implementation T.i", "end T.i;")
      row(AadlSymbolKind.Subcomponent, "s", "s: data", "[2][3];")
      assert(sym(idx, AadlSymbolKind.Subcomponent, "s").detail.value == "[2][3]")
      row(AadlSymbolKind.CallSequence, "seq", "seq: {", "{Prop => 2;};")
      row(AadlSymbolKind.Call, "c", "c: subprogram", "S;")
      row(AadlSymbolKind.Connection, "k", "k: port", "-> p;")
      // the annex body and its GUMBO clause, in file coordinates
      val annex = sym(idx, AadlSymbolKind.AnnexSubclause, "GUMBO")
      assert(text(idx, annex.valueSpanOpt.get).contains("guarantee g1"))
      val g1 = idx.gumboClause(sym(idx, AadlSymbolKind.ComponentType, "T").id, String("G1"))
      assert(g1.size == 1 && text(idx, g1(0).nameSpan) == "g1" && text(idx, g1(0).descriptorSpanOpt.get) == "\"desc\"" &&
        text(idx, g1(0).span) == "guarantee g1 \"desc\": T;")
      // names are the tokens' texts (p5a 16)
      val (idx2, r2) = parse("package P\npublic\n  thread implementation T . i\n  end T.i;\nend P;\n")
      noErrors(r2)
      assert(idx2.implementation(String("p::t.i")).size == 1)
      // a classifier whose header is not first on its line (p5a 8)
      val (idx3, r3) = parse("package P\npublic thread T\n  features p: in data port;\nend T;\nend P;\n")
      noErrors(r3)
      assert(sym(idx3, AadlSymbolKind.Feature, "p").owner == sym(idx3, AadlSymbolKind.ComponentType, "T").id)
      // duplicates are candidates, in source order
      val (idx4, _) = parse("package P\npublic\n  thread T\n  end T;\n  thread T\n  end T;\nend P;\n")
      assert(idx4.component(String("P::T")).size == 2)
      // a string in either quotes (p5a 19)
      val (_, r5) = parse("package P\npublic\n  thread T\n    properties\n      Source_Text => ('a.c', \"b.c\");\n  end T;\nend P;\n")
      noErrors(r5)
    }

    * - {
      // recovery (p5a 1, 2, 3, 11, 17): every other item survives exactly, and the damage is reported
      def check(src: Predef.String, kept: Seq[(AadlSymbolKind.Type, Predef.String)]): AadlIndex = {
        val (idx, r) = parse(src)
        assert(r.hasError.value, src)
        for ((k, n) <- kept) {
          val c = idx.symbols.elements.filter(s => s.kind == k && s.name.value == n)
          assert(c.size == 1 && !c.head.uncertain.value, (src, k, n, c))
        }
        idx
      }
      // an unclosed `(` in a property value
      val i1 = check("package P\npublic\n  thread T\n    properties\n      Period => (10 ms;\n      Priority => 3;\n  end T;\n  thread U\n  end U;\nend P;\n",
        Seq((AadlSymbolKind.PropertyAssociation, "Priority"), (AadlSymbolKind.ComponentType, "U")))
      assert(sym(i1, AadlSymbolKind.PropertyAssociation, "Period").uncertain.value)
      // a missing `;` before a section keyword, `end`, or the next item
      check("package P\npublic\n  thread T\n    features\n      p: in data port\n    flows\n      f: flow source p;\n  end T;\nend P;\n",
        Seq((AadlSymbolKind.FlowSpec, "f"), (AadlSymbolKind.ComponentType, "T")))
      val i3 = check("package P\npublic\n  thread T\n    modes\n      m1: initial mode\n    properties\n      Period => 10 ms;\n  end T;\nend P;\n",
        Seq((AadlSymbolKind.PropertyAssociation, "Period")))
      assert(sym(i3, AadlSymbolKind.Mode, "m1").uncertain.value && !i3.symbols.elements.exists(_.kind == AadlSymbolKind.Error))
      check("package P\npublic\n  thread T\n    features\n      p: in data port\n  end T;\n  thread U\n  end U;\nend P;\n",
        Seq((AadlSymbolKind.ComponentType, "U")))
      // truncation: the missing `end`s are reported, the unclosed units uncertain
      val (it, rt) = parse("package P\npublic\n  thread T\n    features\n      p: in data port;\n")
      assert(rt.errors.elements.count(_.text.value.contains("the file ends first")) == 2, rt.messages)
      assert(sym(it, AadlSymbolKind.ComponentType, "T").uncertain.value && sym(it, AadlSymbolKind.Package, "P").uncertain.value)
      assert(!sym(it, AadlSymbolKind.Feature, "p").uncertain.value)
      // an unterminated annex: reported, its body the rest of the file, the annex and its clauses uncertain
      val (ia, ra) = parse("package P\npublic\n  thread T\n    annex GUMBO {** invariants inv I1: T;\n")
      assert(ra.hasError.value)
      val an = sym(ia, AadlSymbolKind.AnnexSubclause, "GUMBO")
      assert(an.uncertain.value && text(ia, an.valueSpanOpt.get).endsWith("inv I1: T;\n"))
      assert(ia.gumboClause(sym(ia, AadlSymbolKind.ComponentType, "T").id, String("I1")).elements.forall(_.uncertain.value))
      // GUMBO: an unclosed bracket, a clause missing its `;`, a composition missing its `}`
      val (g1, r1, _) = gumbo("  invariants\n    inv I1: f(x;\n    inv I2: y;\n", GumboDialect.Aadl)
      assert(r1.hasError.value && g1.clause(String("I2")).size == 1 && !g1.clause(String("I2"))(0).uncertain.value)
      val (g2, r2, _) = gumbo("  invariants\n    inv I1 \"d\"\n    inv I2: x;\n", GumboDialect.Aadl)
      assert(r2.hasError.value && g2.clause(String("I2")).size == 1)
      val (g3, r3, _) = gumbo("  composition c {\n    components\n      a = top.a;\n", GumboDialect.Aadl)
      assert(r3.hasError.value && g3.clause(String("c")).elements.forall(_.uncertain.value))
    }
    * - {
      // step 5: the shapes the parser checks, each reported with the items around it kept exactly
      def errs(src: Predef.String): (AadlIndex, Seq[Predef.String]) = {
        val (idx, r) = parse(src)
        (idx, r.errors.elements.map(_.text.value))
      }
      def impl(body: Predef.String): Predef.String =
        s"package P\npublic\n  thread implementation T.i\n$body  end T.i;\n  thread U\n  end U;\nend P;\n"
      // a connection's kind and `source -> destination`
      for ((line, msg) <- Seq(("c: s.x -> p;", "Expected a connection kind"), ("c: port s.x p;", "Expected 'source -> destination'"),
        ("c: port s.x -> -> p;", "Expected 'source -> destination'"))) {
        val (idx, es) = errs(impl(s"    connections\n      a: port s.y -> q;\n      $line\n      b: port s.z <-> r;\n"))
        assert(es.size == 1 && es.head.startsWith(msg), (line, es))
        assert(!sym(idx, AadlSymbolKind.Connection, "a").uncertain.value && !sym(idx, AadlSymbolKind.Connection, "b").uncertain.value)
        assert(sym(idx, AadlSymbolKind.Connection, "c").uncertain.value && sym(idx, AadlSymbolKind.ComponentType, "U") != null)
      }
      // a refinement that only adds properties needs no path
      assert(errs(impl("    connections\n      c: refined to port {Timing => Immediate;};\n"))._2.isEmpty)
      // flows: `flow source|sink|path` and the features or path; `end to end flow` (its `end` closes nothing)
      for ((line, msg) <- Seq(("f: source p;", "Expected 'flow source'"), ("f: flow path p;", "Expected 'in_feature -> out_feature'"),
        ("f: flow sink p -> q;", "Expected a feature"))) {
        val (_, es) = errs(s"package P\npublic\n  thread T\n    flows\n      $line\n  end T;\nend P;\n")
        assert(es.size == 1 && es.head.startsWith(msg), (line, es))
      }
      val (ie, ee) = errs(impl("    flows\n      e: end to end flow a.f -> c -> b.g;\n      x: => end to end flow a.f;\n      y: end to end flow a.f -> c -> b.g;\n"))
      assert(ee.size == 1 && ee.head.startsWith("Expected 'flow source'"), ee)
      assert(!sym(ie, AadlSymbolKind.EndToEndFlow, "y").uncertain.value && !sym(ie, AadlSymbolKind.ComponentImplementation, "T.i").uncertain.value)
      // a mode transition `src -[ triggers ]-> dst`
      val (im, em) = errs("package P\npublic\n  thread T\n    modes\n      m1: initial mode;\n      t: m1 -[ p ] m2;\n      m2: mode;\n  end T;\nend P;\n")
      assert(em.size == 1 && em.head.startsWith("Expected 'source -[ triggers ]-> destination'"), em)
      assert(sym(im, AadlSymbolKind.ModeTransition, "t").uncertain.value && !sym(im, AadlSymbolKind.Mode, "m2").uncertain.value)
      // a classifier whose header is damaged: its `end T;` does not close the package
      val (is, es) = errs("package P\npublic\n  thred T\n    features\n      p: in data port;\n  end T;\n  thread U\n  end U;\nend P;\n")
      assert(es.exists(_.startsWith("Unexpected 'end T'")), es)
      assert(!sym(is, AadlSymbolKind.ComponentType, "U").uncertain.value && !sym(is, AadlSymbolKind.Package, "P").uncertain.value)
      // a package needs `public` or `private`
      assert(errs("package P\n  thread U\n  end U;\nend P;\n")._2 == Seq("Expected 'public' or 'private'"))
      // an unclosed property list stops at the next item line, which is kept
      val (il, el) = errs("package P\npublic\n  thread T\n    features\n      p: in data port {Queue_Size => 2;\n      q: out data port;\n  end T;\nend P;\n")
      assert(el.size == 1 && el.head.startsWith("Expected '}'"), el)
      assert(sym(il, AadlSymbolKind.Feature, "p").uncertain.value && !sym(il, AadlSymbolKind.Feature, "q").uncertain.value)
      // … also when the association lost its `;` (Codex p5b #2: the tail took the next item): `q` is kept, exact
      val (it, et) = errs("package P\npublic\n  thread T\n    features\n      p: in data port {\n        Queue_Size => 2\n      q: out data port;\n  end T;\nend P;\n")
      assert(et.size == 2 && et.head.startsWith("Expected ';'") && et(1).startsWith("Expected '}'"), et)
      val tq = sym(it, AadlSymbolKind.Feature, "q")
      assert(sym(it, AadlSymbolKind.Feature, "p").uncertain.value && !tq.uncertain.value)
      assert(it.source.text(tq.span) == String("q: out data port;"))
      assert(it.symbols.elements.exists(s => s.kind == AadlSymbolKind.PropertyAssociation && s.name == String("Queue_Size") && s.uncertain.value))
      // a schema: `;` between elements, `,` between a split's two or more `sequence { … }` branches; split, sequence,
      // and label are reserved; one error per schema
      for ((schema, msg) <- Seq(("split { sequence { a; b }, sequence b; a }", "Expected '{' after 'sequence'"),
        ("sequence { a b }", "Expected ';' before 'b'"), ("split { sequence { a }; sequence { b } }", "Expected ',' between the branches"),
        ("split { sequence { a } }", "Expected at least two"), ("split { a, b }", "Expected 'sequence { … }'"), ("a; ; b", "Expected a schema element"))) {
        val (g, r, _) = gumbo(s"  composition c {\n    schema { $schema }\n    property Q { at x: T; }\n  }\n", GumboDialect.Aadl)
        val m = r.errors.elements.map(_.text.value)
        assert(m.size == 1 && m.head.startsWith(msg), (schema, m))
        assert(g.clauses.elements.exists(c => c.kind == GumboClauseKind.Schema && c.uncertain.value))
        assert(g.clause(String("Q")).size == 1 && !g.clause(String("Q"))(0).uncertain.value)
      }
    }

    * - {
      // step 6: what the OSATE oracle found the parser accepting (each shape as `Aadl2.xtext` and `Gumbo.xtext` have it)
      def errs(src: Predef.String): (AadlIndex, Seq[Predef.String]) = {
        val (idx, r) = parse(src)
        (idx, r.errors.elements.map(_.text.value))
      }
      // `renames`: `N renames package P[::all];`, `renames P::all;`, `[N] renames feature group T;`, `[N] renames <category> T;`
      val good = Seq("A renames package Other;", "B renames package Other::all;", "renames Other::all;",
        "R renames data Base_Types::Integer;", "renames thread group Other::TG;", "G renames feature group Other::FG;",
        "renames feature group Other::FG;")
      val (ig, eg) = errs(s"package P\npublic\n  with Other, Base_Types;\n${good.map("  " + _ + "\n").mkString}  thread U\n  end U;\nend P;\n")
      assert(eg.isEmpty && ig.symbols.elements.count(s => s.kind == AadlSymbolKind.Renames && !s.uncertain.value) == good.size, eg)
      for ((line, msg) <- Seq(("renames Base_Types::Integer;", "Expected 'renames P::all;'"), ("N renames Other::all;", "Expected 'renames P::all;'"),
        ("renames package Other;", "Expected 'N renames package P;'"), ("R renames data;", "Expected a classifier after the category"),
        ("G renames feature group ;", "Expected a feature group type"), ("R renames data X\n  thread V\n  end V;", "Expected ';'"))) {
        val (idx, es) = errs(s"package P\npublic\n  with Other;\n  $line\n  thread U\n  end U;\nend P;\n")
        assert(es.size == 1 && es.head.startsWith(msg), (line, es))
        assert(idx.symbols.elements.exists(s => s.kind == AadlSymbolKind.Renames && s.uncertain.value), line)
        assert(!sym(idx, AadlSymbolKind.ComponentType, "U").uncertain.value, line)
      }
      // the number of path elements: a flow source's or sink's implementation an odd number, a flow path's two or an
      // odd number from three, an end to end flow an odd number from three
      def impl(body: Predef.String): Predef.String =
        s"package P\npublic\n  thread implementation T.i\n    flows\n$body  end T.i;\n  thread U\n  end U;\nend P;\n"
      for (line <- Seq("fs: flow source o;", "fs: flow source s.f -> c -> o;", "k: flow sink i;", "k: flow sink i -> c -> s.f;",
        "fp: flow path i -> o;", "fp: flow path i -> c -> o;", "fp: flow path i -> c -> s.f -> c2 -> o;",
        "e: end to end flow a.f -> c -> b.g;", "e: end to end flow a.f -> c -> b.g -> d -> e.h;"))
        assert(errs(impl(s"      $line\n"))._2.isEmpty, line)
      for ((line, msg) <- Seq(("fs: flow source s.f -> o;", "Expected a flow path"), ("k: flow sink i -> c;", "Expected a flow path"),
        ("fp: flow path i;", "Expected a flow path"), ("fp: flow path i -> c -> s.f -> o;", "Expected a flow path"),
        ("e: end to end flow a.f;", "Expected an end to end flow path"), ("e: end to end flow a.f -> c;", "Expected an end to end flow path"),
        ("e: end to end flow a.f -> c -> b.g -> d;", "Expected an end to end flow path"))) {
        val (idx, es) = errs(impl(s"      ok: flow path i -> o;\n      $line\n      ok2: flow sink i;\n"))
        assert(es.size == 1 && es.head.startsWith(msg), (line, es))
        assert(!sym(idx, AadlSymbolKind.FlowImpl, "ok").uncertain.value && !sym(idx, AadlSymbolKind.FlowImpl, "ok2").uncertain.value, line)
      }
      // a GUMBO keyword (any case, AADL dialect; with those of the `Properties.xtext` rules GUMBO uses) is not an id;
      // the clause is kept. The SysML dialect has its own keywords.
      for (id <- Seq("f", "T", "On", "res", "modes", "Binding")) {
        val (g, r, _) = gumbo(s"  compute\n    guarantee $id: T;\n    guarantee ok: T;\n", GumboDialect.Aadl)
        val m = r.errors.elements.map(_.text.value)
        assert(m == Seq(s"'$id' is a GUMBO keyword, not an id"), (id, m))
        assert(g.clauses.elements.count(c => c.kind == GumboClauseKind.Guarantee && !c.uncertain.value) == 2, id)
      }
      for (id <- Seq("fn", "x", "port", "data", "end", "Until1"))
        assert(!gumbo(s"  compute\n    guarantee $id: T;\n", GumboDialect.Aadl)._2.hasError.value, id)
      assert(!gumbo("  compute\n    guarantee f: true;\n", GumboDialect.Sysml)._2.hasError.value)
      val (gs, rs, _) = gumbo("  state\n    t: Base_Types::Integer;\n  functions\n    def F(): Base_Types::Boolean := T;\n", GumboDialect.Aadl)
      assert(rs.errors.elements.map(_.text.value) == Seq("'t' is a GUMBO keyword, not an id", "'F' is a GUMBO keyword, not an id"))
      assert(gs.clauses.elements.count(c => c.kind == GumboClauseKind.StateVar || c.kind == GumboClauseKind.Function) == 2)
      // an AADL keyword (any case, in any part of a name) is not a name; the declaration is kept
      def feature(name: Predef.String): Predef.String =
        s"package P\npublic\n  thread T\n    features\n      a: in data port;\n      $name: in data port;\n      b: out data port;\n  end T;\nend P;\n"
      for (k <- Seq("port", "In", "FEATURE", "type", "true", "applies")) {
        val (idx, es) = errs(feature(k))
        assert(es == Seq(s"'$k' is an AADL keyword, not a name"), (k, es))
        assert(idx.symbols.elements.count(s => s.kind == AadlSymbolKind.Feature && !s.uncertain.value) == 3, k)
      }
      for (k <- Seq("a1", "e", "f", "Port1", "timing", "x_1y"))
        assert(errs(feature(k))._2.isEmpty, k)
      assert(errs("package P\npublic\n  thread T\n  end T;\n  thread implementation T.in\n  end T.in;\nend P;\n")._2 ==
        Seq("'in' is an AADL keyword, not a name"))
      // an identifier as OSATE's ID has it: an ASCII letter, then letters and digits, single underscores between them
      for (k <- Seq("_x", "x_", "x__y", "caf\u00e9")) {
        val (idx, es) = errs(feature(k))
        assert(es.size == 1 && es.head.startsWith(s"Not an AADL identifier: '$k'"), (k, es))
        assert(idx.symbols.elements.count(s => s.kind == AadlSymbolKind.Feature) == 3, k)
      }
    }
  }
}
