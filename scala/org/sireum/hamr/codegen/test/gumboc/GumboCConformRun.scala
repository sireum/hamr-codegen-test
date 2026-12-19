package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 3b (~/devel/archive/ros2-unit-testing/m1/step3/PLAN.md): the C GUMBOX's predicates
// and arsit's Slang GumboX run on the same vectors, predicate by predicate. A vector is a thread's whole
// input: its ports (event presence at random), its state before and after. On the C side the vector fills
// the pre- and post-state containers and every public predicate is called with arguments read from them;
// on the JVM side the same values, as arsit's generated classes, are passed by reflection to arsit's
// predicate of the same name. Compared: the verdict, the failure and its kind, and the clause C
// attributes a result to against the one arsit's constituents give, leaf by leaf.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCGen.{Kind, Param, Pred}
import org.sireum.hamr.codegen.common.gumboc.{GumboCGen => Gen, GumboCNorm, GumboCTypes}
import org.sireum.hamr.codegen.common.symbols.{AadlDataPort, AadlEventDataPort, AadlEventPort, AadlThread}
import org.sireum.hamr.codegen.common.types.{AadlType, ArrayType, BaseType, EnumType, RecordType}
import org.sireum.hamr.ir.Direction

import scala.collection.immutable.{Map => SMap}

object GumboCConformRun {
  import GumboCOracle._
  import GumboCTestSupport._

  /** A thread input: each port's presence and value (none for a pure event), the state before and after,
    * each as the oracle's runtime value; and the C statements filling the containers `pre` and `post`. */
  case class Vec(ports: SMap[Predef.String, (scala.Boolean, scala.Option[Any])], pre: SMap[Predef.String, Any],
                 post: SMap[Predef.String, Any], stmts: Seq[Predef.String])

  /** A result: success with a verdict, or a failure with its kind (C's HAMR_GX_ERR_* name; on the JVM
    * the exception's mapped kind, or its class if unmapped). */
  sealed trait Res
  case class Ok(holds: scala.Boolean) extends Res
  case class Err(kind: Predef.String, detail: Predef.String) extends Res

  /** A C result: the result, the clause (owner|kind|id) it names, the first NaN observation. */
  case class CRes(res: Res, clause: Predef.String, nanSite: Int, site: Predef.String)

  def vectors(gen: GumboCGen, t: AadlThread, states: Seq[(Predef.String, AadlType)], n: Int): Seq[Vec] =
    for (_ <- 0 until n) yield {
      var ports = SMap[Predef.String, (scala.Boolean, scala.Option[Any])]()
      var stmts = Seq[Predef.String]()
      for (p <- t.getPorts().elements) {
        val c = if (p.direction == Direction.In) "pre" else "post"
        val f = s"$c.api_${GumboCTypes.fieldName(p.identifier).value}"
        p match {
          case d: AadlDataPort =>
            val (v, s) = gen.value(d.aadlType, f)
            ports = ports + (p.identifier.value -> (true, scala.Some(v)))
            stmts = stmts ++ s ++ s.map(x => x.replaceFirst(s"^$c\\.", s"${c}s."))
          case d: AadlEventDataPort =>
            val present = gen.rnd.nextBoolean()
            val (v, s) = gen.value(d.aadlType, f)
            ports = ports + (p.identifier.value -> (present, scala.Some(v)))
            // an absent event's payload is garbage in the container: nothing may read it. Its value is
            // kept in the shadow containers (`pres`, `posts`) for the integration constraints, which take
            // a payload alone and are called with it whether or not the event arrived
            val shadow = s.map(x => x.replaceFirst(s"^$c\\.", s"${c}s."))
            stmts = stmts ++ shadow ++ (if (present) s else Seq(s"memset(&$f, 0xA5, sizeof $f);")) :+ s"${f}_present = $present;"
          case _: AadlEventPort =>
            val present = gen.rnd.nextBoolean()
            ports = ports + (p.identifier.value -> (present, scala.None))
            stmts = stmts :+ s"${f}_present = $present;"
          case _ =>
        }
      }
      var pre = SMap[Predef.String, Any]()
      var post = SMap[Predef.String, Any]()
      for ((n, ty) <- states) {
        val f = GumboCTypes.fieldName(String(n)).value
        val (v0, s0) = gen.value(ty, s"pre.In_$f")
        // the post-state equals the pre-state a third of the time
        val (v1, s1) = if (gen.rnd.nextInt(3) == 0) (v0, s0.map(_.replace(s"pre.In_$f", s"post.post_$f"))) else gen.value(ty, s"post.post_$f")
        pre = pre + (n -> v0)
        post = post + (n -> v1)
        stmts = stmts ++ s0 ++ s1
      }
      Vec(ports, pre, post, stmts)
    }

