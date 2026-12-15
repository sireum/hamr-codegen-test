package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2b-3: emission of the GumboC models' normalized clauses to C. Every clause is
// emitted as a C function (with the GUMBO functions it calls), compiled as strict C11 under UBSan and
// as C++17, and run on hand-written inputs: values, wrapping, short circuits, quantifiers, the error
// kinds the models reach, and NaN observation sites. (2b-4 compares with the Slang runtime.)

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCEmit._
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm._
import org.sireum.hamr.codegen.common.gumboc.{GumboCEmitter, GumboCNorm, GumboCNormalizer, GumboCTypes}
import org.sireum.hamr.codegen.common.gumboc.GumboCTyping.CTy
import org.sireum.hamr.codegen.common.types.AadlTypes
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

class GumboCEmitTest extends TestSuite {
  import GumboCTestSupport._

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "sysml"
  val negativeDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC" / "negative"
  val runtimeHeader: Os.Path = TestUtil.getRootDirectory(getClass).up / "main" / "resources" / "gumbox-c" / "hamr_gumbox_rt.h"

  lazy val main = new GumboCModel(modelDir, "gc")
  lazy val negative = new GumboCModel(negativeDir, "gn")

  /** the C name of a clause's function */
  def fnName(label: Predef.String): Predef.String = s"clause_${GumboCTypes.mangle(ISZ(String(label)))}"

  /** the C name of a thread's input container */
  def containerName(classifier: ISZ[String]): Predef.String = s"gx_in_${GumboCTypes.mangle(classifier)}"

  val threadEnv: Env = Env(inPort = "in->api_", outPort = "in->out_", present = "_present", preState = "in->pre_",
    postState = "in->post_", value = "")

  /** A program: its C text and portable header; the diagnostics of normalization and of emission;
    * the clauses included that were emitted, that emitted but were dropped (calling a function that
    * failed), and that did not normalize or emit. */
  case class Program(text: Predef.String, header: Predef.String, normMsgs: Seq[Predef.String], msgs: Seq[Predef.String],
                     emitted: SSet, dropped: SSet, failed: SSet)

