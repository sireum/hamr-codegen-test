// This file will not be overwritten if HAMR codegen is rerun
// Example tests of node tcp_opInterface: yours to edit (codegen writes this file once and then leaves it).  The test API
// (temp_control_mixed_u_ros_cpp_pkg/test/tcp_opInterface_test_api.hpp) puts inputs, calls entry points and reads outputs and state.  When a C GUMBOX
// property fails (test/tcp_opInterface_gumbox_test.cpp), it prints a replay test, TEST(Replay, ...), of the minimal vector:
// paste it at the end of this file to keep the case (it needs the property tests' build, HAMR_PROPERTY_TESTS on).
#include <gtest/gtest.h>

#include "temp_control_mixed_u_ros_cpp_pkg/test/tcp_opInterface_test_api.hpp"

TEST(tcp_opInterface, constructs) {
  hamr::TestContext ctx;
  tcp_opInterface_test_access node(ctx.get());
  EXPECT_TRUE(node.failures().empty());
}
