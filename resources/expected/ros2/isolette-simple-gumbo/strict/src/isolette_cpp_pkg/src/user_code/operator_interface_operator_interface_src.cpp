#include "isolette_cpp_pkg/user_headers/operator_interface_operator_interface_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void operator_interface_operator_interface::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    isolette_cpp_pkg_interfaces::msg::Temp display_temp = example_Temp();
    init_display_temp(display_temp);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void operator_interface_operator_interface::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    isolette_cpp_pkg_interfaces::msg::Temp display_temp = get_display_temp();
    LOG_INFO("Received display_temp: %s", MESSAGE_TO_STRING(display_temp));

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::SetPoints desired_temp = example_SetPoints();
    put_desired_temp(desired_temp);
}

