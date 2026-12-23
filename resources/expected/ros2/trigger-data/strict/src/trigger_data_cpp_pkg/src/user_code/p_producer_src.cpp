#include "trigger_data_cpp_pkg/user_headers/p_producer_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void p_producer::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void p_producer::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    trigger_data_cpp_pkg_interfaces::msg::Integer32 l = trigger_data_cpp_pkg_interfaces::msg::Integer32();
    put_l(l);
    trigger_data_cpp_pkg_interfaces::msg::Integer32 t = trigger_data_cpp_pkg_interfaces::msg::Integer32();
    put_t(t);
    trigger_data_cpp_pkg_interfaces::msg::Integer32 x = trigger_data_cpp_pkg_interfaces::msg::Integer32();
    put_x(x);
}

