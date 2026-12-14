#include "platform_provided_remap_topology_microros_pkg/base_headers/proc_mon_base_src.h"

// Content between markers will be preserved if codegen is rerun

// Forward declaration of user compute entry point
void proc_mon_timeTriggered(proc_mon_base_t * self);

// Static instance pointer for timer and subscription callback context
// (heap-free, MCU-compatible)
static proc_mon_base_t * g_self = NULL;

// Logger name used by the LOG_* macros; updated to the node's actual logger
// name once the node has been initialized
const char * proc_mon_logger_name = "proc_mon";

// NODE OPTIONS - additions within these tags will be preserved when re-running Codegen
// Add rcl arguments after "--ros-args", e.g. a remap rule binding one of this
// node's topics to a preexisting node's topic:
//     "-r", "some_port:=/some/other/topic"
// Write the match side of a remap rule relative (no leading '/') so that it keeps
// matching if the node is later placed in a namespace.
static const char * const node_options[] = {
    "--ros-args"
};
// NODE OPTIONS - additions within these tags will be preserved when re-running Codegen

// USER DECLARATIONS - additions within these tags will be preserved when re-running Codegen
// Storage for message fields codegen could not size from the model, e.g. a sequence
// or string field of a platform-provided type whose mirror declares no dimensions:
//     static float joy_axes_buf[8];
// USER DECLARATIONS - additions within these tags will be preserved when re-running Codegen

//=================================================
//  S u b s c r i p t i o n   C a l l b a c k s
//=================================================

static void proc_mon_pose_subscription_callback(const void * msgin)
{
    // Intentionally does nothing.  A data port latches its newest value, and the
    // executor has already written that value into proc_mon_pose_msg: it is the
    // buffer handed to rclc_executor_add_subscription, so rcl_take fills it before
    // this callback is invoked, and get_pose returns that same storage.
    //
    // The function exists because rclc requires a non-NULL callback to register the
    // subscription, and the subscription is what makes the executor take at all.
    (void)msgin;
}

//=================================================
//  C a l l b a c k   a n d   T i m e r
//=================================================

static void period_timer_callback(rcl_timer_t * timer, int64_t last_call_time)
{
    (void)timer;
    (void)last_call_time;
    if (g_self != NULL) {
        proc_mon_timeTriggered(g_self);
    }
}

//=================================================
//  I n i t i a l i z a t i o n
//=================================================

rcl_ret_t proc_mon_base_init(proc_mon_base_t * self)
{
    g_self = self;

    self->allocator = rcl_get_default_allocator();

    rcl_init_options_t init_options = rcl_get_zero_initialized_init_options();
    RCL_CHECK(rcl_init_options_init(&init_options, self->allocator));

    RCL_CHECK(rclc_support_init_with_options(
        &self->support,
        (int) (sizeof(node_options) / sizeof(node_options[0])), node_options,
        &init_options, &self->allocator));

    RCL_CHECK(rclc_node_init_default(&self->node, "proc_mon", "rover", &self->support));

    // Retrieve the node's registered logger name for use by the LOG_* macros
    const char * logger_name = rcl_node_get_logger_name(&self->node);
    if (logger_name != NULL) {
        proc_mon_logger_name = logger_name;
    }

    // Setting up connections
    // Setting up subscriptions
    RCL_CHECK(rclc_subscription_init_default(
        &self->proc_mon_pose_subscription,
        &self->node,
        ROSIDL_GET_MSG_TYPE_SUPPORT(turtlesim, msg, Pose),
        "/sim/pose"));

    // timeTriggered callback timer
    RCL_CHECK(rclc_timer_init_default(
        &self->period_timer,
        &self->support,
        100000000, // ns
        period_timer_callback));

    // USER INIT - additions within these tags will be preserved when re-running Codegen
    // Attach storage declared above to the corresponding message fields, e.g.:
    //     self->proc_ttj_joy_msg.axes.data = joy_axes_buf;
    //     self->proc_ttj_joy_msg.axes.capacity = 8;
    //     self->proc_ttj_joy_msg.axes.size = 0;
    // USER INIT - additions within these tags will be preserved when re-running Codegen

    RCL_CHECK(rclc_executor_init(&self->executor, &self->support.context, 2, &self->allocator));
    RCL_CHECK(rclc_executor_add_timer(&self->executor, &self->period_timer));
    RCL_CHECK(rclc_executor_add_subscription(&self->executor, &self->proc_mon_pose_subscription, &self->proc_mon_pose_msg, proc_mon_pose_subscription_callback, ON_NEW_DATA));

    return RCL_RET_OK;
}

void proc_mon_base_spin(proc_mon_base_t * self)
{
    rclc_executor_spin(&self->executor);
}

//=================================================
//  C o m m u n i c a t i o n
//=================================================


//=================================================
//  D a t a   P o r t   A c c e s s
//=================================================

turtlesim__msg__Pose * get_pose(proc_mon_base_t * self)
{
    return &self->proc_mon_pose_msg;
}

