// Milestone 2 fixture (strict periodic sink): e (event), r (event data), d (data); echo out
#include "dispatch_baseline_cpp_pkg/user_headers/proc_psink_src.hpp"
#include "fixture_control.hpp"

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

void proc_psink::initialize()
{
    put_echo(i32(100));
}

void proc_psink::timeTriggered()
{
    const int d = get_d().data;
    if (d == 77) {
        get_r();  // unchecked: a component failure when no r arrived
    }
    const int r = has_r() ? get_r().data : -1;
    fixture::trace.push_back(std::string("tick e=") + (has_e() ? "1" : "0") + " r=" + std::to_string(r));
    put_echo(i32(r * 100 + d));
}
