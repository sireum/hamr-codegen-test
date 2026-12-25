// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node thermostat_thermostat's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from thermostat_thermostat_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
//   static rc::Gen<...> api_current_temp() { return ...; }  // e.g. narrower than DefaultProfile::api_current_temp()
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "isolette_cpp_pkg/test/thermostat_thermostat_gumbox_properties.hpp"

namespace thermostat_thermostat_gumbox_profiles {

struct Profile : thermostat_thermostat_gumbox::DefaultProfile {
};

}  // namespace thermostat_thermostat_gumbox_profiles
