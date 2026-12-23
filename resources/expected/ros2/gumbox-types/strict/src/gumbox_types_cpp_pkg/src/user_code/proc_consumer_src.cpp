#include "gumbox_types_cpp_pkg/user_headers/proc_consumer_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_consumer::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    gumbox_types_cpp_pkg_interfaces::msg::Widths widths = example_Widths();
    init_widths(widths);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_consumer::handle_samples(const gumbox_types_cpp_pkg_interfaces::msg::Samples msg)
{
    // Handle samples msg
    LOG_INFO("Received samples: %s", MESSAGE_TO_STRING(msg));

    // example receiving messages on data ports
    gumbox_types_cpp_pkg_interfaces::msg::Widths widths = get_widths();
    LOG_INFO("Received widths: %s", MESSAGE_TO_STRING(widths));
}

void proc_consumer::handle_text(const gumbox_types_cpp_pkg_interfaces::msg::String msg)
{
    // Handle text msg
    LOG_INFO("Received text: %s", MESSAGE_TO_STRING(msg));
}

void proc_consumer::handle_ch(const gumbox_types_cpp_pkg_interfaces::msg::Character msg)
{
    // Handle ch msg
    LOG_INFO("Received ch: %s", MESSAGE_TO_STRING(msg));
}

void proc_consumer::handle_tick()
{
    // Handle tick event
    LOG_INFO("Received tick");
}

