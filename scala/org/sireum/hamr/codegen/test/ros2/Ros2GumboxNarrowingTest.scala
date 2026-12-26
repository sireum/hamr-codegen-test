package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.ros2.Ros2GumboxNarrowing
import org.sireum.lang.{ast => AST}
import org.sireum.test._

/** Milestone 3, review of 3d-3f, P2-1: a narrowing bound's literal reaches C++ as text, where a leading zero makes an
  * integer octal (010 is 8, and 08 does not compile), while GUMBO reads it as decimal: the text is normalized.  The
  * milestone review's P1-1: signed texts too (`s32"-010"` is -10, not -8), through `literal` as a bound reads them. */
class Ros2GumboxNarrowingTest extends TestSuite {
  val tests = Tests {
    * - {
      assert(Ros2GumboxNarrowing.decimal("010") == String("10"))
      assert(Ros2GumboxNarrowing.decimal("0008") == String("8"))
      assert(Ros2GumboxNarrowing.decimal("09") == String("9"))
      assert(Ros2GumboxNarrowing.decimal("0") == String("0"))
      assert(Ros2GumboxNarrowing.decimal("000") == String("0"))
      assert(Ros2GumboxNarrowing.decimal("200") == String("200"))
      // a float's text: C++ reads it as decimal already
      assert(Ros2GumboxNarrowing.decimal("010.5") == String("010.5"))
      assert(Ros2GumboxNarrowing.decimal("-40.0") == String("-40.0"))
      // signed integers: the sign kept (a '-'), the leading zeros dropped
      assert(Ros2GumboxNarrowing.decimal("-010") == String("-10"))
      assert(Ros2GumboxNarrowing.decimal("-08") == String("-8"))
      assert(Ros2GumboxNarrowing.decimal("+07") == String("7"))
      assert(Ros2GumboxNarrowing.decimal("-0") == String("-0"))
      assert(Ros2GumboxNarrowing.decimal("-") == String("-"))
      assert(Ros2GumboxNarrowing.decimal("-010.5") == String("-010.5"))
    }
    * - {
      // through literal(), as a bound's typed literal reaches it: s32"-010", u8"010", and the negation -(s32"010")
      def typed(prefix: Predef.String, text: Predef.String): AST.Exp =
        AST.Exp.StringInterpolate(prefix = String(prefix), lits = ISZ(AST.Exp.LitString(String(text), AST.Attr(None()))),
          args = ISZ(), attr = AST.TypedAttr(None(), None()))
      val none = Map.empty[String, AST.Exp]
      assert(Ros2GumboxNarrowing.literal(typed("s32", "-010"), none) == Some(String("-10")))
      assert(Ros2GumboxNarrowing.literal(typed("s64", "-08"), none) == Some(String("-8")))
      assert(Ros2GumboxNarrowing.literal(typed("u8", "010"), none) == Some(String("10")))
      val negated = AST.Exp.Unary(op = AST.Exp.UnaryOp.Minus, exp = typed("s32", "010"),
        attr = AST.ResolvedAttr(None(), None(), None()), opPosOpt = None())
      assert(Ros2GumboxNarrowing.literal(negated, none) == Some(String("-10")))
    }
  }
}