  /** The C program of a model: its portable types, one input container per thread (every port, its
    * presence, every state variable before and after), every clause that normalizes as a function,
    * the GUMBO functions they reach, then `mainBody`; `extra` emits further (synthetic) functions with
    * the same emitter. A clause calling a function that failed is dropped. */
  def program(m: GumboCModel, include: Predef.String => scala.Boolean, mainBody: Predef.String,
              extra: GumboCEmitter => Seq[CFun] = _ => Seq()): Program = {
    val portable = GumboCTypes.generate(aadlTypes = m.types, symbolTable = m.symbolTable, maxStringSize = 64, extraTypes = ISZ(),
      exprTypes = ISZ(), exprString = F, reporter = Reporter.create)
    val normReporter = Reporter.create
    val reporter = Reporter.create
    val nz = GumboCNormalizer(normReporter)
    val em = GumboCEmitter(m.types, portable.stringCapacity, nz, reporter)
    // container field types, quietly: a port or state variable whose type the header does not define
    // (outside the profile, or used only by a thread outside it) is left out
    val defined = portable.types.elements.map(_.name.value).toSet
    def quiet(t: CTy): scala.Option[Predef.String] = t match {
      case _: CTy.Str if !defined.contains("Base_Types::String") => scala.None
      case a: CTy.Aggregate if !defined.contains(a.aadlType.name.value) => scala.None
      case _ => opt(GumboCEmitter(m.types, portable.stringCapacity, nz, Reporter.create).cType(t, None())).map(_.value)
    }
    val containers = for (t <- m.symbolTable.getThreads().elements; g <- m.gcl(t.path)) yield {
      val ctx = GumboCNorm.threadCtx(t, g, m.types, m.store, Clause.Guarantee)
      val ports = for (p <- ctx.ports.values.elements) yield {
        val f = s"${if (p.isIn) "api" else "out"}_${GumboCTypes.fieldName(p.name).value}"
        val value = if (p.payload.isInstanceOf[CTy.Empty]) "" else quiet(p.payload).map(c => s"  $c $f;\n").getOrElse("")
        value + (if (p.isEvent) s"  bool ${f}_present;\n" else "")
      }
      val states = for (v <- g.annex.state.elements; c <- quiet(GumboCNorm.aadlCTy(m.types.typeMap.get(v.classifier).get))) yield {
        val f = GumboCTypes.fieldName(v.name).value
        s"  $c pre_$f;\n  $c post_$f;\n"
      }
      s"typedef struct ${containerName(t.classifier)} {\n${ports.mkString}${states.mkString}  int unused;\n} ${containerName(t.classifier)};\n"
    }
    val included = m.normalizeAll(nz, normReporter).filter(c => !c.label.startsWith("fn ") && include(c.label))
    val clauses = included.filter(_.form.nonEmpty)
    val defs = for (c <- clauses) yield c.label -> {
      val s = c.source
      val (params, env): (ISZ[ST], Env) = s.datatype match {
        case scala.Some(dt) =>
          val ct = GumboCTypes.cName(m.types.typeMap.get(st"${(dt, "::")}".render).get)
          (ISZ(st"const $ct *value"), threadEnv(value = "(*value)"))
        case _ => (ISZ(st"const ${containerName(s.thread.get.classifier)} *in"), threadEnv)
      }
      opt(em.function(String(fnName(c.label)), params, c.form.get, env, F, None()))
    }
    val extras = extra(em)
    val fs0 = em.functions(m.symbolTable, m.store)
    // a clause calling a function that failed is dropped; the functions the others reach are kept
    val emittedDefs = defs.flatMap { case (l, f) => f.map(l -> _) }
    val surviving = (emittedDefs.map(_._2) ++ extras).filter(f => !em.callsFailed(f.callees, fs0))
    val fs = fs0.reachable(ISZ(surviving.flatMap(_.callees.elements): _*))
    val clauseDefs = surviving.map(_.defn.render.value)
    val protos = fs.protos
    val fdefs = fs.defs
    val prog =
      s"""#include <stdio.h>
         |#include "hamr_gumbox_types.h"
         |
         |${containers.mkString("\n")}
         |${em.nanHelpers(ISZ(surviving.flatMap(_.nanTypes.elements) ++ fs.nanTypes.elements.flatMap(_.elements): _*)).elements.map(_.render.value).mkString("\n\n")}
         |
         |${protos.elements.map(_.render.value).mkString("\n")}
         |
         |${clauseDefs.mkString("\n\n")}
         |
         |${fdefs.elements.map(_.render.value).mkString("\n\n")}
         |
         |static int fails = 0;
         |#define CHECK(c, msg) do { if (!(c)) { printf("FAIL %s\\n", msg); fails++; } } while (0)
         |/* the clause holds, is false, fails with an error kind */
         |#define HOLDS(f, in, msg) do { hamr_gx_ctx cx_; bool r_ = false; hamr_gx_init(&cx_); \\
         |  CHECK(f(&cx_, in, &r_) && r_, msg); } while (0)
         |#define FALSE(f, in, msg) do { hamr_gx_ctx cx_; bool r_ = true; hamr_gx_init(&cx_); \\
         |  CHECK(f(&cx_, in, &r_) && !r_, msg); } while (0)
         |#define ERROR(f, in, kind, msg) do { hamr_gx_ctx cx_; bool r_; hamr_gx_init(&cx_); \\
         |  CHECK(!f(&cx_, in, &r_) && cx_.error == HAMR_GX_ERR_##kind, msg); } while (0)
         |#define NAN_SITE(f, in, site, msg) do { hamr_gx_ctx cx_; bool r_; hamr_gx_init(&cx_); \\
         |  CHECK(f(&cx_, in, &r_) && cx_.nan_site == (site), msg); } while (0)
         |
         |int main(void) {
         |$mainBody
         |  printf("%d failures\\n", fails);
         |  return fails == 0 ? 0 : 1;
         |}
         |""".stripMargin
    def text(x: org.sireum.message.Message): Predef.String =
      s"${opt(x.posOpt).map(p => s"[${p.beginLine}, ${p.beginColumn}] ").getOrElse("")}${x.text}"
    // the header defines what the expressions name too (a String or enum literal)
    val header = GumboCTypes.generate(aadlTypes = m.types, symbolTable = m.symbolTable, maxStringSize = 64, extraTypes = ISZ(),
      exprTypes = em.exprTypes, exprString = em.usesString, reporter = Reporter.create)
    assert(header.stringCapacity == portable.stringCapacity)
    val emitted = emittedDefs.filter(d => !em.callsFailed(d._2.callees, fs0)).map(_._1).toSet
    Program(prog, header.header.render.value, normReporter.messages.elements.map(text), reporter.messages.elements.map(text),
      emitted, emittedDefs.map(_._1).toSet -- emitted, included.map(_.label).toSet -- emittedDefs.map(_._1))
  }

