// Milestone 2: the test API of a Dispatch_Trigger node with a data port and a non-trigger event data port (trigger-data
// model)
#include <gtest/gtest.h>

#include <climits>

#include "trigger_data_cpp_pkg/test/p_consumer_test_api.hpp"

namespace fixture {
extern std::vector<std::string> trace;
}

using I32 = trigger_data_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

static int v(const std::optional<I32> &m) { return m ? m->data : INT_MIN; }

class TriggerDataApi : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::trace.clear();
    }
    hamr::TestContext ctx;
};

// The non-trigger event data is frozen with the trigger's dispatch, read by its handler, then consumed; the data
// port keeps its value
TEST_F(TriggerDataApi, NonTriggerEventDataFrozenAndConsumed) {
    p_consumer_test_access t(ctx.get());
    t.put_extra(i32(5));
    t.put_level(i32(7));
    hamr::TestResult r = t.call_trig(i32(2));
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(v(t.get_res()), 20507);
    r = t.call_trig(i32(3));
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(v(t.get_res()), 30000 - 100 + 7);
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"trig 2 extra=5 level=7", "trig 3 extra=-1 level=7"}));
}

// A lone non-trigger event waits for a trigger's dispatch
TEST_F(TriggerDataApi, LoneNonTriggerWaits) {
    p_consumer_test_access t(ctx.get());
    t.put_extra(i32(4));
    hamr::TestResult r = t.dispatch_trig();
    EXPECT_FALSE(r.dispatched);
    EXPECT_TRUE(r.failures.empty());
    EXPECT_TRUE(fixture::trace.empty());
    ASSERT_TRUE(t.call_trig(i32(1)).ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"trig 1 extra=4 level=1"}));  // level: initialize's
}

// Pre sees the trigger's event, the non-trigger event and the data frozen together
TEST_F(TriggerDataApi, PreSeesEveryFrozenInput) {
    p_consumer_test_access t(ctx.get());
    std::vector<std::string> seen;
    t.pre = [&](p_consumer &, const char *entry) {
        seen.push_back(std::string(entry) + " trig=" + std::to_string(v(t.frozen_trig())) + " extra=" +
            std::to_string(v(t.frozen_extra())) + " level=" + std::to_string(v(t.frozen_level())));
    };
    t.post = [&](p_consumer &, const char *) {
        seen.push_back("post staged=" + std::to_string(v(t.staged_res())) + " captured=" +
            std::to_string(t.captured_res().size()));
    };
    t.put_concrete_inputs(i32(9), std::optional<I32>(), std::optional<I32>(i32(8)));
    ASSERT_TRUE(t.call_trig(i32(6)).ok());
    EXPECT_EQ(seen, (std::vector<std::string>{"trig trig=6 extra=8 level=9", "post staged=60809 captured=0"}));
    EXPECT_FALSE(t.frozen_extra().has_value());
    EXPECT_EQ(v(t.frozen_level()), 9);
}

// ART: the trigger's entry point on both events; a lone non-trigger is consumed without an entry point
TEST_F(TriggerDataApi, ArtWithDataAndNonTrigger) {
    p_consumer_test_access t(ctx.get());
    t.put_extra(i32(3));
    t.put_trig(i32(2));
    hamr::TestResult r = t.callArt();
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(v(t.get_res()), 20301);
    t.put_extra(i32(5));
    r = t.callArt();
    EXPECT_FALSE(r.dispatched);
    EXPECT_TRUE(r.failures.empty());
    ASSERT_TRUE(t.call_trig(i32(1)).ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"trig 2 extra=3 level=1", "trig 1 extra=-1 level=1"}));
}
