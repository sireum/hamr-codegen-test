package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.ros2.Ros2GumboxNarrowing
import org.sireum.test._

/** Milestone 3, review of 3d-3f, P2-1: a narrowing bound's literal reaches C++ as text, where a leading zero makes an
  * integer octal (010 is 8, and 08 does not compile), while GUMBO reads it as decimal: the text is normalized. */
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
    }
  }
}
