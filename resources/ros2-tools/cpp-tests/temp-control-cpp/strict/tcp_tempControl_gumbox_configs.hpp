// This file will not be overwritten if HAMR codegen is rerun
// Milestone 3 fixture (3g): the controller's configurations, the generated default but for its form: P when
// HAMR_FIXTURE_FORM is P (set by the fixture's Supervisor tests, which run the generated property test), else PS; and
// a reset that arms the ResetDependent fault (the printed replay tests must run it).
#pragma once

#include <cstdlib>
#include <string>
#include <vector>

#include "fixture_control.hpp"
#include "tcp_tempControl_gumbox_profiles.hpp"

namespace tcp_tempControl_gumbox_configs {

/// before each trial's construction: reset what your code keeps outside the node (globals, files, threads)
inline void test_reset() {
  fixture::armed = fixture::fault == fixture::Fault::ResetDependent;
}

inline std::vector<tcp_tempControl_gumbox::Configuration> configurations() {
  tcp_tempControl_gumbox::Configuration c = tcp_tempControl_gumbox::Configuration::of<tcp_tempControl_gumbox_profiles::Profile>("default", "Profile");
  c.numTests = 100;
  c.numTestVectorGenRetries = 100;
  c.failOnUnsatPreconditions = false;
  c.verbose = false;
  const char *form = std::getenv("HAMR_FIXTURE_FORM");
  if (form != nullptr && std::string(form) == "P") {
    c.form = "P";
  }
  return {c};
}

}  // namespace tcp_tempControl_gumbox_configs
