// Milestone 2: the strict C++ test API over the dispatch-baseline fixture (proc_ssink sporadic, proc_psink periodic; one
// binary, so two node types share it: proc_ssink_TEST_LIBRARIES links proc_psink_lib).
#include <gtest/gtest.h>

#include <atomic>
#include <climits>
#include <chrono>
#include <future>
#include <stdexcept>
#include <thread>
#include <unistd.h>

#include "dispatch_baseline_cpp_pkg/test/proc_ssink_test_api.hpp"
#include "dispatch_baseline_cpp_pkg/test/proc_psink_test_api.hpp"
#include "fixture_control.hpp"

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;
using Empty = dispatch_baseline_cpp_pkg_interfaces::msg::Empty;

static I32 i32(int x) { I32 m; m.data = x; return m; }

// a captured value, or INT_MIN when there is none (a failed expectation, not a crash)
static int v(const std::optional<I32> &m) { return m ? m->data : INT_MIN; }

class StrictApi : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::trace.clear();
        fixture::throwInInitialize = false;
    }
    hamr::TestContext ctx;
};

TEST_F(StrictApi, InitializationCapturedThenReleased) {
    bool sawNoCapture = false;
    proc_ssink_test_access t(ctx.get(), "", [&](proc_ssink &) { sawNoCapture = true; });
    EXPECT_TRUE(sawNoCapture);
    EXPECT_EQ(t.captured_done().size(), 1u);  // completeInitialization released initialize's put_done
    EXPECT_TRUE(t.captured_res().empty());
    EXPECT_TRUE(t.failures().empty());
}

TEST_F(StrictApi, EntryPointsThroughProductionDispatch) {
    proc_ssink_test_access t(ctx.get());
    t.put_d(i32(5));
    hamr::TestResult r = t.call_a(i32(3));
    EXPECT_TRUE(r.ok()) << r.describe();
    ASSERT_EQ(t.captured_res().size(), 1u);
    EXPECT_EQ(v(t.get_res()), 305);
    EXPECT_TRUE(t.captured_done().empty());  // initialization's capture cleared before the call

    r = t.call_e();
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(t.captured_done().size(), 1u);
    EXPECT_TRUE(t.captured_res().empty());  // no stale capture from call_a
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"a 3", "e"}));
}

TEST_F(StrictApi, StrictStagingKeepsLastWrite) {
    proc_ssink_test_access t(ctx.get());
    t.put_d(i32(1));
    ASSERT_TRUE(t.call_b(i32(2)).ok());
    ASSERT_EQ(t.captured_res().size(), 1u);  // two put_res, one release
    EXPECT_EQ(v(t.get_res()), 201);
}

TEST_F(StrictApi, EarlyExitWhenNothingWaits) {
    proc_ssink_test_access t(ctx.get());
    hamr::TestResult r = t.dispatch_a();
    EXPECT_FALSE(r.dispatched);
    EXPECT_TRUE(r.failures.empty());
    EXPECT_FALSE(r.ok());
    EXPECT_TRUE(fixture::trace.empty());
}

TEST_F(StrictApi, ThrowingHandlerFailsAndDiscardsStagedOutputs) {
    proc_ssink_test_access t(ctx.get());
    hamr::TestResult r = t.call_a(i32(99));
    EXPECT_FALSE(r.ok());
    ASSERT_EQ(r.failures.size(), 1u);
    EXPECT_EQ(r.failures[0], "entry point threw: fixture failure");
    EXPECT_TRUE(t.failed());
    EXPECT_TRUE(t.captured_res().empty());  // the staged -1 was discarded, not released
    EXPECT_FALSE(t.staged_res());  // and not kept staged either
    hamr::TestResult again = t.call_e();
    EXPECT_FALSE(again.dispatched);
    ASSERT_EQ(again.failures.size(), 1u);
    EXPECT_NE(again.failures[0].find("not trusted"), std::string::npos);
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"a 99"}));  // the refused call ran nothing
    EXPECT_TRUE(t.captured_done().empty());
}

TEST_F(StrictApi, ObservationPoints) {
    proc_ssink_test_access t(ctx.get());
    std::vector<std::string> seen;
    t.pre = [&](proc_ssink &, const char *entry) {
        seen.push_back(std::string("pre ") + entry + " trace=" + std::to_string(fixture::trace.size()));
    };
    t.post = [&](proc_ssink &, const char *entry) {
        seen.push_back(std::string("post ") + entry + " trace=" + std::to_string(fixture::trace.size()));
    };
    ASSERT_TRUE(t.call_e().ok());
    EXPECT_EQ(seen, (std::vector<std::string>{"pre e trace=0", "post e trace=1"}));
}

