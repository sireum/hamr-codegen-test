package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b-4: the JVM oracle of the C GUMBOX. It interprets a clause's resolved Slang AST
// (independently of GumboCNorm and GumboCEmit) with the Slang runtime's own values and operations:
// every arithmetic, bitwise, comparison and equality operation is the runtime's method on the
// operand's runtime class, every conversion is `org.sireum.conversions.<From>`'s, every typed literal
// is the runtime's interpolator's. Only GUMBO's glue is the interpreter's: ports (`api.p`, an event
// port's Option), state and `In(x)`, locals and an invariant's value, the index helpers (the index
// type's bounds), IS indexing, record fields, enum elements, GUMBO function calls, the short-circuit
// Booleans and quantifiers. A runtime exception is a Slang failure, at the position of the node whose
// operation threw.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm.{Clause, Ctx}
import org.sireum.hamr.codegen.common.symbols.{GclAnnexClauseInfo, GclAnnexLibInfo}
import org.sireum.hamr.ir
import org.sireum.hamr.codegen.common.types.{AadlTypes, ArrayType}
import org.sireum.lang.{ast => AST}
import org.sireum.message.Position

import scala.collection.immutable.ListMap
import scala.collection.immutable.{Map => SMap}

object GumboCOracle {

  /** a record value: its fields by name, in declaration order */
  case class Rec(name: Predef.String, fields: ListMap[Predef.String, Any])

  /** an array value */
  case class Arr(elems: Vector[Any])

  /** an enum value: its enum's name and the element's ordinal */
  case class EnumV(name: Predef.String, ordinal: scala.Int)

  /** the resolver's `api`: the thread's ports */
  case object Api

  /** a Slang failure: the position of the node whose operation failed, why, and the C GUMBOX error
    * kind it corresponds to (an index helper's bound: INDEX_RANGE; a conversion: CONVERSION_RANGE; an
    * absent payload: ABSENT_EVENT; a division or remainder by zero: DIV_BY_ZERO; any other runtime
    * exception, a value outside its type: TYPE_RANGE) */
  case class Fail(posOpt: Option[Position], what: Predef.String, kind: Predef.String) extends Exception(what)

  /** a construct the oracle cannot evaluate: a test failure, never a skipped comparison */
  case class Unsupported(what: Predef.String) extends Exception(what)

  /** A port's value: a data port's value, or an event port's Option of its payload (a pure event
    * port's payload is `()`). */
  case class PortV(isEvent: scala.Boolean, value: scala.Option[Any])

  /** What a clause reads: its thread's ports, the state before and after, the locals (function
    * parameters, quantifier variables), an invariant's value, and the clause's kind (an assume reads a
    * bare state variable as the pre-state). */
  case class Env(ports: SMap[Predef.String, PortV], pre: SMap[Predef.String, Any], post: SMap[Predef.String, Any],
                 locals: SMap[Predef.String, Any], value: scala.Option[Any], clause: Clause.Type, readPre: scala.Boolean)

  // --- runtime values and operations

  def b(v: scala.Boolean): B = B(v)

  /** a runtime value of the Slang type `name` (`S8`, `Z8`, `U9`, `C`, ...) from a raw value */
  def box(name: Predef.String, raw: Any): Any = {
    name match {
      case "B" => return B(raw.asInstanceOf[java.lang.Boolean].booleanValue)
      case "Z" => return raw
      case _ =>
    }
    val cls = Class.forName(s"org.sireum.$name")
    if (cls.isInstance(raw)) return raw
    cls.getConstructors.find(_.getParameterCount == 1) match {
      case scala.Some(ctor) => ctor.newInstance(raw.asInstanceOf[AnyRef])
      case _ => throw Unsupported(s"no constructor for $name")
    }
  }

  /** the raw value a conversion method takes for a parameter of class pt */
  def unbox(v: Any, pt: Class[_]): AnyRef = {
    if (pt.isInstance(v)) return v.asInstanceOf[AnyRef]
    v.getClass.getMethod("value").invoke(v)
  }

  def companion(name: Predef.String): AnyRef = Class.forName(s"org.sireum.$name$$").getField("MODULE$").get(null)

