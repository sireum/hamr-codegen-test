package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 4d-3 (~/devel/archive/ros2-unit-testing/m1/step4/PLAN.md, check 4): the exact replay
// of failures that depend on bits sergen's JSON loses, on the codec model's generated C GUMBOX and on
// arsit's GumboX for the same model.
// Each case fills a thread's containers so that one clause fails in C on values that differ only in
// such bits (two NaNs with different payloads, a negative or signaling NaN, NaNs nested in records,
// arrays of records, arrays of arrays and an event's record, a post-state value, two Characters outside
// Unicode), for each predicate shape (CEP-Post, CEP-Pre, IEP-Post); a control case fails on ordinary
// values. In C (replay_main.c), through sergen JSON compact and pretty and CBOR exact and masked: the
// envelope is written, read back and the predicate evaluated again: the same verdict and the same clause,
// the containers equal bit for bit, the expected number of sidecar entries; the twin thread (same shapes,
// another contract) and another predicate refuse the record. On the JVM: sergen's parser reads the
// envelope (Json.Parser for its keys, the generated JSON parser for each payload in place), the payloads
// carry canonical NaNs and U+FFFD, and arsit's predicate holds: the JVM replay is inexact, as the
// non-empty sidecar says; for the control case the sidecar is empty and both sides agree. The JVM reader
// also refuses the twin's reading of a record and a record of another thread, before decoding any payload;
// the values the JVM reads are the placeholders bit for bit; no rejected record is evaluated in C.

import org.sireum._
import org.sireum.hamr.codegen.common.StringUtil
import org.sireum.hamr.codegen.common.gumboc.GumboCDesc
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.test.TestSuite

import java.nio.charset.StandardCharsets.UTF_8

class GumboCReplayTest extends TestSuite {
  import GumboCConformRun._
  import GumboCTestSupport._

  val codecDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "codec"

  val CepPre = 1
  val CepPost = 2
  val IepPost = 3

  /** a replay case: the thread (path segment), the predicate, C statements over `pre->` and `post->`, the
    * clause C reports, the number of sidecar entries sergen JSON needs (NaNs, Characters), whether the
    * JVM's verdict differs from C's (the bits are lost), the twin thread */
  case class RCase(name: Predef.String, thread: Predef.String, pred: Int, stmts: Seq[Predef.String], clause: Predef.String,
                   nans: Int, chars: Int, lost: scala.Boolean, twin: scala.Option[Predef.String] = scala.None,
                   canon: Seq[(Predef.String, Predef.String)] = Seq())

  /** the values the JVM must read as the placeholder: (`pre:` or `post:` and arsit's field path, the kind:
    * f32 / f64 canonical NaN, or U+FFFD) */
  def canonOf(c: RCase): Seq[(Predef.String, Predef.String)] = c.canon

  def nan32(lv: Predef.String, bits: Long): Predef.String = f"set32(&$lv, 0x${bits}%08xu);"
  def nan64(lv: Predef.String, bits: Long): Predef.String = f"set64(&$lv, 0x${bits}%016xu);"

