#pragma once

#include "untranslated_contract_cpp_pkg/base_headers/proc_receiver_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_receiver : public proc_receiver_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class proc_receiver_test_access;

public:
    proc_receiver();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_text(const untranslated_contract_cpp_pkg_interfaces::msg::String msg);

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
