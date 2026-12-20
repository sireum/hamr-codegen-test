package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 4c (~/devel/archive/ros2-unit-testing/m1/step4/PLAN.md, check 3): the C codec's
// sergen JSON backend against sergen's own JSON.scala for arsit's project, on the JVM, over step 3's
// vectors (every container of every thread with a C GUMBOX):
// - JVM -> C: sergen prints each container compact and pretty; C decodes the text (an exact-length
//   span) to the vector made canonical (NaNs canonical, Characters outside Unicode U+FFFD: what
//   sergen's JSON can carry);
// - C -> JVM: C encodes each container (raw: NaN payloads, Characters outside Unicode, absent
//   events' garbage); sergen's parser reads both texts to the canonical vector's container (Slang
//   equality: floats by bits);
// - text: C's text equals sergen's, compact and pretty (line ends normalized), with float tokens
//   compared by value (C writes 9/17 digits, Java the shortest);
// - acceptance: for mutants of C's texts, whatever C accepts, sergen accepts with the same value;
// - 4a's table (codec model): each input sergen accepts and C rejects, asserted both ways.

import org.sireum._
import org.sireum.hamr.codegen.common.symbols.AadlThread
import org.sireum.hamr.codegen.common.types.AadlType
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.test.TestSuite

import java.nio.charset.StandardCharsets.UTF_8

class GumboCCodecConformTest extends TestSuite {
  import GumboCConformRun._
  import GumboCOracle._
  import GumboCTestSupport._

  val gumboC: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"
  val gumboTest: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboTest"

  /** vectors per thread */
  val nVectors: Int = 12

  def hex(b: Array[Byte]): Predef.String = if (b.isEmpty) "-" else b.map(x => f"${x & 0xff}%02x").mkString

  /** hex to text, strictly: invalid UTF-8 from C is an error, never a silent U+FFFD */
  def unhex(h: Predef.String): Predef.String =
    if (h == "-") ""
    else UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
      .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
      .decode(java.nio.ByteBuffer.wrap(h.grouped(2).map(x => Integer.parseInt(x, 16).toByte).toArray)).toString

  /** a value as sergen's JSON carries it: NaNs canonical, Characters outside Unicode U+FFFD */
  def canonical(x: Any): Any = x match {
    case c: C if c.value < 0 || c.value > 0x10FFFF => C(0xFFFD)
    case f: F32 if java.lang.Float.isNaN(f.value) => F32(java.lang.Float.intBitsToFloat(0x7fc00000))
    case f: F64 if java.lang.Double.isNaN(f.value) => F64(java.lang.Double.longBitsToDouble(0x7ff8000000000000L))
    case r: Rec => r.copy(fields = r.fields.map { case (k, y) => k -> canonical(y) })
    case a: Arr => a.copy(elems = a.elems.map(canonical))
    case y => y
  }

  def canonicalVec(v: Vec): Vec = v.copy(ports = v.ports.map { case (k, (p, y)) => k -> (p, y.map(canonical)) },
    pre = v.pre.map { case (k, y) => k -> canonical(y) }, post = v.post.map { case (k, y) => k -> canonical(y) })

  /** JSON string literals, and number tokens (outside strings) */
  val token: scala.util.matching.Regex =
    "\"(?:[^\"\\\\]|\\\\.)*\"|-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?|NaN|-?Infinity".r

