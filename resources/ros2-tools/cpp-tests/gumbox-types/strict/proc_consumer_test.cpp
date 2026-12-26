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
// 3e: the generated harness of the consumer (links gumbox_types_cpp_pkg_gumbox: suite.properties)
#include "gumbox_types_cpp_pkg/test/proc_consumer_gumbox_harness.hpp"
// 3f: the properties and generators (links rapidcheck: suite.properties)
#include "gumbox_types_cpp_pkg/test/proc_consumer_gumbox_properties.hpp"

#include <cstdlib>
#include <iostream>
#include <set>

#include <unistd.h>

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

// ---------------------------------------------------------------------------------------------------------------------
// 3e: the harness (proc_consumer_gumbox_harness.hpp) on hand-picked vectors: each result kind with its phase and clause,
// the component failures (construction, exception, recorded), the data output's last value, P against PS, the JSON
// form, invalid vectors and adapter errors.

namespace cg = proc_consumer_gumbox;
using hamr::gumbox::harness::Kind;
using hamr::gumbox::harness::Phase;

// a vector every handler accepts: nothing seen yet, u8 within the integration constraint
static cg::PreState pre0() {
    cg::PreState p{};
    p.In_history.lastChar = ' ';
    p.api_widths.i32 = 7;
    p.api_widths.u8 = 200;
    return p;
}

static cg::PreState withSamples(cg::PreState p, int32_t a) {
    p.api_samples_present = true;
    p.api_samples.elems[0].level = a;
    p.api_samples.elems[2].id = 9;
    return p;
}

class HarnessFixture : public ::testing::Test {
protected:
    void SetUp() override { fixture::fault = Fault::None; }
    void TearDown() override { fixture::fault = Fault::None; }
    cg::Harness h;
};

TEST_F(HarnessFixture, InitializeHolds) {
    const cg::Trial t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.outcome.form, "initialize");
    ASSERT_TRUE(t.hasPost);
    EXPECT_EQ(t.post.post_seen, 0u);
    EXPECT_EQ(t.post.api_seenOut, 0u);
    EXPECT_EQ(t.post.post_history.lastChar, static_cast<uint32_t>(' '));
    EXPECT_FALSE(t.post.api_echo_present);
}

TEST_F(HarnessFixture, EveryTriggerHoldsOnACorrectComponent) {
    cg::PreState s = withSamples(pre0(), -5);
    s.In_seen = 41;
    cg::Trial t = h.testComputePS(cg::Trigger::samples, s);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_seen, 42u);
    EXPECT_EQ(t.post.post_history.count, 42u);
    EXPECT_EQ(t.post.post_history.last.elems[0].level, -5);
    EXPECT_EQ(t.post.api_seenOut, 42u);

    cg::PreState x = pre0();
    x.api_text_present = true;
    x.api_text = portable("caf\xC3\xA9");
    t = h.testComputePS(cg::Trigger::text, x);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_history.lastText.len, 5u);

    cg::PreState c = pre0();
    c.api_ch_present = true;
    c.api_ch = 0xE9;
    t = h.testComputePS(cg::Trigger::ch, c);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_history.lastChar, 0xE9u);

    cg::PreState k = pre0();
    k.api_tick_present = true;
    t = h.testComputePS(cg::Trigger::tick, k);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    ASSERT_TRUE(t.post.api_echo_present);
    EXPECT_EQ(t.post.api_echo.i32, 7);
    EXPECT_EQ(t.post.api_echo.u8, 200u);
}

TEST_F(HarnessFixture, EachFaultFailsItsClause) {
    struct Case { Fault f; cg::Trigger trigger; const char *kind; const char *id; };
    const Case cases[] = {
        {Fault::MissedCount, cg::Trigger::samples, "handler guarantee", "counts"},
        {Fault::NoSendBroken, cg::Trigger::samples, "handler guarantee", "noEcho"},
        {Fault::TextDropped, cg::Trigger::text, "handler guarantee", "keepsText"},
        {Fault::EchoMissing, cg::Trigger::tick, "handler guarantee", "echoes"},
        {Fault::WrongPublish, cg::Trigger::ch, "compute guarantee", "publishesSeen"},  // a general guarantee, one handler
    };
    for (const Case &k : cases) {
        fixture::fault = k.f;
        cg::PreState p = pre0();
        if (k.trigger == cg::Trigger::samples) { p = withSamples(p, 3); }
        if (k.trigger == cg::Trigger::text) { p.api_text_present = true; p.api_text = portable("abc"); }
        if (k.trigger == cg::Trigger::tick) { p.api_tick_present = true; }
        if (k.trigger == cg::Trigger::ch) { p.api_ch_present = true; p.api_ch = 'z'; }
        const cg::Trial t = h.testComputePS(k.trigger, p);
        EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << k.id << ": " << t.outcome.describe();
        EXPECT_EQ(t.outcome.phase, Phase::Post) << k.id;
        EXPECT_EQ(t.outcome.clauseOwner, "TypesSystem_Instance.proc.consumer");
        EXPECT_EQ(t.outcome.clauseKind, k.kind) << k.id;
        EXPECT_EQ(t.outcome.clauseId, k.id);
    }
    fixture::fault = Fault::InitReadsWidths;
    EXPECT_EQ(h.testInitialize().outcome.identity(),
              "Component_Failure|construction||get_widths: port widths holds no value for this dispatch");
}

TEST_F(HarnessFixture, AFailureKeepsItsIdentityAcrossValues) {
    fixture::fault = Fault::MissedCount;
    cg::PreState a = withSamples(pre0(), 1);
    cg::PreState b = withSamples(pre0(), -999);     // within levelRange (a datatype invariant: CEP-Pre)
    b.In_seen = 123;
    b.api_widths.i64 = -1;
    const std::string ia = h.testComputePS(cg::Trigger::samples, a).outcome.identity();
    EXPECT_EQ(ia, h.testComputePS(cg::Trigger::samples, b).outcome.identity());
    EXPECT_EQ(ia, "Post_Condition_Fail|post|samples|TypesSystem_Instance.proc.consumer|handler guarantee|counts");
}

