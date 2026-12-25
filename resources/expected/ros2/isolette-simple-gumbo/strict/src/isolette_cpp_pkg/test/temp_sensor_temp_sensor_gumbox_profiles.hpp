// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node temp_sensor_temp_sensor's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from temp_sensor_temp_sensor_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "isolette_cpp_pkg/test/temp_sensor_temp_sensor_gumbox_properties.hpp"

namespace temp_sensor_temp_sensor_gumbox_profiles {

struct Profile : temp_sensor_temp_sensor_gumbox::DefaultProfile {
};

}  // namespace temp_sensor_temp_sensor_gumbox_profiles
