#!/usr/bin/env python3
from datatypes_system_cpp_pkg_interfaces.msg import (
    Boolean,
    Character,
    Float32,
    Float64,
    Integer16,
    Integer32,
    Integer64,
    Integer8,
    MyArrayOneDim,
    MyArrayTwoDim,
    MyArrayUnbounded,
    MyEnum,
    MyStructi,
    String,
    Unsigned16,
    Unsigned32,
    Unsigned64,
    Unsigned8,
)
from datatypes_system_py_pkg.base_code.producer_producer_base_src import producer_producer_base
from rosidl_runtime_py.convert import message_to_yaml

# This file will not be overwritten if HAMR codegen is rerun


class producer_producer(producer_producer_base):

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
        myBoolean = Boolean()
        self.put_myBoolean(myBoolean)

        myInteger = Integer64()
        self.put_myInteger(myInteger)

        myFloat = Float64()
        self.put_myFloat(myFloat)

        myCharacter = Character()
        self.put_myCharacter(myCharacter)

        myString = String()
        self.put_myString(myString)

        myInt8 = Integer8()
        self.put_myInt8(myInt8)

        myInt16 = Integer16()
        self.put_myInt16(myInt16)

        myInt32 = Integer32()
        self.put_myInt32(myInt32)

        myInt64 = Integer64()
        self.put_myInt64(myInt64)

        myUInt8 = Unsigned8()
        self.put_myUInt8(myUInt8)

        myUInt16 = Unsigned16()
        self.put_myUInt16(myUInt16)

        myUInt32 = Unsigned32()
        self.put_myUInt32(myUInt32)

        myUInt64 = Unsigned64()
        self.put_myUInt64(myUInt64)

        myFloat32 = Float32()
        self.put_myFloat32(myFloat32)

        myFloat64 = Float64()
        self.put_myFloat64(myFloat64)

        myEnum = MyEnum()
        self.put_myEnum(myEnum)

        myStruct = MyStructi()
        self.put_myStruct(myStruct)

        myArray1 = MyArrayOneDim()
        self.put_myArray1(myArray1)

        myArray2 = MyArrayUnbounded()
        self.put_myArray2(myArray2)

        myArray3 = MyArrayTwoDim()
        self.put_myArray3(myArray3)
