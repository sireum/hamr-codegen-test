#include "gumbox_types_cpp_pkg/user_headers/proc_consumer_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

#include <stdexcept>

// Milestone 3 fixture (3a'): the consumer meets its contracts (the Slang fixture of the JVM oracle, 3a), unless
// fixture::fault selects one of its deliberate faults (fixture_control.hpp).

using Unsigned32 = gumbox_types_cpp_pkg_interfaces::msg::Unsigned32;

static Unsigned32 u32(uint32_t v) {
    Unsigned32 m;
    m.data = v;
    return m;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_consumer::initialize()
{
    if (fixture::has(fixture::Fault::InitThrows)) {
        throw std::runtime_error("the fixture's initialize fails");
    }
    if (fixture::has(fixture::Fault::InitReadsWidths)) {
        (void) get_widths();
    }
    seen = u32(0);
    history = gumbox_types_cpp_pkg_interfaces::msg::History();
    history.last_char.data = ' ';
    if (!fixture::has(fixture::Fault::InitNoSeenOut)) {
        put_seenOut(seen);
    }
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_consumer::handle_samples(const gumbox_types_cpp_pkg_interfaces::msg::Samples msg)
{
    if (!fixture::has(fixture::Fault::MissedCount)) {
        seen.data = seen.data + 1;
    }
    history.last = msg;
    history.count = seen;
    if (fixture::has(fixture::Fault::NoSendBroken)) {
        put_echo(get_widths());
    }
    put_seenOut(seen);
}

void proc_consumer::handle_text(const gumbox_types_cpp_pkg_interfaces::msg::String msg)
{
    if (!fixture::has(fixture::Fault::TextDropped)) {
        history.last_text = msg;
    }
    if (!fixture::has(fixture::Fault::TextSilent)) {
        put_seenOut(seen);
    }
}

void proc_consumer::handle_ch(const gumbox_types_cpp_pkg_interfaces::msg::Character msg)
{
    history.last_char = msg;
    if (fixture::has(fixture::Fault::TwoFaultsCh)) {
        if (msg.data > 'm') {
            history.last_char.data = static_cast<unsigned char>(msg.data - 1);
        }
        if (msg.data == ' ' && seen.data == 0) {
            seen.data = 1;
        }
    }
    put_seenOut(fixture::has(fixture::Fault::WrongPublish) ? u32(seen.data + 1) : seen);
}

void proc_consumer::handle_tick()
{
    if (!fixture::has(fixture::Fault::EchoMissing)) {
        put_echo(get_widths());
    }
    put_seenOut(seen);
    if (fixture::has(fixture::Fault::TickThrows)) {
        throw std::runtime_error("the fixture's handle_tick fails");
    }
}
