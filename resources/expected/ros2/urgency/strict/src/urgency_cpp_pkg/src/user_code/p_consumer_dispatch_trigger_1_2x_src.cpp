#include "urgency_cpp_pkg/user_headers/p_consumer_dispatch_trigger_1_2x_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void p_consumer_dispatch_trigger_1_2x::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void p_consumer_dispatch_trigger_1_2x::handle_in1_urgencyMin()
{
    // Handle in1_urgencyMin event
    LOG_INFO("Received in1_urgencyMin");
}

void p_consumer_dispatch_trigger_1_2x::handle_in2()
{
    // Handle in2 event
    LOG_INFO("Received in2");
}

// in3_urgencyMax is not a Dispatch_Trigger: production never calls this handler; a trigger's handler
// reads the port's event with get_in3_urgencyMax() / has_in3_urgencyMax()
void p_consumer_dispatch_trigger_1_2x::handle_in3_urgencyMax()
{
    // Handle in3_urgencyMax event
    LOG_INFO("Received in3_urgencyMax");
}

