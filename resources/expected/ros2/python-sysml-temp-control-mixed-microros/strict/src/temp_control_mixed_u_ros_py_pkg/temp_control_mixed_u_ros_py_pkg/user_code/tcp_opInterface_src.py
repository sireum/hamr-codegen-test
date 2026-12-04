#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from temp_control_mixed_u_ros_py_pkg.base_code.tcp_opInterface_base_src import tcp_opInterface_base
from temp_control_mixed_u_ros_cpp_pkg_interfaces.msg import Temperature
from temp_control_mixed_u_ros_cpp_pkg_interfaces.msg import SetPoint
from temp_control_mixed_u_ros_py_pkg.base_code.enum_converter import *

# This file will not be overwritten if HAMR codegen is rerun

class tcp_opInterface(tcp_opInterface_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("tcp_opInterface infrastructure set up")

#=================================================
#  I n i t i a l i z e    E n t r y    P o i n t
#=================================================
    def initialize(self):
        self.get_logger().info("Initialize Entry Point invoked")

        # Initialize the node

        # Initialize the node's incoming data port values here

        # Initialize the node's incoming data port values here
        currentTemp = Temperature()
        self.init_currentTemp(currentTemp)


#=================================================
#  C o m p u t e    E n t r y    P o i n t
#=================================================
    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        currentTemp = self.get_currentTemp()
        self.get_logger().info(f"Received currentTemp: {self.message_to_string(currentTemp)}")


        # Example publishing messages
        setPoint = SetPoint()
        self.put_setPoint(setPoint)

