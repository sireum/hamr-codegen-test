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

    proc_producer_node = Node(
        package="gumbox_types_cpp_pkg",
        executable="proc_producer_exe",
        # LAUNCH CONFIG proc_producer - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_producer - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_producer - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_producer_node here to replace the declaration above, e.g.
    #     proc_producer_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_producer - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_producer_node)

    proc_consumer_node = Node(
        package="gumbox_types_cpp_pkg",
        executable="proc_consumer_exe",
        # LAUNCH CONFIG proc_consumer - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_consumer - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_consumer - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_consumer_node here to replace the declaration above, e.g.
    #     proc_consumer_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_consumer - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_consumer_node)

    proc_invariantOnly_node = Node(
        package="gumbox_types_cpp_pkg",
        executable="proc_invariantOnly_exe",
        # LAUNCH CONFIG proc_invariantOnly - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_invariantOnly - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_invariantOnly - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_invariantOnly_node here to replace the declaration above, e.g.
    #     proc_invariantOnly_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_invariantOnly - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_invariantOnly_node)

    proc_mirrorReader_node = Node(
        package="gumbox_types_cpp_pkg",
        executable="proc_mirrorReader_exe",
        # LAUNCH CONFIG proc_mirrorReader - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_mirrorReader - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_mirrorReader - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_mirrorReader_node here to replace the declaration above, e.g.
    #     proc_mirrorReader_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_mirrorReader - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_mirrorReader_node)

    return ld
