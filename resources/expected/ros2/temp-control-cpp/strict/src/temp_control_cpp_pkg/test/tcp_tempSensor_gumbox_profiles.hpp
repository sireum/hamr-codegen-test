// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node tcp_tempSensor's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from tcp_tempSensor_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "temp_control_cpp_pkg/test/tcp_tempSensor_gumbox_properties.hpp"

namespace tcp_tempSensor_gumbox_profiles {

struct Profile : tcp_tempSensor_gumbox::DefaultProfile {
};

}  // namespace tcp_tempSensor_gumbox_profiles
