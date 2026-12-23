// Milestone 2: the lax C++ test API over the dispatch-baseline fixture (proc_psink periodic with the hand-over, proc_ssink
// sporadic; one binary: proc_psink_TEST_LIBRARIES links proc_ssink_lib).
#include <gtest/gtest.h>

#include <atomic>
#include <chrono>
#include <climits>
#include <stdexcept>

#include "dispatch_baseline_cpp_pkg/test/proc_psink_test_api.hpp"
#include "dispatch_baseline_cpp_pkg/test/proc_ssink_test_api.hpp"
#include "fixture_control.hpp"

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

static int v(const std::optional<I32> &m) { return m ? m->data : INT_MIN; }

static std::vector<int> values(const std::vector<I32> &v) {
    std::vector<int> out;
    for (const I32 &m : v) {
        out.push_back(m.data);
    }
    return out;
}

class LaxApi : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::trace.clear();
        fixture::reenter = nullptr;
    }
    void TearDown() override {
        fixture::reenter = nullptr;
    }
    hamr::TestContext ctx;
};

TEST_F(LaxApi, InitializationCapturedAsPut) {
    proc_psink_test_access t(ctx.get());
    EXPECT_EQ(values(t.captured_echo()), (std::vector<int>{100, 101}));  // two put_ calls, two captures
}

TEST_F(LaxApi, HandOverEventSeenByOnePeriod) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(3));
    t.put_e();
    t.put_r(i32(4));
    hamr::TestResult r = t.call_timeTriggered();
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(values(t.captured_echo()), (std::vector<int>{403}));
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(values(t.captured_echo()), (std::vector<int>{-97}));
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"tick e=1 r=4", "tick e=0 r=-1"}));
}

TEST_F(LaxApi, ArrivalDuringDispatchKeptForNext) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(0));
    t.pre = [&](proc_psink &, const char *) {
        if (fixture::trace.empty()) {
            t.put_r(i32(9));  // arrives while the dispatch runs: held for the next one
        }
    };
    ASSERT_TRUE(t.call_timeTriggered().ok());
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"tick e=0 r=-1", "tick e=0 r=9"}));
}

TEST_F(LaxApi, OverlappingTickSkipped) {
    proc_psink_test_access t(ctx.get());
    hamr::TestResult inner;
    inner.dispatched = true;
    fixture::reenter = [&]() {
        fixture::reenter = nullptr;
        inner = t.call_timeTriggered();  // a tick while one runs: the hand-over wrapper skips it
    };
    hamr::TestResult outer = t.call_timeTriggered();
    EXPECT_TRUE(outer.ok()) << outer.describe();
    EXPECT_FALSE(inner.dispatched);
    EXPECT_TRUE(inner.failures.empty());
    EXPECT_EQ(fixture::trace.size(), 1u);  // one timeTriggered ran
    EXPECT_EQ(values(t.captured_echo()), (std::vector<int>{-1 * 100 + 0}));  // the nested call kept the outer's capture (d seeded 0)
}

// Pre and post see the latched data and the events this dispatch took, and the entry point's name
TEST_F(LaxApi, ObservationReads) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(3));
    t.put_r(i32(4));
    std::vector<std::string> seen;
    auto observe = [&](const char *point, const char *entry) {
        seen.push_back(std::string(point) + " " + entry + " d=" + std::to_string(v(t.frozen_d())) + " r=" +
            std::to_string(v(t.frozen_r())) + " e=" + std::to_string(t.frozen_e().has_value()) + " echo=" +
            std::to_string(t.captured_echo().size()));
    };
    t.pre = [&](proc_psink &, const char *entry) { observe("pre", entry); };
    t.post = [&](proc_psink &, const char *entry) { observe("post", entry); };
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(seen, (std::vector<std::string>{"pre timeTriggered d=3 r=4 e=0 echo=0",
        "post timeTriggered d=3 r=4 e=0 echo=1"}));
    EXPECT_FALSE(t.frozen_r().has_value());  // dropped after the dispatch
}

TEST_F(LaxApi, ThrowingTickFailsKeepsCaptures) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(99));
    hamr::TestResult r = t.call_timeTriggered();
    EXPECT_FALSE(r.ok());
    ASSERT_EQ(r.failures.size(), 1u);
    EXPECT_EQ(r.failures[0], "entry point threw: lax fixture failure");
    EXPECT_TRUE(t.failed());
    EXPECT_EQ(values(t.captured_echo()), (std::vector<int>{-1 * 100 + 99}));  // lax: already sent
    EXPECT_FALSE(t.call_timeTriggered().dispatched);
}