// Pre: the inputs frozen, nothing staged.  Post: the outputs staged, the events still frozen, nothing released.
TEST_F(StrictApi, ObservationPlacement) {
    proc_ssink_test_access t(ctx.get());
    t.put_d(i32(5));
    std::vector<std::string> seen;
    t.pre = [&](proc_ssink &, const char *entry) {
        seen.push_back(std::string("pre ") + entry + " a=" + std::to_string(v(t.frozen_a())) + " d=" +
            std::to_string(v(t.frozen_d())) + " staged=" + std::to_string(v(t.staged_res())) + " captured=" +
            std::to_string(t.captured_res().size()));
    };
    t.post = [&](proc_ssink &, const char *entry) {
        seen.push_back(std::string("post ") + entry + " a=" + std::to_string(v(t.frozen_a())) + " staged=" +
            std::to_string(v(t.staged_res())) + " captured=" + std::to_string(t.captured_res().size()) +
            " done=" + std::to_string(t.staged_done().has_value()));
    };
    ASSERT_TRUE(t.call_a(i32(3)).ok());
    const std::string none = std::to_string(INT_MIN);
    EXPECT_EQ(seen, (std::vector<std::string>{
        "pre a a=3 d=5 staged=" + none + " captured=0",
        "post a a=3 staged=305 captured=0 done=0"}));
    EXPECT_EQ(v(t.get_res()), 305);  // released after post
    EXPECT_FALSE(t.frozen_a().has_value());  // consumed
    EXPECT_FALSE(t.staged_res().has_value());
}

// A put during a periodic dispatch's pre is not seen by it: the inputs were frozen before
TEST_F(StrictApi, PutDuringPreNotSeenByRunningPeriod) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(0));
    bool once = true;
    t.pre = [&](proc_psink &, const char *entry) {
        EXPECT_STREQ(entry, "timeTriggered");
        if (once) {
            once = false;
            t.put_r(i32(9));
        }
    };
    ASSERT_TRUE(t.call_timeTriggered().ok());
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"tick e=0 r=-1", "tick e=0 r=9"}));
}

// An entry point called from an observer is refused (its dispatch lock is held), not a deadlock
TEST_F(StrictApi, NestedCallRefused) {
    proc_ssink_test_access t(ctx.get());
    hamr::TestResult inner;
    inner.dispatched = true;
    t.post = [&](proc_ssink &, const char *) {
        t.post = nullptr;  // a one-shot observer reassigns itself
        t.put_e();
        inner = t.dispatch_e();
    };
    hamr::TestResult outer = t.call_e();
    EXPECT_TRUE(outer.dispatched);
    ASSERT_EQ(outer.failures.size(), 1u);
    EXPECT_NE(outer.failures[0].find("from inside an entry point"), std::string::npos);
    EXPECT_FALSE(inner.dispatched);
    ASSERT_EQ(inner.failures.size(), 1u);
    EXPECT_FALSE(t.failed());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"e"}));
    EXPECT_TRUE(t.call_e().ok());  // the next call dispatches as usual
}

// An observer's exception does not stop the entry point or fail the node: the call rethrows it at its end
TEST_F(StrictApi, ObserverExceptionRethrown) {
    proc_ssink_test_access t(ctx.get());
    t.pre = [&](proc_ssink &, const char *) { throw std::runtime_error("observer says no"); };
    try {
        t.call_e();
        ADD_FAILURE() << "no exception";
    } catch (const std::runtime_error &e) {
        EXPECT_STREQ(e.what(), "observer says no");
    }
    EXPECT_FALSE(t.failed());
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"e"}));
    EXPECT_EQ(t.captured_done().size(), 1u);  // the entry point completed and released
    t.pre = nullptr;
    EXPECT_TRUE(t.call_e().ok());
}

// A dispatch request does nothing in test mode: no thread runs the dispatch
TEST_F(StrictApi, NoSpawnInTestMode) {
    proc_ssink_test_access t(ctx.get());
    t.put_a(i32(4));
    std::this_thread::sleep_for(std::chrono::milliseconds(300));
    EXPECT_TRUE(fixture::trace.empty());
    EXPECT_TRUE(t.captured_res().empty());
    EXPECT_EQ(v(t.frozen_a()), INT_MIN);  // waiting, not frozen
    hamr::TestResult r = t.dispatch_a();
    EXPECT_TRUE(r.dispatched) << r.describe();  // the event was still waiting
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"a 4"}));
}

