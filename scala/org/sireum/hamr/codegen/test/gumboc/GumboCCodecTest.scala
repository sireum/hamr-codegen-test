package org.sireum.hamr.codegen.test.gumboc

// Milestone 1, step 4 (~/devel/archive/ros2-unit-testing/m1/step4/PLAN.md): the container codec.
// 4d: the rawBits sidecar (rawbits(); exact round trips in roundtrip()); the CBOR test backend (cbor();
// roundtrip() runs it too, exact and with each capability masked); the replay envelope (envelope()).
// 4b-1: the value descriptors (GumboCDesc) and the sergen JSON backend's tags (SergenJsonCodecGen),
// over the GumboC models (the codec model has keyword-named fields, a port and a state variable) and
// two AADL GumboTest models (.impl classifiers, several packages):
// - against arsit's generated Slang: every container's and record's fields (names, order, Slang
//   types, options), every tag's full package-relative name, every enum's elements in order;
// - the hashes: the schema's is the JDK's SHA3-256 of the schema text; each root's and each sergen
//   annotation hash are recomputed here from the schema text alone (an independent closure); a
//   root's hashes do not change when the other threads are left out;
// - in C (C11 under UBSan, portable C11, C++17): every field's offset and size are the C member's
//   (offsetof, sizeof, by this test's own name mapping); the tables, walked from hamr_gumbox_descs,
//   print what the JVM model says; no field lies outside its value or overlaps another.

import org.sireum._
import org.sireum.hamr.codegen.common.gumboc.{GumboCDesc, GumboCTypes, SergenJsonCodecGen}
import org.sireum.hamr.codegen.test.microkit.MicrokitTestUtil
import org.sireum.lang.{ast => AST}
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

object GumboCCodecTest {
  import GumboCTestSupport._

  val gumboC: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboC"
  val gumboTest: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "GumboTest"

  case class Spec(name: Predef.String, dir: Os.Path, pkg: Predef.String, json: Predef.String = "top_impl_Instance.json")

  /** models with C GUMBOX threads, their arsit base packages and AIR files */
  val models: Seq[Spec] = Seq(
    Spec("codec", gumboC / "codec", "gd"),
    Spec("conform", gumboC / "conform", "gk"),
    Spec("gen", gumboC / "gen", "gg"),
    Spec("sysml", gumboC / "sysml", "gc"),
    Spec("oracle", gumboC / "oracle", "go"),
    Spec("integration-contracts", gumboTest / "integration-contracts", "gic", "Integration_Contracts_s_impl_Instance.json"),
    Spec("isolette", gumboTest / "isolette" / "aadl", "giso", "Isolette_isolette_single_sensor_Instance.json"))

  /** a C program checking every field's offset and size against its C member (`checks`), then
    * printing every descriptor (walking hamr_gumbox_descs) and the sergen tags and hashes, after
    * checking each one's layout */
  def dumpMain(checks: Seq[Predef.String]): Predef.String =
    s"""#include <stdio.h>
       |#include <stdlib.h>
       |#include "hamr_gumbox_desc.h"
       |#include "hamr_gumbox_sergen_json.h"
       |${checks.filter(_.startsWith("#include")).mkString("\n")}
       |
       |#define CHECK(c) do { if (!(c)) { printf("OFFSET %s\\n", #c); exit(1); } } while (0)
       |
       |static void offsets(void) {
       |${checks.filterNot(_.startsWith("#include")).map("  " + _).mkString("\n")}
       |}
       |""".stripMargin +
    """
      |static void fail(const hamr_desc *d, const char *what) {
      |  printf("LAYOUT %s: %s\n", d->name, what);
      |  exit(1);
      |}
      |
      |/* every field's storage lies inside the value, no two fields' storage overlap */
      |static void layout(const hamr_desc *d) {
      |  for (uint32_t i = 0; i < d->n_fields; i++) {
      |    const hamr_field *f = &d->fields[i];
      |    uint32_t lo[2] = {f->offset, f->present_offset};
      |    uint32_t hi[2] = {f->offset == HAMR_DESC_NO_STORAGE ? 0 : f->offset + f->type->size,
      |                      f->present_offset == HAMR_DESC_NO_STORAGE ? 0 : f->present_offset + (uint32_t) sizeof(bool)};
      |    for (int a = 0; a < 2; a++) {
      |      if (lo[a] == HAMR_DESC_NO_STORAGE) continue;
      |      if (hi[a] > d->size) fail(d, "a field outside the value");
      |      for (uint32_t j = 0; j < d->n_fields; j++) {
      |        const hamr_field *g = &d->fields[j];
      |        uint32_t glo[2] = {g->offset, g->present_offset};
      |        uint32_t ghi[2] = {g->offset == HAMR_DESC_NO_STORAGE ? 0 : g->offset + g->type->size,
      |                           g->present_offset == HAMR_DESC_NO_STORAGE ? 0 : g->present_offset + (uint32_t) sizeof(bool)};
      |        for (int b = 0; b < 2; b++) {
      |          if (glo[b] == HAMR_DESC_NO_STORAGE || (i == j && a == b)) continue;
      |          if (lo[a] < ghi[b] && glo[b] < hi[a]) fail(d, "two fields overlap");
      |        }
      |      }
      |    }
      |    if ((f->offset == HAMR_DESC_NO_STORAGE) != (f->type->kind == HAMR_K_EMPTY)) fail(d, "storage of a pure event");
      |    if (f->present_offset != HAMR_DESC_NO_STORAGE && d->kind != HAMR_K_CONTAINER) fail(d, "an option outside a container");
      |  }
      |  if (d->kind == HAMR_K_ARRAY && (d->elems_offset + d->length * d->elem->size > d->size || d->length == 0)) fail(d, "array elements");
      |  if (d->kind == HAMR_K_STRING && (d->bytes_offset + d->capacity > d->size || d->bytes_offset < sizeof(uint32_t))) fail(d, "String bytes");
      |  if ((d->size == 0) != (d->kind == HAMR_K_EMPTY)) fail(d, "size");
      |  if ((d->kind == HAMR_K_CONTAINER) != (d->role != HAMR_ROLE_NONE) || (d->schema == NULL) != (d->thread == NULL) ||
      |      (d->schema == NULL) != (d->role == HAMR_ROLE_NONE)) fail(d, "root members");
      |}
      |
      |int main(void) {
      |  offsets();
      |  if (hamr_gumbox_sergen_json_annotations.n != HAMR_GUMBOX_DESC_COUNT) {
      |    printf("annotations: %u tags\n", (unsigned) hamr_gumbox_sergen_json_annotations.n);
      |    return 1;
      |  }
      |  printf("M %s\n", HAMR_GUMBOX_SCHEMA);
      |  for (uint32_t i = 0; i < HAMR_GUMBOX_DESC_COUNT; i++) {
      |    const hamr_desc *d = hamr_gumbox_descs[i];
      |    if (d->id != i) {
      |      printf("descriptor %u has id %u\n", (unsigned) i, (unsigned) d->id);
      |      return 1;
      |    }
      |    layout(d);
      |    const char *t = hamr_gumbox_sergen_json_annotations.tags[i];
      |    printf("D %u %u %s %s\n", (unsigned) d->id, (unsigned) d->kind, d->name, t != NULL ? t : "-");
      |    for (uint32_t j = 0; j < d->n_fields; j++) {
      |      const hamr_field *f = &d->fields[j];
      |      printf("F %s %u %d %d\n", f->name, (unsigned) f->type->id, f->offset != HAMR_DESC_NO_STORAGE,
      |             f->present_offset != HAMR_DESC_NO_STORAGE);
      |    }
      |    if (d->kind == HAMR_K_ARRAY) printf("A %u %u\n", (unsigned) d->length, (unsigned) d->elem->id);
      |    for (uint32_t j = 0; j < d->n_names; j++) printf("E %s\n", d->names[j]);
      |    if (d->kind == HAMR_K_STRING) printf("S %u\n", (unsigned) d->capacity);
      |    if (d->schema != NULL) printf("R %s %s %u\n", d->schema, d->thread, (unsigned) d->role);
      |    const char *h = hamr_gumbox_sergen_json_annotations.root_hashes[i];
      |    if (h != NULL) printf("H %s\n", h);
      |  }
      |  printf("descriptors: %u\n", (unsigned) HAMR_GUMBOX_DESC_COUNT);
      |  return 0;
      |}
      |""".stripMargin