TEST_F(HarnessFixture, UnsatisfiedAssumesAreDiscarded) {
    cg::PreState p = withSamples(pre0(), 0);
    p.In_seen = 1000000;
    cg::Trial t = h.testComputePS(cg::Trigger::samples, p);
    EXPECT_EQ(t.outcome.kind, Kind::Pre_Condition_Unsat);
    EXPECT_EQ(t.outcome.clauseId, "roomToCount");
    EXPECT_TRUE(t.outcome.discarded());
    cg::PreState q = withSamples(pre0(), 0);
    q.api_widths.u8 = 201;
    t = h.testComputePS(cg::Trigger::samples, q);
    EXPECT_EQ(t.outcome.kind, Kind::Pre_Condition_Unsat);
    EXPECT_EQ(t.outcome.clauseKind, "integration assume");
    EXPECT_EQ(t.outcome.clauseId, "smallU8In");
}

TEST_F(HarnessFixture, ComponentFailuresAreNeverPasses) {
    fixture::fault = Fault::TickThrows;            // its guarantees would hold: it echoes and publishes, then throws
    cg::PreState k = pre0();
    k.api_tick_present = true;
    cg::Trial t = h.testComputePS(cg::Trigger::tick, k);
    EXPECT_EQ(t.outcome.kind, Kind::Component_Failure) << t.outcome.describe();
    EXPECT_EQ(t.outcome.phase, Phase::Call);
    EXPECT_EQ(t.outcome.failureKind, "threw");

    fixture::fault = Fault::InitThrows;            // the construction fails: every trial of the node
    t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Component_Failure);
    EXPECT_EQ(t.outcome.phase, Phase::Construction);
    EXPECT_EQ(t.outcome.failureKind, "threw");
    t = h.testComputePS(cg::Trigger::tick, k);
    EXPECT_EQ(t.outcome.identity(), "Component_Failure|construction|tick|threw");

    fixture::fault = Fault::InitReadsWidths;       // a recorded failure during the construction
    t = h.testComputePS(cg::Trigger::tick, k);
    EXPECT_EQ(t.outcome.kind, Kind::Component_Failure);
    EXPECT_EQ(t.outcome.phase, Phase::Construction);
    ASSERT_EQ(t.outcome.failures.size(), 1u);
}

// Milestone review (P2-6): a P-form trial constructs before it checks the precondition, so a construction failure
// happens whatever the candidate state; its record replays through the P path and fails the same way, even when the
// candidate state would not meet the assumes (roomToCount: In(seen) < 1000000), which the PS path checks first
TEST_F(HarnessFixture, APFormConstructionFailureReplaysAsItself) {
    fixture::fault = Fault::InitThrows;
    cg::PreState k = pre0();
    k.api_tick_present = true;
    k.In_seen = 2000000u;
    const cg::Trial t = h.testComputeP(cg::Trigger::tick, k);
    EXPECT_EQ(t.outcome.identity(), "Component_Failure|construction|tick|threw") << t.outcome.describe();
    const cg::Trial back = h.testReplay(cg::Trigger::tick, cg::replayRecord(t.pre, "P", "test"));
    EXPECT_EQ(back.outcome.identity(), t.outcome.identity()) << back.outcome.describe();
    EXPECT_EQ(back.outcome.form, "P");
    // the same vector as PS: discarded by the assume before any construction
    const cg::Trial ps = h.testReplay(cg::Trigger::tick, cg::replayRecord(t.pre, "PS", "test"));
    EXPECT_EQ(ps.outcome.kind, Kind::Pre_Condition_Unsat) << ps.outcome.describe();
}

// Milestone review (P2-10): a failing initialization prints a pasteable replay test, with the configuration's reset,
// asserting the failure's identity
TEST_F(HarnessFixture, AFailingInitializationPrintsItsReplay) {
    fixture::fault = Fault::InitThrows;
    const cg::Trial t = cg::runInitialize();
    ASSERT_FALSE(t.outcome.passed());
    const std::string text = cg::initializeReplayTest(t);
    EXPECT_NE(text.find("TEST(Replay, proc_consumer_initialize_"), std::string::npos) << text;
    EXPECT_NE(text.find("#include \"proc_consumer_gumbox_configs.hpp\""), std::string::npos) << text;
    EXPECT_NE(text.find("o.testReset = proc_consumer_gumbox_configs::test_reset;"), std::string::npos) << text;
    EXPECT_NE(text.find("h.testInitialize();"), std::string::npos) << text;
    EXPECT_NE(text.find("\"" + t.outcome.identity() + "\""), std::string::npos) << text;
    fixture::fault = Fault::None;
    EXPECT_EQ(cg::initializeReplayTest(cg::runInitialize()), "");
}

TEST_F(HarnessFixture, DataOutputsKeepTheirLastValue) {
    fixture::fault = Fault::TextSilent;            // handle_text writes neither seenOut nor echo
    cg::PreState p = pre0();
    p.api_text_present = true;
    p.api_text = portable("quiet");
    cg::Trial t = h.testComputePS(cg::Trigger::text, p);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.api_seenOut, 0u);             // the initialization's release
    EXPECT_FALSE(t.post.api_echo_present);         // an event output is this call's only
    p.In_seen = 5;                                 // the stale seenOut (0) now differs from seen (5)
    t = h.testComputePS(cg::Trigger::text, p);
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail);
    EXPECT_EQ(t.outcome.clauseId, "publishesSeen");

    fixture::fault = Fault::InitNoSeenOut;         // never written: an explicit failure, not a default
    t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Component_Failure);
    EXPECT_EQ(t.outcome.phase, Phase::Initialize);
    EXPECT_EQ(t.outcome.failureKind, "the data output seenOut was never written");
    cg::PreState c = pre0();
    c.api_ch_present = true;
    c.api_ch = 'q';
    t = h.testComputePS(cg::Trigger::ch, c);       // handle_ch writes seenOut: then it has a value
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
}

