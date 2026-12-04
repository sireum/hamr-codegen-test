#include "native_names_cpp_pkg/user_headers/proc_consumer_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_consumer::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_consumer::handle_turtlePose(const turtlesim::msg::Pose::SharedPtr msg)
{
    // Handle turtlePose msg
    LOG_INFO("Received turtlePose");
}

void proc_consumer::handle_geometryPose(const geometry_msgs::msg::Pose::SharedPtr msg)
{
    // Handle geometryPose msg
    LOG_INFO("Received geometryPose");
}

void proc_consumer::handle_ownPose(const native_names_cpp_pkg_interfaces::msg::Pose::SharedPtr msg)
{
    // Handle ownPose msg
    LOG_INFO("Received ownPose: %s", MESSAGE_TO_STRING(msg));
}

