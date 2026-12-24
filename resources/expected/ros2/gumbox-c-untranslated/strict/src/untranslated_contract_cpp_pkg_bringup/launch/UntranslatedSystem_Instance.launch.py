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

    proc_sender_node = Node(
        package="untranslated_contract_cpp_pkg",
        executable="proc_sender_exe",
        # LAUNCH CONFIG proc_sender - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_sender - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_sender - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_sender_node here to replace the declaration above, e.g.
    #     proc_sender_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_sender - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_sender_node)

    proc_receiver_node = Node(
        package="untranslated_contract_cpp_pkg",
        executable="proc_receiver_exe",
        # LAUNCH CONFIG proc_receiver - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_receiver - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_receiver - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_receiver_node here to replace the declaration above, e.g.
    #     proc_receiver_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_receiver - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_receiver_node)

    return ld
