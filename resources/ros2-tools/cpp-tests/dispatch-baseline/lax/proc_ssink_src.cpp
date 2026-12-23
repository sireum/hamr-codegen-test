// Milestone 2 fixture (lax sporadic sink): a, b (event data), e (event) run their handlers at once; d is data
#include "dispatch_baseline_cpp_pkg/user_headers/proc_ssink_src.hpp"
#include "fixture_control.hpp"

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

void proc_ssink::initialize()
{
    put_done();
}

void proc_ssink::handle_a(const I32::SharedPtr msg)
{
    fixture::trace.push_back("a " + std::to_string(msg->data));
    put_res(i32(msg->data * 100 + (get_d() ? get_d()->data : -7)));
}

void proc_ssink::handle_b(const I32::SharedPtr msg)
{
    fixture::trace.push_back("b " + std::to_string(msg->data));
    put_res(i32(msg->data));
}

void proc_ssink::handle_e()
{
    fixture::trace.push_back("e");
    put_done();
}