TEST_F(HarnessFixture, POrPSForm) {
    cg::PreState in = withSamples(pre0(), 8);
    in.In_seen = 777;                              // PS: installed; P: replaced by the initialized state's 0
    const cg::Trial ps = h.testComputePS(cg::Trigger::samples, in);
    ASSERT_EQ(ps.outcome.kind, Kind::Post_Condition_Pass) << ps.outcome.describe();
    EXPECT_EQ(ps.outcome.form, "PS");
    EXPECT_EQ(ps.post.post_seen, 778u);
    const cg::Trial p = h.testComputeP(cg::Trigger::samples, in);
    ASSERT_EQ(p.outcome.kind, Kind::Post_Condition_Pass) << p.outcome.describe();
    EXPECT_EQ(p.outcome.form, "P");
    EXPECT_EQ(p.pre.In_seen, 0u);                   // the executed vector holds the observed pre-state
    EXPECT_EQ(p.pre.In_history.lastChar, static_cast<uint32_t>(' '));
    EXPECT_EQ(p.post.post_seen, 1u);
    // the executed P vector replayed as PS reproduces it
    const cg::Trial again = h.testComputePS(cg::Trigger::samples, p.pre);
    EXPECT_EQ(again.outcome.identity(), p.outcome.identity());
    EXPECT_EQ(again.post.post_seen, 1u);
}

TEST_F(HarnessFixture, JsonForm) {
    fixture::fault = Fault::MissedCount;
    const cg::PreState p = withSamples(pre0(), 4);
    const std::string json = cg::encodePre(p);
    ASSERT_FALSE(json.empty());
    const cg::Trial a = h.testComputePS(cg::Trigger::samples, p);
    const cg::Trial b = h.testComputeJson(cg::Trigger::samples, json);
    EXPECT_EQ(a.outcome.identity(), b.outcome.identity());
    EXPECT_EQ(b.outcome.kind, Kind::Post_Condition_Fail);
    EXPECT_FALSE(cg::encodePost(b.post).empty());
    const cg::Trial bad = h.testComputeJson(cg::Trigger::samples, "{\"type\": 1}");
    EXPECT_EQ(bad.outcome.kind, Kind::Harness_Error);
    EXPECT_NE(bad.outcome.reason.find("does not decode"), std::string::npos) << bad.outcome.reason;
}

TEST_F(HarnessFixture, InvalidVectorsAreHarnessErrors) {
    cg::PreState p = pre0();                       // the trigger's event absent
    cg::Trial t = h.testComputePS(cg::Trigger::tick, p);
    EXPECT_EQ(t.outcome.kind, Kind::Harness_Error);
    EXPECT_EQ(t.outcome.reason, "the vector's trigger is tick, but its event is absent");
    p.api_tick_present = true;                     // two triggers
    p.api_ch_present = true;
    t = h.testComputePS(cg::Trigger::tick, p);
    EXPECT_EQ(t.outcome.kind, Kind::Harness_Error);
    EXPECT_EQ(t.outcome.reason, "the vector's trigger is tick, but the event of ch, another dispatch trigger, is present");
}

TEST_F(HarnessFixture, UnrepresentableValuesAreAdapterErrors) {
    cg::PreState p = pre0();
    p.api_tick_present = true;
    p.In_history.lastChar = 0x263A;                // a Character, but not a ROS char
    cg::Trial t = h.testComputePS(cg::Trigger::tick, p);
    EXPECT_EQ(t.outcome.kind, Kind::Adapter_Error) << t.outcome.describe();
    EXPECT_EQ(t.outcome.phase, Phase::Pre);
    EXPECT_EQ(t.outcome.field, "In_history");
    EXPECT_EQ(t.outcome.path, ".lastChar");
    EXPECT_EQ(t.outcome.identity(), "Adapter_Error|pre|tick|In_history.lastChar");
    cg::PreState c = pre0();
    c.api_ch_present = true;
    c.api_ch = 0x10000;
    t = h.testComputePS(cg::Trigger::ch, c);
    EXPECT_EQ(t.outcome.kind, Kind::Adapter_Error);
    EXPECT_EQ(t.outcome.field, "api_ch");
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f: the properties (proc_consumer_gumbox_properties.hpp) on the fixture: each holds on the correct consumer with its
// configured passing trials, each fault is found with its clause, the gave-up policies and invalid configurations, the
// P form; and the generators: inclusive bounds and singletons, enum coverage, representable values, trigger vectors,
// reproducibility at a seed.

namespace pg = hamr::gumbox::gen;

template <typename T>
static std::vector<T> sampleOf(const rc::Gen<T> &g, int n, std::uint64_t seed = 7) {
    std::vector<T> out;
    hamr::rc_compat::Settings s;
    s.seed = seed;
    s.maxSuccess = n;
    hamr::rc_compat::check("sample", s, [&] { out.push_back(*g); });
    return out;
}

static cg::Configuration defaults(const std::string &name = "default") {
    return cg::Configuration::of<cg::DefaultProfile>(name, "DefaultProfile");
}

// every vector violates roomToCount
struct AllUnsat : cg::DefaultProfile {
    static rc::Gen<uint32_t> In_seen() { return rc::gen::just(1000000u); }
};

// most vectors violate roomToCount (seen < 1000000): 2 of the 9 values pass
struct MostlyUnsat : cg::DefaultProfile {
    static rc::Gen<uint32_t> In_seen() { return pg::inclusive<uint32_t>(999998u, 1000006u); }
};

TEST_F(HarnessFixture, EveryPropertyHoldsOnTheCorrectConsumer) {
    for (cg::Trigger t : cg::triggers()) {
        const cg::PropertyReport r = cg::runProperty(defaults(), t);
        EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::Success) << r.describe();
        EXPECT_EQ(r.rc.numSuccess, 100) << r.describe();
        EXPECT_TRUE(r.ok());
        EXPECT_FALSE(r.hasFailure);
    }
    const cg::Trial init = cg::runInitialize();
    EXPECT_TRUE(init.outcome.passed()) << init.outcome.describe();
}

