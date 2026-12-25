package org.sireum.hamr.codegen.test.parsers

import org.sireum._
import org.sireum.hamr.codegen.common.parsers.{EditPolicy, MarkerForm, ParserLimits, RegionKind, SourceText, Span}
import org.sireum.hamr.codegen.common.parsers.python._
import org.sireum.message.Reporter
import org.sireum.test.TestSuite

/** Phase 7 fixtures for the Python lexer and structural parser (`RobustParsers-requirements.md` §7.3,
  * `RobustParsers-phase7-plan.md`, steps 1–2): the tokens (indentation, line joining, every string form, f-strings
  * with PEP 701 nesting, soft keywords), the index (imports, classes, functions and methods, parameters, decorators,
  * docstrings, assignments, attributes, `global`, type aliases), the markers in both hash forms, and the recovery
  * envelope. */
class PythonParserUnitTest extends TestSuite {

  def lex(src: Predef.String): (PyTokens, Reporter) = {
    val r = Reporter.create
    (PythonLexer.lex(SourceText.create(None(), String(src)), ParserLimits.default, r), r)
  }

  def parse(src: Predef.String): (PyIndex, Reporter) = {
    val r = Reporter.create
    (PythonSyntax.parse(SourceText.create(None(), String(src)), r), r)
  }

  def noErrors(r: Reporter): Unit = assert(!r.hasError.value, r.messages)

  def text(src: Predef.String, sp: Span): Predef.String = src.substring(sp.offset.toInt, (sp.offset + sp.length).toInt)

  /** the tokens as `kind:text` (empty tokens by kind only), without `Eof` */
  def kinds(t: PyTokens): Vector[Predef.String] = t.tokens.elements.toVector.filter(_.kind != PyTokenKind.Eof).map(k =>
    if (k.span.length == Z(0)) k.kind.string.value else s"${k.kind}:${k.text}")

  /** every code point in exactly one token or trivia */
  def tiles(t: PyTokens): Predef.String = {
    val spans = (t.tokens.elements.map(_.span) ++ t.trivia.elements.map(_.span)).filter(_.length > 0).sortBy(_.offset.toLong)
    var pos = 0L
    for (sp <- spans) {
      if (sp.offset.toLong != pos) return s"at ${sp.offset}: expected $pos"
      pos = sp.offset.toLong + sp.length.toLong
    }
    if (pos != t.source.size.toLong) s"covered to $pos of ${t.source.size}" else ""
  }

  /** the class's methods are only `ok`, it has no class variables, and `helper` is owned by the damaged `m` */
  def idx4ok(idx: PyIndex, classId: Z): Boolean =
    idx.methods(classId).elements.map(_.name.value).toVector == Vector("ok") && idx.classVariables(classId).isEmpty &&
      idx.symbols.elements.exists(s => s.name.value == "helper" && s.owner >= Z(0) && idx.symbols(s.owner).kind == PySymbolKind.Error)

  def sym(idx: PyIndex, kind: PySymbolKind.Type, name: Predef.String): PySymbol = {
    val s = idx.symbols.elements.filter(x => x.kind == kind && x.name.value == name)
    assert(s.size == 1, s"$kind $name: ${s.size}")
    s.head
  }

