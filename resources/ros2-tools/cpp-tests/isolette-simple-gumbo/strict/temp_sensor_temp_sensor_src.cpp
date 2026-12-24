#include "isolette_cpp_pkg/user_headers/temp_sensor_temp_sensor_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): the temperature sensor reads 98 (temp_range: 96..103), unless fixture::fault selects
// SensorRange (fixture_control.hpp).

static isolette_cpp_pkg_interfaces::msg::Temp reading() {
    isolette_cpp_pkg_interfaces::msg::Temp t;
    t.degrees.data = fixture::has(fixture::Fault::SensorRange) ? 104 : 98;
    return t;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void temp_sensor_temp_sensor::initialize()
{
    put_current_temp(reading());
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void temp_sensor_temp_sensor::timeTriggered()
{
    put_current_temp(reading());
}
