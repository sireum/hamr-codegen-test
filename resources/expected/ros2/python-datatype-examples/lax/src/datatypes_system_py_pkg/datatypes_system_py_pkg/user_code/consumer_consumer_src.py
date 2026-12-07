#!/usr/bin/env python3
from datatypes_system_py_pkg.base_code.consumer_consumer_base_src import consumer_consumer_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class consumer_consumer(consumer_consumer_base):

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

    def handle_myBoolean(self, msg):
        # Handle myBoolean msg
        self.get_logger().info(
            f'Received myBoolean: '
            f'{self.message_to_string(msg)}')

    def handle_myInteger(self, msg):
        # Handle myInteger msg
        self.get_logger().info(
            f'Received myInteger: '
            f'{self.message_to_string(msg)}')

    def handle_myFloat(self, msg):
        # Handle myFloat msg
        self.get_logger().info(
            f'Received myFloat: '
            f'{self.message_to_string(msg)}')

    def handle_myCharacter(self, msg):
        # Handle myCharacter msg
        self.get_logger().info(
            f'Received myCharacter: '
            f'{self.message_to_string(msg)}')

    def handle_myString(self, msg):
        # Handle myString msg
        self.get_logger().info(
            f'Received myString: '
            f'{self.message_to_string(msg)}')

    def handle_myInt8(self, msg):
        # Handle myInt8 msg
        self.get_logger().info(
            f'Received myInt8: '
            f'{self.message_to_string(msg)}')

    def handle_myInt16(self, msg):
        # Handle myInt16 msg
        self.get_logger().info(
            f'Received myInt16: '
            f'{self.message_to_string(msg)}')

    def handle_myInt32(self, msg):
        # Handle myInt32 msg
        self.get_logger().info(
            f'Received myInt32: '
            f'{self.message_to_string(msg)}')

    def handle_myInt64(self, msg):
        # Handle myInt64 msg
        self.get_logger().info(
            f'Received myInt64: '
            f'{self.message_to_string(msg)}')

    def handle_myUInt8(self, msg):
        # Handle myUInt8 msg
        self.get_logger().info(
            f'Received myUInt8: '
            f'{self.message_to_string(msg)}')

    def handle_myUInt16(self, msg):
        # Handle myUInt16 msg
        self.get_logger().info(
            f'Received myUInt16: '
            f'{self.message_to_string(msg)}')

    def handle_myUInt32(self, msg):
        # Handle myUInt32 msg
        self.get_logger().info(
            f'Received myUInt32: '
            f'{self.message_to_string(msg)}')

    def handle_myUInt64(self, msg):
        # Handle myUInt64 msg
        self.get_logger().info(
            f'Received myUInt64: '
            f'{self.message_to_string(msg)}')

    def handle_myFloat32(self, msg):
        # Handle myFloat32 msg
        self.get_logger().info(
            f'Received myFloat32: '
            f'{self.message_to_string(msg)}')

    def handle_myFloat64(self, msg):
        # Handle myFloat64 msg
        self.get_logger().info(
            f'Received myFloat64: '
            f'{self.message_to_string(msg)}')

    def handle_myEnum(self, msg):
        # Handle myEnum msg
        self.get_logger().info(
            f'Received myEnum: '
            f'{self.message_to_string(msg)}')

    def handle_myStruct(self, msg):
        # Handle myStruct msg
        self.get_logger().info(
            f'Received myStruct: '
            f'{self.message_to_string(msg)}')

    def handle_myArray1(self, msg):
        # Handle myArray1 msg
        self.get_logger().info(
            f'Received myArray1: '
            f'{self.message_to_string(msg)}')

    def handle_myArray2(self, msg):
        # Handle myArray2 msg
        self.get_logger().info(
            f'Received myArray2: '
            f'{self.message_to_string(msg)}')

    def handle_myArray3(self, msg):
        # Handle myArray3 msg
        self.get_logger().info(
            f'Received myArray3: '
            f'{self.message_to_string(msg)}')
