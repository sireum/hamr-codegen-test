// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node proc_invariantOnly's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from proc_invariantOnly_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
//   static rc::Gen<...> api_one() { return ...; }  // e.g. narrower than DefaultProfile::api_one()
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "gumbox_types_cpp_pkg/test/proc_invariantOnly_gumbox_properties.hpp"

namespace proc_invariantOnly_gumbox_profiles {

struct Profile : proc_invariantOnly_gumbox::DefaultProfile {
};

}  // namespace proc_invariantOnly_gumbox_profiles
