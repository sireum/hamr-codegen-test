package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 2c: the C GUMBOX predicates (GumboCGen) of the GumboC models -- arsit's predicate
// set over the C core: generated, built three ways (C11 under UBSan, portable C11 under UBSan, C++17
// -O2, all -Wall -Wextra -Werror) and run with a harness.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.{GumboCDesc, GumboCGen}
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

object GumboCGenTest {
  import GumboCTestSupport._

  /** The generated files of a model (name -> text), and its diagnostics. */
  case class Gen(files: Seq[(Predef.String, Predef.String)], msgs: Seq[Predef.String], files0: GumboCGen.Files)

  def generate(m: GumboCModel): Gen = {
    val reporter = Reporter.create
    val f = GumboCGen.generate(m.symbolTable, m.types, m.store, 64, reporter)
    val files = Seq("hamr_gumbox_types.h" -> f.types.render.value, "hamr_gumbox.hpp" -> f.cppHeader.render.value) ++
      opt(f.invariantsHeader).map(h => s"${GumboCGen.invariantsName}.h" -> h.render.value).toSeq ++
      opt(f.invariantsSource).map(h => s"${GumboCGen.invariantsName}.c" -> h.render.value).toSeq ++
      opt(f.invariantsCppHeader).map(h => s"${GumboCGen.invariantsName}.hpp" -> h.render.value).toSeq ++
      f.threads.elements.flatMap(t => Seq(s"${t.prefix}_gumbox.h" -> t.header.render.value, s"${t.prefix}_gumbox.c" -> t.source.render.value,
        s"${t.prefix}_gumbox.hpp" -> t.cppHeader.render.value, s"${t.prefix}_codec.h" -> t.codecHeader.render.value)) ++
      opt(f.descHeader).map(h => GumboCDesc.headerName.value -> h.render.value).toSeq ++
      opt(f.descSource).map(h => GumboCDesc.sourceName.value -> h.render.value).toSeq ++
      opt(f.descModel).map(d => GumboCDesc.schemaName.value -> d.schema.value).toSeq ++
      f.codecs.elements.flatMap(c => c.files.elements.map(x => x._1.value -> x._2.render.value)) ++
      // the codec runtime's sources the backends need (built with the generated files)
      f.codecs.elements.flatMap(_.deps.runtimeSources.elements.map(_.value)).distinct
        .map(n => n -> (GumboCProgram.runtimeDir / n).read.value)
    def text(x: org.sireum.message.Message): Predef.String =
      s"${if (x.isError) "error" else if (x.isWarning) "warning" else "info"}: ${opt(x.posOpt).map(p => s"[${p.beginLine}, ${p.beginColumn}] ").getOrElse("")}${x.text}"
    Gen(files, reporter.messages.elements.map(text), f)
  }

  /** Writes the files, the runtime header, `extra` (test-only sources and headers) and `main.c` to a fresh
    * directory, and builds every .c file three ways; each build must compile and its program exit 0. */
  def build(g: Gen, name: Predef.String, main: Predef.String, extraWarn: Seq[Predef.String] = Seq(),
            extra: Seq[(Predef.String, Predef.String)] = Seq()): Seq[(Predef.String, Predef.String)] = {
    val dir = Os.tempFix(s"gumbox-c-gen-$name-", "")
    dir.removeAll()
    dir.mkdirAll()
    for ((n, t) <- g.files ++ extra) (dir / n).writeOver(t)
    GumboCProgram.copyRuntime(dir)
    (dir / "main.c").writeOver(main)
    println(s"generated C GUMBOX in ${dir.value}")
    val sources = ((g.files ++ extra).map(_._1).filter(_.endsWith(".c")) :+ "main.c").map(n => (dir / n).value.value)
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val warn = Seq("-Wall", "-Wextra", "-Werror", "-ffp-contract=off", s"-I${dir.value}") ++ extraWarn
    val builds: Seq[(Predef.String, Seq[Predef.String])] = Seq(
      "c11-ubsan" -> (Seq(cc, "-std=c11", "-pedantic-errors", "-O0", "-g", "-fsanitize=undefined", "-fno-sanitize-recover=all") ++ warn),
      "c11-portable" -> (Seq(cc, "-std=c11", "-O0", "-fsanitize=undefined", "-fno-sanitize-recover=all",
        "-DHAMR_GUMBOX_NO_OVERFLOW_BUILTINS") ++ warn),
      "cxx17" -> (Seq(cxx, "-std=c++17", "-x", "c++", "-O2") ++ warn))
    // every generated header together, in one C file and one C++ file
    val hs = g.files.map(_._1).filter(_.endsWith(".h"))
    val hpps = g.files.map(_._1).filter(_.endsWith(".hpp"))
    (dir / "all-headers.c").writeOver(hs.map(h => s"#include \"$h\"\n").mkString)
    (dir / "all-headers.cpp").writeOver((hs ++ hpps).map(h => s"#include \"$h\"\n").mkString)
    for ((f, cmd) <- Seq("all-headers.c" -> Seq(cc, "-std=c11"), "all-headers.cpp" -> Seq(cxx, "-std=c++17"))) {
      val c = Os.proc(ISZ((cmd ++ Seq("-pedantic-errors", "-fsyntax-only", "-Wall", "-Wextra", "-Werror", s"-I${dir.value}",
        (dir / f).value.value)).map(x => String(x)): _*)).at(dir).redirectErr.run()
      assert(c.ok, s"the generated headers together ($f):\n${c.out.value.linesIterator.take(40).mkString("\n")}")
    }
    // every C++ facade header compiles on its own (C++17, -pedantic-errors)
    for (h <- g.files.map(_._1).filter(_.endsWith(".hpp"))) {
      (dir / s"facade-$h.cpp").writeOver(s"#include \"$h\"\n")
      val c = Os.proc(ISZ[String](cxx, "-std=c++17", "-pedantic-errors", "-fsyntax-only", "-Wall", "-Wextra", "-Werror", s"-I${dir.value}",
        (dir / s"facade-$h.cpp").value)).at(dir).redirectErr.run()
      assert(c.ok, s"$h does not compile:\n${c.out.value.linesIterator.take(40).mkString("\n")}")
    }
    for ((b, cmd) <- builds) yield {
      val exe = dir / s"$name-$b"
      val c = Os.proc(ISZ((cmd ++ Seq("-o", exe.value.value) ++ sources ++ Seq("-lm")).map(s => String(s)): _*)).at(dir).redirectErr.run()
      assert(c.ok, s"$b: compile failed:\n${c.out.value.linesIterator.take(60).mkString("\n")}")
      val r = Os.proc(ISZ(exe.value)).at(dir).redirectErr.run()
      assert(r.ok, s"$b: ${r.out.value.linesIterator.toSeq.takeRight(40).mkString("\n")}")
      println(s"$b: ${r.out.value.trim.linesIterator.toSeq.lastOption.getOrElse("")}")
      b -> r.out.value
    }
  }

