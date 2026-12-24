#include "isolette_cpp_pkg/user_headers/thermostat_thermostat_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): the thermostat meets its contracts (the Slang fixture of the JVM oracle, 3a), unless
// fixture::fault selects one of its deliberate faults (fixture_control.hpp).

using OnOff = isolette_cpp_pkg_interfaces::msg::OnOff;
using Temp = isolette_cpp_pkg_interfaces::msg::Temp;

static OnOff onOff(uint8_t v) {
    OnOff o;
    o.on_off = v;
    return o;
}

static Temp temp(int32_t d) {
    Temp t;
    t.degrees.data = d;
    return t;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void thermostat_thermostat::initialize()
{
    lastCmd = onOff(OnOff::ON_OFF_OFF);
    put_heat_control(onOff(fixture::has(fixture::Fault::InitOn) ? OnOff::ON_OFF_ONN : OnOff::ON_OFF_OFF));
    put_display_temp(temp(97));
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void thermostat_thermostat::timeTriggered()
{
    const Temp current = get_current_temp();
    const isolette_cpp_pkg_interfaces::msg::SetPoints desired = get_desired_temp();
    const bool below = fixture::has(fixture::Fault::Boundary) ? current.degrees.data <= desired.lower.degrees.data
                                                              : current.degrees.data < desired.lower.degrees.data;
    OnOff cmd = lastCmd;
    if (below) {
        cmd = onOff(OnOff::ON_OFF_ONN);
    } else if (current.degrees.data > desired.upper.degrees.data) {
        cmd = onOff(OnOff::ON_OFF_OFF);
    }
    if (!fixture::has(fixture::Fault::MissedStateUpdate)) {
        lastCmd = cmd;
    }
    put_heat_control(cmd);
    put_display_temp(fixture::has(fixture::Fault::WrongOutput) ? desired.lower : current);
}