  def writeAndBuild(p: Program, name: Predef.String): Unit = {
    val prog = p.text
    val dir = Os.tempFix(s"gumbox-c-emit-$name-", "")
    dir.removeAll()
    dir.mkdirAll()
    (dir / "hamr_gumbox_types.h").writeOver(p.header)
    runtimeHeader.copyOverTo(dir / "hamr_gumbox_rt.h")
    (dir / s"$name.c").writeOver(prog)
    println(s"emitted program in ${dir.value}")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val warn = Seq("-Wall", "-Wextra", "-Wno-unused-parameter", "-Werror", "-ffp-contract=off", s"-I${dir.value}")
    val builds: Seq[(Predef.String, Seq[Predef.String])] = Seq(
      "c11-ubsan" -> (Seq(cc, "-std=c11", "-pedantic-errors", "-O0", "-g", "-fsanitize=undefined", "-fno-sanitize-recover=all") ++ warn),
      "c11-portable" -> (Seq(cc, "-std=c11", "-O0", "-fsanitize=undefined", "-fno-sanitize-recover=all",
        "-DHAMR_GUMBOX_NO_OVERFLOW_BUILTINS") ++ warn),
      "cxx17" -> (Seq(cxx, "-std=c++17", "-x", "c++", "-O2") ++ warn))
    for ((b, cmd) <- builds) {
      val exe = dir / s"$name-$b"
      val c = Os.proc(ISZ((cmd ++ Seq("-o", exe.value.value, (dir / s"$name.c").value.value, "-lm")).map(s => String(s)): _*)).at(dir).redirectErr.run()
      assert(c.ok, s"$b: compile failed:\n${c.out.value}")
      val r = Os.proc(ISZ(exe.value)).at(dir).redirectErr.run()
      assert(r.ok, s"$b: ${r.out.value}")
      println(s"$b: ${r.out.value.trim}")
    }
  }

  val mainChecks: Predef.String =
    """  gx_in_GumboC_per_t in;
      |  memset(&in, 0, sizeof in);
      |  /* S32 arithmetic wraps: cnt == In(cnt) + 1 */
      |  in.pre_cnt = 1; in.post_cnt = 2;
      |  HOLDS(clause_guarantee_counts, &in, "counts");
      |  in.post_cnt = 3;
      |  FALSE(clause_guarantee_counts, &in, "counts, false");
      |  in.pre_cnt = INT32_MAX; in.post_cnt = INT32_MIN;
      |  HOLDS(clause_guarantee_counts, &in, "counts wraps");
      |  /* MustSend(o, cnt): absent is false (no payload read), present compares */
      |  in.out_o_present = false;
      |  FALSE(clause_guarantee_sends, &in, "sends, absent");
      |  in.out_o_present = true; in.out_o = INT32_MIN;
      |  HOLDS(clause_guarantee_sends, &in, "sends");
      |  /* a function call; S8 doubling wraps on both sides */
      |  in.api_a = 100;
      |  HOLDS(clause_guarantee_doubled, &in, "doubled wraps");
      |  /* conversions: S8.toS16, U16.toS64 */
      |  FALSE(clause_assume_convert, &in, "convert, 100");
      |  in.api_a = 5;
      |  HOLDS(clause_assume_convert, &in, "convert");
      |  in.api_b = 65535; in.out_z = 65535;
      |  HOLDS(clause_guarantee_wide, &in, "wide");
      |  /* indexing and quantifiers */
      |  for (int i = 0; i < 4; i++) in.api_r.vals.elems[i] = -128;
      |  FALSE(clause_guarantee_indexed, &in, "indexed");
      |  HOLDS(clause_guarantee_quantified, &in, "quantified");
      |  in.api_r.vals.elems[0] = 5;
      |  HOLDS(clause_guarantee_indexed, &in, "indexed, true");
      |  /* enums */
      |  in.api_r.mode = hamr_GumboC_Mode_Run;
      |  HOLDS(clause_guarantee_enumerated, &in, "enumerated");
      |  in.api_r.mode = 7u;
      |  FALSE(clause_guarantee_enumerated, &in, "enumerated, out of range");
      |  /* integration: eager & */
      |  in.api_a = 11;
      |  FALSE(clause_integration_aSmall, &in, "aSmall");
      |  in.api_a = -10;
      |  HOLDS(clause_integration_aSmall, &in, "aSmall, true");
      |  /* a case's assume reads the pre-state */
      |  in.api_a = 0; in.pre_cnt = 4; in.post_cnt = 5;
      |  HOLDS(clause_case_nonNeg_assume, &in, "case assume");
      |  HOLDS(clause_case_nonNeg_guarantee, &in, "case guarantee");
      |  /* an event-data array payload behind HasEvent: absent short-circuits */
      |  in.api_ea_present = false;
      |  HOLDS(clause_guarantee_eventArray, &in, "eventArray, absent");
      |  in.api_ea_present = true; in.api_ea.elems[0] = -128;
      |  HOLDS(clause_guarantee_eventArray, &in, "eventArray");
      |  /* if, and wrapped literals (s8"200" is -56) */
      |  in.api_a = -5;
      |  HOLDS(clause_guarantee_conditional, &in, "conditional");
      |  HOLDS(clause_guarantee_wrappedLits, &in, "wrappedLits");
      |  /* fields named get and nonEmpty; a parameter named api */
      |  in.api_odd.nonEmpty = false; in.api_odd.get = -1;
      |  FALSE(clause_guarantee_oddFields, &in, "oddFields");
      |  in.api_r.mode = hamr_GumboC_Mode_Run;
      |  HOLDS(clause_guarantee_apiParam, &in, "apiParam");
      |  /* NaN sites: a computed operand records any NaN, given ones a signalling NaN only */
      |  in.api_r.t = 1.0f;
      |  NAN_SITE(clause_guarantee_floatBits, &in, -1, "floatBits, no NaN");
      |  in.api_r.t = hamr_f32_of_bits(UINT32_C(0x7fc00001));
      |  NAN_SITE(clause_guarantee_floatBits, &in, 0, "floatBits, quiet NaN: the computed site");
      |  /* NoSend / MustSend on a pure event port */
      |  in.out_pe_present = true;
      |  HOLDS(clause_guarantee_noSend, &in, "noSend");
      |
      |  gx_in_GumboC_spo_t sp;
      |  memset(&sp, 0, sizeof sp);
      |  /* a payload read without HasEvent: ABSENT_EVENT */
      |  sp.api_e_present = false;
      |  ERROR(clause_handler_latched, &sp, ABSENT_EVENT, "latched, absent");
      |  sp.api_e_present = true; sp.api_e = 7; sp.post_last = 7;
      |  HOLDS(clause_handler_latched, &sp, "latched");
      |  sp.pre_last = -1;
      |  FALSE(clause_handler_assume_hA, &sp, "handler assume reads the pre-state");
      |
      |  /* datatype invariants: a value parameter; an integer division by zero */
      |  hamr_GumboC_Div_i d = { 1, 0 };
      |  ERROR(clause_invariant_Div_i_quotient, &d, DIV_BY_ZERO, "Div_i by zero");
      |  d.n = -4; d.d = 2;
      |  FALSE(clause_invariant_Div_i_quotient, &d, "Div_i negative");
      |  d.n = INT32_MIN; d.d = -1;
      |  FALSE(clause_invariant_Div_i_quotient, &d, "Div_i MIN / -1 is MIN (S32 wraps)");
      |  hamr_GumboC_Rec_i rec;
      |  memset(&rec, 0, sizeof rec);
      |  rec.t = -0.0f;
      |  HOLDS(clause_invariant_Rec_i_nonNegative, &rec, "-0.0 >= 0.0");""".stripMargin

