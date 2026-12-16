// Dispatch tests for HAMR's generated lax C++ Hybrid nodes (doc/HybridDispatch-design.md, step 1).
//
// Runs against a built workspace generated from the Ros2/hybrid-dispatch model; build and run it with
// hybrid_dispatch_test.sh.  The generated base class of the Hybrid node is used as is, under a subclass
// whose entry points the tests supply, so what is tested is the generated dispatch code, the executor
// the generated runner uses, and the middleware -- not user code.  Situations are forced by holding an
// entry point open until the test has set them up, rather than by waiting for an interleaving.

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <functional>
#include <mutex>
#include <thread>
#include <vector>

#include "hybrid_dispatch_cpp_pkg/base_headers/proc_ctrl_base_src.hpp"

using namespace std::chrono_literals;
using Int = hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32;
using Empty = hybrid_dispatch_cpp_pkg_interfaces::msg::Empty;
using Clock = std::chrono::steady_clock;

static constexpr auto PERIOD = 20ms;  // ctrl's Period in the model

static int failures = 0;
#define CHECK(cond, ...) \
    do { if (!(cond)) { failures++; std::printf("  FAILED %s:%d: ", __FILE__, __LINE__); std::printf(__VA_ARGS__); std::printf("\n"); } } while (0)

class Node : public proc_ctrl_base
{
public:
    std::function<void(int)> on_press = [](int) {};
    std::function<void()> on_stop = [] {}, on_tick = [] {};
    std::atomic<int> active{0}, overlaps{0}, presses{0}, stops{0}, ticks{0};

    Node() { init_speed(Int()); }
    int speed() { return get_speed()->data; }

private:
    struct Dispatch
    {
        Node & n;
        explicit Dispatch(Node & n) : n(n) { if (n.active++ != 0) { n.overlaps++; } }
        ~Dispatch() { n.active--; }
    };
    void handle_press(const Int::SharedPtr msg) override { Dispatch d(*this); on_press(msg->data); presses++; }
    void handle_stop() override { Dispatch d(*this); on_stop(); stops++; }
    void timeTriggered() override { Dispatch d(*this); on_tick(); ticks++; }
};

template <class P> static bool wait(P p, std::chrono::milliseconds limit = 5000ms)
{
    const auto end = Clock::now() + limit;
    while (Clock::now() < end) { if (p()) { return true; } std::this_thread::sleep_for(200us); }
    return p();
}

// A node spinning on the runner's kind of executor, and publishers for its inputs
struct Rig
{
    std::shared_ptr<Node> node = std::make_shared<Node>();
    rclcpp::Node::SharedPtr peer = std::make_shared<rclcpp::Node>("hybrid_test_peer");
    std::vector<rclcpp::Publisher<Int>::SharedPtr> press;  // one per topic the port subscribes to
    rclcpp::Publisher<Int>::SharedPtr speed;
    rclcpp::Publisher<Empty>::SharedPtr stop;
    rclcpp::executors::EXECUTOR executor;  // the generated runner's, see hybrid_dispatch_test.sh
    std::thread spinner;

    explicit Rig(std::function<void(Node &)> setup = [](Node &) {})
    {
        setup(*node);
        for (const auto & t : topics("Integer32", "press")) { press.push_back(peer->create_publisher<Int>(t, 10)); }
        speed = peer->create_publisher<Int>(topics("Integer32", "speed").at(0), 10);
        stop = peer->create_publisher<Empty>(topics("Empty", "stop").at(0), 10);
        executor.add_node(node);
        spinner = std::thread([this] { executor.spin(); });
        const bool matched = wait([&] {
            for (auto & p : press) { if (p->get_subscription_count() == 0) { return false; } }
            return speed->get_subscription_count() > 0 && stop->get_subscription_count() > 0;
        });
        CHECK(matched, "the node's subscriptions were not discovered");
        std::this_thread::sleep_for(50ms);
    }
    ~Rig() { executor.cancel(); spinner.join(); }

    // the topics the node subscribes to whose name mentions the port
    std::vector<std::string> topics(const std::string & type, const std::string & port)
    {
        std::vector<std::string> r;
        wait([&] {
            r.clear();
            for (const auto & [name, types] : node->get_node_graph_interface()->get_subscriber_names_and_types_by_node("proc_ctrl", "/")) {
                if (types.at(0).find(type) != std::string::npos && name.find(port) != std::string::npos) { r.push_back(name); }
            }
            return !r.empty();
        });
        if (r.empty()) { std::printf("  no subscription for %s\n", port.c_str()); std::exit(2); }
        return r;
    }
    static Int i(int v) { Int m; m.data = v; return m; }
};

