#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from turtle_control_structure_py_pkg.base_code.proc_pilot_base_src import proc_pilot_base
from turtle_control_structure_cpp_pkg_interfaces.msg import WheelSpeed
from turtle_control_structure_cpp_pkg_interfaces.msg import Empty
from turtlesim.msg import Pose
from geometry_msgs.msg import Twist
from turtle_control_structure_cpp_pkg_interfaces.msg import OperatingMode
from turtle_control_structure_cpp_pkg_interfaces.msg import TrimCommand
from turtle_control_structure_py_pkg.base_code.enum_converter import *

# This file will not be overwritten if HAMR codegen is rerun

class proc_pilot(proc_pilot_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_pilot infrastructure set up")

#=================================================
#  I n i t i a l i z e    E n t r y    P o i n t
#=================================================
    def initialize(self):
        self.get_logger().info("Initialize Entry Point invoked")

        # Initialize the node

        # Initialize the node's incoming data port values here

        # Initialize the node's incoming data port values here
        pose = Pose()
        self.init_pose(pose)


#=================================================
#  C o m p u t e    E n t r y    P o i n t
#=================================================
    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def handle_speed(self, msg):
        # Handle speed msg
        self.get_logger().info(f"Received speed: {self.message_to_string(msg)}")


        # Example receiving messages on data ports
        pose = self.get_pose()
        self.get_logger().info(f"Received pose: {self.message_to_string(pose)}")

    def handle_overspeed(self):
        # Handle overspeed event
        self.get_logger().info("Received overspeed")

