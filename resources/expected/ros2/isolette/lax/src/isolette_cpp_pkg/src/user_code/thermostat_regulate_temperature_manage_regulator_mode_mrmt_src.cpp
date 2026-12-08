#include "isolette_cpp_pkg/user_headers/thermostat_regulate_temperature_manage_regulator_mode_mrmt_src.hpp"
#include "isolette_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void thermostat_regulate_temperature_manage_regulator_mode_mrmt::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    isolette_cpp_pkg_interfaces::msg::TempWstatusimpl current_tempWstatus = example_TempWstatusimpl();
    init_current_tempWstatus(current_tempWstatus);

    isolette_cpp_pkg_interfaces::msg::FailureFlagimpl interface_failure = example_FailureFlagimpl();
    init_interface_failure(interface_failure);

    isolette_cpp_pkg_interfaces::msg::FailureFlagimpl internal_failure = example_FailureFlagimpl();
    init_internal_failure(internal_failure);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void thermostat_regulate_temperature_manage_regulator_mode_mrmt::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    isolette_cpp_pkg_interfaces::msg::TempWstatusimpl::SharedPtr current_tempWstatus = get_current_tempWstatus();
    LOG_INFO("Received current_tempWstatus: %s", MESSAGE_TO_STRING(current_tempWstatus));
    isolette_cpp_pkg_interfaces::msg::FailureFlagimpl::SharedPtr interface_failure = get_interface_failure();
    LOG_INFO("Received interface_failure: %s", MESSAGE_TO_STRING(interface_failure));
    isolette_cpp_pkg_interfaces::msg::FailureFlagimpl::SharedPtr internal_failure = get_internal_failure();
    LOG_INFO("Received internal_failure: %s", MESSAGE_TO_STRING(internal_failure));

    // Example publishing messages
    isolette_cpp_pkg_interfaces::msg::RegulatorMode regulator_mode = isolette_cpp_pkg_interfaces::msg::RegulatorMode();
    put_regulator_mode(regulator_mode);
}

