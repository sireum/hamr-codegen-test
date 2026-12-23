// Milestone 2 fixture: knobs the tests turn (the user code is the node's, so the tests reach it through globals)
#pragma once
#include <string>
#include <vector>
namespace fixture {
inline bool throwInInitialize = false;      // proc_ssink::initialize throws
inline std::vector<std::string> trace;      // what the handlers did, in order
}
