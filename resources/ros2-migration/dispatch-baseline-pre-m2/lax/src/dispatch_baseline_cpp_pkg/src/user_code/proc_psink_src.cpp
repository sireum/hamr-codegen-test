#include "dispatch_baseline_cpp_pkg/user_headers/proc_psink_src.hpp"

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
    dispatch_baseline_cpp_pkg_interfaces::msg::Integer32 d = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32();
    init_d(d);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_psink::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    dispatch_baseline_cpp_pkg_interfaces::msg::Integer32::SharedPtr d = get_d();
    LOG_INFO("Received d: %s", MESSAGE_TO_STRING(d));

    // Example publishing messages
    dispatch_baseline_cpp_pkg_interfaces::msg::Integer32 echo = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32();
    put_echo(echo);
}

