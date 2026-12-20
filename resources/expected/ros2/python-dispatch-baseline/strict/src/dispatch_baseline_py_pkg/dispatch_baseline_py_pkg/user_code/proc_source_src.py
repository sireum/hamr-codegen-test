#!/usr/bin/env python3
from dispatch_baseline_cpp_pkg_interfaces.msg import Integer32
from dispatch_baseline_py_pkg.base_code.proc_source_base_src import proc_source_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class proc_source(proc_source_base):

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

    def timeTriggered(self):
        # Handle communication

        # Example publishing messages
        a = Integer32()
        self.put_a(a)

        b = Integer32()
        self.put_b(b)

        self.put_e()
        d = Integer32()
        self.put_d(d)