TEST_F(StrictApi, ArtDispatchRunsTriggersInArrivalOrder) {
    proc_ssink_test_access t(ctx.get());
    std::vector<std::string> entries;
    t.pre = [&](proc_ssink &, const char *entry) {
        // every waiting event frozen at once, before the first entry point
        entries.push_back(std::string(entry) + " a=" + std::to_string(v(t.frozen_a())) + " b=" + std::to_string(v(t.frozen_b())));
    };
    t.put_b(i32(7));
    t.put_a(i32(6));
    hamr::TestResult r = t.callArt();
    EXPECT_TRUE(r.ok()) << r.describe();
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"b 7", "a 6"}));
    EXPECT_EQ(entries, (std::vector<std::string>{"b a=6 b=7", "a a=6 b=7"}));
    ASSERT_EQ(t.captured_res().size(), 1u);  // one release
    EXPECT_EQ(v(t.get_res()), 600);  // the last write (a's, d seeded 0)
    EXPECT_EQ(t.captured_done().size(), 1u);
    EXPECT_FALSE(t.callArt().dispatched);   // both consumed
}

TEST_F(StrictApi, PeriodicEventSeenByOnePeriod) {
    proc_psink_test_access t(ctx.get());
    EXPECT_EQ(v(t.get_echo()), 100);  // initialization released
    t.put_d(i32(3));
    t.put_e();
    t.put_r(i32(4));
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(v(t.get_echo()), 403);
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(v(t.get_echo()), -97);  // r consumed; d persists
    EXPECT_EQ(fixture::trace, (std::vector<std::string>{"tick e=1 r=4", "tick e=0 r=-1"}));
}

TEST_F(StrictApi, AbsentEventGetIsComponentFailure) {
    proc_psink_test_access t(ctx.get());
    t.put_d(i32(77));
    hamr::TestResult r = t.call_timeTriggered();
    EXPECT_TRUE(r.dispatched);
    ASSERT_EQ(r.failures.size(), 1u);
    EXPECT_NE(r.failures[0].find("get_r"), std::string::npos);
    EXPECT_FALSE(t.failed());  // the state is still trusted: only an exception fails the node
    t.put_r(i32(1));
    EXPECT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(t.failures().size(), 1u);
}

TEST_F(StrictApi, ConcreteInputs) {
    proc_psink_test_access t(ctx.get());
    t.put_concrete_inputs(true, std::optional<I32>(i32(2)), i32(8));
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(v(t.get_echo()), 208);
    t.put_concrete_inputs(false, std::nullopt, i32(9));
    ASSERT_TRUE(t.call_timeTriggered().ok());
    EXPECT_EQ(v(t.get_echo()), -91);
}

TEST_F(StrictApi, TwoNodesOfOneTypeAndTwoTypes) {
    proc_ssink_test_access s1(ctx.get());
    proc_ssink_test_access s2(ctx.get());
    proc_psink_test_access p(ctx.get());
    EXPECT_NE(s1.node().get_name(), s2.node().get_name());
    const std::string pid = "_test_" + std::to_string(getpid()) + "_";
    EXPECT_NE(std::string(s1.node().get_name()).find(pid), std::string::npos) << s1.node().get_name();
    s1.put_d(i32(1));
    s2.put_d(i32(2));
    ASSERT_TRUE(s1.call_a(i32(1)).ok());
    ASSERT_TRUE(s2.call_a(i32(1)).ok());
    EXPECT_EQ(v(s1.get_res()), 101);
    EXPECT_EQ(v(s2.get_res()), 102);
    EXPECT_EQ(v(p.get_echo()), 100);
}

TEST_F(StrictApi, ThrowingConstructorRestoresGuard) {
    fixture::throwInInitialize = true;
    EXPECT_THROW(proc_ssink_test_access t(ctx.get()), std::runtime_error);
    fixture::throwInInitialize = false;
    proc_ssink_test_access t(ctx.get());  // the test-mode guard ended with the throw
    EXPECT_EQ(t.captured_done().size(), 1u);
}

TEST_F(StrictApi, ConcurrentConstructionRefused) {
    rclcpp::NodeOptions options;
    options.context(ctx.get());
    hamr::ConstructionGuard held("held_guard", options, true);
    // nested on this thread
    EXPECT_THROW(hamr::ConstructionGuard("nested", options, true), std::logic_error);
    // on another thread
    auto other = std::async(std::launch::async, [&]() {
        try {
            proc_ssink_test_access t(ctx.get());
            return std::string("constructed");
        } catch (const std::logic_error &e) {
            return std::string(e.what());
        }
    });
    EXPECT_NE(other.get().find("one at a time"), std::string::npos);
}

// Test API constructions on several threads are serialized, not refused
TEST_F(StrictApi, ParallelConstructionsSerialized) {
    std::vector<std::future<std::string>> workers;
    for (int w = 0; w < 4; w++) {
        workers.push_back(std::async(std::launch::async, [&]() {
            try {
                for (int i = 0; i < 10; i++) {
                    proc_ssink_test_access t(ctx.get());
                    if (t.captured_done().size() != 1u) {
                        return std::string("no initialization release");
                    }
                }
                return std::string("ok");
            } catch (const std::exception &e) {
                return std::string(e.what());
            }
        }));
    }
    for (auto &w : workers) {
        EXPECT_EQ(w.get(), "ok");
    }
}

