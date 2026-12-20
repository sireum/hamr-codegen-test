#pragma once

#include "temp_control_mixed_u_ros_cpp_pkg/base_headers/tcp_opInterface_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class tcp_opInterface : public tcp_opInterface_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class tcp_opInterface_test_access;

public:
    tcp_opInterface();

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