  /** a typed literal, by the runtime's interpolator (`s8"200"` is S8.$String("200")) */
  def typedLit(prefix: Predef.String, text: Predef.String): Any = {
    val name: Predef.String = prefix.toUpperCase
    val c = companion(name)
    // `S8.$String` is the interpolator object; its apply takes the literal's text
    val interp = c.getClass.getMethod("$String").invoke(c)
    val m = interp.getClass.getMethods.find(m => m.getName == "apply" && m.getParameterCount == 1)
      .getOrElse(throw Unsupported(s"no interpolator $prefix"))
    val arg: AnyRef = if (m.getParameterTypes()(0) == classOf[org.sireum.String]) String(text).asInstanceOf[AnyRef] else text
    // the interpolator's own failure (a literal outside its type) is the runtime's, not reflection's
    val r = try m.invoke(interp, arg) catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    box(name, r)
  }

  /** `conversions.<from>.<method>(v)` */
  def conversion(from: Predef.String, method: Predef.String, v: Any, posOpt: Option[Position]): Any = {
    val mod = companion(s"conversions.$from")
    val m = mod.getClass.getMethods.find(x => x.getName == method && x.getParameterCount == 1)
      .getOrElse(throw Unsupported(s"no conversion $from.$method"))
    val r = try m.invoke(mod, unbox(v, m.getParameterTypes()(0))) catch {
      case e: java.lang.reflect.InvocationTargetException => throw Fail(posOpt, s"$from.$method: ${e.getCause}", "CONVERSION_RANGE")
    }
    val to: Predef.String = if (method.startsWith("toRaw")) method.substring(5) else method.substring(2)
    box(to, r)
  }

  // the integer types' operations, through the runtime's ZLike and Z.BV interfaces (T erases to the
  // interface, so any integer type's boxed value works; callers instantiate T arbitrarily)
  private def zop[T <: ZLike[T]](kind: AST.ResolvedInfo.BuiltIn.Kind.Type, l: Any, r: Any): Any = {
    import AST.ResolvedInfo.BuiltIn.Kind._
    val x = l.asInstanceOf[T]
    val y = r.asInstanceOf[T]
    kind match {
      case BinaryAdd => x + y
      case BinarySub => x - y
      case BinaryMul => x * y
      case BinaryDiv => x / y
      case BinaryRem => x % y
      case BinaryLt => x < y
      case BinaryLe => x <= y
      case BinaryGt => x > y
      case BinaryGe => x >= y
      case _ => throw Unsupported(s"integer $kind")
    }
  }

  private def bvop[T <: Z.BV[T]](kind: AST.ResolvedInfo.BuiltIn.Kind.Type, l: Any, r: Any): Any = {
    import AST.ResolvedInfo.BuiltIn.Kind._
    val x = l.asInstanceOf[T]
    val y = r.asInstanceOf[T]
    kind match {
      case BinaryShl => x << y
      case BinaryShr => x >> y
      case BinaryUshr => x >>> y
      case BinaryAnd => x & y
      case BinaryOr => x | y
      case BinaryXor => x |^ y
      case _ => throw Unsupported(s"bit-vector $kind")
    }
  }

  private def zneg[T <: ZLike[T]](v: Any): Any = -v.asInstanceOf[T]
  private def bvnot[T <: Z.BV[T]](v: Any): Any = ~v.asInstanceOf[T]
  private def zinc[T <: ZLike[T]](v: Any): Any = v.asInstanceOf[T].increase

