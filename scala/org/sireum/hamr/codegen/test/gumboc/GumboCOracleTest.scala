package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b-4: every emitted clause of the GumboC models, run in C (three builds) and by the
// JVM oracle (GumboCOracle: the resolved Slang AST evaluated with the Slang runtime) on the same
// generated inputs, compared vector by vector:
// - both succeed: the same Boolean, or else C recorded a NaN site (the NaN-site property);
// - the JVM fails: C fails too, at a site whose position is the JVM's failing node (first error);
// - C fails with Z_LIMIT: C cannot hold a value Slang has; skipped and counted;
// - C fails otherwise and the JVM does not: a mismatch.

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
class GumboCGen(seed: Long, stringCapacity: Int, literals: Seq[scala.BigInt]) {
  import GumboCOracle._

  val rnd = new scala.util.Random(seed)

  def pick[T](edges: Seq[T], random: => T): T = if (rnd.nextInt(3) == 0) random else edges(rnd.nextInt(edges.size))

  /** the type's bounds and their neighbours, and small values around the usual array dimensions and
    * powers of two (an index one past an array's end is then frequent) */
  def intEdges(lo: scala.BigInt, hi: scala.BigInt): Seq[scala.BigInt] =
    (Seq(lo, lo + 1, hi - 1, hi) ++ (-2 to 8).map(scala.BigInt(_)) ++
      Seq(15, 16, 31, 32, 63, 64, 127, 128).map(scala.BigInt(_)) ++ literals.flatMap(l => Seq(l - 1, l, l + 1)))
      .filter(v => lo <= v && v <= hi).distinct

  def randomInt(lo: scala.BigInt, hi: scala.BigInt): scala.BigInt =
    if (rnd.nextBoolean()) lo + (scala.BigInt(hi.bitLength + 1, rnd) mod (hi - lo + 1))
    else (scala.BigInt(rnd.nextInt(201) - 100)).max(lo).min(hi)

  val f32Edges: Seq[Long] = Seq(0x00000000L, 0x80000000L, 0x3f800000L, 0xbf800000L, 0x7f800000L, 0xff800000L,
    0x7fc00000L, 0x7fc00001L, 0xffc00000L, 0x7f800001L, 0x7fa00000L, 0x00000001L, 0x007fffffL, 0x7f7fffffL)
  val f64Edges: Seq[scala.BigInt] = Seq("0", "8000000000000000", "3ff0000000000000", "bff0000000000000", "7ff0000000000000",
    "fff0000000000000", "7ff8000000000000", "7ff8000000000001", "7ff0000000000001", "7ff4000000000000", "0000000000000001",
    "7fefffffffffffff").map(h => scala.BigInt(h, 16))
  val charEdges: Seq[Long] = Seq(0L, 0x41L, 0x61L, 0x7FL, 0x80L, 0xFFL, 0xFFFFL, 0x10FFFFL, 0x110000L, 0x7FFFFFFFL, 0x80000000L, 0xFFFFFFFFL)
  val strings: Seq[Predef.String] = Seq("", "a", "ab", "héllo", "\u0000", "x" * 8, "€", "😀")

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
      val s = pick(strings.filter(_.getBytes("UTF-8").length <= stringCapacity), "")
      val bytes = s.getBytes("UTF-8")
      (String(s), Seq(s"$lv.len = ${bytes.length}u;") ++ bytes.indices.map(i => s"$lv.bytes[$i] = ${bytes(i) & 0xFF};"))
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

