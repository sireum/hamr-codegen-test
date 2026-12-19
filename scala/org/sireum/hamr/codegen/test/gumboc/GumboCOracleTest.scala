package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b-4: every emitted clause of the GumboC models, run in C (three builds) and by the
// JVM oracle (GumboCOracle: the resolved Slang AST evaluated with the Slang runtime) on the same
// generated inputs, compared vector by vector:
// - both succeed: the same Boolean;
// - the JVM fails: C fails too, at a site with the JVM's failing node's position (its full range) and
//   the same error kind (the first error);
// - a Z (or non-wrapped) value of the JVM leaves int64_t: C must fail with Z_LIMIT at that node (C
//   cannot hold a value Slang has; counted), and C's Z_LIMIT is accepted nowhere else;
// - C fails otherwise and the JVM does not: a mismatch;
// - C's NaN site is exactly the JVM's first NaN observation by C's rule (none if none).

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCEmit.SiteInfo
import org.sireum.hamr.codegen.common.gumboc.GumboCTypes
import org.sireum.hamr.codegen.common.symbols.{AadlDataPort, AadlEventDataPort, AadlEventPort, AadlThread}
import org.sireum.hamr.codegen.common.types._
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.hamr.ir.Direction
import org.sireum.test.TestSuite

import scala.collection.immutable.ListMap
import scala.collection.immutable.{Map => SMap}

/** Inputs: edge values and random ones, each as a JVM runtime value and as C assignments. */
class GumboCGen(seed: Long, stringCapacity: Int, literals: Seq[scala.BigInt], stringLiterals: Seq[Predef.String]) {
  import GumboCOracle._

  val rnd = new scala.util.Random(seed)

  def pick[T](edges: Seq[T], random: => T): T = if (rnd.nextInt(3) == 0) random else edges(rnd.nextInt(edges.size))

  /** the type's bounds and their neighbours, and small values around the usual array dimensions and
    * powers of two (an index one past an array's end is then frequent) */
  def intEdges(lo: scala.BigInt, hi: scala.BigInt): Seq[scala.BigInt] =
    (Seq(lo, lo + 1, hi - 1, hi) ++ (-2 to 8).map(scala.BigInt(_)) ++
      Seq(15, 16, 31, 32, 63, 64, 127, 128).map(scala.BigInt(_)) ++ literals.flatMap(l => Seq(l - 1, l, l + 1)) ++
      // around the square roots of 2^31, 2^32, 2^63, 2^64 (where products wrap or leave int64_t), and powers
      Seq("46340", "46341", "65535", "65536", "2147483648", "3037000499", "3037000500", "4294967295", "4294967296")
        .flatMap(x => Seq(scala.BigInt(x), -scala.BigInt(x))))
      .filter(v => lo <= v && v <= hi).distinct

  def randomInt(lo: scala.BigInt, hi: scala.BigInt): scala.BigInt =
    if (rnd.nextBoolean()) lo + (scala.BigInt(hi.bitLength + 1, rnd) mod (hi - lo + 1))
    else (scala.BigInt(rnd.nextInt(201) - 100)).max(lo).min(hi)

  val f32Edges: Seq[Long] = Seq(0x00000000L, 0x80000000L, 0x3f800000L, 0xbf800000L, 0x7f800000L, 0xff800000L,
    0x7fc00000L, 0x7fc00001L, 0xffc00000L, 0x7f800001L, 0x7fa00000L, 0x00000001L, 0x007fffffL, 0x7f7fffffL)
  val f64Edges: Seq[scala.BigInt] = Seq("0", "8000000000000000", "3ff0000000000000", "bff0000000000000", "7ff0000000000000",
    "fff0000000000000", "7ff8000000000000", "7ff8000000000001", "7ff0000000000001", "7ff4000000000000", "0000000000000001",
    "7fefffffffffffff").map(h => scala.BigInt(h, 16))
  val charEdges: Seq[Long] = Seq(0L, 0x41L, 0x61L, 0x7FL, 0x80L, 0xFFL, 0xFFFFL, 0x10FFFFL, 0x110000L, 0x7FFFFFFFL, 0x80000000L, 0xFFFFFFFFL,
    // lone surrogates (a Character's value, representable everywhere), escape rows, U+00A0, U+00FE
    0xD800L, 0xDBFFL, 0xDC00L, 0xDFFFL, 0x22L, 0x5CL, 0x2FL, 0x08L, 0x0AL, 0x1FL, 0xA0L, 0xFEL, 0x1F600L)
  val strings: Seq[Predef.String] = Seq("", "a", "ab", "héllo", "\u0000", "x" * 8, "€", "😀",
    // every escape row of sergen's printString, and the raw/escaped boundary U+00FE/U+00FF
    "\b\f\n\r\t", "q\"b\\s/", "\u007f\u00a0\u00fe\u00ff\u0100", "\u001f",
    "x" * stringCapacity, "x" * (stringCapacity - 1)) ++ stringLiterals

