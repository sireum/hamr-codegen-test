#!/usr/bin/env python3
from rosidl_runtime_py.convert import message_to_yaml
from temp_control_mixed_u_ros_cpp_pkg_interfaces.msg import SetPoint, Temperature
from temp_control_mixed_u_ros_py_pkg.base_code.tcp_opInterface_base_src import tcp_opInterface_base

# This file will not be overwritten if HAMR codegen is rerun


class tcp_opInterface(tcp_opInterface_base):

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
        currentTemp = Temperature()
        self.init_currentTemp(currentTemp)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        currentTemp = self.get_currentTemp()
        self.get_logger().info(
            f'Received currentTemp: '
            f'{self.message_to_string(currentTemp)}')

        # Example publishing messages
        setPoint = SetPoint()
        self.put_setPoint(setPoint)
