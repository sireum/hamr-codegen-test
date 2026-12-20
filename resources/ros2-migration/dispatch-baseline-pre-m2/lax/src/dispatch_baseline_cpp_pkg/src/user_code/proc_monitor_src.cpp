#include "dispatch_baseline_cpp_pkg/user_headers/proc_monitor_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_monitor::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_monitor::handle_r(const dispatch_baseline_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle r msg
    LOG_INFO("Received r: %s", MESSAGE_TO_STRING(msg));
}