// Holds an entry point open once, until released
struct Gate
{
    std::atomic<bool> armed{false}, entered{false}, open{false};
    void pass() { if (armed.exchange(false)) { entered = true; wait([&] { return open.load(); }, 10000ms); } }
    void hold() { open = false; entered = false; armed = true; }
};

static void test(const char * name, std::function<void()> f)
{
    const int before = failures;
    std::printf("%s\n", name);
    f();
    std::printf("  %s\n", failures == before ? "ok" : "FAILED");
}

int main(int argc, char ** argv)
{
    rclcpp::init(argc, argv);

    test("dispatches of every cause never overlap (R2)", [] {
        auto slow = [] { std::this_thread::sleep_for(3ms); };
        Rig r([&](Node & n) { n.on_press = [=](int) { slow(); }; n.on_stop = slow; n.on_tick = slow; });
        for (int k = 0; k < 300; k++) {
            for (auto & p : r.press) { p->publish(Rig::i(k)); }
            r.stop->publish(Empty());
            // keeps the node busy most of the time but not overloaded, which would starve a port
            std::this_thread::sleep_for(15ms);
        }
        CHECK(r.node->overlaps == 0, "%d overlapping dispatches", r.node->overlaps.load());
        CHECK(r.node->presses > 50 && r.node->stops > 50 && r.node->ticks > 10, "too few dispatches to tell: %d, %d, %d",
            r.node->presses.load(), r.node->stops.load(), r.node->ticks.load());
    });

    test("a data port does not change during a dispatch, and is up to date in the next (R5)", [] {
        Gate g;
        std::atomic<int> before{-1}, after{-1}, later{-1};
        Rig r([&](Node & n) {
            n.on_tick = [&] { if (g.armed) { before = n.speed(); g.pass(); after = n.speed(); } else if (after != -1) { later = n.speed(); } };
        });
        r.speed->publish(Rig::i(1));
        CHECK(wait([&] { return r.node->speed() == 1; }), "the first value did not arrive");
        g.hold();
        CHECK(wait([&] { return g.entered.load(); }), "no tick");
        r.speed->publish(Rig::i(2));
        std::this_thread::sleep_for(100ms);
        CHECK(r.node->speed() == 1, "the port changed to %d while a dispatch ran", r.node->speed());
        g.open = true;
        CHECK(wait([&] { return later == 2; }), "a later tick read %d, not 2", later.load());
        CHECK(before == 1 && after == 1, "one dispatch read %d and then %d", before.load(), after.load());
    });

    test("an event that arrives during a tick waits, and gets its own dispatch (R1, R3)", [] {
        Gate g;
        std::atomic<int> got{-1};
        Rig r([&](Node & n) { n.on_tick = [&] { g.pass(); }; n.on_press = [&](int v) { got = v; }; });
        g.hold();
        CHECK(wait([&] { return g.entered.load(); }), "no tick");
        r.press[0]->publish(Rig::i(7));
        r.stop->publish(Empty());
        std::this_thread::sleep_for(100ms);
        CHECK(r.node->presses == 0 && r.node->stops == 0, "a handler ran during the tick");
        g.open = true;
        CHECK(wait([&] { return r.node->presses == 1 && r.node->stops == 1; }), "handlers ran %d and %d times, not once each",
            r.node->presses.load(), r.node->stops.load());
        CHECK(got == 7, "the handler got %d", got.load());
    });

    test("periods missed during a long dispatch collapse (R7)", [] {
        Gate g;
        std::mutex m;  // guards when
        std::vector<Clock::time_point> when;
        Rig r([&](Node & n) {
            n.on_press = [&](int) { g.pass(); };
            n.on_tick = [&] { std::lock_guard<std::mutex> l(m); when.push_back(Clock::now()); };
        });
        // the timer's phase, from the ten ticks least late; it does not change when ticks are missed
        auto ticks = [&] { std::lock_guard<std::mutex> l(m); return when; };
        CHECK(wait([&] { return ticks().size() >= 10; }), "no ticks");
        const auto first = ticks();
        auto phase = first[0];
        for (size_t i = 0; i < first.size(); i++) { phase = std::min(phase, first[i] - static_cast<int>(i) * PERIOD); }
        int rounds = 0;
        for (int attempt = 0; attempt < 50 && rounds < 5; attempt++) {
            g.hold();
            r.press[0]->publish(Rig::i(0));
            CHECK(wait([&] { return g.entered.load(); }), "no press");
            const size_t t0 = ticks().size();
            // end the handler halfway between two phase points, so that a second tick at once can only be a missed one
            std::this_thread::sleep_until(phase + ((Clock::now() - phase) / PERIOD + 11) * PERIOD + PERIOD / 2);
            const size_t during = ticks().size() - t0;
            const auto end = Clock::now();
            g.open = true;
            std::this_thread::sleep_for(6 * PERIOD);
            CHECK(during == 0, "%zu ticks ran during the handler", during);
            const auto next = phase + ((end - phase) / PERIOD + 1) * PERIOD;  // phase point
            if (next - end < PERIOD / 4 || next - end > 3 * PERIOD / 4) { continue; }  // this thread woke up late
            const auto all = ticks();
            size_t early = 0, n = 0;
            for (size_t i = t0; i < all.size(); i++) { early += all[i] < next - 2ms; n += all[i] < end + 5 * PERIOD; }
            // no tick at once: the node may have been held up.  One that always leaves it out never gets five rounds
            if (early == 0) { continue; }
            rounds++;
            CHECK(early == 1, "%zu ticks before the timer's next phase point, not 1", early);
            CHECK(n >= 4 && n <= 6, "%zu ticks in the 5 periods after missing 10, not 6", n);
        }
        CHECK(rounds == 5, "in only %d rounds did one tick follow the handler at once", rounds);
    });

    test("ticks come every period", [] {
        Rig r;
        const int before = r.node->ticks;
        const auto t0 = Clock::now();
        std::this_thread::sleep_for(100 * PERIOD);
        const double periods = std::chrono::duration<double>(Clock::now() - t0) / PERIOD;
        CHECK(std::abs(r.node->ticks - before - periods) <= 5, "%d ticks in %.1f periods", r.node->ticks - before, periods);
    });

    test("messages on one subscription are handled in order", [] {
        std::atomic<int> last{-1}, disorder{0};
        Rig r([&](Node & n) { n.on_press = [&](int v) { if (v <= last) { disorder++; } last = v; }; });
        for (int k = 0; k < 3000; k++) { r.press[0]->publish(Rig::i(k)); std::this_thread::sleep_for(300us); }
        CHECK(wait([&] { return last == 2999; }), "the last message was not handled");
        CHECK(disorder == 0, "%d messages out of order", disorder.load());
        CHECK(r.node->presses > 1000, "only %d handled", r.node->presses.load());
    });

    test("one message waits per subscribed topic, and a newer one replaces it", [] {
        Gate g;
        std::vector<int> got;
        std::mutex m;  // guards got
        Rig r([&](Node & n) { n.on_tick = [&] { g.pass(); }; n.on_press = [&](int v) { std::lock_guard<std::mutex> l(m); got.push_back(v); }; });
        std::printf("  (%zu topic(s))\n", r.press.size());
        g.hold();
        CHECK(wait([&] { return g.entered.load(); }), "no tick");
        for (size_t t = 0; t < r.press.size(); t++) {
            for (int k = 1; k <= 3; k++) { r.press[t]->publish(Rig::i(static_cast<int>(10 * t) + k)); }
        }
        std::this_thread::sleep_for(100ms);
        g.open = true;
        std::this_thread::sleep_for(200ms);
        std::lock_guard<std::mutex> l(m);
        std::vector<int> last;  // the last message of each topic
        for (size_t t = 0; t < r.press.size(); t++) { last.push_back(static_cast<int>(10 * t) + 3); }
        std::sort(got.begin(), got.end());
        CHECK(got == last, "%zu handled, not the last message of each of %zu topics", got.size(), last.size());
        for (int v : got) { std::printf("  (handled %d)\n", v); }
    });

    // A busy machine can hold the node up for a period, and then a message is rightly replaced by the next.
    // So one sweep of three without a loss will do: a node that samples its inputs on the timer would lose
    // several in a hundred in every one.
    test("one message per period is never lost, whatever its phase against the timer", [] {
        const int n = 1200;  // 20.05 ms apart: the phase sweeps the period three times
        int handled = 0;
        for (int attempt = 0; attempt < 3 && handled != n; attempt++) {
            Rig r;
            auto next = Clock::now();
            for (int k = 0; k < n; k++) {
                r.press[0]->publish(Rig::i(k));
                next = std::max(next, Clock::now() - 1ms) + 20050us;  // after a stall, do not send two at once
                std::this_thread::sleep_until(next);
            }
            wait([&] { return r.node->presses == n; }, 1000ms);
            handled = r.node->presses;
            std::printf("  (%d of %d)\n", handled, n);
        }
        CHECK(handled == n, "every sweep lost messages, the last %d", n - handled);
    });

    rclcpp::shutdown();
    std::printf("%s\n", failures == 0 ? "PASS" : "FAIL");
    return failures == 0 ? 0 : 1;
}
