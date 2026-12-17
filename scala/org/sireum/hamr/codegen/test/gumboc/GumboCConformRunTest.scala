package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 3b: the C GUMBOX and arsit's GumboX run on the same vectors (GumboCConformRun).

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.GumboCGen.{Param, Pred}
import org.sireum.hamr.codegen.common.gumboc.{GumboCGen => Gen, GumboCTypes}
import org.sireum.hamr.codegen.common.types.{AadlType, ArrayType, RecordType}
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.test.TestSuite

import scala.collection.immutable.{Map => SMap}

class GumboCConformRunTest extends TestSuite {
  import GumboCConformRun._
  import GumboCOracle._
  import GumboCTestSupport._

  val modelsDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"

  /** Runs a model's predicates on both sides; returns the mismatches, the counts and the coverage. */
  /** `infeasible`: (aggregate, clause) pairs no input can attribute, each with its reason (checked to
    * be uncovered: a pair the search covers is reported); `attributionCoverage`: whether every other
    * pair must be covered (not for the oracle model, whose assumes contradict each other by design) */
  def run(dir: Predef.String, pkg: Predef.String, nVectors: Int, seed: Long,
          infeasible: SMap[(Predef.String, Predef.String), Predef.String] = SMap(),
          attributionCoverage: scala.Boolean = true): Unit = {
    val m = new GumboCModel(modelsDir / dir, pkg)
    val g = GumboCGenTest.generate(m)
    assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
    val arsit = GumboXArsit.build(modelsDir / dir, pkg)
    val jvm = new Jvm(arsit, m.types)
    val oracle = new GumboCOracle(m)

    /** Whether a C Z_LIMIT at `site` (line:column) in the clause `key` of a thread is the C core's limit:
      * the expression oracle finds that the clause's value left int64_t there (2b-4's rule). */
    def zLimitConfirmed(t: org.sireum.hamr.codegen.common.symbols.AadlThread, vec: Vec, key: Predef.String, site: Predef.String): scala.Boolean = {
      val Array(_, kind, id) = key.split("\\|", 3)
      val labels: Seq[Predef.String] = kind match {
        case "compute assume" => Seq(s"assume $id")
        case "compute guarantee" => Seq(s"guarantee $id")
        case "integration assume" | "integration guarantee" => Seq(s"integration $id")
        case "initialize guarantee" => Seq(s"initialize $id")
        case "handler guarantee" => Seq(s"handler $id")
        case "compute case" => Seq(s"case $id assume", s"case $id guarantee")
        case _ => Seq()
      }
      labels.exists { l =>
        m.sources.find(s => s.label == l && s.thread.exists(_.path == t.path)) match {
          case scala.Some(s) =>
            val (_, _, beyond) = oracle.run(s.src, oracleEnv(t, vec, s.ctx.clause), s.ctx)
            beyond.exists(b => s"${b.beginLine}:${b.beginColumn}" == site)
          case _ => false
        }
      }
    }
    val invTypes: SMap[Predef.String, AadlType] =
      SMap(g.files0.invariants.elements.map(d => GumboCTypes.mangle(d._1.classifier).value -> d._1): _*)
    val invOwn: SMap[Predef.String, Seq[Pred]] = SMap(g.files0.invariants.elements.map(d => d._1.name.value -> d._2.elements): _*)
    var mismatches = Seq[Predef.String]()
    var gaps = Seq[Predef.String]()
    var counts = SMap[Predef.String, Int]().withDefaultValue(0)
    def count(k: Predef.String): Unit = counts = counts + (k -> (counts(k) + 1))
    var coverage = SMap[Predef.String, scala.collection.immutable.Set[Predef.String]]().withDefaultValue(scala.collection.immutable.Set())
    def cover(k: Predef.String, what: Predef.String): Unit = coverage = coverage + (k -> (coverage(k) + what))

    for (tf <- g.files0.threads.elements) {
      val thread = m.symbolTable.getThreads().elements.find(_.path == tf.path).get
      val owner = tf.path.elements.map(_.value).mkString(".")
      val states: Seq[(Predef.String, AadlType)] = m.gcl(tf.path).toSeq.flatMap(_.annex.state.elements.map(v =>
        v.name.value -> m.types.typeMap.get(v.classifier).get))
      val gen = new GumboCGen(seed, g.files0.stringCapacity.toInt, Seq(), Seq())
      var vecs = vectors(gen, thread, states, nVectors)
      val module = jvm.module(Seq(thread.classifier.elements.head.value,
        s"${thread.classifier.elements.last.value}_${tf.path.elements.drop(1).map(_.value).mkString("_")}_GumboX"))
      val prefix = tf.prefix.value
      val preds = tf.preds.elements
      def short(p: Pred): Predef.String = p.name.value.stripPrefix(prefix + "_")
      def key(p: Pred): Predef.String = s"${p.leaf.get.owner.value}|${p.leaf.get.kind.value}|${p.leaf.get.id.value}"
      val byU: SMap[Predef.String, Pred] = SMap(preds.map(p => s"${p.name.value}_u" -> p): _*)

      // arsit's result of a predicate on a vector, memoized per vector; the leaf results evaluated, in
      // order, while an expectation is computed
      var memo = SMap[(Int, Predef.String), Res]()
      var traced = Seq[(Predef.String, Res)]()
      // the components the traced leaves read, by trace position (port:<p>, pre:<x>, post:<x>)
      var tracedReads = Seq[scala.collection.immutable.Set[Predef.String]]()
      var invComponent = scala.collection.immutable.Set[Predef.String]()
      def reads(q: Param): Predef.String = q.kind match {
        case Gen.Kind.StateVarPre => s"pre:${q.arsitName.value.stripPrefix("In_")}"
        case Gen.Kind.StateVar => s"post:${q.arsitName.value}"
        case _ => s"port:${portOf(q)}"
      }
      def arsitRes(vi: Int, p: Pred): Res = memo.getOrElse((vi, p.name.value), {
        val r = jvm.call(module, GumboCConformTest.arsitName(short(p)), p.params.elements.map(q => jvm.argument(q, vecs(vi))))
        memo = memo + ((vi, p.name.value) -> r)
        r
      })

      /** the result and clause arsit's constituents give, leaf by leaf: the first that fails, else the
        * first that is false (a guard or handler whose event is absent holds) */
      def combine(parts: Seq[() => (Res, Predef.String)]): (Res, Predef.String) = {
        var firstFalse: scala.Option[(Res, Predef.String)] = scala.None
        for (part <- parts) {
          val (r, k) = part()
          r match {
            case e: Err => return (e, k)
            case Ok(false) => if (firstFalse.isEmpty) firstFalse = scala.Some((r, k))
            case _ =>
          }
        }
        firstFalse.getOrElse((Ok(true), "-|-|-"))
      }
      def invExpect(t: AadlType, v: Any, vi: Int): (Res, Predef.String) = {
        val tm = jvm.module(t.classifier.elements.map(_.value))
        val own: Seq[() => (Res, Predef.String)] = invOwn(t.name.value).map(p => () => {
          val r = jvm.call(tm, s"${Gen.methodName(p.leaf.get.id).value}_Invariant", Seq(jvm.value(t, v)))
          traced :+= ((key(p), r))
          tracedReads :+= invComponent
          (r, key(p))
        })
        val parts: Seq[() => (Res, Predef.String)] = t match {
          case r: RecordType => r.fields.entries.elements.collect { case (f, ft) if invOwn.contains(ft.name.value) =>
            () => invExpect(ft, v.asInstanceOf[Rec].fields(f.value), vi) }
          case a: ArrayType if invOwn.contains(a.baseType.name.value) =>
            v.asInstanceOf[Arr].elems.map(e => () => invExpect(a.baseType, e, vi))
          case _ => Seq()
        }
        combine(own ++ parts)
      }
      def expect(vi: Int, p: Pred): (Res, Predef.String) = {
        if (p.leaf.nonEmpty) {
          val r = arsitRes(vi, p)
          traced :+= ((key(p), r))
          tracedReads :+= p.params.elements.map(reads).toSet
          return (r, key(p))
        }
        if (p.guard.nonEmpty) {
          val gq = p.params.elements.find(q => s"${q.cName.value}_present" == p.guard.get.value).get
          val port = thread.getPorts().elements.find(_.identifier.value == portOf(gq)).get
          val present = if (port.isInstanceOf[org.sireum.hamr.codegen.common.symbols.AadlDataPort]) true else vecs(vi).ports(portOf(gq))._1
          if (!present) return (Ok(true), "-|-|-")
        }
        combine(p.segments.elements.flatMap(_.calls.elements).map { c =>
          val fn = c.fn.value
          if (byU.contains(fn)) () => expect(vi, byU(fn))
          else {
            val guard = fn.startsWith("hamr_gx_D_Inv_Guard_")
            val t = invTypes(fn.stripSuffix("_u").stripPrefix(if (guard) "hamr_gx_D_Inv_Guard_" else "hamr_gx_D_Inv_"))
            // the argument: the caller's parameter with that value
            val q = p.params.elements.find(q => c.args.elements.map(_.render.value).contains(q.cName.value)).get
            () => {
              val (present, v): (scala.Boolean, Any) = q.kind match {
                case Gen.Kind.StateVarPre => (true, vecs(vi).pre(q.arsitName.value.stripPrefix("In_")))
                case Gen.Kind.StateVar => (true, vecs(vi).post(q.arsitName.value))
                case _ => val pv = vecs(vi).ports(portOf(q)); (pv._1, pv._2.get)
              }
              invComponent = scala.collection.immutable.Set(reads(q))
              if (guard && !present) (Ok(true), "-|-|-") else invExpect(t, v, vi)
            }
          }
        })
      }

      // the clauses under an aggregate (its constituents', recursively, and the invariants' it checks)
      def invLeaves(t: AadlType): Seq[Predef.String] = invOwn(t.name.value).map(key) ++ (t match {
        case r: RecordType => r.fields.values.elements.filter(ft => invOwn.contains(ft.name.value)).flatMap(invLeaves)
        case a: ArrayType if invOwn.contains(a.baseType.name.value) => invLeaves(a.baseType)
        case _ => Seq()
      })
      def leavesUnder(p: Pred): Seq[Predef.String] =
        if (p.leaf.nonEmpty) Seq(key(p))
        else p.segments.elements.flatMap(_.calls.elements).flatMap { c =>
          byU.get(c.fn.value) match {
            case scala.Some(q) => leavesUnder(q)
            case _ => invLeaves(invTypes(c.fn.value.stripSuffix("_u").stripPrefix("hamr_gx_D_Inv_Guard_").stripPrefix("hamr_gx_D_Inv_")))
          }
        }.distinct

      // conditioned sampling: from a larger pool of vectors (evaluated on the JVM only), the first that
      // makes each clause under an aggregate the aggregate's attributed clause, if the base vectors
      // do not (later clauses need the earlier ones to hold)
      var poolNonTrue = scala.collection.immutable.Set[Predef.String]()
      def attributions(vs: Seq[Vec], off: Int): Seq[((Predef.String, Predef.String), Int)] = {
        val saved = vecs
        vecs = vs
        memo = SMap()
        traced = Seq()
        val r = for (vi <- vs.indices; p <- preds) yield {
          val (er, ek) = expect(vi, p)
          ((short(p), ek), off + vi)
        }
        poolNonTrue = poolNonTrue ++ traced.collect { case (k, res) if res != Ok(true) => k }
        vecs = saved
        memo = SMap()
        r
      }
      val base = attributions(vecs, 0).map(_._1).toSet
      val pool = vectors(new GumboCGen(seed + 1000, g.files0.stringCapacity.toInt, Seq(), Seq()), thread, states, 20 * nVectors)
      var added = Seq[Vec]()
      var seen = base
      for (((pk, ek), vi) <- attributions(pool, 0) if ek != "-|-|-" && !seen.contains((pk, ek))) {
        seen = seen + ((pk, ek))
        added = added :+ pool(vi)
      }
      println(s"$owner: ${base.size} attributions from ${vecs.size} vectors, ${seen.size - base.size} more from ${added.size} of ${pool.size} pooled")
      vecs = vecs ++ added

      // clause-directed search (PLAN.md "3b coverage"): for each clause L under an aggregate p that no
      // vector attributes yet, mutate vectors so that the leaves before L hold and L is false or fails.
      // The score: the leaves holding from the start, before L's first occurrence.
      var lastReads = Seq[scala.collection.immutable.Set[Predef.String]]()
      var lastExpected: Predef.String = ""
      def traceOf(v: Vec, p: Pred): Seq[(Predef.String, Res)] = {
        val saved = vecs
        vecs = Seq(v)
        memo = SMap()
        traced = Seq()
        tracedReads = Seq()
        lastExpected = expect(0, p)._2
        val r = traced
        lastReads = tracedReads
        vecs = saved
        memo = SMap()
        r
      }
      /** the score, success, and the components the first blocking leaf reads (the focus) */
      def score(v: Vec, p: Pred, l: Predef.String): (Int, scala.Boolean, scala.collection.immutable.Set[Predef.String]) = {
        val tr = traceOf(v, p)
        val pos = tr.indexWhere(_._1 == l) match { case -1 => tr.size; case i => i }
        val lead = tr.takeWhile(_._2 == Ok(true)).size
        val focus: scala.collection.immutable.Set[Predef.String] =
          if (lead < pos && lead < lastReads.size) lastReads(lead)
          else if (pos < lastReads.size) lastReads(pos)
          else scala.collection.immutable.Set()
        // success: the clause attributed is L (the first failure, else the first false: a later failure
        // takes the attribution from a false L)
        (lead.min(pos), lastExpected == l, focus)
      }
      val searchGen = new GumboCGen(seed + 2000, g.files0.stringCapacity.toInt, Seq(), Seq())
      var nonTrue = scala.collection.immutable.Set[Predef.String]()  // the leaves seen false or failing anywhere
      var searched = Seq[Vec]()
      def leafKeysUnder(p: Pred): Seq[Predef.String] = leavesUnder(p)
      for (p <- preds if p.leaf.isEmpty; l <- leafKeysUnder(p) if !seen.contains((short(p), l)) && poolNonTrue.contains(l)) {
        var found: scala.Option[Vec] = scala.None
        var restart = 0
        while (found.isEmpty && restart < 8) {
          var v = withStmts(searchGen, thread, states, vectors(searchGen, thread, states, 1).head)
          var (sc, ok, focus) = score(v, p, l)
          var step = 0
          while (!ok && step < 3000) {
            val w = mutate(searchGen, thread, states, v, focus)
            val (sw, okw, fw) = score(w, p, l)
            // a worse vector now and then (some targets need two changes together: In(cnt) at its
            // maximum and cnt wrapped to its minimum, where either alone breaks `counts`)
            if (sw >= sc || okw || searchGen.rnd.nextInt(25) == 0) { v = w; sc = sw; ok = okw; focus = fw }
            step += 1
          }
          if (ok) found = scala.Some(v)
          restart += 1
        }
        for (v <- found) {
          searched :+= v
          seen = seen + ((short(p), l))
        }
      }
      // the leaves ever false or failing, over every vector evaluated so far
      // (every predicate's trace: the invariants' clauses are evaluated only under aggregates)
      for (v <- vecs ++ searched; p <- preds) {
        traceOf(v, p).foreach { case (k, r) => if (r != Ok(true)) nonTrue += k }
      }
      println(s"$owner: ${searched.size} vectors found by the clause-directed search")
      vecs = vecs ++ searched

      // the C side, three builds
      val harness = cHarness(tf, thread, vecs)
      for ((build, out) <- GumboCGenTest.build(g, s"conform-$dir-${tf.prefix.value}", harness)) {
        val cr = parseC(out)
        assert(cr.size == vecs.size * preds.size, s"$build: ${cr.size} results, expected ${vecs.size * preds.size}")
        for (vi <- vecs.indices; (p, pi) <- preds.zipWithIndex) {
          val c = cr((vi, pi))
          val j = arsitRes(vi, p)
          def mismatch(what: Predef.String): Unit = mismatches :+= s"$build, vector $vi, ${short(p)}: $what"
          (c.res, j) match {
            case (Ok(a), Ok(b)) =>
              if (a == b) count("agree")
              else if (c.nanSite >= 0) { count("NaN observed, verdicts differ"); mismatch(s"C $a, arsit $b (C observed a NaN)") }
              else mismatch(s"C $a, arsit $b")
            case (Err("Z_LIMIT", _), jr) =>
              // the C core's 64-bit limit: only where the value really left int64_t, at C's site
              if (zLimitConfirmed(thread, vecs(vi), c.clause, c.site)) count("Z_LIMIT where the value left int64_t")
              else mismatch(s"C Z_LIMIT at ${c.site} in ${c.clause}, not confirmed by the expression oracle; arsit $jr")
            case (Err(ck, _), Err(jk, jd)) =>
              if (ck == jk) count("fail alike") else mismatch(s"C fails with $ck, arsit with $jk ($jd)")
            case (Err(ck, _), Ok(b)) => mismatch(s"C fails with $ck, arsit $b")
            case (Ok(a), Err(jk, jd)) => mismatch(s"C $a, arsit fails with $jk ($jd)")
          }
          if (p.leaf.nonEmpty && build == "c11-ubsan") j match {
            case Ok(b) => cover(s"${short(p)}", if (b) "true" else "false")
            case Err(k, _) => cover(s"${short(p)}", s"fails ($k)")
          }
          // attribution: the clause C names against arsit's constituents
          if (p.leaf.isEmpty) {
            val (er, ek) = expect(vi, p)
            val agrees = (er, j) match {
              case (Ok(a), Ok(b)) => a == b
              case (Err(_, _), Err(_, _)) => true
              case _ => false
            }
            if (!agrees) mismatch(s"leaf by leaf $er, but arsit's ${short(p)} gives $j")
            else if ((c.res, j) match { case (Ok(true), _) => false; case (Ok(a), Ok(b)) => a == b; case (Err(_, _), Err(_, _)) => true; case _ => false }) {
              if (c.clause != ek) mismatch(s"C names ${c.clause}, arsit's constituents $ek")
              else count("attributed alike")
              if (build == "c11-ubsan") cover(s"${short(p)} attributes", ek)
            }
          }
        }
      }
      for (p <- preds if p.leaf.isEmpty) {
        val missed = leavesUnder(p).filterNot(coverage(s"${short(p)} attributes").contains)
        val (taut, rest) = missed.partition(k => !nonTrue.contains(k))
        val (known, real) = rest.partition(k => infeasible.contains((short(p), k)))
        if (taut.nonEmpty) gaps :+= s"$owner ${short(p)}: never false nor failing anywhere (tautologies): ${taut.mkString(", ")}"
        for (k <- known) gaps :+= s"$owner ${short(p)}: $k cannot be attributed: ${infeasible((short(p), k))}"
        for (((ip, ik), why) <- infeasible if ip == short(p) && leavesUnder(p).contains(ik) && !missed.contains(ik))
          mismatches :+= s"$owner $ip: $ik was declared infeasible ($why) but is attributed"
        if (real.nonEmpty) {
          if (attributionCoverage) mismatches :+= s"$owner ${short(p)}: never attributed to ${real.mkString(", ")}"
          else gaps :+= s"$owner ${short(p)}: never attributed to ${real.mkString(", ")} (not asserted for this model)"
        }
      }
    }
    for (g0 <- gaps) println(g0)
    println(s"$dir: ${counts.toSeq.sorted.map { case (k, v) => s"$v $k" }.mkString(", ")}")
    println(s"$dir coverage:\n  ${coverage.toSeq.sortBy(_._1).map { case (k, v) => s"$k: ${v.toSeq.sorted.mkString(", ")}" }.mkString("\n  ")}")
    assert(mismatches.isEmpty, s"${mismatches.size} mismatches:\n${mismatches.take(40).mkString("\n")}")
  }

  val tests = Tests {
    * - run("conform", "gk", 200, 1)
    * - run("gen", "gg", 200, 2)
    * - run("sysml", "gc", 200, 3, infeasible = SMap(
      ("compute_CEP_Pre", "top_impl_Instance.pp.t|compute assume|convert") ->
        "the integration constraint aSmall (-10 <= a <= 10) precedes it and excludes a.toS16 >= 100"))
    // the expression oracle's edge model: its assumes contradict each other by design (convRange needs
    // x == 0, the earlier minDiv x < 0), so most cannot be an aggregate's first false clause; each is
    // still covered true and false as a leaf
    * - run("oracle", "go", 200, 4, attributionCoverage = false)
  }
}
