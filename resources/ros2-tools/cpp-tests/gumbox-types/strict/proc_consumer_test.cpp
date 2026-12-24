// Milestone 3 fixture (3a'): the type model's C++ fixture checked through the test API -- the correct behavior and
// each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f) check the
// contracts themselves. One binary: proc_consumer_TEST_LIBRARIES links the other nodes' libraries.
#include <gtest/gtest.h>

#include "gumbox_types_cpp_pkg/test/proc_consumer_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_producer_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_mirrorReader_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_invariantOnly_test_api.hpp"
#include "fixture_control.hpp"

// 3d: the generated ROS adapters of the C GUMBOX (header-only: no link to the gumbox library)
#include "gumbox_types_cpp_pkg/gumbox/hamr_gumbox_ros_adapters.hpp"

#include <cmath>
#include <cstring>
#include <limits>

namespace msg = gumbox_types_cpp_pkg_interfaces::msg;
using fixture::Fault;

static msg::Samples samples(int32_t a, int32_t b, int32_t c) {
    msg::Samples s;
    s.arr[0].level.data = a;
    s.arr[1].level.data = b;
    s.arr[2].level.data = c;
    return s;
}

static msg::String text(const std::string &t) {
    msg::String s;
    s.data = t;
    return s;
}

static msg::Character ch(unsigned char c) {
    msg::Character m;
    m.data = c;
    return m;
}

class TypesFixture : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::fault = Fault::None;
    }
    void TearDown() override {
        fixture::fault = Fault::None;
    }
    uint32_t published(proc_consumer_test_access &t) {
        return t.captured_seenOut().empty() ? 0xFFFFFFFFu : t.captured_seenOut().back().data;
    }
    hamr::TestContext ctx;
};

//=================================================
//  c o n s u m e r, correct
//=================================================
TEST_F(TypesFixture, InitializeSeesNothing) {
    proc_consumer_test_access t(ctx.get());
    EXPECT_EQ(t.get_seen().data, 0u);
    EXPECT_EQ(t.get_history().count.data, 0u);
    EXPECT_EQ(published(t), 0u);
}

TEST_F(TypesFixture, SamplesAreCountedAndKept) {
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_samples(samples(-1000, 0, 1000)).ok());
    EXPECT_EQ(t.get_seen().data, 1u);
    EXPECT_EQ(t.get_history().count.data, 1u);
    EXPECT_EQ(t.get_history().last.arr[2].level.data, 1000);
    EXPECT_TRUE(t.captured_echo().empty());
    EXPECT_EQ(published(t), 1u);
}

TEST_F(TypesFixture, TextAndCharactersAreKept) {
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_text(text("h\xc3\xa9llo")).ok());
    EXPECT_EQ(t.get_history().last_text.data, "h\xc3\xa9llo");
    for (unsigned char c : {static_cast<unsigned char>(0), static_cast<unsigned char>('z'), static_cast<unsigned char>(255)}) {
        ASSERT_TRUE(t.call_ch(ch(c)).ok());
        EXPECT_EQ(static_cast<unsigned char>(t.get_history().last_char.data), c);
    }
    EXPECT_EQ(t.get_seen().data, 0u);
    EXPECT_EQ(published(t), 0u);
}

TEST_F(TypesFixture, ATickEchoesTheWidths) {
    proc_consumer_test_access t(ctx.get());
    msg::Widths w;
    w.u64.data = UINT64_MAX;
    w.i64.data = INT64_MIN;
    t.put_widths(w);
    ASSERT_TRUE(t.call_tick().ok());
    ASSERT_EQ(t.captured_echo().size(), 1u);
    EXPECT_EQ(t.captured_echo()[0].u64.data, UINT64_MAX);
    EXPECT_EQ(t.captured_echo()[0].i64.data, INT64_MIN);
}

//=================================================
//  c o n s u m e r, each fault
//=================================================
TEST_F(TypesFixture, FaultMissedCount) {
    fixture::fault = Fault::MissedCount;
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_samples(samples(1, 2, 3)).ok());
    EXPECT_EQ(t.get_seen().data, 0u);
}

TEST_F(TypesFixture, FaultTextDropped) {
    fixture::fault = Fault::TextDropped;
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_text(text("kept?")).ok());
    EXPECT_EQ(t.get_history().last_text.data, "");
}

TEST_F(TypesFixture, FaultEchoMissing) {
    fixture::fault = Fault::EchoMissing;
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_tick().ok());
    EXPECT_TRUE(t.captured_echo().empty());
}