  "every clause of models/GumboC emits, compiles (C11 UBSan, C11 portable, C++17) and runs" in {
    val p = program(main, _ => T, mainChecks)
    assert(p.normMsgs.isEmpty, p.normMsgs.mkString("\n"))
    assert(p.msgs.isEmpty, p.msgs.mkString("\n"))
    // every clause (not a function) is emitted: none lost, none dropped
    val all = main.clauses.map(_.label).filter(!_.startsWith("fn ")).toSet
    assert(p.emitted == all && p.dropped.isEmpty && p.failed.isEmpty, s"not emitted: ${(all -- p.emitted).mkString(", ")}")
    writeAndBuild(p, "gumboc")
  }

  "the negative model: a state-indexed assume, a library function, recursion rejected, a failing function isolated" in {
    val checks =
      """  gx_in_GumboCNeg_idx_t in;
        |  memset(&in, 0, sizeof in);
        |  in.pre_k = 2; in.post_k = 9; in.pre_sa.elems[2] = 1;
        |  HOLDS(clause_assume_aIdxState, &in, "pre-state index");
        |  in.pre_k = 4;
        |  ERROR(clause_assume_aIdxState, &in, INDEX_RANGE, "index 4 of a 4-element array");
        |  in.pre_k = -1;
        |  ERROR(clause_assume_aIdxState, &in, INDEX_RANGE, "index -1");
        |  /* a library function */
        |  HOLDS(clause_guarantee_usesLib, &in, "libPos(9)");
        |  in.post_k = -9;
        |  FALSE(clause_guarantee_usesLib, &in, "libPos(-9)");
        |  /* chained indexing: gr(1)(2) and cs(1).cells(2) */
        |  in.post_gr.elems[1].elems[2] = 5;
        |  HOLDS(clause_guarantee_chained, &in, "gr(1)(2) == 5");
        |  in.post_gr.elems[1].elems[2] = 4; in.post_gr.elems[0].elems[2] = 5; in.post_gr.elems[1].elems[1] = 5; /* a wrong index would hold */
        |  FALSE(clause_guarantee_chained, &in, "gr(1)(2) == 4");
        |  in.post_cs.elems[1].cells.elems[2] = 6;
        |  HOLDS(clause_guarantee_chainedField, &in, "cs(1).cells(2) == 6");
        |  in.post_cs.elems[1].cells.elems[2] = 5; in.post_cs.elems[0].cells.elems[2] = 6;
        |  FALSE(clause_guarantee_chainedField, &in, "cs(1).cells(2) == 5");""".stripMargin
    val libReal = ISZ[String]("GumboCNeg", "GUMBO__Library", "libReal")
    val libPos = ISZ[String]("GumboCNeg", "GUMBO__Library", "libPos")
    var calledAfterFailure: scala.Option[Seq[ISZ[String]]] = scala.None
    val p = program(negative, l => l == "assume aIdxState" || l.startsWith("guarantee uses") || l.startsWith("guarantee chained"), checks, em => {
      val bool = CTy.Bool()
      val i32 = CTy.Wrapped(32, T)
      // a clause calling a function outside the profile (Base_Types::Float), and one calling libPos:
      // the first is dropped, the second kept
      val f1 = em.function("syn_real", ISZ(), NCall(libReal, ISZ(NLitF32(F32(1.0f), CTy.Float(32), None())), bool, None()),
        threadEnv, F, None())
      val f2 = em.function("syn_pos", ISZ(), NCall(libPos, ISZ(NLitInt(Z(3), i32, None())), bool, None()), threadEnv, F, None())
      // a clause that fails to emit (a String literal over the capacity) leaves no trace: its call is not kept
      val before = em.called.elements.map(_.path)
      val f3 = em.function("syn_long", ISZ(), NOp(Op.And, ISZ(
        NCall(ISZ[String]("GumboCNeg", "GUMBO__Library", "libOdd"), ISZ(NLitInt(Z(3), i32, None())), bool, None()),
        NOp(Op.Eq, ISZ(NLitString(String("x" * 300), CTy.Str(), None()), NLitString(String("x"), CTy.Str(), None())), bool, None(), None())),
        bool, None(), None()), threadEnv, F, None())
      assert(f3.isEmpty)
      calledAfterFailure = scala.Some(em.called.elements.map(_.path))
      assert(em.called.elements.map(_.path) == before, "a failed clause's calls must not remain")
      Seq(f1.get, f2.get)
    })
    val (prog, msgs) = (p.text, p.msgs)
    val texts = msgs.mkString("\n")
    assert(p.emitted == SSet("assume aIdxState", "guarantee usesLib", "guarantee chained", "guarantee chainedField") &&
      p.dropped == SSet("guarantee usesRec") && p.failed.isEmpty,
      s"emitted ${p.emitted}, dropped ${p.dropped}, failed ${p.failed}")
    // libEven/libOdd: recursion rejected with the call's position; usesRec dropped with them
    assert(msgs.exists(_.contains("libEven is recursive")) && msgs.exists(_.contains("libOdd is recursive")), texts)
    assert(msgs.filter(_.contains("recursive")).forall(_.startsWith("[")), s"recursion reported without a position:\n$texts")
    // libReal: its parameter type is outside the profile
    assert(msgs.exists(_.contains("Base_Types::Float")), texts)
    assert(msgs.exists(_.contains("over the String capacity")), texts)
    assert(!prog.contains("clause_guarantee_usesRec(") && !prog.contains("syn_real(") && prog.contains("syn_pos("), "dropped clauses")
    assert(prog.contains("gx_fn_GumboCNeg_GUMBO__Library_libPos(") && !prog.contains("gx_fn_GumboCNeg_GUMBO__Library_libEven("))
    writeAndBuild(p, "gumboc-neg")
  }

