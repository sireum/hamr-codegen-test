#include "untranslated_contract_cpp_pkg/user_headers/proc_receiver_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_receiver::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    untranslated_contract_cpp_pkg_interfaces::msg::Integer32 level = untranslated_contract_cpp_pkg_interfaces::msg::Integer32();
    init_level(level);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_receiver::handle_text(const untranslated_contract_cpp_pkg_interfaces::msg::String msg)
{
    // Handle text msg
    LOG_INFO("Received text: %s", MESSAGE_TO_STRING(msg));

    // example receiving messages on data ports
    untranslated_contract_cpp_pkg_interfaces::msg::Integer32 level = get_level();
    LOG_INFO("Received level: %s", MESSAGE_TO_STRING(level));
}

