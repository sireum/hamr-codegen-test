#include "hybrid_dispatch_cpp_pkg/user_headers/proc_right_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_right::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_right::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32 press = hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32();
    put_press(press);
    put_stop();
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32 speed = hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32();
    put_speed(speed);
}

