// This file will not be overwritten if HAMR codegen is rerun
// The configurations of node proc_invariantOnly's C GUMBOX property tests: yours to edit (codegen writes this file once and then
// leaves it).  Every configuration runs each property; the test fails with the message of an invalid one.
#pragma once

#include <vector>

#include "proc_invariantOnly_gumbox_profiles.hpp"

namespace proc_invariantOnly_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
}

inline std::vector<proc_invariantOnly_gumbox::Configuration> configurations() {
  proc_invariantOnly_gumbox::Configuration c = proc_invariantOnly_gumbox::Configuration::of<proc_invariantOnly_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  return {c};
}

}  // namespace proc_invariantOnly_gumbox_configs
