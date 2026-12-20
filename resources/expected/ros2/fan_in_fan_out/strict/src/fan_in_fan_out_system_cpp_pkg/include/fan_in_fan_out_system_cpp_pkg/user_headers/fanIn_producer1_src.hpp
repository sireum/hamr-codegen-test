#pragma once

#include "fan_in_fan_out_system_cpp_pkg/base_headers/fanIn_producer1_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class fanIn_producer1 : public fanIn_producer1_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class fanIn_producer1_test_access;

public:
    fanIn_producer1();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void timeTriggered();

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