  /** a runtime operation on runtime values, by the operand's runtime class */
  def binary(kind: AST.ResolvedInfo.BuiltIn.Kind.Type, l: Any, r: Any): Any = {
    import AST.ResolvedInfo.BuiltIn.Kind._
    kind match {
      case BinaryEq => return b(l == r)
      case BinaryNe => return b(l != r)
      case _ =>
    }
    (l, r) match {
      case (x: B, y: B) => kind match {
        case BinaryAnd => x & y
        case BinaryOr => x | y
        case BinaryXor => x |^ y
        case BinaryImply => !x | y
        case BinaryEquiv => x === y
        case BinaryInequiv => x =!= y
        case _ => throw Unsupported(s"B $kind")
      }
      case (x: F32, y: F32) => kind match {
        case BinaryAdd => x + y
        case BinarySub => x - y
        case BinaryMul => x * y
        case BinaryDiv => x / y
        case BinaryRem => x % y
        case BinaryLt => x < y
        case BinaryLe => x <= y
        case BinaryGt => x > y
        case BinaryGe => x >= y
        case BinaryEquiv => x === y
        case BinaryInequiv => x =!= y
        case BinaryFpEq => x ~~ y
        case BinaryFpNe => x !~ y
        case _ => throw Unsupported(s"F32 $kind")
      }
      case (x: F64, y: F64) => kind match {
        case BinaryAdd => x + y
        case BinarySub => x - y
        case BinaryMul => x * y
        case BinaryDiv => x / y
        case BinaryRem => x % y
        case BinaryLt => x < y
        case BinaryLe => x <= y
        case BinaryGt => x > y
        case BinaryGe => x >= y
        case BinaryEquiv => x === y
        case BinaryInequiv => x =!= y
        case BinaryFpEq => x ~~ y
        case BinaryFpNe => x !~ y
        case _ => throw Unsupported(s"F64 $kind")
      }
      case (x: C, y: C) => kind match {
        case BinaryAdd => x + y
        case BinarySub => x - y
        case BinaryLt => x < y
        case BinaryLe => x <= y
        case BinaryGt => x > y
        case BinaryGe => x >= y
        case BinaryAnd => x & y
        case BinaryOr => x | y
        case BinaryXor => x |^ y
        case BinaryShl => x << y
        case BinaryShr => x >> y
        case BinaryUshr => x >>> y
        case BinaryEquiv => x === y
        case BinaryInequiv => x =!= y
        case _ => throw Unsupported(s"C $kind")
      }
      case (_: ZLike[_], _: ZLike[_]) => kind match {
        case BinaryEquiv => b(l == r)
        case BinaryInequiv => b(l != r)
        case BinaryShl | BinaryShr | BinaryUshr | BinaryAnd | BinaryOr | BinaryXor => bvop[S8](kind, l, r)
        case _ => zop[Z](kind, l, r)
      }
      case _ => throw Unsupported(s"$kind on ${l.getClass.getName} and ${r.getClass.getName}")
    }
  }

  def unary(kind: AST.ResolvedInfo.BuiltIn.Kind.Type, v: Any): Any = {
    import AST.ResolvedInfo.BuiltIn.Kind._
    (kind, v) match {
      case (UnaryPlus, _) => v
      case (UnaryNot, x: B) => !x
      case (UnaryComplement, x: B) => ~x
      case (UnaryMinus, x: F32) => -x
      case (UnaryMinus, x: F64) => -x
      case (UnaryMinus, _: ZLike[_]) => zneg[Z](v)
      case (UnaryComplement, _: Z.BV[_]) => bvnot[S8](v)
      case _ => throw Unsupported(s"$kind on ${v.getClass.getName}")
    }
  }
}

/** The oracle of one model: evaluates its clauses' resolved expressions. */
class GumboCOracle(m: GumboCModel) {
  import GumboCOracle._
  import GumboCTestSupport._

  val aadlTypes: AadlTypes = m.types

  /** A GUMBO function's resolved body and parameters, with its context: looked up here, not through
    * the emitter (a thread's function by the thread's classifier, a library's by the library's name). */
  def function(path: ISZ[String]): (AST.Stmt.Method, Ctx) = {
    val owner = ops.ISZOps(path).dropRight(1)
    val id = path(path.size - 1)
    for (t <- m.symbolTable.getThreads().elements if t.classifier == owner; g <- m.gcl(t.path); x <- g.annex.methods.elements) {
      x match {
        case bm: ir.GclBodyMethod if bm.method.sig.id.value == id =>
          return (bm.method, GumboCNorm.threadCtx(t, g, aadlTypes, m.store, Clause.Function))
        case _ =>
      }
    }
    for (l <- m.symbolTable.annexLibInfos.elements) {
      l match {
        case g: GclAnnexLibInfo if g.name == owner =>
          for (x <- g.annex.methods.elements) {
            x match {
              case bm: ir.GclBodyMethod if bm.method.sig.id.value == id =>
                return (bm.method, GumboCNorm.functionCtx(g.gclSymbolTable.slangTypeHierarchy, aadlTypes, m.store))
              case _ =>
            }
          }
        case _ =>
      }
    }
    throw Unsupported(s"function $path")
  }

