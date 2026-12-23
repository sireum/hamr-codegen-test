// Milestone 2 fixture (urgency, Dispatch_Trigger => (in1_urgencyMin, in2)): in3_urgencyMax is not a trigger
#include "urgency_cpp_pkg/user_headers/p_consumer_dispatch_trigger_1_2x_src.hpp"
#include <string>
#include <vector>

namespace fixture {
std::vector<std::string> trace;
}

void p_consumer_dispatch_trigger_1_2x::initialize()
{
}

void p_consumer_dispatch_trigger_1_2x::handle_in1_urgencyMin()
{
    fixture::trace.push_back(std::string("in1 has_in3=") + (has_in3_urgencyMax() ? "yes" : "no"));
    put_out1();
}

void p_consumer_dispatch_trigger_1_2x::handle_in2()
{
    fixture::trace.push_back(std::string("in2 has_in3=") + (has_in3_urgencyMax() ? "yes" : "no"));
    put_out2();
}

void p_consumer_dispatch_trigger_1_2x::handle_in3_urgencyMax()
{
    fixture::trace.push_back("in3");  // never: not a dispatch trigger
    put_out3();
}
