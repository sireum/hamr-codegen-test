#pragma once

#include "isolette_cpp_pkg/base_headers/operator_interface_operator_interface_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class operator_interface_operator_interface : public operator_interface_operator_interface_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class operator_interface_operator_interface_test_access;

public:
    operator_interface_operator_interface();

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
