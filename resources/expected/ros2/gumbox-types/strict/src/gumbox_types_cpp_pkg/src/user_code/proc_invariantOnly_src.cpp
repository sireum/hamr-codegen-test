#include "gumbox_types_cpp_pkg/user_headers/proc_invariantOnly_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_invariantOnly::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    gumbox_types_cpp_pkg_interfaces::msg::Samplei one = example_Samplei();
    init_one(one);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_invariantOnly::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    gumbox_types_cpp_pkg_interfaces::msg::Samplei one = get_one();
    LOG_INFO("Received one: %s", MESSAGE_TO_STRING(one));

    // Example publishing messages
    gumbox_types_cpp_pkg_interfaces::msg::Integer32 level = gumbox_types_cpp_pkg_interfaces::msg::Integer32();
    put_level(level);
}

