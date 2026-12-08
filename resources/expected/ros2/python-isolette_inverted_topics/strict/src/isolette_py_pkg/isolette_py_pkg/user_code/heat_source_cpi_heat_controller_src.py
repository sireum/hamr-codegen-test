#!/usr/bin/env python3
from isolette_cpp_pkg_interfaces.msg import Heat, OnOff
from isolette_py_pkg.base_code.heat_source_cpi_heat_controller_base_src import (
    heat_source_cpi_heat_controller_base,
)
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class heat_source_cpi_heat_controller(heat_source_cpi_heat_controller_base):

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
        heat_control = OnOff()
        self.init_heat_control(heat_control)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        heat_control = self.get_heat_control()
        self.get_logger().info(
            f'Received heat_control: '
            f'{self.message_to_string(heat_control)}')

        # Example publishing messages
        heat_out = Heat()
        self.put_heat_out(heat_out)
