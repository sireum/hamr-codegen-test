// Milestone 2 fixture: knobs the tests turn (the user code is the node's, so the tests reach it through globals)
#pragma once
#include <functional>
#include <string>
#include <vector>
namespace fixture {
inline std::vector<std::string> trace;       // what the handlers did, in order
inline std::function<void()> reenter;        // called at the end of a lax tick
}