  /** the offset and size checks of every field, by this test's own mapping from Slang names to C
    * members: container `api_x` -> `api_<x>`, `In_s` -> `In_<s>`, post-state `s` -> `post_<s>`, a
    * record's field `f` -> `<f>` (each name keyword-renamed, `GumboCTypes.fieldName`) */
  def offsetChecks(m: GumboCDesc.Model, threadHeaders: Seq[Predef.String]): Seq[Predef.String] = {
    def kw(n: Predef.String): Predef.String = GumboCTypes.fieldName(String(n)).value
    threadHeaders.map(h => s"""#include "$h"""") ++ m.descs.elements.flatMap { d =>
      val sym = d.symbol.value
      val ct = d.cType.value
      d.fields.elements.zipWithIndex.flatMap { case (f, i) =>
        val n = f.name.value
        val member =
          if (d.kind == GumboCDesc.Kind.Container) {
            if (n.startsWith("api_")) s"api_${kw(n.stripPrefix("api_"))}"
            else if (n.startsWith("In_")) s"In_${kw(n.stripPrefix("In_"))}"
            else s"post_${kw(n)}"
          } else kw(n)
        (if (f.storage.value) Seq(
          s"CHECK($sym.fields[$i].offset == (uint32_t) offsetof($ct, $member));",
          s"CHECK($sym.fields[$i].type->size == (uint32_t) sizeof((($ct *) 0)->$member));")
        else Seq(s"CHECK($sym.fields[$i].offset == HAMR_DESC_NO_STORAGE);")) ++
          (if (f.option.value) Seq(s"CHECK($sym.fields[$i].present_offset == (uint32_t) offsetof($ct, ${member}_present));")
          else Seq(s"CHECK($sym.fields[$i].present_offset == HAMR_DESC_NO_STORAGE);"))
      }
    }
  }

  /** what dumpMain prints for a model */
  def expectedDump(m: GumboCDesc.Model, rootHashes: scala.collection.immutable.Map[Predef.String, Predef.String]): Seq[Predef.String] = {
    val gen = SergenJsonCodecGen()
    val ids = scala.collection.immutable.Map(m.descs.elements.map(d => d.key.value -> d.id.toInt): _*)
    Seq(s"M ${m.schemaHash}") ++ m.descs.elements.flatMap { d =>
      Seq(s"D ${d.id} ${d.kind.ordinal.toInt + 1} ${d.key} ${opt(gen.tag(d)).map(_.value).getOrElse("-")}") ++
        d.fields.elements.map(f => s"F ${f.name} ${ids(f.tpe.value)} ${if (f.storage.value) 1 else 0} ${if (f.option.value) 1 else 0}") ++
        (if (d.kind == GumboCDesc.Kind.Array) Seq(s"A ${d.length} ${ids(d.elem.value)}") else Seq()) ++
        d.names.elements.map(n => s"E $n") ++
        (if (d.kind == GumboCDesc.Kind.String) Seq(s"S ${m.capacity}") else Seq()) ++
        opt(d.rootOpt).map(r => s"R ${r.rootHash} ${r.path.elements.mkString(".")} ${if (r.isPre.value) 1 else 2}").toSeq ++
        rootHashes.get(d.key.value).map(h => s"H $h").toSeq
    } ++ Seq(s"descriptors: ${m.descs.size}")
  }

  /** sergen's own text (org.sireum.Json.Printer, rendered compact and pretty) of layout_main.c's value */
  def layoutExpected: (Predef.String, Predef.String) = {
    import org.sireum.Json.Printer._
    def obj(fs: (Predef.String, ST)*): ST = printObject(ISZ(fs.map(p => (String(p._1), p._2)): _*))
    def str(t: Predef.String): ST = printString(String(t))
    def ch(c: Int): ST = printC(org.sireum.C(c))
    def i(n: Int): ST = printZ(Z(n))
    def enm(m: Predef.String): ST = obj("type" -> str("P.Mode"), "value" -> str(m))
    def arr(a: Int*): ST = obj("type" -> str("P.Arr"), "value" -> printIS(T, ISZ(a.map(i): _*)))
    def rec(x: Int, m: Predef.String, a: Int*): ST = obj("type" -> str("P.Rec"), "x" -> i(x), "m" -> enm(m), "arr" -> arr(a: _*))
    def arrArr(a: Seq[Int], b: Seq[Int]): ST = obj("type" -> str("P.ArrArr"), "value" -> printIS(F, ISZ(arr(a: _*), arr(b: _*))))
    def some(v: ST): ST = obj("type" -> str("Some"), "value" -> v)
    val none = obj("type" -> str("None"))
    val empty = obj("type" -> str("art.Empty"))
    val top = obj(
      "type" -> str("P.C_PreState_Container_PS"),
      "a" -> i(-5),
      "s" -> str("a\"b/\\\u0001\u007F\u00FF\u00FE\u00E9\u20AC\uD83D\uDE00\t\u0080\u00A0\uFFFF"),
      "ch" -> ch(0x1F600),
      "ev" -> some(empty),
      "en" -> none,
      "er" -> some(rec(-1, "Idle", 1, -2, 3)),
      "ei" -> some(i(3)),
      "r" -> rec(7, "Stop", 4, 5, -6),
      "ra" -> obj("type" -> str("P.RecArr"), "value" -> printIS(F, ISZ(rec(-1, "Idle", 1, -2, 3), rec(7, "Stop", 4, 5, -6)))),
      "aa" -> arrArr(Seq(1, 2, 3), Seq(4, 5, 6)),
      "aaa" -> obj("type" -> str("P.AAA"), "value" -> printIS(F, ISZ(arrArr(Seq(1, 2, 3), Seq(4, 5, 6)), arrArr(Seq(7, 8, 9), Seq(10, 11, 12))))),
      // a lone surrogate as is; Characters outside Unicode as the placeholder U+FFFD
      "ca" -> obj("type" -> str("P.CA"), "value" -> printIS(T, ISZ(ch('/'), ch(0), ch(0xD800), ch(0xFFFD), ch(0xFFFD)))),
      "sa" -> obj("type" -> str("P.SA"), "value" -> printIS(T, ISZ(str("x y"), str(""), str("\b\f\n\r\u001F")))),
      "ba" -> obj("type" -> str("P.BA"), "value" -> printIS(T, ISZ(printB(T), printB(F)))),
      "ea" -> obj("type" -> str("P.EA"), "value" -> printIS(F, ISZ(enm("Idle"), enm("\u03A9")))),
      "fa" -> obj("type" -> str("P.FA"), "value" -> printIS(T, ISZ(printF32(F32(Float.NaN)), printF32(F32(Float.PositiveInfinity)),
        printF32(F32(Float.NegativeInfinity))))),
      "g" -> printF64(F64(Double.NegativeInfinity)))
    (top.renderCompact.value, top.render.value.replace("\r\n", "\n"))
  }

