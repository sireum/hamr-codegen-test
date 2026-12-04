#include "periods_cpp_pkg/user_headers/proc_counter_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_counter::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_counter::handle_fastTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle fastTick msg
    LOG_INFO("Received fastTick: %s", MESSAGE_TO_STRING(msg));
}

void proc_counter::handle_halfTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle halfTick msg
    LOG_INFO("Received halfTick: %s", MESSAGE_TO_STRING(msg));
}

void proc_counter::handle_oddTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle oddTick msg
    LOG_INFO("Received oddTick: %s", MESSAGE_TO_STRING(msg));
}

void proc_counter::handle_slowTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle slowTick msg
    LOG_INFO("Received slowTick: %s", MESSAGE_TO_STRING(msg));
}

