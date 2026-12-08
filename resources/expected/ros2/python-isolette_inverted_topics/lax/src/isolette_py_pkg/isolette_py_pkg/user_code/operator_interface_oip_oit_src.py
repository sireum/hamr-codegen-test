#!/usr/bin/env python3
from isolette_cpp_pkg_interfaces.msg import OnOff, Status, Tempimpl, TempWstatusimpl
from isolette_py_pkg.base_code.operator_interface_oip_oit_base_src import (
    operator_interface_oip_oit_base,
)
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class operator_interface_oip_oit(operator_interface_oip_oit_base):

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
        regulator_status = Status()
        self.init_regulator_status(regulator_status)

        monitor_status = Status()
        self.init_monitor_status(monitor_status)

        display_temperature = Tempimpl()
        self.init_display_temperature(display_temperature)

        alarm_control = OnOff()
        self.init_alarm_control(alarm_control)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        regulator_status = self.get_regulator_status()
        self.get_logger().info(
            f'Received regulator_status: '
            f'{self.message_to_string(regulator_status)}')

        monitor_status = self.get_monitor_status()
        self.get_logger().info(
            f'Received monitor_status: '
            f'{self.message_to_string(monitor_status)}')

        display_temperature = self.get_display_temperature()
        self.get_logger().info(
            f'Received display_temperature: '
            f'{self.message_to_string(display_temperature)}')

        alarm_control = self.get_alarm_control()
        self.get_logger().info(
            f'Received alarm_control: '
            f'{self.message_to_string(alarm_control)}')

        # Example publishing messages
        lower_desired_tempWstatus = TempWstatusimpl()
        self.put_lower_desired_tempWstatus(lower_desired_tempWstatus)

        upper_desired_tempWstatus = TempWstatusimpl()
        self.put_upper_desired_tempWstatus(upper_desired_tempWstatus)

        lower_alarm_tempWstatus = TempWstatusimpl()
        self.put_lower_alarm_tempWstatus(lower_alarm_tempWstatus)

        upper_alarm_tempWstatus = TempWstatusimpl()
        self.put_upper_alarm_tempWstatus(upper_alarm_tempWstatus)
