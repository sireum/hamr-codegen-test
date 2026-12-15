#include "hybrid_dispatch_cpp_pkg/base_headers/proc_ctrl_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_ctrl : public proc_ctrl_base
{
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
    void handle_press(const hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg);
    void handle_stop();
    void timeTriggered();

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
