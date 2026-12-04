#include "native_names_cpp_pkg/user_headers/proc_producer_src.hpp"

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
    turtlesim::msg::Pose turtlePose = turtlesim::msg::Pose();
    put_turtlePose(turtlePose);
    geometry_msgs::msg::Pose geometryPose = geometry_msgs::msg::Pose();
    put_geometryPose(geometryPose);
    native_names_cpp_pkg_interfaces::msg::Pose ownPose = example_Pose();
    put_ownPose(ownPose);
}

