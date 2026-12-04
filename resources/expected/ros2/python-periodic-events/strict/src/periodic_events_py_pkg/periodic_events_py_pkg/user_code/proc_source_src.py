#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from periodic_events_py_pkg.base_code.proc_source_base_src import proc_source_base
from periodic_events_cpp_pkg_interfaces.msg import Empty
from periodic_events_cpp_pkg_interfaces.msg import Integer32

# This file will not be overwritten if HAMR codegen is rerun

class proc_source(proc_source_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_source infrastructure set up")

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

    def timeTriggered(self):
        # Handle communication

        # Example publishing messages
        self.put_tick()
        reading = Integer32()
        self.put_reading(reading)

        level = Integer32()
        self.put_level(level)

