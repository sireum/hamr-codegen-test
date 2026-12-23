#pragma once

#include "trigger_data_cpp_pkg/base_headers/p_producer_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class p_producer : public p_producer_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class p_producer_test_access;

public:
    p_producer();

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
