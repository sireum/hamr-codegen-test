#include "platform_provided_remap_topology_microros_pkg/user_headers/proc_mon_src.h"


// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_mon_initialize(proc_mon_base_t * self)
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_mon_timeTriggered(proc_mon_base_t * self)
{
    // Handle communication

    // example receiving messages on data ports
    turtlesim__msg__Pose * pose = get_pose(self);

    // Example publishing messages
}
