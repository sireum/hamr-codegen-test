#!/usr/bin/env python3
from geometry_msgs.msg import Twist
from platform_provided_remap_py_pkg.base_code.proc_pilot_base_src import proc_pilot_base
from rosidl_runtime_py.convert import message_to_yaml
from turtlesim.msg import Color, Pose

# This file will not be overwritten if HAMR codegen is rerun


class proc_pilot(proc_pilot_base):

    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info(f'{self.get_name()} infrastructure set up')

    # =================================================
    #  I n i t i a l i z e    E n t r y    P o i n t
    # =================================================

    def initialize(self):
        self.get_logger().info('Initialize Entry Point invoked')

        # Initialize the node

        # Optional: override the default-constructed values of the node's incoming data ports.
        # The generated base __init__ already gives every incoming data port a default value.
        pose = Pose()
        self.init_pose(pose)

        color = Color()
        self.init_color(color)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        pose = self.get_pose()
        self.get_logger().info(
            f'Received pose: '
            f'{self.message_to_string(pose)}')

        color = self.get_color()
        self.get_logger().info(
            f'Received color: '
            f'{self.message_to_string(color)}')

        # Example publishing messages
        cmdVel = Twist()
        self.put_cmdVel(cmdVel)
