#pragma once

#include "untranslated_contract_cpp_pkg/base_headers/proc_sender_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_sender : public proc_sender_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class proc_sender_test_access;

public:
    proc_sender();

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
