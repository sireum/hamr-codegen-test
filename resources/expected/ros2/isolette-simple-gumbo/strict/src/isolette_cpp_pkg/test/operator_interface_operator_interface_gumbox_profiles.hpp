// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node operator_interface_operator_interface's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from operator_interface_operator_interface_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
//   static rc::Gen<...> api_display_temp() { return ...; }  // e.g. narrower than DefaultProfile::api_display_temp()
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "isolette_cpp_pkg/test/operator_interface_operator_interface_gumbox_properties.hpp"

namespace operator_interface_operator_interface_gumbox_profiles {

struct Profile : operator_interface_operator_interface_gumbox::DefaultProfile {
};

}  // namespace operator_interface_operator_interface_gumbox_profiles