  def randomString: Predef.String = {
    val n = rnd.nextInt(stringCapacity + 1)
    (0 until n).map(_ => (0x20 + rnd.nextInt(0x5f)).toChar).mkString
  }

  case class IntT(name: Predef.String, lo: scala.BigInt, hi: scala.BigInt, cType: Predef.String)

  val intTypes: SMap[Predef.String, IntT] = SMap(
    "Base_Types::Integer_8" -> IntT("S8", -128, 127, "int8_t"),
    "Base_Types::Integer_16" -> IntT("S16", -32768, 32767, "int16_t"),
    "Base_Types::Integer_32" -> IntT("S32", Int.MinValue, Int.MaxValue, "int32_t"),
    "Base_Types::Integer_64" -> IntT("S64", Long.MinValue, Long.MaxValue, "int64_t"),
    "Base_Types::Unsigned_8" -> IntT("U8", 0, 255, "uint8_t"),
    "Base_Types::Unsigned_16" -> IntT("U16", 0, 65535, "uint16_t"),
    "Base_Types::Unsigned_32" -> IntT("U32", 0, scala.BigInt("4294967295"), "uint32_t"),
    "Base_Types::Unsigned_64" -> IntT("U64", 0, scala.BigInt("18446744073709551615"), "uint64_t"))

  def cInt(t: IntT, v: scala.BigInt): Predef.String = t.cType match {
    case "int64_t" => if (v == scala.BigInt(Long.MinValue)) "INT64_MIN" else s"INT64_C($v)"
    case "uint64_t" => s"UINT64_C($v)"
    case "uint32_t" => s"UINT32_C($v)"
    case "int32_t" => if (v == scala.BigInt(Int.MinValue)) "INT32_MIN" else s"((int32_t) $v)"
    case c => s"(($c) $v)"
  }

  /** a value of t: as a JVM runtime value, and as C statements assigning it to lv */
  def value(t: AadlType, lv: Predef.String): (Any, Seq[Predef.String]) = t match {
    case _: BaseType if t.name.value == "Base_Types::Boolean" =>
      val v = rnd.nextBoolean()
      (B(v), Seq(s"$lv = ${if (v) "true" else "false"};"))
    case _: BaseType if intTypes.contains(t.name.value) =>
      val it = intTypes(t.name.value)
      val v = pick(intEdges(it.lo, it.hi), randomInt(it.lo, it.hi))
      (box(it.name, companion(it.name).getClass.getMethod("fromZ", classOf[Z]).invoke(companion(it.name), Z(v))),
        Seq(s"$lv = ${cInt(it, v)};"))
    case _: BaseType if t.name.value == "Base_Types::Float_32" =>
      val bits: Long = pick(f32Edges, rnd.nextInt().toLong & 0xFFFFFFFFL)
      (F32(java.lang.Float.intBitsToFloat(bits.toInt)), Seq(f"$lv = hamr_f32_of_bits(UINT32_C(0x$bits%08x));"))
    case _: BaseType if t.name.value == "Base_Types::Float_64" =>
      val bits: scala.BigInt = pick(f64Edges, scala.BigInt(rnd.nextLong()) & ((scala.BigInt(1) << 64) - 1))
      (F64(java.lang.Double.longBitsToDouble(bits.toLong)), Seq(f"$lv = hamr_f64_of_bits(UINT64_C(0x${bits.toLong}%016x));"))
    case _: BaseType if t.name.value == "Base_Types::Character" =>
      val v: Long = pick(charEdges, rnd.nextInt().toLong & 0xFFFFFFFFL)
      (C(v.toInt), Seq(s"$lv = UINT32_C($v);"))
    case _: BaseType if t.name.value == "Base_Types::String" =>
      val s = pick(strings.filter(_.getBytes("UTF-8").length <= stringCapacity), randomString)
      val bytes = s.getBytes("UTF-8")
      // the bytes past the length are random: nothing may read them
      (String(s), Seq(s"$lv.len = ${bytes.length}u;") ++ bytes.indices.map(i => s"$lv.bytes[$i] = ${bytes(i) & 0xFF};") ++
        (bytes.length until stringCapacity).map(i => s"$lv.bytes[$i] = ${rnd.nextInt(256)};"))
    case e: EnumType =>
      val o = rnd.nextInt(e.values.size.toInt)
      (EnumV(e.name.value, o), Seq(s"$lv = (${GumboCTypes.cName(e).value}) $o;"))
    case r: RecordType =>
      var fields = ListMap[Predef.String, Any]()
      var stmts = Seq[Predef.String]()
      for (f <- r.fields.entries.elements) {
        val (v, s) = value(f._2, s"$lv.${GumboCTypes.fieldName(f._1).value}")
        fields = fields + (f._1.value -> v)
        stmts = stmts ++ s
      }
      (Rec(r.name.value, fields), stmts)
    case a: ArrayType =>
      val n = a.dimensions(0).toInt
      val vs = (0 until n).map(i => value(a.baseType, s"$lv.elems[$i]"))
      (Arr(vs.map(_._1).toVector), vs.flatMap(_._2))
    case x => throw Unsupported(s"no generator for ${x.name}")
  }