  /** the CBOR test backend (4d-2), test resources */
  lazy val cborSources: Seq[(Predef.String, Predef.String)] =
    Seq("hamr_codec_cbor.h", "hamr_codec_cbor.c").map(n => n -> (MicrokitTestUtil.resourcesDir / "gumboc" / n).read.value)

  /** the reader check's C program (test resources gumboc/roundtrip_main.c) */
  lazy val roundtripMain: Predef.String = (MicrokitTestUtil.resourcesDir / "gumboc" / "roundtrip_main.c").read.value

  /** the writer check's C program (test resources gumboc/writer_main.c) */
  lazy val writerMain: Predef.String = (MicrokitTestUtil.resourcesDir / "gumboc" / "writer_main.c").read.value

  def sha3(s: Predef.String): Predef.String =
    java.security.MessageDigest.getInstance("SHA3-256").digest(s.getBytes("UTF-8")).map(b => f"${b & 0xff}%02x").mkString

  /** the keys a schema line refers to */
  def refs(line: Predef.String): Seq[Predef.String] =
    if (line.contains("{") && !line.contains(" enum {"))
      line.substring(line.indexOf('{') + 1, line.lastIndexOf('}')).split(", ").toSeq.filter(_.nonEmpty)
        .map(x => x.substring(x.indexOf(": ") + 2).stripPrefix("option "))
    else if (line.contains(" array ")) Seq(line.split(' ').last)
    else Seq()

  /** an arsit declaration: a datatype's parameters (name, Slang type), or an enum's elements */
  case class Decl(params: Seq[(Predef.String, Predef.String)], elements: Seq[Predef.String], isEnum: scala.Boolean)

  /** every @datatype class and @enum object of arsit's Slang, by its name relative to the base package */
  def arsitDecls(dir: Os.Path): scala.collection.immutable.Map[Predef.String, Decl] = {
    var r = scala.collection.immutable.Map[Predef.String, Decl]()
    for (f <- Os.Path.walk(dir, F, F, (p: Os.Path) => p.ext == String("scala")).elements if f.read.value.trim.startsWith("// #Sireum")) {
      val reporter = Reporter.create
      org.sireum.lang.parser.Parser.parseTopUnit[AST.TopUnit.Program](f.read, F, F, Some(f.toUri), reporter) match {
        case org.sireum.Some(p) =>
          val pkg = p.packageName.ids.elements.map(_.value.value).drop(1)
          for (s <- p.body.stmts.elements) s match {
            case a: AST.Stmt.Adt if !a.isRoot =>
              r = r + ((pkg :+ a.id.value.value).mkString(".") ->
                Decl(a.params.elements.map(x => x.id.value.value -> x.tipe.prettyST.render.value), Seq(), false))
            case e: AST.Stmt.Enum =>
              r = r + ((pkg :+ e.id.value.value).mkString(".") -> Decl(Seq(), e.elements.elements.map(_.value.value), true))
            case _ =>
          }
        case _ => sys.error(s"cannot parse $f")
      }
    }
    r
  }

  /** arsit's Slang type of a value of the descriptor `key` */
  def arsitType(m: GumboCDesc.Model, key: Predef.String): Predef.String = {
    val d = m.get(String(key))
    val tag = opt(SergenJsonCodecGen().tag(d)).map(_.value).getOrElse("")
    d.kind match {
      case GumboCDesc.Kind.Bool => "B"
      case GumboCDesc.Kind.Char => "C"
      case GumboCDesc.Kind.String => "String"
      case GumboCDesc.Kind.Enum => s"$tag.Type"
      case GumboCDesc.Kind.Record | GumboCDesc.Kind.Array | GumboCDesc.Kind.Empty => tag
      case k => GumboCDesc.kindWord(k).value.toUpperCase
    }
  }
}

class GumboCCodecTest extends TestSuite {
  import GumboCCodecTest._
  import GumboCTestSupport._