TEST_F(HarnessFixture, PropertiesFindEachFault) {
    struct Case { Fault f; cg::Trigger trigger; const char *id; };
    const Case cases[] = {
        {Fault::MissedCount, cg::Trigger::samples, "counts"},
        {Fault::NoSendBroken, cg::Trigger::samples, "noEcho"},
        {Fault::TextDropped, cg::Trigger::text, "keepsText"},
        {Fault::EchoMissing, cg::Trigger::tick, "echoes"},
        {Fault::WrongPublish, cg::Trigger::ch, "publishesSeen"},
    };
    for (const Case &k : cases) {
        fixture::fault = k.f;
        const cg::PropertyReport r = cg::runProperty(defaults(), k.trigger);
        EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::Failure) << k.id << ": " << r.describe();
        ASSERT_TRUE(r.hasFailure) << k.id;
        EXPECT_EQ(r.failure.outcome.kind, Kind::Post_Condition_Fail) << k.id;
        EXPECT_EQ(r.failure.outcome.clauseId, k.id);
        EXPECT_EQ(r.failure.outcome.identity(), r.identity);  // the minimal case keeps the first failure's identity
        EXPECT_FALSE(r.rc.token.empty());
        EXPECT_FALSE(r.ok());
    }
    fixture::fault = Fault::TickThrows;
    const cg::PropertyReport t = cg::runProperty(defaults(), cg::Trigger::tick);
    EXPECT_EQ(t.identity, "Component_Failure|call|tick|threw") << t.describe();
}

TEST_F(HarnessFixture, GaveUpPolicies) {
    cg::Configuration c = cg::Configuration::of<AllUnsat>("allUnsat", "AllUnsat");
    c.numTests = 10;
    c.numTestVectorGenRetries = 5;
    cg::PropertyReport r = cg::runProperty(c, cg::Trigger::tick);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::GaveUp) << r.describe();
    EXPECT_EQ(r.rc.numSuccess, 0);
    EXPECT_FALSE(r.ok());                           // none passed: vacuous, a failure whatever the policy (review P3-5)
    EXPECT_NE(r.describe().find("none passed: a failure"), std::string::npos) << r.describe();
    EXPECT_EQ(r.discards.begin()->first, "TypesSystem_Instance.proc.consumer compute assume roomToCount");
    cg::Configuration m = cg::Configuration::of<MostlyUnsat>("mostlyUnsat", "MostlyUnsat");
    m.numTests = 20;
    m.numTestVectorGenRetries = 1;
    r = cg::runProperty(m, cg::Trigger::tick);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::GaveUp) << r.describe();
    EXPECT_GT(r.rc.numSuccess, 0);
    EXPECT_TRUE(r.ok());                            // some passed: a warning
    m.failOnUnsatPreconditions = true;
    r = cg::runProperty(m, cg::Trigger::tick);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::GaveUp);
    EXPECT_FALSE(r.ok());                           // the policy: a failure
    EXPECT_NE(r.describe().find("failOnUnsatPreconditions: a failure"), std::string::npos) << r.describe();
}

TEST_F(HarnessFixture, InvalidConfigurationsAreRejectedWithAMessage) {
    cg::Configuration c = defaults("bad");
    c.numTests = 0;
    EXPECT_EQ(c.problem(), "configuration bad: numTests must be at least 1, not 0");
    c = defaults("bad");
    c.numTestVectorGenRetries = -1;
    EXPECT_EQ(c.problem(), "configuration bad: numTestVectorGenRetries must not be negative, not -1");
    c = defaults("bad");
    c.form = "Q";
    EXPECT_EQ(c.problem(), "configuration bad: form must be P or PS, not 'Q'");
    cg::Configuration none;
    none.name = "none";
    EXPECT_EQ(none.problem(), "configuration none has no profile (use Configuration::of<Profile>)");
    const cg::PropertyReport r = cg::runProperty(none, cg::Trigger::tick);
    EXPECT_FALSE(r.ok());
    EXPECT_NE(r.describe().find("has no profile"), std::string::npos);
}

TEST_F(HarnessFixture, ThePForm) {
    cg::Configuration c = defaults("p");
    c.form = "P";
    const cg::PropertyReport r = cg::runProperty(c, cg::Trigger::samples);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::Success) << r.describe();
}

TEST(Generators, InclusiveBoundsAndSingletons) {
    std::set<uint64_t> top;
    for (uint64_t v : sampleOf(pg::inclusive<uint64_t>(UINT64_MAX - 2, UINT64_MAX), 300)) {
        ASSERT_GE(v, UINT64_MAX - 2);
        top.insert(v);
    }
    EXPECT_EQ(top.size(), 3u);                      // the type's maximum included
    for (int64_t v : sampleOf(pg::inclusive<int64_t>(INT64_MIN, INT64_MIN), 20)) {
        ASSERT_EQ(v, INT64_MIN);                    // a singleton
    }
    std::set<int32_t> ends;
    for (int32_t v : sampleOf(pg::narrowed<int32_t>({-1000}, {1000}), 300)) {
        ASSERT_GE(v, -1000);
        ASSERT_LE(v, 1000);
        if (v == -1000 || v == 1000) { ends.insert(v); }
    }
    EXPECT_EQ(ends.size(), 2u);                     // both ends reached
    for (int32_t v : sampleOf(pg::narrowed<int32_t>({pg::after<int32_t>(5)}, {pg::before<int32_t>(7)}), 50)) {
        ASSERT_EQ(v, 6);                            // strict bounds: 5 < v < 7
    }
    for (float v : sampleOf(pg::narrowed<float>({-40.0f}, {122.0f}), 300)) {
        ASSERT_FALSE(std::isnan(v));
        ASSERT_GE(v, -40.0f);
        ASSERT_LE(v, 122.0f);
    }
    for (float v : sampleOf(pg::narrowed<float>({50.0f}, {}), 300)) {
        ASSERT_GE(v, 50.0f);                        // one-sided: never below, never NaN
    }
}