  val tests = Tests {

    * - {
      // Codex p7a #13: what CPython's tokenizer rejects is reported: an invalid prefix (`ur` is a name and a string, as
      // `tokenize` reads it), a digit the base lacks, leading zeros, a base prefix without digits; and #10: the
      // indentation of a line that starts with a `\` continuation is its first physical line's
      val (t, r) = lex("x = ur''\n")
      noErrors(r)
      assert(kinds(t).take(4) == Vector("Name:x", "Op:=", "Name:ur", "Str:''"), kinds(t))
      for (bad <- Seq("x = 0b12\n", "x = 0o8\n", "x = 012\n", "x = 0x\n")) assert(lex(bad)._2.hasError.value, bad)
      for (good <- Seq("x = 00\n", "x = 0_0\n", "x = 012.5\n", "x = 012e1\n", "x = 012j\n", "x = 0x_ff\n")) noErrors(lex(good)._2)
      val (t2, r2) = lex("if x:\n    \\\n  y = 1\n")
      noErrors(r2)
      assert(kinds(t2).contains("Indent"), kinds(t2))
    }

    * - {
      // Codex p7a #2: `symbolAt` never picks one of several declarations of one statement silently; `symbolsAt` gives
      // them all; on a name, the name's own declaration
      val src = "import os, sys\na = b = 0\n"
      val (idx, r) = parse(src)
      noErrors(r)
      assert(idx.symbolsAt(Z(0)).size == 2 && idx.symbolAt(Z(0)).isEmpty)
      assert(idx.symbolAt(Z(src.indexOf("os"))).get.name.value == "os" && idx.symbolAt(Z(src.indexOf("sys"))).get.name.value == "sys")
      assert(idx.symbolsAt(Z(src.indexOf("= 0"))).size == 2)
    }

    * - {
      // Codex p7a #4: a `case` with its body on its line; #11: a starred `self` target; #12: a parenthesized docstring
      // and one before a `;`
      val src = "match v:\n    case 1: y = 1\n    case _: pass\nclass A:\n    (\"doc\")\n    def m(self):\n        \"doc\"; x = 1\n        self.a, *self.b = 1, 2\n"
      val (idx, r) = parse(src)
      noErrors(r)
      assert(idx.statements.elements.count(_.kind == PyStmtKind.Case) == 2 && sym(idx, PySymbolKind.Assignment, "y").owner == Z(-1))
      val a = sym(idx, PySymbolKind.Class, "A")
      assert(a.docSpanOpt.nonEmpty && idx.method(a.id, String("m"))(0).docSpanOpt.nonEmpty)
      assert(idx.attributes(a.id).elements.map(_.name.value).toVector == Vector("a", "b"), idx.attributes(a.id))
    }

    * - {
      // Codex p7a #5, #7: damage the lexer cannot bound makes the declarations it overlaps uncertain: a mismatched
      // closer (reported, the statement after it still read), an unclosed bracket, an indentation error until the next
      // line at column 0
      val (i1, r1) = parse("d = {\"a\": (1, 2}\ndef f(): pass\n")
      assert(r1.hasError.value && sym(i1, PySymbolKind.Assignment, "d").uncertain.value && !sym(i1, PySymbolKind.Function, "f").uncertain.value)
      val (i2, _) = parse("x = (1,\ndef f():\n    pass\n")
      assert(sym(i2, PySymbolKind.Assignment, "x").uncertain.value)
      val (i3, r3) = parse("class A:\n    def m(self):\n        pass\n   def n(self):\n        pass\nclass B:\n    pass\n")
      assert(r3.hasError.value && sym(i3, PySymbolKind.Class, "A").uncertain.value && sym(i3, PySymbolKind.Function, "n").uncertain.value &&
        !sym(i3, PySymbolKind.Class, "B").uncertain.value)
      // #6: the block under a damaged `def` is a function body: its locals and nested functions are not the class's
      val (i4, r4) = parse("class A:\n    def m(self)\n        x = 1\n        def helper(): pass\n    def ok(self): pass\n")
      val a = sym(i4, PySymbolKind.Class, "A")
      assert(r4.hasError.value && idx4ok(i4, a.id), i4.symbols)
      assert(sym(i4, PySymbolKind.Error, "m").owner == a.id && sym(i4, PySymbolKind.Function, "helper").uncertain.value)
    }

    * - {
      // indentation, implicit line joining, a backslash continuation, a comment-only line, no final newline
      val src = "#!/usr/bin/env python3\nif x:\n    y = (1,\n  2)  # joined\n    # only a comment\n    z = 3 \\\n      + 4\nw"
      val (t, r) = lex(src)
      noErrors(r)
      assert(tiles(t) == "", tiles(t))
      assert(kinds(t) == Vector("Name:if", "Name:x", "Op::", "Newline:\n", "Indent", "Name:y", "Op:=", "Op:(", "Number:1",
        "Op:,", "Number:2", "Op:)", "Newline:\n", "Name:z", "Op:=", "Number:3", "Op:+", "Number:4", "Newline:\n", "Dedent",
        "Name:w", "Newline"), kinds(t))
    }

    * - {
      // strings: prefixes, triple quotes, escapes, implicit concatenation; numbers with separators and imaginary parts
      val src = "a = rb'\\x' Rb\"y\" u'z' '''t\n'''  \"\"\"q\"\"\" b'\\''\nn = 0x6_0000_000 + 1_000.5e-3j + .5 + 0o17\n"
      val (t, r) = lex(src)
      noErrors(r)
      assert(t.tokens.elements.count(_.kind == PyTokenKind.Str) == 6, kinds(t))
      assert(t.tokens.elements.filter(_.kind == PyTokenKind.Number).map(_.text.value).toVector ==
        Vector("0x6_0000_000", "1_000.5e-3j", ".5", "0o17"), kinds(t))
    }

    * - {
      // f-strings as one token: nested fields, conversions, format specs with nested fields, slices, PEP 701 nested
      // same-quote strings and comments, `{{`, and a raw f-string's backslash before a brace
      for (s <- Seq("f'{x!r:>{w}} {{}}'", "f\"{struct.p_name[:-6]}\"", "f'({', '.join(args)})'", "f\"{'a' if x else \"b\"}\"",
        "f'''{1 +\n 2 # comment\n}'''", "rf\"\\{{{1+1}\"", "f'{d[\"k\"]:{\"w\"}}'", "f\"{x = }\"", "f'{a:=1}'",
        // (Codex p7a #3: `:=` at a field's own depth starts the format spec; a walrus needs parentheses)
        "f\"{n:=#06x}\"", "f'{(a:=1)}'",
        // (Codex p7a #9: an escape and a line break in a single-quoted f-string's format spec)
        "f'{x:\\'}'", "f'{x:\n}'")) {
        val (t, r) = lex(s"v = $s\n")
        noErrors(r)
        val strs = t.tokens.elements.filter(_.kind == PyTokenKind.Str)
        assert(strs.size == 1 && strs.head.text.value == s, (s, kinds(t)))
      }
      // an unterminated f-string field is reported, and a `}` alone in the literal text (Codex p7a #13)
      assert(lex("v = f'{x'\n")._2.hasError.value)
      assert(lex("v = f'a}b'\n")._2.hasError.value && !lex("v = f'a}}b'\n")._2.hasError.value)
      // (after `f"{n:=#06x}"` the next line is code: its class is indexed)
      assert(parse("v = f\"{n:=#06x}\"\nclass C:\n    pass\n")._1.classNamed(String("C")).size == 1)
    }

    * - {
      // soft keywords as statements and as names; `type` aliases
      val src = "match = re.match(p, s)\nmatch x:\n    case 1:\n        pass\n    case _:\n        case = 2\ntype Alias = int\ntype = 3\n"
      val (idx, r) = parse(src)
      noErrors(r)
      assert(idx.statements.elements.count(_.kind == PyStmtKind.Match) == 1 && idx.statements.elements.count(_.kind == PyStmtKind.Case) == 2)
      assert(idx.symbols.elements.map(s => s"${s.kind} ${s.name}").toVector == Vector("Assignment match", "Assignment case",
        "TypeAlias Alias", "Assignment type"), idx.symbols)
    }

    * - {
      // a generated node file's shapes: imports, a class with a base, methods, `self` attributes, decorators, defaults
      val src =
        """#!/usr/bin/env python3
          |# Do not edit this file as it will be overwritten if HAMR codegen is rerun
          |'''Module doc.'''
          |import rclpy
          |import xml.etree.ElementTree as ET
          |from rclpy.node import Node
          |from .x import (y as z,
          |                w)
          |from . import *
          |
          |
          |@dataclass
          |class Board(Base, metaclass=Meta, **kw):
          |    '''Class doc.'''
          |    name: str
          |    paddr_top: int = 0x6_0000_000
          |
          |    def __init__(self, a, /, b: int = 1, *args, c, d=2, **kwargs) -> None:
          |        super().__init__()
          |        self.x = 1
          |        self.y: int = 2
          |        if a:
          |            self.z, (self.w, q) = 3, (4, 5)
          |        def inner(self):
          |            self.hidden = 1
          |
          |    @pytest.mark.skip
          |    async def run(self):
          |        global COUNT
          |        COUNT = 1
          |
          |def main(args=None):
          |    rclpy.init(args=args)
          |
          |if __name__ == '__main__':
          |    main()
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      assert(idx.moduleDocSpanOpt.nonEmpty && text(src, idx.moduleDocSpanOpt.get) == "'''Module doc.'''")
      assert(idx.headers.elements.exists(_.policy == EditPolicy.DoNotEdit), idx.headers)
      assert(idx.imports.elements.map(s => s"${s.kind} ${s.name} ${s.module} ${s.target}").toVector == Vector(
        "Import rclpy rclpy rclpy", "Import ET xml.etree.ElementTree xml.etree.ElementTree", "ImportFrom Node rclpy.node Node",
        "ImportFrom z .x y", "ImportFrom w .x w", "ImportFrom * . *"), idx.imports)
      val board = sym(idx, PySymbolKind.Class, "Board")
      assert(board.bases.elements.map(_.value).toVector == Vector("Base") &&
        board.keywords.elements.map(_.value).toVector == Vector("metaclass=Meta", "**kw") && board.decorators.size == 1, board)
      assert(board.docSpanOpt.nonEmpty && text(src, board.span).startsWith("class Board") && text(src, board.span).endsWith("COUNT = 1"))
      assert(idx.classVariables(board.id).elements.map(_.name.value).toVector == Vector("name", "paddr_top"))
      assert(sym(idx, PySymbolKind.Assignment, "name").annotation.value == "str")
      val init = idx.method(board.id, String("__init__"))
      assert(init.size == 1 && init(0).returns.value == "None")
      assert(idx.parameters(init(0).id).elements.map(p => s"${p.name}:${p.paramKind}:${p.annotation}:${p.default}").toVector == Vector(
        "self:PositionalOnly::", "a:PositionalOnly::", "b:Normal:int:1", "args:VarPositional::", "c:KeywordOnly::",
        "d:KeywordOnly::2", "kwargs:VarKeyword::"))
      assert(idx.attributes(board.id).elements.map(_.name.value).toVector == Vector("x", "y", "z", "w"), idx.attributes(board.id))
      val run = idx.method(board.id, String("run"))
      assert(run.size == 1 && run(0).isAsync.value && run(0).decorators.size == 1)
      assert(idx.function(String("Board.__init__.inner")).size == 1 && idx.function(String("main")).size == 1)
      assert(sym(idx, PySymbolKind.Global, "COUNT").owner == run(0).id)
      // (`COUNT = 1` in a method binds a local here: not indexed; `q` in a method is not either)
      assert(!idx.symbols.elements.exists(s => s.kind == PySymbolKind.Assignment && (s.name.value == "COUNT" || s.name.value == "q")))
      assert(idx.symbolAt(Z(src.indexOf("self.hidden"))).get.name.value == "inner")
    }

    * - {
      // markers: Microkit's keyword form, indented, and ROS 2's positional form inside an open call
      val src =
        """def generate(sdf_path):
          |    # BEGIN META MARKER
          |    x = 1
          |    # END META MARKER
          |
          |def launch():
          |    n = Node(
          |        package='p',
          |        # LAUNCH CONFIG n - additions within these tags will be preserved when re-running Codegen
          |        # LAUNCH CONFIG n - additions within these tags will be preserved when re-running Codegen
          |    )
          |""".stripMargin
      val (idx, r) = parse(src)
      noErrors(r)
      assert(idx.markers.size == 2 && idx.markers(0).id.value == "META MARKER" && idx.markers(0).form == MarkerForm.Keyword &&
        idx.markers(1).form == MarkerForm.Positional, idx.markers)
      assert(idx.function(String("launch")).size == 1)
    }

    * - {
      // recovery: a missing `:` keeps the block (its declarations uncertain), an unexpected indent, a header without
      // its block, and the declarations after each damage exact
      val src = "def broken(x)\n    def inside():\n        pass\n\n    y = 1\nclass Ok:\n    pass\nif x:\nz = 1\n  w = 2\ndef after(): pass\n"
      val (idx, r) = parse(src)
      assert(r.hasError.value)
      assert(sym(idx, PySymbolKind.Function, "inside").uncertain.value)
      assert(!sym(idx, PySymbolKind.Class, "Ok").uncertain.value && !sym(idx, PySymbolKind.Function, "after").uncertain.value)
      assert(!sym(idx, PySymbolKind.Assignment, "z").uncertain.value && sym(idx, PySymbolKind.Assignment, "w").uncertain.value)
      assert(idx.symbols.elements.exists(_.kind == PySymbolKind.Error) && idx.regions.elements.exists(_.kind == RegionKind.Recovered))
      // outside the envelope: an unclosed bracket joins the rest into one opaque line, nothing in it indexed
      val (idx2, r2) = parse("x = (1,\ndef f():\n    pass\n")
      assert(r2.hasError.value && idx2.function(String("f")).isEmpty)
      // never halts on garbage, an empty input, NUL
      for (g <- Seq("", "\u0000", "def", "class (", "@\n", "f'{", "\"\"\"", "if x:\n\tif y:\n        z\n", "$ ? `"))
        parse(g)
    }

    * - {
      // inconsistent tabs and spaces, and a dedent to no open level, are reported (CPython's TabError and
      // IndentationError), the lines still read
      assert(lex("if x:\n\ty = 1\n        z = 2\n")._2.hasError.value)
      assert(lex("if x:\n        y = 1\n    z = 2\n")._2.hasError.value)
      val (t, r) = lex("if x:\n\ty = 1\n\tz = 2\n")
      noErrors(r)
      assert(kinds(t).count(_ == "Indent") == 1)
    }
  }
}