  val trivialMain: Predef.String = "int main(void) { return 0; }\n"

  /** Links the generated C with a caller in the other language, both ways, under UBSan with
    * -Wall -Wextra -Werror -pedantic-errors: the C objects (C11) with a C++17 caller `cppMain`, and the
    * C sources compiled as C++17 with the C11 caller `cMain`. Each program must exit 0. */
  def buildMixed(g: Gen, name: Predef.String, cppMain: Predef.String, cMain: Predef.String): Seq[(Predef.String, Predef.String)] = {
    val dir = Os.tempFix(s"gumbox-c-mixed-$name-", "")
    dir.removeAll()
    dir.mkdirAll()
    for ((n, t) <- g.files) (dir / n).writeOver(t)
    GumboCProgram.copyRuntime(dir)
    (dir / "main.cpp").writeOver(cppMain)
    (dir / "other.cpp").writeOver(
      g.files.map(_._1).filter(_.endsWith(".hpp")).map(h => s"#include \"$h\"\n").mkString +
        """
          |// a second translation unit including the facades: their inline functions are one entity each
          |std::string otherDescribe(const hamr_gx_result &r) { return hamr::gumbox::describe(hamr::gumbox::Result(r)); }
          |const hamr_gx_site *(*otherFindSite())(const hamr_gx_site *, std::uint32_t, std::uint32_t) { return &hamr::gumbox::findSite; }
          |""".stripMargin)
    (dir / "main.c").writeOver(cMain)
    println(s"mixed-language build in ${dir.value}")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val common = Seq("-Wall", "-Wextra", "-Werror", "-pedantic-errors", "-ffp-contract=off", "-O0", "-g",
      "-fsanitize=undefined", "-fno-sanitize-recover=all", s"-I${dir.value}")
    val cs = g.files.map(_._1).filter(_.endsWith(".c"))
    def run(cmd: Seq[Predef.String]): Unit = {
      val c = Os.proc(ISZ(cmd.map(s => String(s)): _*)).at(dir).redirectErr.run()
      assert(c.ok, s"${cmd.mkString(" ")}:\n${c.out.value.linesIterator.take(60).mkString("\n")}")
    }
    def exec(b: Predef.String, exe: Os.Path): (Predef.String, Predef.String) = {
      val r = Os.proc(ISZ(exe.value)).at(dir).redirectErr.run()
      assert(r.ok, s"$b: ${r.out.value.linesIterator.toSeq.takeRight(40).mkString("\n")}")
      println(s"$b: ${r.out.value.trim.linesIterator.toSeq.lastOption.getOrElse("")}")
      b -> r.out.value
    }
    // C objects, C++ caller
    for (c <- cs) run(Seq(cc, "-std=c11") ++ common ++ Seq("-c", c, "-o", s"$c.o"))
    run(Seq(cxx, "-std=c++17") ++ common ++ Seq("-c", "main.cpp", "-o", "main.cpp.o"))
    run(Seq(cxx, "-std=c++17") ++ common ++ Seq("-c", "other.cpp", "-o", "other.cpp.o"))
    run(Seq(cxx) ++ Seq("-fsanitize=undefined", "-o", s"$name-cpp-caller") ++ cs.map(c => s"$c.o") ++ Seq("main.cpp.o", "other.cpp.o", "-lm"))
    // C sources as C++, C caller
    for (c <- cs) run(Seq(cxx, "-std=c++17", "-x", "c++") ++ common ++ Seq("-c", c, "-o", s"$c.cxx.o"))
    run(Seq(cc, "-std=c11") ++ common ++ Seq("-c", "main.c", "-o", "main.c.o"))
    run(Seq(cxx) ++ Seq("-fsanitize=undefined", "-o", s"$name-c-caller") ++ cs.map(c => s"$c.cxx.o") ++ Seq("main.c.o", "-lm"))
    Seq(exec("cpp-caller", dir / s"$name-cpp-caller"), exec("c-caller", dir / s"$name-c-caller"))
  }

