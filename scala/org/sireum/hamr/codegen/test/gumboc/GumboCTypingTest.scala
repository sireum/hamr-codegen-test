package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b: the C representation of every resolved Slang type in models/GumboC's
// GUMBO expressions (GumboCTyping).

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCTyping
import org.sireum.hamr.codegen.common.gumboc.GumboCTyping.CTy
import org.sireum.hamr.codegen.common.symbols.GclAnnexClauseInfo
import org.sireum.hamr.codegen.common.util.ModelUtil
import org.sireum.hamr.codegen.test.microkit.{MicrokitTestUtil, MicrokitTests}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.hamr.ir
import org.sireum.lang.{ast => AST}
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboCTypingTest extends TestSuite {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "sysml"

  lazy val (infos, types) = {
    val model = TestUtil.getModel(Some(modelDir / ".slang" / "top_impl_Instance.json"), None(), modelDir, ISZ(), "gc", F)
    val reporter = Reporter.create
    val opts = MicrokitTests.baseOptions(workspaceRootDir = Some(modelDir.canon.value), packageName = Some("gc"))
    val me = ModelUtil.resolve(model, model.components(0).identifier.pos, "gc", opts, Map.empty, reporter)._1.get
    val gs = for (e <- me.symbolTable.annexClauseInfos.values.elements; i <- e.elements; g <- (i match {
      case g: GclAnnexClauseInfo => Seq(g)
      case _ => Seq()
    })) yield g
    (gs, me.types)
  }

  lazy val th = infos.head.gclSymbolTable.slangTypeHierarchy

  def ctyOf(t: AST.Typed): CTy = GumboCTyping.classify(t, th, types)

  def opt[A](o: org.sireum.Option[A]): Seq[A] = if (o.nonEmpty) Seq(o.get) else Seq()

  def exps(g: GclAnnexClauseInfo): Seq[AST.Exp] = {
    val a = g.annex
    // function bodies too: their return expressions
    val bodies: Seq[AST.Exp] = a.methods.elements.flatMap {
      case bm: ir.GclBodyMethod => opt(bm.method.bodyOpt).flatMap(b => b.stmts.elements.collect {
        case AST.Stmt.Return(x, _) if x.nonEmpty => x.get
        case AST.Stmt.Expr(x, _) => x
      })
      case _ => Seq()
    }
    bodies ++ a.invariants.elements.map(_.exp) ++ opt(a.integration).flatMap(_.specs.elements.map(_.exp)) ++
      opt(a.initializes).flatMap(_.guarantees.elements.map(_.exp)) ++
      opt(a.compute).flatMap(c => c.assumes.elements.map(_.exp) ++ c.guarantees.elements.map(_.exp) ++
        c.cases.elements.flatMap(k => opt(k.assumes) :+ k.guarantees) ++ c.handlers.elements.flatMap(_.guarantees.elements.map(_.exp)))
  }

  /** every sub-expression with a value type (not a method, package, object or enum object) */
  def nodes(e: AST.Exp): Seq[(Predef.String, AST.Typed)] = {
    val here: Seq[(Predef.String, AST.Typed)] = e.typedOpt match {
      case Some(t: AST.Typed.Name) => Seq((e.prettyST.render.value, t))
      case _ => Seq()
    }
    val kids: Seq[AST.Exp] = e match {
      case b: AST.Exp.Binary => Seq(b.left, b.right)
      case u: AST.Exp.Unary => Seq(u.exp)
      case s: AST.Exp.Select => opt(s.receiverOpt)
      case i: AST.Exp.Invoke => opt(i.receiverOpt) ++ Seq(i.ident) ++ i.args.elements
      case q: AST.Exp.QuantRange => Seq(q.lo, q.hi) ++ (q.fun.exp match { case AST.Stmt.Expr(x, _) => Seq(x); case _ => Seq() })
      case i: AST.Exp.If => Seq(i.cond, i.thenExp, i.elseExp)
      case _ => Seq()
    }
    here ++ kids.flatMap(nodes)
  }

  lazy val all: Seq[(Predef.String, AST.Typed)] = infos.flatMap(exps).flatMap(nodes)

  def first(text: Predef.String): CTy = {
    val m = all.find(_._1 == text)
    assert(m.nonEmpty, s"no sub-expression '$text' among:\n${all.map(_._1).distinct.mkString("\n")}")
    ctyOf(m.get._2)
  }

  "every value-typed sub-expression of the model has a C representation" in {
    val unsupported = all.map(n => (n._1, ctyOf(n._2))).collect { case (s, u: CTy.Unsupported) => s"$s: ${u.why}" }
    assert(unsupported.isEmpty, s"unsupported:\n${unsupported.distinct.mkString("\n")}")
    assert(all.size > 40, s"only ${all.size} sub-expressions found")
  }

  "ports, state, literals, conversions, indexing, enums and aggregates classify as the profile says" in {
    assert(first("api.a") == CTy.Opt(CTy.Wrapped(8, T)), "a data port is an Option of its type")
    assert(first("cnt") == CTy.Wrapped(32, T), "a state variable")
    assert(first("api.b") == CTy.Opt(CTy.Wrapped(16, F)), "an unsigned port")
    assert(first("0") == CTy.BigZ(), "an untyped integer literal is Z")
    assert(first("s16\"100\"") == CTy.Wrapped(16, T), "an s16 literal")
    first("api.r") match { case CTy.Opt(CTy.Aggregate(t)) => assert(t.name == String("GumboC::Rec_i")); case x => assert(F, s"api.r: $x") }
    first("GumboC.Mode.Idle") match { case CTy.EnumT(_, vs) => assert(vs.size == 2); case x => assert(F, s"enum literal: $x") }
    assert(first("t") == CTy.Float(32), "an F32 field")
    // the resolver's index helper returns the array's index type: a checked int64_t in [0, 3]
    // an array field read through the invocation that indexes it: IS[GumboC.Arr.I, S8] is the array Arr
    val arrs = all.filter(n => n._2 match {
      case t: AST.Typed.Name => t.ids == ISZ[String]("org", "sireum", "IS")
      case _ => false
    }).map(n => ctyOf(n._2))
    assert(arrs.nonEmpty && arrs.forall {
      case CTy.Aggregate(t) => t.name == String("GumboC::Arr")
      case _ => false
    }, s"array-valued fields: $arrs")
    val idx = all.filter(n => n._2 match {
      case t: AST.Typed.Name => t.ids == ISZ[String]("GumboC", "Arr", "I")
      case _ => false
    }).map(n => ctyOf(n._2)).collect { case n: CTy.NonWrapped => n }
    assert(idx.forall(n => n.typeLo == Some(Z(0)) && n.typeHi == Some(Z(3))), s"index types keep their bounds: $idx")
    assert(idx.nonEmpty && idx.forall(n => n.lo == 0 && n.hi == 3), s"index types: $idx")
  }

  "library range and bit types classify by their resolved metadata" in {
    def lib(n: Predef.String): CTy = ctyOf(AST.Typed.Name(ISZ[String]("org", "sireum", n), None(), ISZ()))
    assert(lib("Z8") == CTy.NonWrapped(ISZ("org", "sireum", "Z8"), -128, 127, Some(-128), Some(127)), s"Z8: ${lib("Z8")}")
    // N64's own maximum is 2^64 - 1; the C representation stops at INT64_MAX (the Z rule), and the
    // type's bound is kept, so a value between the two is a representation limit, not a range error
    assert(lib("N64") == CTy.NonWrapped(ISZ("org", "sireum", "N64"), 0, GumboCTyping.int64Max, Some(0),
      Some(Z(scala.BigInt("18446744073709551615")))), s"N64: ${lib("N64")}")
    assert(lib("N") == CTy.NonWrapped(ISZ("org", "sireum", "N"), 0, GumboCTyping.int64Max, Some(0), None()), s"N, unbounded above: ${lib("N")}")
    assert(lib("U9") == CTy.NonWrapped(ISZ("org", "sireum", "U9"), 0, 511, Some(0), Some(511)), s"U9: ${lib("U9")}")
    assert(lib("U8") == CTy.Wrapped(8, F) && lib("S64") == CTy.Wrapped(64, T), "wrapped widths")
    assert(lib("Z") == CTy.BigZ() && lib("C") == CTy.Char() && lib("F64") == CTy.Float(64), "built-ins")
    assert(lib("R").isInstanceOf[CTy.Unsupported], "R is outside the profile")
    // totality: sequences, tuples and functions are rejected, never crash; a model array's IS is its array
    def name(ids: ISZ[String], args: AST.Typed*): AST.Typed = AST.Typed.Name(ids, None(), ISZ(args: _*))
    val s8 = name(ISZ("org", "sireum", "S8"))
    val arrI = name(ISZ("GumboC", "Arr", "I"))
    assert(ctyOf(name(ISZ("org", "sireum", "IS"), name(ISZ("org", "sireum", "Z")), s8)).isInstanceOf[CTy.Unsupported], "IS[Z, S8]")
    assert(ctyOf(name(ISZ("org", "sireum", "MS"), arrI, s8)).isInstanceOf[CTy.Unsupported], "MS[GumboC.Arr.I, S8]")
    ctyOf(name(ISZ("org", "sireum", "IS"), arrI, s8)) match {
      case CTy.Aggregate(t) => assert(t.name == String("GumboC::Arr"))
      case x => assert(F, s"IS[GumboC.Arr.I, S8]: $x")
    }
    ctyOf(name(ISZ("org", "sireum", "Option"), name(ISZ("org", "sireum", "IS"), arrI, s8))) match {
      case CTy.Opt(CTy.Aggregate(_)) =>
      case x => assert(F, s"Option[IS[GumboC.Arr.I, S8]]: $x")
    }
    assert(ctyOf(name(ISZ("art", "Empty"))) == CTy.Empty() &&
      ctyOf(name(ISZ("org", "sireum", "Option"), name(ISZ("art", "Empty")))) == CTy.Opt(CTy.Empty()), "a pure event port")
    assert(ctyOf(AST.Typed.Tuple(ISZ(s8, s8))).isInstanceOf[CTy.Unsupported], "a tuple")
    assert(ctyOf(name(ISZ("org", "sireum", "Unknown_Thing"))).isInstanceOf[CTy.Unsupported], "an unknown library name")
  }
}
