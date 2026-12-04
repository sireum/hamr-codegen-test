#!/usr/bin/env python3
import rclpy
from rclpy.node import Node
from rosidl_runtime_py.convert import message_to_yaml
from native_names_py_pkg.base_code.proc_producer_base_src import proc_producer_base
from turtlesim.msg import Pose as turtlesim_Pose
from geometry_msgs.msg import Pose as geometry_msgs_Pose
from native_names_cpp_pkg_interfaces.msg import Pose

# This file will not be overwritten if HAMR codegen is rerun

class proc_producer(proc_producer_base):
    def __init__(self):
        super().__init__()
        # invoke initialize entry point
        self.initialize()

        self.get_logger().info("proc_producer infrastructure set up")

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
        turtlePose = turtlesim_Pose()
        self.put_turtlePose(turtlePose)

        geometryPose = geometry_msgs_Pose()
        self.put_geometryPose(geometryPose)

        ownPose = Pose()
        self.put_ownPose(ownPose)