  /** The main model through the C++ facade: containers and references agree, optional payloads
    * (absent, present, present and invalid), the result's accessors and clause identities. */
  val mainCpp: Predef.String =
    """#include <cmath>
      |#include <cstdio>
      |#include <cstring>
      |#include <optional>
      |#include "gx_top_impl_Instance_pp_t_gumbox.hpp"
      |#include "gx_top_impl_Instance_sp_t_gumbox.hpp"
      |#include "hamr_gumbox_invariants.hpp"
      |
      |namespace pp = hamr::gumbox::top_impl_Instance_pp_t;
      |namespace sp = hamr::gumbox::top_impl_Instance_sp_t;
      |namespace inv = hamr::gumbox::invariants;
      |using hamr::gumbox::Error;
      |using hamr::gumbox::Result;
      |
      |static int fails = 0;
      |#define CHECK(c, msg) do { if (!(c)) { std::printf("FAIL %s (line %d)\n", msg, __LINE__); fails++; } } while (0)
      |
      |static bool same(const char *a, const char *b) { return std::strcmp(a, b) == 0; }
      |
      |/* other.cpp: a second translation unit including the facades */
      |std::string otherDescribe(const hamr_gx_result &r);
      |const hamr_gx_site *(*otherFindSite())(const hamr_gx_site *, std::uint32_t, std::uint32_t);
      |
      |static void good(pp::PreState &pre, pp::PostState &post) {
      |  std::memset(&pre, 0, sizeof pre);
      |  std::memset(&post, 0, sizeof post);
      |  pre.In_cnt = 5;
      |  post.post_cnt = 6;
      |  post.api_o_present = true;
      |  post.api_o = 6;
      |  pre.api_a = 3;
      |  pre.api_b = 7;
      |  post.api_z = 7;
      |  pre.api_divs.elems[0].d = 1;
      |  pre.api_divs.elems[1].d = 1;
      |  pre.api_pair.b.d = 1;
      |}
      |
      |int main() {
      |  pp::PreState pre;
      |  pp::PostState post;
      |  good(pre, post);
      |  CHECK(pp::compute_CEP_Pre_Container(pre).holds(), "good pre");
      |  Result r = pp::compute_CEP_Post_Container(pre, post);
      |  CHECK(r.holds() && r.ok() && r.clause() == nullptr && r.nanSite() == -1, "good post");
      |
      |  /* the first false clause, by identity and by name; the same verdict by reference */
      |  post.post_cnt = 7;
      |  post.api_o = 8;
      |  r = pp::compute_CEP_Post_Container(pre, post);
      |  CHECK(!r.holds() && r.ok() && r.clause() == pp::compute_spec_counts_guarantee_clause, "counts");
      |  CHECK(hamr::gumbox::describe(r) == "compute guarantee counts of top_impl_Instance.pp.t is false", "describe a false clause");
      |  CHECK(same(hamr::gumbox::clauseId(r.clause()), "counts") && same(hamr::gumbox::clauseKind(r.clause()), "compute guarantee")
      |    && same(hamr::gumbox::clauseOwner(r.clause()), "top_impl_Instance.pp.t"), "counts' descriptor");
      |  CHECK(pp::compute_spec_counts_guarantee(pre.In_cnt, post.post_cnt).clause() == pp::compute_spec_counts_guarantee_clause, "counts by value");
      |  CHECK(pp::compute_spec_sends_guarantee(post.post_cnt, post.api_o).clause() == pp::compute_spec_sends_guarantee_clause, "sends, an optional");
      |  CHECK(pp::compute_spec_sends_guarantee(8, std::nullopt).clause() == pp::compute_spec_sends_guarantee_clause, "sends, absent");
      |  CHECK(pp::compute_spec_sends_guarantee(8, 8).holds(), "sends, present");
      |  CHECK(pp::compute_spec_indexed_guarantee(pre.api_r).holds(), "a record by reference");
      |  CHECK(pp::compute_spec_eventArray_guarantee(std::nullopt).holds(), "an absent array payload");
      |  CHECK(pp::compute_spec_eventArray_guarantee(pre.api_arr).holds(), "a present array payload");
      |  CHECK(hamr::gumbox::clauseId(nullptr)[0] == '\0', "no clause");
      |
      |  /* an error: its kind, its clause */
      |  good(pre, post);
      |  pre.api_divs.elems[1].d = 0;
      |  r = pp::compute_CEP_Pre_Container(pre);
      |  CHECK(!r.ok() && !r.holds() && r.error() == Error::DivByZero && r.clause() == inv::GumboC_Div_i_quotient_Invariant_clause, "an error");
      |  CHECK(same(hamr::gumbox::to_string(r.error()), "integer division or remainder by zero"), "to_string");
      |  CHECK(otherDescribe(r.raw()) == hamr::gumbox::describe(r) && otherFindSite() == &hamr::gumbox::findSite,
      |    "one describe and one findSite across translation units");
      |  CHECK(hamr::gumbox::describe(r) == "invariant quotient of GumboC::Div_i failed: integer division or remainder by zero at GumboC.sysml:60:21 (/ by zero)",
      |    "describe an error");
      |  CHECK(inv::D_Inv_GumboC_DivArr(pre.api_divs).error() == Error::DivByZero, "an invariant by reference");
      |
      |  /* optionals of the invariants: absent holds, present and invalid is INVALID_INPUT at 1 */
      |  good(pre, post);
      |  CHECK(inv::D_Inv_Guard_GumboC_Rec_i(std::nullopt).holds(), "an absent record");
      |  hamr_GumboC_Rec_i bad = pre.api_r;
      |  bad.mode = (hamr_GumboC_Mode) 9u;
      |  r = inv::D_Inv_Guard_GumboC_Rec_i(bad);
      |  CHECK(r.error() == Error::InvalidInput && r.site() == 1u && r.clause() == nullptr, "a present invalid record");
      |  CHECK(hamr::gumbox::describe(r) == "invalid input: parameter 1 is outside its type", "describe an invalid input");
      |  CHECK(hamr::gumbox::describe(inv::D_Inv_Guard_GumboC_Rec_i(std::nullopt)) == "holds", "describe a result that holds");
      |
      |  /* the NaN observation */
      |  pre.api_r.t = NAN;
      |  r = pp::compute_CEP_Post_Container(pre, post);
      |  CHECK(r.nanClause() == pp::compute_spec_floatBits_guarantee_clause && r.nanSite() >= 0, "NaN clause");
      |  CHECK(hamr::gumbox::describe(r) == "invariant nonNegative of GumboC::Rec_i is false; a NaN was observed at GumboC.sysml:146:23 "
      |    "(== reads a float's bits) in compute guarantee floatBits (the verdict may differ from the JVM's)", "describe a NaN");
      |
      |  /* the sporadic thread: optional payloads */
      |  CHECK(sp::I_Assm_Guard_e(std::nullopt).holds(), "absent e");
      |  CHECK(sp::I_Assm_Guard_e(-5).clause() == sp::I_Assm_e_clause, "negative e");
      |  CHECK(sp::compute_CEP_Handler_e_Guar(1, std::nullopt).holds(), "handler, absent");
      |  CHECK(sp::compute_CEP_Handler_e_Guar(1, 2).clause() == sp::compute_handle_e_latched_guarantee_clause, "handler, present");
      |  sp::PreState spre;
      |  sp::PostState spost;
      |  std::memset(&spre, 0, sizeof spre);
      |  std::memset(&spost, 0, sizeof spost);
      |  spre.api_e_present = true;
      |  spre.api_e = 2;
      |  spost.post_last = 2;
      |  CHECK(sp::compute_CEP_Post_Container(spre, spost).holds()
      |    && sp::compute_CEP_Post(spre.In_last, spost.post_last, spre.api_e, std::nullopt).holds(), "containers and references agree");
      |  spost.post_last = 3;
      |  CHECK(sp::compute_CEP_Post_Container(spre, spost).clause() == sp::compute_CEP_Post(spre.In_last, spost.post_last, spre.api_e, std::nullopt).clause(),
      |    "containers and references agree, false");
      |
      |  std::printf("%d failures\n", fails);
      |  return fails == 0 ? 0 : 1;
      |}
      |""".stripMargin

