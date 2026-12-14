# Content between markers will be preserved if codegen is rerun

import os

from ament_index_python.packages import get_package_share_directory
from launch import LaunchDescription
from launch.actions import DeclareLaunchArgument, IncludeLaunchDescription
from launch.launch_description_sources import PythonLaunchDescriptionSource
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

    # realized by `ros2 run turtlesim turtlesim_node` - no code is generated for it
    proc_turtle_node = Node(
        package="turtlesim",
        executable="turtlesim_node",
        name="turtle",
        namespace="sim",
        # from the model (Native_Name -> Ros_Topic_Name); these take precedence over remappings= below.
        # Add your own rules with remappings= below, not a second ros_arguments=
        ros_arguments=["-r", "rostopic://turtle1/pose:=pose"],
        # LAUNCH CONFIG proc_turtle - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_turtle - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_turtle - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_turtle_node here to replace the declaration above, e.g.
    #     proc_turtle_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_turtle - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_turtle_node)

    proc_pilot_node = Node(
        package="platform_provided_remap_topology_cpp_pkg",
        executable="proc_pilot_exe",
        namespace="rover",
        # LAUNCH CONFIG proc_pilot - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG proc_pilot - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE proc_pilot - additions within these tags will be preserved when re-running Codegen
    # Rebind proc_pilot_node here to replace the declaration above, e.g.
    #     proc_pilot_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE proc_pilot - additions within these tags will be preserved when re-running Codegen
    ld.add_action(proc_pilot_node)

    ld.add_action(IncludeLaunchDescription(
        PythonLaunchDescriptionSource(
            os.path.join(
                get_package_share_directory("platform_provided_remap_topology_cpp_pkg_bringup"),
                "launch",
                "remote.launch.py"))))

    return ld