  "a function only a dropped clause calls is not emitted; a String literal alone gets hamr_String" in {
    val bool = CTy.Bool()
    val i32 = CTy.Wrapped(32, T)
    val lib = (n: Predef.String) => ISZ[String]("GumboCNeg", "GUMBO__Library", String(n))
    // usesRec (libEven, recursive) and syn_mix (libPos and libEven) are dropped: libPos is reached only
    // from syn_mix, so it must not remain (an unused static function, an error under -Werror)
    val checks =
      """  hamr_gx_ctx cx; bool br;
        |  hamr_gx_init(&cx);
        |  CHECK(syn_lit(&cx, &br) && br, "a String literal equals itself");""".stripMargin
    val p = program(negative, l => l == "guarantee usesRec", checks, em => {
      val mix = em.function("syn_mix", ISZ(), NOp(Op.And, ISZ(
        NCall(lib("libPos"), ISZ(NLitInt(Z(3), i32, None())), bool, None()),
        NCall(lib("libEven"), ISZ(NLitInt(Z(3), i32, None())), bool, None())), bool, None(), None()), threadEnv, F, None())
      val lit = em.function("syn_lit", ISZ(), NOp(Op.Eq, ISZ(NLitString(String("a"), CTy.Str(), None()),
        NLitString(String("a"), CTy.Str(), None())), bool, None(), None()), threadEnv, F, None())
      Seq(mix.get, lit.get)
    })
    assert(p.dropped == SSet("guarantee usesRec"), s"dropped ${p.dropped}")
    assert(!p.text.contains("syn_mix(") && !p.text.contains("gx_fn_GumboCNeg_GUMBO__Library_libPos("), "libPos must not remain")
    // the negative model's accepted threads use no String: only the literal brings hamr_String in
    val modelOnly = GumboCTypes.generate(aadlTypes = negative.types, symbolTable = negative.symbolTable, maxStringSize = 64,
      extraTypes = ISZ(), exprTypes = ISZ(), exprString = F, reporter = Reporter.create)
    assert(!modelOnly.header.render.value.contains("} hamr_String;"))
    assert(p.header.contains("} hamr_String;"))
    writeAndBuild(p, "gumboc-prune")
  }

