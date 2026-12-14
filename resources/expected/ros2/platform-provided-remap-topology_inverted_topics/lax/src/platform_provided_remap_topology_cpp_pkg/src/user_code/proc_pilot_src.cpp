#include "platform_provided_remap_topology_cpp_pkg/user_headers/proc_pilot_src.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_pilot::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    turtlesim::msg::Pose pose = turtlesim::msg::Pose();
    init_pose(pose);

    turtlesim::msg::Color color = turtlesim::msg::Color();
    init_color(color);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_pilot::timeTriggered()
{
    // Handle communication

    // example receiving messages on data ports
    turtlesim::msg::Pose::SharedPtr pose = get_pose();
    LOG_INFO("Received pose");
    turtlesim::msg::Color::SharedPtr color = get_color();
    LOG_INFO("Received color");

    // Example publishing messages
    geometry_msgs::msg::Twist cmdVel = geometry_msgs::msg::Twist();
    put_cmdVel(cmdVel);
}

