package org.sireum.hamr.codegen.test.gumbo

import org.sireum._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.test.TestSuite

/** Conformance of the HAMR GUMBOX C runtime (jvm/src/main/resources/gumbox-c/hamr_gumbox_rt.h)
  * with Slang's runtime: every operation is evaluated on boundary values with the Slang types on
  * the JVM, and a generated C program checks that the C helper gives the same result (or fails
  * where Slang throws).  The program is compiled twice, with UBSan (so the helpers themselves have
  * no undefined behaviour) and optimized, and both runs must report no failure.
  * (CppPythonTestingAndMonitoring-design.md, section 1, milestone 1.) */
class GumboxCSemanticsTest extends TestSuite {

  val header: Os.Path =
    TestUtil.getRootDirectory(getClass).up / "main" / "resources" / "gumbox-c" / "hamr_gumbox_rt.h"

  // ---------------------------------------------------------------------------------------------
  // checks: each becomes one C statement
  // ---------------------------------------------------------------------------------------------

  val body = new java.lang.StringBuilder
  var nChecks: Int = 0
  var nFunctions: Int = 0
  val chunk = new java.lang.StringBuilder

  /** the checks go into many small functions, so an optimizing compile stays tractable */
  def emit(stmt: Predef.String): Unit = {
    chunk.append(stmt)
    if (nChecks % 200 == 0) flush()
  }

  def flush(): Unit = if (chunk.length > 0) {
    body.append(s"static void t$nFunctions(void) {\n${chunk.toString}}\n\n")
    nFunctions += 1
    chunk.setLength(0)
  }

  def esc(s: Predef.String): Predef.String = s.replace("\\", "\\\\").replace("\"", "\\\"")

  /** expected: Right(C literal of the value) or Left(()) when Slang throws */
  def check(desc: Predef.String, call: Predef.String, cResultType: Predef.String, checked: scala.Boolean,
            expected: scala.Either[Unit, Predef.String], unsigned: scala.Boolean): Unit = {
    nChecks += 1
    val ck = if (unsigned) "CKU" else "CKI"
    val d = "\"" + esc(desc) + "\""
    if (!checked) {
      expected match {
        case scala.Right(v) => emit(s"  $ck($d, $call, $v);\n")
        case scala.Left(_) => emit(s"  FAILX($d); /* Slang throws on a total C helper */\n")
      }
    } else {
      val callR = call.stripSuffix(")") + ", &r)"
      expected match {
        case scala.Right(v) =>
          emit(s"  { $cResultType r; bool ok = $callR; CKB($d, ok, 1); if (ok) $ck($d, r, $v); }\n")
        case scala.Left(_) =>
          emit(s"  { $cResultType r; CKB($d, $callR, 0); }\n")
      }
    }
  }

  def attempt[T](f: => T): scala.Either[Unit, T] =
    try scala.Right(f) catch { case _: Throwable => scala.Left(()) }

  // ---------------------------------------------------------------------------------------------
  // integer types
  // ---------------------------------------------------------------------------------------------

  /** an integer-like Slang type with its C name, value conversions and test values */
  final case class IntType[T](n: Predef.String, cType: Predef.String, unsigned: scala.Boolean,
                              fromBig: scala.BigInt => T, toBig: T => scala.BigInt,
                              values: Seq[scala.BigInt])

  def lit(t: IntType[_], v: scala.BigInt): Predef.String = t.cType match {
    case "int64_t" =>
      if (v == scala.BigInt(Long.MinValue)) "INT64_MIN" else s"INT64_C($v)"
    case "uint64_t" => s"UINT64_C($v)"
    case "uint32_t" => s"UINT32_C($v)"
    case c => s"(($c) $v)"
  }

  def edges(min: scala.BigInt, max: scala.BigInt): Seq[scala.BigInt] = {
    val core = Seq(min, min + 1, scala.BigInt(-2), scala.BigInt(-1), scala.BigInt(0), scala.BigInt(1),
      scala.BigInt(2), scala.BigInt(3), scala.BigInt(7), scala.BigInt(8), scala.BigInt(9), scala.BigInt(15),
      scala.BigInt(16), scala.BigInt(31), scala.BigInt(32), scala.BigInt(33), scala.BigInt(63), scala.BigInt(64),
      scala.BigInt(65), max / 2, max - 1, max)
    core.filter(v => min <= v && v <= max).distinct
  }

  def fixedWidth[T](t: IntType[T], ops2: Seq[(Predef.String, (T, T) => Any, scala.Boolean)],
                    ops1: Seq[(Predef.String, T => Any)]): Unit = {
    val vs = t.values.map(t.fromBig)
    for ((op, f, checked) <- ops2; a <- vs; b <- vs) {
      val call = s"hamr_${t.n}_$op(${lit(t, t.toBig(a))}, ${lit(t, t.toBig(b))})"
      val desc = s"${t.n} $op ${t.toBig(a)} ${t.toBig(b)}"
      attempt(f(a, b)) match {
        case scala.Right(r: scala.Boolean) => check(desc, call, "bool", F, scala.Right(if (r) "1" else "0"), F)
        case scala.Right(r: org.sireum.B) => check(desc, call, "bool", F, scala.Right(if (r.value) "1" else "0"), F)
        case scala.Right(r) => check(desc, call, t.cType, checked, scala.Right(lit(t, t.toBig(r.asInstanceOf[T]))), t.unsigned)
        case scala.Left(_) => check(desc, call, t.cType, checked, scala.Left(()), t.unsigned)
      }
    }
    for ((op, f) <- ops1; a <- vs) {
      val call = s"hamr_${t.n}_$op(${lit(t, t.toBig(a))})"
      val desc = s"${t.n} $op ${t.toBig(a)}"
      attempt(f(a)) match {
        case scala.Right(r) => check(desc, call, t.cType, F, scala.Right(lit(t, t.toBig(r.asInstanceOf[T]))), t.unsigned)
        case scala.Left(_) => check(desc, call, t.cType, F, scala.Left(()), t.unsigned)
      }
    }
  }