  def descriptors(spec: Spec): Unit = {
    val dir = spec.name
    val g = GumboCGenTest.generate(new GumboCModel(spec.dir, spec.pkg, spec.json))
    val m = opt(g.files0.descModel).getOrElse(sys.error(s"$dir: no descriptors:\n${g.msgs.mkString("\n")}"))
    val sergen = g.files0.codecs.elements.find(_.id == String("sergen-json")).get
    val annHashes = sergen.annotationsHashes.elements.map(x => x._1.value -> x._2.value).toMap
    val gen = SergenJsonCodecGen()

    // the hashes, recomputed from the schema text alone
    assert(!m.schema.value.contains("\r"), s"$dir: a CR in the schema")
    assert(sha3(m.schema.value) == m.schemaHash.value, s"$dir: the schema hash is not the SHA3-256 of the schema")
    val schemaLines = m.schema.value.split("\n").toSeq
    val header = schemaLines.head
    val byKey: scala.collection.immutable.Map[Predef.String, Predef.String] =
      m.descs.elements.map(d => d.key.value -> schemaLines(d.id.toInt + 1)).toMap
    for (r <- m.roots.elements) {
      var reach = scala.collection.immutable.Set[Predef.String]()
      var todo = refs(byKey(r.key.value))
      while (todo.nonEmpty) {
        val k = todo.head
        todo = todo.tail
        if (!reach.contains(k)) {
          reach += k
          todo = todo ++ refs(byKey(k))
        }
      }
      val sorted = reach.toSeq.sorted
      val text = (Seq(header, byKey(r.key.value)) ++ sorted.map(byKey)).map(_ + "\n").mkString
      assert(sha3(text) == r.rootOpt.get.rootHash.value, s"$dir: ${r.key}'s root hash is not over its own closure")
      val ann = (Seq("sergen-json 1 tags") ++ (r.key.value +: sorted).map(k =>
        s"$k ${opt(gen.tag(m.get(String(k)))).map(_.value).getOrElse("-")}")).map(_ + "\n").mkString
      assert(annHashes.get(r.key.value).contains(sha3(ann)), s"$dir: ${r.key}'s sergen annotation hash")
    }
    val rootHashes = m.roots.elements.map(_.rootOpt.get.rootHash.value)
    assert(rootHashes.distinct.size == rootHashes.size, s"$dir: two containers share a root hash")
    assert(rootHashes.size == 2 * g.files0.threads.elements.size, s"$dir: ${rootHashes.size} roots")
    // a root's hash does not depend on the other threads: each thread alone gives the same
    for (tf <- g.files0.threads.elements) {
      val alone = GumboCDesc.build(ISZ(GumboCDesc.ThreadContainers(path = tf.path, classifier = tf.classifier,
        prefix = tf.prefix, pre = tf.pre, post = tf.post)), m.capacity)
      for (r <- alone.roots.elements)
        assert(m.get(r.key).rootOpt.get.rootHash == r.rootOpt.get.rootHash, s"$dir: ${r.key}'s root hash depends on the other threads")
    }

    // against arsit: fields (names, order, types), full tags, enum elements
    val slang = GumboXArsit.generate(spec.dir, spec.pkg, spec.json)
    val decls = arsitDecls(slang / "src" / "main")
    for (d <- m.descs.elements) {
      opt(gen.tag(d)).map(_.value) match {
        case scala.Some(t) if t != "art.Empty" =>
          val decl = decls.getOrElse(t, sys.error(s"$dir: no arsit declaration $t for ${d.key}"))
          d.kind match {
            case GumboCDesc.Kind.Enum =>
              assert(decl.isEnum && decl.elements == d.names.elements.map(_.value), s"$dir: $t: ${decl.elements} / ${d.names}")
            case GumboCDesc.Kind.Array =>
              assert(decl.params.map(_._1) == Seq("value") && decl.params.head._2.contains(arsitType(m, d.elem.value)),
                s"$dir: arsit's $t: ${decl.params}")
            case _ =>
              val ours = d.fields.elements.map(f => f.name.value ->
                (if (f.option.value) s"Option[${arsitType(m, f.tpe.value)}]" else arsitType(m, f.tpe.value)))
              assert(decl.params == ours, s"$dir: ${d.key}: ${ours.mkString(", ")}; arsit's $t: ${decl.params.mkString(", ")}")
          }
        case _ =>
      }
    }

    // the C tables
    val threadHeaders = g.files0.threads.elements.map(t => s"${t.prefix}_gumbox.h")
    val outs = GumboCGenTest.build(g, s"desc-$dir", dumpMain(offsetChecks(m, threadHeaders)))
    val expected = expectedDump(m, annHashes)
    for ((b, out) <- outs) {
      val got = out.linesIterator.toSeq
      val diff = got.zipAll(expected, "<none>", "<none>").zipWithIndex.find(x => x._1._1 != x._1._2)
      for (((gl, e), i) <- diff) assert(F, s"$dir, $b: line ${i + 1}: got $gl, expected $e")
    }
    println(s"$dir: ${m.descs.size} descriptors, ${rootHashes.size} roots: agree with arsit, the schema and C")
    slang.up.removeAll() // arsit's project
  }

  /** 4b-2: the sergen JSON writer and max_size (see writer_main.c's header), under ASan and UBSan */
  def writer(spec: Spec): Unit = {
    val g = GumboCGenTest.generate(new GumboCModel(spec.dir, spec.pkg, spec.json))
    val outs = GumboCGenTest.build(g, s"writer-${spec.name}", writerMain, Seq("-fsanitize=address"))
    for ((b, out) <- outs) assert(out.contains("; 0 failures"), s"${spec.name}, $b:\n$out")
  }