  /** The 2c model's harness: outgoing integration constraints (a data port's unguarded, an
    * event-data port's guarded) in IEP-Post and CEP-Post, a presence-only clause, a function with
    * an unused parameter, and an absent Boolean payload holding a non-Boolean byte. */
  val genHarness: Predef.String =
    """#include <stdio.h>
      |#include <math.h>
      |#include "gx_top_impl_Instance_gp_t_gumbox.h"
      |#include "gx_top_impl_Instance_kp_kt_gumbox.h"
      |#include "hamr_gumbox_invariants.h"
      |
      |#define P(x) gx_top_impl_Instance_gp_t_##x
      |typedef P(PreState_Container_PS) Pre;
      |typedef P(PostState_Container_PS) Post;
      |
      |static int fails = 0;
      |#define CHECK(c, msg) do { if (!(c)) { printf("FAIL %s (line %d)\n", msg, __LINE__); fails++; } } while (0)
      |#define HOLDS(r, msg) CHECK((r).error == HAMR_GX_OK && (r).holds && (r).clause == NULL, msg)
      |#define FALSE_AT(r, c, msg) CHECK((r).error == HAMR_GX_OK && !(r).holds && (r).clause == &(c), msg)
      |
      |int main(void) {
      |  Pre pre;
      |  Post post;
      |  memset(&pre, 0, sizeof pre);
      |  memset(&post, 0, sizeof post);
      |  pre.api_dv = 1;
      |  post.api_e_present = true;
      |  post.api_e = 5;
      |  HOLDS(P(compute_CEP_Post_Container)(&pre, &post), "good post");
      |  HOLDS(P(initialize_IEP_Post_Container)(&post), "good initialize");
      |  /* an outgoing data port's constraint: unguarded, before the guarantees */
      |  post.api_d = -1;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(I_Guar_d_clause), "dNonNeg in post");
      |  FALSE_AT(P(initialize_IEP_Post_Container)(&post), P(I_Guar_d_clause), "dNonNeg before dInit");
      |  post.api_d = 0;
      |  /* an outgoing event-data port's: guarded */
      |  post.api_e = 100;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(I_Guar_e_clause), "eSmall");
      |  post.api_e_present = false;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(compute_spec_sendsE_guarantee_clause), "e absent: eSmall holds, sendsE does not");
      |  HOLDS(P(initialize_IEP_Post_Container)(&post), "e absent at initialization");
      |  /* an absent Boolean payload holding a byte that is no bool: not read */
      |  post.api_e_present = true;
      |  post.api_e = 5;
      |  memset(&pre.api_bf, 0xff, sizeof pre.api_bf);
      |  pre.api_bf_present = false;
      |  HOLDS(P(compute_CEP_Post_Container)(&pre, &post), "absent bf");
      |  pre.api_bf_present = true;
      |  pre.api_bf = false;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(compute_spec_bfTrue_guarantee_clause), "a false bf");
      |  pre.api_bf = true;
      |
      |  /* a data port's I_Guar_Guard takes an optional value, as arsit's (holds when absent) */
      |  HOLDS(P(I_Guar_Guard_d)(false, -1), "data guard, absent");
      |  FALSE_AT(P(I_Guar_Guard_d)(true, -1), P(I_Guar_d_clause), "data guard, present");
      |
      |  /* the first NaN observation across clauses (nanA, not nanB), kept through a later error */
      |  hamr_gx_result a = P(compute_spec_nanA_guarantee)(NAN);
      |  hamr_gx_result b = P(compute_spec_nanB_guarantee)(NAN);
      |  CHECK(a.nan_site >= 0 && b.nan_site >= 0 && a.nan_site != b.nan_site, "two NaN sites");
      |  hamr_gx_result fr = P(compute_spec_nanF_guarantee)(NAN);
      |  CHECK(fr.nan_site >= 0 && fr.nan_site != a.nan_site && fr.nan_site != b.nan_site, "a function's NaN site is its own");
      |  pre.api_x = NAN;
      |  hamr_gx_result r = P(compute_CEP_Post_Container)(&pre, &post);
      |  HOLDS(r, "NaN, holds");
      |  CHECK(r.nan_clause == &P(compute_spec_nanA_guarantee_clause) && r.nan_site == a.nan_site, "the first NaN");
      |  pre.api_dv = 0;
      |  r = P(compute_CEP_Post_Container)(&pre, &post);
      |  CHECK(r.error == HAMR_GX_ERR_DIV_BY_ZERO && r.clause == &P(compute_spec_divides_guarantee_clause), "divides fails");
      |  CHECK(r.nan_clause == &P(compute_spec_nanA_guarantee_clause) && r.nan_site == a.nan_site, "the first NaN, through the error");
      |
      |  /* a datatype no thread uses has its invariant */
      |  hamr_GumboCGen_Lone_i lone;
      |  lone.v = 1;
      |  HOLDS(hamr_gx_D_Inv_GumboCGen_Lone_i(&lone), "Lone_i");
      |  lone.v = -1;
      |  FALSE_AT(hamr_gx_D_Inv_GumboCGen_Lone_i(&lone), hamr_gx_GumboCGen_Lone_i_vNonNeg_Invariant_clause, "Lone_i false");
      |
      |  /* a binder named like the state variable k: the clause reads no state (no parameters) */
      |  HOLDS(P(compute_spec_kShadow_guarantee)(), "kShadow");
      |
      |  /* an output-only, stateless thread with constant contracts: its wrappers read nothing */
      |  gx_top_impl_Instance_kp_kt_PreState_Container_PS kpre;
      |  gx_top_impl_Instance_kp_kt_PostState_Container_PS kpost;
      |  memset(&kpre, 0, sizeof kpre);
      |  memset(&kpost, 0, sizeof kpost);
      |  HOLDS(gx_top_impl_Instance_kp_kt_initialize_IEP_Post_Container(&kpost), "k initialize");
      |  HOLDS(gx_top_impl_Instance_kp_kt_compute_CEP_Post_Container(&kpre, &kpost), "k post");
      |  printf("%d failures\n", fails);
      |  return fails == 0 ? 0 : 1;
      |}
      |""".stripMargin

