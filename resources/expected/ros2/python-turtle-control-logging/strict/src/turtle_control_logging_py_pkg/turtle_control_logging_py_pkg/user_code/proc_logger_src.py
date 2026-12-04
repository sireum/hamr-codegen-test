#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from turtle_control_logging_py_pkg.base_code.proc_logger_base_src import proc_logger_base
from rcl_interfaces.msg import Log
from turtle_control_logging_py_pkg.base_code.enum_converter import *

# This file will not be overwritten if HAMR codegen is rerun

class proc_logger(proc_logger_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_logger infrastructure set up")

#=================================================
#  I n i t i a l i z e    E n t r y    P o i n t
#=================================================
    def initialize(self):
        self.get_logger().info("Initialize Entry Point invoked")

        # Initialize the node

        # Initialize the node's incoming data port values here


#=================================================
#  C o m p u t e    E n t r y    P o i n t
#=================================================
    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def handle_rosout(self, msg):
        # Handle rosout msg
        # Deliberately does not log.  This node subscribes to /rosout, and a ROS node
        # publishes its own log records there -- so logging here would feed this handler
        # its own output and run away.  Write records to a file, a socket, or stdout;
        # anything routed through the ROS logger comes back.
        pass

