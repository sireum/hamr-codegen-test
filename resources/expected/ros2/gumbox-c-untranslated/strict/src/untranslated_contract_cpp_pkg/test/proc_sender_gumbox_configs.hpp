// This file will not be overwritten if HAMR codegen is rerun
// The configurations of node proc_sender's C GUMBOX property tests: yours to edit (codegen writes this file once and then
// leaves it).  Every configuration runs each property; the test fails with the message of an invalid one.
#pragma once

#include <vector>

#include "proc_sender_gumbox_profiles.hpp"

namespace proc_sender_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
}

inline std::vector<proc_sender_gumbox::Configuration> configurations() {
  proc_sender_gumbox::Configuration c = proc_sender_gumbox::Configuration::of<proc_sender_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  return {c};
}

}  // namespace proc_sender_gumbox_configs