  "a NaN helper only a dropped clause needed is not emitted" in {
    // a clause calling a function that does not exist (dropped) whose NaN site tests Rec_i: its
    // Rec_i_has_nan would be an unused static inline function (an error under clang -Werror)
    val rec = CTy.Aggregate(main.types.typeMap.get("GumboC::Rec_i").get)
    val bool = CTy.Bool()
    val p = program(main, _ => F, "", em => {
      val f = em.function("syn_nanDropped", ISZ(st"hamr_GumboC_Rec_i l_r"), NOp(Op.And, ISZ(
        NCall(ISZ[String]("GumboC", "GUMBO__Library", "noSuchFunction"), ISZ(), bool, None()),
        NOp(Op.Eq, ISZ(NLocal("r", rec, None()), NLocal("r", rec, None())), bool, Some(NanSite(0, T)), None())),
        bool, None(), None()), threadEnv, F, None())
      Seq(f.get)
    })
    assert(p.msgs.exists(_.contains("noSuchFunction")), p.msgs.mkString("\n"))
    assert(!p.text.contains("syn_nanDropped(") && !p.text.contains("_has_nan"), "the dropped clause's NaN helper must not remain")
    writeAndBuild(p, "gumboc-nan-pruned")
  }

  "synthetic forms: every error kind, range types, exclusive and shadowing ranges, Strings, Characters, shifts, F64, NaN" in {
    val i64min = org.sireum.hamr.codegen.common.gumboc.GumboCTyping.int64Min
    val i64max = org.sireum.hamr.codegen.common.gumboc.GumboCTyping.int64Max
    val bool = CTy.Bool()
    val z = CTy.BigZ()
    def nw(n: Predef.String, lo: Z, hi: Z, thi: Z): CTy = CTy.NonWrapped(ISZ[String]("org", "sireum", String(n)), lo, hi, Some(lo), Some(thi))
    val z64 = nw("Z64", i64min, i64max, i64max)
    val z8 = nw("Z8", -128, 127, 127)
    val n64 = nw("N64", 0, i64max, Z("18446744073709551615").get)
    def loc(n: Predef.String, t: CTy): NExp = NLocal(String(n), t, None())
    def lit(v: Z, t: CTy): NExp = NLitInt(v, t, None())
    def op(o: Op.Type, t: CTy, args: NExp*): NExp = NOp(o, ISZ(args: _*), t, None(), None())
    def site(o: Op.Type, id: Z, computed: B, args: NExp*): NExp = NOp(o, ISZ(args: _*), bool, Some(NanSite(id, computed)), None())
    val rec = CTy.Aggregate(main.types.typeMap.get("GumboC::Rec_i").get)
    val forms: Seq[(Predef.String, Seq[Predef.String], NExp, Env)] = Seq(
      ("syn_zmul", Seq("int64_t l_x"), op(Op.Mul, z, loc("x", z), lit(2, z)), threadEnv),
      ("syn_z64add", Seq("int64_t l_x"), op(Op.Add, z64, loc("x", z64), lit(1, z64)), threadEnv),
      ("syn_z8add", Seq("int64_t l_x"), op(Op.Add, z8, loc("x", z8), loc("x", z8)), threadEnv),
      ("syn_n64add", Seq("int64_t l_x"), op(Op.Add, n64, loc("x", n64), loc("x", n64)), threadEnv),
      ("syn_n64mul", Seq("int64_t l_x", "int64_t l_y"), op(Op.Mul, n64, loc("x", n64), loc("y", n64)), threadEnv),
      ("syn_zdiv", Seq("int64_t l_x", "int64_t l_y"), op(Op.Div, z, loc("x", z), loc("y", z)), threadEnv),
      ("syn_tos8", Seq("int64_t l_x"), NConv("S64", "toS8", loc("x", CTy.Wrapped(64, T)), CTy.Wrapped(8, T), None(), None()), threadEnv),
      ("syn_u64toz", Seq("uint64_t l_x"), NConv("U64", "toZ", loc("x", CTy.Wrapped(64, F)), z, None(), None()), threadEnv),
      // exists i in 0 ..< n: i == n - 1
      ("syn_excl", Seq("int64_t l_n"), NQuant(F, "i", z, lit(0, z), loc("n", z), F,
        op(Op.Eq, bool, loc("i", z), op(Op.Sub, z, loc("n", z), lit(1, z))), bool, None()), threadEnv),
      // forAll i in 0 .. i: i < 1, the bound naming a parameter the binder shadows
      ("syn_shadow", Seq("int64_t l_i"), NQuant(T, "i", z, lit(0, z), loc("i", z), T,
        op(Op.Lt, bool, loc("i", z), lit(1, z)), bool, None()), threadEnv),
      ("syn_str", Seq("hamr_String l_s"), op(Op.Eq, bool, NLitString(String("h\u00e9llo"), CTy.Str(), None()), loc("s", CTy.Str())), threadEnv),
      ("syn_charlt", Seq("uint32_t l_c"), op(Op.Lt, bool, loc("c", CTy.Char()), NLitChar(C('a'), CTy.Char(), None())), threadEnv),
      ("syn_shl", Seq("int8_t l_x"), op(Op.Shl, CTy.Wrapped(8, T), loc("x", CTy.Wrapped(8, T)), lit(9, CTy.Wrapped(8, T))), threadEnv),
      ("syn_f64eq", Seq("double l_x"), site(Op.Eq, 7, T, loc("x", CTy.Float(64)), loc("x", CTy.Float(64))), threadEnv),
      // a given float (here the environment's value): only a signalling NaN is observed
      ("syn_snan", Seq("const float *v"), site(Op.Eq, 8, F, NValue(CTy.Float(32), None()), NValue(CTy.Float(32), None())), threadEnv(value = "(*v)")),
      ("syn_receq", Seq(s"hamr_GumboC_Rec_i l_r"), site(Op.Eq, 9, T, loc("r", rec), loc("r", rec)), threadEnv))
    val checks =
      """  hamr_gx_ctx cx; int64_t zr; bool br; int8_t sr;
        |#define RUN(call) (hamr_gx_init(&cx), (call))
        |  CHECK(RUN(syn_zmul(&cx, 3, &zr)) && zr == 6, "Z mul");
        |  CHECK(!RUN(syn_zmul(&cx, INT64_MAX, &zr)) && cx.error == HAMR_GX_ERR_Z_LIMIT, "Z mul beyond int64_t: Z_LIMIT");
        |  CHECK(!RUN(syn_z64add(&cx, INT64_MAX, &zr)) && cx.error == HAMR_GX_ERR_TYPE_RANGE, "Z64 overflow: TYPE_RANGE (Slang throws)");
        |  CHECK(!RUN(syn_z8add(&cx, 100, &zr)) && cx.error == HAMR_GX_ERR_TYPE_RANGE, "Z8 100 + 100: TYPE_RANGE");
        |  CHECK(RUN(syn_z8add(&cx, -64, &zr)) && zr == -128, "Z8 -64 + -64");
        |  CHECK(!RUN(syn_n64add(&cx, INT64_MAX, &zr)) && cx.error == HAMR_GX_ERR_Z_LIMIT, "N64 past INT64_MAX: Z_LIMIT");
        |  /* N64 products: past INT64_MAX but within 2^64 - 1 Slang holds (Z_LIMIT); past 2^64 - 1 it throws */
        |  CHECK(!RUN(syn_n64mul(&cx, INT64_C(1) << 62, 3, &zr)) && cx.error == HAMR_GX_ERR_Z_LIMIT, "N64 2^62 * 3: Z_LIMIT");
        |  CHECK(!RUN(syn_n64mul(&cx, INT64_C(1) << 62, 4, &zr)) && cx.error == HAMR_GX_ERR_TYPE_RANGE, "N64 2^62 * 4 = 2^64: TYPE_RANGE");
        |  CHECK(!RUN(syn_n64mul(&cx, INT64_MAX, INT64_MAX, &zr)) && cx.error == HAMR_GX_ERR_TYPE_RANGE, "N64 MAX * MAX: TYPE_RANGE");
        |  CHECK(RUN(syn_n64mul(&cx, 0, INT64_MAX, &zr)) && zr == 0, "N64 0 * MAX");
        |  CHECK(RUN(syn_n64mul(&cx, 3, 5, &zr)) && zr == 15, "N64 3 * 5");
        |  CHECK(!RUN(syn_zdiv(&cx, 1, 0, &zr)) && cx.error == HAMR_GX_ERR_DIV_BY_ZERO, "Z / 0");
        |  CHECK(!RUN(syn_zdiv(&cx, INT64_MIN, -1, &zr)) && cx.error == HAMR_GX_ERR_Z_LIMIT, "Z MIN / -1: Z_LIMIT");
        |  CHECK(RUN(syn_zdiv(&cx, -7, 2, &zr)) && zr == -3, "Z -7 / 2 truncates");
        |  CHECK(!RUN(syn_tos8(&cx, 300, &sr)) && cx.error == HAMR_GX_ERR_CONVERSION_RANGE, "S64.toS8(300)");
        |  CHECK(RUN(syn_tos8(&cx, -5, &sr)) && sr == -5, "S64.toS8(-5)");
        |  CHECK(!RUN(syn_u64toz(&cx, UINT64_MAX, &zr)) && cx.error == HAMR_GX_ERR_Z_LIMIT, "U64.toZ(UINT64_MAX): Z_LIMIT");
        |  CHECK(RUN(syn_excl(&cx, 3, &br)) && br, "exists i in 0 ..< 3: i == 2");
        |  CHECK(RUN(syn_excl(&cx, 0, &br)) && !br, "an empty exclusive range");
        |  CHECK(RUN(syn_shadow(&cx, 3, &br)) && !br, "forAll i in 0 .. i (i = 3): i < 1 is false");
        |  CHECK(RUN(syn_shadow(&cx, 0, &br)) && br, "forAll i in 0 .. i (i = 0): i < 1");
        |  hamr_String s = { 6u, { 0x68, 0xc3, 0xa9, 0x6c, 0x6c, 0x6f } };
        |  CHECK(RUN(syn_str(&cx, s, &br)) && br, "a UTF-8 String literal");
        |  s.len = 5u;
        |  CHECK(RUN(syn_str(&cx, s, &br)) && !br, "a shorter String");
        |  CHECK(RUN(syn_charlt(&cx, UINT32_C(0x80000000), &br)) && br, "Character < is signed");
        |  CHECK(RUN(syn_charlt(&cx, 'b', &br)) && !br, "'b' < 'a'");
        |  CHECK(RUN(syn_shl(&cx, 1, &sr)) && sr == 0, "S8 1 << 9 narrows to 0");
        |  CHECK(RUN(syn_f64eq(&cx, hamr_f64_of_bits(UINT64_C(0x7ff8000000000001)), &br)) && br && cx.nan_site == 7, "F64 == on a NaN: bits, site 7");
        |  CHECK(RUN(syn_f64eq(&cx, 1.0, &br)) && br && cx.nan_site == -1, "F64 == without NaN");
        |  float v = hamr_f32_of_bits(UINT32_C(0x7f800001));
        |  CHECK(RUN(syn_snan(&cx, &v, &br)) && cx.nan_site == 8, "a given signalling NaN: site 8");
        |  v = hamr_f32_of_bits(UINT32_C(0x7fc00000));
        |  CHECK(RUN(syn_snan(&cx, &v, &br)) && cx.nan_site == -1, "a given quiet NaN: no site");
        |  hamr_GumboC_Rec_i r;
        |  memset(&r, 0, sizeof r);
        |  CHECK(RUN(syn_receq(&cx, r, &br)) && br && cx.nan_site == -1, "record == without NaN");
        |  r.t = hamr_f32_of_bits(UINT32_C(0x7fc00000));
        |  CHECK(RUN(syn_receq(&cx, r, &br)) && br && cx.nan_site == 9, "record == with a NaN field: site 9");""".stripMargin
    val p = program(main, _ => F, checks, em =>
      for ((n, ps, body, env) <- forms) yield {
        val f = em.function(String(n), ISZ(ps.map(p => st"$p"): _*), body, env, F, None())
        assert(f.nonEmpty, s"$n: ${em.reporter.messages.elements.mkString("; ")}")
        f.get
      })
    assert(p.msgs.isEmpty, p.msgs.mkString("\n"))
    writeAndBuild(p, "gumboc-syn")
  }
}