  // --- values as C, and mutations (the clause-directed search of PLAN.md "3b coverage") ----------

  /** C statements assigning the oracle's value v of type t to lv */
  def render(gen: GumboCGen, t: AadlType, v: Any, lv: Predef.String): Seq[Predef.String] = t match {
    case _: BaseType if t.name.value == "Base_Types::Boolean" => Seq(s"$lv = ${if (v.asInstanceOf[B].value) "true" else "false"};")
    case _: BaseType if gen.intTypes.contains(t.name.value) => Seq(s"$lv = ${gen.cInt(gen.intTypes(t.name.value), intOf(v))};")
    case _: BaseType if t.name.value == "Base_Types::Float_32" =>
      Seq(f"$lv = hamr_f32_of_bits(UINT32_C(0x${java.lang.Float.floatToRawIntBits(v.asInstanceOf[F32].value)}%08x));")
    case _: BaseType if t.name.value == "Base_Types::Float_64" =>
      Seq(f"$lv = hamr_f64_of_bits(UINT64_C(0x${java.lang.Double.doubleToRawLongBits(v.asInstanceOf[F64].value)}%016x));")
    case _: BaseType if t.name.value == "Base_Types::Character" => Seq(s"$lv = UINT32_C(${v.asInstanceOf[C].value.toLong & 0xFFFFFFFFL});")
    case _: BaseType if t.name.value == "Base_Types::String" =>
      val bytes = v.asInstanceOf[String].value.getBytes("UTF-8")
      Seq(s"$lv.len = ${bytes.length}u;") ++ bytes.indices.map(i => s"$lv.bytes[$i] = ${bytes(i) & 0xFF};")
    case e: EnumType => Seq(s"$lv = (${GumboCTypes.cName(e).value}) ${v.asInstanceOf[EnumV].ordinal};")
    case r: RecordType => r.fields.entries.elements.flatMap(f =>
      render(gen, f._2, v.asInstanceOf[Rec].fields(f._1.value), s"$lv.${GumboCTypes.fieldName(f._1).value}"))
    case a: ArrayType => v.asInstanceOf[Arr].elems.zipWithIndex.flatMap { case (e, i) => render(gen, a.baseType, e, s"$lv.elems[$i]") }
    case x => sys.error(s"no rendering for ${x.name}")
  }

  /** an integer value's number */
  def intOf(v: Any): scala.BigInt = v.asInstanceOf[ZLike[_]].toZ.toBigInt

  /** an integer value of the integer type t (by its oracle name) from a number, clamped to the type or
    * wrapped (as its arithmetic does: `cnt == In(cnt) + 1` at the maximum) */
  def mkInt(gen: GumboCGen, t: AadlType, n: scala.BigInt, wrap: scala.Boolean): Any = {
    val it = gen.intTypes(t.name.value)
    val size = it.hi - it.lo + 1
    val c = if (wrap) ((n - it.lo) mod size) + it.lo else n.max(it.lo).min(it.hi)
    box(it.name, companion(it.name).getClass.getMethod("fromZ", classOf[Z]).invoke(companion(it.name), Z(c)))
  }

