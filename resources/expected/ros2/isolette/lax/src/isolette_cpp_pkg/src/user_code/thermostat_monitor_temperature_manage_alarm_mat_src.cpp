#include "isolette_cpp_pkg/user_headers/thermostat_monitor_temperature_manage_alarm_mat_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void thermostat_monitor_temperature_manage_alarm_mat::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    isolette_cpp_pkg_interfaces::msg::TempWstatusimpl current_tempWstatus = example_TempWstatusimpl();
    init_current_tempWstatus(current_tempWstatus);

    isolette_cpp_pkg_interfaces::msg::Tempimpl lower_alarm_temp = example_Tempimpl();
    init_lower_alarm_temp(lower_alarm_temp);

    isolette_cpp_pkg_interfaces::msg::Tempimpl upper_alarm_temp = example_Tempimpl();
    init_upper_alarm_temp(upper_alarm_temp);

    isolette_cpp_pkg_interfaces::msg::MonitorMode monitor_mode = isolette_cpp_pkg_interfaces::msg::MonitorMode();
    init_monitor_mode(monitor_mode);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void thermostat_monitor_temperature_manage_alarm_mat::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    isolette_cpp_pkg_interfaces::msg::TempWstatusimpl::SharedPtr current_tempWstatus = get_current_tempWstatus();
    LOG_INFO("Received current_tempWstatus: %s", MESSAGE_TO_STRING(current_tempWstatus));
    isolette_cpp_pkg_interfaces::msg::Tempimpl::SharedPtr lower_alarm_temp = get_lower_alarm_temp();
    LOG_INFO("Received lower_alarm_temp: %s", MESSAGE_TO_STRING(lower_alarm_temp));
    isolette_cpp_pkg_interfaces::msg::Tempimpl::SharedPtr upper_alarm_temp = get_upper_alarm_temp();
    LOG_INFO("Received upper_alarm_temp: %s", MESSAGE_TO_STRING(upper_alarm_temp));
    isolette_cpp_pkg_interfaces::msg::MonitorMode::SharedPtr monitor_mode = get_monitor_mode();
    LOG_INFO("Received monitor_mode: %s", MESSAGE_TO_STRING(monitor_mode));

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::OnOff alarm_control = isolette_cpp_pkg_interfaces::msg::OnOff();
    put_alarm_control(alarm_control);
}

