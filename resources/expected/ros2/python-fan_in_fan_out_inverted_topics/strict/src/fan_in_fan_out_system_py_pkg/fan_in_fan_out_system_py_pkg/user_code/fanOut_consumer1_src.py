#!/usr/bin/env python3
from fan_in_fan_out_system_py_pkg.base_code.fanOut_consumer1_base_src import fanOut_consumer1_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class fanOut_consumer1(fanOut_consumer1_base):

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

    def handle_myInteger(self, msg):
        # Handle myInteger msg
        self.get_logger().info(
            f'Received myInteger: '
            f'{self.message_to_string(msg)}')
