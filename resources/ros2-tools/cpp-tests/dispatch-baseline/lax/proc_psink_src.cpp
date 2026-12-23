// Milestone 2 fixture (lax periodic sink): e (event), r (event data), d (data); echo out
#include "dispatch_baseline_cpp_pkg/user_headers/proc_psink_src.hpp"
#include "fixture_control.hpp"
#include <stdexcept>

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

void proc_psink::initialize()
{
    put_echo(i32(100));
    put_echo(i32(101));  // lax: each put_ reaches the sink at once
}

void proc_psink::timeTriggered()
{
    const int d = get_d() ? get_d()->data : -7;
    const int r = get_r() ? get_r()->data : -1;
    fixture::trace.push_back(std::string("tick e=") + (get_e() ? "1" : "0") + " r=" + std::to_string(r));
    put_echo(i32(r * 100 + d));
    if (d == 99) {
        throw std::runtime_error("lax fixture failure");
    }
    if (fixture::reenter) {
        // a copy, so the callback may reset fixture::reenter while it runs
        std::function<void()> f = fixture::reenter;
        f();
    }
}