  def bitsOps[T <: org.sireum.Z.BV[T]]: (Seq[(Predef.String, (T, T) => Any, scala.Boolean)], Seq[(Predef.String, T => Any)]) = (
    Seq[(Predef.String, (T, T) => Any, scala.Boolean)](
      ("add", _ + _, F), ("sub", _ - _, F), ("mul", _ * _, F), ("div", _ / _, T), ("rem", _ % _, T),
      ("and", _ & _, F), ("or", _ | _, F), ("xor", _ |^ _, F),
      ("shl", _ << _, F), ("shr", _ >> _, F), ("ushr", _ >>> _, F),
      ("lt", _ < _, F), ("le", _ <= _, F), ("gt", _ > _, F), ("ge", _ >= _, F), ("eq", _ == _, F)),
    Seq[(Predef.String, T => Any)](("neg", -_), ("not", ~_)))

  def big(z: org.sireum.Z): scala.BigInt = z.toBigInt

  val s8 = IntType[S8]("s8", "int8_t", F, b => S8.fromZ(Z(b)), x => big(x.toMP), edges(-128, 127))
  val s16 = IntType[S16]("s16", "int16_t", F, b => S16.fromZ(Z(b)), x => big(x.toMP), edges(-32768, 32767))
  val s32 = IntType[S32]("s32", "int32_t", F, b => S32.fromZ(Z(b)), x => big(x.toMP),
    edges(scala.BigInt(Int.MinValue), scala.BigInt(Int.MaxValue)))
  val s64 = IntType[S64]("s64", "int64_t", F, b => S64.fromZ(Z(b)), x => big(x.toMP),
    edges(scala.BigInt(Long.MinValue), scala.BigInt(Long.MaxValue)))
  val u8 = IntType[U8]("u8", "uint8_t", T, b => U8.fromZ(Z(b)), x => big(x.toMP), edges(0, 255) :+ scala.BigInt(128))
  val u16 = IntType[U16]("u16", "uint16_t", T, b => U16.fromZ(Z(b)), x => big(x.toMP), edges(0, 65535) :+ scala.BigInt(32768))
  val u32 = IntType[U32]("u32", "uint32_t", T, b => U32.fromZ(Z(b)), x => big(x.toMP),
    edges(0, scala.BigInt("4294967295")) :+ scala.BigInt("2147483648"))
  val u64 = IntType[U64]("u64", "uint64_t", T, b => U64.fromZ(Z(b)), x => big(x.toMP),
    edges(0, scala.BigInt("18446744073709551615")) :+ scala.BigInt("9223372036854775808"))

  def genFixedWidth(): Unit = {
    { val (o2, o1) = bitsOps[S8]; fixedWidth(s8, o2, o1) }
    { val (o2, o1) = bitsOps[S16]; fixedWidth(s16, o2, o1) }
    { val (o2, o1) = bitsOps[S32]; fixedWidth(s32, o2, o1) }
    { val (o2, o1) = bitsOps[S64]; fixedWidth(s64, o2, o1) }
    { val (o2, o1) = bitsOps[U8]; fixedWidth(u8, o2, o1) }
    { val (o2, o1) = bitsOps[U16]; fixedWidth(u16, o2, o1) }
    { val (o2, o1) = bitsOps[U32]; fixedWidth(u32, o2, o1) }
    { val (o2, o1) = bitsOps[U64]; fixedWidth(u64, o2, o1) }
  }

  // C (Character): a 32-bit pattern as a signed JVM int
  def genChar(): Unit = {
    val t = IntType[org.sireum.C]("c", "uint32_t", T, b => org.sireum.C(b.toInt),
      c => scala.BigInt(c.value.toLong & 0xFFFFFFFFL),
      Seq(0, 1, 2, 7, 31, 32, 33, 0x41, 0x7F, 0xFF, 0xFFFF, 0x10FFFF, 0x7FFFFFFF, -1, -2, Int.MinValue)
        .map(i => scala.BigInt(i.toLong & 0xFFFFFFFFL)))
    fixedWidth[org.sireum.C](t,
      Seq[(Predef.String, (org.sireum.C, org.sireum.C) => Any, scala.Boolean)](
        ("add", _ + _, F), ("sub", _ - _, F), ("and", _ & _, F), ("or", _ | _, F), ("xor", _ |^ _, F),
        ("shl", _ << _, F), ("shr", _ >> _, F), ("ushr", _ >>> _, F),
        ("lt", _ < _, F), ("le", _ <= _, F), ("gt", _ > _, F), ("ge", _ >= _, F), ("eq", _ == _, F)),
      Seq[(Predef.String, org.sireum.C => Any)](("not", ~_)))
  }

