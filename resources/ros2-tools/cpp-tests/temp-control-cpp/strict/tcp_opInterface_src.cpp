#include "temp_control_cpp_pkg/user_headers/tcp_opInterface_src.hpp"
#include "temp_control_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): opInterface sends a set point that meets SetPoint's invariant (70..80), unless
// fixture::fault selects OpInvalidSetPoint (fixture_control.hpp).

static temp_control_cpp_pkg_interfaces::msg::SetPoint setPoint() {
    temp_control_cpp_pkg_interfaces::msg::SetPoint sp;
    sp.low.degrees.data = fixture::has(fixture::Fault::OpInvalidSetPoint) ? 40.0f : 70.0f;
    sp.high.degrees.data = 80.0f;
    return sp;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void tcp_opInterface::initialize()
{
    put_setPoint(setPoint());
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void tcp_opInterface::timeTriggered()
{
    put_setPoint(setPoint());
}
