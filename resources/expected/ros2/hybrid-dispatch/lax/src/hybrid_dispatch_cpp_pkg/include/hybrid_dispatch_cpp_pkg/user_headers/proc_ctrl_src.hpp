#pragma once

#include "hybrid_dispatch_cpp_pkg/base_headers/proc_ctrl_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_ctrl : public proc_ctrl_base
{
    // test code's access to the node's internals (milestone 2 of the testing design)
    friend class proc_ctrl_test_access;

public:
    proc_ctrl();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    // Hybrid thread: handle_<port> runs for each message on an event or event data port, and
    // timeTriggered every period, one at a time.  Events have no get_<port>.  Define all of
    // these in proc_ctrl_src.cpp; if this thread was not always Hybrid, some may be missing.
    void handle_press(const hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);
    void handle_stop();
    void timeTriggered();

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
