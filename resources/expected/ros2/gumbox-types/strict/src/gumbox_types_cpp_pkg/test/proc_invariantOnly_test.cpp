// This file will not be overwritten if HAMR codegen is rerun
// Example tests of node proc_invariantOnly: yours to edit (codegen writes this file once and then leaves it).  The test API
// (gumbox_types_cpp_pkg/test/proc_invariantOnly_test_api.hpp) puts inputs, calls entry points and reads outputs and state.  When a C GUMBOX
// property fails (test/proc_invariantOnly_gumbox_test.cpp), it prints a replay test, TEST(Replay, ...), of the minimal vector:
// paste it at the end of this file to keep the case (it needs the property tests' build, HAMR_PROPERTY_TESTS on).
#include <gtest/gtest.h>

#include "gumbox_types_cpp_pkg/test/proc_invariantOnly_test_api.hpp"

TEST(proc_invariantOnly, constructs) {
  hamr::TestContext ctx;
  proc_invariantOnly_test_access node(ctx.get());
  EXPECT_TRUE(node.failures().empty());
}
