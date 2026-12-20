package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{RegionKind, SourceText, Span, TriviaKind}
import org.sireum.hamr.codegen.common.parsers.c._
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 4 unit fixtures for the C parser (`RobustParsers-requirements.md` §6, `RobustParsers-phase4-plan.md`). */
class CParserUnitTest extends TestSuite {

  def lex(src: Predef.String): (CTokens, Reporter) = {
    val r = Reporter.create
    (CLexer.lex(SourceText.create(None(), String(src)), r), r)
  }

  def texts(t: CTokens): Vector[Predef.String] = t.tokens.elements.toVector.filter(_.kind != CTokenKind.Eof).map(x =>
    if (x.kind == CTokenKind.Ident || x.kind == CTokenKind.Punct) x.text.value else t.source.text(x.span).value)

  def parse(src: Predef.String): (CIndex, Reporter) = {
    val r = Reporter.create
    (CSyntax.parse(SourceText.create(None(), String(src)), r), r)
  }

  /** the symbols as `kind name`, in source order */
  def kinds(idx: CIndex): Vector[Predef.String] = idx.symbols.elements.toVector.map(s => s"${s.kind} ${s.name}")

  def sym(idx: CIndex, kind: CSymbolKind.Type, name: Predef.String): CSymbol = {
    val c = idx.symbols.elements.filter(s => s.kind == kind && s.name.value == name)
    assert(c.size == 1, s"$kind $name: ${c.size}")
    c.head
  }

  def text(idx: CIndex, sp: Span): Predef.String = idx.source.text(sp).value

  def noErrors(r: Reporter): Unit = assert(!r.hasError.value, r.messages)

