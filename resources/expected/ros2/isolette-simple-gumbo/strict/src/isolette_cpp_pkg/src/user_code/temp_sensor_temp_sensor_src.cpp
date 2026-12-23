#include "isolette_cpp_pkg/user_headers/temp_sensor_temp_sensor_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void temp_sensor_temp_sensor::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void temp_sensor_temp_sensor::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::Temp current_temp = example_Temp();
    put_current_temp(current_temp);
}

