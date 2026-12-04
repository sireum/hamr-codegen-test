#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from periodic_portless_py_pkg.base_code.proc_sink_base_src import proc_sink_base
from periodic_portless_cpp_pkg_interfaces.msg import Empty

# This file will not be overwritten if HAMR codegen is rerun

class proc_sink(proc_sink_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_sink infrastructure set up")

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

    def handle_tick(self):
        # Handle tick event
        self.get_logger().info("Received tick")

