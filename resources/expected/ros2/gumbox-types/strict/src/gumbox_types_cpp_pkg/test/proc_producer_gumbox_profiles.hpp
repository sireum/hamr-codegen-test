// This file will not be overwritten if HAMR codegen is rerun
// The profiles of node proc_producer's C GUMBOX property tests: yours to edit (codegen writes this file once and then leaves
// it).  A profile derives from proc_producer_gumbox::DefaultProfile and replaces the generators it narrows, e.g.
// with RapidCheck generators (hamr::gumbox::gen::inclusive(lo, hi) includes both ends).
#pragma once

#include "gumbox_types_cpp_pkg/test/proc_producer_gumbox_properties.hpp"

namespace proc_producer_gumbox_profiles {

struct Profile : proc_producer_gumbox::DefaultProfile {
};

}  // namespace proc_producer_gumbox_profiles
