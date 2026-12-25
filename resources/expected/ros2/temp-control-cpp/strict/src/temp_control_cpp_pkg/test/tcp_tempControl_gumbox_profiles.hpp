// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node tcp_tempControl's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from tcp_tempControl_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
//   static rc::Gen<...> api_currentTemp() { return ...; }  // e.g. narrower than DefaultProfile::api_currentTemp()
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "temp_control_cpp_pkg/test/tcp_tempControl_gumbox_properties.hpp"

namespace tcp_tempControl_gumbox_profiles {

struct Profile : tcp_tempControl_gumbox::DefaultProfile {
};

}  // namespace tcp_tempControl_gumbox_profiles
