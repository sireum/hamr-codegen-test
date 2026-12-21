#include "urgency_cpp_pkg/user_headers/p_producer_src.hpp"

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
    put_o1();
    put_o2();
    put_o3();
}

