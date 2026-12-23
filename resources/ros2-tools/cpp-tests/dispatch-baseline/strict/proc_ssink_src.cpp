// Milestone 2 fixture (strict sporadic sink): a, b (event data), e (event) are dispatch triggers; d is data
#include "dispatch_baseline_cpp_pkg/user_headers/proc_ssink_src.hpp"
#include "fixture_control.hpp"
#include <stdexcept>

using I32 = dispatch_baseline_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

void proc_ssink::initialize()
{
    if (fixture::throwInInitialize) {
        throw std::runtime_error("initialize failure");
    }
    put_done();
}

void proc_ssink::handle_a(const I32 msg)
{
    fixture::trace.push_back("a " + std::to_string(msg.data));
    put_res(i32(-1));  // staged, then replaced or discarded
    if (msg.data == 99) {
        throw std::runtime_error("fixture failure");
    }
    put_res(i32(msg.data * 100 + get_d().data));
}

void proc_ssink::handle_b(const I32 msg)
{
    fixture::trace.push_back("b " + std::to_string(msg.data));
    put_res(i32(msg.data));             // strict staging keeps only the last write
    put_res(i32(msg.data * 100 + get_d().data));
    put_done();
}

void proc_ssink::handle_e()
{
    fixture::trace.push_back("e");
    put_done();
}
