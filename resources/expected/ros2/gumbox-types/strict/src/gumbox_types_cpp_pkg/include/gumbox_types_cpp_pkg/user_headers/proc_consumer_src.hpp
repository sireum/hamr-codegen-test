#pragma once

#include "gumbox_types_cpp_pkg/base_headers/proc_consumer_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_consumer : public proc_consumer_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class proc_consumer_test_access;

public:
    proc_consumer();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_samples(const gumbox_types_cpp_pkg_interfaces::msg::Samples msg);
    void handle_text(const gumbox_types_cpp_pkg_interfaces::msg::String msg);
    void handle_ch(const gumbox_types_cpp_pkg_interfaces::msg::Character msg);
    void handle_tick();

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