  /** Whether two texts are equal but for float tokens equal by value, if not, where. Strings and
    * everything between tokens compare exactly; two integer-looking tokens (an integer field: a
    * float always has "." or "E" in Java's text) exactly; otherwise the tokens must be the same F64,
    * or, when both have at most 9 significant digits (an F32 field's text in both printers), the same
    * F32 that is not an overflow to infinity. */
  def textDiff(c: Predef.String, s: Predef.String): scala.Option[Predef.String] = {
    def split(t: Predef.String): (Seq[Predef.String], Seq[Predef.String]) = {
      val ms = token.findAllMatchIn(t).toSeq
      val seps = (Seq(0) ++ ms.map(_.end)).zip(ms.map(_.start) :+ t.length).map { case (a, b) => t.substring(a, b) }
      (seps, ms.map(_.matched))
    }
    def isInt(x: Predef.String): scala.Boolean = x.matches("-?(0|[1-9][0-9]*)")
    def digits(x: Predef.String): Int = x.takeWhile(ch => ch != 'e' && ch != 'E').filter(_.isDigit).dropWhile(_ == '0').length
    def same(a: Predef.String, b: Predef.String): scala.Boolean =
      if (a == b) true
      else if (a.startsWith("\"") || b.startsWith("\"") || (isInt(a) && isInt(b)) || a.contains("N") || b.contains("N") || a.contains("I") || b.contains("I")) false
      else {
        val (fa, fb) = (java.lang.Float.parseFloat(a), java.lang.Float.parseFloat(b))
        java.lang.Double.doubleToRawLongBits(java.lang.Double.parseDouble(a)) == java.lang.Double.doubleToRawLongBits(java.lang.Double.parseDouble(b)) ||
          (digits(a) <= 9 && digits(b) <= 9 && !fa.isInfinite && java.lang.Float.floatToRawIntBits(fa) == java.lang.Float.floatToRawIntBits(fb))
      }
    val (cs, cn) = split(c)
    val (ss, sn) = split(s)
    if (cs != ss) {
      val i = cs.zip(ss).indexWhere(p => p._1 != p._2)
      scala.Some(s"text differs near ${if (i >= 0) s"'${cs(i).take(80)}' / '${ss(i).take(80)}'" else s"(${cs.size} / ${ss.size} parts)"}")
    } else {
      val i = cn.zip(sn).indexWhere(p => !same(p._1, p._2))
      if (i >= 0) scala.Some(s"token ${cn(i).take(80)} / ${sn(i).take(80)}") else scala.None
    }
  }

  case class Spec(name: Predef.String, dir: Os.Path, pkg: Predef.String, json: Predef.String = "top_impl_Instance.json")

  /** one case: a thread's vector */
  case class Case(thread: AadlThread, prefix: Predef.String, states: Seq[(Predef.String, AadlType)], vec: Vec)