TEST(Generators, TypesStayWithinTheirInvariantsAndROS) {
    std::set<uint32_t> modes;
    for (uint32_t m : sampleOf(pg::of_GumboxTypes_Mode(), 200)) {
        ASSERT_LT(m, 3u);
        modes.insert(m);
    }
    EXPECT_EQ(modes.size(), 3u);                    // every literal
    for (const hamr_GumboxTypes_Sample_i &x : sampleOf(pg::of_GumboxTypes_Sample_i(), 300)) {
        ASSERT_GE(x.level, -1000);                  // levelRange, narrowed in the type's generator
        ASSERT_LE(x.level, 1000);
    }
    for (uint32_t c : sampleOf(pg::of_Base_Types_Character(), 300)) {
        ASSERT_LE(c, 255u);                         // a ROS char
    }
    bool longOne = false;
    for (const hamr_String &t : sampleOf(pg::of_Base_Types_String(), 300)) {
        ASSERT_LE(t.len, static_cast<uint32_t>(HAMR_STRING_CAPACITY));
        ASSERT_TRUE(hamr_utf8_valid(t.bytes, t.len));
        longOne = longOne || t.len > HAMR_STRING_CAPACITY / 2;
    }
    EXPECT_TRUE(longOne);                           // near the capacity too
    bool nan = false, negZero = false, inf = false;
    for (double d : sampleOf(pg::of_Base_Types_Float_64(), 400)) {
        nan = nan || std::isnan(d);
        negZero = negZero || (d == 0.0 && std::signbit(d));
        inf = inf || std::isinf(d);
    }
    EXPECT_TRUE(nan && negZero && inf);             // the special values are drawn
    for (const hamr_GumboxTypes_Widths &w : sampleOf(cg::DefaultProfile::api_widths(), 300)) {
        ASSERT_LE(w.u8, 200u);                      // smallU8In, the integration assume, narrows api_widths
    }
}

TEST(Generators, TriggerVectorsAndSeeds) {
    for (const cg::PreState &p : sampleOf(cg::preState<cg::DefaultProfile>(cg::Trigger::ch), 100)) {
        ASSERT_TRUE(p.api_ch_present);              // the trigger's event, and no other trigger's
        ASSERT_FALSE(p.api_samples_present || p.api_text_present || p.api_tick_present);
        ASSERT_LT(p.In_seen, 1000000u);             // roomToCount narrows the state
    }
    const std::vector<cg::PreState> a = sampleOf(cg::preState<cg::DefaultProfile>(cg::Trigger::samples), 30, 42);
    const std::vector<cg::PreState> b = sampleOf(cg::preState<cg::DefaultProfile>(cg::Trigger::samples), 30, 42);
    ASSERT_EQ(a.size(), b.size());
    for (std::size_t i = 0; i < a.size(); i++) {
        EXPECT_EQ(cg::encodePre(a[i]), cg::encodePre(b[i]));  // the same seed, the same vectors
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f2: a failure's report and its replay: the printed report (minimal vector, seed, token, configuration, profile,
// form, fingerprint) and replay test, and the replay reproducing the failure's identity in a fresh process (this binary
// run again, filtered to FreshReplay.Run, with the vector in its environment)

TEST_F(HarnessFixture, AFailurePrintsItsReportAndReplay) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure) << r.describe();
    const std::string d = r.describe();
    for (const char *part : {"failure (minimized)", "identity: ", "pre-state: ", "post-state: ", "seed 0, configuration default",
                             "profile DefaultProfile, form PS", "RapidCheck token: hamr-rc1-", "thread TypesSystem_Instance.proc.consumer",
                             "pre-state schema ", "TEST(Replay, proc_consumer_samples_"}) {
        EXPECT_NE(d.find(part), std::string::npos) << part << "\n" << d;
    }
    const std::string t = r.replayTest();
    std::cout << "---- the printed replay test ----\n" << t << "---- end ----" << std::endl;
    EXPECT_NE(t.find("#include \"gumbox_types_cpp_pkg/test/proc_consumer_gumbox_harness.hpp\""), std::string::npos) << t;
    EXPECT_NE(t.find("h.testReplay(proc_consumer_gumbox::Trigger::samples,"), std::string::npos) << t;  // 3f3: the record
    EXPECT_NE(t.find("EXPECT_EQ(t.outcome.identity(), \"" + r.identity + "\")"), std::string::npos) << t;
    EXPECT_TRUE(r.exactJson());
    EXPECT_EQ(t.find("not exact"), std::string::npos);
    // the same vector through the harness again, in this process
    cg::Harness h;
    EXPECT_EQ(h.testComputeJson(cg::Trigger::samples, cg::encodePre(r.failure.pre)).outcome.identity(), r.identity);
}