  /** a vector's C statements, from its values: the containers `pre`/`post` and the shadows
    * `pres`/`posts` (every port's value, for the integration constraints); an absent event's payload
    * is garbage in the container */
  def withStmts(gen: GumboCGen, t: AadlThread, states: Seq[(Predef.String, AadlType)], v: Vec): Vec = {
    var stmts = Seq[Predef.String]()
    for (p <- t.getPorts().elements) {
      val c = if (p.direction == Direction.In) "pre" else "post"
      val fn = GumboCTypes.fieldName(p.identifier).value
      val f = s"$c.api_$fn"
      val (present, pv) = v.ports(p.identifier.value)
      p match {
        case d: AadlDataPort => stmts = stmts ++ render(gen, d.aadlType, pv.get, f) ++ render(gen, d.aadlType, pv.get, s"${c}s.api_$fn")
        case d: AadlEventDataPort =>
          stmts = stmts ++ render(gen, d.aadlType, pv.get, s"${c}s.api_$fn") ++
            (if (present) render(gen, d.aadlType, pv.get, f) else Seq(s"memset(&$f, 0xA5, sizeof $f);")) :+ s"${f}_present = $present;"
        case _: AadlEventPort => stmts = stmts :+ s"${f}_present = $present;"
        case _ =>
      }
    }
    for ((n, ty) <- states) {
      val f = GumboCTypes.fieldName(String(n)).value
      stmts = stmts ++ render(gen, ty, v.pre(n), s"pre.In_$f") ++ render(gen, ty, v.post(n), s"post.post_$f")
    }
    v.copy(stmts = stmts)
  }

