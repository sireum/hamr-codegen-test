// This file will not be overwritten if HAMR codegen is rerun
// The configurations of node operator_interface_operator_interface's C GUMBOX property tests: yours to edit (codegen writes this file once and then
// leaves it).  Every configuration runs each property; the test fails with the message of an invalid one.
#pragma once

#include <vector>

#include "operator_interface_operator_interface_gumbox_profiles.hpp"

namespace operator_interface_operator_interface_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
}

inline std::vector<operator_interface_operator_interface_gumbox::Configuration> configurations() {
  operator_interface_operator_interface_gumbox::Configuration c = operator_interface_operator_interface_gumbox::Configuration::of<operator_interface_operator_interface_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  return {c};
}

}  // namespace operator_interface_operator_interface_gumbox_configs
