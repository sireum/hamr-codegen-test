#pragma once

#include "periods_cpp_pkg/base_headers/proc_counter_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_counter : public proc_counter_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class proc_counter_test_access;

public:
    proc_counter();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_fastTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);
    void handle_halfTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);
    void handle_oddTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);
    void handle_slowTick(const periods_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
