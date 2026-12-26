#include "temp_control_cpp_pkg/user_headers/tcp_tempControl_src.hpp"
#include "temp_control_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

#include <csignal>
#include <cstdlib>

// Milestone 3 fixture (3a'): tempControl meets its contracts (the Slang fixture of the JVM oracle, 3a), unless
// fixture::fault selects one of its deliberate faults (fixture_control.hpp).

using FanCmd = temp_control_cpp_pkg_interfaces::msg::FanCmd;
using Temperature = temp_control_cpp_pkg_interfaces::msg::Temperature;
using SetPoint = temp_control_cpp_pkg_interfaces::msg::SetPoint;

static Temperature degreesF(float d) {
    Temperature t;
    t.degrees.data = d;
    t.unit.temp_unit = temp_control_cpp_pkg_interfaces::msg::TempUnit::TEMP_UNIT_FAHRENHEIT;
    return t;
}

// The control law: Off below the set point, On above it, unchanged within it; whether the state changed
static bool controlLaw(const Temperature &latest, const SetPoint &sp, FanCmd &state) {
    const uint8_t previous = state.fan_cmd;
    const bool below = fixture::has(fixture::Fault::Boundary) ? latest.degrees.data <= sp.low.degrees.data
                                                              : latest.degrees.data < sp.low.degrees.data;
    if (below) {
        state.fan_cmd = FanCmd::FAN_CMD_OFF;
    } else if (latest.degrees.data > sp.high.degrees.data) {
        state.fan_cmd = FanCmd::FAN_CMD_ON;
    }
    return state.fan_cmd != previous;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
// 3g: CrashAtExit aborts the process in its exit, after its tests finished
namespace {
struct AbortAtExit {
    ~AbortAtExit() {
        if (fixture::fault == fixture::Fault::CrashAtExit) {
            std::abort();
        }
    }
} abortAtExit;
}  // namespace

void tcp_tempControl::initialize()
{
    if (fixture::fault == fixture::Fault::CrashInInitialize) {
        std::abort();
    }
    if (fixture::fault == fixture::Fault::CrashInTeardown) {
        get_node_base_interface()->get_context()->add_on_shutdown_callback([] { std::abort(); });
    }
    currentSetPoint.low = degreesF(70.0f);
    currentSetPoint.high = degreesF(80.0f);
    currentFanState.fan_cmd = FanCmd::FAN_CMD_OFF;
    latestTemp = degreesF(72.0f);
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void tcp_tempControl::handle_tempChanged()
{
    latestTemp = get_currentTemp();
    const float t = latestTemp.degrees.data;
    if (t > 100.0f && fixture::fault == fixture::Fault::CrashInHandler) {
        std::raise(SIGSEGV);
    }
    if (t > 100.0f && fixture::fault == fixture::Fault::ExitInHandler) {
        // (std::_Exit: std::exit from a callback can abort in the middleware's destructors -- Humble's does --, a
        // crash the supervisor reports too, but not the clean exit this fault shows)
        std::_Exit(0);
    }
    if (t > 110.0f && fixture::fault == fixture::Fault::CrashWhileShrinking) {
        if (fixture::failedOnce) {
            std::raise(SIGSEGV);
        }
        fixture::failedOnce = true;
        currentFanState.fan_cmd = FanCmd::FAN_CMD_OFF;  // above every high: the law says On
        return;
    }
    const FanCmd previous = currentFanState;
    if (controlLaw(latestTemp, currentSetPoint, currentFanState)) {
        const bool wrong = fixture::has(fixture::Fault::WrongOutput) ||
                           (fixture::fault == fixture::Fault::ResetDependent && fixture::armed);
        put_fanCmd(wrong ? previous : currentFanState);
    }
}

void tcp_tempControl::handle_fanAck(const temp_control_cpp_pkg_interfaces::msg::FanAck msg)
{
    (void) msg;  // an acknowledgement changes nothing
    if (fixture::has(fixture::Fault::NoSendBroken)) {
        put_fanCmd(currentFanState);
    }
}

void tcp_tempControl::handle_setPoint(const temp_control_cpp_pkg_interfaces::msg::SetPoint msg)
{
    if (!fixture::has(fixture::Fault::MissedStateUpdate)) {
        currentSetPoint = msg;
    }
    if (!fixture::has(fixture::Fault::GeneralBroken)) {
        const FanCmd previous = currentFanState;
        if (controlLaw(latestTemp, currentSetPoint, currentFanState)) {
            const bool wrong = fixture::has(fixture::Fault::WrongOutput) ||
                               (fixture::fault == fixture::Fault::ResetDependent && fixture::armed);
            put_fanCmd(wrong ? previous : currentFanState);
        }
    }
}
