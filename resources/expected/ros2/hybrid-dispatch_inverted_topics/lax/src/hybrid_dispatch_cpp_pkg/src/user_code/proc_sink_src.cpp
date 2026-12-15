#include "hybrid_dispatch_cpp_pkg/user_headers/proc_sink_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_sink::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_sink::handle_command(const hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle command msg
    LOG_INFO("Received command: %s", MESSAGE_TO_STRING(msg));
}

