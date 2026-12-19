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

  /** arsit's sanitized name of a classifier segment (`.impl` -> `_impl`), as its name providers' */
  def san(x: Predef.String): Predef.String = org.sireum.hamr.codegen.common.StringUtil.sanitizeName(String(x)).value
  import GumboCConformRun._
  import GumboCOracle._
  import GumboCTestSupport._

  val modelsDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"

  /** Runs a model's predicates on both sides and asserts their conformance and coverage.
    * - `infeasible`: (aggregate, clause) pairs no input can attribute, each with its reason (checked to
    *   stay unattributed);
    * - `alwaysTrue`, `neverTrue`: the clauses (by key) that are never false nor failing, or never true
    *   (false or failing), each with its reason (checked against every evaluation: a declared clause
    *   seen otherwise is a mismatch, and so is an undeclared clause not seen both ways);
    * - `exemptAggregates`: aggregates (short names) whose attribution coverage is not asserted, each
    *   with its reason (their gaps are reported). */
  def run(dir: Predef.String, pkg: Predef.String, nVectors: Int, seed: Long,
          infeasible: SMap[(Predef.String, Predef.String), Predef.String] = SMap(),
          alwaysTrue: SMap[Predef.String, Predef.String] = SMap(),
          neverTrue: SMap[Predef.String, Predef.String] = SMap(),
          exemptAggregates: SMap[Predef.String, Predef.String] = SMap()): Unit = {
    val m = new GumboCModel(modelsDir / dir, pkg)
    val g = GumboCGenTest.generate(m)
    assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
    val arsit = GumboXArsit.build(modelsDir / dir, pkg)
    val jvm = new Jvm(arsit, m.types)
    val oracle = new GumboCOracle(m)
    val containerParams = GumboXArsit.classParams(arsit.slang / "src" / "main")
    // the clauses' integer and String literals are edge values too (as GumboCOracleTest's)
    val literals: Seq[scala.BigInt] = m.sources.flatMap(s =>
      "(?<![A-Za-z0-9_])-?[0-9]+(?![A-Za-z0-9_])".r.findAllIn(s.src.prettyST.render.value).map(scala.BigInt(_))).distinct
    val stringLiterals: Seq[Predef.String] = m.sources.flatMap(s =>
      "\"([^\"\\\\]*)\"".r.findAllMatchIn(s.src.prettyST.render.value).map(_.group(1)).filter(x => !x.matches("-?[0-9.]+"))).distinct
    def newGen(sd: Long): GumboCGen = new GumboCGen(sd, g.files0.stringCapacity.toInt, literals, stringLiterals)
    def outcome(r: Res): Predef.String = r match {
      case Ok(true) => "true"
      case Ok(false) => "false"
      case Err(k, _) => s"fails ($k)"
    }
    // the clauses ever false or failing, over every evaluation (search steps included)
    var everNonTrue = scala.collection.immutable.Set[Predef.String]()
    // the clauses' outcomes in the C-compared set (key -> outcomes)
    var outcomes = SMap[Predef.String, scala.collection.immutable.Set[Predef.String]]().withDefaultValue(scala.collection.immutable.Set())

    /** Whether a C Z_LIMIT at `site` (line:column) in the clause `key` of a thread is the C core's limit:
      * the expression oracle finds that the clause's value left int64_t there (2b-4's rule). */
    def zLimitConfirmed(t: org.sireum.hamr.codegen.common.symbols.AadlThread, vec: Vec, key: Predef.String, site: Predef.String): scala.Boolean = {
      val Array(_, kind, id) = key.split("\\|", 3)
      def src(l: Predef.String) = m.sources.find(s => s.label == l && s.thread.exists(_.path == t.path))
      def eval(l: Predef.String): scala.Option[(scala.Either[Fail, scala.Boolean], scala.Boolean)] = src(l).map { s =>
        val (r, _, beyond) = oracle.run(s.src, oracleEnv(t, vec, s.ctx.clause), s.ctx)
        (r, beyond.exists(b => s"${b.beginLine}:${b.beginColumn}" == site))
      }
      kind match {
        // a case: its assume, then its guarantee only where the assume holds (`assume ___>: guarantee`)
        case "compute case" =>
          eval(s"case $id assume") match {
            case scala.Some((_, true)) => true
            case scala.Some((scala.Right(true), _)) => eval(s"case $id guarantee").exists(_._2)
            case scala.Some(_) => false
            // a case without an assume: its guarantee alone
            case _ => eval(s"case $id guarantee").exists(_._2)
          }
        case "compute assume" => eval(s"assume $id").exists(_._2)
        case "compute guarantee" => eval(s"guarantee $id").exists(_._2)
        case "integration assume" | "integration guarantee" => eval(s"integration $id").exists(_._2)
        case "initialize guarantee" => eval(s"initialize $id").exists(_._2)
        case "handler guarantee" => eval(s"handler $id").exists(_._2)
        case _ => false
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
      val gen = newGen(seed)
      var vecs = vectors(gen, thread, states, nVectors)
      val module = jvm.module(Seq(thread.classifier.elements.head.value,
        s"${san(thread.classifier.elements.last.value)}_${tf.path.elements.drop(1).map(_.value).mkString("_")}_GumboX"))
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
          if (r != Ok(true)) everNonTrue += key(p)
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
          if (r != Ok(true)) everNonTrue += key(p)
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
      def attributions(vs: Seq[Vec], off: Int): Seq[((Predef.String, Predef.String), Int)] = {
        val saved = vecs
        vecs = vs
        memo = SMap()
        traced = Seq()
        // an aggregate's attributed clause; a clause's outcome (as (its key, "#<outcome>"))
        val r = for (vi <- vs.indices; p <- preds) yield {
          val (er, ek) = expect(vi, p)
          (if (p.leaf.isEmpty) (short(p), ek) else (key(p), s"#${outcome(er)}"), off + vi)
        }
        vecs = saved
        memo = SMap()
        r
      }
      val base = attributions(vecs, 0).map(_._1).toSet
      val pool = vectors(newGen(seed + 1000), thread, states, 20 * nVectors)
      var added = Seq[Vec]()
      var seen = base
      for (((pk, ek), vi) <- attributions(pool, 0) if !seen.contains((pk, ek)) && (ek != "-|-|-" || pk.contains("|"))) {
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
      var searched = Seq[Vec]()
      def leafKeysUnder(p: Pred): Seq[Predef.String] = leavesUnder(p)
      // (every clause not declared constant: a clause never yet false is searched for too)
      for (p <- preds if p.leaf.isEmpty && !exemptAggregates.contains(short(p)); l <- leafKeysUnder(p)
           if !seen.contains((short(p), l)) && !alwaysTrue.contains(l) && !infeasible.contains((short(p), l))) {
        // a generator of the target's own, seeded from its name: searching other targets (or adding
        // some) does not shift its path
        val searchGen = newGen(seed + 2000 + s"${short(p)}/$l".hashCode.toLong)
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
      println(s"$owner: ${searched.size} vectors found by the clause-directed search")
      vecs = vecs ++ searched

      // the container wrappers: arsit's container predicates, with arsit's containers
      val base0 = s"${san(thread.classifier.elements.last.value)}_${tf.path.elements.drop(1).map(_.value).mkString("_")}"
      val aadlPkg = thread.classifier.elements.head.value
      def preC(v: Vec): AnyRef = jvm.container(s"${base0}_PreState_Container_PS", aadlPkg, containerParams(s"${base0}_PreState_Container_PS"), v, thread, states)
      def postC(v: Vec): AnyRef = jvm.container(s"${base0}_PostState_Container_PS", aadlPkg, containerParams(s"${base0}_PostState_Container_PS"), v, thread, states)
      def byShort(n: Predef.String): scala.Option[Pred] = preds.find(p => short(p) == n)
      // (C call, arsit's name, arsit's arguments, the predicate it wraps)
      val wrappers: Seq[(Predef.String, Predef.String, Vec => Seq[Any], Pred)] =
        byShort("initialize_IEP_Post").toSeq.map(p => (s"${prefix}_initialize_IEP_Post_Container(&post)", "inititialize_IEP_Post_Container", (v: Vec) => Seq(postC(v)), p)) ++
          byShort("compute_CEP_Pre").toSeq.map(p => (s"${prefix}_compute_CEP_Pre_Container(&pre)", "compute_CEP_Pre_Container", (v: Vec) => Seq(preC(v)), p)) ++
          byShort("compute_CEP_Post").toSeq.map(p => (s"${prefix}_compute_CEP_Post_Container(&pre, &post)", "compute_CEP_Post_Container", (v: Vec) => Seq(preC(v), postC(v)), p))

      /** compares one C result with arsit's; `under`: the predicate whose attribution applies */
      def compare(build: Predef.String, vi: Int, label: Predef.String, c: CRes, j: Res, under: Pred): Unit = {
        def mismatch(what: Predef.String): Unit = mismatches :+= s"$build, vector $vi, $label: $what"
        (c.res, j) match {
          case (Ok(a), Ok(b)) =>
            if (a == b) count("agree")
            else if (c.nanSite >= 0) mismatch(s"C $a, arsit $b (C observed a NaN)")
            else mismatch(s"C $a, arsit $b")
          case (Err("Z_LIMIT", _), jr) =>
            // the C core's 64-bit limit: only where arsit's evaluation reaches C's clause (no earlier
            // failure) and the value really left int64_t there, along the clause's own path
            val tr = traceOf(vecs(vi), under)
            val reached = tr.exists(_._1 == c.clause) && !tr.takeWhile(_._1 != c.clause).exists(_._2.isInstanceOf[Err])
            if (reached && zLimitConfirmed(thread, vecs(vi), c.clause, c.site)) count("Z_LIMIT where the value left int64_t")
            else mismatch(s"C Z_LIMIT at ${c.site} in ${c.clause}, not confirmed on arsit's path; arsit $jr")
          case (Err(ck, _), Err(jk, jd)) =>
            if (ck == jk) count("fail alike") else mismatch(s"C fails with $ck, arsit with $jk ($jd)")
          case (Err(ck, _), Ok(b)) => mismatch(s"C fails with $ck, arsit $b")
          case (Ok(a), Err(jk, jd)) => mismatch(s"C $a, arsit fails with $jk ($jd)")
        }
        if (under.leaf.nonEmpty && build == "c11-ubsan") outcomes = outcomes + (key(under) -> (outcomes(key(under)) + outcome(j)))
        // a clause on its own names itself when it does not hold (alike on both sides)
        if (under.leaf.nonEmpty && ((c.res, j) match { case (Ok(false), Ok(false)) => true; case (Err(a, _), Err(b, _)) => a == b; case _ => false })) {
          if (c.clause != key(under)) mismatch(s"C names ${c.clause}, not the clause itself, ${key(under)}")
          else count("attributed alike")
        }
        // attribution: the clause C names against arsit's constituents
        if (under.leaf.isEmpty) {
          val (er, ek) = expect(vi, under)
          // the self-check: the constituents leaf by leaf give arsit's own result, error kind included
          val agrees = (er, j) match {
            case (Ok(a), Ok(b)) => a == b
            case (Err(a, _), Err(b, _)) => a == b
            case _ => false
          }
          if (!agrees) mismatch(s"leaf by leaf $er, but arsit's ${short(under)} gives $j")
          else if ((c.res, j) match { case (Ok(true), _) => false; case (Ok(a), Ok(b)) => a == b; case (Err(a, _), Err(b, _)) => a == b; case _ => false }) {
            if (c.clause != ek) mismatch(s"C names ${c.clause}, arsit's constituents $ek")
            else count("attributed alike")
            if (build == "c11-ubsan") cover(s"${short(under)} attributes", ek)
          }
        }
      }

      // the C side, three builds
      val harness = cHarness(tf, thread, vecs, wrappers.map(_._1))
      val nCalls = preds.size + wrappers.size
      for ((build, out) <- GumboCGenTest.build(g, s"conform-$dir-${tf.prefix.value}", harness)) {
        val cr = parseC(out)
        assert(cr.size == vecs.size * nCalls, s"$build: ${cr.size} results, expected ${vecs.size * nCalls}")
        for (vi <- vecs.indices) {
          for ((p, pi) <- preds.zipWithIndex) compare(build, vi, short(p), cr((vi, pi)), arsitRes(vi, p), p)
          for (((_, an, args, p), wi) <- wrappers.zipWithIndex)
            compare(build, vi, an, cr((vi, preds.size + wi)), jvm.call(module, an, args(vecs(vi))), p)
        }
      }
      for (p <- preds if p.leaf.isEmpty) {
        val missed = leavesUnder(p).filterNot(coverage(s"${short(p)} attributes").contains)
        val (constant, rest) = missed.partition(k => alwaysTrue.contains(k))
        val (known, real) = rest.partition(k => infeasible.contains((short(p), k)))
        if (constant.nonEmpty) gaps :+= s"$owner ${short(p)}: always true by design: ${constant.mkString(", ")}"
        for (k <- known) gaps :+= s"$owner ${short(p)}: $k cannot be attributed: ${infeasible((short(p), k))}"
        for (((ip, ik), why) <- infeasible if ip == short(p) && leavesUnder(p).contains(ik) && !missed.contains(ik))
          mismatches :+= s"$owner $ip: $ik was declared infeasible ($why) but is attributed"
        if (real.nonEmpty) {
          exemptAggregates.get(short(p)) match {
            case scala.Some(why) => gaps :+= s"$owner ${short(p)}: never attributed to ${real.mkString(", ")} (not asserted: $why)"
            case _ => mismatches :+= s"$owner ${short(p)}: never attributed to ${real.mkString(", ")}"
          }
        }
      }
    }

    // the datatype invariants' public functions: D_Inv_<T> and D_Inv_Guard_<T> against arsit's, or, for
    // a type arsit gives none (C only, e.g. Lone_i), against the expression oracle's evaluation of its
    // clauses (first failure, else first false; then fields and elements)
    {
      val invs = g.files0.invariants.elements
      def ikey(p: Pred): Predef.String = s"${p.leaf.get.owner.value}|${p.leaf.get.kind.value}|${p.leaf.get.id.value}"
      val objs = GumboXArsit.objects(arsit.slang / "src" / "main")
      def arsitHas(t: AadlType): scala.Boolean =
        objs.get(san(t.classifier.elements.last.value)).exists(_.exists(_.name == s"D_Inv_${san(t.classifier.elements.last.value)}"))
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
      def own(t: AadlType, v: Any): Seq[() => (Res, Predef.String)] =
        invOwn(t.name.value).map { p => () => {
          val r: Res =
            if (arsitHas(t)) jvm.call(jvm.module(t.classifier.elements.map(_.value)), s"${Gen.methodName(p.leaf.get.id).value}_Invariant", Seq(jvm.value(t, v)))
            else {
              val src = m.sources.find(x => x.label == s"invariant ${t.classifier.elements.last.value} ${p.leaf.get.id.value}").get
              oracle.run(src.src, Env(SMap.empty, SMap.empty, SMap.empty, SMap.empty, scala.Some(v), src.ctx.clause, false), src.ctx)._1 match {
                case scala.Right(b) => Ok(b)
                case scala.Left(f) => Err(f.kind, f.what)
              }
            }
          if (r != Ok(true)) everNonTrue += ikey(p)
          outcomes = outcomes + (ikey(p) -> (outcomes(ikey(p)) + outcome(r)))
          (r, ikey(p))
        }}
      def inv(t: AadlType, v: Any): (Res, Predef.String) = combine(own(t, v) ++ (t match {
        case r: RecordType => r.fields.entries.elements.collect { case (f, ft) if invOwn.contains(ft.name.value) => () => inv(ft, v.asInstanceOf[Rec].fields(f.value)) }
        case a: ArrayType if invOwn.contains(a.baseType.name.value) => v.asInstanceOf[Arr].elems.map(e => () => inv(a.baseType, e))
        case _ => Seq()
      }))
      val ig = newGen(seed + 3000)
      val values: Seq[Seq[(Any, Seq[Predef.String], scala.Boolean)]] = invs.map { case (t, _) =>
        (0 until nVectors).map { _ => val (v, st) = ig.value(t, "iv"); (v, st, ig.rnd.nextBoolean()) }
      }
      /** the expression oracle on one of t's own clauses for the value v: its result, and whether a
        * value left int64_t at `site` */
      def oracleClause(t: AadlType, p: Pred, v: Any, site: Predef.String): (Res, scala.Boolean) = {
        val src = m.sources.find(x => x.label == s"invariant ${t.classifier.elements.last.value} ${p.leaf.get.id.value}").get
        val (r, _, beyond) = oracle.run(src.src, Env(SMap.empty, SMap.empty, SMap.empty, SMap.empty, scala.Some(v), src.ctx.clause, false), src.ctx)
        (r match { case scala.Right(b) => Ok(b); case scala.Left(f) => Err(f.kind, f.what) }, beyond.exists(b => s"${b.beginLine}:${b.beginColumn}" == site))
      }
      /** Whether a C Z_LIMIT at `site` in the invariant clause `key`, on t's value v, is the C core's
        * limit: walking t's parts in their order (own clauses, fields, elements) up to the first part
        * that fails, an evaluation of that clause whose value left int64_t at `site` (2b-4's rule) */
      def invZ(t: AadlType, v: Any, key: Predef.String, site: Predef.String): scala.Boolean = {
        var failed = false
        def walk(t0: AadlType, v0: Any): scala.Boolean = {
          for (p <- invOwn(t0.name.value) if !failed) {
            val (r, beyond) = oracleClause(t0, p, v0, site)
            if (ikey(p) == key && beyond) return true
            if (r.isInstanceOf[Err]) failed = true
          }
          t0 match {
            case r: RecordType => r.fields.entries.elements.exists { case (f, ft) => invOwn.contains(ft.name.value) && !failed && walk(ft, v0.asInstanceOf[Rec].fields(f.value)) }
            case a: ArrayType if invOwn.contains(a.baseType.name.value) => v0.asInstanceOf[Arr].elems.exists(e => !failed && walk(a.baseType, e))
            case _ => false
          }
        }
        walk(t, v)
      }
      val clauseFns: Seq[Seq[Predef.String]] = invs.map(_._2.elements.map(_.name.value))
      val offsets = invs.indices.scanLeft(0)((o, ti) => o + 2 + clauseFns(ti).size)
      for ((build, out) <- GumboCGenTest.build(g, s"conform-$dir-invariants", invHarness(invs.map(_._1), clauseFns, values.map(_.map(x => (x._2, x._3)))))) {
        val cr = parseC(out)
        for (((t, ownPs), ti) <- invs.zipWithIndex; ((v, _, present), vi) <- values(ti).zipWithIndex) {
          val s0 = san(t.classifier.elements.last.value)
          val tm = if (arsitHas(t)) scala.Some(jvm.module(jvm.typeName(t))) else scala.None
          val (er, ek) = inv(t, v)
          val j: Res = tm.map(x => jvm.call(x, s"D_Inv_$s0", Seq(jvm.value(t, v)))).getOrElse(er)
          val jg: Res = tm.map(x => jvm.call(x, s"D_Inv_Guard_$s0", Seq(if (present) org.sireum.Some(jvm.value(t, v)) else org.sireum.None())))
            .getOrElse(if (present) er else Ok(true))
          // D_Inv, its guard, then each public clause function: (C, expected, label, the expected
          // attribution, the Z_LIMIT confirmation)
          val checks: Seq[(CRes, Res, Predef.String, (Res, Predef.String), (CRes => scala.Boolean))] =
            Seq((cr((vi, offsets(ti))), j, s"D_Inv_$s0", (er, ek), (c: CRes) => invZ(t, v, c.clause, c.site)),
              (cr((vi, offsets(ti) + 1)), jg, s"D_Inv_Guard_$s0", if (present) (er, ek) else (Ok(true), "-|-|-"),
                (c: CRes) => present && invZ(t, v, c.clause, c.site))) ++
              ownPs.elements.zipWithIndex.map { case (p, ci) =>
                val r: Res = tm.map(x => jvm.call(x, s"${Gen.methodName(p.leaf.get.id).value}_Invariant", Seq(jvm.value(t, v))))
                  .getOrElse(oracleClause(t, p, v, "")._1)
                (cr((vi, offsets(ti) + 2 + ci)), r, p.name.value, (r, ikey(p)),
                  (c: CRes) => c.clause == ikey(p) && oracleClause(t, p, v, c.site)._2)
              }
          for ((c, jr, label, expected, zOk) <- checks) {
            def mismatch(what: Predef.String): Unit = mismatches :+= s"$build, value $vi, $label: $what"
            (c.res, jr) match {
              case (Ok(a), Ok(b)) => if (a == b) count("agree") else mismatch(s"C $a, ${if (tm.nonEmpty) "arsit" else "the oracle"} $b")
              case (Err("Z_LIMIT", _), x) =>
                if (zOk(c)) count("Z_LIMIT where the value left int64_t")
                else mismatch(s"C Z_LIMIT at ${c.site} in ${c.clause}, not confirmed on the clauses' path; expected $x")
              case (Err(ck, _), Err(jk, jd)) => if (ck == jk) count("fail alike") else mismatch(s"C fails with $ck, expected $jk ($jd)")
              case (cres, x) => mismatch(s"C $cres, expected $x")
            }
            val agrees = (expected._1, jr) match {
              case (Ok(a), Ok(b)) => a == b
              case (Err(a, _), Err(b, _)) => a == b
              case _ => false
            }
            if (!agrees) mismatch(s"leaf by leaf ${expected._1}, but $label gives $jr")
            else if ((c.res, jr) match { case (Ok(true), _) => false; case (Ok(a), Ok(b)) => a == b; case (Err(a, _), Err(b, _)) => a == b; case _ => false }) {
              // the clause C names: the attributed one (a clause function's own)
              if (c.clause != expected._2) mismatch(s"C names ${c.clause}, the clauses ${expected._2}")
              else count("attributed alike")
            }
          }
        }
      }
    }

    // every clause's outcomes: true and false (or failing) in the compared vectors, unless declared
    for ((k, why) <- alwaysTrue if everNonTrue.contains(k)) mismatches :+= s"$k was declared always true ($why) but is not"
    for ((k, why) <- neverTrue if outcomes(k).contains("true")) mismatches :+= s"$k was declared never true ($why) but is"
    for ((k, os) <- outcomes.toSeq.sortBy(_._1)) {
      val hasTrue = os.contains("true")
      val hasNonTrue = os.exists(_ != "true")
      if (alwaysTrue.contains(k) || neverTrue.contains(k)) ()
      else if (!hasTrue || !hasNonTrue) mismatches :+= s"$k: only ${os.toSeq.sorted.mkString(", ")} in the compared vectors"
    }
    for (g0 <- gaps) println(g0)
    println(s"$dir: ${counts.toSeq.sorted.map { case (k, v) => s"$v $k" }.mkString(", ")}")
    println(s"$dir coverage:\n  ${coverage.toSeq.sortBy(_._1).map { case (k, v) => s"$k: ${v.toSeq.sorted.mkString(", ")}" }.mkString("\n  ")}")
    assert(mismatches.isEmpty, s"${mismatches.size} mismatches:\n${mismatches.take(40).mkString("\n")}")
  }

  val tests = Tests {
    * - run("conform", "gk", 200, 1, alwaysTrue = SMap(
      "top_impl_Instance.cp.t|compute guarantee|smallLits" -> "literal comparisons, and w8 + 1 != w8 and w16 + 1 != w16 under wrapping",
      "top_impl_Instance.cp.t|compute guarantee|wraps" -> "an unsigned w8 * 2 is never below 0",
      "top_impl_Instance.cp.t|compute guarantee|selfEq" -> "== compares bits: a float, a NaN included, equals itself"))
    * - run("gen", "gg", 200, 2, alwaysTrue = {
      def g(id: Predef.String) = s"top_impl_Instance.gp.t|compute guarantee|$id"
      SMap(g("pickA") -> "pick returns its first argument", g("nanA") -> "... | true", g("nanB") -> "... | true",
        g("kShadow") -> "the binder k ranges over 0 .. 3", g("nanF") -> "... | true",
        "top_impl_Instance.kp.kt|initialize guarantee|kInit" -> "the constant true",
        "top_impl_Instance.kp.kt|compute guarantee|kTrue" -> "the constant true")
    })
    * - run("sysml", "gc", 200, 3, infeasible = SMap(
      ("compute_CEP_Pre", "top_impl_Instance.pp.t|compute assume|convert") ->
        "the integration constraint aSmall (-10 <= a <= 10) precedes it and excludes a.toS16 >= 100"),
      alwaysTrue = {
        def g(id: Predef.String) = s"top_impl_Instance.pp.t|compute guarantee|$id"
        SMap(g("doubled") -> "twice(a) is a + a, wrapping alike", g("quantified") -> "every S8 is at least -128",
          g("enumerated") -> "Mode has only Idle and Run", g("floatBits") -> "... | true",
          g("portArray") -> "every S8 is at least -128", g("stateArray") -> "... | true",
          g("implications") -> "a >= 0 implies a > -1, eagerly and conditionally",
          g("apiParam") -> "Mode has only Idle and Run", g("eventArray") -> "every S8 is at least -128",
          g("outArray") -> "... | true", g("conditional") -> "(if a >= 0 then a else 0) is not negative",
          g("typedQuant") -> "... | true", g("wrappedLits") -> "... | true", g("noSend") -> "NoSend(pe) | MustSend(pe)")
      })
    // the expression oracle's edge model: its assumes contradict each other by design (convRange needs
    // x == 0, the earlier minDiv x < 0), so most cannot be the first false clause of the aggregates
    // that hold them; each is still covered true and false as a leaf, and the post-condition is asserted
    * - run("oracle", "go", 200, 4, exemptAggregates = {
      val why = "the assumes contradict each other by design (convRange needs x == 0, the earlier minDiv x < 0)"
      SMap("compute_CEP_Pre" -> why, "compute_CEP_T_Assm" -> why)
    }, neverTrue = SMap(
      "top_impl_Instance.op.t|compute assume|nonWrapped" -> "120 + 10 leaves Z8 (at most 127): it always fails",
      "top_impl_Instance.op.t|compute assume|quantForall" -> "its range 0 .. 4 indexes past Arr's 4 elements: false (an element is 7) or INDEX_RANGE"))
  }
}