  /** a thread's inputs: its ports (event ports present at random) and its state before and after */
  def threadInputs(t: AadlThread, stateTypes: Seq[(Predef.String, AadlType)]): (SMap[Predef.String, PortV], SMap[Predef.String, Any], SMap[Predef.String, Any], Seq[Predef.String]) = {
    var ports = SMap[Predef.String, PortV]()
    var stmts = Seq[Predef.String]()
    for (p <- t.getPorts().elements) {
      val f = s"in->${if (p.direction == Direction.In) "api" else "out"}_${GumboCTypes.fieldName(p.identifier).value}"
      p match {
        case d: AadlDataPort =>
          val (v, s) = value(d.aadlType, f)
          ports = ports + (p.identifier.value -> PortV(F, scala.Some(v)))
          stmts = stmts ++ s
        case d: AadlEventDataPort =>
          val present = rnd.nextBoolean()
          val (v, s) = value(d.aadlType, f)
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
      val (v0, s0) = value(ty, s"in->pre_$f")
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
    * from the first build, how often each error kind failed alike, and how many results were Z_LIMIT. */
  def compare(m: GumboCModel, include: Predef.String => scala.Boolean, name: Predef.String, seed: Long): (SMap[Predef.String, scala.Int], scala.Int) = {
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
    val gen = new GumboCGen(seed, capacity, literals)
    // per (vector, clause index): the JVM's outcome
    val expected = scala.collection.mutable.Map[(scala.Int, scala.Int), scala.Either[Fail, scala.Boolean]]()
    val body = new scala.StringBuilder
    body.append(
      """  hamr_gx_ctx cx_; bool r_; bool ok_;
        |#define REPORT(v, c, call) do { hamr_gx_init(&cx_); r_ = false; ok_ = (call); \
        |  printf("%d %d %d %u %u %d %d\n", (v), (c), ok_ ? 1 : 0, (unsigned) cx_.error, (unsigned) cx_.site, (int) cx_.nan_site, r_ ? 1 : 0); } while (0)
        |""".stripMargin)
    def jvm(s: m.Source, env: Env): scala.Either[Fail, scala.Boolean] =
      try scala.Right(oracle.eval(s.src, env, s.ctx).asInstanceOf[B].value) catch { case f: Fail => scala.Left(f) }
    // threads: one container, every vector, every clause of the thread
    for (t <- tested.flatMap(_.thread).distinctBy(_.path)) {
      val clauses = tested.zipWithIndex.filter(_._1.thread.exists(_.path == t.path))
      val g = m.gcl(t.path).get
      val stateTypes = g.annex.state.elements.map(v => v.name.value -> m.types.typeMap.get(v.classifier).get)
      body.append(s"  {\n    ${containerName(t.classifier)} in_;\n    ${containerName(t.classifier)} *in = &in_;\n")
      for (v <- 0 until vectors) {
        val (ports, pre, post, stmts) = gen.threadInputs(t, stateTypes)
        body.append(s"    memset(in, 0, sizeof in_);\n")
        stmts.foreach(st => body.append(s"    $st\n"))
        for ((s, ci) <- clauses) {
          expected((v, ci)) = jvm(s, Env(ports, pre, post, SMap.empty, scala.None, s.ctx.clause, F))
          body.append(s"    REPORT($v, $ci, ${fnName(s.label)}(&cx_, in, &r_));\n")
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
        body.append(s"    memset(&value_, 0, sizeof value_);\n")
        stmts.foreach(st => body.append(s"    $st\n"))
        expected((v, ci)) = jvm(s, Env(SMap.empty, SMap.empty, SMap.empty, SMap.empty, scala.Some(value), s.ctx.clause, F))
        body.append(s"    REPORT($v, $ci, ${fnName(s.label)}(&cx_, &value_, &r_));\n")
      }
      body.append("  }\n")
    }
    val p = program(m, include, body.toString)
    assert(p.emitted == probe.emitted)
    val sites: SMap[scala.Int, SiteInfo] = p.sites.map(x => x.id.toInt -> x).toMap
    def at(posOpt: org.sireum.Option[org.sireum.message.Position]): Predef.String =
      opt(posOpt).map(q => s"${q.beginLine}:${q.beginColumn}").getOrElse("?")
    val results = for ((build, out) <- writeAndBuild(p, name)) yield {
      var kinds = SMap[Predef.String, scala.Int]()
      var agree = 0
      var bothFail = 0
      var zLimit = 0
      var nanExplained = 0
      var mismatches = Seq[Predef.String]()
      val lines = out.linesIterator.filter(l => l.nonEmpty && l.head.isDigit && l.count(_ == ' ') == 6).toSeq
      assert(lines.size == expected.size, s"$build: ${lines.size} results for ${expected.size} comparisons")
      for (l <- lines) {
        val Array(v, c, ok, err, site, nan, r) = l.split(' ').map(_.toLong)
        val s = tested(c.toInt)
        def mismatch(what: Predef.String): Unit = mismatches :+= s"vector $v, ${s.label}: $what"
        expected((v.toInt, c.toInt)) match {
          case _ if ok == 0 && err == 2 => zLimit += 1
          case scala.Left(f) =>
            if (ok == 1) mismatch(s"the JVM fails (${f.what} at ${at(f.posOpt)}), C gives ${r == 1}")
            else {
              val cAt = sites.get(site.toInt).map(x => at(x.posOpt)).getOrElse("?")
              val cKind = errName.getOrElse(err.toInt, err.toString)
              if (cAt != at(f.posOpt) || cKind != f.kind)
                mismatch(s"the JVM fails at ${at(f.posOpt)} with ${f.kind} (${f.what}), C at $cAt with $cKind")
              else {
                bothFail += 1
                val k = errName.getOrElse(err.toInt, err.toString)
                kinds = kinds + (k -> (kinds.getOrElse(k, 0) + 1))
              }
            }
          case scala.Right(jv) =>
            if (ok == 0) mismatch(s"C fails (${errName.getOrElse(err.toInt, err.toString)} at ${sites.get(site.toInt).map(x => at(x.posOpt)).getOrElse("?")}), the JVM gives $jv")
            else if ((r == 1) == jv) agree += 1
            else if (nan >= 0) nanExplained += 1
            else mismatch(s"C gives ${r == 1}, the JVM $jv, no NaN site")
        }
      }
      println(s"$name $build: ${lines.size} comparisons: $agree agree, $bothFail fail alike, $nanExplained differ at a NaN site, $zLimit Z_LIMIT")
      assert(mismatches.isEmpty, s"$build: ${mismatches.size} mismatches:\n${mismatches.take(40).mkString("\n")}")
      println(s"  failed alike by kind: ${kinds.toSeq.sorted.map(x => s"${x._1} ${x._2}").mkString(", ")}")
      (kinds, zLimit)
    }
    results.head
  }

  "models/GumboC: every emitted clause agrees with the Slang runtime" in {
    compare(main, _ => T, "oracle-gumboc", 1L)
  }

  "models/GumboC/oracle (edge shapes): every clause emits and agrees with the Slang runtime" in {
    val all = edges.sources.map(_.label).filter(!_.startsWith("fn ")).toSet
    val p = program(edges, _ => T, "")
    assert(p.emitted == all, s"not emitted: ${(all -- p.emitted).mkString(", ")}\n${(p.normMsgs ++ p.msgs).mkString("\n")}")
    val (kinds, zLimit) = compare(edges, _ => T, "oracle-edges", 3L)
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