  // within one vector, a value already drawn for another port or state variable of the same type is
  // reused a third of the time (equal records, Strings, integers across ports)
  private var pool = SMap[Predef.String, Seq[(Any, Seq[Predef.String], Predef.String)]]()

  def pooled(t: AadlType, lv: Predef.String): (Any, Seq[Predef.String]) = {
    val prev = pool.getOrElse(t.name.value, Seq())
    if (prev.nonEmpty && rnd.nextInt(3) == 0) {
      val (v, stmts, plv) = prev(rnd.nextInt(prev.size))
      val copied = stmts.map(st => lv + st.substring(plv.length))
      (t, v) match {
        // half the time, the copy of a record differs in one field (assigned after the copy)
        case (r: RecordType, rv: Rec) if rnd.nextBoolean() && r.fields.size > 0 =>
          val (fname, ftype) = r.fields.entries(rnd.nextInt(r.fields.size.toInt))
          val (fv, fs) = value(ftype, s"$lv.${GumboCTypes.fieldName(fname).value}")
          (Rec(rv.name, rv.fields + (fname.value -> fv)), copied ++ fs)
        case _ => (v, copied)
      }
    } else {
      val (v, stmts) = value(t, lv)
      pool = pool + (t.name.value -> (prev :+ ((v, stmts, lv))))
      (v, stmts)
    }
  }

  /** a thread's inputs: its ports (event ports present at random) and its state before and after */
  def threadInputs(t: AadlThread, stateTypes: Seq[(Predef.String, AadlType)]): (SMap[Predef.String, PortV], SMap[Predef.String, Any], SMap[Predef.String, Any], Seq[Predef.String]) = {
    var ports = SMap[Predef.String, PortV]()
    var stmts = Seq[Predef.String]()
    pool = SMap()
    for (p <- t.getPorts().elements) {
      val f = s"in->${if (p.direction == Direction.In) "api" else "out"}_${GumboCTypes.fieldName(p.identifier).value}"
      p match {
        case d: AadlDataPort =>
          val (v, s) = pooled(d.aadlType, f)
          ports = ports + (p.identifier.value -> PortV(F, scala.Some(v)))
          stmts = stmts ++ s
        case d: AadlEventDataPort =>
          val present = rnd.nextBoolean()
          val (v, s) = pooled(d.aadlType, f)
          ports = ports + (p.identifier.value -> PortV(T, if (present) scala.Some(v) else scala.None))
          stmts = stmts ++ s :+ s"${f}_present = ${if (present) "true" else "false"};"
        case _: AadlEventPort =>
          val present = rnd.nextBoolean()
          ports = ports + (p.identifier.value -> PortV(T, if (present) scala.Some(()) else scala.None))
          stmts = stmts :+ s"${f}_present = ${if (present) "true" else "false"};"
        case _ =>
      }
    }
    var pre = SMap[Predef.String, Any]()
    var post = SMap[Predef.String, Any]()
    for ((n, ty) <- stateTypes) {
      val f = GumboCTypes.fieldName(String(n)).value
      val (v0, s0) = pooled(ty, s"in->pre_$f")
      // the post-state equals the pre-state a third of the time (state-relating guarantees hold)
      val (v1, s1) = if (rnd.nextInt(3) == 0) (v0, s0.map(_.replace(s"in->pre_$f", s"in->post_$f"))) else value(ty, s"in->post_$f")
      pre = pre + (n -> v0)
      post = post + (n -> v1)
      stmts = stmts ++ s0 ++ s1
    }
    (ports, pre, post, stmts)
  }
}

