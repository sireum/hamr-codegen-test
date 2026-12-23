#include "trigger_data_cpp_pkg/user_headers/p_consumer_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void p_consumer::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    trigger_data_cpp_pkg_interfaces::msg::Integer32 level = trigger_data_cpp_pkg_interfaces::msg::Integer32();
    init_level(level);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void p_consumer::handle_trig(const trigger_data_cpp_pkg_interfaces::msg::Integer32 msg)
{
    // Handle trig msg
    LOG_INFO("Received trig: %s", MESSAGE_TO_STRING(msg));

    // example receiving messages on data ports
    trigger_data_cpp_pkg_interfaces::msg::Integer32 level = get_level();
    LOG_INFO("Received level: %s", MESSAGE_TO_STRING(level));
}

// extra is not a Dispatch_Trigger: production never calls this handler; a trigger's handler
// reads the port's event with get_extra() / has_extra()
void p_consumer::handle_extra(const trigger_data_cpp_pkg_interfaces::msg::Integer32 msg)
{
    // Handle extra msg
    LOG_INFO("Received extra: %s", MESSAGE_TO_STRING(msg));
}

