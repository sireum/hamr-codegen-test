#pragma once

#include "trigger_data_cpp_pkg/base_headers/p_consumer_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class p_consumer : public p_consumer_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class p_consumer_test_access;

public:
    p_consumer();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_trig(const trigger_data_cpp_pkg_interfaces::msg::Integer32 msg);
    // extra is not a Dispatch_Trigger: production never calls this handler; a trigger's handler
    // reads the port's event with get_extra() / has_extra()
    void handle_extra(const trigger_data_cpp_pkg_interfaces::msg::Integer32 msg);

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
