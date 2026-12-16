#!/usr/bin/env bash
# Builds and runs hybrid_dispatch_test.cpp against a workspace generated from the Ros2/hybrid-dispatch
# model in lax C++ mode, then checks that the generated Hybrid node exits cleanly when stopped while
# messages arrive.  The workspace must be built and sourced.
# Usage: hybrid_dispatch_test.sh <workspace>
#   HYBRID_TEST_MUTATE=reentrant  the node with a Reentrant group on a multi-threaded executor
#   HYBRID_TEST_MUTATE=mutex      the timer in a group of its own and a mutex in every callback, as strict
#                                 nodes do it
#   HYBRID_TEST_MUTATE=dropped    a tick more than a period late is left out.  The test must fail with each.
set -eo pipefail
ws=$(cd "$1" && pwd); tools=$(cd "$(dirname "$0")" && pwd)
pkg=$ws/src/hybrid_dispatch_cpp_pkg
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
export ROS_DOMAIN_ID=${ROS_DOMAIN_ID:-87}
export ROS_AUTOMATIC_DISCOVERY_RANGE=LOCALHOST  # another run on the same network must not be heard

# a tick must have no way to read an event: no getter, and no holder that keeps one
if grep -nE 'get_(press|stop)|(press|stop)_msg_holder' "$pkg"/include/hybrid_dispatch_cpp_pkg/base_headers/proc_ctrl_base_src.hpp; then
  echo "the Hybrid node's base class gives access to an event port"; exit 1
fi

# the test spins the node as the generated main() does
executor=$(sed -n 's/.*rclcpp::executors::\([A-Za-z]*\)().*/\1/p' "$pkg/src/base_code/proc_ctrl_runner.cpp")
[ "$executor" = SingleThreadedExecutor ] || { echo "the Hybrid node runs on '$executor'"; exit 1; }

cp "$pkg/src/base_code/proc_ctrl_base_src.cpp" "$tmp/base.cpp"
case "${HYBRID_TEST_MUTATE:-}" in
  "") ;;
  reentrant) executor=MultiThreadedExecutor; sed -i 's/CallbackGroupType::MutuallyExclusive/CallbackGroupType::Reentrant/' "$tmp/base.cpp" ;;
  mutex)
    executor=MultiThreadedExecutor
    python3 - "$tmp/base.cpp" <<'PY'
import re, sys
s = open(sys.argv[1]).read()
s = s.replace('\nproc_ctrl_base::proc_ctrl_base()', '\n#include <mutex>\nstatic std::mutex dispatch;\n\nproc_ctrl_base::proc_ctrl_base()', 1)
s, n = re.subn(r'create_subscription<([\w:]+)>\((.*?)std::bind\(&proc_ctrl_base::(\w+), this, std::placeholders::_1\)',
               r'create_subscription<\1>(\2[this](const \1::SharedPtr m) { std::lock_guard<std::mutex> l(dispatch); \3(m); }', s, flags=re.S)
assert n >= 3 and 'placeholders::_1' not in s
s, n = re.subn(r'(periodTimer_ = .*?)std::bind\(&proc_ctrl_base::timeTriggered, this\), cb_group_',
               # the node keeps only a weak reference to a group
               r'static rclcpp::CallbackGroup::SharedPtr timer_group;\n    timer_group = this->create_callback_group(rclcpp::CallbackGroupType::MutuallyExclusive);\n'
               r'    \1[this] { std::lock_guard<std::mutex> l(dispatch); timeTriggered(); }, timer_group', s, flags=re.S)
assert n == 1
open(sys.argv[1], 'w').write(s)
PY
    ;;
  dropped)
    python3 - "$tmp/base.cpp" <<'PY'
import re, sys
s = open(sys.argv[1]).read()
s, n = re.subn(r'std::bind\(&proc_ctrl_base::timeTriggered, this\), cb_group_',
               '[this] { static auto last = std::chrono::steady_clock::now(); const auto t = std::chrono::steady_clock::now(); '
               'const bool late = t - last > std::chrono::milliseconds(40); last = t; if (!late) { timeTriggered(); } }, cb_group_', s)
assert n == 1
open(sys.argv[1], 'w').write(s)
PY
    ;;
  *) echo "unknown mutation"; exit 2 ;;
esac
cat > "$tmp/CMakeLists.txt" <<CMAKE
cmake_minimum_required(VERSION 3.8)
project(hybrid_dispatch_test)
set(CMAKE_CXX_STANDARD 17)
find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(hybrid_dispatch_cpp_pkg_interfaces REQUIRED)
add_executable(t $tools/hybrid_dispatch_test.cpp base.cpp)
target_compile_definitions(t PRIVATE EXECUTOR=$executor)
target_include_directories(t PRIVATE $pkg/include)
ament_target_dependencies(t rclcpp hybrid_dispatch_cpp_pkg_interfaces)
CMAKE
(cmake -S "$tmp" -B "$tmp/b" && cmake --build "$tmp/b") > "$tmp/build.log" 2>&1 || { tail -40 "$tmp/build.log"; exit 1; }
"$tmp/b/t"

# stopped while its inputs keep coming, the generated executable ends by itself with status 0
"$ws/install/hybrid_dispatch_cpp_pkg/lib/hybrid_dispatch_cpp_pkg/proc_ctrl_exe" > "$tmp/node.log" 2>&1 & node=$!
for n in left right; do
  "$ws/install/hybrid_dispatch_cpp_pkg/lib/hybrid_dispatch_cpp_pkg/proc_${n}_exe" > /dev/null 2>&1 & peers="${peers:-} $!"
done
sleep 4
kill -INT $node
for _ in $(seq 50); do kill -0 $node 2> /dev/null || break; sleep 0.1; done
if kill -0 $node 2> /dev/null; then kill -KILL $node $peers; echo "the node did not stop"; exit 1; fi
status=0; wait $node || status=$?
kill $peers 2> /dev/null || true; wait $peers 2> /dev/null || true
grep -q 'Received press' "$tmp/node.log" || { echo "the node handled no message"; exit 1; }
[ $status -eq 0 ] || { echo "the node ended with status $status"; tail -5 "$tmp/node.log"; exit 1; }
echo "clean stop while messages arrive: ok"
