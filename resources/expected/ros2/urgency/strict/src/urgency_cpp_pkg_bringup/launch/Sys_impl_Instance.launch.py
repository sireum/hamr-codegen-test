# Content between markers will be preserved if codegen is rerun

from launch import LaunchDescription
from launch.actions import DeclareLaunchArgument
from launch.substitutions import LaunchConfiguration
from launch_ros.actions import Node

# LAUNCH PREAMBLE - additions within these tags will be preserved when re-running Codegen
# Add imports and helper functions here, e.g.
#     from launch.actions import TimerAction
#
#     def delayed(action, seconds):
#         return TimerAction(period=float(seconds), actions=[action])
# LAUNCH PREAMBLE - additions within these tags will be preserved when re-running Codegen


def generate_launch_description():
    ld = LaunchDescription()

    # LAUNCH ARGUMENTS - additions within these tags will be preserved when re-running Codegen
    # Declare launch arguments here, e.g.
    #     log_file = LaunchConfiguration("log_file")
    #     ld.add_action(DeclareLaunchArgument("log_file", default_value="uros-demo.txt"))
    # then reference them from a node's config block:
    #     parameters=[{"log_file_name": log_file}],
    # LAUNCH ARGUMENTS - additions within these tags will be preserved when re-running Codegen

    p_producer_node = Node(
        package="urgency_cpp_pkg",
        executable="p_producer_exe",
        # LAUNCH CONFIG p_producer - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG p_producer - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE p_producer - additions within these tags will be preserved when re-running Codegen
    # Rebind p_producer_node here to replace the declaration above, e.g.
    #     p_producer_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE p_producer - additions within these tags will be preserved when re-running Codegen
    ld.add_action(p_producer_node)

    p_consumer_default_node = Node(
        package="urgency_cpp_pkg",
        executable="p_consumer_default_exe",
        # LAUNCH CONFIG p_consumer_default - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG p_consumer_default - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE p_consumer_default - additions within these tags will be preserved when re-running Codegen
    # Rebind p_consumer_default_node here to replace the declaration above, e.g.
    #     p_consumer_default_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE p_consumer_default - additions within these tags will be preserved when re-running Codegen
    ld.add_action(p_consumer_default_node)

    p_consumer_dispatch_trigger_1_2x_node = Node(
        package="urgency_cpp_pkg",
        executable="p_consumer_dispatch_trigger_1_2x_exe",
        # LAUNCH CONFIG p_consumer_dispatch_trigger_1_2x - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG p_consumer_dispatch_trigger_1_2x - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_1_2x - additions within these tags will be preserved when re-running Codegen
    # Rebind p_consumer_dispatch_trigger_1_2x_node here to replace the declaration above, e.g.
    #     p_consumer_dispatch_trigger_1_2x_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_1_2x - additions within these tags will be preserved when re-running Codegen
    ld.add_action(p_consumer_dispatch_trigger_1_2x_node)

    p_consumer_dispatch_trigger_2_3x_node = Node(
        package="urgency_cpp_pkg",
        executable="p_consumer_dispatch_trigger_2_3x_exe",
        # LAUNCH CONFIG p_consumer_dispatch_trigger_2_3x - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG p_consumer_dispatch_trigger_2_3x - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_2_3x - additions within these tags will be preserved when re-running Codegen
    # Rebind p_consumer_dispatch_trigger_2_3x_node here to replace the declaration above, e.g.
    #     p_consumer_dispatch_trigger_2_3x_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_2_3x - additions within these tags will be preserved when re-running Codegen
    ld.add_action(p_consumer_dispatch_trigger_2_3x_node)

    p_consumer_dispatch_trigger_1_3x_node = Node(
        package="urgency_cpp_pkg",
        executable="p_consumer_dispatch_trigger_1_3x_exe",
        # LAUNCH CONFIG p_consumer_dispatch_trigger_1_3x - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG p_consumer_dispatch_trigger_1_3x - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_1_3x - additions within these tags will be preserved when re-running Codegen
    # Rebind p_consumer_dispatch_trigger_1_3x_node here to replace the declaration above, e.g.
    #     p_consumer_dispatch_trigger_1_3x_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE p_consumer_dispatch_trigger_1_3x - additions within these tags will be preserved when re-running Codegen
    ld.add_action(p_consumer_dispatch_trigger_1_3x_node)

    return ld
