#include "gumbox_types_cpp_pkg/user_headers/proc_producer_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): the producer meets its contracts (initially Idle; u8 at most 200), unless
// fixture::fault selects ProducerInitRun or ProducerU8 (fixture_control.hpp).

using Mode = gumbox_types_cpp_pkg_interfaces::msg::Mode;

static gumbox_types_cpp_pkg_interfaces::msg::Widths widths(uint8_t mode, uint8_t u8) {
    gumbox_types_cpp_pkg_interfaces::msg::Widths w = example_Widths();
    w.mode.mode = mode;
    w.u8.data = u8;
    return w;
}

static gumbox_types_cpp_pkg_interfaces::msg::Samplei sample(uint16_t id, int32_t level) {
    gumbox_types_cpp_pkg_interfaces::msg::Samplei s;
    s.id.data = id;
    s.level.data = level;
    return s;
}

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_producer::initialize()
{
    put_widths(widths(fixture::has(fixture::Fault::ProducerInitRun) ? Mode::MODE_RUN : Mode::MODE_IDLE, 0));
    put_one(sample(0, 0));
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_producer::timeTriggered()
{
    put_widths(widths(Mode::MODE_RUN, fixture::has(fixture::Fault::ProducerU8) ? 201 : 200));
    gumbox_types_cpp_pkg_interfaces::msg::Samples samples;
    samples.arr = {sample(1, -1000), sample(2, 0), sample(3, 1000)};  // the invariant's boundaries
    put_samples(samples);
    gumbox_types_cpp_pkg_interfaces::msg::String text;
    text.data = "h\xc3\xa9llo";  // multibyte UTF-8
    put_text(text);
    gumbox_types_cpp_pkg_interfaces::msg::Character ch;
    ch.data = 'z';
    put_ch(ch);
    put_tick();
    put_one(sample(4, 1000));
    turtlesim::msg::Pose pose;
    pose.x = 1.5f;
    pose.y = -2.5f;
    put_pose(pose);
}
