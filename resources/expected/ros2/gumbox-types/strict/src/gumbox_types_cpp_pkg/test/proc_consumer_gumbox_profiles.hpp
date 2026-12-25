// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node proc_consumer's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from proc_consumer_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
//   static rc::Gen<...> api_widths() { return ...; }  // e.g. narrower than DefaultProfile::api_widths()
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "gumbox_types_cpp_pkg/test/proc_consumer_gumbox_properties.hpp"

namespace proc_consumer_gumbox_profiles {

struct Profile : proc_consumer_gumbox::DefaultProfile {
};

}  // namespace proc_consumer_gumbox_profiles