  val cases: Seq[RCase] = Seq(
    RCase("two NaNs", "cp", CepPost, Seq(nan32("pre->api_f", 0x7fc00001L), nan32("pre->api_f2", 0x7fc00002L)), "nanTop", 2, 0, true, canon = Seq("pre:api_f" -> "f32", "pre:api_f2" -> "f32")),
    RCase("a canonical and a negative NaN", "cp", CepPost, Seq(nan32("pre->api_f", 0x7fc00000L), nan32("pre->api_f2", 0xffc00000L)), "nanTop", 1, 0, true, canon = Seq("pre:api_f" -> "f32", "pre:api_f2" -> "f32")),
    RCase("two signaling NaNs", "cp", CepPost, Seq(nan32("pre->api_f", 0x7f800001L), nan32("pre->api_f2", 0x7f800002L)), "nanTop", 2, 0, true, canon = Seq("pre:api_f" -> "f32", "pre:api_f2" -> "f32")),
    RCase("two Float_64 NaNs", "cp", CepPost, Seq(nan64("pre->api_g", 0x7ff8000000000001L), nan64("pre->api_g2", 0xfff8000000000000L)), "nanTop64", 2, 0, true, canon = Seq("pre:api_g" -> "f64", "pre:api_g2" -> "f64")),
    RCase("NaNs in a record and a nested record", "cp", CepPost, Seq(nan32("pre->api_r.f", 0x7fc00003L), nan32("pre->api_nst.rec.f", 0x7fc00004L)), "nanRec", 2, 0, true, canon = Seq("pre:api_r.f" -> "f32", "pre:api_nst.rec.f" -> "f32")),
    RCase("NaNs in an array of records", "cp", CepPost, Seq(nan64("pre->api_ra.elems[0].g", 0x7ff0000000000001L), nan64("pre->api_ra.elems[1].g", 0x7ff0000000000002L)), "nanRecArr", 2, 0, true, canon = Seq("pre:api_ra[0].g" -> "f64", "pre:api_ra[1].g" -> "f64")),
    RCase("NaNs in an array", "cp", CepPost, Seq(nan32("pre->api_fa.elems[0]", 0xff800001L), nan32("pre->api_fa.elems[1]", 0x7f800001L)), "nanArr", 2, 0, true, canon = Seq("pre:api_fa[0]" -> "f32", "pre:api_fa[1]" -> "f32")),
    RCase("NaNs in an array of arrays", "cp", CepPost, Seq(nan32("pre->api_faa.elems[0].elems[2]", 0x7fc0beefL), nan32("pre->api_faa.elems[1].elems[2]", 0x7fc0cafeL)), "nanArrArr", 2, 0, true, canon = Seq("pre:api_faa[0][2]" -> "f32", "pre:api_faa[1][2]" -> "f32")),
    // nanRec must hold: r.f and nst.rec.f share the bits
    RCase("a NaN in an event's record", "cp", CepPost, Seq("pre->api_er_present = true;", nan32("pre->api_er.f", 0x7fc00005L),
      nan32("pre->api_r.f", 0x7fc00006L), nan32("pre->api_nst.rec.f", 0x7fc00006L)), "nanEvent", 3, 0, true, canon = Seq("pre:api_er.f" -> "f32", "pre:api_r.f" -> "f32", "pre:api_nst.rec.f" -> "f32")),
    RCase("NaNs sent and in a state variable", "cp", CepPost, Seq(nan32("post->api_fo", 0x7fc00007L), nan32("post->post_sfa.elems[0]", 0x7fc00008L)), "nanPost", 2, 0, true, canon = Seq("post:api_fo" -> "f32", "post:sfa[0]" -> "f32")),
    RCase("two Characters outside Unicode", "cp", CepPost, Seq("pre->api_c = 0x110000u;", "pre->api_c2 = 0x110001u;"), "chars", 0, 2, true, canon = Seq("pre:api_c" -> "char", "pre:api_c2" -> "char")),
    RCase("a Character in a record", "cp", CepPost, Seq("pre->api_r.c = 0xFFFFFFFFu;", "post->post_sr.c = 0x7FFFFFFFu;"), "charRec", 0, 2, true, canon = Seq("pre:api_r.c" -> "char", "post:sr.c" -> "char")),
    RCase("NaNs before the dispatch", "cp", CepPre, Seq(nan64("pre->api_r.g", 0x7ff8000000000009L), nan64("pre->api_nst.rec.g", 0x7ff800000000000aL)), "preNan", 2, 0, true, canon = Seq("pre:api_r.g" -> "f64", "pre:api_nst.rec.g" -> "f64")),
    RCase("NaNs at initialization", "cp", IepPost, Seq(nan32("post->post_sfa.elems[0]", 0x7fc0000bL), nan32("post->post_sfa.elems[1]", 0x7fc0000cL)), "initNan", 2, 0, true, canon = Seq("post:sfa[0]" -> "f32", "post:sfa[1]" -> "f32")),
    RCase("the twin's NaNs", "ta", CepPost, Seq(nan32("pre->api_x", 0x7fc0000dL), nan32("pre->api_y", 0x7fc0000eL)), "twinEq", 2, 0, true, scala.Some("tb"), canon = Seq("pre:api_x" -> "f32", "pre:api_y" -> "f32")),
    RCase("control: ordinary values", "cp", CepPost, Seq("pre->api_f = 1.5f;", "pre->api_f2 = 2.5f;"), "nanTop", 0, 0, false))

