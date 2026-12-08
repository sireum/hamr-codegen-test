#!/usr/bin/env python3
from periodic_events_cpp_pkg_interfaces.msg import Integer32
from periodic_events_py_pkg.base_code.proc_ssink_base_src import proc_ssink_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class proc_ssink(proc_ssink_base):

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

        # Optional: override the default-constructed values of the node's incoming data ports.
        # The generated base __init__ already gives every incoming data port a default value.
        level = Integer32()
        self.init_level(level)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def handle_tick(self):
        # Handle tick event
        self.get_logger().info('Received tick')

        # Example receiving messages on data ports
        level = self.get_level()
        self.get_logger().info(
            f'Received level: '
            f'{self.message_to_string(level)}')

    def handle_reading(self, msg):
        # Handle reading msg
        self.get_logger().info(
            f'Received reading: '
            f'{self.message_to_string(msg)}')
