#pragma once

#include "building_control_cpp_pkg/base_headers/tcp_tempSensor_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class tcp_tempSensor : public tcp_tempSensor_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class tcp_tempSensor_test_access;

public:
    tcp_tempSensor();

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