  // What one evaluation observed: the first NaN observation, by the C GUMBOX's rule (an `==`/`!=` with a
  // float-bearing operand, or a raw conversion of a float, where a given operand is a signalling NaN or
  // a computed one any NaN); and where a Z (or non-wrapped) value first left int64_t (the C GUMBOX
  // cannot hold it: Z_LIMIT).
  var firstNaN: scala.Option[Position] = scala.None
  var beyond64At: scala.Option[Position] = scala.None

  /** the outcome of a clause, and what its evaluation observed */
  def run(e: AST.Exp, env: Env, ctx: Ctx): (scala.Either[Fail, scala.Boolean], scala.Option[Position], scala.Option[Position]) = {
    firstNaN = scala.None
    beyond64At = scala.None
    val r: scala.Either[Fail, scala.Boolean] =
      try scala.Right(eval(e, env, ctx).asInstanceOf[B].value) catch { case f: Fail => scala.Left(f) }
    (r, firstNaN, beyond64At)
  }

  /** Whether e is a given value, whose float can only diverge as a signalling NaN: a port's value or
    * payload, state, In(x), the invariant's value, a float literal, or a field or element of one; a
    * local (a parameter, a binder) or a call's result is computed. */
  def isDirect(e: AST.Exp, env: Env, ctx: Ctx): scala.Boolean = e match {
    case _: AST.Exp.LitF32 | _: AST.Exp.LitF64 | _: AST.Exp.Input | _: AST.Exp.This => true
    case i: AST.Exp.Ident =>
      val id: Predef.String = i.id.value.value
      !env.locals.contains(id) && ((id == "api" && i.attr.resOpt.isEmpty) || ctx.stateVars.contains(String(id)) ||
        env.value.exists { case r: Rec => r.fields.contains(id); case _ => false } || env.ports.contains(id))
    case s: AST.Exp.Select => s.receiverOpt.exists(r => isDirect(r, env, ctx))
    case i: AST.Exp.Invoke =>
      i.attr.resOpt match {
        case Some(rm: AST.ResolvedInfo.Method) if rm.mode == AST.MethodMode.Select && rm.id.value == "IS" =>
          // an element: of the receiver (apply), of a member of the receiver, or of an identifier
          i.receiverOpt match {
            case Some(r) => isDirect(r, env, ctx)
            case _ => isDirect(i.ident, env, ctx)
          }
        case _ => false
      }
    case _ => false
  }

  def isSNaN(v: Any): scala.Boolean = v match {
    case f: F32 => f.value.isNaN && (java.lang.Float.floatToRawIntBits(f.value) & 0x00400000) == 0
    case f: F64 => f.value.isNaN && (java.lang.Double.doubleToRawLongBits(f.value) & 0x0008000000000000L) == 0
    case r: Rec => r.fields.values.exists(isSNaN)
    case a: Arr => a.elems.exists(isSNaN)
    case _ => false
  }

  def hasFloat(v: Any): scala.Boolean = v match {
    case _: F32 | _: F64 => true
    case r: Rec => r.fields.values.exists(hasFloat)
    case a: Arr => a.elems.exists(hasFloat)
    case _ => false
  }

  /** a site's observation over its operands (expressions and values), by C's rule; notes the first */
  def observe(operands: Seq[(AST.Exp, Any)], posOpt: Option[Position], env: Env, ctx: Ctx): Unit = {
    if (firstNaN.isEmpty && posOpt.nonEmpty && operands.exists(o => hasFloat(o._2)) &&
      operands.exists(o => if (isDirect(o._1, env, ctx)) isSNaN(o._2) else hasNaN(o._2))) firstNaN = scala.Some(posOpt.get)
  }