class GumboCOracleTest extends TestSuite {
  import GumboCOracle._
  import GumboCProgram._
  import GumboCTestSupport._

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "sysml"
  val negativeDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "negative"

  lazy val main = new GumboCModel(modelDir, "gc")
  lazy val negative = new GumboCModel(negativeDir, "gn")
  lazy val edges = new GumboCModel(MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "oracle", "go")

  val vectors: Int = 300

  val errName: SMap[scala.Int, Predef.String] = SMap(1 -> "DIV_BY_ZERO", 2 -> "Z_LIMIT", 3 -> "TYPE_RANGE",
    4 -> "CONVERSION_RANGE", 5 -> "INDEX_RANGE", 6 -> "ABSENT_EVENT")

  /** Runs every emitted clause of m (those include admits) in C and on the JVM, and compares. Returns,
    * from the first build, how often each error kind failed alike and how many results were Z_LIMIT;
    * and each clause's outcomes on the JVM (true, false, or the failure's kind). */
  def compare(m: GumboCModel, include: Predef.String => scala.Boolean, name: Predef.String, seed: Long): (SMap[Predef.String, scala.Int], scala.Int, SMap[Predef.String, SSet]) = {
    val oracle = new GumboCOracle(m)
    // the clauses that emit, with their sources
    val probe = program(m, include, "")
    val tested: Seq[m.Source] = m.sources.filter(s => probe.emitted.contains(s.label))
    assert(tested.nonEmpty, s"$name: no clause to compare")
    val capacity: scala.Int = {
      val i = probe.header.indexOf("#define HAMR_STRING_CAPACITY ")
      if (i < 0) 64 else probe.header.substring(i + 29).takeWhile(_.isDigit).toInt
    }
    // the clauses' integer literals and their neighbours are edge values too (a comparison's boundary)
    val literals: Seq[scala.BigInt] = tested.flatMap(s =>
      "(?<![A-Za-z0-9_])-?[0-9]+(?![A-Za-z0-9_])".r.findAllIn(s.src.prettyST.render.value).map(scala.BigInt(_))).distinct
    val stringLiterals: Seq[Predef.String] = tested.flatMap(s =>
      "\"([^\"\\\\]*)\"".r.findAllMatchIn(s.src.prettyST.render.value).map(_.group(1))
        .filter(x => !x.matches("-?[0-9.]+"))).distinct
    val gen = new GumboCGen(seed, capacity, literals, stringLiterals)
    // per (vector, clause index): the JVM's outcome, its first NaN observation, where a value left int64_t
    val expected = scala.collection.mutable.Map[(scala.Int, scala.Int),
      (scala.Either[Fail, scala.Boolean], scala.Option[org.sireum.message.Position], scala.Option[org.sireum.message.Position])]()
    val body = new scala.StringBuilder
    body.append(
      """  hamr_gx_ctx cx_; bool r_; bool ok_;
        |#define REPORT(v, c, preset, call) do { hamr_gx_init(&cx_); r_ = (preset); ok_ = (call); \
        |  printf("%d %d %d %u %u %d %d\n", (v), (c), ok_ ? 1 : 0, (unsigned) cx_.error, (unsigned) cx_.site, (int) cx_.nan_site, r_ ? 1 : 0); } while (0)
        |""".stripMargin)
    def jvm(s: m.Source, env: Env) = oracle.run(s.src, env, s.ctx)
    // the result is preset to the opposite of the JVM's (a clause that never writes it disagrees)
    def preset(r: scala.Either[Fail, scala.Boolean]): Predef.String = if (r.exists(b => !b)) "true" else "false"
    // threads: one container, every vector, every clause of the thread
    for (t <- tested.flatMap(_.thread).distinctBy(_.path)) {
      val clauses = tested.zipWithIndex.filter(_._1.thread.exists(_.path == t.path))
      val g = m.gcl(t.path).get
      val stateTypes = g.annex.state.elements.map(v => v.name.value -> m.types.typeMap.get(v.classifier).get)
      body.append(s"  {\n    ${containerName(t.classifier)} in_;\n    ${containerName(t.classifier)} *in = &in_;\n")
      for (v <- 0 until vectors) {
        val (ports, pre, post, stmts) = gen.threadInputs(t, stateTypes)
        // a pattern varying with the byte and the vector: anything the assignments do not set (padding)
        // differs between two otherwise equal values
        body.append(s"    { unsigned char *b_ = (unsigned char *) in; for (size_t i_ = 0; i_ < sizeof in_; i_++) b_[i_] = (unsigned char) (0xA5u ^ (i_ * 31u) ^ ${v}u); }\n")
        stmts.foreach(st => body.append(s"    $st\n"))
        for ((s, ci) <- clauses) {
          expected((v, ci)) = jvm(s, Env(ports, pre, post, SMap.empty, scala.None, s.ctx.clause, F))
          body.append(s"    REPORT($v, $ci, ${preset(expected((v, ci))._1)}, ${fnName(s.label)}(&cx_, in, &r_));\n")
        }
      }
      body.append("  }\n")
    }
    // datatype invariants: a value of the datatype per vector
    for ((s, ci) <- tested.zipWithIndex if s.datatype.nonEmpty) {
      val dt = m.types.typeMap.get(st"${(s.datatype.get, "::")}".render).get
      val ct = GumboCTypes.cName(dt).value
      body.append(s"  {\n    $ct value_;\n")
      for (v <- 0 until vectors) {
        val (value, stmts) = gen.value(dt, "value_")
        body.append(s"    { unsigned char *b_ = (unsigned char *) &value_; for (size_t i_ = 0; i_ < sizeof value_; i_++) b_[i_] = (unsigned char) (0xA5u ^ (i_ * 31u) ^ ${v}u); }\n")
        stmts.foreach(st => body.append(s"    $st\n"))
        expected((v, ci)) = jvm(s, Env(SMap.empty, SMap.empty, SMap.empty, SMap.empty, scala.Some(value), s.ctx.clause, F))
        body.append(s"    REPORT($v, $ci, ${preset(expected((v, ci))._1)}, ${fnName(s.label)}(&cx_, &value_, &r_));\n")
      }
      body.append("  }\n")
    }
    val p = program(m, include, body.toString)
    assert(p.emitted == probe.emitted)
    val outcomes: SMap[Predef.String, SSet] = expected.toSeq.groupBy(e => tested(e._1._2).label)
      .map(g => g._1 -> g._2.map(e => e._2._1.fold(f => s"fail ${f.kind}", b => b.toString)).toSet)
    val sites: SMap[scala.Int, SiteInfo] = p.sites.map(x => x.id.toInt -> x).toMap
    val nanSites: SMap[scala.Int, SiteInfo] = p.nanSites.map(x => x.id.toInt -> x).toMap
    // a position by its file and full range: nodes that start together (an operation and its left
    // operand) differ, and so do equal ranges in different files
    def range(q: org.sireum.message.Position): Predef.String =
      s"${opt(q.uriOpt).map(_.value).getOrElse("?")}:${q.beginLine}:${q.beginColumn}-${q.endLine}:${q.endColumn}"
    def at(posOpt: org.sireum.Option[org.sireum.message.Position]): Predef.String = opt(posOpt).map(range).getOrElse("?")
    val results = for ((build, out) <- writeAndBuild(p, name)) yield {
      var kinds = SMap[Predef.String, scala.Int]()
      var agree = 0
      var bothFail = 0
      var zLimit = 0
      var nanSeen = 0
      var mismatches = Seq[Predef.String]()
      val lines = out.linesIterator.filter(l => l.nonEmpty && l.head.isDigit && l.count(_ == ' ') == 6).toSeq
      assert(lines.size == expected.size, s"$build: ${lines.size} results for ${expected.size} comparisons")
      for (l <- lines) {
        val Array(v, c, ok, err, site, nan, r) = l.split(' ').map(_.toLong)
        val s = tested(c.toInt)
        def mismatch(what: Predef.String): Unit = mismatches :+= s"vector $v, ${s.label}: $what"
        val (jr, jNaN, jBeyond) = expected((v.toInt, c.toInt))
        val cAt = sites.get(site.toInt).map(x => at(x.posOpt)).getOrElse("?")
        val cKind = errName.getOrElse(err.toInt, err.toString)
        if (ok == 0 && err == 2) {
          // Z_LIMIT: only where the JVM's value first left int64_t
          if (jBeyond.map(range).contains(cAt)) zLimit += 1
          else mismatch(s"C fails with Z_LIMIT at $cAt; the JVM's values left int64_t at ${jBeyond.map(range).getOrElse("no node")} (${jr.fold(f => s"it fails: ${f.what}", b => s"it gives $b")})")
        } else if (jBeyond.nonEmpty) {
          // the JVM's value left int64_t: C cannot have held it
          mismatch(s"the JVM's value left int64_t at ${range(jBeyond.get)}, C ${if (ok == 1) s"gives ${r == 1}" else s"fails with $cKind at $cAt"}")
        } else jr match {
          case scala.Left(f) =>
            if (ok == 1) mismatch(s"the JVM fails (${f.what} at ${at(f.posOpt)}), C gives ${r == 1}")
            else if (cAt != at(f.posOpt) || cKind != f.kind)
              mismatch(s"the JVM fails at ${at(f.posOpt)} with ${f.kind} (${f.what}), C at $cAt with $cKind")
            else {
              bothFail += 1
              kinds = kinds + (cKind -> (kinds.getOrElse(cKind, 0) + 1))
            }
          case scala.Right(jv) =>
            if (ok == 0) mismatch(s"C fails ($cKind at $cAt), the JVM gives $jv")
            else if ((r == 1) != jv) mismatch(s"C gives ${r == 1}, the JVM $jv")
            else agree += 1
        }
        // C's NaN site is the JVM's first observation by C's rule, and C records one whenever the JVM does
        // (after a Z_LIMIT, C stopped where the JVM went on: no NaN comparison)
        val nAt: scala.Option[Predef.String] = if (nan >= 0) scala.Some(nanSites.get(nan.toInt).map(x => at(x.posOpt)).getOrElse("?")) else scala.None
        if (ok == 0 && err == 2) {}
        else if (nAt != jNaN.map(range))
          mismatch(s"C's NaN site is ${nAt.getOrElse("none")}, the JVM's first NaN observation ${jNaN.map(range).getOrElse("none")}")
        else if (nAt.nonEmpty) nanSeen += 1
      }
      println(s"$name $build: ${lines.size} comparisons: $agree agree, $bothFail fail alike, $zLimit Z_LIMIT where the value left int64_t, $nanSeen NaN sites equal to the JVM's first observation")
      assert(mismatches.isEmpty, s"$build: ${mismatches.size} mismatches:\n${mismatches.take(40).mkString("\n")}")
      println(s"  failed alike by kind: ${kinds.toSeq.sorted.map(x => s"${x._1} ${x._2}").mkString(", ")}")
      (kinds, zLimit)
    }
    (results.head._1, results.head._2, outcomes)
  }

