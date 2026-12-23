#include "isolette_cpp_pkg/user_headers/thermostat_thermostat_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void thermostat_thermostat::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    isolette_cpp_pkg_interfaces::msg::Temp current_temp = example_Temp();
    init_current_temp(current_temp);

    isolette_cpp_pkg_interfaces::msg::SetPoints desired_temp = example_SetPoints();
    init_desired_temp(desired_temp);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void thermostat_thermostat::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    isolette_cpp_pkg_interfaces::msg::Temp current_temp = get_current_temp();
    LOG_INFO("Received current_temp: %s", MESSAGE_TO_STRING(current_temp));
    isolette_cpp_pkg_interfaces::msg::SetPoints desired_temp = get_desired_temp();
    LOG_INFO("Received desired_temp: %s", MESSAGE_TO_STRING(desired_temp));

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::OnOff heat_control = isolette_cpp_pkg_interfaces::msg::OnOff();
    put_heat_control(heat_control);
    isolette_cpp_pkg_interfaces::msg::Temp display_temp = example_Temp();
    put_display_temp(display_temp);
}