  /** The main model's harness: aggregate order, first false clause, first error behind a false
    * clause, guards on absent events, invalid inputs, handler-only contracts, recursive invariants,
    * the NaN clause, and the containers' wrappers against direct calls. */
  val mainHarness: Predef.String =
    """#include <stdio.h>
      |#include <math.h>
      |#include "gx_top_impl_Instance_pp_t_gumbox.h"
      |#include "gx_top_impl_Instance_sp_t_gumbox.h"
      |#include "hamr_gumbox_invariants.h"
      |
      |#define P(x) gx_top_impl_Instance_pp_t_##x
      |#define S(x) gx_top_impl_Instance_sp_t_##x
      |typedef P(PreState_Container_PS) Pre;
      |typedef P(PostState_Container_PS) Post;
      |
      |static int fails = 0;
      |#define CHECK(c, msg) do { if (!(c)) { printf("FAIL %s (line %d)\n", msg, __LINE__); fails++; } } while (0)
      |#define HOLDS(r, msg) CHECK((r).error == HAMR_GX_OK && (r).holds && (r).clause == NULL, msg)
      |#define FALSE_AT(r, c, msg) CHECK((r).error == HAMR_GX_OK && !(r).holds && (r).clause == &(c), msg)
      |#define ERROR_AT(r, kind, c, msg) CHECK((r).error == HAMR_GX_ERR_##kind && (r).clause == &(c), msg)
      |
      |/* a vector every contract holds on */
      |static void good(Pre *pre, Post *post) {
      |  memset(pre, 0, sizeof *pre);
      |  memset(post, 0, sizeof *post);
      |  pre->In_cnt = 5;
      |  post->post_cnt = 6;
      |  post->api_o_present = true;
      |  post->api_o = 6;
      |  pre->api_a = 3;
      |  pre->api_b = 7;
      |  post->api_z = 7;
      |  pre->api_divs.elems[0].d = 1;
      |  pre->api_divs.elems[1].d = 1;
      |  pre->api_pair.b.d = 1;
      |}
      |
      |int main(void) {
      |  Pre pre;
      |  Post post;
      |  hamr_gx_result r;
      |
      |  good(&pre, &post);
      |  HOLDS(P(compute_CEP_Pre_Container)(&pre), "good pre");
      |  HOLDS(P(compute_CEP_Post_Container)(&pre, &post), "good post");
      |
      |  /* initialize: cnt must be 0 */
      |  r = P(initialize_IEP_Post_Container)(&post);
      |  FALSE_AT(r, P(initialize_initCnt_clause), "initCnt false");
      |  post.post_cnt = 0;
      |  HOLDS(P(initialize_IEP_Post_Container)(&post), "initCnt");
      |
      |  /* the first false clause in arsit's order: counts before sends */
      |  good(&pre, &post);
      |  post.post_cnt = 7;
      |  post.api_o = 8;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(compute_spec_counts_guarantee_clause), "counts first");
      |  post.post_cnt = 6;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(compute_spec_sends_guarantee_clause), "then sends");
      |  /* a case: its assume false, it holds */
      |  good(&pre, &post);
      |  post.post_cnt = 5;
      |  post.api_o = 5;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), P(compute_spec_counts_guarantee_clause), "counts, not the case");
      |  FALSE_AT(P(compute_case_nonNeg)(5, 5, 3), P(compute_case_nonNeg_clause), "case false");
      |  HOLDS(P(compute_case_nonNeg)(5, 5, -3), "case vacuous");
      |
      |  /* the pre-condition: the integration constraint, then the assumes */
      |  good(&pre, &post);
      |  pre.api_a = 100; /* aSmall and convert are both false: the integration constraint is first */
      |  FALSE_AT(P(compute_CEP_Pre_Container)(&pre), P(I_Assm_a_clause), "aSmall before convert");
      |  FALSE_AT(P(compute_CEP_T_Assm)(100), P(compute_spec_convert_assume_clause), "convert");
      |
      |  /* invariants, recursive: an element of an array, a field of a record */
      |  good(&pre, &post);
      |  pre.api_divs.elems[1].n = -1;
      |  FALSE_AT(P(compute_CEP_Pre_Container)(&pre), hamr_gx_GumboC_Div_i_quotient_Invariant_clause, "an element false");
      |  /* an error after a false element, in the same array: the error is the result */
      |  good(&pre, &post);
      |  pre.api_divs.elems[0].n = -1;
      |  pre.api_divs.elems[1].d = 0;
      |  ERROR_AT(P(compute_CEP_Pre_Container)(&pre), DIV_BY_ZERO, hamr_gx_GumboC_Div_i_quotient_Invariant_clause, "error after a false element");
      |  /* where: the error's site in the invariants' file, by its source position */
      |  r = P(compute_CEP_Pre_Container)(&pre);
      |  {
      |    const hamr_gx_site *e = hamr_gx_error_site(r.clause, r.site);
      |    CHECK(e != NULL && strcmp(e->kind, "DIV_BY_ZERO") == 0 && strcmp(e->file, "GumboC.sysml") == 0 && e->line == 60u
      |      && e->column == 21u && strcmp(e->what, "/ by zero") == 0, "the error's site: (n / d) in Div_i's invariant");
      |  }
      |  /* an error after a false field of a record (Pair_i: a, then b) */
      |  good(&pre, &post);
      |  pre.api_pair.a.t = -1.0f;
      |  pre.api_pair.b.d = 0;
      |  r = hamr_gx_D_Inv_GumboC_Pair_i(&pre.api_pair);
      |  ERROR_AT(r, DIV_BY_ZERO, hamr_gx_GumboC_Div_i_quotient_Invariant_clause, "error after a false field");
      |  /* across parameters (divs is checked before pair): a false one, then an error */
      |  good(&pre, &post);
      |  pre.api_divs.elems[0].n = -1;
      |  pre.api_pair.b.d = 0;
      |  ERROR_AT(P(compute_CEP_Pre_Container)(&pre), DIV_BY_ZERO, hamr_gx_GumboC_Div_i_quotient_Invariant_clause, "error after a false parameter");
      |  /* an error first stops there: divs' error precedes pair's false */
      |  good(&pre, &post);
      |  pre.api_divs.elems[0].d = 0;
      |  pre.api_pair.a.t = -1.0f;
      |  r = P(compute_CEP_Pre_Container)(&pre);
      |  CHECK(r.error == HAMR_GX_ERR_DIV_BY_ZERO, "first error");
      |  /* and nothing after it is evaluated: floatBits' NaN observation is not reached */
      |  good(&pre, &post);
      |  pre.api_divs.elems[0].d = 0;
      |  pre.api_r.t = NAN;
      |  r = P(compute_CEP_Post_Container)(&pre, &post);
      |  CHECK(r.error == HAMR_GX_ERR_DIV_BY_ZERO && r.nan_site == -1 && r.nan_clause == NULL, "stops at the error");
      |  /* arsit's order: the invariants before the guarantees */
      |  good(&pre, &post);
      |  pre.api_rr.elems[0].elems[1].t = -2.0f;
      |  post.post_cnt = 7;
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), hamr_gx_GumboC_Rec_i_nonNegative_Invariant_clause, "invariants first");
      |  /* deep nesting: an array of arrays of records */
      |  good(&pre, &post);
      |  pre.api_rr.elems[1].elems[0].t = -2.0f;
      |  FALSE_AT(hamr_gx_D_Inv_GumboC_RecArrArr(&pre.api_rr), hamr_gx_GumboC_Rec_i_nonNegative_Invariant_clause, "nested");
      |  FALSE_AT(P(compute_CEP_Post_Container)(&pre, &post), hamr_gx_GumboC_Rec_i_nonNegative_Invariant_clause, "nested in post");
      |  HOLDS(hamr_gx_D_Inv_Guard_GumboC_RecArrArr(false, &pre.api_rr), "an absent value's invariant");
      |
      |  /* invalid inputs: an enum out of range, an over-long String */
      |  good(&pre, &post);
      |  pre.api_r.mode = (hamr_GumboC_Mode) 7u;
      |  r = P(compute_spec_enumerated_guarantee)(&pre.api_r);
      |  CHECK(r.error == HAMR_GX_ERR_INVALID_INPUT && r.site == 1u && r.clause == NULL, "invalid enum");
      |  r = P(compute_CEP_Post_Container)(&pre, &post);
      |  CHECK(r.error == HAMR_GX_ERR_INVALID_INPUT && r.site > 1u, "invalid enum, aggregate");
      |  good(&pre, &post);
      |  pre.api_nm.len = HAMR_STRING_CAPACITY + 1u;
      |  r = P(compute_CEP_Pre_Container)(&pre);
      |  /* In_cnt, In_sa, ea (presence and payload: one), a, arr, b, ch, divs, holder, mode, nm */
      |  CHECK(r.error == HAMR_GX_ERR_INVALID_INPUT && r.site == 11u, "invalid String, its position");
      |  r = hamr_gx_D_Inv_Guard_GumboC_Rec_i(true, &pre.api_r);
      |  HOLDS(r, "a valid Rec_i");
      |  pre.api_r.mode = (hamr_GumboC_Mode) 9u;
      |  r = hamr_gx_D_Inv_Guard_GumboC_Rec_i(true, &pre.api_r);
      |  CHECK(r.error == HAMR_GX_ERR_INVALID_INPUT && r.site == 1u, "an invariant guard's position");
      |
      |  /* the first NaN observation: floatBits, after the invariant it falsifies */
      |  good(&pre, &post);
      |  pre.api_r.t = NAN;
      |  r = P(compute_CEP_Post_Container)(&pre, &post);
      |  FALSE_AT(r, hamr_gx_GumboC_Rec_i_nonNegative_Invariant_clause, "NaN invariant");
      |  CHECK(r.nan_clause == &P(compute_spec_floatBits_guarantee_clause) && r.nan_site >= 0, "NaN clause");
      |  {
      |    const hamr_gx_site *n = hamr_gx_nan_observation(r.nan_clause, r.nan_site);
      |    CHECK(n != NULL && strcmp(n->kind, "NAN") == 0 && strcmp(n->file, "GumboC.sysml") == 0 && n->line == 146u
      |      && n->column == 23u, "the NaN's site: (r.t + 1.0 [f32]) == r.t in floatBits");
      |  }
      |  CHECK(hamr_gx_error_site(NULL, 0u) == NULL && hamr_gx_nan_observation(r.nan_clause, -1) == NULL, "no site");
      |  good(&pre, &post);
      |  CHECK(P(compute_CEP_Post_Container)(&pre, &post).nan_site == -1, "no NaN");
      |
      |  /* an event-data payload: absent is guarded */
      |  good(&pre, &post);
      |  HOLDS(P(compute_spec_eventArray_guarantee)(false, &pre.api_ea), "absent ea");
      |
      |  /* the sporadic thread: an integration guard and a handler, which hold when e is absent */
      |  HOLDS(S(I_Assm_Guard_e)(false, -5), "absent e");
      |  FALSE_AT(S(I_Assm_Guard_e)(true, -5), S(I_Assm_e_clause), "negative e");
      |  HOLDS(S(compute_CEP_Handler_e_Guar)(1, false, 2), "handler, absent");
      |  FALSE_AT(S(compute_CEP_Handler_e_Guar)(1, true, 2), S(compute_handle_e_latched_guarantee_clause), "handler, present");
      |  HOLDS(S(compute_CEP_Post)(0, 2, true, 2, false, 0), "handler-only post");
      |  FALSE_AT(S(compute_CEP_Pre)(0, true, -1), S(I_Assm_e_clause), "sporadic pre");
      |
      |  printf("%d failures\n", fails);
      |  return fails == 0 ? 0 : 1;
      |}
      |""".stripMargin

}