  private val i64min = scala.BigInt(Long.MinValue)
  private val i64max = scala.BigInt(Long.MaxValue)

  /** v, noting where a Z or non-wrapped value first leaves int64_t */
  def note(v: Any, posOpt: Option[Position]): Any = {
    v match {
      case z: ZLike[_] if !z.isInstanceOf[Z.BV[_]] && beyond64At.isEmpty && posOpt.nonEmpty =>
        val b = z.toBigInt
        if (b < i64min || b > i64max) beyond64At = scala.Some(posOpt.get)
      case _ =>
    }
    v
  }

  def hasNaN(v: Any): scala.Boolean = v match {
    case f: F32 => f.value.isNaN
    case f: F64 => f.value.isNaN
    case r: Rec => r.fields.values.exists(hasNaN)
    case a: Arr => a.elems.exists(hasNaN)
    case _ => false
  }

  /** the value of e in env, or Fail (a Slang failure) */
  def eval(e: AST.Exp, env: Env, ctx: Ctx): Any = {
    def ev(x: AST.Exp): Any = eval(x, env, ctx)
    // a runtime operation's exception is a Slang failure; one that can only be the oracle's own (a
    // cast, reflection, linkage, a null, a match) fails the test
    def guard[T](posOpt: Option[Position], kind: Predef.String, f: => T): T =
      try f catch {
        case x: Fail => throw x
        case x: Unsupported => throw x
        case x @ (_: ClassCastException | _: ReflectiveOperationException | _: LinkageError | _: NullPointerException |
                  _: MatchError) => throw Unsupported(s"oracle: $x")
        case x: Throwable => throw Fail(posOpt, x.toString, kind)
      }
    e match {
      case l: AST.Exp.LitB => return l.value
      case l: AST.Exp.LitZ => return note(l.value, l.posOpt)
      case l: AST.Exp.LitC => return l.value
      case l: AST.Exp.LitF32 => return l.value
      case l: AST.Exp.LitF64 => return l.value
      case l: AST.Exp.LitString => return l.value
      case s: AST.Exp.StringInterpolate if s.args.isEmpty && s.lits.size == 1 =>
        return note(guard(s.posOpt, "TYPE_RANGE", typedLit(s.prefix.value, s.lits(0).value.value)), s.posOpt)
      case i: AST.Exp.Ident => return ident(i, env, ctx)
      // a datatype invariant's value, explicit (`(this).a(...)`)
      case _: AST.Exp.This if env.value.nonEmpty => return env.value.get
      case i: AST.Exp.Input => return eval(i.exp, env.copy(readPre = T), ctx)
      case s: AST.Exp.Select => return select(s, env, ctx)
      case i: AST.Exp.Invoke => return invoke(i, env, ctx)
      case x: AST.Exp.If =>
        return if (ev(x.cond).asInstanceOf[B].value) ev(x.thenExp) else ev(x.elseExp)
      case u: AST.Exp.Unary =>
        val v = ev(u.exp)
        u.attr.resOpt match {
          case Some(bi: AST.ResolvedInfo.BuiltIn) => return note(guard(u.posOpt, "TYPE_RANGE", unary(bi.kind, v)), u.posOpt)
          case r => throw Unsupported(s"unary ${u.prettyST.render}: $r")
        }
      case x: AST.Exp.Binary =>
        import AST.ResolvedInfo.BuiltIn.Kind._
        val kind: AST.ResolvedInfo.BuiltIn.Kind.Type = x.attr.resOpt match {
          case Some(bi: AST.ResolvedInfo.BuiltIn) => bi.kind
          case r =>
            // a node the resolver built (MustSend(p, v) is `api.p.nonEmpty && api.p.get == v`, its
            // res the uif): the operator by its spelling
            x.op.value match {
              case "&&" => BinaryCondAnd
              case "||" => BinaryCondOr
              case "==" => BinaryEq
              case "!=" => BinaryNe
              case _ => throw Unsupported(s"binary ${x.prettyST.render}: $r")
            }
        }
        kind match {
          case BinaryCondAnd => return if (ev(x.left).asInstanceOf[B].value) ev(x.right) else b(false)
          case BinaryCondOr => return if (ev(x.left).asInstanceOf[B].value) b(true) else ev(x.right)
          case BinaryCondImply => return if (ev(x.left).asInstanceOf[B].value) ev(x.right) else b(true)
          case _ =>
            // eager: left, then right, then the operation
            val l = ev(x.left)
            val r = ev(x.right)
            val zero: scala.Boolean = (kind == BinaryDiv || kind == BinaryRem) && (r match {
              case z: ZLike[_] => z.toBigInt == 0
              case _ => false
            })
            if (kind == BinaryEq || kind == BinaryNe) observe(Seq((x.left, l), (x.right, r)), x.posOpt, env, ctx)
            return note(guard(x.posOpt, if (zero) "DIV_BY_ZERO" else "TYPE_RANGE", binary(kind, l, r)), x.posOpt)
        }
      case q: AST.Exp.QuantRange =>
        val lo = ev(q.lo)
        val hi = ev(q.hi)
        val name: Predef.String = q.fun.params(0).idOpt.get.value.value
        val body: AST.Exp = q.fun.exp match {
          case AST.Stmt.Expr(x, _) => x
          case x => throw Unsupported(s"quantifier body $x")
        }
        def inRange(v: Any): scala.Boolean =
          (if (q.hiExact) binary(AST.ResolvedInfo.BuiltIn.Kind.BinaryLe, v, hi) else binary(AST.ResolvedInfo.BuiltIn.Kind.BinaryLt, v, hi))
            .asInstanceOf[B].value
        var v = lo
        var go = binary(AST.ResolvedInfo.BuiltIn.Kind.BinaryLe, lo, hi).asInstanceOf[B].value && inRange(lo)
        while (go) {
          val r = eval(body, env.copy(locals = env.locals + (name -> v)), ctx).asInstanceOf[B].value
          if (r != q.isForall.value) return b(r)
          if (v == hi) go = F
          else {
            v = zinc[Z](v)
            go = inRange(v)
          }
        }
        return b(q.isForall.value)
      case x => throw Unsupported(s"${x.getClass.getSimpleName}: ${x.prettyST.render}")
    }
  }