TEST_F(LaxApi, SporadicHandlersRunAtOnce) {
    proc_ssink_test_access t(ctx.get());
    EXPECT_EQ(t.captured_done().size(), 1u);
    int pre = 0;
    int post = 0;
    std::vector<std::string> entries;
    t.pre = [&](proc_ssink &, const char *entry) { ++pre; entries.push_back(entry); };
    t.post = [&](proc_ssink &, const char *) { ++post; };
    t.put_d(i32(2));
    ASSERT_TRUE(t.call_a(i32(5)).ok());
    EXPECT_EQ(values(t.captured_res()), (std::vector<int>{502}));
    ASSERT_TRUE(t.call_e().ok());
    EXPECT_TRUE(t.captured_res().empty());
    EXPECT_EQ(t.captured_done().size(), 1u);
    EXPECT_EQ(pre, 2);
    EXPECT_EQ(post, 2);
    EXPECT_EQ(entries, (std::vector<std::string>{"a", "e"}));
    t.put_concrete_inputs(i32(4));
    ASSERT_TRUE(t.call_b(i32(1)).ok());
    EXPECT_EQ(values(t.captured_res()), (std::vector<int>{1}));
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"a 5", "e", "b 1"}));
}

// Pre and post of a lax handler see its event through frozen_<port> (the other ports' none); a call nested in
// an observer sees its own event, and the outer call's is back for its post; none outside a call
TEST_F(LaxApi, SporadicObservationSeesEvent) {
    proc_ssink_test_access t(ctx.get());
    std::vector<std::string> seen;
    auto look = [&](const char *when, const char *entry) {
        seen.push_back(std::string(when) + " " + entry + " a=" + std::to_string(v(t.frozen_a())) + " b=" +
                       std::to_string(v(t.frozen_b())) + " e=" + (t.frozen_e() ? "1" : "0"));
    };
    bool nested = false;
    t.pre = [&](proc_ssink &, const char *entry) {
        look("pre", entry);
        if (!nested && std::string(entry) == "a") {
            nested = true;
            EXPECT_TRUE(t.call_b(i32(8)).ok());
        }
    };
    t.post = [&](proc_ssink &, const char *entry) { look("post", entry); };
    ASSERT_TRUE(t.call_a(i32(5)).ok());
    ASSERT_TRUE(t.call_e().ok());
    const std::string none = std::to_string(INT_MIN);
    EXPECT_EQ(seen, (std::vector<std::string>{
        "pre a a=5 b=" + none + " e=0",
        "pre b a=" + none + " b=8 e=0",
        "post b a=" + none + " b=8 e=0",
        "post a a=5 b=" + none + " e=0",
        "pre e a=" + none + " b=" + none + " e=1",
        "post e a=" + none + " b=" + none + " e=1"}));
    EXPECT_FALSE(t.frozen_a());
    EXPECT_FALSE(t.frozen_b());
    EXPECT_FALSE(t.frozen_e());
}

TEST_F(LaxApi, ConstructionCost) {
    const int n = 200;
    const auto start = std::chrono::steady_clock::now();
    for (int i = 0; i < n; i++) {
        proc_psink_test_access t(ctx.get());
    }
    const auto us = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - start).count();
    std::cout << "CONSTRUCTION_COST proc_psink(lax) " << (us / n) << " us per node (" << n << " nodes)" << std::endl;
    SUCCEED();
}

// No timer fires in test mode, even when an executor spins the node
TEST_F(LaxApi, NoTimerInTestMode) {
    proc_psink_test_access t(ctx.get());
    rclcpp::ExecutorOptions eo;
    eo.context = ctx.get();
    rclcpp::executors::SingleThreadedExecutor exec(eo);
    exec.add_node(t.node().get_node_base_interface());
    const auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(1500);  // three periods
    while (std::chrono::steady_clock::now() < end) {
        exec.spin_some(std::chrono::milliseconds(20));
    }
    exec.remove_node(t.node().get_node_base_interface());
    EXPECT_TRUE(fixture::trace.empty());
    EXPECT_EQ(t.captured_echo().size(), 2u);  // initialization's only
}

