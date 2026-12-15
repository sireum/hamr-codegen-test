#include "hybrid_dispatch_cpp_pkg/user_headers/proc_ctrl_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_ctrl::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32 speed = hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32();
    init_speed(speed);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_ctrl::handle_press(const hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg)
{
    // Handle press msg
    LOG_INFO("Received press: %s", MESSAGE_TO_STRING(msg));

    // example receiving messages on data ports
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr speed = get_speed();
    LOG_INFO("Received speed: %s", MESSAGE_TO_STRING(speed));
}

void proc_ctrl::handle_stop()
{
    // Handle stop event
    LOG_INFO("Received stop");
}

void proc_ctrl::timeTriggered()
{
    // Runs every period, never at the same time as a handle_<port> method.  Events are not
    // readable here: each is delivered to its handler, which can save what is needed here in
    // a member variable.

    // example receiving messages on data ports
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr speed = get_speed();
    LOG_INFO("Received speed: %s", MESSAGE_TO_STRING(speed));

    // Example publishing messages
    hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32 command = hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32();
    put_command(command);
    put_stopped();
}

