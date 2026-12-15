package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.SourceText
import org.sireum.hamr.codegen.common.parsers.rust._
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 1 exit criteria 1 (no crash under a seeded fuzz test of at least 1,000 mutations) and 3
  * (recovery inside and outside the envelope), RobustParsers-requirements.md §10, §4. */
class RustParserRecoveryTest extends TestSuite {

  val testRoot: Os.Path = TestUtil.getRootDirectory(getClass)

  /** a deterministic sample of corpus files with several top-level functions and no errors */
  lazy val sample: Vector[Predef.String] = {
    val r = scala.collection.mutable.ArrayBuffer[java.io.File]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!Set("target", ".git", "out", "build").contains(e.getName) && !java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".rs")) r += e
      }
    }
    rec(new java.io.File((testRoot / "resources").value.value))
    val files = r.toVector
    val step = scala.math.max(1, files.size / 400)
    files.indices.filter(_ % step == 0).map(i => new Predef.String(java.nio.file.Files.readAllBytes(files(i).toPath), "UTF-8"))
      .filter { text =>
        val idx = parse(text)._1
        idx.errorCount == 0 && idx.items.elements.count(_.kind == RustItemKind.Fn) >= 3
      }.take(60).toVector
  }

  def Set[T](xs: T*): scala.collection.immutable.Set[T] = scala.collection.immutable.Set(xs: _*)

  def parse(text: Predef.String): (RustIndex, Reporter) = {
    val reporter = Reporter.create
    (RustItemParser.parseText(None(), String(text), reporter), reporter)
  }

  def lossless(text: Predef.String): Predef.String = {
    val toks = RustLexer.lex(SourceText.create(None(), String(text)), Reporter.create)
    ParserCorpus.lossless(
      toks.tokens.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong, t.triviaStart.toLong, t.triviaEnd.toLong)),
      toks.trivia.elements.toVector.map(t => (t.span.offset.toLong, t.span.length.toLong)), toks.source.cis.size.toLong)
  }

  /** code-point offsets, as spans use */
  def cpLen(s: Predef.String): Long = s.codePointCount(0, s.length).toLong

  def cpInsert(s: Predef.String, cpOffset: Int, ins: Predef.String): Predef.String = {
    val i = s.offsetByCodePoints(0, cpOffset)
    s.substring(0, i) + ins + s.substring(i)
  }

  /** every declaration (nested ones included) with its kind, path, span, and name offset, the
    * offsets mapped by `f` */
  def allDecls(idx: RustIndex, f: Long => Long): Vector[(Predef.String, Predef.String, Long, Long, Long)] =
    idx.allItems.elements.toVector.map { i =>
      val s = f(i.span.offset.toLong)
      val e = f(i.span.offset.toLong + i.span.length.toLong)
      (i.kind.string.value, i.pathString.value, s, e - s, i.nameSpanOpt.map(n => f(n.offset.toLong)).getOrElse(-1L))
    }

  def topFns(idx: RustIndex): Vector[(Predef.String, Long, Boolean)] =
    idx.items.elements.toVector.filter(_.kind == RustItemKind.Fn)
      .map(f => (f.name.value, f.nameSpanOpt.get.offset.toLong, f.uncertain.value))

  val tests = Tests {

    * - {
      // criterion 1: seeded fuzz, at least 1,000 mutations
      val rnd = new scala.util.Random(20261214L)
      val inserts = Vector("{", "}", "(", ")", "[", "]", "/*", "*/", "\"", "'", "r#\"", "#", "fn ", "let ", ";", ",",
        "@@", "\u0000", "﻿", "é", "==>", "|", "<", ">>", "'a", "b'", "0x", "1.", "#[", "verus! {")
      var n = 0
      var crashes = Vector[Predef.String]()
      var lossy = 0
      val t0 = System.nanoTime
      for (text <- sample; _ <- 0 until 20) {
        val len = text.codePointCount(0, text.length)
        val m: Predef.String = rnd.nextInt(3) match {
          case 0 => text.substring(0, text.offsetByCodePoints(0, rnd.nextInt(len + 1)))
          case 1 if len > 0 =>
            val at = rnd.nextInt(len)
            val i = text.offsetByCodePoints(0, at)
            text.substring(0, i) + text.substring(text.offsetByCodePoints(i, 1))
          case _ => cpInsert(text, rnd.nextInt(len + 1), inserts(rnd.nextInt(inserts.size)))
        }
        n += 1
        try {
          parse(m)
          if (lossless(m).nonEmpty) lossy += 1
        } catch {
          case scala.util.control.NonFatal(e) => crashes :+= s"$e"
          case e: StackOverflowError => crashes :+= s"$e"
        }
      }
      println(s"[recovery] fuzz: mutations=$n over ${sample.size} files, crashes=${crashes.size}, lossy=$lossy, ${(System.nanoTime - t0) / 1000000} ms")
      for (c <- crashes.take(10)) println(s"[recovery] CRASH $c")
      assert(n >= 1000 && crashes.isEmpty && lossy == 0)
    }

    * - {
      // criterion 3, inside the envelope: lexically closed damage inside one function's body
      // (garbage, a stray closer, an unclosed opener bounded by the body, excessive nesting) and an
      // equal-length edit. Every declaration in the file must be preserved exactly, with spans
      // shifted by the edit; recovered regions stay inside the damaged function.
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val fns = idx.items.elements.toVector.filter(f => f.kind == RustItemKind.Fn && f.bodySpanOpt.nonEmpty)
        if (fns.size >= 3) {
          val victim = fns(fns.size / 2)
          val at = victim.bodySpanOpt.get.offset.toLong + 1
          val deep = "(" * 2000 + "x" + ")" * 2000 + ";"
          for ((label, ins, expectUncertain) <- Vector(
            ("garbage", " @ @ ; ", false), ("stray ')'", " ) ", false), ("unclosed '('", " g( ", false),
            ("deep nesting", deep, false))) {
            val mutated = cpInsert(text, at.toInt, ins)
            val (idx2, rep2) = parse(mutated)
            checked += 1
            if (!rep2.hasError) failures += s"$label: no diagnostic"
            val shift = cpLen(ins)
            val before = allDecls(idx, p => if (p >= at) p + shift else p)
            val after = allDecls(idx2, p => p)
            if (before != after) failures += s"$label: declarations changed: ${before.diff(after).take(2)} vs ${after.diff(before).take(2)}"
            if (idx2.allItems.elements.exists(_.uncertain.value) != expectUncertain) failures += s"$label: uncertainty flag"
            val vEnd = victim.span.offset.toLong + victim.span.length.toLong + shift
            val damage = idx2.regions.elements.filter(r => r.kind != org.sireum.hamr.codegen.common.parsers.RegionKind.Opaque ||
              r.reason == String("nesting limit"))
            val outside = damage.filter(r => r.span.offset.toLong < victim.span.offset.toLong ||
              r.span.offset.toLong + r.span.length.toLong > vEnd)
            if (outside.nonEmpty) failures += s"$label: region outside the damaged function: ${outside.head}"
          }
          // equal-length edit: one body character becomes '@' (offsets unchanged)
          val body = victim.bodySpanOpt.get
          val cps = text.codePoints.toArray
          val pos = (body.offset.toInt + 1 until (body.offset + body.length).toInt - 1).find(i => cps(i) == ' ')
          pos match {
            case scala.Some(p) =>
              val i = text.offsetByCodePoints(0, p)
              val eq = text.substring(0, i) + "@" + text.substring(i + 1)
              if (eq == text || cpLen(eq) != cpLen(text)) failures += "equal-length edit did not change one character"
              val (idx3, rep3) = parse(eq)
              checked += 1
              if (!rep3.hasError) failures += "equal-length edit: no diagnostic"
              if (allDecls(idx3, p => p) != allDecls(idx, p => p)) failures += "equal-length edit changed declarations"
            case _ =>
          }
        }
      }
      println(s"[recovery] inside envelope: cases=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[recovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }

    * - {
      // criterion 3, outside the envelope: an unterminated block comment, and a deleted `}`
      var checked = 0
      val failures = scala.collection.mutable.ArrayBuffer[Predef.String]()
      for (text <- sample) {
        val (idx, _) = parse(text)
        val fns = idx.items.elements.toVector.filter(f => f.kind == RustItemKind.Fn && f.bodySpanOpt.nonEmpty)
        if (fns.size >= 3) {
          checked += 1
          val victim = fns(fns.size / 2)
          val at = (victim.bodySpanOpt.get.offset + 1).toLong
          val beforeDamage = allDecls(idx, p => p).filter(d => d._3 + d._4 <= victim.span.offset.toLong)
          for ((label, mutated) <- Vector(
            ("unterminated comment", cpInsert(text, at.toInt, "/*")),
            ("missing '}'", {
              val close = (victim.bodySpanOpt.get.offset + victim.bodySpanOpt.get.length - 1).toInt
              val i = text.offsetByCodePoints(0, close)
              text.substring(0, i) + " " + text.substring(text.offsetByCodePoints(i, 1))
            }))) {
            val (idx2, rep2) = parse(mutated)
            if (!rep2.hasError) failures += s"$label: no diagnostic"
            if (lossless(mutated).nonEmpty) failures += s"$label: not lossless"
            val kept = allDecls(idx2, p => p).filter(d => d._3 + d._4 <= victim.span.offset.toLong)
            if (kept != beforeDamage) failures += s"$label: declarations before the damage changed"
            val exactAfter = idx2.allItems.elements.filter(i => i.span.offset.toLong > at && !i.uncertain.value)
            if (exactAfter.nonEmpty) failures += s"$label: ${exactAfter.size} later declaration(s) reported as exact"
            if (!victim.name.value.isEmpty && !idx2.allItems.elements.exists(i => i.name == victim.name && i.uncertain.value))
              failures += s"$label: the damaged function is not uncertain"
          }
        }
      }
      println(s"[recovery] outside envelope: files=$checked failures=${failures.size}")
      for (f <- failures.take(10)) println(s"[recovery] FAIL $f")
      assert(checked > 0 && failures.isEmpty)
    }
  }
}