  def ident(i: AST.Exp.Ident, env: Env, ctx: Ctx): Any = {
    val id: Predef.String = i.id.value.value
    env.locals.get(id) match {
      case scala.Some(v) => return v
      case _ =>
    }
    if (id == "api" && i.attr.resOpt.isEmpty) return Api
    env.value match {
      case scala.Some(r: Rec) if r.fields.contains(id) => return r.fields(id)
      case _ =>
    }
    if (ctx.stateVars.contains(String(id))) {
      val pre: scala.Boolean = env.readPre || env.clause == Clause.Assume
      val st = if (pre) env.pre else env.post
      return st.getOrElse(id, throw Unsupported(s"state $id has no value"))
    }
    // an integration clause names its port: a data port's value, an event port's payload
    env.ports.get(id) match {
      case scala.Some(p) =>
        if (!p.isEvent) return p.value.get
        return p.value.getOrElse(throw Fail(i.posOpt, s"the payload of $id is absent", "ABSENT_EVENT"))
      case _ =>
    }
    id match {
      case "T" => return b(true)
      case "F" => return b(false)
      case _ => throw Unsupported(s"identifier $id")
    }
  }

  def select(s: AST.Exp.Select, env: Env, ctx: Ctx): Any = {
    s.attr.resOpt match {
      case Some(el: AST.ResolvedInfo.EnumElement) =>
        return EnumV(el.owner.elements.map(_.value).mkString("::"), el.ordinal.toInt)
      case _ =>
    }
    val id: Predef.String = s.id.value.value
    val recv: Any = eval(s.receiverOpt.get, env, ctx)
    recv match {
      case Api =>
        val p = env.ports.getOrElse(id, throw Unsupported(s"port $id"))
        return if (p.isEvent) p.value else p.value.get
      case o: scala.Option[_] => id match {
        case "nonEmpty" => return b(o.nonEmpty)
        case "isEmpty" => return b(o.isEmpty)
        case "get" => return o.getOrElse(throw Fail(s.posOpt, s"get of an absent event", "ABSENT_EVENT"))
        case _ => throw Unsupported(s"Option.$id")
      }
      case r: Rec => return r.fields.getOrElse(id, throw Unsupported(s"field $id of ${r.name}"))
      case a: Arr if id == "size" => return Z(a.elems.size)
      case x: org.sireum.String if id == "size" => return x.size
      case x: ZLike[_] if id == "toZ" => return Z(x.toBigInt)
      case x => throw Unsupported(s"select $id of ${x.getClass.getName}")
    }
  }

