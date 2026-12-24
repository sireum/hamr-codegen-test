#include "isolette_cpp_pkg/user_headers/operator_interface_operator_interface_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// Milestone 3 fixture (3a'): the operator interface (whose only contract is its integration assumption on the
// display temperature) asks for 97..100.

static isolette_cpp_pkg_interfaces::msg::SetPoints desired() {
    isolette_cpp_pkg_interfaces::msg::SetPoints sp;
    sp.lower.degrees.data = 97;
    sp.upper.degrees.data = 100;
    return sp;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void operator_interface_operator_interface::initialize()
{
    put_desired_temp(desired());
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void operator_interface_operator_interface::timeTriggered()
{
    put_desired_temp(desired());
}
