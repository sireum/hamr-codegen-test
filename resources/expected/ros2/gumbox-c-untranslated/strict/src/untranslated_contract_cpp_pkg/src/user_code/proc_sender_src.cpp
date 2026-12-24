#include "untranslated_contract_cpp_pkg/user_headers/proc_sender_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_sender::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_sender::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    untranslated_contract_cpp_pkg_interfaces::msg::String text = untranslated_contract_cpp_pkg_interfaces::msg::String();
    put_text(text);
    untranslated_contract_cpp_pkg_interfaces::msg::Integer32 level = untranslated_contract_cpp_pkg_interfaces::msg::Integer32();
    put_level(level);
}