TEST(FreshReplay, Run) {
    const char *json = std::getenv("HAMR_REPLAY_RECORD");
    const char *identity = std::getenv("HAMR_REPLAY_IDENTITY");
    const char *fault = std::getenv("HAMR_REPLAY_FAULT");
    if (json == nullptr || identity == nullptr || fault == nullptr) {
        GTEST_SKIP() << "run by FreshProcessReplay";
    }
    fixture::fault = static_cast<Fault>(std::atoi(fault));
    cg::Harness h;
    const cg::Trial t = h.testReplay(cg::Trigger::samples, json);
    fixture::fault = Fault::None;
    EXPECT_EQ(t.outcome.identity(), identity) << t.outcome.describe();
}

// this test binary's path (system() runs a shell, in which /proc/self/exe is the shell)
static std::string self() {
    char buf[4096];
    const ssize_t n = readlink("/proc/self/exe", buf, sizeof buf - 1);
    return n > 0 ? std::string(buf, static_cast<std::size_t>(n)) : std::string();
}

TEST_F(HarnessFixture, FreshProcessReplay) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure);
    fixture::fault = Fault::None;
    ASSERT_EQ(setenv("HAMR_REPLAY_RECORD", r.replayRecord().c_str(), 1), 0);  // 3f3: the record, as the printed replay
    ASSERT_EQ(setenv("HAMR_REPLAY_IDENTITY", r.identity.c_str(), 1), 0);
    ASSERT_EQ(setenv("HAMR_REPLAY_FAULT", std::to_string(static_cast<int>(Fault::MissedCount)).c_str(), 1), 0);
    const std::string run = "'" + self() + "' --gtest_filter=FreshReplay.Run > fresh_replay.log 2>&1";
    ASSERT_FALSE(self().empty());
    const int rc = std::system(run.c_str());
    std::string out;
    if (FILE *f = std::fopen("fresh_replay.log", "r")) {
        char buf[512];
        size_t n;
        while ((n = std::fread(buf, 1, sizeof buf, f)) > 0) {
            out.append(buf, n);
        }
        std::fclose(f);
    }
    EXPECT_EQ(rc, 0) << "the replay in a fresh process did not reproduce " << r.identity << ":\n" << out;
    ASSERT_EQ(setenv("HAMR_REPLAY_IDENTITY", "Post_Condition_Pass|post|samples", 1), 0);  // a wrong expectation fails there
    EXPECT_NE(std::system(run.c_str()), 0);
    unsetenv("HAMR_REPLAY_RECORD");
    unsetenv("HAMR_REPLAY_IDENTITY");
    unsetenv("HAMR_REPLAY_FAULT");
}