  "models/GumboC: every emitted clause agrees with the Slang runtime" in {
    compare(main, _ => T, "oracle-gumboc", 1L)
  }

  "models/GumboC/oracle (edge shapes): every clause emits and agrees with the Slang runtime" in {
    val all = edges.sources.map(_.label).filter(!_.startsWith("fn ")).toSet
    val p = program(edges, _ => T, "")
    assert(p.emitted == all, s"not emitted: ${(all -- p.emitted).mkString(", ")}\n${(p.normMsgs ++ p.msgs).mkString("\n")}")
    val (kinds, zLimit, outcomes) = compare(edges, _ => T, "oracle-edges", 3L)
    // every clause discriminates: it comes out both true and false (a clause that is never one of them
    // cannot catch an operation that wrongly gives it), except those whose point is a failure
    println(outcomes.toSeq.sortBy(_._1).map(o => s"  ${o._1}: ${o._2.toSeq.sorted.mkString(", ")}").mkString("\n"))
    val byDesign = SSet("assume nonWrapped", "assume quantForall", "assume quantExists")
    val oneSided = outcomes.filter(o => !byDesign.contains(o._1) && !(o._2.contains("true") && o._2.contains("false"))).keys
    assert(oneSided.isEmpty, s"clauses that are never true or never false: ${oneSided.mkString(", ")}")
    // every error kind is reached and agrees; Z_LIMIT occurs (and is skipped)
    for (k <- Seq("DIV_BY_ZERO", "TYPE_RANGE", "CONVERSION_RANGE", "INDEX_RANGE", "ABSENT_EVENT")) {
      assert(kinds.getOrElse(k, 0) > 0, s"no $k compared: $kinds")
    }
    assert(zLimit > 0, "no Z_LIMIT")
  }

  "the negative model's valid clauses agree with the Slang runtime" in {
    compare(negative, l => l == "assume aIdxState" || l.startsWith("guarantee uses") || l.startsWith("guarantee chained"),
      "oracle-gumboc-neg", 2L)
  }
}
