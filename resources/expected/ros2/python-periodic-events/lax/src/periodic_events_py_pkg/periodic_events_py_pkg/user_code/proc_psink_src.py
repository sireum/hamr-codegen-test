#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from periodic_events_py_pkg.base_code.proc_psink_base_src import proc_psink_base
from periodic_events_cpp_pkg_interfaces.msg import Empty
from periodic_events_cpp_pkg_interfaces.msg import Integer32

# This file will not be overwritten if HAMR codegen is rerun

class proc_psink(proc_psink_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_psink infrastructure set up")

#=================================================
#  I n i t i a l i z e    E n t r y    P o i n t
#=================================================
    def initialize(self):
        self.get_logger().info("Initialize Entry Point invoked")

        # Initialize the node

        # Initialize the node's incoming data port values here

        # Initialize the node's incoming data port values here
        level = Integer32()
        self.init_level(level)


#=================================================
#  C o m p u t e    E n t r y    P o i n t
#=================================================
    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        level = self.get_level()
        self.get_logger().info(f"Received level: {self.message_to_string(level)}")


        # Example receiving events: get_<port> returns what arrived since the last dispatch, or None
        if self.get_tick() is not None:
            self.get_logger().info("Received tick")
        reading = self.get_reading()
        if reading is not None:
            self.get_logger().info(f"Received reading: {self.message_to_string(reading)}")

        # Example publishing messages
        echo = Integer32()
        self.put_echo(echo)

