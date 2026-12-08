#!/usr/bin/env python3
from isolette_cpp_pkg_interfaces.msg import FailureFlagimpl, RegulatorMode, TempWstatusimpl
from isolette_py_pkg.base_code.thermostat_regulate_temperature_manage_regulator_mode_mrmt_base_src import (  # noqa: E501
    thermostat_regulate_temperature_manage_regulator_mode_mrmt_base,
)
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class thermostat_regulate_temperature_manage_regulator_mode_mrmt(
    thermostat_regulate_temperature_manage_regulator_mode_mrmt_base
):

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
        current_tempWstatus = TempWstatusimpl()
        self.init_current_tempWstatus(current_tempWstatus)

        interface_failure = FailureFlagimpl()
        self.init_interface_failure(interface_failure)

        internal_failure = FailureFlagimpl()
        self.init_internal_failure(internal_failure)

    # =================================================
    #  C o m p u t e    E n t r y    P o i n t
    # =================================================

    def message_to_string(self, msg):
        yaml_str = message_to_yaml(msg)
        return yaml_str

    def timeTriggered(self):
        # Handle communication

        # Example receiving messages on data ports
        current_tempWstatus = self.get_current_tempWstatus()
        self.get_logger().info(
            f'Received current_tempWstatus: '
            f'{self.message_to_string(current_tempWstatus)}')

        interface_failure = self.get_interface_failure()
        self.get_logger().info(
            f'Received interface_failure: '
            f'{self.message_to_string(interface_failure)}')

        internal_failure = self.get_internal_failure()
        self.get_logger().info(
            f'Received internal_failure: '
            f'{self.message_to_string(internal_failure)}')

        # Example publishing messages
        regulator_mode = RegulatorMode()
        self.put_regulator_mode(regulator_mode)