  /** A mutation of one component of a vector (a port's presence or value, a state before or after):
    * a fresh value, presence toggled, a copy of another component of the same type, or for an integer
    * another integer component's value plus -2..2; in a record or array, of a random field or element. */
  def mutate(gen: GumboCGen, t: AadlThread, states: Seq[(Predef.String, AadlType)], v: Vec,
             focus: scala.collection.immutable.Set[Predef.String]): Vec = {
    val rnd = gen.rnd
    // the components: (id, type, value, setter); ids port:<p>, pre:<x>, post:<x>
    var comps = Seq[(Predef.String, AadlType, Any, Any => Vec)]()
    for (p <- t.getPorts().elements) {
      val id = p.identifier.value
      val (present, pv) = v.ports(id)
      val ty: scala.Option[AadlType] = p match {
        case d: AadlDataPort => scala.Some(d.aadlType)
        case d: AadlEventDataPort => scala.Some(d.aadlType)
        case _ => scala.None
      }
      for (tt <- ty) comps :+= ((s"port:$id", tt, pv.get, (x: Any) => v.copy(ports = v.ports + (id -> (present, scala.Some(x))))))
    }
    for ((n, ty) <- states) {
      comps :+= ((s"pre:$n", ty, v.pre(n), (x: Any) => v.copy(pre = v.pre + (n -> x))))
      comps :+= ((s"post:$n", ty, v.post(n), (x: Any) => v.copy(post = v.post + (n -> x))))
    }
    val ints: Seq[Any] = comps.filter(c => gen.intTypes.contains(c._2.name.value)).map(_._3)
    // the integers the first blocking clause reads: an integer is derived from one of them first
    // (`cnt == In(cnt) + 1`)
    val focusedInts: Seq[Any] = comps.filter(c => focus.contains(c._1) && gen.intTypes.contains(c._2.name.value)).map(_._3)
    def same(ty: AadlType): Seq[Any] = comps.filter(_._2.name.value == ty.name.value).map(_._3)
    def change(ty: AadlType, x: Any): Any = ty match {
      case r: RecordType if r.fields.size > 0 && rnd.nextInt(4) != 0 =>
        val rv = x.asInstanceOf[Rec]
        val (fname, ftype) = r.fields.entries(rnd.nextInt(r.fields.size.toInt))
        Rec(rv.name, rv.fields + (fname.value -> change(ftype, rv.fields(fname.value))))
      case a: ArrayType if rnd.nextInt(4) != 0 =>
        val av = x.asInstanceOf[Arr]
        val i = rnd.nextInt(av.elems.size)
        Arr(av.elems.updated(i, change(a.baseType, av.elems(i))))
      case _ =>
        rnd.nextInt(4) match {
          case 0 if gen.intTypes.contains(ty.name.value) && ints.nonEmpty =>
            val from = if (focusedInts.nonEmpty && rnd.nextInt(3) != 0) focusedInts else ints
            mkInt(gen, ty, intOf(from(rnd.nextInt(from.size))) + (rnd.nextInt(5) - 2), rnd.nextBoolean())
          // a bound of the type (a wrap needs In(cnt) at the maximum)
          case 3 if gen.intTypes.contains(ty.name.value) =>
            val it = gen.intTypes(ty.name.value)
            mkInt(gen, ty, if (rnd.nextBoolean()) it.hi else it.lo, false)
          case 1 if same(ty).size > 1 => same(ty)(rnd.nextInt(same(ty).size))
          case _ => gen.value(ty, "x")._1
        }
    }
    // two times in three, a component the first blocking clause reads (`focus`)
    val focused = comps.filter(c => focus.contains(c._1))
    val pickFrom = if (focused.nonEmpty && rnd.nextInt(3) != 0) focused else comps
    val events = t.getPorts().elements.filter(p => !p.isInstanceOf[AadlDataPort]).map(_.identifier.value)
    val focusedEvents = events.filter(e => focus.contains(s"port:$e"))
    val evs = if (focusedEvents.nonEmpty && rnd.nextInt(3) != 0) focusedEvents else events
    val nv: Vec =
      if (evs.nonEmpty && (pickFrom.isEmpty || rnd.nextInt(5) == 0)) {
        val id = evs(rnd.nextInt(evs.size))
        val (present, pv) = v.ports(id)
        v.copy(ports = v.ports + (id -> (!present, pv)))
      } else if (pickFrom.nonEmpty) {
        val (_, ty, x, set) = pickFrom(rnd.nextInt(pickFrom.size))
        set(change(ty, x))
      } else v
    withStmts(gen, t, states, nv)
  }

  /** the expression oracle's environment for a thread's clause on a vector */
  def oracleEnv(t: AadlThread, vec: Vec, clause: GumboCNorm.Clause.Type): GumboCOracle.Env = {
    val ports = SMap(t.getPorts().elements.map { p =>
      val (present, v) = vec.ports(p.identifier.value)
      p.identifier.value -> (p match {
        case _: AadlDataPort => PortV(false, v)
        case _: AadlEventDataPort => PortV(true, if (present) v else scala.None)
        case _ => PortV(true, if (present) scala.Some(()) else scala.None)
      })
    }: _*)
    GumboCOracle.Env(ports, vec.pre, vec.post, SMap.empty, scala.None, clause, false)
  }

  /** the port a parameter reads (its arsit name is api_<port>, or the port itself for an integration
    * constraint and a guard) */
  def portOf(q: Param): Predef.String = q.arsitName.value.stripPrefix("api_")

