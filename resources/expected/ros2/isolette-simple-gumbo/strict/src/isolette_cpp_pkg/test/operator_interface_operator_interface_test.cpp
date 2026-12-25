// This file will not be overwritten if HAMR codegen is rerun
// Example tests of node operator_interface_operator_interface: yours to edit (codegen writes this file once and then leaves it).  The test API
// (isolette_cpp_pkg/test/operator_interface_operator_interface_test_api.hpp) puts inputs, calls entry points and reads outputs and state.  When a C GUMBOX
// property fails (test/operator_interface_operator_interface_gumbox_test.cpp), it prints a replay test, TEST(Replay, ...), of the minimal vector:
// paste it at the end of this file to keep the case (it needs the property tests' build, HAMR_PROPERTY_TESTS on).
#include <gtest/gtest.h>

#include "isolette_cpp_pkg/test/operator_interface_operator_interface_test_api.hpp"

TEST(operator_interface_operator_interface, constructs) {
  hamr::TestContext ctx;
  operator_interface_operator_interface_test_access node(ctx.get());
  EXPECT_TRUE(node.failures().empty());
}
