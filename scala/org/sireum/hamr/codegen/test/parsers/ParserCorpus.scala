package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.util.test.{ITestResource, TestJSON}

/** Corpus helpers for the parser tests: most generated files of the test suites are not on disk
  * but inside the expected-result bundles (`expected/<suite>/<test>.json`, `TestResult` maps from
  * output path to content; RobustParsers-requirements.md §10, corpus construction). */
object ParserCorpus {

  /** Lossless check (§10 criterion 6): tokens (offset, length, triviaStart, triviaEnd) and trivia
    * (offset, length) tile `[0, size)` in order with no gap or overlap, and each token's leading
    * trivia are exactly the trivia between the previous token and it. Returns an error or "". */
  def lossless(tokens: Vector[(Long, Long, Long, Long)], trivia: Vector[(Long, Long)], size: Long): Predef.String = {
    var pos = 0L
    var nextTrivia = 0L
    for (((o, l, ts, te), idx) <- tokens.zipWithIndex) {
      if (ts != nextTrivia) return s"token $idx: leading trivia start $ts, expected $nextTrivia"
      var t = ts
      while (t < te) {
        val (to, tl) = trivia(t.toInt)
        if (to != pos) return s"trivia $t at $to, expected $pos"
        pos = to + tl
        t += 1
      }
      if (o != pos) return s"token $idx at $o, expected $pos"
      pos = o + l
      nextTrivia = te
    }
    if (nextTrivia != trivia.size.toLong) return s"${trivia.size - nextTrivia} trivia not attached to any token"
    if (pos != size) return s"covered $pos of $size"
    ""
  }

  /** (label: the bundle's path under `expected/` and the entry's path, content) of every inline bundle entry whose path
    * ends with one of `exts` */
  def bundleEntries(testRoot: Os.Path, exts: Vector[Predef.String]): Vector[(Predef.String, Predef.String)] = {
    val expected = testRoot / "resources" / "expected"
    val r = scala.collection.mutable.ArrayBuffer[(Predef.String, Predef.String)]()
    def rec(d: java.io.File): Unit = {
      val es = d.listFiles()
      if (es != null) for (e <- es.sortBy(_.getName)) {
        if (e.isDirectory) {
          if (!java.nio.file.Files.isSymbolicLink(e.toPath)) rec(e)
        } else if (e.getName.endsWith(".json")) {
          val text = new Predef.String(java.nio.file.Files.readAllBytes(e.toPath), java.nio.charset.StandardCharsets.UTF_8)
          TestJSON.toTestResult(String(text)) match {
            case Either.Left(tr) =>
              for ((path, res) <- tr.map.entries.elements) res match {
                case i: ITestResource if exts.exists(x => path.value.endsWith(x)) =>
                  // (labelled by the bundle's path under `expected/`: bundles in different folders share file names)
                  r += ((s"${e.getPath.stripPrefix(expected.value.value).stripPrefix("/")}::${path.value}", i.content.value))
                case _ =>
              }
            case _ =>
          }
        }
      }
    }
    if (expected.exists) rec(new java.io.File(expected.value.value))
    r.toVector
  }
}
