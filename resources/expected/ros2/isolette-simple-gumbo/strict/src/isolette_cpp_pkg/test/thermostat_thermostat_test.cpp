// This file will not be overwritten if HAMR codegen is rerun
// Example tests of node thermostat_thermostat: yours to edit (codegen writes this file once and then leaves it).  The test API
// (isolette_cpp_pkg/test/thermostat_thermostat_test_api.hpp) puts inputs, calls entry points and reads outputs and state.  When a C GUMBOX
// property fails (test/thermostat_thermostat_gumbox_test.cpp), it prints a replay test, TEST(Replay, ...), of the minimal vector:
// paste it at the end of this file to keep the case (it needs the property tests' build, HAMR_PROPERTY_TESTS on).
#include <gtest/gtest.h>

#include "isolette_cpp_pkg/test/thermostat_thermostat_test_api.hpp"

TEST(thermostat_thermostat, constructs) {
  hamr::TestContext ctx;
  thermostat_thermostat_test_access node(ctx.get());
  EXPECT_TRUE(node.failures().empty());
}
