// Milestone 2 fixture (trigger-data, Dispatch_Trigger => (trig)): extra (event data) is not a trigger; level is data
#include "trigger_data_cpp_pkg/user_headers/p_consumer_src.hpp"
#include <string>
#include <vector>

namespace fixture {
std::vector<std::string> trace;
}

using I32 = trigger_data_cpp_pkg_interfaces::msg::Integer32;

static I32 i32(int x) { I32 m; m.data = x; return m; }

void p_consumer::initialize()
{
    init_level(i32(1));
}

void p_consumer::handle_trig(const I32 msg)
{
    const int extra = has_extra() ? get_extra().data : -1;
    const int level = get_level().data;
    fixture::trace.push_back("trig " + std::to_string(msg.data) + " extra=" + std::to_string(extra) +
        " level=" + std::to_string(level));
    put_res(i32(msg.data * 10000 + extra * 100 + level));
}

void p_consumer::handle_extra(const I32 msg)
{
    fixture::trace.push_back("extra handler " + std::to_string(msg.data));  // never: not a trigger
}
