// Milestone 3 fixture (3a'): the type model's C++ fixture checked through the test API -- the correct behavior and
// each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f) check the
// contracts themselves. One binary: proc_consumer_TEST_LIBRARIES links the other nodes' libraries.
#include <gtest/gtest.h>

#include "gumbox_types_cpp_pkg/test/proc_consumer_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_producer_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_mirrorReader_test_api.hpp"
#include "gumbox_types_cpp_pkg/test/proc_invariantOnly_test_api.hpp"
#include "fixture_control.hpp"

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
