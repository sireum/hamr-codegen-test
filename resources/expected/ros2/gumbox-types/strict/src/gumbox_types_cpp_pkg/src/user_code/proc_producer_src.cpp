#include "gumbox_types_cpp_pkg/user_headers/proc_producer_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_producer::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_producer::timeTriggered()
{
    // Handle communication

    // Example publishing messages
    gumbox_types_cpp_pkg_interfaces::msg::Widths widths = example_Widths();
    put_widths(widths);
    gumbox_types_cpp_pkg_interfaces::msg::Samples samples = gumbox_types_cpp_pkg_interfaces::msg::Samples();
    put_samples(samples);
    gumbox_types_cpp_pkg_interfaces::msg::String text = gumbox_types_cpp_pkg_interfaces::msg::String();
    put_text(text);
    gumbox_types_cpp_pkg_interfaces::msg::Character ch = gumbox_types_cpp_pkg_interfaces::msg::Character();
    put_ch(ch);
    put_tick();
    gumbox_types_cpp_pkg_interfaces::msg::Samplei one = example_Samplei();
    put_one(one);
    turtlesim::msg::Pose pose = turtlesim::msg::Pose();
    put_pose(pose);
}

