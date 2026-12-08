#include "periodic_events_cpp_pkg/user_headers/proc_psink_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_psink::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    periodic_events_cpp_pkg_interfaces::msg::Integer32 level = periodic_events_cpp_pkg_interfaces::msg::Integer32();
    init_level(level);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_psink::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    periodic_events_cpp_pkg_interfaces::msg::Integer32::SharedPtr level = get_level();
    LOG_INFO("Received level: %s", MESSAGE_TO_STRING(level));

    // Example publishing messages
    periodic_events_cpp_pkg_interfaces::msg::Integer32 echo = periodic_events_cpp_pkg_interfaces::msg::Integer32();
    put_echo(echo);
}