TEST_F(TypesFixture, FaultNoSendBroken) {
    fixture::fault = Fault::NoSendBroken;
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_samples(samples(1, 2, 3)).ok());
    EXPECT_EQ(t.captured_echo().size(), 1u);
}

TEST_F(TypesFixture, FaultWrongPublish) {
    fixture::fault = Fault::WrongPublish;
    proc_consumer_test_access t(ctx.get());
    ASSERT_TRUE(t.call_ch(ch('a')).ok());
    EXPECT_EQ(published(t), 1u);  // seenOut != seen (0)
}

//=================================================
//  p r o d u c e r, m i r r o r R e a d e r, i n v a r i a n t O n l y
//=================================================
TEST_F(TypesFixture, TheProducer) {
    proc_producer_test_access p(ctx.get());
    ASSERT_EQ(p.captured_widths().size(), 1u);
    EXPECT_EQ(p.captured_widths()[0].mode.mode, msg::Mode::MODE_IDLE);
    ASSERT_TRUE(p.call_timeTriggered().ok());
    ASSERT_EQ(p.captured_widths().size(), 1u);
    EXPECT_EQ(p.captured_widths()[0].u8.data, 200u);
    ASSERT_EQ(p.captured_samples().size(), 1u);
    EXPECT_EQ(p.captured_samples()[0].arr[0].level.data, -1000);
    ASSERT_EQ(p.captured_text().size(), 1u);
    EXPECT_EQ(p.captured_text()[0].data, "h\xc3\xa9llo");
    EXPECT_EQ(p.captured_tick().size(), 1u);
    ASSERT_EQ(p.captured_pose().size(), 1u);
    EXPECT_EQ(p.captured_pose()[0].x, 1.5f);
}

TEST_F(TypesFixture, FaultProducerInitRunAndU8) {
    fixture::fault = Fault::ProducerInitRun;
    {
        proc_producer_test_access p(ctx.get());
        ASSERT_EQ(p.captured_widths().size(), 1u);
        EXPECT_EQ(p.captured_widths()[0].mode.mode, msg::Mode::MODE_RUN);
    }
    fixture::fault = Fault::ProducerU8;
    proc_producer_test_access p(ctx.get());
    ASSERT_TRUE(p.call_timeTriggered().ok());
    ASSERT_EQ(p.captured_widths().size(), 1u);
    EXPECT_EQ(p.captured_widths()[0].u8.data, 201u);
}

TEST_F(TypesFixture, TheMirrorReaderAndItsFault) {
    turtlesim::msg::Pose pose;
    pose.x = 3.0f;
    pose.y = 4.0f;
    {
        proc_mirrorReader_test_access m(ctx.get());
        EXPECT_EQ(m.get_lastX().data, 0.0f);
        ASSERT_TRUE(m.call_pose(pose).ok());
        EXPECT_EQ(m.get_lastX().data, 3.0f);
    }
    fixture::fault = Fault::MirrorY;
    proc_mirrorReader_test_access m(ctx.get());
    ASSERT_TRUE(m.call_pose(pose).ok());
    EXPECT_EQ(m.get_lastX().data, 4.0f);
}

TEST_F(TypesFixture, TheInvariantOnlyThread) {
    proc_invariantOnly_test_access i(ctx.get());
    msg::Samplei s;
    s.level.data = -1000;
    i.put_one(s);
    ASSERT_TRUE(i.call_timeTriggered().ok());
    ASSERT_EQ(i.captured_level().size(), 1u);
    EXPECT_EQ(i.captured_level()[0].data, -1000);
}

// ---------------------------------------------------------------------------------------------------------------------
// 3d: the ROS adapters (hamr_gumbox_ros_adapters.hpp) against independently written expected values, field by field and
// in both directions (a round trip alone would pass mutually inverse swaps), and every rejection the model's types
// allow, with its reason and value path.

namespace ra = hamr::gumbox::ros;

static uint32_t f32bits(float f) { uint32_t b; std::memcpy(&b, &f, 4); return b; }
static uint64_t f64bits(double d) { uint64_t b; std::memcpy(&b, &d, 8); return b; }
static float f32of(uint32_t b) { float f; std::memcpy(&f, &b, 4); return f; }
static double f64of(uint64_t b) { double d; std::memcpy(&d, &b, 8); return d; }

static hamr_String portable(const std::string &t) {
    hamr_String s;
    std::memset(&s, 0, sizeof s);
    s.len = static_cast<uint32_t>(t.size());
    std::memcpy(s.bytes, t.data(), t.size());
    return s;
}

