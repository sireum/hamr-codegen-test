// This file will not be overwritten if HAMR codegen is rerun
// The configurations of node temp_sensor_temp_sensor's C GUMBOX property tests: yours to edit (codegen writes this file once and then
// leaves it).  Every configuration runs each property; the test fails with the message of an invalid one.
#pragma once

#include <vector>

#include "temp_sensor_temp_sensor_gumbox_profiles.hpp"

namespace temp_sensor_temp_sensor_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
}

inline std::vector<temp_sensor_temp_sensor_gumbox::Configuration> configurations() {
  temp_sensor_temp_sensor_gumbox::Configuration c = temp_sensor_temp_sensor_gumbox::Configuration::of<temp_sensor_temp_sensor_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  return {c};
}

}  // namespace temp_sensor_temp_sensor_gumbox_configs
