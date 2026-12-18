package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 3 (~/devel/archive/ros2-unit-testing/m1/step3/PLAN.md): the C GUMBOX against arsit's
// Slang GumboX, generated for the same models. 3a: signatures -- every predicate on each side has its
// counterpart (names mapped, exemptions derived from the models), with arsit's parameters in arsit's
// order, and every aggregate calls its constituents in arsit's order; the datatype invariants likewise.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.{GumboCGen, GumboCTypes}
import org.sireum.hamr.codegen.common.gumboc.GumboCGen.{Param, Pred}
import org.sireum.hamr.codegen.common.types.{ArraySizeKind, ArrayType, RecordType}
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.test.TestSuite

object GumboCConformTest {
  import GumboCTestSupport._

  /** arsit's spelling of a C predicate's name */
  def arsitName(short: Predef.String): Predef.String =
    if (short.startsWith("initialize_IEP_Post")) "inititialize_IEP_Post" + short.stripPrefix("initialize_IEP_Post") else short

  /** a C parameter's type as arsit prints it */
  def arsitType(p: Param): Predef.String = {
    val t = opt(p.valueType).map(_.name.value.replace("::", ".")).getOrElse("art.Empty")
    if (p.presence) s"Option[$t]" else t
  }

  /** The signature conformance of a model: the differences found (empty when it conforms) and what
    * was compared. */
  def signatures(m: GumboCModel, files: GumboCGen.Files, arsit: GumboXArsit.Project): (Seq[Predef.String], Seq[Predef.String]) = {
    val objs = GumboXArsit.objects(arsit.slang / "src" / "main")
    var diffs = Seq[Predef.String]()
    var notes = Seq[Predef.String]()
    // a type's arsit name (its classifier's last segment) by its mangled C name
    val simple = scala.collection.immutable.Map(m.types.typeMap.values.elements.map(t => GumboCTypes.mangle(t.classifier).value -> t.classifier.elements.last.value): _*)
    // every arsit thread object (enumerated from arsit's output, not from C's threads) has a C thread,
    // unless C reports that thread as having none
    def objName(t: org.sireum.hamr.codegen.common.symbols.AadlThread): Predef.String =
      s"${t.classifier.elements.last.value}_${t.path.elements.drop(1).map(_.value).mkString("_")}_GumboX"
    val cObjs = files.threads.elements.map(tf => objName(m.symbolTable.getThreads().elements.find(_.path == tf.path).get)).toSet
    val summary = files.summary.render.value
    for (t <- m.symbolTable.getThreads().elements if objs.contains(objName(t)) && !cObjs.contains(objName(t))) {
      if (!summary.contains(s"${t.path.elements.map(_.value).mkString(".")}: none (")) diffs = diffs :+ s"arsit's ${objName(t)} has no C thread, and C does not report why"
      else notes = notes :+ s"${objName(t)}: arsit only (${summary.linesIterator.find(_.contains(t.path.elements.map(_.value).mkString("."))).get.trim})"
    }
    for (o <- objs.keySet if o.endsWith("_GumboX") && !m.symbolTable.getThreads().elements.exists(t => objName(t) == o))
      diffs = diffs :+ s"arsit's $o is no thread of the model"
    for (tf <- files.threads.elements) {
      val thread = m.symbolTable.getThreads().elements.find(_.path == tf.path).get
      val obj = objName(thread)
      val ms = objs.getOrElse(obj, { diffs = diffs :+ s"no arsit object $obj"; Seq() })
      val byName = scala.collection.immutable.Map(ms.map(x => x.name -> x): _*)
      val prefix = tf.prefix.value
      def short(p: Pred): Predef.String = p.name.value.stripPrefix(prefix + "_")
      val preds = tf.preds.elements
      val cNames = preds.map(p => arsitName(short(p))).toSet ++
        Seq("initialize_IEP_Post" -> "inititialize_IEP_Post_Container", "compute_CEP_Pre" -> "compute_CEP_Pre_Container",
          "compute_CEP_Post" -> "compute_CEP_Post_Container").collect { case (a, w) if preds.exists(p => short(p) == a) => w }
      val functions: SSet = m.gcl(tf.path).toSeq.flatMap(_.annex.methods.elements.map(_.id.value)).toSet
      for (n <- byName.keySet -- cNames -- functions) diffs = diffs :+ s"$obj.$n: arsit only"
      // the container wrappers' parameters: arsit's containers, as the C wrappers take theirs
      val base0 = obj.stripSuffix("_GumboX")
      for ((w, ps) <- Seq(
        "inititialize_IEP_Post_Container" -> Seq(("post", s"${base0}_PostState_Container_PS")),
        "compute_CEP_Pre_Container" -> Seq(("pre", s"${base0}_PreState_Container_PS")),
        "compute_CEP_Post_Container" -> Seq(("pre", s"${base0}_PreState_Container_PS"), ("post", s"${base0}_PostState_Container_PS")));
           a <- byName.get(w) if a.params != ps)
        diffs = diffs :+ s"$obj.$w: arsit (${a.params.mkString(", ")}), C (${ps.mkString(", ")})"
      for (n <- cNames -- byName.keySet) diffs = diffs :+ s"$obj.$n: C only"
      for (p <- preds; a <- byName.get(arsitName(short(p)))) {
        val expected = p.params.elements.map(q => (q.arsitName.value, arsitType(q)))
        if (a.params != expected) diffs = diffs :+ s"$obj.${a.name}: arsit (${a.params.mkString(", ")}), C (${expected.mkString(", ")})"
        if (p.leaf.isEmpty) {
          def cCall(fn: Predef.String): Predef.String = {
            val f = fn.stripSuffix("_u")
            if (f.startsWith("hamr_gx_D_Inv_Guard_")) s"D_Inv_Guard_${simple(f.stripPrefix("hamr_gx_D_Inv_Guard_"))}"
            else if (f.startsWith("hamr_gx_D_Inv_")) s"D_Inv_${simple(f.stripPrefix("hamr_gx_D_Inv_"))}"
            else arsitName(f.stripPrefix(prefix + "_"))
          }
          val cOrder = p.segments.elements.flatMap(_.calls.elements.map(c => cCall(c.fn.value)))
          val aOrder = a.body.toSeq.flatMap(b => GumboXArsit.calls(b, n => byName.contains(n) || n.startsWith("D_Inv_")))
          if (cOrder != aOrder) diffs = diffs :+ s"$obj.${a.name}: arsit calls ${aOrder.mkString(", ")}; C ${cOrder.mkString(", ")}"
          notes = notes :+ s"$obj.${a.name}: ${aOrder.size} constituents"
        }
      }
      notes = notes :+ s"$obj: ${preds.size} predicates compared"
    }
    // the datatype invariants: D_Inv_<T> and D_Inv_Guard_<T> in the type's companion, calling arsit's
    // parts in order (a fixed array's size, the type's own clauses, fields and elements with one)
    val cInv = files.invariants.elements.map(_._1.name.value).toSet
    for ((t, own) <- files.invariants.elements) {
      val s = t.classifier.elements.last.value
      objs.get(s) match {
        case scala.Some(ms) if ms.exists(_.name == s"D_Inv_$s") =>
          val dinv = ms.find(_.name == s"D_Inv_$s").get
          if (!ms.exists(_.name == s"D_Inv_Guard_$s")) diffs = diffs :+ s"$s: arsit has no D_Inv_Guard_$s"
          // their signatures: (value: T) and (value: Option[T])
          val tn = t.name.value.replace("::", ".")
          if (dinv.params != Seq(("value", tn))) diffs = diffs :+ s"$s.D_Inv_$s: arsit (${dinv.params.mkString(", ")}), C (value, $tn)"
          for (gd <- ms.find(_.name == s"D_Inv_Guard_$s") if gd.params != Seq(("value", s"Option[$tn]")))
            diffs = diffs :+ s"$s.D_Inv_Guard_$s: arsit (${gd.params.mkString(", ")}), C (value, Option[$tn])"
          // each own clause's public function: arsit's <id>_Invariant(value: T)
          for (p <- own.elements) {
            val n = s"${GumboCGen.methodName(p.leaf.get.id).value}_Invariant"
            ms.find(_.name == n) match {
              case scala.Some(x) if x.params != Seq(("value", tn)) => diffs = diffs :+ s"$s.$n: arsit (${x.params.mkString(", ")}), C (value, $tn)"
              case scala.Some(_) =>
              case _ => diffs = diffs :+ s"$s.$n: C only (C's ${p.name.value})"
            }
          }
          val expected: Seq[Predef.String] =
            (t match {
              case a: ArrayType if a.kind == ArraySizeKind.Fixed => Seq("__fixedArraySizeInvariant")
              case _ => Seq()
            }) ++ own.elements.map(p => s"${GumboCGen.methodName(p.leaf.get.id).value}_Invariant") ++
              (t match {
                case r: RecordType => r.fields.entries.elements.collect { case (f, ft) if cInv.contains(ft.name.value) => s"__field_${f.value}_Invariant" }
                case a: ArrayType if cInv.contains(a.baseType.name.value) => Seq("__elementsInvariant")
                case _ => Seq()
              })
          val got = dinv.body.toSeq.flatMap(b => GumboXArsit.calls(b, n => n.endsWith("Invariant")))
          if (got != expected) diffs = diffs :+ s"$s.D_Inv_$s: arsit calls ${got.mkString(", ")}; C ${expected.mkString(", ")}"
          notes = notes :+ s"invariant $s: ${got.size} parts"
        case _ => notes = notes :+ s"invariant $s: C only (arsit emits no D_Inv_$s)"
      }
    }
    for ((o, ms) <- objs; d <- ms if d.name == s"D_Inv_$o" && !files.invariants.elements.exists(_._1.classifier.elements.last.value == o))
      diffs = diffs :+ s"$o: arsit has D_Inv_$o, C has none"
    (diffs, notes)
  }
}