TEST(Adapters, WidthsFromRos) {
    msg::Widths m;
    m.i8.data = -128; m.i16.data = -32768; m.i32.data = std::numeric_limits<int32_t>::min();
    m.i64.data = std::numeric_limits<int64_t>::min();
    m.u8.data = 255; m.u16.data = 65535; m.u32.data = 4294967295u; m.u64.data = 18446744073709551615ull;
    m.f32.data = f32of(0x80000000u);                 // -0.0f
    m.f64.data = f64of(0x7FF8000000000123ull);       // a quiet NaN with a payload
    m.b.data = true; m.mode.mode = 2;                // Stop
    hamr_GumboxTypes_Widths w;
    std::memset(&w, 0x5A, sizeof w);
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &w, &e)) << e.path << ": " << e.reason;
    EXPECT_EQ(w.i8, -128); EXPECT_EQ(w.i16, -32768); EXPECT_EQ(w.i32, std::numeric_limits<int32_t>::min());
    EXPECT_EQ(w.i64, std::numeric_limits<int64_t>::min());
    EXPECT_EQ(w.u8, 255u); EXPECT_EQ(w.u16, 65535u); EXPECT_EQ(w.u32, 4294967295u); EXPECT_EQ(w.u64, 18446744073709551615ull);
    EXPECT_EQ(f32bits(w.f32), 0x80000000u);
    EXPECT_EQ(f64bits(w.f64), 0x7FF8000000000123ull);
    EXPECT_TRUE(w.b);
    EXPECT_EQ(w.mode, static_cast<hamr_GumboxTypes_Mode>(hamr_GumboxTypes_Mode_Stop));
}

TEST(Adapters, WidthsToRos) {
    hamr_GumboxTypes_Widths w;
    w.i8 = 127; w.i16 = 32767; w.i32 = 2147483647; w.i64 = std::numeric_limits<int64_t>::max();
    w.u8 = 1; w.u16 = 2; w.u32 = 3; w.u64 = 4;
    w.f32 = f32of(0x00000001u);                      // the smallest subnormal
    w.f64 = f64of(0xFFF0000000000000ull);            // -infinity
    w.b = false; w.mode = hamr_GumboxTypes_Mode_Run;
    msg::Widths m;
    m.b.data = true;
    ra::AdapterError e;
    ASSERT_TRUE(ra::to_ros(w, &m, &e)) << e.path << ": " << e.reason;
    EXPECT_EQ(m.i8.data, 127); EXPECT_EQ(m.i16.data, 32767); EXPECT_EQ(m.i32.data, 2147483647);
    EXPECT_EQ(m.i64.data, std::numeric_limits<int64_t>::max());
    EXPECT_EQ(m.u8.data, 1u); EXPECT_EQ(m.u16.data, 2u); EXPECT_EQ(m.u32.data, 3u); EXPECT_EQ(m.u64.data, 4u);
    EXPECT_EQ(f32bits(m.f32.data), 0x00000001u);
    EXPECT_EQ(f64bits(m.f64.data), 0xFFF0000000000000ull);
    EXPECT_FALSE(m.b.data);
    EXPECT_EQ(m.mode.mode, msg::Mode::MODE_RUN);
}

TEST(Adapters, EnumOutsideItsLiteralsIsRejectedBothWays) {
    msg::Widths m;
    m.mode.mode = 3;
    hamr_GumboxTypes_Widths w;
    ra::AdapterError e;
    EXPECT_FALSE(ra::from_ros(m, &w, &e));
    EXPECT_EQ(e.path, ".mode");
    EXPECT_EQ(e.reason, "the value 3 is outside the 3 literals of GumboxTypes::Mode");

    std::memset(&w, 0, sizeof w);
    w.mode = 7;
    ra::AdapterError e2;
    EXPECT_FALSE(ra::to_ros(w, &m, &e2));
    EXPECT_EQ(e2.path, ".mode");
    EXPECT_EQ(e2.reason, "the value 7 is outside the 3 literals of GumboxTypes::Mode");

    msg::Mode bare;                                  // the enum's own message: the path is empty
    bare.mode = 255;
    hamr_GumboxTypes_Mode v = 0;
    ra::AdapterError e3;
    EXPECT_FALSE(ra::from_ros(bare, &v, &e3));
    EXPECT_EQ(e3.path, "");
}