// 3f2: shrinking keeps the first failure's identity: TwoFaultsCh breaks keepsChar for a ch above 'm' and sameSeen for a
// ' ' with nothing seen, which is where shrinking a keepsChar case heads (ch toward ' ', In_seen toward 0); a case
// failing sameSeen while shrinking a keepsChar failure is refused, so the minimal case is the smallest keepsChar one
TEST_F(HarnessFixture, TwoFaultsShrinkKeepingTheFirstIdentity) {
    fixture::fault = Fault::TwoFaultsCh;
    long refused = 0;
    int keepsChar = 0;
    for (std::uint64_t seed : {0u, 1u, 2u, 3u, 4u, 5u}) {
        cg::Configuration c = defaults();
        c.seed = seed;
        const cg::PropertyReport r = cg::runProperty(c, cg::Trigger::ch);
        ASSERT_TRUE(r.hasFailure) << r.describe();
        EXPECT_EQ(r.failure.outcome.identity(), r.identity) << r.describe();
        if (r.failure.outcome.clauseId == "keepsChar") {
            ++keepsChar;
            refused += r.otherFailures;
            EXPECT_EQ(r.failure.pre.api_ch, static_cast<uint32_t>('n')) << r.describe();  // the smallest ch above 'm'
        } else {
            EXPECT_EQ(r.failure.outcome.clauseId, "sameSeen");
            EXPECT_EQ(r.failure.pre.api_ch, static_cast<uint32_t>(' '));
            EXPECT_EQ(r.failure.pre.In_seen, 0u);
        }
        std::cout << "seed " << seed << ": " << r.identity << ", " << r.otherFailures << " cases failing otherwise refused"
                  << std::endl;
    }
    EXPECT_GT(keepsChar, 0);                        // some seed finds keepsChar first
    EXPECT_GT(refused, 0);                          // and its shrinking met sameSeen and refused it
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f2: a replay test as a failing property printed it (HarnessFixture.AFailurePrintsItsReportAndReplay, Jazzy), pasted
// verbatim but for the two lines selecting the fixture's fault: it compiles here and reproduces the failure
// The replay of proc_consumer.samples[default]: Post_Condition_Fail|post|samples|TypesSystem_Instance.proc.consumer|handler guarantee|counts
// (found with seed 0, configuration default, profile DefaultProfile, form PS;
//  RapidCheck token hamr-rc1-2c3c4365:000000000000000000000000000000000000000000000000000000000000000001000100000000080000000000000000;
//  thread TypesSystem_Instance.proc.consumer, pre-state schema 8cd9c9d6410a78fd, post-state schema 28baf939b9d7b308)
#include "gumbox_types_cpp_pkg/test/proc_consumer_gumbox_harness.hpp"
TEST(Replay, proc_consumer_samples_57b24f41) {
  fixture::fault = Fault::MissedCount;  // (added to the pasted test: the fixture's fault it was found with)
  proc_consumer_gumbox::Harness h;
  const proc_consumer_gumbox::Trial t = h.testComputeJson(proc_consumer_gumbox::Trigger::samples,
      R"hamr({  "type" : "GumboxTypes.Consumer_proc_consumer_PreState_Container_PS","In_history" : { "type" : "GumboxTypes.History","last" : { "type" : "GumboxTypes.Samples","value" : [ { "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000}]},"count" : 0,"lastChar" : " ","lastText" : ""},"In_seen" : 0,"api_tick" : { "type" : "None"},"api_ch" : { "type" : "None"},"api_samples" : { "type" : "Some","value" : { "type" : "GumboxTypes.Samples","value" : [ { "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : 900},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000}]}},"api_text" : { "type" : "None"},"api_widths" : { "type" : "GumboxTypes.Widths","i8" : 0,"i16" : 0,"i32" : 0,"i64" : 0,"u8" : 0,"u16" : 0,"u32" : 0,"u64" : 0,"f32" : 0,"f64" : 0,"b" : false,"mode" : { "type" : "GumboxTypes.Mode","value" : "Idle"}}})hamr");
  EXPECT_EQ(t.outcome.identity(), "Post_Condition_Fail|post|samples|TypesSystem_Instance.proc.consumer|handler guarantee|counts") << t.outcome.describe();
  fixture::fault = Fault::None;  // (added)
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f3: replay records (D12): a record replays the failure; one from another model, thread, contract, semantics or
// schedule, or with an envelope that does not fit, is rejected before any component runs; another implementation only
// warns; a NaN's payload replays exactly through the record (its envelope's rawBits), not through the plain JSON

static std::string replaceLine(const std::string &record, const std::string &key, const std::string &value) {
    const std::size_t at = record.find("\n" + key + " ");
    if (at == std::string::npos) {
        return record;
    }
    const std::size_t end = record.find('\n', at + 1);
    return record.substr(0, at + 1) + key + " " + value + record.substr(end);
}

TEST_F(HarnessFixture, AReplayRecordReplaysTheFailure) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure);
    const std::string record = r.replayRecord();
    for (const char *line : {"hamr-replay 1\nmodel TypesSystem_Instance\nthread TypesSystem_Instance.proc.consumer\ncontract ",
                             "\nsemantics hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256\nform PS\nschedule none (unit)\n",
                             "\nconfiguration default seed=0 profile=DefaultProfile\nimplementation ", "\nenvelope {"}) {
        EXPECT_NE(record.find(line), std::string::npos) << line << "\n" << record;
    }
    cg::Harness h;
    const cg::Trial t = h.testReplay(cg::Trigger::samples, record);
    EXPECT_EQ(t.outcome.identity(), r.identity) << t.outcome.describe();
    EXPECT_TRUE(t.warning.empty()) << t.warning;
}

TEST_F(HarnessFixture, IncompatibleRecordsAreRejectedBeforeAnyComponentRuns) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure);
    const std::string record = r.replayRecord();
    int constructions = 0;
    cg::Options o;
    o.testReset = [&constructions] { ++constructions; };
    cg::Harness h(o);
    struct Case { std::string record; std::string reason; };
    std::string schema = std::string(gx_TypesSystem_Instance_proc_consumer_PreState_desc.schema);
    std::string tampered = record;
    tampered.replace(tampered.find(schema), schema.size(), std::string(schema.size(), '0'));
    const std::vector<Case> cases = {
        {replaceLine(record, "contract", std::string(64, 'a')), "replay rejected: the contract differs"},
        {replaceLine(record, "model", "Other_Instance"), "replay rejected: the model differs"},
        {replaceLine(record, "thread", "TypesSystem_Instance.proc.producer"), "replay rejected: the thread differs"},
        {replaceLine(record, "semantics", "hamr-gumbox-c semantics 0"), "replay rejected: the semantics differs"},
        {replaceLine(record, "schedule", "slot 3"), "replay rejected: the schedule differs"},
        {replaceLine(record, "form", "Q"), "replay rejected: the record's form is not P or PS"},
        {record.substr(0, record.find("\nenvelope ")), "replay rejected: the record has no envelope"},
        {"hamr-replay 0" + record.substr(record.find('\n')), "replay rejected: not a hamr-replay 1 record"},
        {tampered, "replay rejected: its envelope does not fit this build"},
    };
    for (const Case &k : cases) {
        const cg::Trial t = h.testReplay(cg::Trigger::samples, k.record);
        EXPECT_EQ(t.outcome.kind, Kind::Harness_Error) << k.reason;
        EXPECT_EQ(t.outcome.reason.rfind(k.reason, 0), 0u) << t.outcome.reason;
    }
    EXPECT_EQ(constructions, 0);                    // no component ran
    const cg::Trial ok = h.testReplay(cg::Trigger::samples, record);
    EXPECT_EQ(ok.outcome.identity(), r.identity);
    EXPECT_EQ(constructions, 1);
}

TEST_F(HarnessFixture, AnotherImplementationOnlyWarns) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure);
    cg::Harness h;
    const cg::Trial t = h.testReplay(cg::Trigger::samples, replaceLine(r.replayRecord(), "implementation", "0123abcd"));
    EXPECT_EQ(t.outcome.identity(), r.identity);    // it still runs
    EXPECT_NE(t.warning.find("the record was made against implementation 0123abcd"), std::string::npos) << t.warning;
    EXPECT_NE(std::string(cg::identity::kImplementation), "unknown");  // CMake computed it
}

TEST_F(HarnessFixture, NanPayloadsReplayExactlyThroughTheRecord) {
    cg::PreState p = pre0();
    p.api_tick_present = true;
    p.api_widths.f64 = f64of(0x7FF8000000000123ull);
    p.api_widths.f32 = f32of(0x7FC00001u);
    const std::string record = cg::replayRecord(p, "PS", "manual");
    ASSERT_FALSE(record.empty());
    EXPECT_NE(record.find("\"rawBits\" : {"), std::string::npos) << record;
    cg::Harness h;
    const cg::Trial t = h.testReplay(cg::Trigger::tick, record);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(f64bits(t.pre.api_widths.f64), 0x7FF8000000000123ull);  // the payload kept
    EXPECT_EQ(f32bits(t.pre.api_widths.f32), 0x7FC00001u);
    EXPECT_EQ(f64bits(t.post.api_echo.f64), 0x7FF8000000000123ull);   // and echoed, compared by bits
    cg::PreState viaJson{};
    std::string why;
    ASSERT_TRUE(cg::decodePre(cg::encodePre(p), &viaJson, &why)) << why;
    EXPECT_NE(f64bits(viaJson.api_widths.f64), 0x7FF8000000000123ull);  // the plain JSON writes NaN: the payload lost
}

