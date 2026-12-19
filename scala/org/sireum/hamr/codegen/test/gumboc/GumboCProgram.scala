package org.sireum.hamr.codegen.test.gumboc

// Shared by the C GUMBOX tests (milestone 1, step 2): a C program of a model's emitted clauses
// (with its input containers, GUMBO functions and NaN helpers), and its three builds.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCEmit._
import org.sireum.hamr.codegen.common.gumboc.GumboCNorm._
import org.sireum.hamr.codegen.common.gumboc.{GumboCEmitter, GumboCNorm, GumboCNormalizer, GumboCTypes}
import org.sireum.hamr.codegen.common.gumboc.GumboCTyping.CTy
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter

object GumboCProgram {
  import GumboCTestSupport._

  // (located through a test class whose file has its name)
  val runtimeHeader: Os.Path = TestUtil.getRootDirectory(classOf[GumboCEmitTest]).up / "main" / "resources" / "gumbox-c" / "hamr_gumbox_rt.h"

  /** the C GUMBOX runtime's files (headers, and the codec's sources) */
  val runtimeDir: Os.Path = runtimeHeader.up

  /** Copies the runtime's headers into dir. */
  def copyRuntime(dir: Os.Path): Unit = {
    for (f <- runtimeDir.list.elements if f.ext == String("h")) f.copyOverTo(dir / f.name)
  }

  /** the C name of a clause's function */
  def fnName(label: Predef.String): Predef.String = s"clause_${GumboCTypes.mangle(ISZ(String(label)))}"

  /** the C name of a thread's input container */
  def containerName(classifier: ISZ[String]): Predef.String = s"gx_in_${GumboCTypes.mangle(classifier)}"

  val threadEnv: Env = Env(inPort = "in->api_", outPort = "in->out_", present = "_present", preState = "in->pre_",
    postState = "in->post_", value = "", aggByPtr = F, payloadPresent = F)

  /** A program: its C text and portable header; the diagnostics of normalization and of emission;
    * the clauses included that were emitted, that emitted but were dropped (calling a function that
    * failed), and that did not normalize or emit; the emitter's failure sites and NaN sites (id, kind,
    * position). */
  case class Program(text: Predef.String, header: Predef.String, normMsgs: Seq[Predef.String], msgs: Seq[Predef.String],
                     emitted: SSet, dropped: SSet, failed: SSet, sites: Seq[SiteInfo], nanSites: Seq[SiteInfo])

  /** The C program of a model: its portable types, one input container per thread (every port, its
    * presence, every state variable before and after), every clause that normalizes as a function,
    * the GUMBO functions they reach, then `mainBody`; `extra` emits further (synthetic) functions with
    * the same emitter. A clause calling a function that failed is dropped. */
  def program(m: GumboCModel, include: Predef.String => scala.Boolean, mainBody: Predef.String,
              extra: GumboCEmitter => Seq[CFun] = _ => Seq()): Program = {
    val portable = GumboCTypes.generate(aadlTypes = m.types, symbolTable = m.symbolTable, maxStringSize = 64, extraTypes = ISZ(),
      exprTypes = ISZ(), exprString = F, reporter = Reporter.create)
    // the emitter stores copies of its normalizer and reporter (Slang copies a mutable argument): its
    // own are used throughout, so clauses and GUMBO functions share one NaN-site numbering
    val em = GumboCEmitter(m.types, portable.stringCapacity, GumboCNormalizer(Reporter.create), Reporter.create)
    val nz = em.nz
    val normReporter = em.nz.reporter
    val reporter = em.reporter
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
      emitted, emittedDefs.map(_._1).toSet -- emitted, included.map(_.label).toSet -- emittedDefs.map(_._1), em.sites.elements, em.nanSites.elements)
  }

  /** Writes the program and its headers to a fresh directory, builds it three ways (C11 under UBSan,
    * portable C11 under UBSan, C++17 -O2, all -Werror) and runs each; every build must compile and
    * exit 0. Returns each build's name and output. */
  def writeAndBuild(p: Program, name: Predef.String): Seq[(Predef.String, Predef.String)] = {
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
    for ((b, cmd) <- builds) yield {
      val exe = dir / s"$name-$b"
      val c = Os.proc(ISZ((cmd ++ Seq("-o", exe.value.value, (dir / s"$name.c").value.value, "-lm")).map(s => String(s)): _*)).at(dir).redirectErr.run()
      assert(c.ok, s"$b: compile failed:\n${c.out.value}")
      val r = Os.proc(ISZ(exe.value)).at(dir).redirectErr.run()
      assert(r.ok, s"$b: ${r.out.value.linesIterator.toSeq.takeRight(40).mkString("\n")}")
      println(s"$b: ${r.out.value.trim.linesIterator.toSeq.lastOption.getOrElse("")}")
      b -> r.out.value
    }
  }
}