class GumboCGenTest extends TestSuite {
  import GumboCGenTest._

  val modelsDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"

  lazy val main = new GumboCModel(modelsDir / "sysml", "gc")
  lazy val edges = new GumboCModel(modelsDir / "oracle", "go")
  lazy val negative = new GumboCModel(modelsDir / "negative", "gn")
  lazy val gen = new GumboCModel(modelsDir / "gen", "gg")
  lazy val collide = new GumboCModel(modelsDir / "gen-collide", "gx")
  lazy val typesClash = new GumboCModel(modelsDir / "gen-types", "gt")

  val tests = Tests {
    * - {
      val g = generate(main)
      println(g.msgs.mkString("\n"))
      println(g.files.map(_._1).mkString(", "))
      assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
      assert(g.files0.threads.size == 2)
      val summary = g.files0.summary.render.value
      assert(summary.contains("2 thread(s) with contracts, 9 datatype invariant(s)") &&
        summary.contains("top_impl_Instance.pp.t: 34 predicates, 23 clauses (gx_top_impl_Instance_pp_t_gumbox.*)"), summary)
      for ((b, out) <- build(g, "main", mainHarness)) assert(out.contains("0 failures"), s"$b:\n$out")
      for ((b, out) <- buildMixed(g, "main", mainCpp, mainHarness)) assert(out.contains("0 failures"), s"$b:\n$out")
    }

    * - {
      val g = generate(edges)
      println(g.msgs.mkString("\n"))
      println(g.files.map(_._1).mkString(", "))
      assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
      assert(g.files0.threads.size == 1, g.files0.threads.elements.map(_.prefix).mkString(", "))
      build(g, "edges", trivialMain)
    }

    * - {
      // a thread with any generation error gets no files, and an error says so
      val g = generate(negative)
      println(g.msgs.mkString("\n"))
      val failedThreads = g.msgs.filter(_.contains("gets no C GUMBOX"))
      // the emitter's reason, with its position, not only the generator's summary of it
      assert(g.msgs.exists(m => m.startsWith("error: [") && m.contains("is recursive, which the C GUMBOX does not support")), g.msgs.mkString("\n"))
      val summary = g.files0.summary.render.value
      assert(summary.contains("top_impl_Instance.ip.t: none (generation errors, reported)") &&
        summary.contains("top_impl_Instance.qp.t: none (outside the C GUMBOX profile, reported)"), summary)
      assert(failedThreads.nonEmpty, g.msgs.mkString("\n"))
      val generated = g.files0.threads.elements.map(_.path.elements.mkString("."))
      for (m <- failedThreads; t <- generated) assert(!m.contains(s"${t.split('.').last} gets no"), s"$t: generated, yet $m")
      build(g, "negative", trivialMain)
    }

    * - {
      // the 2c model: outgoing integration constraints, a presence-only clause on an event-data port
      // and a function with an unused parameter (both -Wunused-parameter before the fix), an absent
      // Boolean payload
      val g = generate(gen)
      println(g.msgs.mkString("\n"))
      assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
      for ((b, out) <- build(g, "gen", genHarness)) assert(out.contains("0 failures"), s"$b:\n$out")
      // one NaN-site numbering per file: the clauses' and the functions' ids are distinct, each in the table
      val src = g.files.find(_._1 == "gx_top_impl_Instance_gp_t_gumbox.c").get._2
      val calls = "hamr_gx_nan\\(cx, (\\d+)".r.findAllMatchIn(src).map(_.group(1)).toSeq
      val table = "\\{(\\d+)u, \"NAN\"".r.findAllMatchIn(src).map(_.group(1)).toSeq
      assert(calls.size == 3 && calls.distinct.size == calls.size && table.sorted == calls.sorted, s"calls $calls, table $table")
    }

    * - {
      // C names defined twice: thread paths that mangle alike get no files, nor does a thread whose
      // case ids X and X_u would both be <P>_compute_case_X_u
      val g = generate(collide)
      println(g.msgs.mkString("\n"))
      assert(g.msgs.exists(m => m.startsWith("error") && m.contains("would both be the C GUMBOX files gx_top_impl_Instance_a_b_t_gumbox")), g.msgs.mkString("\n"))
      assert(g.msgs.exists(m => m.startsWith("error") && m.contains("compute_case_X_u would be defined twice")), g.msgs.mkString("\n"))
      assert(g.msgs.exists(m => m.startsWith("error") && m.contains("top_impl_Instance.cq.t and top_impl_Instance.CQ.t would both be the C GUMBOX files")), g.msgs.mkString("\n"))
      // an invariant no thread uses, calling a recursive function: the reason and the type, positioned
      assert(g.msgs.exists(m => m.startsWith("error: [") && m.contains("GUMBO__Library::libEven is recursive")), g.msgs.mkString("\n"))
      assert(g.msgs.exists(m => m.startsWith("error: [") && m.contains("GumboCCollide::Rec2_i has no datatype invariant in C: its invariant even calls GumboCCollide::GUMBO__Library::libEven")), g.msgs.mkString("\n"))
      assert(g.files0.threads.elements.map(_.prefix.value) == Seq("gx_top_impl_Instance_hp_t") &&
        !GumboCTestSupport.opt(g.files0.invariantsHeader).exists(_.render.value.contains("D_Inv_GumboCCollide_Rec2_i")),
        g.files0.threads.elements.map(_.prefix).mkString(", "))
      assert(g.files0.summary.render.value.contains("top_impl_Instance.a_b.t: none (its C names clash with another thread's)"), g.files0.summary.render.value)
    }

    * - {
      // a type named like another type's NaN helper: a generation error, and no thread gets files
      val g = generate(typesClash)
      println(g.msgs.mkString("\n"))
      assert(g.msgs.exists(m => m.startsWith("error") && m.contains("The C name hamr_GumboCTypesClash_FRec_i_has_nan is generated for both")), g.msgs.mkString("\n"))
      assert(g.files0.threads.isEmpty && g.files0.summary.render.value.contains("none (the portable types have errors, reported)"), g.files0.summary.render.value)
    }
  }
}
