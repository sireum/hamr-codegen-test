#include "isolette_cpp_pkg/user_headers/temperature_sensor_cpi_thermostat_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void temperature_sensor_cpi_thermostat::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    isolette_cpp_pkg_interfaces::msg::PhysicalTempimpl air = example_PhysicalTempimpl();
    init_air(air);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void temperature_sensor_cpi_thermostat::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    isolette_cpp_pkg_interfaces::msg::PhysicalTempimpl::SharedPtr air = get_air();
    LOG_INFO("Received air: %s", MESSAGE_TO_STRING(air));

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::TempWstatusimpl current_tempWstatus = example_TempWstatusimpl();
    put_current_tempWstatus(current_tempWstatus);
}