// review fixes (3d-3f): a CRLF record replays; the replay test's literal fallback (a text holding the raw delimiter)
// stays one C++ string literal per line, newlines escaped
TEST_F(HarnessFixture, ACrlfRecordReplays) {
    fixture::fault = Fault::MissedCount;
    const cg::PropertyReport r = cg::runProperty(defaults(), cg::Trigger::samples);
    ASSERT_TRUE(r.hasFailure);
    std::string crlf;
    for (char c : r.replayRecord()) {
        if (c == '\n') { crlf += '\r'; }
        crlf += c;
    }
    cg::Harness h;
    EXPECT_EQ(h.testReplay(cg::Trigger::samples, crlf).outcome.identity(), r.identity);
}

TEST(Replay, TheLiteralFallbackEscapesNewlines) {
    const std::string lit = cg::cppLiteral("line one\nhas )hamr\" and \"quotes\" and a \\ and a \t\x01 control");
    ASSERT_EQ(lit.rfind("R\"hamr(", 0), std::string::npos);   // not the raw form
    std::size_t start = 0;
    while (start < lit.size()) {
        std::size_t end = lit.find('\n', start);
        std::string line = lit.substr(start, end == std::string::npos ? std::string::npos : end - start);
        while (!line.empty() && line[0] == ' ') { line.erase(0, 1); }
        EXPECT_EQ(line.front(), '"') << lit;     // every line one literal: no raw newline inside quotes
        EXPECT_EQ(line.back(), '"') << lit;
        if (end == std::string::npos) { break; }
        start = end + 1;
    }
    EXPECT_NE(lit.find("\\n"), std::string::npos);
    EXPECT_NE(lit.find("\\\""), std::string::npos);
    EXPECT_NE(lit.find("\\x01"), std::string::npos);
}

// ---------------------------------------------------------------------------------------------------------------------
// review of 3d-3f: the 3f3 replay test (a record) as a failing property printed it (Jazzy), pasted verbatim but for the
// lines selecting the fixture's fault: it compiles and reproduces the failure (a later edit of the fixture's source only
// makes it warn)
// The replay of proc_consumer.samples[default]: Post_Condition_Fail|post|samples|TypesSystem_Instance.proc.consumer|handler guarantee|counts
// (found with seed 0, configuration default, profile DefaultProfile, form PS;
//  RapidCheck token hamr-rc1-2c3c4365:000000000000000000000000000000000000000000000000000000000000000001000100000000080000000000000000;
//  model TypesSystem_Instance, thread TypesSystem_Instance.proc.consumer, contract 2d6287bbb47d3532, hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256, pre-state schema 8cd9c9d6410a78fd, implementation 6deff26dd71b001e)
#include "gumbox_types_cpp_pkg/test/proc_consumer_gumbox_harness.hpp"
TEST(Replay, proc_consumer_samples_967533d5) {
  fixture::fault = Fault::MissedCount;  // (added to the pasted test: the fixture's fault it was found with)
  proc_consumer_gumbox::Harness h;
  const proc_consumer_gumbox::Trial t = h.testReplay(proc_consumer_gumbox::Trigger::samples,
      R"hamr(hamr-replay 1
model TypesSystem_Instance
thread TypesSystem_Instance.proc.consumer
contract 2d6287bbb47d353221a755cfcb3e7519c207ef9f0c8a4633ee0df10f2a29adf7
semantics hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256
form PS
schedule none (unit)
configuration default seed=0 profile=DefaultProfile
implementation 6deff26dd71b001e5fdae46d2beadff0ca047f1eca9f7eee09c5e78ac621dede
envelope {
  "envelope" : 1,
  "codec" : { "id" : "sergen-json", "version" : 1, "annotations" : { "pre" : "565cb1de9cdb6e95b01360bdff702153f809e2caedb1281a2636ee3e84a4bd57" } },
  "thread" : "TypesSystem_Instance.proc.consumer",
  "predicate" : "CEP-Pre",
  "schema" : { "pre" : "8cd9c9d6410a78fda8b8b080a57edfb58a04980c91e954a8770716428a6ea6d2" },
  "pre" : {  "type" : "GumboxTypes.Consumer_proc_consumer_PreState_Container_PS","In_history" : { "type" : "GumboxTypes.History","last" : { "type" : "GumboxTypes.Samples","value" : [ { "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000}]},"count" : 0,"lastChar" : " ","lastText" : ""},"In_seen" : 0,"api_tick" : { "type" : "None"},"api_ch" : { "type" : "None"},"api_samples" : { "type" : "Some","value" : { "type" : "GumboxTypes.Samples","value" : [ { "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : 900},{ "type" : "GumboxTypes.Sample_i","id" : 0,"level" : -1000}]}},"api_text" : { "type" : "None"},"api_widths" : { "type" : "GumboxTypes.Widths","i8" : 0,"i16" : 0,"i32" : 0,"i64" : 0,"u8" : 0,"u16" : 0,"u32" : 0,"u64" : 0,"f32" : 0,"f64" : 0,"b" : false,"mode" : { "type" : "GumboxTypes.Mode","value" : "Idle"}}},
  "rawBits" : {}
}
)hamr");
  EXPECT_EQ(t.outcome.identity(), "Post_Condition_Fail|post|samples|TypesSystem_Instance.proc.consumer|handler guarantee|counts") << t.outcome.describe();
  fixture::fault = Fault::None;  // (added)
}