TEST(Adapters, SamplesBothWays) {
    msg::Samples m;
    for (int i = 0; i < 3; i++) { m.arr[i].id.data = static_cast<uint16_t>(100 + i); m.arr[i].level.data = -(i + 1) * 1000; }
    hamr_GumboxTypes_Samples p;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &p, &e));
    EXPECT_EQ(p.elems[0].id, 100u); EXPECT_EQ(p.elems[0].level, -1000);
    EXPECT_EQ(p.elems[1].id, 101u); EXPECT_EQ(p.elems[1].level, -2000);
    EXPECT_EQ(p.elems[2].id, 102u); EXPECT_EQ(p.elems[2].level, -3000);

    hamr_GumboxTypes_Samples q = {{{7, 70}, {8, 80}, {9, 90}}};
    msg::Samples n;
    ASSERT_TRUE(ra::to_ros(q, &n, &e));
    EXPECT_EQ(n.arr[0].id.data, 7u); EXPECT_EQ(n.arr[0].level.data, 70);
    EXPECT_EQ(n.arr[1].id.data, 8u); EXPECT_EQ(n.arr[1].level.data, 80);
    EXPECT_EQ(n.arr[2].id.data, 9u); EXPECT_EQ(n.arr[2].level.data, 90);
}

TEST(Adapters, HistoryBothWays) {
    msg::History m;
    m.last = samples(1, 2, 3);
    m.count.data = 42;
    m.last_char.data = 0xE9;                         // a byte above 127: the code point U+00E9
    m.last_text.data = "h\xC3\xA9llo";               // "héllo", 6 bytes of UTF-8
    hamr_GumboxTypes_History h;
    std::memset(&h, 0x5A, sizeof h);
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &h, &e)) << e.path << ": " << e.reason;
    EXPECT_EQ(h.last.elems[0].level, 1); EXPECT_EQ(h.last.elems[1].level, 2); EXPECT_EQ(h.last.elems[2].level, 3);
    EXPECT_EQ(h.count, 42u);
    EXPECT_EQ(h.lastChar, 0xE9u);
    ASSERT_EQ(h.lastText.len, 6u);
    EXPECT_EQ(std::memcmp(h.lastText.bytes, "h\xC3\xA9llo", 6), 0);
    EXPECT_EQ(h.lastText.bytes[6], 0u);              // the unused bytes are zeroed

    hamr_GumboxTypes_History g;
    std::memset(&g, 0, sizeof g);
    g.count = 9; g.lastChar = 0xFF; g.lastText = portable("\xE2\x82\xAC");   // "€"
    g.last.elems[1].id = 5;
    msg::History n;
    ASSERT_TRUE(ra::to_ros(g, &n, &e)) << e.path << ": " << e.reason;
    EXPECT_EQ(n.count.data, 9u);
    EXPECT_EQ(n.last_char.data, 0xFFu);
    EXPECT_EQ(n.last_text.data, "\xE2\x82\xAC");
    EXPECT_EQ(n.last.arr[1].id.data, 5u);
}

TEST(Adapters, CharacterAbove255CannotBeSent) {
    hamr_GumboxTypes_History g;
    std::memset(&g, 0, sizeof g);
    g.lastChar = 0x100;
    msg::History n;
    ra::AdapterError e;
    EXPECT_FALSE(ra::to_ros(g, &n, &e));
    EXPECT_EQ(e.path, ".lastChar");
    EXPECT_EQ(e.reason, "the Character 256 is not a ROS char (a byte: the code points 0-255)");

    msg::Character c;                                // the wrapper message itself: 255 fits, U+10FFFF does not
    ra::AdapterError e2;
    EXPECT_TRUE(ra::to_ros(uint32_t(0xFF), &c, &e2));
    EXPECT_EQ(c.data, 0xFFu);
    EXPECT_FALSE(ra::to_ros(uint32_t(0x10FFFF), &c, &e2));
    EXPECT_EQ(e2.path, "");
    uint32_t cp = 0;
    EXPECT_TRUE(ra::from_ros(ch(0x80), &cp, &e2));
    EXPECT_EQ(cp, 0x80u);
}