  /** a parameter's C arguments, read from the containers */
  def cArgs(q: Param, t: AadlThread): Seq[Predef.String] = {
    val c = q.cName.value
    q.kind match {
      case Kind.StateVarPre => Seq(if (org.sireum.hamr.codegen.common.gumboc.GumboCEmit.byPtr(q.ty)) s"&pre.$c" else s"pre.$c")
      case Kind.StateVar => Seq(if (org.sireum.hamr.codegen.common.gumboc.GumboCEmit.byPtr(q.ty)) s"&post.$c" else s"post.$c")
      case Kind.Integration =>
        // the payload alone, from the shadow containers (the value even if the event is absent)
        val port = t.getPorts().elements.find(_.identifier.value == portOf(q)).get
        val ctr = if (port.direction == Direction.In) "pres" else "posts"
        Seq(if (org.sireum.hamr.codegen.common.gumboc.GumboCEmit.byPtr(q.ty)) s"&$ctr.$c" else s"$ctr.$c")
      case _ =>
        val port = t.getPorts().elements.find(_.identifier.value == portOf(q)).get
        val ctr = if (port.direction == Direction.In) "pre" else "post"
        val isData = port.isInstanceOf[AadlDataPort]
        // a data port's guard takes a presence the container does not have: it is present
        val presence: Seq[Predef.String] = if (q.presence) Seq(if (isData) "true" else s"$ctr.${c}_present") else Seq()
        // (an absent event's scalar payload is garbage, which the caller must not read: 0 is passed, as
        // the generated container wrappers do)
        val value: Seq[Predef.String] =
          if (q.valueType.isEmpty) Seq()
          else if (org.sireum.hamr.codegen.common.gumboc.GumboCEmit.byPtr(q.ty)) Seq(s"&$ctr.$c")
          else if (q.presence && !isData) Seq(s"($ctr.${c}_present ? $ctr.$c : 0)")
          else Seq(s"$ctr.$c")
        presence ++ value
    }
  }

  /** The model's datatype invariants' harness: for each type, values (C statements for `iv`) and each
    * value's presence, then `hamr_gx_D_Inv_<T>`, `hamr_gx_D_Inv_Guard_<T>` and each of the type's own
    * public clause functions (`clauses`) called; a line per call as `cHarness`'s,
    * `R <value> <the call's number> ...`, the calls numbered type after type. */
  def invHarness(types: Seq[AadlType], clauses: Seq[Seq[Predef.String]], values: Seq[Seq[(Seq[Predef.String], scala.Boolean)]]): Predef.String = {
    val offsets = types.indices.scanLeft(0)((o, ti) => o + 2 + clauses(ti).size)
    val blocks = for ((t, ti) <- types.zipWithIndex) yield {
      val ct = GumboCTypes.cName(t).value
      val m = GumboCTypes.mangle(t.classifier).value
      val ptr = org.sireum.hamr.codegen.common.gumboc.GumboCEmit.byPtr(org.sireum.hamr.codegen.common.gumboc.GumboCNorm.aadlCTy(t))
      val arg = if (ptr) "&iv" else "iv"
      values(ti).zipWithIndex.map { case ((stmts, present), vi) =>
        s"""  {
           |    $ct iv;
           |    memset(&iv, 0, sizeof iv);
           |    ${stmts.mkString("\n    ")}
           |    report($vi, ${offsets(ti)}, hamr_gx_D_Inv_$m($arg));
           |    report($vi, ${offsets(ti) + 1}, hamr_gx_D_Inv_Guard_$m($present, $arg));
           |    ${clauses(ti).zipWithIndex.map { case (f, ci) => s"report($vi, ${offsets(ti) + 2 + ci}, $f($arg));" }.mkString("\n    ")}
           |  }""".stripMargin
      }.mkString("\n")
    }
    s"""#include <stdio.h>
       |#include <string.h>
       |#include "hamr_gumbox_invariants.h"
       |
       |static void report(int v, int p, hamr_gx_result r) {
       |  const hamr_gx_site *s = hamr_gx_error_site(r.clause, r.site);
       |  printf("R %d %d %u %d %d %u:%u %s|%s|%s\\n", v, p, (unsigned) r.error, r.holds ? 1 : 0, (int) r.nan_site,
       |    s != NULL ? (unsigned) s->line : 0u, s != NULL ? (unsigned) s->column : 0u,
       |    r.clause != NULL ? r.clause->owner : "-", r.clause != NULL ? r.clause->kind : "-", r.clause != NULL ? r.clause->id : "-");
       |}
       |
       |int main(void) {
       |${blocks.mkString("\n")}
       |  return 0;
       |}
       |""".stripMargin
  }

