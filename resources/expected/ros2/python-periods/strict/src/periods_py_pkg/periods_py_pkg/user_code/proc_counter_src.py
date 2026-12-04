#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from periods_py_pkg.base_code.proc_counter_base_src import proc_counter_base
from periods_cpp_pkg_interfaces.msg import Integer32

# This file will not be overwritten if HAMR codegen is rerun

class proc_counter(proc_counter_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_counter infrastructure set up")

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

    def handle_fastTick(self, msg):
        # Handle fastTick msg
        self.get_logger().info(f"Received fastTick: {self.message_to_string(msg)}")

    def handle_halfTick(self, msg):
        # Handle halfTick msg
        self.get_logger().info(f"Received halfTick: {self.message_to_string(msg)}")

    def handle_oddTick(self, msg):
        # Handle oddTick msg
        self.get_logger().info(f"Received oddTick: {self.message_to_string(msg)}")

    def handle_slowTick(self, msg):
        # Handle slowTick msg
        self.get_logger().info(f"Received slowTick: {self.message_to_string(msg)}")