TEST(Adapters, StringCapacityInBytes) {
    ASSERT_EQ(HAMR_STRING_CAPACITY, 256);
    hamr_String s;
    ra::AdapterError e;
    EXPECT_TRUE(ra::from_ros(text(std::string(256, 'a')), &s, &e));
    EXPECT_EQ(s.len, 256u);
    EXPECT_TRUE(ra::from_ros(text(std::string(254, 'a') + "\xC3\xA9"), &s, &e));   // 256 bytes, 255 characters
    EXPECT_FALSE(ra::from_ros(text(std::string(257, 'a')), &s, &e));
    EXPECT_EQ(e.reason, "a string of 257 bytes is longer than the String capacity of 256 bytes");
    ra::AdapterError e2;
    EXPECT_FALSE(ra::from_ros(text(std::string(255, 'a') + "\xC3\xA9"), &s, &e2));   // 257 bytes, 256 characters
    EXPECT_EQ(e2.reason, "a string of 257 bytes is longer than the String capacity of 256 bytes");

    msg::History m;
    m.last_text.data = std::string(300, 'x');
    hamr_GumboxTypes_History h;
    ra::AdapterError e3;
    EXPECT_FALSE(ra::from_ros(m, &h, &e3));
    EXPECT_EQ(e3.path, ".lastText");

    hamr_String big;
    std::memset(&big, 'a', sizeof big);
    big.len = 257;                                   // a corrupt portable value
    msg::String out;
    ra::AdapterError e4;
    EXPECT_FALSE(ra::to_ros(big, &out, &e4));
    EXPECT_EQ(e4.reason, "the String's length 257 exceeds its capacity of 256 bytes");
}

TEST(Adapters, InvalidUtf8IsRejectedBothWays) {
    const char *bad[] = {"\xC3", "\xC0\xAF", "\xED\xA0\x80", "\xF4\x90\x80\x80", "a\xFF"};
    for (const char *b : bad) {
        hamr_String s;
        ra::AdapterError e;
        EXPECT_FALSE(ra::from_ros(text(b), &s, &e)) << b;
        EXPECT_EQ(e.reason, "the string is not valid UTF-8");
        msg::String out;
        ra::AdapterError e2;
        EXPECT_FALSE(ra::to_ros(portable(b), &out, &e2));
        EXPECT_EQ(e2.reason, "the String is not valid UTF-8");
    }
    hamr_GumboxTypes_History g;
    std::memset(&g, 0, sizeof g);
    g.lastText = portable("\xC3");
    msg::History n;
    ra::AdapterError e;
    EXPECT_FALSE(ra::to_ros(g, &n, &e));
    EXPECT_EQ(e.path, ".lastText");
    hamr_String nul;                                 // an embedded NUL is a valid character
    EXPECT_TRUE(ra::from_ros(text(std::string("a\0b", 3)), &nul, &e));
    EXPECT_EQ(nul.len, 3u);
}

TEST(Adapters, PlatformProvidedMirror) {
    turtlesim::msg::Pose m;
    m.x = 1.5f; m.y = -2.5f; m.theta = 3.25f; m.linear_velocity = 4.0f; m.angular_velocity = -0.125f;
    hamr_turtlesim_Pose p;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &p, &e));
    EXPECT_EQ(p.x, 1.5f); EXPECT_EQ(p.y, -2.5f); EXPECT_EQ(p.theta, 3.25f);
    EXPECT_EQ(p.linear_velocity, 4.0f); EXPECT_EQ(p.angular_velocity, -0.125f);

    hamr_turtlesim_Pose q = {10.0f, 20.0f, 30.0f, 40.0f, 50.0f};
    turtlesim::msg::Pose n;
    ASSERT_TRUE(ra::to_ros(q, &n, &e));
    EXPECT_EQ(n.x, 10.0f); EXPECT_EQ(n.y, 20.0f); EXPECT_EQ(n.theta, 30.0f);
    EXPECT_EQ(n.linear_velocity, 40.0f); EXPECT_EQ(n.angular_velocity, 50.0f);
}

TEST(Adapters, ScalarWrappers) {
    ra::AdapterError e;
    msg::Integer8 i8; int8_t v8 = 0;
    i8.data = -7;
    EXPECT_TRUE(ra::from_ros(i8, &v8, &e)); EXPECT_EQ(v8, -7);
    EXPECT_TRUE(ra::to_ros(int8_t(-100), &i8, &e)); EXPECT_EQ(i8.data, -100);
    msg::Unsigned64 u64; uint64_t w64 = 0;
    u64.data = 0x8000000000000001ull;
    EXPECT_TRUE(ra::from_ros(u64, &w64, &e)); EXPECT_EQ(w64, 0x8000000000000001ull);
    msg::Boolean b; bool bv = false;
    b.data = true;
    EXPECT_TRUE(ra::from_ros(b, &bv, &e)); EXPECT_TRUE(bv);
    msg::Float32 f; float fv = 0;
    f.data = f32of(0x7FC00001u);                     // a quiet NaN with a payload: the bits are kept
    EXPECT_TRUE(ra::from_ros(f, &fv, &e)); EXPECT_EQ(f32bits(fv), 0x7FC00001u);
}
