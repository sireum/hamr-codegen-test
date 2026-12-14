package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b-2: normalization of models/GumboC's resolved GUMBO clauses into GumboCNorm's
// closed semantic forms.

import org.sireum._
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm._
import org.sireum.hamr.codegen.common.gumboc.GumboCNormalizer
import org.sireum.hamr.codegen.common.gumboc.GumboCTyping.CTy
import org.sireum.hamr.codegen.common.symbols.{AadlThread, GclAnnexClauseInfo, SymbolTable}
import org.sireum.hamr.codegen.common.types.AadlTypes
import org.sireum.hamr.codegen.common.util.ModelUtil
import org.sireum.hamr.codegen.test.microkit.{MicrokitTestUtil, MicrokitTests}
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.hamr.ir
import org.sireum.lang.{ast => AST}
import org.sireum.message
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboCNormTest extends TestSuite {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "sysml"
  val negativeDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "negative"

  /** a resolved model, and every clause of it normalized by one normalizer (so NaN sites are numbered
    * across clauses): each clause's label, source, form if any, and diagnostics */
  class Model(dir: Os.Path, pkg: Predef.String) {
    val (symbolTable, types, store): (SymbolTable, AadlTypes, Store) = {
      val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), pkg, F)
      val reporter = Reporter.create
      val opts = MicrokitTests.baseOptions(workspaceRootDir = Some(dir.canon.value), packageName = Some(pkg))
      val (me, st) = ModelUtil.resolve(model, model.components(0).identifier.pos, pkg, opts, Map.empty, reporter)
      assert(!reporter.hasError, reporter.messages.elements.mkString("\n"))
      (me.get.symbolTable, me.get.types, st)
    }

    def gcl(path: ISZ[String]): scala.Option[GclAnnexClauseInfo] =
      opt(symbolTable.annexClauseInfos.get(path)).flatMap(_.elements.collectFirst { case g: GclAnnexClauseInfo => g })

    def thread(name: Predef.String): AadlThread =
      symbolTable.getThreads().elements.find(t => t.path.elements.mkString(".").contains(name)).get

    def ctx(t: AadlThread, clause: Clause.Type): Ctx = GumboCNorm.threadCtx(t, gcl(t.path).get, types, store, clause)

    case class Clause_(label: Predef.String, src: AST.Exp, form: scala.Option[NExp], messages: Seq[message.Message])

    val clauses: Seq[Clause_] = {
      val reporter = Reporter.create
      val nz = GumboCNormalizer(reporter)
      var out = Seq[Clause_]()
      def add(label: Predef.String, e: AST.Exp, c: Ctx): Unit = {
        val before = reporter.messages.size
        val r = nz.normalize(e, c)
        out = out :+ Clause_(label, e, if (r.nonEmpty) scala.Some(r.get) else scala.None, reporter.messages.elements.drop(before.toInt))
      }
      for (t <- symbolTable.getThreads().elements; g <- gcl(t.path)) {
        for (m <- g.annex.methods.elements) m match {
          case bm: ir.GclBodyMethod =>
            for (b <- opt(bm.method.bodyOpt); s <- b.stmts.elements) s match {
              case AST.Stmt.Return(x, _) if x.nonEmpty => add(s"fn ${bm.method.sig.id.value}", x.get, ctx(t, Clause.Function))
              case AST.Stmt.Expr(x, _) => add(s"fn ${bm.method.sig.id.value}", x, ctx(t, Clause.Function))
              case _ =>
            }
          case _ =>
        }
        for (i <- opt(g.annex.integration); s <- i.specs.elements) add(s"integration ${s.id}", s.exp, ctx(t, Clause.Integration))
        for (i <- opt(g.annex.initializes); s <- i.guarantees.elements) add(s"initialize ${s.id}", s.exp, ctx(t, Clause.Initialize))
        def cases(prefix: Predef.String, ks: ISZ[ir.GclCaseStatement]): Unit =
          for (k <- ks.elements) {
            for (a <- opt(k.assumes)) add(s"${prefix}case ${k.id} assume", a, ctx(t, Clause.Assume))
            add(s"${prefix}case ${k.id} guarantee", k.guarantees, ctx(t, Clause.Guarantee))
          }
        for (c <- opt(g.annex.compute)) {
          for (s <- c.assumes.elements) add(s"assume ${s.id}", s.exp, ctx(t, Clause.Assume))
          for (s <- c.guarantees.elements) add(s"guarantee ${s.id}", s.exp, ctx(t, Clause.Guarantee))
          cases("", c.cases)
          for (h <- c.handlers.elements) {
            for (s <- h.assumes.elements) add(s"handler assume ${s.id}", s.exp, ctx(t, Clause.Assume))
            for (s <- h.guarantees.elements) add(s"handler ${s.id}", s.exp, ctx(t, Clause.Guarantee))
            cases("handler ", h.cases)
          }
        }
      }
      for (e <- symbolTable.annexClauseInfos.entries.elements if !symbolTable.getThreads().elements.exists(_.path == e._1);
           i <- e._2.elements) i match {
        case g: GclAnnexClauseInfo =>
          val path = ops.StringOps(ops.StringOps(e._1(0)).replaceAllLiterally("::", "^")).split(c => c == C('^'))
          val c = GumboCNorm.invariantCtx(path, g, types, store)
          for (inv <- g.annex.invariants.elements) add(s"invariant ${path.elements.last} ${inv.id}", inv.exp, c)
        case _ =>
      }
      out
    }

    def clause(label: Predef.String): Clause_ = {
      val c = clauses.find(_.label == label)
      assert(c.nonEmpty, s"no clause '$label' among: ${clauses.map(_.label).mkString(", ")}")
      c.get
    }
  }

  lazy val main = new Model(modelDir, "gc")
  lazy val negative = new Model(negativeDir, "gn")

  def opt[A](o: org.sireum.Option[A]): scala.Option[A] = if (o.nonEmpty) scala.Some(o.get) else scala.None

  /** compact text of a normalized form, for the assertions */
  def show(n: NExp): Predef.String = n match {
    case l: NLitInt => s"${l.value}:${ty(l.ty)}"
    case l: NLitBool => s"${l.value}"
    case l: NLitF32 => s"${l.value}f32"
    case l: NLitF64 => s"${l.value}f64"
    case l: NLitChar => s"'${l.value}'"
    case l: NLitString => s"\"${l.value}\""
    case p: NPort => s"${p.port}.${p.read}"
    case s: NState => if (s.pre) s"In(${s.name})" else s.name.value
    case l: NLocal => l.name.value
    case _: NValue => "value"
    case f: NField => s"${show(f.base)}.${f.field}"
    case i: NIndexConv => s"idx[${i.array.elements.mkString(".")}](${show(i.z)})"
    case i: NIndex => s"${show(i.array)}[${show(i.idx)}]"
    case o: NOp => s"${o.op}(${o.args.elements.map(show).mkString(", ")})${site(o.nanSite)}"
    case c: NConv => s"${c.from}.${c.method}(${show(c.arg)})${site(c.nanSite)}"
    case i: NIte => s"if(${show(i.cond)}, ${show(i.thenExp)}, ${show(i.elseExp)})"
    case q: NQuant => s"${if (q.isForall) "forall" else "exists"} ${q.v}:${ty(q.vTy)} in ${show(q.lo)}..${if (q.hiInclusive) "" else "<"}${show(q.hi)}: ${show(q.body)}"
    case c: NCall => s"${c.function.elements.last}(${c.args.elements.map(show).mkString(", ")})"
    case e: NEnumLit => s"${e.enumName.elements.last}#${e.ordinal}"
  }

  /** a NaN site: #nan<id> if an operand may be computed, #snan<id> if only a signalling NaN is recorded */
  def site(s: org.sireum.Option[NanSite]): Predef.String =
    if (s.isEmpty) "" else s"#${if (s.get.computed) "nan" else "snan"}${s.get.id}"

  def ty(t: CTy): Predef.String = t match {
    case w: CTy.Wrapped => w.helperPrefix.value
    case _: CTy.BigZ => "z"
    case n: CTy.NonWrapped => s"nw[${n.lo}..${n.hi}]"
    case x => x.getClass.getSimpleName
  }

  def form(label: Predef.String): Predef.String = {
    val c = main.clause(label)
    assert(c.form.nonEmpty, s"'$label' did not normalize: ${c.messages.map(_.text).mkString("; ")}")
    show(c.form.get)
  }

  "every clause of the model normalizes without a diagnostic" in {
    val messages = main.clauses.flatMap(c => c.messages.map(m => s"${c.label}: ${m.text}"))
    assert(messages.isEmpty, s"diagnostics:\n${messages.mkString("\n")}")
    val expected = scala.collection.immutable.Set[Predef.String]("fn twice", "integration aSmall", "initialize initCnt", "assume convert", "guarantee counts",
      "guarantee sends", "guarantee doubled", "guarantee wide", "guarantee indexed", "guarantee quantified",
      "guarantee enumerated", "guarantee floatBits", "guarantee oddFields", "guarantee portArray",
      "guarantee stateArray", "guarantee implications", "integration eSmall", "case nonNeg assume", "case nonNeg guarantee", "handler latched",
      "invariant Rec_i nonNegative", "invariant Div_i quotient", "fn isRun", "guarantee apiParam", "guarantee eventArray",
      "guarantee outArray", "guarantee conditional", "guarantee typedQuant", "guarantee wrappedLits", "guarantee noSend",
      "handler assume hA", "handler case hc assume", "handler case hc guarantee")
    assert(main.clauses.map(_.label).toSet == expected, s"clauses: ${main.clauses.map(_.label).mkString(", ")}")
    println(main.clauses.map(c => s"${c.label}: ${c.form.map(show).getOrElse("-")}").mkString("\n"))
  }

  /** the first subexpression of e (Binary, Unary, Select, Invoke operands) satisfying p */
  def find(e: AST.Exp, p: AST.Exp => scala.Boolean): scala.Option[AST.Exp] =
    if (p(e)) scala.Some(e) else e match {
      case b: AST.Exp.Binary => find(b.left, p).orElse(find(b.right, p))
      case u: AST.Exp.Unary => find(u.exp, p)
      case s: AST.Exp.Select => if (s.receiverOpt.nonEmpty) find(s.receiverOpt.get, p) else scala.None
      case i: AST.Exp.Invoke => (opt(i.receiverOpt).toSeq ++ i.args.elements).view.flatMap(a => find(a, p)).headOption
      case _ => scala.None
    }

  "=== and =!= follow the operands' types (SysML has no ===: the node is built from resolved operands)" in {
    val ctx = main.ctx(main.thread("pp"), Clause.Guarantee)
    def equiv(x: AST.Exp, kind: AST.ResolvedInfo.BuiltIn.Kind.Type, op: Predef.String): AST.Exp =
      AST.Exp.Binary(x, String(op), x, AST.ResolvedAttr(posOpt = x.posOpt, resOpt = Some(AST.ResolvedInfo.BuiltIn(kind, None())),
        typedOpt = Some(AST.Typed.b)), x.posOpt)
    def norm(e: AST.Exp): Predef.String = {
      val reporter = Reporter.create
      val r = GumboCNormalizer(reporter).normalize(e, ctx)
      assert(!reporter.hasError, reporter.messages.elements.mkString("\n"))
      show(r.get)
    }
    val rec = find(main.clause("guarantee floatBits").src, e => e.prettyST.render == String("api.r")).get
    val flt = find(main.clause("guarantee floatBits").src, e => e.prettyST.render == String("api.r.t")).get
    val i8 = find(main.clause("guarantee doubled").src, e => e.prettyST.render == String("api.a")).get
    // a record: Slang's === (fields by ===, so floats by value); a float: by value; others: ==
    // (Rec_i holds a float: a site that records a signalling NaN, the operands being inputs)
    assert(norm(equiv(rec, AST.ResolvedInfo.BuiltIn.Kind.BinaryEquiv, "===")) == "Equiv(r.Value, r.Value)#snan0")
    assert(norm(equiv(rec, AST.ResolvedInfo.BuiltIn.Kind.BinaryInequiv, "=!=")) == "Inequiv(r.Value, r.Value)#snan0")
    assert(norm(equiv(flt, AST.ResolvedInfo.BuiltIn.Kind.BinaryEquiv, "===")) == "Ieq(r.Value.t, r.Value.t)")
    assert(norm(equiv(i8, AST.ResolvedInfo.BuiltIn.Kind.BinaryEquiv, "===")) == "Eq(a.Value, a.Value)")
    // =>: (not in SysML) is ->: on Booleans
    val b = find(main.clause("guarantee implications").src, e => e.prettyST.render == String("api.a >= s8\"0\"")).get
    assert(norm(equiv(b, AST.ResolvedInfo.BuiltIn.Kind.Arrow, "=>:")) == "Imply(Ge(a.Value, 0:s8), Ge(a.Value, 0:s8))")
    // ≡ and ≢ resolve like === and =!=, but compare float bits on the JVM: rejected
    for ((op, kind) <- Seq("≡" -> AST.ResolvedInfo.BuiltIn.Kind.BinaryEquiv, "≢" -> AST.ResolvedInfo.BuiltIn.Kind.BinaryInequiv)) {
      val reporter = Reporter.create
      assert(GumboCNormalizer(reporter).normalize(equiv(flt, kind, op), ctx).isEmpty && reporter.hasError, op)
    }
  }

  "wrapped literals are reduced as the JVM reduces them" in {
    assert(GumboCNorm.wrap(200, 8, T) == Z(-56) && GumboCNorm.wrap(-1, 8, F) == Z(255) && GumboCNorm.wrap(256, 8, F) == Z(0))
    assert(GumboCNorm.wrap(255, 8, T) == Z(-1) && GumboCNorm.wrap(-128, 8, T) == Z(-128) && GumboCNorm.wrap(-129, 8, T) == Z(127))
    assert(GumboCNorm.wrap(Z("18446744073709551615").get, 64, T) == Z(-1))
    assert(GumboCNorm.wrap(Z("-9223372036854775808").get, 64, T) == Z("-9223372036854775808").get)
  }

  "the negative model: what is outside the profile is rejected with a position" in {
    def rejected(label: Predef.String, text: Predef.String): Unit = {
      val c = negative.clause(label)
      assert(c.form.isEmpty && c.messages.nonEmpty, s"$label: ${c.form.map(show)}")
      assert(c.messages.exists(m => m.text.value.contains(text)), s"$label: ${c.messages.map(_.text).mkString("; ")}")
      assert(c.messages.forall(m => m.posOpt.nonEmpty), s"$label: a diagnostic without a position")
    }
    rejected("initialize initIn", "no pre-state in an initialize clause")
    rejected("initialize initPort", "may not read the in port a")
    rejected("guarantee realEq", "outside the C GUMBOX profile")
    rejected("guarantee intEq", "outside the C GUMBOX profile")
    rejected("guarantee realFn", "outside the C GUMBOX profile")
    rejected("guarantee realLib", "outside the C GUMBOX profile")
    rejected("guarantee temporal", "not supported")
    rejected("fn fr", "outside the C GUMBOX profile")
    // valid: a state variable inside an assume's index (the resolver leaves it bare) is the pre-state
    val a = negative.clause("assume aIdxState")
    assert(a.messages.isEmpty, a.messages.map(_.text).mkString("; "))
    assert(show(a.form.get) == "Ge(In(sa)[idx[GumboCNeg.Arr](S32.toZ(In(k)))], -128:s8)", show(a.form.get))
  }

  "the conversion table is exactly the runtime's conversions between profile types (step 1's 555)" in {
    var accepted = 0
    var rejected = Seq[Predef.String]()
    for (from <- GumboCNorm.conversionTypes.elements.elements) {
      val module = Class.forName(s"org.sireum.conversions.${from}_Ext$$").getField("MODULE$").get(null)
      for (m <- module.getClass.getMethods.map(_.getName).distinct if m.startsWith("to") &&
        module.getClass.getMethods.exists(x => x.getName == m && x.getParameterCount == 1)) {
        if (GumboCNorm.isSupportedConversion(from, String(m))) accepted += 1 else rejected :+= s"$from.$m"
      }
    }
    assert(accepted == 555, s"accepted $accepted")
    // what is rejected: conversions to types outside the profile (R, strings, sequences)
    assert(rejected.forall(r => r.endsWith(".toR") || r.endsWith(".toCodePoints") || r.contains(".toIS") || r.contains(".toMS") ||
      r.endsWith(".toString") || r.endsWith(".toBinary")), rejected.mkString(", "))
    assert(!GumboCNorm.isSupportedConversion("R", "toZ") && !GumboCNorm.isSupportedConversion("Z", "toR") &&
      !GumboCNorm.isSupportedConversion("S8", "fromZ"))
  }

  "clauses normalize to the expected forms" in {
    assert(form("guarantee counts") == "Eq(cnt, Add(In(cnt), 1:s32))", form("guarantee counts"))
    // MustSend(o, cnt), as the resolver expands it
    assert(form("guarantee sends") == "CondAnd(o.Present, Eq(o.Payload, cnt))", form("guarantee sends"))
    assert(form("assume convert") == "Lt(S8.toS16(a.Value), 100:s16)", form("assume convert"))
    assert(form("guarantee wide") == "Eq(z.Value, U16.toS64(b.Value))", form("guarantee wide"))
    assert(form("guarantee indexed") == "Ne(r.Value.vals[idx[GumboC.Arr](0:z)], -128:s8)", form("guarantee indexed"))
    assert(form("guarantee quantified") == "forall i:z in 0:z..3:z: Ge(r.Value.vals[idx[GumboC.Arr](i)], -128:s8)", form("guarantee quantified"))
    assert(form("guarantee enumerated") == "Or(Eq(r.Value.mode, Mode#0), Eq(r.Value.mode, Mode#1))", form("guarantee enumerated"))
    assert(form("guarantee doubled") == "Eq(twice(a.Value), Add(a.Value, a.Value))", form("guarantee doubled"))
    assert(form("fn twice") == "Add(x, x)", form("fn twice"))
    // a case's assume reads a bare state variable as the pre-state; its guarantee as the post-state
    assert(form("case nonNeg assume") == "Ge(a.Value, 0:s8)", form("case nonNeg assume"))
    assert(form("case nonNeg guarantee") == "Gt(cnt, In(cnt))", form("case nonNeg guarantee"))
    assert(form("integration aSmall") == "And(Ge(a.Value, -10:s8), Le(a.Value, 10:s8))", form("integration aSmall"))
    assert(form("handler latched") == "Eq(last, e.Payload)", form("handler latched"))
    assert(form("invariant Rec_i nonNegative") == "Ge(value.t, 0.0f32)", form("invariant Rec_i nonNegative"))
    assert(form("invariant Div_i quotient") == "Ge(Div(value.n, value.d), 0:s32)", form("invariant Div_i quotient"))
    // == on a computed float observes NaN bits that are unspecified: a numbered site; on given floats, none
    // fields named get and nonEmpty are fields, not port operations
    assert(form("guarantee oddFields") == "Or(odd.Value.nonEmpty, Ge(odd.Value.get, 0:s8))", form("guarantee oddFields"))
    // a port that is an array, and a state variable that is one (before and after)
    assert(form("guarantee portArray") == "Ge(arr.Value[idx[GumboC.Arr](0:z)], -128:s8)", form("guarantee portArray"))
    assert(form("guarantee stateArray") == "Or(Eq(In(sa)[idx[GumboC.Arr](0:z)], sa[idx[GumboC.Arr](0:z)]), true)", form("guarantee stateArray"))
    // SysML's '->:'(p, q) is eager, `implies` conditional
    assert(form("guarantee implications") == "And(Imply(Ge(a.Value, 0:s8), Gt(a.Value, -1:s8)), CondImply(Ge(a.Value, 0:s8), Gt(a.Value, -1:s8)))",
      form("guarantee implications"))
    // an integration clause's bare event-data port is the payload that arrives
    assert(form("integration eSmall") == "Ge(e.Payload, 0:s32)", form("integration eSmall"))
    // a computed operand: any NaN is recorded (its bits are unspecified); given ones: a signalling NaN
    assert(form("guarantee floatBits") == "And(Or(Eq(Add(r.Value.t, 1.0f32), r.Value.t)#nan0, true), Or(Eq(r.Value.t, r.Value.t)#snan1, true))",
      form("guarantee floatBits"))
    // a parameter named api is the parameter, not the resolver's api (there is a port named mode)
    assert(form("fn isRun") == "Eq(api.mode, Mode#1)", form("fn isRun"))
    assert(form("guarantee apiParam") == "Or(isRun(r.Value), Eq(r.Value.mode, Mode#0))", form("guarantee apiParam"))
    assert(form("guarantee eventArray") == "CondImply(ea.Present, Ge(ea.Payload[idx[GumboC.Arr](0:z)], -128:s8))", form("guarantee eventArray"))
    assert(form("guarantee outArray") == "Or(Eq(oa.Value[idx[GumboC.Arr](1:z)], arr.Value[idx[GumboC.Arr](1:z)]), true)", form("guarantee outArray"))
    assert(form("guarantee conditional") == "Ge(if(Ge(a.Value, 0:s8), a.Value, 0:s8), 0:s8)", form("guarantee conditional"))
    assert(form("guarantee typedQuant") == "Or(exists j:s8 in 0:s8..3:s8: Eq(j, a.Value), true)", form("guarantee typedQuant"))
    // s8"200" is -56 and u16"-1" (SysML folds the minus) is 65535, as on the JVM
    assert(form("guarantee wrappedLits") == "Or(And(Ne(a.Value, -56:s8), Ne(b.Value, 65535:u16)), true)", form("guarantee wrappedLits"))
    assert(form("guarantee noSend") == "Or(Not(pe.Present), pe.Present)", form("guarantee noSend"))
    // handler assumes and cases: an assume's bare state is the pre-state
    assert(form("handler assume hA") == "Ge(In(last), 0:s32)", form("handler assume hA"))
    assert(form("handler case hc assume") == "Gt(In(last), 0:s32)", form("handler case hc assume"))
    assert(form("handler case hc guarantee") == "Or(Eq(last, In(last)), true)", form("handler case hc guarantee"))
  }
}