// A throwing rclcpp::Node constructor (an invalid name) leaves no guard behind
TEST_F(LaxApi, ThrowingNodeConstructorRestoresGuard) {
    EXPECT_ANY_THROW(proc_psink_test_access bad(ctx.get(), "not a valid name!"));
    proc_psink_test_access t(ctx.get());
    EXPECT_EQ(t.captured_echo().size(), 2u);
}

// Nothing is published by a lax test-mode node on any port (res fans out to two topics), even once a production
// node exists and its guard has ended; the production node publishes
TEST_F(LaxApi, TestModeLatchedAndNothingPublished) {
    proc_ssink_test_access t(ctx.get());
    std::shared_ptr<proc_ssink> production;
    {
        rclcpp::NodeOptions options;
        options.context(ctx.get());
        hamr::ConstructionGuard guard("production_ssink", options, false);
        production = std::make_shared<proc_ssink>();
    }
    using Empty = dispatch_baseline_cpp_pkg_interfaces::msg::Empty;
    rclcpp::NodeOptions listenerOptions;
    listenerOptions.context(ctx.get());
    auto listener = std::make_shared<rclcpp::Node>("listener", listenerOptions);
    std::atomic<int> done{0};
    std::atomic<int> res{0};
    auto subD = listener->create_subscription<Empty>("proc_ssink_done", 10, [&](Empty::SharedPtr) { ++done; });
    auto subR1 = listener->create_subscription<I32>("proc_psink_r", 10, [&](I32::SharedPtr) { ++res; });
    auto subR2 = listener->create_subscription<I32>("proc_monitor_r", 10, [&](I32::SharedPtr) { ++res; });
    rclcpp::ExecutorOptions eo;
    eo.context = ctx.get();
    rclcpp::executors::SingleThreadedExecutor exec(eo);
    exec.add_node(listener);
    auto spinFor = [&](std::chrono::milliseconds d) {
        const auto end = std::chrono::steady_clock::now() + d;
        while (std::chrono::steady_clock::now() < end) {
            exec.spin_some(std::chrono::milliseconds(10));
        }
    };
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while ((subD->get_publisher_count() < 2 || subR1->get_publisher_count() < 2 || subR2->get_publisher_count() < 2) &&
           std::chrono::steady_clock::now() < deadline) {
        spinFor(std::chrono::milliseconds(50));
    }
    ASSERT_GE(subD->get_publisher_count(), 2u);
    ASSERT_GE(subR1->get_publisher_count(), 2u);
    ASSERT_GE(subR2->get_publisher_count(), 2u);
    const auto deadline1 = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while ((production->count_subscribers("proc_psink_r") < 1 || production->count_subscribers("proc_monitor_r") < 1) &&
           std::chrono::steady_clock::now() < deadline1) {
        spinFor(std::chrono::milliseconds(50));
    }
    spinFor(std::chrono::milliseconds(200));
    // the test node: captured, not published
    ASSERT_TRUE(t.call_a(i32(2)).ok());
    ASSERT_TRUE(t.call_e().ok());
    EXPECT_EQ(t.captured_done().size(), 1u);
    t.put_d(i32(0));
    ASSERT_TRUE(t.call_a(i32(3)).ok());
    EXPECT_EQ(values(t.captured_res()), (std::vector<int>{300}));  // once, whatever the fan-out
    spinFor(std::chrono::milliseconds(500));
    EXPECT_EQ(done.load(), 0);
    EXPECT_EQ(res.load(), 0);
    // the production node publishes: an arrival on its b runs handle_b, whose put_res publishes at once, to both
    // topics (the test node also subscribes to b, but no executor runs it)
    exec.add_node(production);
    auto pubB = listener->create_publisher<I32>("proc_ssink_b", 1);
    const auto deadline2 = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while (pubB->get_subscription_count() < 2 && std::chrono::steady_clock::now() < deadline2) {
        spinFor(std::chrono::milliseconds(50));
    }
    pubB->publish(i32(5));
    const auto deadline3 = std::chrono::steady_clock::now() + std::chrono::seconds(5);
    while (res.load() < 2 && std::chrono::steady_clock::now() < deadline3) {
        spinFor(std::chrono::milliseconds(20));
    }
    exec.remove_node(production);
    EXPECT_EQ(res.load(), 2);
    EXPECT_EQ(values(t.captured_res()), (std::vector<int>{300}));  // nothing reached the test node either
}
