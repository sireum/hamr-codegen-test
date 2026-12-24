#include "temp_control_cpp_pkg/user_headers/tcp_tempSensor_src.hpp"
#include "temp_control_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): tempSensor meets its contracts (initialize sends defaultTempDegrees(), 72; every reading
// is within -40..122), unless fixture::fault selects SensorInit or SensorRange (fixture_control.hpp).

static temp_control_cpp_pkg_interfaces::msg::Temperature degreesF(float d) {
    temp_control_cpp_pkg_interfaces::msg::Temperature t;
    t.degrees.data = d;
    t.unit.temp_unit = temp_control_cpp_pkg_interfaces::msg::TempUnit::TEMP_UNIT_FAHRENHEIT;
    return t;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void tcp_tempSensor::initialize()
{
    put_currentTemp(degreesF(fixture::has(fixture::Fault::SensorInit) ? 73.0f : 72.0f));
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void tcp_tempSensor::timeTriggered()
{
    // a cold, a comfortable and a hot reading in turn
    fixture::sensorStep = (fixture::sensorStep + 1) % 3;
    const float degrees = fixture::sensorStep == 0 ? 60.0f : fixture::sensorStep == 1 ? 75.0f : 90.0f;
    put_currentTemp(degreesF(fixture::has(fixture::Fault::SensorRange) ? 130.0f : degrees));
    put_tempChanged();
}
