package org.sireum.hamr.codegen.test.gumboc

// Shared by the C GUMBOX tests (milestone 1, step 2): the GumboC models resolved, their clauses with
// their normalization contexts, and a compact text of normalized forms.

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

object GumboCTestSupport {
  /** a Scala set of Java strings (`Set` is Slang's under `import org.sireum._`) */
  type SSet = scala.collection.immutable.Set[Predef.String]
  def SSet(xs: Predef.String*): SSet = scala.collection.immutable.Set(xs: _*)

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

}

/** A resolved model of the C GUMBOX tests, and its clauses: each with its label, source and
  * normalization context; `clauses` normalizes all of them with one normalizer (NaN sites numbered
  * across clauses). */
class GumboCModel(dir: Os.Path, pkg: Predef.String, json: Predef.String = "top_impl_Instance.json") {
  import GumboCTestSupport._
  val (symbolTable, types, store): (SymbolTable, AadlTypes, Store) = {
    val model = TestUtil.getModel(Some(dir / ".slang" / json), None(), dir, ISZ(), pkg, F)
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

  /** a clause: its label, source, context, and the thread or datatype it belongs to */
  case class Source(label: Predef.String, src: AST.Exp, ctx: Ctx, thread: scala.Option[AadlThread], datatype: scala.Option[ISZ[String]])

  case class Clause_(label: Predef.String, src: AST.Exp, form: scala.Option[NExp], messages: Seq[message.Message], source: Source)

  val sources: Seq[Source] = {
    var out = Seq[Source]()
    var thr: scala.Option[AadlThread] = scala.None
    def add(label: Predef.String, e: AST.Exp, c: Ctx): Unit = out = out :+ Source(label, e, c, thr, opt(c.invariantOwner))
    for (t <- symbolTable.getThreads().elements; g <- gcl(t.path)) {
      thr = scala.Some(t)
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
    thr = scala.None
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

  /** every clause normalized by nz, in order (so NaN sites are numbered across clauses) */
  def normalizeAll(nz: GumboCNormalizer, reporter: Reporter): Seq[Clause_] =
    for (s <- sources) yield {
      val before = reporter.messages.size
      val r = nz.normalize(s.src, s.ctx)
      Clause_(s.label, s.src, if (r.nonEmpty) scala.Some(r.get) else scala.None, reporter.messages.elements.drop(before.toInt), s)
    }

  lazy val clauses: Seq[Clause_] = {
    val reporter = Reporter.create
    normalizeAll(GumboCNormalizer(reporter), reporter)
  }

  def clause(label: Predef.String): Clause_ = {
    val c = clauses.find(_.label == label)
    assert(c.nonEmpty, s"no clause '$label' among: ${clauses.map(_.label).mkString(", ")}")
    c.get
  }
}

