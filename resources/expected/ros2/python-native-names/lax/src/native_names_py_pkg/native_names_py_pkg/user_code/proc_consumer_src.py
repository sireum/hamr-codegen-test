#!/usr/bin/env python3
from native_names_py_pkg.base_code.proc_consumer_base_src import proc_consumer_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class proc_consumer(proc_consumer_base):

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

        # Initialize the node's incoming data port values here

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def handle_turtlePose(self, msg):
        # Handle turtlePose msg
        self.get_logger().info(
            f'Received turtlePose: '
            f'{self.message_to_string(msg)}')

    def handle_geometryPose(self, msg):
        # Handle geometryPose msg
        self.get_logger().info(
            f'Received geometryPose: '
            f'{self.message_to_string(msg)}')

    def handle_ownPose(self, msg):
        # Handle ownPose msg
        self.get_logger().info(
            f'Received ownPose: '
            f'{self.message_to_string(msg)}')
