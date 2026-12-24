#include "temp_control_cpp_pkg/user_headers/tcp_fan_src.hpp"
#include "temp_control_cpp_pkg/base_headers/enum_converter.hpp"

// Milestone 3 fixture (3a'): the fan (no contracts) acknowledges every period.

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void tcp_fan::initialize()
{
    temp_control_cpp_pkg_interfaces::msg::FanAck ack;
    ack.fan_ack = temp_control_cpp_pkg_interfaces::msg::FanAck::FAN_ACK_OK;
    put_fanAck(ack);
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void tcp_fan::timeTriggered()
{
    temp_control_cpp_pkg_interfaces::msg::FanAck ack;
    ack.fan_ack = temp_control_cpp_pkg_interfaces::msg::FanAck::FAN_ACK_OK;
    put_fanAck(ack);
}
