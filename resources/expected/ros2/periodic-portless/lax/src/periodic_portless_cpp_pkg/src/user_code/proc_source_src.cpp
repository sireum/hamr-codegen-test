#include "periodic_portless_cpp_pkg/user_headers/proc_source_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_source::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_source::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    put_tick();
}