  /** The C harness: for each vector, the containers filled, then every predicate called; a line
    * `R <vector> <pred> <error> <holds> <nan site> <error site line:column> <owner|kind|id or -|-|->`
    * per call. */
  def cHarness(tf: Gen.ThreadFiles, t: AadlThread, vecs: Seq[Vec], extra: Seq[Predef.String]): Predef.String = {
    val prefix = tf.prefix.value
    // every predicate, then `extra` (the container wrappers), numbered after them
    val calls = (tf.preds.elements.map(p => s"${p.name.value}(${p.params.elements.flatMap(q => cArgs(q, t)).mkString(", ")})") ++ extra)
      .zipWithIndex.map { case (c, i) => s"  report(v, $i, $c);" }.mkString("\n")
    val vs = vecs.zipWithIndex.map { case (v, i) =>
      s"""static void vec$i(${prefix}_PreState_Container_PS *pp, ${prefix}_PostState_Container_PS *qq,
         |                  ${prefix}_PreState_Container_PS *pps, ${prefix}_PostState_Container_PS *qqs) {
         |#define pre (*pp)
         |#define post (*qq)
         |#define pres (*pps)
         |#define posts (*qqs)
         |  (void) pp;
         |  (void) qq;
         |  (void) pps;
         |  (void) qqs;
         |  ${v.stmts.mkString("\n  ")}
         |#undef pre
         |#undef post
         |#undef pres
         |#undef posts
         |}""".stripMargin
    }.mkString("\n\n")
    s"""#include <stdio.h>
       |#include <string.h>
       |#include "${prefix}_gumbox.h"
       |
       |static void report(int v, int p, hamr_gx_result r) {
       |  const hamr_gx_site *s = hamr_gx_error_site(r.clause, r.site);
       |  printf("R %d %d %u %d %d %u:%u %s|%s|%s\\n", v, p, (unsigned) r.error, r.holds ? 1 : 0, (int) r.nan_site,
       |    s != NULL ? (unsigned) s->line : 0u, s != NULL ? (unsigned) s->column : 0u,
       |    r.clause != NULL ? r.clause->owner : "-", r.clause != NULL ? r.clause->kind : "-", r.clause != NULL ? r.clause->id : "-");
       |}
       |
       |$vs
       |
       |typedef void (*fill_t)(${prefix}_PreState_Container_PS *, ${prefix}_PostState_Container_PS *,
       |  ${prefix}_PreState_Container_PS *, ${prefix}_PostState_Container_PS *);
       |/* volatile: no build (C++17 -O2 included) can see which vector a call gets, so none folds a
       | * predicate's evaluation on a known input */
       |static const volatile fill_t fills[] = { ${vecs.indices.map(i => s"vec$i").mkString(", ")} };
       |
       |int main(void) {
       |  for (int v = 0; v < ${vecs.size}; v++) {
       |    ${prefix}_PreState_Container_PS pre, pres;
       |    ${prefix}_PostState_Container_PS post, posts;
       |    memset(&pre, 0, sizeof pre);
       |    memset(&post, 0, sizeof post);
       |    memset(&pres, 0, sizeof pres);
       |    memset(&posts, 0, sizeof posts);
       |    fills[v](&pre, &post, &pres, &posts);
       |$calls
       |  }
       |  return 0;
       |}
       |""".stripMargin
  }

  val cErrors: SMap[Int, Predef.String] = SMap(1 -> "DIV_BY_ZERO", 2 -> "Z_LIMIT", 3 -> "TYPE_RANGE", 4 -> "CONVERSION_RANGE",
    5 -> "INDEX_RANGE", 6 -> "ABSENT_EVENT", 7 -> "INVALID_INPUT")