  val tests = Tests {

    * - {
      // §6.1: universal character names are part of identifiers, and both spellings are one identifier
      val (t, r) = lex("int caf\\u00e9 = café + \\U0001F600x;")
      assert(!r.hasError.value, r.messages)
      val ids = t.tokens.elements.toVector.filter(_.kind == CTokenKind.Ident).map(_.text.value)
      assert(ids == Vector("int", "café", "café", "😀x"), ids)
      // the physical spans keep the spelling as written
      assert(t.source.text(t.tokens(Z(1)).span).value == "caf\\u00e9")
    }

    * - {
      // §6.1: trigraphs are not replaced; one outside a comment is warned about, one inside a comment is not
      val (t, r) = lex("char *s = \"what??!\"; /* ??= */ int x = a ??- b;\n#define Q ??=\n// ??(\n")
      val ws = r.warnings.elements.toVector.map(_.text.value)
      assert(ws == Vector("Trigraph '??!' is not replaced", "Trigraph '??-' is not replaced", "Trigraph '??=' is not replaced"), ws)
      assert(texts(t).contains("\"what??!\""))
    }

    * - {
      // §6.1: a splice inside an identifier, a literal, and a comment delimiter; tokens on the logical text, spans physical
      val (t, r) = lex("int fo\\\no = 1; char *s = \"a\\\nb\"; /\\\n* c *\\\n/ int y;")
      assert(!r.hasError.value, r.messages)
      assert(texts(t) == Vector("int", "foo", "=", "1", ";", "char", "*", "s", "=", "\"a\\\nb\"", ";", "int", "y", ";"), texts(t))
      assert(t.source.text(t.tokens(Z(1)).span).value == "fo\\\no")
      assert(t.trivia.elements.exists(_.kind == TriviaKind.BlockComment))
    }

    * - {
      // §6.1: literal prefixes and suffixes, digraphs, directives as trivia, `_Pragma` as trivia with tokens around it
      val (t, r) = lex("x = u8\"a\" L'b' U\"c\" u'd' 0x1p-3f 10ULL 1.5e+3L; <: :> <% %> %: %:%:\n#include <stdio.h>\nint a; _Pragma(\"once\") int b;")
      assert(!r.hasError.value, r.messages)
      assert(texts(t) == Vector("x", "=", "u8\"a\"", "L'b'", "U\"c\"", "u'd'", "0x1p-3f", "10ULL", "1.5e+3L", ";", "<:", ":>", "<%", "%>", "%:", "%:%:",
        "int", "a", ";", "int", "b", ";"), texts(t))
      assert(t.trivia.elements.count(_.kind == TriviaKind.Directive) == 1 && t.trivia.elements.count(_.kind == TriviaKind.Pragma) == 1)
    }

    * - {
      // §6.1/§6.2: directives with their names and texts; groups with each branch's condition and tokens
      val src =
        """#include <sys/types.h>
          |#include "x.h" // local
          |#define MAX(a, b) ((a) > (b) ? \
          |  (a) : (b))
          |#define ONE /* c */ 1
          |#define PAREN (x)
          |#if A > 1
          |int a;
          |#elif defined(B)
          |  #ifdef C
          |int c;
          |  #endif
          |#else
          |int z;
          |#endif
          |#ifndef D
          |int d;
          |#endif
          |%:define DIG 2
          |int e;
          |""".stripMargin
      val (t, r) = lex(src)
      val d = CDirectives.build(t, r)
      assert(!r.hasError.value, r.messages)
      val ds = d.directives.elements.toVector
      assert(d.includes.elements.map(i => (i.name.value, i.isSystemInclude.value)) == Seq(("<sys/types.h>", true), ("\"x.h\"", false)))
      val ms = d.macros.elements.map(m => (m.name.value, m.isFunctionLike.value, m.params.elements.map(_.value), m.text.value))
      assert(ms == Seq(("MAX", true, Seq("a", "b"), "((a) > (b) ? (a) : (b))"), ("ONE", false, Seq(), "1"), ("PAREN", false, Seq(), "(x)"),
        ("DIG", false, Seq(), "2")), ms)
      assert(d.groups.size == 3)
      val g0 = d.groups(Z(0))
      assert(g0.branches.elements.map(_.condition.value) == Seq("A > 1", "!(A > 1) && defined(B)", "!(A > 1) && !defined(B)"))
      assert(g0.hasElse.value && g0.noneCondition.value == "")
      // the nested group is in branch 1 of group 0
      val g1 = d.groups(Z(1))
      assert(g1.parent == CCond(0, 1) && d.conditionOf(CCond(1, 0)).value == "(!(A > 1) && defined(B)) && defined(C)", d.conditionOf(CCond(1, 0)))
      val g2 = d.groups(Z(2))
      assert(!g2.hasElse.value && g2.noneCondition.value == "defined(D)" && g2.branches(Z(0)).condition.value == "!defined(D)")
      // each branch's tokens are the declaration it holds
      def toks(b: CBranch): Seq[Predef.String] = (b.tokStart.toInt until b.tokEnd.toInt).map(k => t.tokens(Z(k)).text.value)
      assert(g0.branches.elements.map(toks) == Seq(Seq("int", "a", ";"), Seq("int", "c", ";"), Seq("int", "z", ";")))
      assert(t.tokens(g0.tokEnd).text.value == "int" && t.tokens(g0.tokEnd + 1).text.value == "d")
      assert(ds.exists(x => x.kind == CDirectiveKind.Define && x.name.value == "DIG"))
    }

    * - {
      // a line starting with `##` is not a directive; unmatched and unterminated conditionals are errors, never halts
      val (t, r) = lex("## x\n#endif\n#if X\nint a;\n#else\nint b;\n#elif Y\nint c;\n")
      val d = CDirectives.build(t, r)
      assert(texts(t).take(2) == Vector("##", "x"))
      val es = r.errors.elements.map(_.text.value)
      assert(es == Seq("#endif without #if", "#elif after #else", "Unterminated conditional group: no #endif"), es)
      assert(d.groups.size == 1 && d.groups(Z(0)).branches.size == 3 && d.groups(Z(0)).endif == Z(-1))
    }

    * - {
      // §6.2/§6.3: declarations and their spans: several declarators, tags with members, an anonymous member, bit fields,
      // a function pointer, prototypes and a definition with parameters
      val src =
        """typedef struct point { int x, y; } point_t;
          |static volatile unsigned int a, *b = 0, c[3];
          |struct node { struct node *next; union { int i; float f; }; unsigned flags : 3; int : 0; };
          |enum color { RED, GREEN = 2, BLUE, };
          |int (*handler)(int code, void *arg);
          |extern int g(int n, char *s);
          |static inline point_t *mk(point_t *p, int n) { return p + n; }
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val b = sym(idx, CSymbolKind.Global, "b")
      assert(text(idx, b.nameSpan) == "b" && text(idx, b.declSpan) == "*b = 0" && b.hasInit.value)
      assert(text(idx, b.span) == "static volatile unsigned int a, *b = 0, c[3];")
      assert(b.storage.value == "static" && b.qualifiers.elements.map(_.value) == Seq("volatile"))
      assert(sym(idx, CSymbolKind.Global, "c").typeText.value == "volatile unsigned int [3]")
      val pt = sym(idx, CSymbolKind.Typedef, "point_t")
      assert(pt.typeText.value == "struct point" && pt.ref == sym(idx, CSymbolKind.Struct, "point").id)
      // the anonymous union's members are members of `struct node`; the unnamed bit field is not a member
      val node = sym(idx, CSymbolKind.Struct, "node")
      assert(idx.membersOf(node.id).elements.map(_.name.value) == Seq("next", "i", "f", "flags"))
      assert(idx.field(String("node"), String("f")).size == 1)
      assert(text(idx, node.bodySpanOpt.get).startsWith("{ struct node *next;"))
      assert(idx.membersOf(sym(idx, CSymbolKind.Enum, "color").id).elements.map(_.name.value) == Seq("RED", "GREEN", "BLUE"))
      // a function pointer variable is a global, its parameters belong to no function
      val h = sym(idx, CSymbolKind.Global, "handler")
      assert(h.typeText.value == "int (*)(int code, void *arg)")
      assert(idx.symbols.elements.filter(_.kind == CSymbolKind.Param).filter(_.name.value == "code").forall(_.owner == Z(-1)))
      val gf = sym(idx, CSymbolKind.Function, "g")
      assert(!gf.isDefinition.value && gf.storage.value == "extern" && idx.parameters(gf.id).elements.map(_.name.value) == Seq("n", "s"))
      val mk = sym(idx, CSymbolKind.Function, "mk")
      assert(mk.isDefinition.value && mk.typeText.value == "point_t *" && mk.qualifiers.elements.map(_.value) == Seq("inline"))
      assert(text(idx, mk.sigSpanOpt.get) == "static inline point_t *mk(point_t *p, int n)")
      assert(text(idx, mk.bodySpanOpt.get) == "{ return p + n; }")
      assert(text(idx, mk.declSpan) == "*mk(point_t *p, int n) { return p + n; }")
      assert(idx.function(String("mk")).size == 1 && idx.functionDefinition(String("g")).isEmpty)
    }

    * - {
      // §6.3: parameters, locals (in `for` and statement expressions), labels, scopes, shadowing, bindings, symbolAt
      val src =
        """int x;
          |int f(int x, int n) {
          |  int y = x;
          |  for (int i = 0; i < n; i++) { int x = i; y += x; }
          |  int z = ({ int t = y; t * 2; });
          |  again: if (z > 0) goto again;
          |  return z;
          |}
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val f = sym(idx, CSymbolKind.Function, "f")
      assert(idx.parameters(f.id).elements.map(_.name.value) == Seq("x", "n"))
      assert(idx.locals(f.id).elements.map(_.name.value) == Seq("y", "i", "x", "z", "t"))
      assert(idx.symbols.elements.exists(s => s.kind == CSymbolKind.Label && s.name.value == "again" && s.owner == f.id))
      // `x` inside the loop body is the local; at `int y = x` it is the parameter; at file scope the global
      val inner = src.indexOf("int x = i") + 4
      assert(idx.bindings(idx.scopeAt(inner).id, String("x")).elements.map(_.kind) == Seq(CSymbolKind.Local))
      val atY = src.indexOf("= x;") + 2
      assert(idx.bindings(idx.scopeAt(atY).id, String("x")).elements.map(_.kind) == Seq(CSymbolKind.Param))
      assert(idx.bindings(Z(0), String("x")).elements.map(_.kind) == Seq(CSymbolKind.Global))
      // the `for` declaration is in the `for` scope
      val i = idx.locals(f.id).elements.find(_.name.value == "i").get
      assert(idx.scopes(i.scope).kind == CScopeKind.For)
      // inside `z`'s initializer the innermost symbol is `z`; in the body outside any declaration it is `f`
      assert(idx.symbolAt(src.indexOf("t * 2")).get.name.value == "z")
      assert(idx.symbolAt(src.indexOf("return z")).get.name.value == "f")
      assert(idx.symbolAt(src.indexOf("int t") + 4).get.name.value == "t")
    }

    * - {
      // §6.2: each branch parsed on its own, duplicates kept with their conditions; the typedef join after #endif
      val src =
        """#ifdef BIG
          |typedef long word;
          |int f(long v);
          |#elif defined(MID)
          |typedef int word;
          |int f(int v);
          |#else
          |typedef short word;
          |#endif
          |#ifdef OPT
          |typedef int opt_t;
          |#endif
          |word w;
          |void g(int *q) {
          |  opt_t * q2;
          |  word * w2;
          |}
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val words = idx.typedef(String("word")).elements.map(s => idx.directives.conditionOf(s.cond).value)
      assert(words == Seq("defined(BIG)", "!defined(BIG) && defined(MID)", "!defined(BIG) && !defined(MID)"), words)
      assert(idx.function(String("f")).size == 2)
      // `word` is a typedef on every path: `word * w2;` is a plain declaration
      assert(!sym(idx, CSymbolKind.Local, "w2").ambiguous.value)
      // `opt_t` is a typedef only when OPT is defined: `opt_t * q2;` is read both ways
      assert(idx.typeNames.elements.map(t => (t.name.value, t.cls, t.cond.value)) == Seq(("opt_t", CNameClass.CondTypedef, "defined(OPT)")))
      val q2 = sym(idx, CSymbolKind.Local, "q2")
      assert(q2.ambiguous.value)
      val a = idx.ambiguities(Z(0))
      assert(a.name.value == "opt_t" && a.typedefCond.value == "defined(OPT)" && a.readings.elements.map(_.value) == Seq("declaration", "expression"))
      // no region: every group was parsed branch by branch
      assert(idx.regions.isEmpty, idx.regions)
    }

    * - {
      // §6.2: a guess in one branch does not leak into a sibling branch
      val src =
        """#ifdef A
          |static seL4_Word a1;
          |#else
          |void g(void) { seL4_Word (q); }
          |#endif
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val a1 = sym(idx, CSymbolKind.Global, "a1")
      assert(a1.guessed.value && a1.typeText.value == "seL4_Word")
      // in the #else branch `seL4_Word` is unknown, so `seL4_Word (q);` is a call; a leaked guess would declare `q`
      assert(!kinds(idx).contains("Local q"), kinds(idx))
    }

    * - {
      // §6.2: groups that are not parseable branch by branch: `extern "C" {` and its `}` in two groups, and an `if`
      // head split across branches inside a body; best effort reads one branch and keeps the others opaque
      val src =
        """#ifdef __cplusplus
          |extern "C" {
          |#endif
          |int api(void);
          |#ifdef __cplusplus
          |}
          |#endif
          |void h(int a, int b) {
          |#ifdef FAST
          |  if (a) {
          |#else
          |  if (b) {
          |#endif
          |    a = b;
          |  }
          |}
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      assert(sym(idx, CSymbolKind.Function, "api").scope == Z(0))
      assert(sym(idx, CSymbolKind.Function, "h").isDefinition.value)
      val opaque = idx.regions.elements.filter(_.kind == RegionKind.Opaque).map(g => text(idx, g.span).trim)
      assert(opaque.contains("if (b) {"), opaque)
      assert(idx.regions.elements.exists(g => g.kind == RegionKind.Uncertain && g.reason.value.endsWith("#if defined(FAST)")))
    }

    * - {
      // §6.2: `#if 0` holding prose is skipped, not reported; the C++ branch of a header too
      val src =
        """#if 0
          |This isn't C; it's a note.
          |#endif
          |#if defined(__cplusplus)
          |template <typename T> class X {};
          |#endif
          |int after;
          |""".stripMargin
      val (idx, r) = parse(src)
      assert(!r.errors.elements.exists(_.kind.value == "CParser"), r.messages)
      assert(sym(idx, CSymbolKind.Global, "after").cond.isNone.value)
    }

    * - {
      // §6.2 macros used as syntax, the named generated-code fixtures: arsit's STACK_FRAME in parameter lists, SF in
      // argument lists, DeclNew*(x);, and DEFINE_MODULE without `;`
      val src =
        """DEFINE_MODULE(art_bridge)
          |void art_put(STACK_FRAME Z port, MBox2 out) {
          |  DeclNewString(s);
          |  art_send(SF port, &s);
          |  other(CALLER (T) this);
          |}
          |Unit only(STACK_FRAME_ONLY) { }
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val f = sym(idx, CSymbolKind.Function, "art_put")
      assert(idx.parameters(f.id).elements.map(p => (p.name.value, p.typeText.value)) == Seq(("port", "Z"), ("out", "MBox2")))
      assert(f.attributes.elements.isEmpty && idx.parameters(f.id)(Z(0)).guessed.value)
      assert(sym(idx, CSymbolKind.Function, "only").isDefinition.value)
      val reasons = idx.regions.elements.map(_.reason.value)
      assert(reasons.count(_.startsWith("macro taken as a leading argument")) == 2, reasons)
      assert(reasons.exists(_.startsWith("macro invocation used as a declaration")))
    }

    * - {
      // §6.2 macros used as syntax, forms from seL4, newlib, lwIP, and Python headers
      val src =
        """__BEGIN_DECLS
          |char *strdup(const char *) __malloc_like __result_use_check;
          |int select __P((int n, void *r));
          |double EXFUN(fast_sin, (double));
          |__PYX_EXTERN_C DL_IMPORT(PyTypeObject) DocType;
          |static inline SEL4_DEPRECATED("use other") seL4_Word
          |old_api(void) { return 0; }
          |VISIBLE ALIGN(64) char stack[4096];
          |typedef struct SEL4_PACKED entry { int path: 3; } entry_t;
          |struct Dummy { PyObject_HEAD };
          |enum ids { ID_A, FORCE_LONG_ENUM(ids) };
          |void k(tcb_t *t) {
          |  tcb_t *UNUSED tp = t;
          |  HOSTENT_STORAGE struct hostent h;
          |  NETIF_FOREACH(t) { k(t); }
          |  SMP_COND_STATEMENT(flush(t);)
          |  if (a != b SMP_COND_STATEMENT(|| c)) { }
          |  printf("usage" NEWLINE);
          |}
          |__END_DECLS
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val names = kinds(idx)
      for (n <- Seq("Function strdup", "Function select", "Global DocType", "Function old_api", "Global stack",
        "Struct entry", "Typedef entry_t", "Struct Dummy", "Enumerator ID_A", "Local tp", "Local h", "Function k"))
        assert(names.contains(n), s"$n in $names")
      assert(sym(idx, CSymbolKind.Function, "strdup").attributes.elements.map(_.value) == Seq("__malloc_like", "__result_use_check"))
      assert(sym(idx, CSymbolKind.Global, "DocType").typeText.value == "DL_IMPORT(PyTypeObject)")
      assert(sym(idx, CSymbolKind.Function, "old_api").typeText.value == "seL4_Word")
      // a qualifier macro after `*` stays in the type as written, as `const` would
      assert(sym(idx, CSymbolKind.Local, "tp").typeText.value == "tcb_t *UNUSED" && sym(idx, CSymbolKind.Local, "tp").guessed.value)
      // the EXFUN declaration has no name to index
      assert(!names.exists(_.contains("fast_sin")))
    }

    * - {
      // §6.2 GNU/C11 constructs "policy, not corpus": attributes, asm with operands and goto, typeof, statement
      // expressions, __extension__, builtins with types, case ranges, labels as values, zero-length arrays, empty
      // structs, _Generic, _Static_assert, _Alignas, _Atomic, compound literals, designated initializers
      val src =
        """struct empty {};
          |struct flex { int n; int data[0]; } __attribute__((packed));
          |_Static_assert(sizeof(int) == 4, "int");
          |_Alignas(16) static _Atomic(int) counter;
          |__extension__ typedef unsigned long long u64;
          |int arr[10] = { [0 ... 4] = 1, [5] = 2 };
          |struct pt { int x, y; } origin = { .y = 1, .x = 0 };
          |int pick(int v) __attribute__((const));
          |int pick(int v) {
          |  static void *tbl[] = { &&one, &&two };
          |  __typeof__(v) w = ({ int q = v; q + 1; });
          |  switch (w) { case 1 ... 3: goto *tbl[0]; default: break; }
          |  one: __asm__ volatile ("nop" : "=r"(w) : "r"(v) : "memory");
          |  two: asm goto ("b %l0" :::: one);
          |  struct pt p = (struct pt){ .x = 1 };
          |  size_t off = __builtin_offsetof(struct pt, y) + offsetof(struct flex, data[2]);
          |  int k = _Generic(v, int: 1, default: 0) + __builtin_types_compatible_p(int, long);
          |  return k + _Alignof(double) + sizeof(struct pt) + (int) off + p.x;
          |}
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val f = idx.functionDefinition(String("pick"))
      assert(f.size == 1 && idx.function(String("pick")).size == 2)
      assert(idx.locals(f(Z(0)).id).elements.map(_.name.value) == Seq("tbl", "w", "q", "p", "off", "k"))
      assert(sym(idx, CSymbolKind.Global, "counter").typeText.value == "_Atomic(int)")
      assert(sym(idx, CSymbolKind.Typedef, "u64").typeText.value == "unsigned long long")
    }

    * - {
      // §4 recovery: a damaged declaration is an Error item; the declarations after it survive; never halts
      val src =
        """int ok1;
          |int broken = ;
          |struct s { int a; int ; };
          |void f(void) { int x = (1 + ; x = 2; }
          |int ok2;
          |""".stripMargin
      val (idx, r) = parse(src)
      assert(r.errors.elements.count(_.kind.value == "CParser") >= 3)
      assert(kinds(idx).contains("Global ok1") && kinds(idx).contains("Global ok2"))
      assert(sym(idx, CSymbolKind.Function, "f").uncertain.value)
      assert(!sym(idx, CSymbolKind.Global, "ok2").uncertain.value)
    }

    * - {
      // K&R definitions (§6.2 needs none): recovered, the declaration list types the parameters
      val src =
        """static int
          |loop_chars(p, n)
          |    unsigned char *p;
          |    int n;
          |{
          |  return n;
          |}
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val f = sym(idx, CSymbolKind.Function, "loop_chars")
      assert(f.isDefinition.value && idx.parameters(f.id).elements.map(p => (p.name.value, p.typeText.value)) ==
        Seq(("p", "unsigned char *"), ("n", "int")))
    }

    * - {
      // Codex p4a 1: an invalid universal character name is an error, never a crash; the spelling is kept
      val (t, r) = lex("int \\U00110000; int \\uD800x;")
      assert(r.errors.elements.count(_.text.value.startsWith("Invalid universal character name")) == 2, r.messages)
      assert(t.tokens.elements.exists(x => x.kind == CTokenKind.Ident && x.text.value == "\\U00110000"))
    }

    * - {
      // Codex p4a 2: every recursive path has the nesting limit: chained `sizeof`, prefix `++`, nested tag
      // definitions, nested conditional groups; deep input is reported, never a stack overflow
      val n = 5000
      val deepSizeof = "void f(void) { " + ("sizeof " * n) + "0; ++" + ("++" * n) + "x; }\n"
      val deepTags = ("struct S { " * n) + "int x;" + (" } s;" * n) + "\n"
      val deepIfs = ("#if A\n" * n) + "int y;\n" + ("#endif\n" * n)
      for (src <- Seq(deepSizeof, deepTags, deepIfs)) {
        val (idx, r) = parse(src)
        assert(idx.source.size.toInt == src.length)
      }
      val (idx, r) = parse(deepSizeof)
      assert(r.errors.elements.exists(_.text.value.startsWith("Nesting deeper")), r.messages)
    }

    * - {
      // Codex p4a 3: looking past a macro call does not decide the group after it
      val (idx, r) = parse("#define MODULE(x)\nMODULE(x)\n#if A\nint a;\n#else\nint b;\n#endif\n")
      noErrors(r)
      assert(kinds(idx).contains("Global a") && kinds(idx).contains("Global b"), kinds(idx))
      assert(!idx.regions.elements.exists(_.reason.value.startsWith("conditional branch")), idx.regions)
    }

    * - {
      // Codex p4a 4: a declaration whose type comes from a branch read with the source around it is uncertain
      val (idx, r) = parse("#if A\nint\n#else\nlong\n#endif\nx;\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Global, "x").uncertain.value)
    }

    * - {
      // Codex p4a 5: the ambiguity keeps its condition when the declaration reading redeclares the name (`T(T);`, whose
      // declaration reading makes `T` a local in `f`); in `g`, `sizeof(T)` and `(T)(x)` record both readings
      val src =
        """#if A
          |typedef int T;
          |#else
          |int T();
          |#endif
          |void f(void) { T(T); }
          |void g(int x) { int n = sizeof(T) + (T)(x); }
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      val as = idx.ambiguities.elements.map(a => (a.typedefCond.value, a.readings.elements.map(_.value)))
      assert(as == Seq(("A", Seq("declaration", "expression")), ("A", Seq("type", "expression")), ("A", Seq("cast", "expression"))), as)
      assert(text(idx, idx.ambiguities(Z(2)).span) == "(T)(x)")
    }

    * - {
      // Codex p4a 6: a guessed type joined with a path where it is undeclared stays marked guessed
      val (idx, r) = parse("#if A\nHeaderType a;\n#endif\nvoid f(void) { HeaderType *p; }\n")
      noErrors(r)
      val t = idx.typeNames.elements.find(_.name.value == "HeaderType").get
      assert(t.cls == CNameClass.CondTypedef && t.guessed.value)
      assert(sym(idx, CSymbolKind.Local, "p").guessed.value)
    }

    * - {
      // Codex p4a 7: an enumerator declared in a member's enum is a file-scope name after the struct
      val (idx, r) = parse("struct S { enum { A = 1 } e; };\nvoid f(int x) { A * x; }\n")
      noErrors(r)
      assert(!kinds(idx).contains("Local x"), kinds(idx))
      assert(sym(idx, CSymbolKind.Enumerator, "A").scope == Z(0))
    }

    * - {
      // Codex p4a 8: a type on its own line, standard or not, is no standalone macro when the declaration parses
      val (idx, r) = parse("#include <fenv.h>\nfenv_t\nenvironment;\nmy_handle_t\nhandle;\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Global, "environment").typeText.value == "fenv_t")
      assert(sym(idx, CSymbolKind.Global, "handle").typeText.value == "my_handle_t")
    }

    * - {
      // Codex p4a 9: an enum bit field is no macro before a tag
      val (idx, r) = parse("enum E { E0 };\nstruct S { enum E x : 1; };\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Field, "x").typeText.value == "enum E")
    }

    * - {
      // Codex p4a 10: declarations inside `_Atomic(…)` and `typeof(…)` are kept
      val (idx, r) = parse("_Atomic(struct S { int x; }) object;\nvoid f(void) { typeof(({ int t = 1; t; })) u = 0; }\n")
      noErrors(r)
      assert(kinds(idx).contains("Struct S") && kinds(idx).contains("Field x") && kinds(idx).contains("Local t"), kinds(idx))
      assert(sym(idx, CSymbolKind.Global, "object").typeText.value == "_Atomic(struct S { int x; })")
    }

    * - {
      // Codex p4a 11: a function's return type keeps the layers around its own parameter list
      val (idx, r) = parse("int (*factory(void))(int);\nint *plain(void);\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Function, "factory").typeText.value == "int (*)(int)")
      assert(sym(idx, CSymbolKind.Function, "plain").typeText.value == "int *")
    }

    * - {
      // Codex p4a 12: attributes of parameters and tags are kept
      val (idx, r) = parse("int f(int x __attribute__((unused)));\nstruct __attribute__((packed)) S { int y; } __attribute__((aligned(4)));\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Param, "x").attributes.elements.map(_.value) == Seq("__attribute__((unused))"))
      assert(sym(idx, CSymbolKind.Struct, "S").attributes.elements.map(_.value) == Seq("__attribute__((packed))", "__attribute__((aligned(4)))"))
    }

    * - {
      // Codex p4a 13: a tag's declSpan is its specifier, its span the whole declaration
      val (idx, r) = parse("struct S { int x; } object;\n")
      noErrors(r)
      val t = sym(idx, CSymbolKind.Struct, "S")
      assert(text(idx, t.declSpan) == "struct S { int x; }" && text(idx, t.span) == "struct S { int x; } object;")
    }

    * - {
      // Codex p4a 14: an initializer makes an `extern` declaration a definition
      val (idx, r) = parse("extern int x = 1;\nextern int y;\n")
      assert(sym(idx, CSymbolKind.Global, "x").isDefinition.value && !sym(idx, CSymbolKind.Global, "y").isDefinition.value)
    }

    * - {
      // step 8 (clang oracle): the first mention of an undeclared tag declares it, as an incomplete type (C17 6.7.2.3):
      // a non-definition symbol, once per scope; a later definition is its own symbol
      val (idx, r) = parse("typedef struct r2u2_file FILE;\nstruct arch_tcb { struct vcpu *v; };\nstruct vcpu *w;\nstruct vcpu { int k; };\n")
      noErrors(r)
      val vcpu = idx.struct(String("vcpu")).elements
      assert(vcpu.map(_.isDefinition.value) == Seq(false, true), vcpu)
      assert(vcpu(0).scope == Z(0) && text(idx, vcpu(0).nameSpan) == "vcpu")
      assert(idx.struct(String("r2u2_file")).size == 1 && !idx.struct(String("r2u2_file"))(Z(0)).isDefinition.value)
    }

    * - {
      // step 8 (clang oracle): `A B MACRO(…);` has A the type, B the name, and a trailing attribute macro; a lowercase
      // macro call alone on its line at file scope is a macro invocation, not an attribute of what follows
      val (idx, r) = parse("typedef seL4_CapRights_t seL4_CapRights SEL4_DEPRECATED(\"use seL4_CapRights_t\");\n" +
        "compile_assert(n_eq_4, n == 4)\nstatic inline int check(int m) { return m; }\n")
      noErrors(r)
      val t = sym(idx, CSymbolKind.Typedef, "seL4_CapRights")
      assert(t.typeText.value == "seL4_CapRights_t" && t.attributes.elements.map(_.value) == Seq("SEL4_DEPRECATED(\"use seL4_CapRights_t\")"))
      assert(sym(idx, CSymbolKind.Function, "check").attributes.isEmpty)
      assert(idx.regions.elements.exists(g => text(idx, g.span).startsWith("compile_assert(")))
    }

    * - {
      // step 8 (clang oracle): `* A B`: A is a qualifier macro unless B is spelled like a macro and A is not; two names
      // after a type with `)` or `,` after them: the name and a trailing attribute of a parameter
      val (idx, r) = parse("extern struct _reent *_impure_ptr __ATTRIBUTE_IMPURE_PTR__;\n" +
        "void f(void) { cte_t *rootSlot UNUSED; tcb_t *UNUSED tp; }\n" +
        "typedef int memory_order;\nstatic void fence(memory_order __order __unused) { }\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Global, "_impure_ptr").typeText.value == "struct _reent *")
      assert(kinds(idx).contains("Local rootSlot") && kinds(idx).contains("Local tp"), kinds(idx))
      assert(sym(idx, CSymbolKind.Param, "__order").typeText.value == "memory_order")
    }

    * - {
      // criterion 7 for C (RobustParsers-phase4-plan.md, step 10): the name, extent, whole-declaration, signature, and
      // body spans of an item of every indexed kind (function definition and prototype, globals, typedef, struct,
      // union, enum, enumerators, fields, parameters, locals with shadowing, a label, an error item), conditional
      // definitions (a typedef on every path, a prototype on one), a typedef join after `#endif` and the statement
      // depending on it (both readings), a spliced identifier and continued comments, a declaration after `_Pragma(…)`
      // on the same line, and the comment metadata (edit-policy header, keyword and positional markers, a placeholder)
      val src = Vector(
        "// Do not edit this file as it will be overwritten if codegen is rerun",
        "#include <stdint.h>",
        "typedef struct point { int x, y; } point_t;",
        "union u { int i; float f; };",
        "enum color { RED, GREEN = 2 };",
        "static volatile uint32_t counter = 0, *ptr;",
        "extern int proto(int n, char *s);",
        "#if defined(BIG)",
        "typedef long word;",
        "int conf(long v);",
        "#else",
        "typedef int word;",
        "#endif",
        "#ifdef OPT",
        "typedef int opt_t;",
        "#endif",
        "int sp\\",
        "liced = 1; /* a comment *\\",
        "/ int after_comment; // a line \\",
        "continued comment",
        "_Pragma(\"pack(1)\") int after_pragma;",
        "word w;",
        "int f(int a, point_t *p) {",
        "  // BEGIN MARKER F BODY",
        "  int x = a;",
        "  { int x = 2; a += x; }",
        "  // END MARKER F BODY",
        "  for (int i = 0; i < a; i++) { x += i; }",
        "  opt_t * q;",
        "  // Additions within these tags will be preserved when re-running Codegen",
        "  x = x + 1;",
        "  // Additions within these tags will be preserved when re-running Codegen",
        "  // PLACEHOLDER MARKER F",
        "again:",
        "  return x + p->x;",
        "}",
        "int broken = ;",
        "* 3;",
        "int last;").mkString("\n") + "\n"
      val (idx, r) = parse(src)
      assert(r.errors.elements.map(_.text.value) == Seq("Expected an expression, found ';'", "Expected a declaration"), r.messages)
      def t(s: Span): Predef.String = s"${idx.source.lineOf(s.offset)}:${idx.source.columnOf(s.offset)} " + idx.source.text(s).value.replace("\n", "\\n")
      val got = idx.symbols.elements.toVector.map { s =>
        val cond = idx.directives.conditionOf(s.cond).value
        s"${s.kind} ${s.name}${if (cond.nonEmpty) s" when $cond" else ""}${if (s.ambiguous.value) " ambiguous" else ""}${if (s.guessed.value) " guessed" else ""}${if (s.uncertain.value) " uncertain" else ""} name[${t(s.nameSpan)}] decl[${t(s.declSpan)}] span[${t(s.span)}]" +
          s.sigSpanOpt.map(x => s" sig[${t(x)}]").getOrElse("") + s.bodySpanOpt.map(x => s" body[${t(x)}]").getOrElse("") +
          s" scope=${idx.scopes(s.scope).kind} owner=${if (s.owner >= 0) idx.symbols(s.owner).name.value else "-"}"
      } ++ idx.ambiguities.elements.map(x => s"ambiguity ${x.name} when ${x.typedefCond} [${t(x.span)}] ${x.readings}") ++
        idx.typeNames.elements.map(x => s"typename ${x.name} ${x.cls} ${x.cond} guessed=${x.guessed}") ++
        idx.headers.elements.map(h => s"header ${h.policy} [${t(h.span)}]") ++
        idx.markers.elements.map(m => s"marker ${m.form} '${m.id}' begin[${t(m.beginSpan)}] end[${m.endSpanOpt.map(t).getOrElse("-")}]") ++
        idx.placeholders.elements.map(p => s"placeholder '${p.id}' [${t(p.span)}]")
      val expected = Vector(
        "Struct point name[3:16 point] decl[3:9 struct point { int x, y; }] span[3:1 typedef struct point { int x, y; } point_t;] body[3:22 { int x, y; }] scope=File owner=-",
        "Field x name[3:28 x] decl[3:28 x] span[3:24 int x, y;] scope=Members owner=point",
        "Field y name[3:31 y] decl[3:31 y] span[3:24 int x, y;] scope=Members owner=point",
        "Typedef point_t name[3:36 point_t] decl[3:36 point_t] span[3:1 typedef struct point { int x, y; } point_t;] scope=File owner=-",
        "Union u name[4:7 u] decl[4:1 union u { int i; float f; }] span[4:1 union u { int i; float f; };] body[4:9 { int i; float f; }] scope=File owner=-",
        "Field i name[4:15 i] decl[4:15 i] span[4:11 int i;] scope=Members owner=u",
        "Field f name[4:24 f] decl[4:24 f] span[4:18 float f;] scope=Members owner=u",
        "Enum color name[5:6 color] decl[5:1 enum color { RED, GREEN = 2 }] span[5:1 enum color { RED, GREEN = 2 };] body[5:12 { RED, GREEN = 2 }] scope=File owner=-",
        "Enumerator RED name[5:14 RED] decl[5:14 RED] span[5:14 RED] scope=File owner=color",
        "Enumerator GREEN name[5:19 GREEN] decl[5:19 GREEN = 2] span[5:19 GREEN = 2] scope=File owner=color",
        "Global counter name[6:26 counter] decl[6:26 counter = 0] span[6:1 static volatile uint32_t counter = 0, *ptr;] scope=File owner=-",
        "Global ptr name[6:40 ptr] decl[6:39 *ptr] span[6:1 static volatile uint32_t counter = 0, *ptr;] scope=File owner=-",
        "Param n name[7:22 n] decl[7:18 int n] span[7:18 int n] scope=Prototype owner=proto",
        "Param s name[7:31 s] decl[7:25 char *s] span[7:25 char *s] scope=Prototype owner=proto",
        "Function proto name[7:12 proto] decl[7:12 proto(int n, char *s)] span[7:1 extern int proto(int n, char *s);] sig[7:1 extern int proto(int n, char *s)] scope=File owner=-",
        "Typedef word when defined(BIG) name[9:14 word] decl[9:14 word] span[9:1 typedef long word;] scope=File owner=-",
        "Param v when defined(BIG) name[10:15 v] decl[10:10 long v] span[10:10 long v] scope=Prototype owner=conf",
        "Function conf when defined(BIG) name[10:5 conf] decl[10:5 conf(long v)] span[10:1 int conf(long v);] sig[10:1 int conf(long v)] scope=File owner=-",
        "Typedef word when !defined(BIG) name[12:13 word] decl[12:13 word] span[12:1 typedef int word;] scope=File owner=-",
        "Typedef opt_t when defined(OPT) name[15:13 opt_t] decl[15:13 opt_t] span[15:1 typedef int opt_t;] scope=File owner=-",
        "Global spliced name[17:5 sp\\\\nliced] decl[17:5 sp\\\\nliced = 1] span[17:1 int sp\\\\nliced = 1;] scope=File owner=-",
        "Global after_comment name[19:7 after_comment] decl[19:7 after_comment] span[19:3 int after_comment;] scope=File owner=-",
        "Global after_pragma name[21:24 after_pragma] decl[21:24 after_pragma] span[21:20 int after_pragma;] scope=File owner=-",
        "Global w name[22:6 w] decl[22:6 w] span[22:1 word w;] scope=File owner=-",
        "Param a name[23:11 a] decl[23:7 int a] span[23:7 int a] scope=Prototype owner=f",
        "Param p name[23:23 p] decl[23:14 point_t *p] span[23:14 point_t *p] scope=Prototype owner=f",
        "Function f name[23:5 f] decl[23:5 f(int a, point_t *p) {\\n  // BEGIN MARKER F BODY\\n  int x = a;\\n  { int x = 2; a += x; }\\n  // END MARKER F BODY\\n  for (int i = 0; i < a; i++) { x += i; }\\n  opt_t * q;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  x = x + 1;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  // PLACEHOLDER MARKER F\\nagain:\\n  return x + p->x;\\n}] span[23:1 int f(int a, point_t *p) {\\n  // BEGIN MARKER F BODY\\n  int x = a;\\n  { int x = 2; a += x; }\\n  // END MARKER F BODY\\n  for (int i = 0; i < a; i++) { x += i; }\\n  opt_t * q;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  x = x + 1;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  // PLACEHOLDER MARKER F\\nagain:\\n  return x + p->x;\\n}] sig[23:1 int f(int a, point_t *p)] body[23:26 {\\n  // BEGIN MARKER F BODY\\n  int x = a;\\n  { int x = 2; a += x; }\\n  // END MARKER F BODY\\n  for (int i = 0; i < a; i++) { x += i; }\\n  opt_t * q;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  x = x + 1;\\n  // Additions within these tags will be preserved when re-running Codegen\\n  // PLACEHOLDER MARKER F\\nagain:\\n  return x + p->x;\\n}] scope=File owner=-",
        "Local x name[25:7 x] decl[25:7 x = a] span[25:3 int x = a;] scope=Function owner=f",
        "Local x name[26:9 x] decl[26:9 x = 2] span[26:5 int x = 2;] scope=Block owner=f",
        "Local i name[28:12 i] decl[28:12 i = 0] span[28:8 int i = 0;] scope=For owner=f",
        "Local q ambiguous name[29:11 q] decl[29:9 * q] span[29:3 opt_t * q;] scope=Function owner=f",
        "Label again name[34:1 again] decl[34:1 again:] span[34:1 again:] scope=Function owner=f",
        "Global broken uncertain name[37:5 broken] decl[37:5 broken =] span[37:1 int broken = ;] scope=File owner=-",
        "Error  uncertain name[38:1 ] decl[38:1 * 3;] span[38:1 * 3;] scope=File owner=-",
        "Global last name[39:5 last] decl[39:5 last] span[39:1 int last;] scope=File owner=-",
        "ambiguity opt_t when defined(OPT) [29:3 opt_t * q;] [\"declaration\", \"expression\"]",
        "typename opt_t CondTypedef defined(OPT) guessed=false",
        "header DoNotEdit [1:1 // Do not edit this file as it will be overwritten if codegen is rerun]",
        "marker Keyword 'MARKER F BODY' begin[24:3 // BEGIN MARKER F BODY] end[27:3 // END MARKER F BODY]",
        "marker Positional 'Additions within these tags will be preserved when re-running Codegen' begin[30:3 // Additions within these tags will be preserved when re-running Codegen] end[32:3 // Additions within these tags will be preserved when re-running Codegen]",
        "placeholder 'MARKER F' [33:3 // PLACEHOLDER MARKER F]")
      assert(got == expected, got.zipAll(expected, "", "").filter(p => p._1 != p._2).take(4))
      // the logical spelling of the spliced name, and the lookups by it
      assert(idx.global(String("spliced")).size == 1 && idx.global(String("continued")).isEmpty)
    }

    * - {
      // Codex p4b 3: a tag declared on some paths through a group only is declared again by a later mention (on the
      // other paths); declared on every path, or on the paths the mention's own condition implies, it is not
      def tagDecls(src: Predef.String): Vector[(Int, Boolean)] = {
        val (idx, r) = parse(src)
        noErrors(r)
        idx.symbols.elements.toVector.filter(s => s.kind == CSymbolKind.Struct && s.name.value == "S").map(s =>
          (src.substring(0, s.nameSpan.offset.toInt).count(_ == '\n') + 1, s.guessed.value))
      }
      assert(tagDecls("#if A\nstruct S { int member; };\n#endif\nstruct S *p;\n") == Vector((2, false), (4, true)))
      assert(tagDecls("#if A\nstruct S { int m; };\n#else\nstruct S { int n; };\n#endif\nstruct S *p;\n") ==
        Vector((2, false), (4, false)))
      assert(tagDecls("#ifdef A\nstruct S { int m; };\n#endif\n#ifdef A\nstruct S *p;\n#endif\n") == Vector((2, false)))
      assert(tagDecls("#if defined(A) || defined(B)\nint x;\n#else\nstruct S { int m; };\n#endif\n" +
        "#if !defined(B) && !defined(A)\nstruct S *p;\n#endif\nstruct S *q;\n") == Vector((4, false), (9, true)))
      // nested: declared in an inner group of a branch, mentioned after the outer group
      assert(tagDecls("#if A\n#if B\nstruct S { int m; };\n#endif\n#endif\nstruct S *p;\n") == Vector((3, false), (6, true)))
      // carried out of a member list in one branch
      assert(tagDecls("#if A\nstruct T { struct S { int m; } s; };\n#endif\nstruct S *p;\n") == Vector((2, false), (4, true)))
    }

    * - {
      // Codex p4b 4: a definition's parameter-list tags stay visible in its body; a prototype's do not leak out
      val src = "void f(struct S *p) {\n  struct S *q;\n}\nvoid g(struct T *p);\nstruct T *r;\n"
      val (idx, r) = parse(src)
      noErrors(r)
      val ss = idx.symbols.elements.toVector.filter(_.isTag.value)
      assert(ss.map(s => (s.name.value, idx.scopes(s.scope).kind.toString)) ==
        Vector(("S", "Prototype"), ("T", "Prototype"), ("T", "File")), ss)
      assert(sym(idx, CSymbolKind.Local, "q").owner == sym(idx, CSymbolKind.Function, "f").id)
    }

    * - {
      // Codex p4b 5: macros the file defines are read by their definitions, before their spelling: as a prefix and as a
      // suffix, for each heuristic (the `A B c` rule, the `* A B` rule, and an attribute after the type)
      def globals(src: Predef.String, kind: CSymbolKind.Type): Vector[Predef.String] = {
        val (idx, r) = parse(src)
        noErrors(r)
        idx.symbols.elements.toVector.filter(_.kind == kind).map(_.name.value)
      }
      assert(globals("#define api\n#define scalar int\napi scalar VALUE;\nscalar value2 api;\n", CSymbolKind.Global) ==
        Vector("VALUE", "value2"))
      assert(globals("#define qual\nint *qual VALUE;\nint *VALUE2 qual;\n", CSymbolKind.Global) == Vector("VALUE", "VALUE2"))
      assert(globals("#define API\nvoid f(int API value) {}\nvoid g(int value API) {}\n", CSymbolKind.Param) ==
        Vector("value", "value"))
      // an attribute defined on one path and empty on another is an attribute; one defined as a type and as an
      // expression is decided by its spelling as before
      assert(globals("#ifdef GCC\n#define packed __attribute__((packed))\n#else\n#define packed\n#endif\n" +
        "packed int VALUE;\n", CSymbolKind.Global) == Vector("VALUE"))
      val (idx, r) = parse("#define api\n#define scalar int\napi scalar VALUE;\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Global, "VALUE").attributes.elements.map(_.value) == Seq("api"))
      // a macro alias of a typedef the file declares is a type
      assert(globals("typedef unsigned u32_t;\n#define word u32_t\nword COUNT;\n", CSymbolKind.Global) == Vector("COUNT"))
      // without definitions the spelling rules still apply (`int x UNUSED;`)
      assert(globals("int x UNUSED;\n", CSymbolKind.Global) == Vector("x"))
      // the roles themselves
      assert(CSyntax.macroRoleOf(F, String("")) == ((String("empty"), String(""))))
      assert(CSyntax.macroRoleOf(F, String("static __inline")) == ((String("attr"), String(""))))
      assert(CSyntax.macroRoleOf(T, String("__attribute__((aligned(n)))")) == ((String("attr"), String(""))))
      assert(CSyntax.macroRoleOf(F, String("unsigned long")) == ((String("type"), String(""))))
      assert(CSyntax.macroRoleOf(F, String("my_t")) == ((String("alias"), String("my_t"))))
      assert(CSyntax.macroRoleOf(F, String("1")) == ((String("other"), String(""))))
      assert(CSyntax.macroRoleOf(T, String("typedef char n[(e) ? 1 : -1]")) == ((String("other"), String(""))))
    }

    * - {
      // Codex p4b 6: a declaration-prefix attribute macro alone on its line stays with the declaration; an assertion
      // macro alone on its line, and an empty one, stay opaque statements
      val (idx, r) = parse("#define align(n) __attribute__((aligned(n)))\nalign(16)\nvoid f(void) {}\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Function, "f").attributes.elements.map(_.value) == Seq("align(16)"))
      assert(text(idx, sym(idx, CSymbolKind.Function, "f").span).startsWith("align(16)"))
      val (idx2, r2) = parse("#define compile_assert(n, e) typedef char n[(e) ? 1 : -1]\ncompile_assert(ok, 1)\nvoid f(void) {}\n")
      noErrors(r2)
      assert(sym(idx2, CSymbolKind.Function, "f").attributes.isEmpty)
      val (idx3, r3) = parse("#define MODULE(x)\nMODULE(x)\nvoid f(void) {}\n")
      noErrors(r3)
      assert(sym(idx3, CSymbolKind.Function, "f").attributes.isEmpty)
    }

    * - {
      // Codex p4b 11: an explicit forward declaration is not a guess; a tag mention in another declaration is
      val (idx, r) = parse("struct S;\nstruct U *u;\nvoid f(void) { struct V; }\n")
      noErrors(r)
      assert(!sym(idx, CSymbolKind.Struct, "S").guessed.value)
      assert(sym(idx, CSymbolKind.Struct, "U").guessed.value)
      assert(!sym(idx, CSymbolKind.Struct, "V").guessed.value)
    }

    * - {
      // found with the stricter oracle (Codex p4b 7): a group whose branch has an error is not dropped silently by
      // taking no branch (an include guard around a whole header); the error is reported
      val (idx, r) = parse("#ifndef G\n#define G\nint a;\nint b = ;\nint c;\n#endif\n")
      assert(r.errors.elements.exists(_.kind.value == "CParser"), r.messages)
      assert(kinds(idx).contains("Global a") && kinds(idx).contains("Global c"), kinds(idx))
      // `#if 0` and C++ branches may still be skipped whole
      val (idx2, r2) = parse("#ifdef __cplusplus\nclass X { public: int y; };\n#endif\nint z;\n")
      noErrors(r2)
      assert(kinds(idx2) == Vector("Global z"), kinds(idx2))
    }

    * - {
      // an attribute macro with literal arguments inside a nested declarator (libxml's `LIBXML_ATTR_ALLOC_SIZE(1)`); a
      // macro call with nothing after it is still the declarator (`EXFUN(f, (double))`)
      val (idx, r) = parse("typedef void *(ALLOC_SIZE(1) *mallocFunc)(unsigned long size);\ndouble EXFUN(fast_sin, (double));\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Typedef, "mallocFunc").guessed.value)
      assert(idx.regions.elements.exists(_.reason.value.startsWith("macro invocation used as a declarator")), idx.regions)
    }

    * - {
      // a `for` declaration whose type is a typedef on some paths only: `T x` reads only as a declaration
      val (idx, r) = parse("#ifdef A\ntypedef unsigned long word;\n#endif\nvoid f(void) { for (word i = 0; i < 4; i++) { } }\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Local, "i").typeText.value == "word")
    }

    * - {
      // macros the file defines as nothing or as `, …` after an expression (lwIP's `WRITE_DELAYED`, an element list
      // ending in `DHCP_ADD_EXTRA_REQUEST_OPTIONS`)
      val (idx, r) = parse("#if L\n#define WRITE_DELAYED , 1\n#else\n#define WRITE_DELAYED\n#endif\n#define EXTRA\n" +
        "void f(int c) { g(c WRITE_DELAYED); }\nstatic const int opts[] = { 1, 2 EXTRA };\n")
      noErrors(r)
      assert(kinds(idx).contains("Global opts"), kinds(idx))
      // a macro the file defines as a function in one branch and as nothing in another stays a function there
      val (idx2, r2) = parse("#ifdef MCS\nstatic void point(void) { }\n#else\n#define point()\n#endif\n")
      noErrors(r2)
      assert(sym(idx2, CSymbolKind.Function, "point").isDefinition.value)
    }

    * - {
      // a stray `)` or `]` in a block is reported and skipped; it does not end the block
      val (idx, r) = parse("int f(void) { ) return 0; }\nint g(void) { ] return 1; }\nint h;\n")
      assert(r.errors.elements.count(_.kind.value == "CParser") == 2, r.messages)
      assert(sym(idx, CSymbolKind.Function, "f").isDefinition.value && sym(idx, CSymbolKind.Function, "g").isDefinition.value)
      assert(!sym(idx, CSymbolKind.Global, "h").uncertain.value)
    }

    * - {
      // Codex p4c 1: an implication between conditions is claimed only when it holds: `||` binds weaker than `&&`, and
      // `defined X` is no `definedX`
      def impl(m: Predef.String, t: Predef.String): Boolean = CSyntax.condImplies(String(m), String(t)).value
      assert(!impl("A || B && C", "C") && !impl("A || B && C", "A"))
      assert(!impl("definedX", "defined X") && impl("defined X", "defined(X)") && impl("defined ( X ) && Y", "defined X"))
      assert(impl("(((A && B)))", "B") && impl("!(defined(A) || B)", "!defined(A)") && !impl("!(A && B)", "!A"))
      assert(impl("A && (B || C)", "B || C") && !impl("A && (B || C)", "B"))
      def tagLines(src: Predef.String): Vector[Int] = {
        val (idx, r) = parse(src)
        noErrors(r)
        idx.symbols.elements.toVector.filter(s => s.kind == CSymbolKind.Struct && s.name.value == "S").map(s =>
          src.substring(0, s.nameSpan.offset.toInt).count(_ == '\n') + 1)
      }
      assert(tagLines("#if C\nstruct S { int member; };\n#endif\n#if A || B && C\nstruct S *p;\n#endif\n") == Vector(2, 5))
      assert(tagLines("#define definedX 1\n#if defined X\nstruct S { int member; };\n#endif\n#if definedX\nstruct S *p;\n#endif\n") ==
        Vector(3, 6))
      // nested parentheses are stripped in one pass (linear)
      val deep = "(" * 20000 + "A" + ")" * 20000
      assert(CSyntax.condNorm(String(deep)).value == "A")
    }

    * - {
      // Codex p4c 2: `#undef` ends a definition, a definition in an `#if 0` branch does not apply, and an alias is resolved
      // with the definitions before the use only
      def names(src: Predef.String, kind: CSymbolKind.Type): Vector[Predef.String] = {
        val (idx, r) = parse(src)
        noErrors(r)
        idx.symbols.elements.toVector.filter(_.kind == kind).map(_.name.value)
      }
      assert(names("#define qual 1\n#undef qual\n#define qual\nint *qual VALUE;\n", CSymbolKind.Global) == Vector("VALUE"))
      assert(names("#define qual\n#undef qual\nint *qual;\n", CSymbolKind.Global) == Vector("qual"))
      assert(names("#if 0\n#define f()\n#endif\nvoid f(void) {}\n", CSymbolKind.Function) == Vector("f"))
      assert(names("#define Q T\nvoid f(int T, int x) { __extension__ Q * x; }\n#define T int\n", CSymbolKind.Local).isEmpty)
      // repeated identical definitions cost one entry
      val many = "#define A\n" * 5000 + (0 until 5000).map(i => s"int v$i A;\n").mkString
      assert(names(many, CSymbolKind.Global).size == 5000)
    }

    * - {
      // Codex p4c 3, 4: a declaration does not hide a function-like macro that is called; an empty object-like macro does
      // not take the parentheses after it
      val (idx, r) = parse("#define align(n) __attribute__((aligned(n)))\nint align;\nalign(16)\nvoid f(void) {}\n")
      noErrors(r)
      assert(sym(idx, CSymbolKind.Function, "f").attributes.elements.map(_.value) == Seq("align(16)"))
      val (idx2, r2) = parse("#define E\nint g(int);\nint f(void) {\n  return g E(({ int x = 1; x; }));\n}\n")
      noErrors(r2)
      assert(sym(idx2, CSymbolKind.Local, "x").owner == sym(idx2, CSymbolKind.Function, "f").id)
      val (idx3, r3) = parse("#define API\nint API (*fp)(void);\n")
      noErrors(r3)
      assert(kinds(idx3) == Vector("Global fp"), kinds(idx3))
    }

    * - {
      // Codex p4d 1-5: `?:` and `,` make a condition opaque; a definition replaced inside a branch no longer counts; a
      // called attribute macro after `*` despite a declared name; an empty macro before a parameter list; `#if 0`
      // definitions cost nothing
      def impl(m: Predef.String, t: Predef.String): Boolean = CSyntax.condImplies(String(m), String(t)).value
      assert(!impl("A ? B : C && D", "D") && !impl("D", "A ? B : C || D") && !impl("(A, D)", "D") && impl("A ? B : C", "A ? B : C"))
      def kindsOf(src: Predef.String): Vector[Predef.String] = {
        val (idx, r) = parse(src)
        noErrors(r)
        kinds(idx)
      }
      assert(kindsOf("#define qual\n#if A\n#undef qual\n#define qual 1\n#undef qual\n#define qual\n#endif\nint *qual VALUE;\n") ==
        Vector("Global VALUE"))
      assert(kindsOf("#define align(n) __attribute__((aligned(n)))\nint align;\nint *align(16) p;\n") ==
        Vector("Global align", "Global p"))
      assert(kindsOf("#define E\nint f E(int x);\n") == Vector("Param x", "Function f"))
      val inactive = "#if 0\n#define A\n#endif\n" * 5000 + "int A;\n" * 2 + (0 until 5000).map(i => s"int v$i;\n").mkString
      val (idxI, rI) = parse(inactive)
      noErrors(rI)
      assert(idxI.symbols.size.toInt == 5002)
      // more undecided history than the window: no role (spelling decides), and no quadratic work
      val many = (0 until 3000).map(i => s"#ifdef X$i\n#define api\n#endif\n").mkString + (0 until 3000).map(i => s"api int v$i;\n").mkString
      val (idxM, rM) = parse(many)
      assert(idxM.symbols.size.toInt >= 3000, idxM.symbols.size)
    }
  }
}
