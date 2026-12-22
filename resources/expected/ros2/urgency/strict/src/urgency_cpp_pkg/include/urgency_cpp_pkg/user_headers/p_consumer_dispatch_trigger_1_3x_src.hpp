#pragma once

#include "urgency_cpp_pkg/base_headers/p_consumer_dispatch_trigger_1_3x_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class p_consumer_dispatch_trigger_1_3x : public p_consumer_dispatch_trigger_1_3x_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class p_consumer_dispatch_trigger_1_3x_test_access;

public:
    p_consumer_dispatch_trigger_1_3x();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_in1_urgencyMin();
    // in2 is not a Dispatch_Trigger: production never calls this handler; a trigger's handler
    // reads the port's event with get_in2() / has_in2()
    void handle_in2();
    void handle_in3_urgencyMax();

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