  /** the C harness's output: (vector, predicate) -> result */
  def parseC(out: Predef.String): SMap[(Int, Int), CRes] =
    SMap(out.linesIterator.filter(_.startsWith("R ")).map { l =>
      // the clause last: its kind has spaces
      val f = l.split(" ", 8)
      val err = f(3).toInt
      ((f(1).toInt, f(2).toInt), CRes(if (err == 0) Ok(f(4) == "1") else Err(cErrors(err), ""), f(7), f(5).toInt, f(6)))
    }.toSeq: _*)

  // --- the JVM side --------------------------------------------------------------------------------

  /** arsit's values and calls in a loaded project */
  class Jvm(arsit: GumboXArsit.Project, types: org.sireum.hamr.codegen.common.types.AadlTypes) {
    val loader: ClassLoader = arsit.loader

    def cls(qualified: Seq[Predef.String]): Class[_] = loader.loadClass((arsit.basePackage +: qualified).mkString("."))

    def module(qualified: Seq[Predef.String]): AnyRef = {
      val c = loader.loadClass((arsit.basePackage +: qualified).mkString(".") + "$")
      c.getField("MODULE$").get(null)
    }

    /** a value for a parameter of class pt: Slang's value classes erase to what they wrap (S8 to byte,
      * B to boolean, String to java.lang.String) */
    def arg(v: Any, pt: Class[_]): AnyRef =
      if (v != null && !pt.isInstance(v) && (pt.isPrimitive || v.getClass.getMethods.exists(_.getName == "value")))
        v.getClass.getMethod("value").invoke(v)
      else v.asInstanceOf[AnyRef]

    def construct(c: Class[_], args: Seq[Any]): AnyRef = {
      val ctor = c.getConstructors.find(_.getParameterCount == args.size).getOrElse(sys.error(s"no constructor of ${c.getName} with ${args.size} arguments"))
      ctor.newInstance(args.zip(ctor.getParameterTypes).map { case (a, pt) => arg(a, pt) }: _*).asInstanceOf[AnyRef]
    }

    /** arsit's qualified name of a model type (below the base package): its name provider's,
      * sanitized as arsit's (`TempWstatus.impl` -> `TempWstatus_impl`) */
    def typeName(t: AadlType): Seq[Predef.String] = t.nameProvider.qualifiedTypeNameI.elements.map(_.value)

    /** the oracle's runtime value of type t as arsit's generated value */
    def value(t: AadlType, v: Any): Any = t match {
      case e: EnumType =>
        val o = v.asInstanceOf[EnumV].ordinal
        val mod = module(typeName(e))
        mod.getClass.getMethod("elements").invoke(mod).asInstanceOf[IS[Z, Any]](Z(o))
      case r: RecordType =>
        val rv = v.asInstanceOf[Rec]
        construct(cls(typeName(r)), r.fields.entries.elements.map(f => value(f._2, rv.fields(f._1.value))))
      case a: ArrayType =>
        // an IS indexed by the array's own generated index type <Array>.I, as arsit declares it
        val av = v.asInstanceOf[Arr]
        val ic = loader.loadClass((arsit.basePackage +: typeName(a)).mkString(".") + "$I$").getField("MODULE$").get(null)
        val is = IS[Z, Any](av.elems.map(x => value(a.baseType, x)): _*)(ic.asInstanceOf[$ZCompanion[Z]])
        construct(cls(typeName(a)), Seq(is))
      case _: BaseType => v
    }