  // Z: int64_t; a mathematical result outside int64_t must fail in C (the representation limit)
  def genZ(): Unit = {
    val lo = scala.BigInt(Long.MinValue)
    val hi = scala.BigInt(Long.MaxValue)
    val t = IntType[org.sireum.Z]("z", "int64_t", F, b => Z(b), z => z.toBigInt,
      Seq(lo, lo + 1, scala.BigInt(-4294967296L), scala.BigInt(-7), scala.BigInt(-1), scala.BigInt(0),
        scala.BigInt(1), scala.BigInt(3), scala.BigInt(7), scala.BigInt(4294967296L), hi - 1, hi))
    def inRange(r: Any): scala.Boolean = r match {
      case z: org.sireum.Z => lo <= z.toBigInt && z.toBigInt <= hi
      case _ => T
    }
    val ops2 = Seq[(Predef.String, (org.sireum.Z, org.sireum.Z) => Any, scala.Boolean)](
      ("add", _ + _, T), ("sub", _ - _, T), ("mul", _ * _, T), ("div", _ / _, T), ("rem", _ % _, T),
      ("lt", _ < _, F), ("le", _ <= _, F), ("gt", _ > _, F), ("ge", _ >= _, F), ("eq", _ == _, F))
    val vs = t.values.map(t.fromBig)
    for ((op, f, checked) <- ops2; a <- vs; b <- vs) {
      val call = s"hamr_z_$op(${lit(t, a.toBigInt)}, ${lit(t, b.toBigInt)})"
      val desc = s"z $op ${a.toBigInt} ${b.toBigInt}"
      attempt(f(a, b)) match {
        case scala.Right(r: scala.Boolean) => check(desc, call, "bool", F, scala.Right(if (r) "1" else "0"), F)
        case scala.Right(r: org.sireum.B) => check(desc, call, "bool", F, scala.Right(if (r.value) "1" else "0"), F)
        case scala.Right(r: org.sireum.Z) if inRange(r) => check(desc, call, "int64_t", checked, scala.Right(lit(t, r.toBigInt)), F)
        case _ => check(desc, call, "int64_t", checked, scala.Left(()), F)
      }
    }
    for (a <- vs) {
      val r = -a
      val call = s"hamr_z_neg(${lit(t, a.toBigInt)})"
      check(s"z neg ${a.toBigInt}", call, "int64_t", T,
        if (inRange(r)) scala.Right(lit(t, r.toBigInt)) else scala.Left(()), F)
    }
  }

  // non-wrapped types: mathematical arithmetic, then the type's range check
  def nonWrapped[T](name: Predef.String, min: scala.BigInt, max: scala.BigInt, fromBig: scala.BigInt => T,
                    toBig: T => scala.BigInt, ops2: Seq[(Predef.String, (T, T) => T)], neg: T => T): Unit = {
    val i64lo = scala.BigInt(Long.MinValue)
    val i64hi = scala.BigInt(Long.MaxValue)
    val lo = min.max(i64lo)
    val hi = max.min(i64hi)
    val t = IntType[T](name, "int64_t", F, fromBig, toBig, edges(lo, hi))
    val bounds = s"${lit(t, lo)}, ${lit(t, hi)}"
    val vs = t.values.map(fromBig)
    def exp(r: scala.Either[Unit, T]): scala.Either[Unit, Predef.String] = r match {
      case scala.Right(v) if i64lo <= toBig(v) && toBig(v) <= i64hi => scala.Right(lit(t, toBig(v)))
      case _ => scala.Left(())
    }
    for ((op, f) <- ops2; a <- vs; b <- vs) {
      val call = s"hamr_nw_$op(${lit(t, toBig(a))}, ${lit(t, toBig(b))}, $bounds)"
      check(s"$name $op ${toBig(a)} ${toBig(b)}", call, "int64_t", T, exp(attempt(f(a, b))), F)
    }
    for (a <- vs) {
      val call = s"hamr_nw_neg(${lit(t, toBig(a))}, $bounds)"
      check(s"$name neg ${toBig(a)}", call, "int64_t", T, exp(attempt(neg(a))), F)
    }
  }

  def rangeOps[T <: org.sireum.Z.Range[T]]: Seq[(Predef.String, (T, T) => T)] =
    Seq(("add", _ + _), ("sub", _ - _), ("mul", _ * _), ("div", _ / _), ("rem", _ % _))

  def bvOps[T <: org.sireum.Z.BV[T]]: Seq[(Predef.String, (T, T) => T)] =
    Seq(("add", _ + _), ("sub", _ - _), ("mul", _ * _), ("div", _ / _), ("rem", _ % _))

