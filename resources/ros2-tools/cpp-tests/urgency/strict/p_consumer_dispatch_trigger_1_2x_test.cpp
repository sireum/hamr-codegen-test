// Milestone 2: the test API of a node whose Dispatch_Trigger leaves an event port out (urgency fixture)
#include <gtest/gtest.h>

#include "urgency_cpp_pkg/test/p_consumer_dispatch_trigger_1_2x_test_api.hpp"

namespace fixture {
extern std::vector<std::string> trace;
}

class TriggerApi : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::trace.clear();
    }
    hamr::TestContext ctx;
};

TEST_F(TriggerApi, NonTriggerEventFrozenAndConsumedByTrigger) {
    p_consumer_dispatch_trigger_1_2x_test_access t(ctx.get());
    t.put_in3_urgencyMax();
    ASSERT_TRUE(t.call_in2().ok());
    ASSERT_TRUE(t.call_in2().ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"in2 has_in3=yes", "in2 has_in3=no"}));
    EXPECT_TRUE(t.captured_out3().empty());
}

TEST_F(TriggerApi, LoneNonTriggerWaits) {
    p_consumer_dispatch_trigger_1_2x_test_access t(ctx.get());
    t.put_in3_urgencyMax();
    EXPECT_FALSE(t.dispatch_in1_urgencyMin().dispatched);  // nothing on the trigger: early exit, in3 kept
    ASSERT_TRUE(t.call_in1_urgencyMin().ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"in1 has_in3=yes"}));
}

TEST_F(TriggerApi, ArtOrderUrgentFirst) {
    p_consumer_dispatch_trigger_1_2x_test_access t(ctx.get());
    t.put_in2();
    t.put_in1_urgencyMin();
    t.put_in3_urgencyMax();
    hamr::TestResult r = t.callArt();
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"in1 has_in3=yes", "in2 has_in3=yes"}));
    EXPECT_EQ(t.captured_out1().size(), 1u);
    EXPECT_EQ(t.captured_out2().size(), 1u);
}

TEST_F(TriggerApi, ArtWithOnlyNonTriggerRunsNothing) {
    p_consumer_dispatch_trigger_1_2x_test_access t(ctx.get());
    t.put_in3_urgencyMax();
    hamr::TestResult r = t.callArt();
    EXPECT_FALSE(r.dispatched);
    EXPECT_TRUE(r.failures.empty());
    EXPECT_TRUE(fixture::trace.empty());
}
