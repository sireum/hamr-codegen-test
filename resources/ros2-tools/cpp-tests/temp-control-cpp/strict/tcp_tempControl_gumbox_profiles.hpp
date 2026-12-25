// This file will not be overwritten if HAMR codegen is rerun
// Milestone 3 fixture (3f): the controller's profile.  The generated defaults already keep a set point within the
// bounds of SetPoint_Data_Invariant (low >= 50, high <= 110); this profile adds the invariant's relation, low <= high,
// which bounds do not express (without it a set point-changed vector, with two set points, the state's and the
// event's, is nearly always discarded), and draws temperatures often on a grid of 10, where readings meet set points.
#pragma once

#include "temp_control_cpp_pkg/test/tcp_tempControl_gumbox_properties.hpp"

namespace tcp_tempControl_gumbox_profiles {

namespace g = hamr::gumbox::gen;

/// a temperature in lo..hi: often a whole multiple of 10, so that a reading meets a set point (the boundary of the
/// control law) often enough to find a fault there
inline rc::Gen<float> degrees(float lo, float hi) {
    return rc::gen::weightedOneOf<float>({
        {3, g::uniformIn<float>(lo, hi)},
        {2, rc::gen::map(g::inclusive<int32_t>(static_cast<int32_t>(lo / 10.0f), static_cast<int32_t>(hi / 10.0f)),
                         [lo, hi](int32_t k) { const float v = 10.0f * static_cast<float>(k); return v < lo ? lo : (v > hi ? hi : v); })}});
}

/// a set point that meets SetPoint_Data_Invariant: 50 <= low <= high <= 110
inline rc::Gen<hamr_TempControl_SetPoint> orderedSetPoint() {
    return rc::gen::exec([] {
        hamr_TempControl_SetPoint s{};
        s.low.degrees = *degrees(50.0f, 110.0f);
        s.high.degrees = *degrees(s.low.degrees, 110.0f);
        s.low.unit = *g::of_TempControl_TempUnit();
        s.high.unit = *g::of_TempControl_TempUnit();
        return s;
    });
}

/// a temperature reading or record within currentTempRange (-40..122)
inline rc::Gen<hamr_TempControl_Temperature> reading() {
    return rc::gen::exec([] {
        hamr_TempControl_Temperature t{};
        t.degrees = *degrees(-40.0f, 122.0f);
        t.unit = *g::of_TempControl_TempUnit();
        return t;
    });
}

struct Profile : tcp_tempControl_gumbox::DefaultProfile {
    static rc::Gen<hamr_TempControl_SetPoint> In_currentSetPoint() { return orderedSetPoint(); }
    static rc::Gen<hamr_TempControl_SetPoint> api_setPoint() { return orderedSetPoint(); }
    static rc::Gen<hamr_TempControl_Temperature> In_latestTemp() { return reading(); }
    static rc::Gen<hamr_TempControl_Temperature> api_currentTemp() { return reading(); }
};

}  // namespace tcp_tempControl_gumbox_profiles
