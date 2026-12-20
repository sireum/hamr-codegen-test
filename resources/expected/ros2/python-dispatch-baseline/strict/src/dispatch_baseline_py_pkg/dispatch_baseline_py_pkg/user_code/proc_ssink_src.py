#!/usr/bin/env python3
from dispatch_baseline_cpp_pkg_interfaces.msg import Integer32
from dispatch_baseline_py_pkg.base_code.proc_ssink_base_src import proc_ssink_base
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
        d = Integer32()
        self.init_d(d)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def handle_a(self, msg):
        # Handle a msg
        self.get_logger().info(
            f'Received a: '
            f'{self.message_to_string(msg)}')

        # Example receiving messages on data ports
        d = self.get_d()
        self.get_logger().info(
            f'Received d: '
            f'{self.message_to_string(d)}')

    def handle_b(self, msg):
        # Handle b msg
        self.get_logger().info(
            f'Received b: '
            f'{self.message_to_string(msg)}')

    def handle_e(self):
        # Handle e event
        self.get_logger().info('Received e')