  def genNonWrapped(): Unit = {
    nonWrapped[Z8]("z8", -128, 127, b => Z8(Z(b)), x => x.toMP.toBigInt, rangeOps[Z8], -_)
    nonWrapped[Z16]("z16", -32768, 32767, b => Z16(Z(b)), x => x.toMP.toBigInt, rangeOps[Z16], -_)
    nonWrapped[Z64]("z64", scala.BigInt(Long.MinValue), scala.BigInt(Long.MaxValue), b => Z64(Z(b)), x => x.toMP.toBigInt, rangeOps[Z64], -_)
    nonWrapped[N]("n", 0, scala.BigInt(Long.MaxValue), b => N(Z(b)), x => x.toMP.toBigInt, rangeOps[N], -_)
    nonWrapped[N8]("n8", 0, 255, b => N8(Z(b)), x => x.toMP.toBigInt, rangeOps[N8], -_)
    nonWrapped[N64]("n64", 0, scala.BigInt(Long.MaxValue), b => N64(Z(b)), x => x.toMP.toBigInt, rangeOps[N64], -_)
    nonWrapped[U1]("u1", 0, 1, b => U1.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U1], -_)
    nonWrapped[U3]("u3", 0, 7, b => U3.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U3], -_)
    nonWrapped[U7]("u7", 0, 127, b => U7.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U7], -_)
    nonWrapped[U9]("u9", 0, 511, b => U9.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U9], -_)
    nonWrapped[U31]("u31", 0, scala.BigInt(Int.MaxValue), b => U31.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U31], -_)
    nonWrapped[U33]("u33", 0, scala.BigInt("8589934591"), b => U33.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U33], -_)
    nonWrapped[U63]("u63", 0, scala.BigInt(Long.MaxValue), b => U63.fromZ(Z(b)), x => x.toMP.toBigInt, bvOps[U63], -_)
  }

  // ---------------------------------------------------------------------------------------------
  // floats: compared by raw bits
  // ---------------------------------------------------------------------------------------------

  def genFloats(): Unit = {
    val f32bits: Seq[Int] = Seq(0x00000000, 0x80000000, 0x3f800000, 0xbf800000, 0x3f000000, 0x40400000,
      0x00000001, 0x007fffff, 0x7f7fffff, 0x7f800000, 0xff800000, 0x7fc00000, 0x7fc00001, 0xffc00000,
      0x7f800001, 0x41200000, 0xc1200000)
    val f32s = f32bits.map(b => F32(java.lang.Float.intBitsToFloat(b)))
    def l32(x: F32): Predef.String = f"opaque_f32(UINT32_C(0x${java.lang.Float.floatToRawIntBits(x.value)}%08x))"
    def k32(x: F32): Predef.String = f"hamr_f32_of_bits(UINT32_C(0x${java.lang.Float.floatToRawIntBits(x.value)}%08x))"
    def b32(x: F32): Predef.String = f"UINT32_C(0x${java.lang.Float.floatToRawIntBits(x.value)}%08x)"
    val ops2f32 = Seq[(Predef.String, (F32, F32) => F32)](("add", _ + _), ("sub", _ - _), ("mul", _ * _), ("div", _ / _), ("rem", _ % _))
    val cmp32 = Seq[(Predef.String, (F32, F32) => org.sireum.B)](("lt", _ < _), ("le", _ <= _), ("gt", _ > _), ("ge", _ >= _),
      ("ieee_eq", _ === _), ("ieee_ne", _ =!= _), ("eq", _ == _))
    // each operation on run-time (volatile) operands and on constants, which the compiler may fold
    for ((lit, mode) <- Seq[(F32 => Predef.String, Predef.String)]((l32 _, ""), (k32 _, " const"))) {
      for ((op, f) <- ops2f32; a <- f32s; b <- f32s) {
        val r = f(a, b)
        // an arithmetic NaN result is some NaN (hamr_gumbox_rt.h, F32 / F64): its bits are unspecified
        if (r.value.isNaN) check(s"f32$mode $op ${b32(a)} ${b32(b)} is NaN", s"hamr_f32_is_nan(hamr_f32_$op(${lit(a)}, ${lit(b)}))",
          "bool", F, scala.Right("1"), F)
        else check(s"f32$mode $op ${b32(a)} ${b32(b)}", s"hamr_f32_bits(hamr_f32_$op(${lit(a)}, ${lit(b)}))", "uint32_t", F,
          scala.Right(b32(r)), T)
      }
      for (a <- f32s)
        check(s"f32$mode neg ${b32(a)}", s"hamr_f32_bits(hamr_f32_neg(${lit(a)}))", "uint32_t", F, scala.Right(b32(-a)), T)
      for ((op, f) <- cmp32; a <- f32s; b <- f32s)
        check(s"f32$mode $op ${b32(a)} ${b32(b)}", s"hamr_f32_$op(${lit(a)}, ${lit(b)})", "bool", F,
          scala.Right(if (f(a, b).value) "1" else "0"), F)
    }

    val f64bits: Seq[Long] = Seq(0x0L, 0x8000000000000000L, 0x3ff0000000000000L, 0xbff0000000000000L,
      0x3fe0000000000000L, 0x4008000000000000L, 0x0000000000000001L, 0x7fefffffffffffffL, 0x7ff0000000000000L,
      0xfff0000000000000L, 0x7ff8000000000000L, 0x7ff8000000000001L, 0xfff8000000000000L, 0x7ff0000000000001L,
      0x4024000000000000L)
    val f64s = f64bits.map(b => F64(java.lang.Double.longBitsToDouble(b)))
    def l64(x: F64): Predef.String = f"opaque_f64(UINT64_C(0x${java.lang.Double.doubleToRawLongBits(x.value)}%016x))"
    def k64(x: F64): Predef.String = f"hamr_f64_of_bits(UINT64_C(0x${java.lang.Double.doubleToRawLongBits(x.value)}%016x))"
    def b64(x: F64): Predef.String = f"UINT64_C(0x${java.lang.Double.doubleToRawLongBits(x.value)}%016x)"
    val ops2f64 = Seq[(Predef.String, (F64, F64) => F64)](("add", _ + _), ("sub", _ - _), ("mul", _ * _), ("div", _ / _), ("rem", _ % _))
    val cmp64 = Seq[(Predef.String, (F64, F64) => org.sireum.B)](("lt", _ < _), ("le", _ <= _), ("gt", _ > _), ("ge", _ >= _),
      ("ieee_eq", _ === _), ("ieee_ne", _ =!= _), ("eq", _ == _))
    for ((lit, mode) <- Seq[(F64 => Predef.String, Predef.String)]((l64 _, ""), (k64 _, " const"))) {
      for ((op, f) <- ops2f64; a <- f64s; b <- f64s) {
        val r = f(a, b)
        if (r.value.isNaN) check(s"f64$mode $op ${b64(a)} ${b64(b)} is NaN", s"hamr_f64_is_nan(hamr_f64_$op(${lit(a)}, ${lit(b)}))",
          "bool", F, scala.Right("1"), F)
        else check(s"f64$mode $op ${b64(a)} ${b64(b)}", s"hamr_f64_bits(hamr_f64_$op(${lit(a)}, ${lit(b)}))", "uint64_t", F,
          scala.Right(b64(r)), T)
      }
      for (a <- f64s)
        check(s"f64$mode neg ${b64(a)}", s"hamr_f64_bits(hamr_f64_neg(${lit(a)}))", "uint64_t", F, scala.Right(b64(-a)), T)
      for ((op, f) <- cmp64; a <- f64s; b <- f64s)
        check(s"f64$mode $op ${b64(a)} ${b64(b)}", s"hamr_f64_$op(${lit(a)}, ${lit(b)})", "bool", F,
          scala.Right(if (f(a, b).value) "1" else "0"), F)
    }
  }

  // ---------------------------------------------------------------------------------------------
  // conversions (conversions/extension.scala): every to... method of a profile type, called
  // reflectively on boundary values (value classes are erased to their underlying JVM type)
  // ---------------------------------------------------------------------------------------------

  /** a profile type for conversions: JVM encoding of an argument, decoding of a result, C side */
  final case class CT(name: Predef.String, kind: Predef.String, width: Int, signed: scala.Boolean,
                      min: scala.BigInt, max: scala.BigInt) {
    // kinds: "b", "c", "z" (Z and @range types), "bits" (S*/U*), "f32", "f64"
    def wrapped: scala.Boolean = kind == "bits" && (signed || (width match {
      case 8 | 16 | 32 | 64 => max == (scala.BigInt(1) << width) - 1
      case _ => F
    }))
    def storage: Int = if (width <= 8) 8 else if (width <= 16) 16 else if (width <= 32) 32 else 64
    /** the C representation: wrapped fixed-width types natively, everything integral else int64_t */
    def cType: Predef.String = kind match {
      case "b" => "bool"
      case "c" => "uint32_t"
      case "f32" => "float"
      case "f64" => "double"
      case "bits" if wrapped => s"${if (signed) "" else "u"}int${width}_t"
      case _ => "int64_t"
    }
    def lo64: scala.BigInt = min.max(scala.BigInt(Long.MinValue))
    def hi64: scala.BigInt = max.min(scala.BigInt(Long.MaxValue))
  }

  val i64min = scala.BigInt(Long.MinValue)
  val i64max = scala.BigInt(Long.MaxValue)
  val u64max = (scala.BigInt(1) << 64) - 1

  val convTypes: Seq[CT] = {
    def s(n: Int) = CT(s"S$n", "bits", n, T, -(scala.BigInt(1) << (n - 1)), (scala.BigInt(1) << (n - 1)) - 1)
    def u(n: Int) = CT(s"U$n", "bits", n, F, 0, (scala.BigInt(1) << n) - 1)
    Seq(CT("B", "b", 1, F, 0, 1), CT("C", "c", 32, F, 0, scala.BigInt("4294967295")),
      CT("Z", "z", 64, T, i64min, i64max),
      CT("Z8", "z", 8, T, -128, 127), CT("Z16", "z", 16, T, -32768, 32767),
      CT("Z32", "z", 32, T, scala.BigInt(Int.MinValue), scala.BigInt(Int.MaxValue)), CT("Z64", "z", 64, T, i64min, i64max),
      CT("N", "z", 64, F, 0, i64max), CT("N8", "z", 8, F, 0, 255), CT("N16", "z", 16, F, 0, 65535),
      CT("N32", "z", 32, F, 0, scala.BigInt("4294967295")), CT("N64", "z", 64, F, 0, i64max),
      s(8), s(16), s(32), s(64),
      CT("F32", "f32", 32, T, 0, 0), CT("F64", "f64", 64, T, 0, 0)) ++ (1 to 64).map(u)
  }
  val convByName: scala.collection.immutable.Map[Predef.String, CT] = convTypes.map(t => t.name -> t).toMap

  /** the JVM argument for a value of t (for floats, v is the bit pattern) */
  def jvmArg(t: CT, v: scala.BigInt): AnyRef = t.kind match {
    case "b" => java.lang.Boolean.valueOf(v != 0)
    case "c" => java.lang.Integer.valueOf(v.toLong.toInt)
    case "z" => Z(v)
    case "f32" => F32(java.lang.Float.intBitsToFloat(v.toInt))
    case "f64" => F64(java.lang.Double.longBitsToDouble(v.toLong))
    case _ => t.storage match {
      case 8 => java.lang.Byte.valueOf(v.toInt.toByte)
      case 16 => java.lang.Short.valueOf(v.toInt.toShort)
      case 32 => java.lang.Integer.valueOf(v.toLong.toInt)
      case _ => java.lang.Long.valueOf(if (v > i64max) (v - (scala.BigInt(1) << 64)).toLong else v.toLong)
    }
  }

  /** the mathematical value of a JVM result of type t (for floats: the bit pattern) */
  def jvmResult(t: CT, r: AnyRef): scala.BigInt = t.kind match {
    case "b" => if (r.asInstanceOf[java.lang.Boolean].booleanValue) 1 else 0
    case "c" => scala.BigInt(r.asInstanceOf[java.lang.Integer].intValue.toLong & 0xFFFFFFFFL)
    case "z" => r.asInstanceOf[org.sireum.Z].toBigInt
    case "f32" => scala.BigInt(java.lang.Float.floatToRawIntBits(r.asInstanceOf[F32].value).toLong & 0xFFFFFFFFL)
    case "f64" => scala.BigInt(java.lang.Double.doubleToRawLongBits(r.asInstanceOf[F64].value)) & u64max
    case _ =>
      val raw: scala.BigInt = r match {
        case b: java.lang.Byte => scala.BigInt(b.intValue)
        case b: java.lang.Short => scala.BigInt(b.intValue)
        case b: java.lang.Integer => scala.BigInt(b.intValue)
        case b: java.lang.Long => scala.BigInt(b.longValue)
      }
      if (t.signed) raw else raw & ((scala.BigInt(1) << t.storage) - 1)
  }

  def cLit(t: CT, v: scala.BigInt): Predef.String = t.cType match {
    case "bool" => if (v != 0) "1" else "0"
    case "float" => f"opaque_f32(UINT32_C(0x${v.toLong}%08x))"
    case "double" => f"opaque_f64(UINT64_C(0x${v.toLong}%016x))"
    case "int64_t" => if (v == i64min) "INT64_MIN" else s"INT64_C($v)"
    case "uint64_t" => s"UINT64_C($v)"
    case "uint32_t" => s"UINT32_C($v)"
    case c => s"(($c) $v)"
  }

  def convValues(t: CT): Seq[scala.BigInt] = t.kind match {
    case "b" => Seq(0, 1).map(scala.BigInt(_))
    case "c" => Seq(0L, 1L, 0x41L, 0xFFL, 0x100L, 0xFFFFL, 0x10FFFFL, 0x110000L, 0x7FFFFFFFL, 0x80000000L, 0xFFFFFFFFL).map(scala.BigInt(_))
    case "f32" => Seq(0x00000000L, 0x80000000L, 0x3f800000L, 0xbf800000L, 0x4f800000L, 0x7f800000L, 0x7fc00001L, 0xffc00000L, 0x7f800001L, 0xff800001L, 0x00000001L).map(scala.BigInt(_))
    case "f64" => Seq("0", "8000000000000000", "3ff0000000000000", "bff0000000000000", "43f0000000000000", "7ff0000000000000",
      "7ff8000000000001", "fff8000000000000", "7ff0000000000001", "0000000000000001").map(h => scala.BigInt(h, 16))
    case _ =>
      val m = t.min; val x = t.max
      (Seq(m, m + 1, scala.BigInt(-129), scala.BigInt(-128), scala.BigInt(-1), scala.BigInt(0), scala.BigInt(1), scala.BigInt(2),
        scala.BigInt(127), scala.BigInt(128), scala.BigInt(255), scala.BigInt(256), scala.BigInt(32767), scala.BigInt(65535),
        scala.BigInt(65536), scala.BigInt(Int.MaxValue), scala.BigInt("2147483648"), scala.BigInt("4294967295"),
        scala.BigInt("4294967296"), i64max, x - 1, x) ++ (1 to 63).map(k => (scala.BigInt(1) << k) - 1))
        .filter(v => m <= v && v <= x).filter(v => t.cType != "int64_t" || (i64min <= v && v <= i64max)).distinct
  }

  val expectedConversions: scala.Int = 555

  def genConversions(): scala.Int = {
    var n = 0
    for (src <- convTypes) {
      // every profile type has a conversions object; a missing one is a harness error, not a skip
      val module: AnyRef = Class.forName(s"org.sireum.conversions.${src.name}_Ext$$").getField("MODULE$").get(null)
      locally {
        for (m <- module.getClass.getMethods if m.getName.startsWith("to") && m.getParameterCount == 1) {
          val tgtName = m.getName.stripPrefix("toRaw").stripPrefix("to")
          (convByName.get(tgtName), m.getName.startsWith("toRaw")) match {
            case (scala.Some(tgt), raw) if m.getName != "toCodePoints" =>
              n += 1
              // a float source also as a constant operand, which the compiler may fold
              val modes = if (src.kind == "f32" || src.kind == "f64") Seq(F, T) else Seq(F)
              for (v <- convValues(src); constant <- modes) {
                val arg =
                  if (!constant) cLit(src, v)
                  else if (src.kind == "f32") f"hamr_f32_of_bits(UINT32_C(0x${v.toLong}%08x))"
                  else f"hamr_f64_of_bits(UINT64_C(0x${v.toLong}%016x))"
                val desc = s"${src.name}.${m.getName}${if (constant) " const" else ""} $v"
                val jvm: scala.Either[Unit, scala.BigInt] =
                  // only an exception thrown by the conversion itself is an expected failure; a
                  // reflection or decoding error (wrong argument or result encoding) aborts the test
                  try scala.Right(jvmResult(tgt, m.invoke(module, jvmArg(src, v))))
                  catch { case _: java.lang.reflect.InvocationTargetException => scala.Left(()) }
                val exp: scala.Either[Unit, Predef.String] = jvm.map(r =>
                  if (tgt.kind == "f32") f"UINT32_C(0x${r.toLong}%08x)"
                  else if (tgt.kind == "f64") f"UINT64_C(0x${r.toLong}%016x)"
                  else cLit(tgt, r))
                val total: scala.Option[Predef.String] =
                  if (raw) scala.Some((src.kind, tgt.kind) match {
                    case ("f32", _) => s"hamr_f32_bits($arg)"
                    case ("f64", _) => s"hamr_f64_bits($arg)"
                    case (_, "f32") => s"hamr_f32_bits(hamr_f32_of_bits($arg))"
                    case (_, "f64") => s"hamr_f64_bits(hamr_f64_of_bits($arg))"
                    case _ => if (tgt.signed) s"hamr_s${tgt.width}_of_bits($arg)" else s"((${tgt.cType}) $arg)"
                  })
                  else if (tgt.kind == "b") scala.Some(src.kind match {
                    case "f32" => s"hamr_f32_to_b($arg)"
                    case "f64" => s"hamr_f64_to_b($arg)"
                    case _ => s"(($arg) != 0)"
                  })
                  else if (src.kind == "b") scala.Some(tgt.kind match {
                    case "f32" => s"hamr_f32_bits(($arg) ? 1.0f : 0.0f)"
                    case "f64" => s"hamr_f64_bits(($arg) ? 1.0 : 0.0)"
                    case _ => s"(($arg) ? 1 : 0)"
                  })
                  else if (src.kind == "c") scala.Some(if (tgt.signed) s"hamr_s32_of_bits($arg)" else arg)
                  else if (tgt.kind == "c") scala.Some(s"((uint32_t) $arg)")
                  else if (tgt.kind == "f32") scala.Some(src.kind match {
                    case "f32" => s"hamr_f32_bits($arg)"
                    case _ => s"hamr_f32_bits(hamr_u32_to_f32($arg))"
                  })
                  else if (tgt.kind == "f64") scala.Some(src.kind match {
                    case "f64" => s"hamr_f64_bits($arg)"
                    case "f32" => s"hamr_f64_bits(hamr_f32_to_f64($arg))"
                    case _ => s"hamr_f64_bits(hamr_u64_to_f64($arg))"
                  })
                  else scala.None
                val unsignedRes = tgt.kind == "f32" || tgt.kind == "f64" || tgt.cType.startsWith("uint")
                total match {
                  case scala.Some(_) if !raw && src.kind == "f32" && tgt.kind == "f64" &&
                    jvm.exists(r => java.lang.Double.isNaN(java.lang.Double.longBitsToDouble(r.toLong))) =>
                    // widening a NaN gives some NaN (hamr_gumbox_rt.h, F32 / F64): its bits are unspecified
                    check(s"$desc is NaN", s"hamr_f64_is_nan(hamr_f32_to_f64($arg))", "bool", F, scala.Right("1"), F)
                  case scala.Some(call) =>
                    check(desc, call, tgt.cType, F, exp, unsignedRes)
                  case _ =>
                    // integral to integral: range checked from the source's mathematical value
                    val fromSrc = if (src.cType == "uint64_t") s"_from_u64($arg" else s"_from_i64((int64_t) $arg"
                    val call =
                      if (tgt.kind == "bits" && tgt.wrapped) s"hamr_to_${if (tgt.signed) "s" else "u"}${tgt.width}$fromSrc)"
                      else s"hamr_to_nw$fromSrc, ${cLit(tgt, tgt.lo64)}, ${cLit(tgt, tgt.hi64)})"
                    // a JVM result the C representation cannot hold (N64 above INT64_MAX) is a C failure
                    val exp2 = jvm match {
                      case scala.Right(r) if tgt.cType == "int64_t" && (r < i64min || r > i64max) => scala.Left(())
                      case _ => exp
                    }
                    check(desc, call, tgt.cType, T, exp2, unsignedRes)
                }
              }
            case _ =>
          }
        }
      }
    }
    n
  }

  // ---------------------------------------------------------------------------------------------
  // the C program
  // ---------------------------------------------------------------------------------------------

  def program: Predef.String = {
    flush()
    val calls = (0 until nFunctions).map(i => s"  t$i();").mkString("\n")
    s"""#include <stdio.h>
       |#include "hamr_gumbox_rt.h"
       |
       |static long checks = 0, fails = 0;
       |static void report(const char *d, const char *kind, unsigned long long a, unsigned long long e) {
       |  fails++;
       |  if (fails <= 200) printf("FAIL %s: %s got %llu (0x%llx) expected %llu (0x%llx)\\n", d, kind, a, a, e, e);
       |}
       |#define CKI(d, act, exp) do { long long a_ = (long long) (act), e_ = (long long) (exp); checks++; \\
       |  if (a_ != e_) report(d, "value", (unsigned long long) a_, (unsigned long long) e_); } while (0)
       |#define CKU(d, act, exp) do { unsigned long long a_ = (unsigned long long) (act), e_ = (unsigned long long) (exp); \\
       |  checks++; if (a_ != e_) report(d, "value", a_, e_); } while (0)
       |#define CKB(d, act, exp) do { int a_ = (act) ? 1 : 0, e_ = (exp); checks++; \\
       |  if (a_ != e_) report(d, e_ ? "unexpected failure" : "missing failure", (unsigned long long) a_, (unsigned long long) e_); } while (0)
       |/* run-time float operands pass through volatile loads, so that the operations are executed and
       |   not folded at compile time; the constant variants of the same checks test folding */
       |static float opaque_f32(uint32_t b) { volatile uint32_t v = b; return hamr_f32_of_bits(v); }
       |static double opaque_f64(uint64_t b) { volatile uint64_t v = b; return hamr_f64_of_bits(v); }
       |#define FAILX(d) do { checks++; report(d, "generator", 0, 0); } while (0)
       |
       |${body.toString}
       |int main(void) {
       |$calls
       |  printf("%ld checks, %ld failures\\n", checks, fails);
       |  return fails == 0 ? 0 : 1;
       |}
       |""".stripMargin
  }

  def compileAndRun(dir: Os.Path, name: Predef.String, flags: Seq[Predef.String]): (scala.Boolean, Predef.String) = {
    val exe = dir / name
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val compile: Seq[Predef.String] = Seq(cc, "-std=c11", "-Wall", "-Wextra", "-Werror", "-ffp-contract=off",
      s"-I${header.up.value.value}") ++ flags ++ Seq("-o", exe.value.value, (dir / "conformance.c").value.value, "-lm")
    val c = Os.proc(ISZ(compile.map(s => String(s)): _*)).at(dir).redirectErr.run()
    if (!c.ok) return (F, s"compile failed (${flags.mkString(" ")}):\n${c.out.value}")
    val r = Os.proc(ISZ(exe.value)).at(dir).redirectErr.run()
    (r.ok, r.out.value)
  }

  "Slang semantics: operations" in {
    assert(header.exists, header.value)
    genFixedWidth()
    genChar()
    genZ()
    genNonWrapped()
    genFloats()
    val nConv = genConversions()
    println(s"$nConv conversion functions covered")
    // the conversions between profile types in conversions/extension.scala: a change in this count
    // means conversions were added or removed (or the harness stopped finding some)
    assert(nConv == expectedConversions, s"$nConv conversion functions, expected $expectedConversions")
    val dir = Os.tempFix("gumbox-c-", "")
    dir.removeAll()
    dir.mkdirAll()
    (dir / "conformance.c").writeOver(program)
    println(s"$nChecks checks generated in ${dir.value}")
    val (okSan, outSan) = compileAndRun(dir, "conformance-ubsan",
      Seq("-O0", "-g", "-fsanitize=undefined", "-fno-sanitize-recover=all"))
    println(s"UBSan: ${outSan.linesIterator.toSeq.takeRight(3).mkString("\n")}")
    // the portable overflow checks used where the GCC/Clang builtins are unavailable (CompCert, MSVC)
    val (okPort, outPort) = compileAndRun(dir, "conformance-portable",
      Seq("-O0", "-g", "-fsanitize=undefined", "-fno-sanitize-recover=all", "-DHAMR_GUMBOX_NO_OVERFLOW_BUILTINS"))
    println(s"UBSan, portable overflow checks: ${outPort.linesIterator.toSeq.takeRight(3).mkString("\n")}")
    val (okOpt, outOpt) = compileAndRun(dir, "conformance-O2", Seq("-O2"))
    println(s"-O2: ${outOpt.linesIterator.toSeq.takeRight(3).mkString("\n")}")
    if (!okSan) println(outSan.linesIterator.take(80).mkString("\n"))
    if (!okPort) println(outPort.linesIterator.take(80).mkString("\n"))
    if (!okOpt) println(outOpt.linesIterator.take(80).mkString("\n"))
    assert(okSan && okPort && okOpt)
  }

  "the header compiles as strict C11 and C++17" in {
    val dir = Os.tempFix("gumbox-c-lang-", "")
    dir.removeAll()
    dir.mkdirAll()
    val src =
      """#include "hamr_gumbox_rt.h"
        |int use(void);
        |int use(void) {
        |  int64_t r;
        |  return (int) hamr_s8_add(1, 2) + (hamr_z_mul(3, 4, &r) ? (int) r : 0) + (int) hamr_f64_is_nan(hamr_f64_rem(1.0, 0.0));
        |}
        |""".stripMargin
    (dir / "use.c").writeOver(src)
    (dir / "use.cpp").writeOver(src.replace("int use(void)", "int use()"))
    val inc = s"-I${header.up.value.value}"
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val builds: Seq[Seq[Predef.String]] = for (portable <- Seq(F, T); lang <- Seq("c", "cpp")) yield
      (if (lang == "c") Seq(cc, "-std=c11") else Seq(cxx, "-std=c++17")) ++
        Seq("-pedantic-errors", "-Wall", "-Wextra", "-Werror", inc, "-fsyntax-only") ++
        (if (portable) Seq("-DHAMR_GUMBOX_NO_OVERFLOW_BUILTINS") else Seq()) :+ (dir / s"use.$lang").value.value
    for (b <- builds) {
      val r = Os.proc(ISZ(b.map(s => String(s)): _*)).at(dir).redirectErr.run()
      assert(r.ok, s"${b.mkString(" ")}\n${r.out.value}")
    }
  }
}
