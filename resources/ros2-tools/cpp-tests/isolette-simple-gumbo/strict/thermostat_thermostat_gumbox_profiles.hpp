// This file will not be overwritten if HAMR codegen is rerun
// Milestone 3 fixture (3f): the thermostat's profiles.  The generated defaults keep current_temp within ASSM_CT_Range
// (95..104, through Temp_Lower_Bound() and Temp_Upper_Bound()), but the desired temperatures are unbounded there: the
// operator interface's guarantees bound them in the system, not an assume of the thermostat.  Profile draws them in
// the operating range, ordered (ASSM_LDT_LE_UDT), so that a current temperature meets a set point often enough to find
// a fault at the boundary.  Wide is the defaults without narrowing on current_temp (a test shows the difference).
#pragma once

#include "isolette_cpp_pkg/test/thermostat_thermostat_gumbox_properties.hpp"

namespace thermostat_thermostat_gumbox_profiles {

namespace g = hamr::gumbox::gen;

inline rc::Gen<hamr_Isolette_Data_Model_Set_Points> operatingSetPoints() {
    return rc::gen::exec([] {
        hamr_Isolette_Data_Model_Set_Points s{};
        s.lower.degrees = *g::inclusive<int32_t>(95, 104);
        s.upper.degrees = *g::inclusive<int32_t>(s.lower.degrees, 104);
        return s;
    });
}

struct Profile : thermostat_thermostat_gumbox::DefaultProfile {
    static rc::Gen<hamr_Isolette_Data_Model_Set_Points> api_desired_temp() { return operatingSetPoints(); }
};

struct Wide : Profile {
    static rc::Gen<hamr_Isolette_Data_Model_Temp> api_current_temp() { return g::of_Isolette_Data_Model_Temp(); }
};

}  // namespace thermostat_thermostat_gumbox_profiles