  /** 4b-2: the writer's text against sergen's printer, byte for byte (layout_main.c's header) */
  def layout(): Unit = {
    val dir = Os.tempFix("gumboc-layout-", "")
    dir.removeAll()
    dir.mkdirAll()
    GumboCProgram.copyRuntime(dir)
    val srcs = Seq("hamr_desc.c", "hamr_codec.c", "hamr_codec_sergen_json.c")
    for (n <- srcs) (GumboCProgram.runtimeDir / n).copyOverTo(dir / n)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "layout_main.c").copyOverTo(dir / "layout_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val (compact, pretty) = layoutExpected
    def firstDiff(a: Predef.String, b: Predef.String): Predef.String = {
      val i = a.zip(b).indexWhere(p => p._1 != p._2) match { case -1 => a.length.min(b.length); case k => k }
      s"at $i: ...${a.slice(i - 40, i + 40)}... vs sergen ...${b.slice(i - 40, i + 40)}..."
    }
    // twice: the C library's strtof_l/strtod_l with a C locale, and the decimal-point substitution
    var report = ""
    for (variant <- Seq(Seq[Predef.String](), Seq("-DHAMR_CODEC_NO_STRTOD_L"))) {
      val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-O0", "-g",
        "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-I.") ++ variant ++ Seq("-o", "layout", "layout_main.c") ++ srcs ++
        Seq("-lm")).map(x => String(x)): _*)).at(dir).redirectErr.run()
      assert(build.ok, s"layout_main.c ${variant.mkString} does not build:\n${build.out}")
      val run = Os.proc(ISZ[String]((dir / "layout").value, "compact.txt", "pretty.txt")).at(dir).redirectErr.run()
      assert(run.ok, s"layout_main.c ${variant.mkString}:\n${run.out}")
      val gotC = (dir / "compact.txt").read.value
      val gotP = (dir / "pretty.txt").read.value
      assert(gotC == compact, s"compact differs ${firstDiff(gotC, compact)}")
      assert(gotP == pretty, s"pretty differs ${firstDiff(gotP, pretty)}")
      report = s"$report\n  ${if (variant.isEmpty) "strtof_l" else "substitution"}: ${run.out.value.trim.linesIterator.mkString("; ")}"
    }
    val gotC = compact
    val gotP = pretty
    println(s"layout: ${gotC.length} compact and ${gotP.length} pretty bytes equal sergen's$report")
    dir.removeAll()
  }

  /** 4b-3: round trips, framing, prefixes and mutation fuzz through the reader; 4d: exact with the rawBits
    * sidecar (roundtrip_main.c's header), under ASan and UBSan */
  def roundtrip(spec: Spec): Unit = {
    val g = GumboCGenTest.generate(new GumboCModel(spec.dir, spec.pkg, spec.json))
    val outs = GumboCGenTest.build(g, s"roundtrip-${spec.name}", roundtripMain, Seq("-fsanitize=address"), cborSources)
    for ((b, out) <- outs) assert(out.contains("; 0 failures"), s"${spec.name}, $b:\n$out")
  }

  /** 4b-3: the reader on targeted input over the codec model (decode_main.c's header): every case of
    * 4a's grammar record (accepted by both, rejected by both, accepted by sergen only) on scalars, with
    * the expected value computed by Java (Float.parseFloat, Double.parseDouble), and structural cases
    * derived from C's own base text of each container */
  def decodeCases(): Unit = {
    import java.nio.charset.StandardCharsets.UTF_8
    val spec = models(0)
    val g = GumboCGenTest.generate(new GumboCModel(spec.dir, spec.pkg, spec.json))
    val m = opt(g.files0.descModel).get
    val dir = Os.tempFix("gumboc-decode-", "")
    dir.removeAll()
    dir.mkdirAll()
    for ((n, t) <- g.files) (dir / n).writeOver(t)
    GumboCProgram.copyRuntime(dir)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "decode_main.c").copyOverTo(dir / "decode_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val srcs = g.files.map(_._1).filter(_.endsWith(".c")) :+ "decode_main.c"
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-Wall", "-Wextra", "-Werror", "-O0", "-g", "-fsanitize=address,undefined",
      "-fno-sanitize-recover=all", "-I.", "-o", "decode") ++ srcs ++ Seq("-lm")).map(x => String(x)): _*)).at(dir).redirectErr.run()
    assert(build.ok, s"decode_main.c does not build:\n${build.out}")
    val baseRun = Os.proc(ISZ[String]((dir / "decode").value, "base", "base.txt")).at(dir).redirectErr.run()
    assert(baseRun.ok, s"decode base:\n${baseRun.out}")
    def unhex(h: Predef.String): Predef.String = new Predef.String(h.grouped(2).map(x => Integer.parseInt(x, 16).toByte).toArray, UTF_8)
    val base: scala.collection.immutable.Map[Int, (Predef.String, Predef.String)] = (dir / "base.txt").read.value.linesIterator.map { l =>
      val p = l.split(' ')
      p(0).toInt -> (unhex(p(1)), unhex(p(2)))
    }.toMap
    def id(key: Predef.String): Int = m.get(String(key)).id.toInt
    def hex(b: Array[Byte]): Predef.String = if (b.isEmpty) "-" else b.map(x => f"${x & 0xff}%02x").mkString
    def le(x: Long, n: Int): Array[Byte] = (0 until n).map(i => ((x >>> (8 * i)) & 0xff).toByte).toArray
    val OK = 0; val SYNTAX = 1; val TAG = 2; val FIELD = 3; val RANGE = 4; val STRING = 5; val LENGTH = 6; val TRAILING = 7; val UNSUPPORTED = 10
    var cases = Seq[(Int, Int, Array[Byte], Predef.String)]()
    def c(key: Predef.String, status: Int, input: Predef.String, value: Array[Byte] = Array()): Unit =
      cases = cases :+ ((id(key), status, value, input))
    // integers
    val s8 = "Base_Types::Integer_8"
    c(s8, OK, "127", le(127, 1)); c(s8, OK, "-128", le(-128, 1)); c(s8, OK, "0", le(0, 1)); c(s8, OK, "1 \n", le(1, 1))
    for (t <- Seq("-0", "01", "+1", "1.0", "1e2", "", "-", " 1", "１")) c(s8, SYNTAX, t)
    // a valid number, then more input: at top level, input after the value
    c(s8, TRAILING, "0x1")
    for (t <- Seq("128", "-129", "255", "256")) c(s8, RANGE, t)
    c(s8, TRAILING, "1x"); c(s8, TRAILING, "1 2")
    val u64 = "Base_Types::Unsigned_64"
    c(u64, OK, "18446744073709551615", le(-1L, 8))
    for (t <- Seq("18446744073709551616", "-1", "123456789012345678901234567890")) c(u64, RANGE, t)
    val s64 = "Base_Types::Integer_64"
    c(s64, OK, "-9223372036854775808", le(Long.MinValue, 8)); c(s64, OK, "9223372036854775807", le(Long.MaxValue, 8))
    for (t <- Seq("9223372036854775808", "-9223372036854775809")) c(s64, RANGE, t)
    // floats: the value Java reads (correct rounding, ERANGE results, the canonical NaN)
    val f32 = "Base_Types::Float_32"
    val f64 = "Base_Types::Float_64"
    for (t <- Seq("1", "1e5", "1E+5", "1e-5", "-0", "-0.0", "0.1", "3.4028235e38", "3.4028236e38", "1e400", "1e-50",
      "7.0064923216240854e-46", "1.4e-45", "1.00000005960464477550", "1.00000017881393432617187499", "16777217",
      "NaN", "Infinity", "-Infinity", "0.000000000000000000000000000000000000011754942807573642917278829910357665133228589927589904276829631184250030649651730385585324256680905818939208984375")) {
      if (t.length < 64) c(f32, OK, t, le(java.lang.Float.floatToRawIntBits(java.lang.Float.parseFloat(t)).toLong, 4))
      else c(f32, UNSUPPORTED, t)
    }
    for (t <- Seq("1", "0.1", "-0", "1e-320", "4.9e-324", "2.4703282292062328e-324", "1.7976931348623159e308", "9007199254740993",
      "2.2250738585072011e-308", "NaN", "-Infinity"))
      c(f64, OK, t, le(java.lang.Double.doubleToRawLongBits(java.lang.Double.parseDouble(t)), 8))
    for (t <- Seq("1.", "-.5", ".5", "1.e5", "-.5e3", "+1.0", "00.5", "1e", "1e+", "-", "nan", "inf", "-NaN",
      "Inf", "NAN", "infinity", " 1.0", "--1", "1..0"))
      c(f32, SYNTAX, t)
    for (t <- Seq("0x1p3", "1.0f", "1,5")) c(f32, TRAILING, t)
    c(f32, TRAILING, "1.0 x")
    c(f32, UNSUPPORTED, "1." + "0" * 70)
    // Booleans
    val b = "Base_Types::Boolean"
    c(b, OK, "true", le(1, 1)); c(b, OK, "false", le(0, 1))
    for (t <- Seq("True", "1", "\"true\"", "null", "tru", "falsey")) c(b, if (t == "falsey") TRAILING else SYNTAX, t)
    // Characters: one code point; a lone surrogate allowed, as sergen
    val ch = "Base_Types::Character"
    c(ch, OK, "\"a\"", le('a', 4)); c(ch, OK, "\"\\uD800\"", le(0xD800, 4)); c(ch, OK, "\"\\uDE00\"", le(0xDE00, 4))
    c(ch, OK, "\"\\uD83D\\uDE00\"", le(0x1F600, 4)); c(ch, OK, "\"\uD83D\uDE00\"", le(0x1F600, 4))
    c(ch, OK, "\"\\u00e9\"", le(0xE9, 4)); c(ch, OK, "\"\\u0000\"", le(0, 4)); c(ch, OK, "\"\\/\"", le('/', 4))
    c(ch, OK, "\"\u00ff\"", le(0xFF, 4))
    for (t <- Seq("\"\"", "\"ab\"", "\"\\uDE00\\uD83D\"", "\"\\x\"", "\"\u0001\"", "\"\\u12G4\"", "\"\\'\""))
      c(ch, STRING, t)
    c(ch, SYNTAX, "\"a"); c(ch, SYNTAX, "a"); c(ch, SYNTAX, "\"")
    // Strings: valid UTF-8 within the capacity
    val st = "Base_Types::String"
    val cap = m.capacity.toInt
    def strV(x: Predef.String): Array[Byte] = { val u = x.getBytes(UTF_8); le(u.length, 4) ++ u ++ Array.fill(cap - u.length)(0.toByte) }
    c(st, OK, "\"\"", strV("")); c(st, OK, "\"" + "a" * cap + "\"", strV("a" * cap))
    c(st, OK, "\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u00e9\\uD83D\\uDE00é😀\"", strV("\"\\/\b\f\n\r\té😀é😀"))
    for (t <- Seq("\"" + "a" * (cap + 1) + "\"", "\"\\uD800\"", "\"\\uD800x\"", "\"\\uDC00\"", "\"\u0001\"", "\"\\x\""))
      c(st, STRING, t)
    cases = cases :+ ((id(st), STRING, Array[Byte](), "\"\u00ff\"".replace("\u00ff", "\u0001")))
    c(st, SYNTAX, "\"abc")
    // an enum, top level
    val mode = "GumboCCodec::Mode"
    c(mode, OK, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : \"Run\"}", le(1, 4))
    c(mode, OK, "{\"type\":\"GumboCCodec.Mode\",\"value\":\"Stop\"}", le(2, 4))
    c(mode, RANGE, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : \"Walk\"}")
    // an escaped name is read as its characters (sergen and the writer escape names at U+00FF and above)
    c(mode, OK, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : \"R\\u0075n\"}", le(1, 4))
    c(mode, RANGE, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : \"R\\u0075x\"}")
    c(mode, SYNTAX, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : 1}")
    c(mode, TAG, "{  \"type\" : \"Mode\",\"value\" : \"Run\"}")
    c(mode, TAG, "{  \"type\" : \"GumboCCodec.Mod\\u0065\",\"value\" : \"Run\"}")
    c(mode, FIELD, "{  \"type\" : \"GumboCCodec.Mode\"}")
    c(mode, FIELD, "{  \"type\" : \"GumboCCodec.Mode\",\"value\" : \"Run\",\"x\" : 1}")
    c(mode, FIELD, "{  \"value\" : \"Run\",\"type\" : \"GumboCCodec.Mode\"}")
    // an array, top level
    val farr = "GumboCCodec::FArr"
    def fa(v: Predef.String): Predef.String = "{  \"type\" : \"GumboCCodec.FArr\",\"value\" : " + v + "}"
    c(farr, OK, fa("[1, 2, 3]"), le(java.lang.Float.floatToRawIntBits(1f), 4) ++ le(java.lang.Float.floatToRawIntBits(2f), 4) ++ le(java.lang.Float.floatToRawIntBits(3f), 4))
    c(farr, OK, fa("[ 1 ,\n 2 ,\t3 ]"))
    for (v <- Seq("[1, 2]", "[]", "[1, 2, 3, 4]", "[1, 2, 3,]")) c(farr, LENGTH, fa(v))
    c(farr, SYNTAX, fa("[1,, 2, 3]")); c(farr, SYNTAX, fa("[1 2 3]")); c(farr, SYNTAX, fa("1, 2, 3"))
    // containers: from C's base text
    val pre = id("top_impl_Instance.cp.t.PreState")
    val (bc, bp) = base(pre)
    def k(status: Int, input: Predef.String): Unit = { assert(input != bc || status == OK); cases = cases :+ ((pre, status, Array[Byte](), input)) }
    def rep(from: Predef.String, to: Predef.String): Predef.String = { assert(bc.contains(from), s"base text lacks $from:\n$bc"); bc.replaceFirst(java.util.regex.Pattern.quote(from), java.util.regex.Matcher.quoteReplacement(to)) }
    k(OK, bc); k(OK, bp); k(OK, bp.replace("\n", "\r\n")); k(OK, bp.replace("  ", "\t")); k(OK, bc + " \n\t\r")
    k(SYNTAX, " " + bc); k(SYNTAX, "\n" + bc); k(TRAILING, bc + "x"); k(TRAILING, bc + bc)
    k(FIELD, rep(",\"api_b\" : false", "")); k(FIELD, rep("\"api_b\" : false", "\"api_bx\" : false"))
    k(FIELD, rep("\"api_b\" : false", "\"api_b\" : false,\"api_b\" : false"))
    k(FIELD, rep(",\"api_b\"", "}\"api_b\""))
    k(SYNTAX, rep(",\"api_b\"", ",,\"api_b\""))
    k(FIELD, rep("{  \"type\"", "{  \"ty\\u0070e\""))
    k(FIELD, rep("\"api_b\" : false", "\"api_\\u0062\" : false"))
    k(TAG, rep("\"GumboCCodec.cod_t_cp_t_PreState_Container_PS\"", "\"cod_t_cp_t_PreState_Container_PS\""))
    k(TAG, rep("\"art.Empty\"", "\"Empty\""))
    k(FIELD, rep("{ \"type\" : \"art.Empty\"}", "{ \"type\" : \"art.Empty\",\"x\" : 1}"))
    k(FIELD, rep("\"api_er\" : { \"type\" : \"None\"}", "\"api_er\" : { \"type\" : \"Some\"}"))
    k(FIELD, rep("\"api_ef\" : { \"type\" : \"Some\"", "\"api_ef\" : { \"type\" : \"None\""))
    k(TAG, rep("\"api_ef\" : { \"type\" : \"Some\"", "\"api_ef\" : { \"type\" : \"some\""))
    k(SYNTAX, rep("\"api_b\" : false", "\"api_b\" : { \"type\" : \"Some\",\"value\" : false}"))
    k(RANGE, rep("\"value\" : \"Idle\"", "\"value\" : \"Walk\""))
    k(RANGE, rep("\"api_vi8\" : 0", "\"api_vi8\" : 128")); k(SYNTAX, rep("\"api_vi8\" : 0", "\"api_vi8\" : -0"))
    k(RANGE, rep("\"api_vu8\" : 0", "\"api_vu8\" : -1"))
    k(LENGTH, rep("\"GumboCCodec.FArr\",\"value\" : [0, 0, 0]", "\"GumboCCodec.FArr\",\"value\" : [0, 0]"))
    k(LENGTH, rep("\"GumboCCodec.FArr\",\"value\" : [0, 0, 0]", "\"GumboCCodec.FArr\",\"value\" : [0, 0, 0, 0]"))
    k(STRING, rep("\"api_txt\" : \"\"", "\"api_txt\" : \"" + "x" * (cap + 1) + "\""))
    k(STRING, rep("\"api_c\" : \"\\u0000\"", "\"api_c\" : \"ab\""))
    for (cut <- Seq(1, bc.length / 2, bc.length - 1)) k(SYNTAX, bc.substring(0, cut))
    // whitespace before an object's "," (sergen and C accept it; no printer writes it)
    k(OK, rep(",\"api_b\"", " \t,\"api_b\""))
    // an empty container; the keyword-named thread's
    val ep = id("top_impl_Instance.ep.t.PreState")
    cases = cases :+ ((ep, OK, Array[Byte](), base(ep)._1)) :+ ((ep, OK, Array[Byte](), base(ep)._2)) :+
      ((ep, FIELD, Array[Byte](), base(ep)._1.stripSuffix("}") + ",\"x\" : 1}"))
    val kp = id("top_impl_Instance.kp.t.PreState")
    assert(base(kp)._1.contains("\"api_int\"") && base(kp)._1.contains("\"In_switch\"") && base(kp)._1.contains("\"long\""), base(kp)._1)
    cases = cases :+ ((kp, OK, Array[Byte](), base(kp)._1))
    // cases as bytes: invalid UTF-8 in a String and a Character (overlong, an encoded surrogate, above
    // U+10FFFF, truncated, an invalid lead byte, a lone continuation byte)
    var raw = Seq[Predef.String]()
    def cb(key: Predef.String, status: Int, bytes: Array[Byte]): Unit = raw = raw :+ s"${id(key)} $status - ${hex(bytes)}"
    val q = Array('"'.toByte)
    for (bad <- Seq(Array(0xC0, 0x80), Array(0xED, 0xA0, 0x80), Array(0xF4, 0x90, 0x80, 0x80), Array(0xE2, 0x82),
      Array(0xF8, 0x88, 0x80, 0x80, 0x80), Array(0x80), Array(0xC1, 0xBF), Array(0xE0, 0x80, 0xAF)).map(_.map(_.toByte))) {
      cb(st, STRING, q ++ "ab".getBytes(UTF_8) ++ bad ++ q)
      cb(ch, STRING, q ++ bad ++ q)
    }
    // a multi-byte character straddling the String capacity
    c(st, STRING, "\"" + "a" * (cap - 1) + "é\""); c(st, STRING, "\"" + "a" * (cap - 2) + "😀\""); c(st, STRING, "\"" + "a" * (cap - 3) + "😀\"")
    c(st, OK, "\"" + "a" * (cap - 4) + "😀\"", strV("a" * (cap - 4) + "😀")); c(st, OK, "\"" + "a" * (cap - 2) + "é\"", strV("a" * (cap - 2) + "é"))
    // the float token bound, at its edge: 63 characters read, 64 rejected
    c(f32, OK, "1." + "0" * 61, le(java.lang.Float.floatToRawIntBits(1f).toLong, 4))
    c(f32, UNSUPPORTED, "1." + "0" * 62)
    c(f64, OK, "-0." + "0" * 59 + "1", le(java.lang.Double.doubleToRawLongBits(java.lang.Double.parseDouble("-0." + "0" * 59 + "1")), 8))
    // an error's offset (the token, not the whitespace before it) and value path
    def co(d: Int, status: Int, input: Predef.String, at: Predef.String, path: Predef.String): Unit = {
      val off = input.getBytes(UTF_8).indexOfSlice(at.getBytes(UTF_8))
      assert(off >= 0, s"$at not in $input")
      raw = raw :+ s"$d $status - ${hex(input.getBytes(UTF_8))} $off ${if (path.isEmpty) "-" else hex(path.getBytes(UTF_8))}"
    }
    co(pre, RANGE, rep("\"api_vi8\" : 0", "\"api_vi8\" :    128"), "128", "api_vi8")
    co(pre, RANGE, rep("\"api_vu64\" : 0", "\"api_vu64\" : 18446744073709551616"), "18446744073709551616", "api_vu64")
    co(pre, SYNTAX, rep("\"api_f\" : 0", "\"api_f\" :  1."), "1.", "api_f")
    co(pre, RANGE, rep("\"value\" : \"Idle\"", "\"value\" : \"Walk\""), "Walk", "In_sr.mode")
    co(pre, LENGTH, rep("\"GumboCCodec.FArr\",\"value\" : [0, 0, 0]", "\"GumboCCodec.FArr\",\"value\" : [0, 0, 0, 0]"),
      ", 0]", "In_sfa")
    co(pre, STRING, rep("\"api_txt\" : \"\"", "\"api_txt\" : \"" + "x" * (cap + 1) + "\""), "\"xxx", "api_txt")
    co(pre, FIELD, rep("\"api_b\" : false", "\"api_bx\" : false"), "api_bx", "api_b")
    co(id(farr), SYNTAX, fa("[1, 2, 1.]"), "1.]", "[2]")
    (dir / "cases.txt").writeOver((cases.map(x => s"${x._1} ${x._2} ${hex(x._3)} ${hex(x._4.getBytes(UTF_8))}") ++ raw).map(_ + "\n").mkString)
    val run = Os.proc(ISZ[String]((dir / "decode").value, "cases", "cases.txt")).at(dir).redirectErr.run()
    assert(run.ok && run.out.value.contains("; 0 failures"), s"decode cases:\n${run.out.value.linesIterator.take(40).mkString("\n")}")
    println(s"decode: ${run.out.value.trim}")
    dir.removeAll()
  }

  /** 4d: the rawBits sidecar on hand-written descriptors (rawbits_main.c's header), C11 under ASan and
    * UBSan, and the runtime source as C++17 */
  def rawbits(): Unit = {
    val dir = Os.tempFix("gumboc-rawbits-", "")
    dir.removeAll()
    dir.mkdirAll()
    GumboCProgram.copyRuntime(dir)
    val srcs = Seq("hamr_desc.c", "hamr_codec.c", "hamr_rawbits.c")
    for (n <- srcs) (GumboCProgram.runtimeDir / n).copyOverTo(dir / n)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "rawbits_main.c").copyOverTo(dir / "rawbits_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-O0", "-g",
      "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-I.", "-o", "rawbits", "rawbits_main.c") ++ srcs).map(x => String(x)): _*))
      .at(dir).redirectErr.run()
    assert(build.ok, s"rawbits_main.c does not build:\n${build.out}")
    val cxxBuild = Os.proc(ISZ[String](cxx, "-std=c++17", "-x", "c++", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-I.", "-c",
      "-o", "rawbits_cxx.o", "hamr_rawbits.c")).at(dir).redirectErr.run()
    assert(cxxBuild.ok, s"hamr_rawbits.c does not build as C++17:\n${cxxBuild.out}")
    val run = Os.proc(ISZ[String]((dir / "rawbits").value)).at(dir).redirectErr.run()
    assert(run.ok && run.out.value.contains("; 0 failures"), s"rawbits:\n${run.out}")
    println(run.out.value.trim)
    dir.removeAll()
  }

  /** 4d-2: the CBOR test backend against golden bytes and its strict reader (cbor_main.c's header), C11
    * under ASan and UBSan, and the backend as C++17 */
  def cbor(): Unit = {
    val dir = Os.tempFix("gumboc-cbor-", "")
    dir.removeAll()
    dir.mkdirAll()
    GumboCProgram.copyRuntime(dir)
    val srcs = Seq("hamr_desc.c", "hamr_codec.c")
    for (n <- srcs) (GumboCProgram.runtimeDir / n).copyOverTo(dir / n)
    for ((n, t) <- cborSources) (dir / n).writeOver(t)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "cbor_main.c").copyOverTo(dir / "cbor_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-O0", "-g",
      "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-I.", "-o", "cbor", "cbor_main.c", "hamr_codec_cbor.c") ++ srcs)
      .map(x => String(x)): _*)).at(dir).redirectErr.run()
    assert(build.ok, s"cbor_main.c does not build:\n${build.out}")
    val cxxBuild = Os.proc(ISZ[String](cxx, "-std=c++17", "-x", "c++", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-I.", "-c",
      "-o", "cbor_cxx.o", "hamr_codec_cbor.c")).at(dir).redirectErr.run()
    assert(cxxBuild.ok, s"hamr_codec_cbor.c does not build as C++17:\n${cxxBuild.out}")
    val run = Os.proc(ISZ[String]((dir / "cbor").value)).at(dir).redirectErr.run()
    assert(run.ok && run.out.value.contains("; 0 failures"), s"cbor:\n${run.out}")
    println(run.out.value.trim)
    dir.removeAll()
  }

  /** 4d-3: the replay envelope on hand-written containers through sergen JSON (compact, pretty, as TEXT)
    * and CBOR (exact, masked) (envelope_main.c's header), C11 under ASan and UBSan, and the runtime source
    * as C++17 */
  def envelope(): Unit = {
    val dir = Os.tempFix("gumboc-envelope-", "")
    dir.removeAll()
    dir.mkdirAll()
    GumboCProgram.copyRuntime(dir)
    val srcs = Seq("hamr_desc.c", "hamr_codec.c", "hamr_rawbits.c", "hamr_replay.c", "hamr_codec_sergen_json.c")
    for (n <- srcs) (GumboCProgram.runtimeDir / n).copyOverTo(dir / n)
    for ((n, t) <- cborSources) (dir / n).writeOver(t)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "envelope_main.c").copyOverTo(dir / "envelope_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    val cxx = Os.env("CXX").getOrElse(String("c++")).value
    val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-O0", "-g",
      "-fsanitize=address,undefined", "-fno-sanitize-recover=all", "-I.", "-o", "envelope", "envelope_main.c", "hamr_codec_cbor.c") ++ srcs ++
      Seq("-lm")).map(x => String(x)): _*)).at(dir).redirectErr.run()
    assert(build.ok, s"envelope_main.c does not build:\n${build.out}")
    val cxxBuild = Os.proc(ISZ[String](cxx, "-std=c++17", "-x", "c++", "-pedantic-errors", "-Wall", "-Wextra", "-Werror", "-I.", "-c",
      "-o", "replay_cxx.o", "hamr_replay.c")).at(dir).redirectErr.run()
    assert(cxxBuild.ok, s"hamr_replay.c does not build as C++17:\n${cxxBuild.out}")
    val run = Os.proc(ISZ[String]((dir / "envelope").value)).at(dir).redirectErr.run()
    assert(run.ok && run.out.value.contains("; 0 failures"), s"envelope:\n${run.out}")
    println(run.out.value.trim)
    dir.removeAll()
  }

  /** every `hamr_<family>` name the runtime headers declare (and the test CBOR backend's) is a reserved
    * family, so no generated type name can collide with it (Codex 4d review: `replay::roots` gave
    * `hamr_replay_roots`) */
  def reservedFamilies(): Unit = {
    val headers = GumboCProgram.runtimeDir.list.elements.filter(_.ext == String("h")).map(_.read.value) :+
      cborSources.find(_._1.endsWith(".h")).get._2
    val families = headers.flatMap(h => "\\bhamr_([A-Za-z0-9]+)".r.findAllMatchIn(h).map(_.group(1))).toSet
    val reserved = GumboCTypes.runtimeFamilies.elements.map(_.value).toSet
    val missing = families -- reserved
    assert(missing.isEmpty, s"runtime families not reserved: ${missing.toSeq.sorted.mkString(", ")}")
    println(s"reserved families: the ${families.size} of the runtime headers are all reserved")
  }

  /** the float reader's C locale made once under eight threads decoding their first floats at the same
    * time (ThreadSanitizer: no race), with and without hamr_codec_init */
  def threads(): Unit = {
    val dir = Os.tempFix("gumboc-threads-", "")
    dir.removeAll()
    dir.mkdirAll()
    GumboCProgram.copyRuntime(dir)
    val srcs = Seq("hamr_desc.c", "hamr_codec.c", "hamr_codec_sergen_json.c")
    for (n <- srcs) (GumboCProgram.runtimeDir / n).copyOverTo(dir / n)
    (MicrokitTestUtil.resourcesDir / "gumboc" / "threads_main.c").copyOverTo(dir / "threads_main.c")
    val cc = Os.env("CC").getOrElse(String("cc")).value
    for (init <- Seq(F, T)) {
      val build = Os.proc(ISZ((Seq(cc, "-std=c11", "-Wall", "-Wextra", "-Werror", "-O1", "-g", "-fsanitize=thread", "-pthread", "-I.") ++
        (if (init) Seq("-DINIT_FIRST") else Seq()) ++ Seq("-o", "threads", "threads_main.c") ++ srcs).map(x => String(x)): _*)).at(dir).redirectErr.run()
      assert(build.ok, s"threads_main.c does not build:\n${build.out}")
      val run = Os.proc(ISZ[String]((dir / "threads").value)).at(dir).env(ISZ("TSAN_OPTIONS" ~> "halt_on_error=1 exitcode=66")).redirectErr.run()
      assert(run.ok && run.out.value.contains("; 0 failures"), s"threads (init first: $init):\n${run.out.value.linesIterator.take(30).mkString("\n")}")
      println(s"threads (init first: $init): ${run.out.value.trim}")
    }
    dir.removeAll()
  }

  val tests = Tests {
    * - reservedFamilies()
    * - rawbits()
    * - cbor()
    * - envelope()
    * - threads()
    * - decodeCases()
    * - layout()

    * - descriptors(models(0))
    * - descriptors(models(1))
    * - descriptors(models(2))
    * - descriptors(models(3))
    * - descriptors(models(4))
    * - descriptors(models(5))
    * - descriptors(models(6))
    * - writer(models(0))
    * - writer(models(1))
    * - writer(models(3))
    * - writer(models(6))
    * - roundtrip(models(0))
    * - roundtrip(models(1))
    * - roundtrip(models(3))
    * - roundtrip(models(4))
    * - roundtrip(models(6))

    // the two same-shaped threads of the codec model: only their root hashes tell their records apart
    * - {
      val g = GumboCGenTest.generate(new GumboCModel(gumboC / "codec", "gd"))
      val m = opt(g.files0.descModel).get
      def root(path: Predef.String, pre: scala.Boolean): GumboCDesc.Desc =
        m.roots.elements.find(d => d.key.value == s"top_impl_Instance.$path.t.${if (pre) "PreState" else "PostState"}").get
      for (pre <- Seq(true, false)) {
        val (a, b) = (root("ta", pre), root("tb", pre))
        assert(a.fields == b.fields, s"the twins' fields differ: ${a.fields} / ${b.fields}")
        assert(a.rootOpt.get.rootHash != b.rootOpt.get.rootHash, "the twins share a root hash")
      }
      // the options of the codec model's cod_t: in event-data `er`, out event-data `oer`, pure events
      val pre = root("cp", true)
      val post = root("cp", false)
      assert(pre.fields.elements.exists(f => f.name == String("api_er") && f.option && f.storage))
      assert(pre.fields.elements.exists(f => f.name == String("api_ev") && f.option && !f.storage && f.tpe == GumboCDesc.emptyKey))
      assert(post.fields.elements.exists(f => f.name == String("api_oer") && f.option && f.storage))
      assert(post.fields.elements.exists(f => f.name == String("cnt") && !f.option))
      assert(pre.fields.elements.exists(f => f.name == String("In_cnt") && !f.option))
    }
  }
}
