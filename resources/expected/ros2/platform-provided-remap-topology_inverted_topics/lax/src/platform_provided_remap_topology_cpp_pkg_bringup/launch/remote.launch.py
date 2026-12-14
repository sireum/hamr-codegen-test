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

    # realized by `ros2 run turtlesim turtlesim_node` - no code is generated for it
    remote_proc_turtle2_node = Node(
        package="turtlesim",
        executable="turtlesim_node",
        name="turtle2",
        namespace="remote",
        # from the model (Native_Name -> Ros_Topic_Name); these take precedence over remappings= below.
        # Add your own rules with remappings= below, not a second ros_arguments=
        ros_arguments=["-r", "rostopic://turtle1/cmd_vel:=/remote_cmd_vel"],
        # LAUNCH CONFIG remote_proc_turtle2 - additions within these tags will be preserved when re-running Codegen
        # LAUNCH CONFIG remote_proc_turtle2 - additions within these tags will be preserved when re-running Codegen
    )
    # LAUNCH OVERRIDE remote_proc_turtle2 - additions within these tags will be preserved when re-running Codegen
    # Rebind remote_proc_turtle2_node here to replace the declaration above, e.g.
    #     remote_proc_turtle2_node = Node(package="...", executable="...")
    # LAUNCH OVERRIDE remote_proc_turtle2 - additions within these tags will be preserved when re-running Codegen
    ld.add_action(remote_proc_turtle2_node)

    return ld