TEST_F(StrictApi, GuardIsForOneNode) {
    rclcpp::NodeOptions options;
    options.context(ctx.get());
    hamr::ConstructionGuard guard("one_node", options, false);
    auto first = std::make_shared<proc_psink>();
    EXPECT_EQ(std::string(first->get_name()), "one_node");
    EXPECT_THROW(std::make_shared<proc_psink>(), std::logic_error);
}

TEST_F(StrictApi, DefaultContextUntouched) {
    proc_ssink_test_access t(ctx.get());
    EXPECT_FALSE(rclcpp::contexts::get_global_default_context()->is_valid());
    EXPECT_EQ(t.node().get_node_base_interface()->get_context(), ctx.get());
}

// Nothing is published by a test-mode node, even once a production node exists and its guard has ended;
// the production node (a non-test guard: name and context only) publishes.
TEST_F(StrictApi, TestModeLatchedAndNothingPublished) {
    proc_ssink_test_access t(ctx.get());
    std::shared_ptr<proc_ssink> production;
    {
        rclcpp::NodeOptions options;
        options.context(ctx.get());
        hamr::ConstructionGuard guard("production_ssink", options, false);
        production = std::make_shared<proc_ssink>();
    }
    rclcpp::NodeOptions listenerOptions;
    listenerOptions.context(ctx.get());
    auto listener = std::make_shared<rclcpp::Node>("listener", listenerOptions);
    std::atomic<int> received{0};
    std::atomic<int> receivedRes{0};
    auto sub = listener->create_subscription<Empty>("proc_ssink_done", 10, [&](Empty::SharedPtr) { ++received; });
    auto subR1 = listener->create_subscription<I32>("proc_psink_r", 10, [&](I32::SharedPtr) { ++receivedRes; });
    auto subR2 = listener->create_subscription<I32>("proc_monitor_r", 10, [&](I32::SharedPtr) { ++receivedRes; });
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
    // the test node: its initialization release and a dispatch are captured, not published
    ASSERT_TRUE(t.call_e().ok());
    EXPECT_EQ(t.captured_done().size(), 1u);
    // wait for discovery of the production node's publisher, then let it release
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while (sub->get_publisher_count() < 2 && std::chrono::steady_clock::now() < deadline) {
        spinFor(std::chrono::milliseconds(50));
    }
    ASSERT_GE(sub->get_publisher_count(), 2u);  // both nodes have a publisher on the topic
    const auto deadlineR = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while ((subR1->get_publisher_count() < 2 || subR2->get_publisher_count() < 2) &&
           std::chrono::steady_clock::now() < deadlineR) {
        spinFor(std::chrono::milliseconds(50));
    }
    ASSERT_GE(subR1->get_publisher_count(), 2u);
    ASSERT_GE(subR2->get_publisher_count(), 2u);
    ASSERT_TRUE(t.call_e().ok());  // test mode: captured
    t.put_d(i32(1));
    ASSERT_TRUE(t.call_a(i32(2)).ok());  // res, fanned out to two topics in production: captured once
    EXPECT_EQ(t.captured_res().size(), 1u);
    spinFor(std::chrono::milliseconds(500));
    EXPECT_EQ(received.load(), 0);
    EXPECT_EQ(receivedRes.load(), 0);
    const auto deadline1 = std::chrono::steady_clock::now() + std::chrono::seconds(10);
    while (production->count_subscribers("proc_ssink_done") < 1 && std::chrono::steady_clock::now() < deadline1) {
        spinFor(std::chrono::milliseconds(50));
    }
    spinFor(std::chrono::milliseconds(200));
    production->completeInitialization();  // production: published
    const auto deadline2 = std::chrono::steady_clock::now() + std::chrono::seconds(5);
    while (received.load() == 0 && std::chrono::steady_clock::now() < deadline2) {
        spinFor(std::chrono::milliseconds(20));
    }
    EXPECT_EQ(received.load(), 1);
    EXPECT_TRUE(t.captured_done().empty());  // the production release reached no test capture
    EXPECT_EQ(t.captured_res().size(), 1u);  // call_a's, still
}

// The cost of constructing a node in test mode (milestone 3 constructs one per trial)
TEST_F(StrictApi, ConstructionCost) {
    const int n = 200;
    const auto start = std::chrono::steady_clock::now();
    for (int i = 0; i < n; i++) {
        proc_ssink_test_access t(ctx.get());
    }
    const auto us = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - start).count();
    std::cout << "CONSTRUCTION_COST proc_ssink " << (us / n) << " us per node (" << n << " nodes)" << std::endl;
    SUCCEED();
}

// No timer fires in test mode, even when an executor spins the node
TEST_F(StrictApi, NoTimerInTestMode) {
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
    EXPECT_EQ(t.captured_echo().size(), 1u);  // initialization's only
}
