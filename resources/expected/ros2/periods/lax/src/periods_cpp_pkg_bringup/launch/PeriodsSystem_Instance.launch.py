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

    proc_fast_node = Node(
        package="periods_cpp_pkg",
        executable="proc_fast_exe",
        # LAUNCH CONFIG proc_fast - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_fast - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_fast - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_fast_node here to replace the declaration above, e.g.
    #     proc_fast_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_fast - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_fast_node)

    proc_half_node = Node(
        package="periods_cpp_pkg",
        executable="proc_half_exe",
        # LAUNCH CONFIG proc_half - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_half - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_half - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_half_node here to replace the declaration above, e.g.
    #     proc_half_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_half - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_half_node)

    proc_odd_node = Node(
        package="periods_cpp_pkg",
        executable="proc_odd_exe",
        # LAUNCH CONFIG proc_odd - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_odd - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_odd - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_odd_node here to replace the declaration above, e.g.
    #     proc_odd_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_odd - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_odd_node)

    proc_slow_node = Node(
        package="periods_cpp_pkg",
        executable="proc_slow_exe",
        # LAUNCH CONFIG proc_slow - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_slow - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_slow - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_slow_node here to replace the declaration above, e.g.
    #     proc_slow_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_slow - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_slow_node)

    proc_counter_node = Node(
        package="periods_cpp_pkg",
        executable="proc_counter_exe",
        # LAUNCH CONFIG proc_counter - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_counter - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_counter - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_counter_node here to replace the declaration above, e.g.
    #     proc_counter_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_counter - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_counter_node)

    return ld
