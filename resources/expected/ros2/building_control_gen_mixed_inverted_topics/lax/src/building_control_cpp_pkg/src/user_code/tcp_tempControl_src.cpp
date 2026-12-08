#include "building_control_cpp_pkg/user_headers/tcp_tempControl_src.hpp"
#include "building_control_cpp_pkg/base_headers/enum_converter.hpp"

// This file will not be overwritten if HAMR codegen is rerun

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void tcp_tempControl::initialize()
{
    LOG_INFO("Initialize Entry Point invoked");

    // Initialize the node
    // Optional: override the default-constructed values of the node's incoming data ports.
    // The generated constructor already gives every incoming data port a default value.
    building_control_cpp_pkg_interfaces::msg::Temperatureimpl currentTemp = example_Temperatureimpl();
    init_currentTemp(currentTemp);

}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void tcp_tempControl::handle_fanAck(const building_control_cpp_pkg_interfaces::msg::FanAck::SharedPtr msg)
{
    // Handle fanAck msg
    LOG_INFO("Received fanAck: %s", MESSAGE_TO_STRING(msg));

    // example receiving messages on data ports
    building_control_cpp_pkg_interfaces::msg::Temperatureimpl::SharedPtr currentTemp = get_currentTemp();
    LOG_INFO("Received currentTemp: %s", MESSAGE_TO_STRING(currentTemp));
}

void tcp_tempControl::handle_setPoint(const building_control_cpp_pkg_interfaces::msg::SetPointimpl::SharedPtr msg)
{
    // Handle setPoint msg
    LOG_INFO("Received setPoint: %s", MESSAGE_TO_STRING(msg));
}

void tcp_tempControl::handle_tempChanged()
{
    // Handle tempChanged event
    LOG_INFO("Received tempChanged");
}

