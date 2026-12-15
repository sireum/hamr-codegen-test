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

    proc_left_node = Node(
        package="hybrid_dispatch_cpp_pkg",
        executable="proc_left_exe",
        # LAUNCH CONFIG proc_left - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_left - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_left - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_left_node here to replace the declaration above, e.g.
    #     proc_left_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_left - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_left_node)

    proc_right_node = Node(
        package="hybrid_dispatch_cpp_pkg",
        executable="proc_right_exe",
        # LAUNCH CONFIG proc_right - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_right - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_right - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_right_node here to replace the declaration above, e.g.
    #     proc_right_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_right - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_right_node)

    proc_ctrl_node = Node(
        package="hybrid_dispatch_cpp_pkg",
        executable="proc_ctrl_exe",
        # LAUNCH CONFIG proc_ctrl - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_ctrl - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_ctrl - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_ctrl_node here to replace the declaration above, e.g.
    #     proc_ctrl_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_ctrl - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_ctrl_node)

    proc_pacer_node = Node(
        package="hybrid_dispatch_cpp_pkg",
        executable="proc_pacer_exe",
        # LAUNCH CONFIG proc_pacer - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_pacer - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_pacer - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_pacer_node here to replace the declaration above, e.g.
    #     proc_pacer_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_pacer - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_pacer_node)

    proc_sink_node = Node(
        package="hybrid_dispatch_cpp_pkg",
        executable="proc_sink_exe",
        # LAUNCH CONFIG proc_sink - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_sink - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_sink - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_sink_node here to replace the declaration above, e.g.
    #     proc_sink_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_sink - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_sink_node)

    return ld