    /** arsit's container `name` (its constructor takes its fields in `params`' order) from a vector:
      * `api_<p>` a port's value (an Option for an event port), `In_<x>` a state before, `<x>` after */
    def container(name: Predef.String, pkg: Predef.String, params: Seq[Predef.String], vec: Vec, t: AadlThread,
                  states: Seq[(Predef.String, AadlType)]): AnyRef = {
      val args: Seq[Any] = params.map { n =>
        if (n.startsWith("api_")) {
          val port = t.getPorts().elements.find(_.identifier.value == n.stripPrefix("api_")).get
          val (present, pv) = vec.ports(port.identifier.value)
          port match {
            case d: AadlDataPort => value(d.aadlType, pv.get)
            case d: AadlEventDataPort => if (present) org.sireum.Some(value(d.aadlType, pv.get)) else org.sireum.None()
            case _ => if (present) org.sireum.Some(emptyEvent) else org.sireum.None()
          }
        } else if (n.startsWith("In_")) {
          val x = n.stripPrefix("In_")
          value(states.find(_._1 == x).get._2, vec.pre(x))
        } else value(states.find(_._1 == n).get._2, vec.post(n))
      }
      construct(cls(Seq(pkg, name)), args)
    }

    def emptyEvent: AnyRef = loader.loadClass("art.Empty").getConstructors.find(_.getParameterCount == 0).get.newInstance().asInstanceOf[AnyRef]

    /** a parameter's arsit argument from a vector */
    def argument(q: Param, vec: Vec): Any = q.kind match {
      case Kind.StateVarPre => value(q.valueType.get, vec.pre(q.arsitName.value.stripPrefix("In_")))
      case Kind.StateVar => value(q.valueType.get, vec.post(q.arsitName.value))
      case _ =>
        val (present, pv) = vec.ports(portOf(q))
        if (!q.presence) value(q.valueType.get, pv.get)
        else if (q.valueType.isEmpty) (if (present) org.sireum.Some(emptyEvent) else org.sireum.None())
        else if (present) org.sireum.Some(value(q.valueType.get, pv.get)) else org.sireum.None()
    }

    /** calls `name` of the object (module) m; an exception from inside is a failure, mapped to a kind */
    def call(m: AnyRef, name: Predef.String, args: Seq[Any]): Res = {
      val meth = m.getClass.getMethods.find(x => x.getName == name && x.getParameterCount == args.size)
        .getOrElse(sys.error(s"no method $name/${args.size} in ${m.getClass.getName}"))
      val as = args.zip(meth.getParameterTypes).map { case (a, pt) => arg(a, pt) }
      for ((a, pt) <- as.zip(meth.getParameterTypes) if a != null && !pt.isPrimitive && !pt.isInstance(a))
        sys.error(s"$name: a ${a.getClass.getName} for a parameter of ${pt.getName} (${pt.getClassLoader} vs ${a.getClass.getClassLoader})")
      try {
        // B erases to boolean
        val r: Any = meth.invoke(m, as: _*)
        r match {
          case b: java.lang.Boolean => Ok(b.booleanValue)
          case x => sys.error(s"$name returned $x")
        }
      } catch {
        case e: java.lang.reflect.InvocationTargetException => Err(kind(e.getCause), e.getCause.toString)
      }
    }

    /** the C error kind a JVM exception stands for (its class name if none) */
    def kind(e: Throwable): Predef.String = {
      val frames = e.getStackTrace.map(f => f.getClassName)
      if (e.isInstanceOf[ArithmeticException]) "DIV_BY_ZERO"
      else if (frames.exists(_.startsWith("org.sireum.conversions."))) "CONVERSION_RANGE"
      else if (java.lang.String.valueOf(e.getMessage).contains("Invalid 'None' operation 'get'")) "ABSENT_EVENT"
      // the generated index type's range check: "<i> is greater than I.Max (<n>)", "... less than I.Min ..."
      else if (java.lang.String.valueOf(e.getMessage).matches(".* is (greater than I\\.Max|less than I\\.Min) .*")) "INDEX_RANGE"
      else if (frames.exists(f => f.startsWith("org.sireum.") && (f.matches("org\\.sireum\\.[ZNU][0-9]+.*")))) "TYPE_RANGE"
      else s"${e.getClass.getName}"
    }
  }
}
