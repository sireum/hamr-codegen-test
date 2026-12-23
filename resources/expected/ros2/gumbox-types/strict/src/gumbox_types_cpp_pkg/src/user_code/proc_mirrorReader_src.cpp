#include "gumbox_types_cpp_pkg/user_headers/proc_mirrorReader_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_mirrorReader::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_mirrorReader::handle_pose(const turtlesim::msg::Pose msg)
{
    // Handle pose msg
    LOG_INFO("Received pose");
}

