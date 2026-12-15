#!/usr/bin/env bash
# Builds and runs hybrid_dispatch_test.cpp against a workspace generated from the Ros2/hybrid-dispatch
# model in lax C++ mode, then checks that the generated Hybrid node exits cleanly when stopped while
# messages arrive.  The workspace must be built and sourced.
# Usage: hybrid_dispatch_test.sh <workspace>
#   HYBRID_TEST_MUTATE=1  compile the node with a Reentrant group instead; the test must then fail
set -eo pipefail
ws=$(cd "$1" && pwd); tools=$(cd "$(dirname "$0")" && pwd)
pkg=$ws/src/hybrid_dispatch_cpp_pkg
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
export ROS_DOMAIN_ID=${ROS_DOMAIN_ID:-87}

# a tick must have no way to read an event: no getter, and no holder that keeps one
if grep -nE 'get_(press|stop)|(press|stop)_msg_holder' "$pkg"/include/hybrid_dispatch_cpp_pkg/base_headers/proc_ctrl_base_src.hpp; then
  echo "the Hybrid node's base class gives access to an event port"; exit 1
fi

cp "$pkg/src/base_code/proc_ctrl_base_src.cpp" "$tmp/base.cpp"
[ -z "${HYBRID_TEST_MUTATE:-}" ] || sed -i 's/CallbackGroupType::MutuallyExclusive/CallbackGroupType::Reentrant/' "$tmp/base.cpp"
cat > "$tmp/CMakeLists.txt" <<CMAKE
cmake_minimum_required(VERSION 3.8)
project(hybrid_dispatch_test)
set(CMAKE_CXX_STANDARD 17)
find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(hybrid_dispatch_cpp_pkg_interfaces REQUIRED)
add_executable(t $tools/hybrid_dispatch_test.cpp base.cpp)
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