  def unhex(h: Predef.String): Predef.String = new Predef.String(h.grouped(2).map(x => Integer.parseInt(x, 16).toByte).toArray, UTF_8)

  def san(s: Predef.String): Predef.String = StringUtil.sanitizeName(String(s)).value

  val tests = Tests {
    * - replay()
  }

  def replay(): Unit = {
    val spec = GumboCCodecTest.models.head
    val m = new GumboCModel(spec.dir, spec.pkg, spec.json)
    val g = GumboCGenTest.generate(m)
    val desc = opt(g.files0.descModel).get
    val annHashes = g.files0.codecs(0).annotationsHashes.elements.map(p => p._1.value -> p._2.value).toMap
    val slang = GumboXArsit.generate(spec.dir, spec.pkg, spec.json)
    GumboXArsit.sergen(slang)
    val classes = GumboXArsit.compile(slang)
    val arsit = GumboXArsit.load(slang, classes, spec.pkg)
    val jvm = new Jvm(arsit, m.types)

    def threadFiles(seg: Predef.String) = g.files0.threads.elements.find(_.path.elements.map(_.value).mkString(".") == s"top_impl_Instance.$seg.t").get
    def thread(seg: Predef.String) = m.symbolTable.getThreads().elements.find(_.path == threadFiles(seg).path).get
    def prefix(seg: Predef.String): Predef.String = threadFiles(seg).prefix.value
    def rootKey(seg: Predef.String, pre: scala.Boolean): Predef.String = s"top_impl_Instance.$seg.t.${if (pre) "PreState" else "PostState"}"
    def root(seg: Predef.String, pre: scala.Boolean): GumboCDesc.Desc = desc.roots.elements.find(_.key.value == rootKey(seg, pre)).get
    // arsit's names: <AADL package>.<classifier>_<path>_{Pre,Post}State_Container_PS, its GumboX object
    def base(seg: Predef.String): Predef.String = {
      val t = thread(seg)
      s"${san(t.classifier.elements.last.value)}_${t.path.elements.drop(1).map(_.value).mkString("_")}"
    }
    def aadlPkg(seg: Predef.String): Predef.String = thread(seg).classifier.elements.head.value

    // the C program
    val dir = Os.tempFix("gumboc-replay-", "")
    dir.removeAll()
    dir.mkdirAll()
    for ((n, t) <- g.files ++ GumboCCodecTest.cborSources) (dir / n).writeOver(t)
    GumboCProgram.copyRuntime(dir)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "replay_main.c").copyOverTo(dir / "replay_main.c")
    val segs = cases.flatMap(c => Seq(c.thread) ++ c.twin.toSeq).distinct
    val fills = cases.zipWithIndex.map { case (c, k) =>
      val p = prefix(c.thread)
      val call = c.pred match {
        case 1 => s"${p}_compute_CEP_Pre_Container((const ${p}_PreState_Container_PS *) pv)"
        case 2 => s"${p}_compute_CEP_Post_Container((const ${p}_PreState_Container_PS *) pv, (const ${p}_PostState_Container_PS *) qv)"
        case _ => s"${p}_initialize_IEP_Post_Container((const ${p}_PostState_Container_PS *) qv)"
      }
      // the base: zero, and cnt counted (cnt == In(cnt) + 1), so only the case's clause fails
      val counts = if (c.thread == "cp") "post->post_cnt = 1;" else ""
      s"""static void fill$k(void *pv, void *qv) {
         |  ${p}_PreState_Container_PS *pre = (${p}_PreState_Container_PS *) pv;
         |  ${p}_PostState_Container_PS *post = (${p}_PostState_Container_PS *) qv;
         |  memset(pre, 0, sizeof *pre);
         |  memset(post, 0, sizeof *post);
         |  $counts
         |  ${c.stmts.mkString("\n  ")}
         |}
         |
         |static hamr_gx_result eval$k(const void *pv, const void *qv) {
         |  (void) pv;
         |  (void) qv;
         |  return $call;
         |}""".stripMargin
    }
    val table = cases.zipWithIndex.map { case (c, k) =>
      val p = prefix(c.thread)
      val twin = c.twin.map(t => s"&${prefix(t)}_PreState_desc, &${prefix(t)}_PostState_desc").getOrElse("NULL, NULL")
      s"""  { "${c.name}", ${c.pred}u, &${p}_PreState_desc, &${p}_PostState_desc, $twin, fill$k, eval$k }"""
    }
    (dir / "replay_cases.h").writeOver(
      s"""#include <string.h>
         |${segs.map(s => s"#include \"${prefix(s)}_gumbox.h\"").mkString("\n")}
         |#include "hamr_gumbox_desc.h"
         |
         |static void set32(void *p, uint32_t b) { memcpy(p, &b, 4); }
         |static void set64(void *p, uint64_t b) { memcpy(p, &b, 8); }
         |
         |typedef struct replay_case {
         |  const char *name;
         |  uint32_t pred;
         |  const hamr_desc *pre, *post, *twin_pre, *twin_post;
         |  void (*fill)(void *, void *);
         |  hamr_gx_result (*eval)(const void *, const void *);
         |} replay_case;
         |
         |${fills.mkString("\n\n")}
         |
         |#define N_CASES ${cases.size}
         |static const replay_case cases[N_CASES] = {
         |${table.mkString(",\n")}
         |};
         |""".stripMargin)
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val srcs = (g.files ++ GumboCCodecTest.cborSources).map(_._1).filter(_.endsWith(".c")) :+ "replay_main.c"
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-O1", "-g", "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-ffp-contract=off",
      "-Wall", "-Wextra", "-Werror", "-Wno-unused-function", "-I.", "-o", "replay") ++ srcs ++ Seq("-lm", "-lpthread")).map(x => String(x)): _*))
      .at(dir).redirectErr.run()
    assert(build.ok, s"the replay program does not build:\n${build.out.value.linesIterator.take(40).mkString("\n")}")
    val run = Os.proc(ISZ[String]((dir / "replay").value)).at(dir).run()
    assert(run.ok, s"replay:\n${run.out.value.linesIterator.take(20).mkString("\n")}\n${run.err.value.linesIterator.take(20).mkString("\n")}")
    val lines = run.out.value.linesIterator.toSeq

    var failures = Seq[Predef.String]()
    def fail(s: Predef.String): Unit = failures = failures :+ s
    val codecs = Seq("sergen-compact", "sergen-pretty", "cbor", "cbor-nonan", "cbor-nochar")
    val rLines = lines.filter(_.startsWith("R "))
    if (rLines.size != cases.size * codecs.size) fail(s"${rLines.size} R lines, expected ${cases.size * codecs.size}")
    var jvmReplays = 0
    var jvmRefusals = 0
    var jvmCanon = 0
    for (l <- rLines) {
      val f = l.split(" ", 12)
      val (k, codec) = (f(1).toInt, f(2))
      val c = cases(k)
      val (ws, rs, h1, cl1, h2, cl2, eq, nraw) = (f(3), f(4), f(5), f(6), f(7), f(8), f(9), f(10).toInt)
      val text = unhex(f(11))
      val who = s"${c.name}, $codec"
      // C: the same failure before and after the replay, exactly
      if (ws != "0" || rs != "0") fail(s"$who: write $ws, read $rs")
      if (h1 != "0" || cl1 != c.clause) fail(s"$who: C gives $h1 at $cl1, expected false at ${c.clause}")
      if (h2 != h1 || cl2 != cl1) fail(s"$who: the replay gives $h2 at $cl2, the original $h1 at $cl1")
      if (eq != "1") fail(s"$who: the replayed containers differ")
      val want = codec match {
        case "sergen-compact" | "sergen-pretty" => c.nans + c.chars
        case "cbor" => 0
        case "cbor-nonan" => c.nans
        case _ => c.chars
      }
      if (nraw != want) fail(s"$who: $nraw sidecar entries, expected $want")
      // the JVM: sergen's parser reads the envelope; arsit's predicate on what JSON carries
      if (codec.startsWith("sergen")) {
        val p = c.pred
        val (pre, post, rawBits, problems) = jvmRead(arsit.loader, text, spec.pkg, aadlPkg(c.thread), base(c.thread), p, thread(c.thread).path.elements.map(_.value).mkString("."),
          if (p != IepPost) scala.Some((root(c.thread, true).rootOpt.get.rootHash.value, annHashes(rootKey(c.thread, true)))) else scala.None,
          if (p != CepPre) scala.Some((root(c.thread, false).rootOpt.get.rootHash.value, annHashes(rootKey(c.thread, false)))) else scala.None)
        for (x <- problems) fail(s"$who, JVM: $x")
        if (problems.isEmpty) {
          if (rawBits.size != nraw) fail(s"$who, JVM: ${rawBits.size} sidecar entries, C wrote $nraw")
          val module = jvm.module(Seq(aadlPkg(c.thread), s"${base(c.thread)}_GumboX"))
          val res = p match {
            case 1 => jvm.call(module, "compute_CEP_Pre_Container", Seq(pre.get))
            case 2 => jvm.call(module, "compute_CEP_Post_Container", Seq(pre.get, post.get))
            case _ => jvm.call(module, "inititialize_IEP_Post_Container", Seq(post.get))
          }
          // lost bits: the JVM sees canonical values, its verdict differs, and the sidecar says so
          val wantJvm = Ok(c.lost)
          if (res != wantJvm) fail(s"$who, JVM: arsit gives $res, expected $wantJvm")
          if (c.lost != rawBits.nonEmpty) fail(s"$who, JVM: the sidecar ${if (rawBits.isEmpty) "is empty" else "is not"}, yet the bits are ${if (c.lost) "" else "not "}lost")
          jvmReplays += 1
          // the values the JVM read: the placeholders, bit for bit (not merely an equal pair)
          for ((at, kind) <- canonOf(c)) {
            val (role, path) = (at.takeWhile(_ != ':'), at.dropWhile(_ != ':').drop(1))
            val got = jvmField(if (role == "pre") pre.get else post.get, path)
            val ok = kind match {
              case "f32" => java.lang.Float.floatToRawIntBits(got.asInstanceOf[java.lang.Float].floatValue) == 0x7fc00000
              case "f64" => java.lang.Double.doubleToRawLongBits(got.asInstanceOf[java.lang.Double].doubleValue) == 0x7ff8000000000000L
              case _ => got.asInstanceOf[java.lang.Integer].intValue == 0xFFFD
            }
            if (!ok) fail(s"$who, JVM: $at is $got, not the placeholder ($kind)")
            else jvmCanon += 1
          }
          // the sidecar's keys and bits as section 4 writes them
          for ((k, v) <- rawBits if !k.matches("(pre|post):[A-Za-z0-9_.\\[\\]]+") || !v.matches("0x([0-9a-f]{8}|[0-9a-f]{16})"))
            fail(s"$who, JVM: a sidecar entry $k : $v")
        }
        // the JVM reader refuses what C refuses: the twin's record, a tampered thread
        def refuses(t: Predef.String, seg: Predef.String, what: Predef.String): Unit = {
          val (pv, qv, _, ps) = jvmRead(arsit.loader, t, spec.pkg, aadlPkg(seg), base(seg), p, thread(seg).path.elements.map(_.value).mkString("."),
            if (p != IepPost) scala.Some((root(seg, true).rootOpt.get.rootHash.value, annHashes(rootKey(seg, true)))) else scala.None,
            if (p != CepPre) scala.Some((root(seg, false).rootOpt.get.rootHash.value, annHashes(rootKey(seg, false)))) else scala.None)
          if (ps.isEmpty) fail(s"$who, JVM: $what read")
          else if (pv.nonEmpty || qv.nonEmpty) fail(s"$who, JVM: $what refused only after decoding a payload")
          else jvmRefusals += 1
        }
        for (t <- c.twin) refuses(text, t, "the twin's reading of the record")
        val th = thread(c.thread).path.elements.map(_.value).mkString(".")
        refuses(text.replace(s"\"thread\" : \"$th\"", s"\"thread\" : \"$th.x\""), c.thread, "a record of another thread")
      }
    }
    // binding: the twin and another predicate refuse every record
    for (l <- lines.filter(x => x.startsWith("B ") || x.startsWith("P "))) {
      val f = l.split(" ", 6)
      val c = cases(f(1).toInt)
      val want = if (f(0) == "B") "another thread" else "another predicate"
      if (f(3) != "12" || !f(5).contains(want)) fail(s"${c.name}, ${f(2)}: ${if (f(0) == "B") "the twin" else "another predicate"} read the record: ${f(3)} ${f(5)}")
      if (f(4) != "0") fail(s"${c.name}, ${f(2)}: ${f(4)} predicate evaluations on a rejected record")
    }
    val nB = lines.count(_.startsWith("B "))
    val nP = lines.count(_.startsWith("P "))
    if (nB != cases.count(_.twin.nonEmpty) * codecs.size || nP != cases.size * codecs.size) fail(s"$nB twin and $nP predicate lines")
    assert(failures.isEmpty, failures.take(30).mkString("\n"))
    println(s"replay: ${cases.size} cases x ${codecs.size} codecs replayed exactly in C (same verdict, clause and bits); " +
      s"$jvmReplays JVM replays through sergen's parser (inexact where the sidecar is not empty; $jvmCanon placeholders read), " +
      s"$jvmRefusals JVM refusals before any payload; $nB twin and $nP predicate refusals with no evaluation")
    dir.removeAll()
    slang.up.removeAll()
  }

  /** A field of an arsit value by path: names (an `Option`'s value transparent) and `[i]` (an array
    * wrapper's `value` sequence); Slang's F32/F64/C come back boxed as Float/Double/Integer. */
  def jvmField(v: AnyRef, path: Predef.String): Any = {
    var cur: Any = v
    for (seg <- "[A-Za-z0-9_]+|\\[[0-9]+\\]".r.findAllIn(path)) {
      cur = cur match { case s: org.sireum.Some[_] => s.value; case x => x }
      if (seg.startsWith("[")) {
        val seq = cur.getClass.getMethod("value").invoke(cur).asInstanceOf[IS[_, _]]
        cur = seq.elements(seg.drop(1).dropRight(1).toInt)
      } else cur = cur.getClass.getMethod(seg).invoke(cur)
    }
    cur match {
      case f: F32 => java.lang.Float.valueOf(f.value)
      case f: F64 => java.lang.Double.valueOf(f.value)
      case ch: C => java.lang.Integer.valueOf(ch.value)
      case x => x
    }
  }

  /** The JVM's reader of an envelope with a sergen JSON payload: sergen's Json.Parser over the whole text
    * for the keys, the generated JSON parser (`<pkg>.JSON.Parser`, from arsit's class loader) for each
    * payload in place. Checks the header against the expected thread, predicate, and (root, annotation)
    * hashes of the containers the predicate holds; returns the containers, the sidecar, and any problem. */
  def jvmRead(loader: ClassLoader, text: Predef.String, pkg: Predef.String, aadlPkg: Predef.String, base: Predef.String, pred: Int,
              thread: Predef.String, preHashes: scala.Option[(Predef.String, Predef.String)],
              postHashes: scala.Option[(Predef.String, Predef.String)]):
  (scala.Option[AnyRef], scala.Option[AnyRef], Seq[(Predef.String, Predef.String)], Seq[Predef.String]) = {
    var problems = Seq[Predef.String]()
    def bad(s: Predef.String): Unit = problems = problems :+ s
    val gpCls = loader.loadClass(s"$pkg.JSON$$Parser")
    val ctor = gpCls.getConstructors.find(_.getParameterCount == 1).get
    val gp = ctor.newInstance((if (ctor.getParameterTypes()(0) == classOf[java.lang.String]) text else String(text)).asInstanceOf[AnyRef]).asInstanceOf[AnyRef]
    // the generated parser's Json.Parser: the test JVM's own class (the runtime is shared)
    val p = gpCls.getMethod("parser").invoke(gp).asInstanceOf[Json.Parser]
    def key(k: Predef.String): Unit = { p.parseObjectKey(String(k)); () }
    def str(): Predef.String = p.parseString().value
    def expect(k: Predef.String, want: Predef.String): Unit = { key(k); val v = str(); if (v != want) bad(s"$k: $v, expected $want") }
    def next(more: scala.Boolean): Unit = if (p.parseObjectNext() != B(more)) bad(s"a ${if (more) "missing" else "further"} key at ${p.offset}")
    val held = Seq("pre" -> preHashes, "post" -> postHashes).collect { case (n, scala.Some(h)) => (n, h) }
    p.parseObjectBegin()
    key("envelope")
    if (p.parseZ() != Z(1)) bad("the envelope version")
    next(true)
    key("codec")
    p.parseObjectBegin()
    expect("id", "sergen-json")
    next(true)
    key("version")
    if (p.parseZ() != Z(1)) bad("the codec version")
    next(true)
    key("annotations")
    p.parseObjectBegin()
    for (((n, h), i) <- held.zipWithIndex) { expect(n, h._2); next(i < held.size - 1) }
    next(false) // the codec's end
    next(true)
    expect("thread", thread)
    next(true)
    expect("predicate", pred match { case 1 => "CEP-Pre"; case 2 => "CEP-Post"; case _ => "IEP-Post" })
    next(true)
    key("schema")
    p.parseObjectBegin()
    for (((n, h), i) <- held.zipWithIndex) { expect(n, h._1); next(i < held.size - 1) }
    next(true)
    // the header binds the record: nothing is decoded unless all of it matched
    if (problems.nonEmpty || p.errorOpt.nonEmpty)
      return (scala.None, scala.None, Seq(), problems ++ (if (p.errorOpt.nonEmpty) Seq(s"sergen's parser: ${p.errorOpt.get}") else Seq()))
    var values = scala.collection.immutable.Map[Predef.String, AnyRef]()
    for ((n, _) <- held) {
      key(n)
      val parse = gpCls.getMethod(s"parse$aadlPkg${base}_${if (n == "pre") "PreState" else "PostState"}_Container_PS")
      values = values + (n -> parse.invoke(gp))
      next(true)
    }
    key("rawBits")
    var raw = Seq[(Predef.String, Predef.String)]()
    if (p.parseObjectBegin()) {
      var more = true
      while (more && p.errorOpt.isEmpty) {
        val k = p.parseObjectKeys(ISZ[String]()).value
        raw = raw :+ (k -> str())
        more = p.parseObjectNext()
      }
    }
    next(false) // the envelope's end
    p.parseWhitespace()
    if (p.errorOpt.nonEmpty) bad(s"sergen's parser: ${p.errorOpt.get}")
    else if (p.offset != p.input.size) bad(s"input after the envelope at ${p.offset}")
    (values.get("pre"), values.get("post"), raw, problems)
  }
}