  def invoke(i: AST.Exp.Invoke, env: Env, ctx: Ctx): Any = {
    val id: Predef.String = i.ident.id.value.value
    def args: Seq[Any] = i.args.elements.map(a => eval(a, env, ctx))
    // an index helper: the index type's bounds (the array's dimension)
    if (ctx.indexHelpers.contains(String(id))) {
      val owner: Predef.String = i.attr.resOpt match {
        case Some(rm: AST.ResolvedInfo.Method) => rm.owner.elements.map(_.value).mkString("::")
        case r => throw Unsupported(s"index helper $id: $r")
      }
      val dim: Z = aadlTypes.typeMap.get(String(owner)) match {
        case Some(a: ArrayType) => a.dimensions(0)
        case x => throw Unsupported(s"index helper $id of $owner: $x")
      }
      val z = args.head.asInstanceOf[Z]
      if (z < Z(0) || z >= dim) throw Fail(i.posOpt, s"index $z of $owner", "INDEX_RANGE")
      return z
    }
    i.attr.resOpt match {
      case Some(rm: AST.ResolvedInfo.Method) if rm.mode == AST.MethodMode.Select && rm.id.value == "IS" =>
        // IS indexing: of the receiver (apply), of a member of the receiver, or of an identifier
        val target: Any =
          if (id == "apply") eval(i.receiverOpt.get, env, ctx)
          else i.receiverOpt match {
            case Some(r) =>
              eval(r, env, ctx) match {
                case Api =>
                  val p = env.ports.getOrElse(id, throw Unsupported(s"port $id"))
                  if (p.isEvent) p.value else p.value.get
                case o: scala.Option[_] if id == "get" => o.getOrElse(throw Fail(i.posOpt, "get of an absent event", "ABSENT_EVENT"))
                case rec: Rec => rec.fields.getOrElse(id, throw Unsupported(s"field $id"))
                case x => throw Unsupported(s"indexing $id of ${x.getClass.getName}")
              }
            case _ => ident(i.ident, env, ctx)
          }
        val idx = args.head.asInstanceOf[Z]
        target match {
          case a: Arr => return a.elems(idx.toInt)
          case x => throw Unsupported(s"indexing ${x.getClass.getName}")
        }
      case Some(rm: AST.ResolvedInfo.Method) if rm.owner.size == 4 && rm.owner(2).value == "conversions" =>
        val a = args.head
        // a raw conversion observes its float's bits
        if (id.startsWith("toRaw")) observe(Seq((i.args(0), a)), i.posOpt, env, ctx)
        return note(conversion(rm.owner(3).value, id, a, i.posOpt), i.posOpt)
      case Some(rm: AST.ResolvedInfo.Method) if rm.mode == AST.MethodMode.Method =>
        // a GUMBO function: its body, with its parameters bound
        val path = rm.owner :+ rm.id
        val (meth, fctx) = function(path)
        val body: AST.Exp = meth.bodyOpt.get.stmts(0) match {
          case AST.Stmt.Return(Some(x), _) => x
          case x => throw Unsupported(s"function body $x")
        }
        val as = args
        val locals: SMap[Predef.String, Any] = meth.sig.params.elements.map(_.id.value.value).zip(as).toMap
        return eval(body, Env(SMap.empty, SMap.empty, SMap.empty, locals, scala.None, Clause.Function, F), fctx)
      case r => throw Unsupported(s"invoke ${i.prettyST.render}: $r")
    }
  }
}