class GumboCConformTest extends TestSuite {
  import GumboCConformTest._

  val modelsDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"

  def conformSignatures(dir: Predef.String, pkg: Predef.String): Unit = {
    val m = new GumboCModel(modelsDir / dir, pkg)
    val g = GumboCGenTest.generate(m)
    assert(!g.msgs.exists(_.startsWith("error")), g.msgs.mkString("\n"))
    val arsit = GumboXArsit.build(modelsDir / dir, pkg)
    // the compiled GumboX objects and arsit's art come from the project, not from sireum.jar
    for (tf <- g.files0.threads.elements) {
      val thread = m.symbolTable.getThreads().elements.find(_.path == tf.path).get
      val cls = s"$pkg.${thread.classifier.elements.head.value}.${thread.classifier.elements.last.value}_${tf.path.elements.drop(1).map(_.value).mkString("_")}_GumboX$$"
      assert(arsit.loader.loadClass(cls).getClassLoader eq arsit.loader, cls)
    }
    assert(arsit.loader.loadClass("art.Empty").getClassLoader eq arsit.loader, "art.Empty")
    val (diffs, notes) = signatures(m, g.files0, arsit)
    println(notes.mkString("\n"))
    assert(diffs.isEmpty, diffs.mkString("\n"))
  }

  val tests = Tests {
    * - conformSignatures("sysml", "gc")
    * - conformSignatures("gen", "gg")
    * - conformSignatures("oracle", "go")
    * - conformSignatures("conform", "gk")
  }
}
