// This file will not be overwritten if HAMR codegen is rerun
// The configurations of node tcp_opInterface's C GUMBOX property tests: yours to edit (codegen writes this file once and then
// leaves it).  Every configuration runs each property; the test fails with the message of an invalid one.
#pragma once

#include <vector>

#include "tcp_opInterface_gumbox_profiles.hpp"

namespace tcp_opInterface_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
}

inline std::vector<tcp_opInterface_gumbox::Configuration> configurations() {
  tcp_opInterface_gumbox::Configuration c = tcp_opInterface_gumbox::Configuration::of<tcp_opInterface_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  return {c};
}

}  // namespace tcp_opInterface_gumbox_configs