  def conform(spec: Spec, seed: Long): Unit = {
    val m = new GumboCModel(spec.dir, spec.pkg, spec.json)
    val g = GumboCGenTest.generate(m)
    val slang = GumboXArsit.generate(spec.dir, spec.pkg, spec.json)
    val sergenRun = GumboXArsit.sergen(slang)
    val classes = GumboXArsit.compile(slang)
    val arsit = GumboXArsit.load(slang, classes, spec.pkg)
    val jvm = new Jvm(arsit, m.types)
    val params = GumboXArsit.classParams(slang / "src" / "main")
    val jsonMod = arsit.loader.loadClass(s"${spec.pkg}.JSON$$").getField("MODULE$").get(null)
    val jsonMethods = jsonMod.getClass.getMethods.toSeq
    def from(simple: Predef.String): java.lang.reflect.Method =
      jsonMethods.find(x => x.getName == s"from$simple" && x.getParameterCount == 2).getOrElse(sys.error(s"no JSON.from$simple"))
    def to(simple: Predef.String): java.lang.reflect.Method =
      jsonMethods.find(x => x.getName == s"to$simple" && x.getParameterCount == 1).getOrElse(sys.error(s"no JSON.to$simple"))
    def print(o: AnyRef, simple: Predef.String, compact: scala.Boolean): Predef.String =
      from(simple).invoke(jsonMod, o, java.lang.Boolean.valueOf(compact)).toString
    /** sergen's parse: the value, or why it was rejected */
    def parse(s: Predef.String, simple: Predef.String): scala.Either[Predef.String, AnyRef] =
      try {
        val e = to(simple).invoke(jsonMod, s).asInstanceOf[Either[AnyRef, AnyRef]] // (a java.lang.String)
        if (e.isLeft) scala.Right(e.left) else scala.Left(s"rejected: ${e.right}")
      } catch { case t: java.lang.reflect.InvocationTargetException => scala.Left(s"throws ${t.getCause}") }

    // the cases: every thread with a C GUMBOX, step 3's vectors
    val cases: Seq[Case] = for (tf <- g.files0.threads.elements; thread = m.symbolTable.getThreads().elements.find(_.path == tf.path).get;
                                states = m.gcl(thread.path).toSeq.flatMap(_.annex.state.elements.map(v => v.name.value -> m.types.typeMap.get(v.classifier).get));
                                v <- vectors(new GumboCGen(seed + tf.prefix.value.hashCode, g.files0.stringCapacity.toInt, Seq(), Seq()), thread, states, nVectors))
      yield Case(thread, tf.prefix.value, states, v)
    def names(c: Case, role: Int): (Predef.String, Predef.String) = {
      // arsit's componentSingletonType: the classifier's last segment sanitized (`.impl` -> `_impl`)
      val base = s"${org.sireum.hamr.codegen.common.StringUtil.sanitizeName(c.thread.classifier.elements.last).value}_${c.thread.path.elements.drop(1).map(_.value).mkString("_")}"
      val aadlPkg = c.thread.classifier.elements.head.value
      val name = s"${base}_${if (role == 0) "PreState" else "PostState"}_Container_PS"
      (name, s"$aadlPkg$name")
    }
    def container(c: Case, role: Int, v: Vec): AnyRef = {
      val (name, _) = names(c, role)
      jvm.container(name, c.thread.classifier.elements.head.value, params(name), v, c.thread, c.states)
    }

    // the C program: its generated cases (fill functions from each vector's statements)
    val dir = Os.tempFix(s"gumboc-codec-conform-${spec.name}-", "")
    dir.removeAll()
    dir.mkdirAll()
    for ((n, t) <- g.files) (dir / n).writeOver(t)
    GumboCProgram.copyRuntime(dir)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "conform_codec_main.c").copyOverTo(dir / "conform_codec_main.c")
    val fills = cases.zipWithIndex.map { case (c, k) =>
      val p = c.prefix
      s"""static void fill$k(void *pv, void *qv) {
         |  ${p}_PreState_Container_PS *pp = (${p}_PreState_Container_PS *) pv, pres_s;
         |  ${p}_PostState_Container_PS *qq = (${p}_PostState_Container_PS *) qv, posts_s;
         |  memset(&pres_s, 0, sizeof pres_s);
         |  memset(&posts_s, 0, sizeof posts_s);
         |#define pre (*pp)
         |#define post (*qq)
         |#define pres pres_s
         |#define posts posts_s
         |  ${c.vec.stmts.mkString("\n  ")}
         |#undef pre
         |#undef post
         |#undef pres
         |#undef posts
         |}""".stripMargin
    }
    val table = cases.zipWithIndex.map { case (c, k) => s"  { &${c.prefix}_PreState_desc, &${c.prefix}_PostState_desc, fill$k }" }
    (dir / "codec_conform_cases.h").writeOver(
      s"""#include <string.h>
         |${g.files0.threads.elements.map(t => s"#include \"${t.prefix}_gumbox.h\"").mkString("\n")}
         |#include "hamr_gumbox_desc.h"
         |
         |${fills.mkString("\n\n")}
         |
         |#define N_CASES ${cases.size}
         |static const struct { const hamr_desc *pre; const hamr_desc *post; void (*fill)(void *, void *); } cases[N_CASES] = {
         |${table.mkString(",\n")}
         |};
         |""".stripMargin)
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val srcs = g.files.map(_._1).filter(_.endsWith(".c")) :+ "conform_codec_main.c"
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-O1", "-g", "-fsanitize=address,undefined", "-fno-sanitize-recover=all",
      "-Wno-unused-function", "-I.", "-o", "conform") ++ srcs ++ Seq("-lm")).map(x => String(x)): _*)).at(dir).redirectErr.run()
    assert(build.ok, s"${spec.name}: the C program does not build:\n${build.out.value.linesIterator.take(40).mkString("\n")}")
    def runC(args: Predef.String*): Unit = {
      val r = Os.proc(ISZ[String](((dir / "conform").value.value +: args).map(String(_)): _*)).at(dir).redirectErr.run()
      assert(r.ok, s"${spec.name}: conform ${args.head}:\n${r.out.value.linesIterator.take(40).mkString("\n")}")
    }

    var failures = Seq[Predef.String]()
    def fail(s: Predef.String): Unit = if (failures.size < 30) failures = failures :+ s

    // C -> JVM, and the texts
    runC("enc", "enc.txt")
    val encoded: scala.collection.immutable.Map[(Int, Int), (Predef.String, Predef.String)] =
      (dir / "enc.txt").read.value.linesIterator.map { l => val p = l.split(' '); (p(0).toInt, p(1).toInt) -> (unhex(p(2)), unhex(p(3))) }.toMap
    var decInput = Seq[Predef.String]()
    var cToJvm = 0
    var texts = 0
    for ((c, k) <- cases.zipWithIndex; role <- Seq(0, 1)) {
      val (_, simple) = names(c, role)
      val want = container(c, role, canonicalVec(c.vec))
      val (cc, cp) = encoded((k, role))
      for ((t, layout) <- Seq(cc -> "compact", cp -> "pretty")) parse(t, simple) match {
        case scala.Right(v) => if (v != want) fail(s"C -> JVM, case $k role $role $layout: sergen reads another value from\n$t") else cToJvm += 1
        case scala.Left(why) => fail(s"C -> JVM, case $k role $role $layout: sergen $why on\n$t")
      }
      val sc = print(want, simple, true)
      val sp = print(want, simple, false).replace("\r\n", "\n")
      for ((cText, sText, layout) <- Seq((cc, sc, "compact"), (cp, sp, "pretty"))) textDiff(cText, sText) match {
        case scala.Some(d) => fail(s"text, case $k role $role $layout: $d\nC:      ${cText.take(300)}\nsergen: ${sText.take(300)}")
        case _ => texts += 1
      }
      // JVM -> C: sergen's texts, decoded by C
      decInput = decInput :+ s"$k $role ${hex(sc.getBytes(UTF_8))}" :+ s"$k $role ${hex(sp.getBytes(UTF_8))}"
    }
    (dir / "dec-in.txt").writeOver(decInput.map(_ + "\n").mkString)
    runC("dec", "dec-in.txt", "dec-out.txt")
    var jvmToC = 0
    val decOut = (dir / "dec-out.txt").read.value.linesIterator.toSeq
    assert(decOut.size == decInput.size, s"${spec.name}: dec answered ${decOut.size} of ${decInput.size} lines")
    for (l <- decOut) {
      val p = l.split(" ", 6)
      if (p(2) != "0" || p(3) != "1") fail(s"JVM -> C, case ${p(0)} role ${p(1)}: status ${p(2)}, equal ${p(3)}, at ${p(4)}: ${p(5)}")
      else jvmToC += 1
    }

    // acceptance: mutants of C's compact texts; whatever C accepts, sergen accepts with the same value
    val rnd = new scala.util.Random(seed)
    val pool = "{}[],:\" \t\n\\-+.eE019NIaux/".toCharArray
    var mutants = Seq[(Int, Int, Predef.String)]()
    for ((c, k) <- cases.zipWithIndex if k % 3 == 0; role <- Seq(0, 1); _ <- 0 until 30) {
      val t = encoded((k, role))._1
      val at = rnd.nextInt(t.length)
      val ch = pool(rnd.nextInt(pool.length))
      val mt = rnd.nextInt(3) match {
        case 0 => t.substring(0, at) + ch + t.substring(at + 1)
        case 1 => t.substring(0, at) + ch + t.substring(at)
        case _ => t.substring(0, at) + t.substring(at + 1)
      }
      mutants = mutants :+ ((k, role, mt))
    }
    (dir / "acc-in.txt").writeOver(mutants.zipWithIndex.map { case ((k, role, t), n) => s"$n $k $role ${hex(t.getBytes(UTF_8))}\n" }.mkString)
    runC("acc", "acc-in.txt", "acc-out.txt")
    var accepted = 0
    val accOut = (dir / "acc-out.txt").read.value.linesIterator.toSeq
    assert(accOut.size == mutants.size, s"${spec.name}: acc answered ${accOut.size} of ${mutants.size} mutants")
    for (l <- accOut) {
      val p = l.split(' ')
      if (p(1) == "ENCERR") fail(s"acceptance: C accepts mutant ${p(0)} but its writer refuses the value: ${mutants(p(0).toInt)._3}")
      else if (p(1) == "OK") {
        val (k, role, t) = mutants(p(0).toInt)
        val (_, simple) = names(cases(k), role)
        (parse(t, simple), parse(unhex(p(2)), simple)) match {
          case (scala.Right(a), scala.Right(b)) => if (a != b) fail(s"acceptance: C and sergen read different values from\n$t") else accepted += 1
          case (scala.Left(why), _) => fail(s"acceptance: C accepts, sergen $why on\n$t")
          case (_, scala.Left(why)) => fail(s"acceptance: sergen $why on C's re-encoding of\n$t")
        }
      }
    }

    // 4a's table: accepted by sergen, rejected by C (the codec model's cod_t pre-state container)
    var table4a = 0
    var nVariants = 0
    if (spec.name == "codec") {
      val k = cases.indexWhere(c => c.thread.path.elements.map(_.value).mkString(".") == "top_impl_Instance.cp.t")
      val c = cases(k)
      val (_, simple) = names(c, 0)
      val base = print(container(c, 0, canonicalVec(c.vec)), simple, true)
      def sub(re: Predef.String, to: Predef.String): Predef.String = {
        val mm = re.r.findFirstMatchIn(base).getOrElse(sys.error(s"no $re in $base"))
        base.substring(0, mm.start(1)) + to + base.substring(mm.end(1))
      }
      val SYNTAX = 1; val FIELD = 3; val RANGE = 4; val STRING = 5; val LENGTH = 6
      val rows: Seq[(Predef.String, Predef.String, Int)] = Seq(
        ("an integer outside its type (128 for an Integer_8)", sub("\"api_vi8\" : (-?[0-9]+)", "128"), RANGE),
        ("an integer outside its type (2^64 for an Unsigned_64)", sub("\"api_vu64\" : (-?[0-9]+)", "18446744073709551616"), RANGE),
        ("an integer outside its type (-1 for an Unsigned_8)", sub("\"api_vu8\" : (-?[0-9]+)", "-1"), RANGE),
        ("a short array", sub("\"GumboCCodec.FArr\",\"value\" : (\\[[^\\]]*\\])", "[1.0, 2.0]"), LENGTH),
        ("a String over capacity", sub("\"api_txt\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"" + "x" * (g.files0.stringCapacity.toInt + 1) + "\""), STRING),
        ("a lone surrogate in a String", sub("\"api_txt\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"a\\uD800b\""), STRING),
        ("a raw control character in a String", sub("\"api_txt\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"a\u0001b\""), STRING),
        ("} for , after a field", sub("(,)\"api_b\"", "}"), FIELD),
        ("a float written 1.", sub("\"api_f\" : ([^,]+),", "1."), SYNTAX),
        ("a float written -.5", sub("\"api_f\" : ([^,]+),", "-.5"), SYNTAX),
        ("a float written 1.e5", sub("\"api_f\" : ([^,]+),", "1.e5"), SYNTAX),
        ("-0 as an integer", sub("\"api_vi8\" : (-?[0-9]+)", "-0"), SYNTAX),
        ("an escaped key", sub("\"(api_b)\"", "api_\\u0062"), FIELD),
        ("an escaped tag", sub("\"type\" : \"(GumboCCodec\\.cod_t)", "GumboCCodec.cod_\\u0074"), 2),
        ("2^63 for an Integer_64", sub("\"api_vi64\" : (-?[0-9]+)", "9223372036854775808"), RANGE),
        ("-2^63-1 for an Integer_64", sub("\"api_vi64\" : (-?[0-9]+)", "-9223372036854775809"), RANGE),
        ("a 30-digit integer", sub("\"api_vi64\" : (-?[0-9]+)", "123456789012345678901234567890"), RANGE),
        ("-1 for an Unsigned_64", sub("\"api_vu64\" : (-?[0-9]+)", "-1"), RANGE),
        ("an empty array", sub("\"GumboCCodec.FArr\",\"value\" : (\\[[^\\]]*\\])", "[]"), LENGTH),
        ("a low then a high surrogate in a String", sub("\"api_txt\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\\uDE00\\uD83D\""), STRING),
        ("a raw control character in a Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\u0001\""), STRING),
        ("a trailing , at the end of input", base.dropRight(1) + ",", FIELD),
        // (",," after a field, which 4a's record listed here, is rejected by sergen too: not in this table)
        ("{} before \"type\"", "{}" + base.drop(1).dropWhile(_ == ' '), SYNTAX),
        ("a float written -.5e3", sub("\"api_f\" : ([^,]+),", "-.5e3"), SYNTAX))
      // (an escaped enum name is read as its characters by both: among the valid variants below)
      val rowsIn = rows.zipWithIndex.map { case ((_, t, _), n) => s"$n $k 0 ${hex(t.getBytes(UTF_8))}\n" }
      (dir / "table-in.txt").writeOver(rowsIn.mkString)
      runC("acc", "table-in.txt", "table-out.txt")
      for (l <- (dir / "table-out.txt").read.value.linesIterator) {
        val p = l.split(' ')
        val (what, t, status) = rows(p(0).toInt)
        if (p(1) != "ERR" || p(2).toInt != status) fail(s"4a table, $what: C gives ${p.drop(1).mkString(" ")}, expected ERR $status")
        else parse(t, simple) match {
          case scala.Right(_) => table4a += 1
          case scala.Left(why) => fail(s"4a table, $what: sergen $why")
        }
      }
      assert(table4a == rows.size || failures.nonEmpty, s"4a table: $table4a of ${rows.size}")

      // input C accepts but never writes, through both readers: the same value
      val pretty = print(container(c, 0, canonicalVec(c.vec)), simple, false)
      val variants: Seq[(Predef.String, Predef.String)] = Seq(
        ("raw UTF-8 and escapes in a String", sub("\"api_txt\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"é ÿ € 😀 \\u0041\\/ / \\u00e9\\u00ff\"")),
        ("a raw supplementary Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"😀\"")),
        ("a raw 2-byte Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"é\"")),
        ("a raw 3-byte Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"€\"")),
        ("a lower-case escape Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\\u00ff\"")),
        ("an escaped pair Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\\uD83D\\uDE00\"")),
        ("a lone low surrogate Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\\uDC00\"")),
        ("an escaped ASCII Character", sub("\"api_c\" : (\"(?:[^\"\\\\]|\\\\.)*\")", "\"\\u0041\"")),
        ("pretty text with CRLF", pretty.replace("\r\n", "\n").replace("\n", "\r\n")),
        ("pretty text with tabs", pretty.replace("  ", "\t")),
        ("whitespace before : and ,", base.replace("\" : ", "\"\t :\r\n ").replace(",\"", " \t,\"")),
        ("a float written 1E+5", sub("\"api_f\" : ([^,]+),", "1E+5")),
        ("a float written 1e5", sub("\"api_f\" : ([^,]+),", "1e5")),
        ("a float written -0.0", sub("\"api_f\" : ([^,]+),", "-0.0")),
        ("a float written -0", sub("\"api_f\" : ([^,]+),", "-0")),
        ("a subnormal F64", sub("\"api_g\" : ([^,]+),", "4.9e-324")),
        ("the largest F64", sub("\"api_g\" : ([^,]+),", "1.7976931348623157e308")),
        ("an F32 rounding up", sub("\"api_f\" : ([^,]+),", "1.00000005960464477550")),
        ("an escaped enum name", {
          val mm = "\"value\" : \"(Idle|Run|Stop)\"".r.findFirstMatchIn(base).get
          base.substring(0, mm.start(1)) + f"\\u${mm.group(1).charAt(0).toInt}%04X" + mm.group(1).drop(1) + base.substring(mm.end(1))
        }))
      (dir / "variants-in.txt").writeOver(variants.zipWithIndex.map { case ((_, t), n) => s"$n $k 0 ${hex(t.getBytes(UTF_8))}\n" }.mkString)
      runC("acc", "variants-in.txt", "variants-out.txt")
      val varOut = (dir / "variants-out.txt").read.value.linesIterator.toSeq
      assert(varOut.size == variants.size, s"variants: ${varOut.size} of ${variants.size} answered")
      for (l <- varOut) {
        val p = l.split(' ')
        val (what, t) = variants(p(0).toInt)
        if (p(1) != "OK") fail(s"valid input, $what: C gives ${p.drop(1).mkString(" ")}")
        else (parse(t, simple), parse(unhex(p(2)), simple)) match {
          case (scala.Right(a), scala.Right(b)) => if (a != b) fail(s"valid input, $what: C and sergen read different values") else nVariants += 1
          case (scala.Left(why), _) => fail(s"valid input, $what: sergen $why")
          case (_, scala.Left(why)) => fail(s"valid input, $what: sergen $why on C's re-encoding")
        }
      }
    }

    assert(failures.isEmpty, s"${spec.name} ($sergenRun):\n${failures.mkString("\n\n")}")
    println(s"${spec.name}: ${cases.size} vectors; C -> JVM $cToJvm, JVM -> C $jvmToC, texts $texts equal; " +
      s"${mutants.size} mutants, $accepted accepted by C and read alike by sergen; 4a table $table4a; valid variants $nVariants; $sergenRun")
    // (kept on failure for inspection)
    dir.removeAll()
    slang.up.removeAll()
  }

  val tests = Tests {
    * - conform(Spec("codec", gumboC / "codec", "gd"), 41)
    * - conform(Spec("conform", gumboC / "conform", "gk"), 42)
    * - conform(Spec("sysml", gumboC / "sysml", "gc"), 43)
    * - conform(Spec("oracle", gumboC / "oracle", "go"), 44)
    * - conform(Spec("gen", gumboC / "gen", "gg"), 45)
    * - conform(Spec("isolette", gumboTest / "isolette" / "aadl", "giso", "Isolette_isolette_single_sensor_Instance.json"), 46)
  }
}
