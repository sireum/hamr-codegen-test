#!/usr/bin/env bash
# After regeneration has declared methods that a node's user file does not define yet, the workspace must
# fail to link, naming the node, and build once they are defined.  Works on a copy.
# Usage: undefined_methods_build.sh <workspace> <node> <user file, relative> <definition>...
set -eo pipefail
ws=$1; node=$2; user=$3; shift 3
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
cp -r "$ws/src" "$tmp/src"; cd "$tmp"
if colcon build --base-paths src --cmake-args -DCMAKE_CXX_FLAGS=-w > before.log 2>&1; then
  echo "the workspace builds although $node lacks: $*"; exit 1
fi
grep -q "undefined reference to .*$node" before.log || { echo "it failed for another reason:"; tail -30 before.log; exit 1; }
printf '%s\n' "$@" >> "$user"
colcon build --base-paths src --cmake-args -DCMAKE_CXX_FLAGS=-w > after.log 2>&1 || { echo "it does not build with the methods defined:"; tail -30 after.log; exit 1; }
echo "$node: fails to link without the new methods, builds with them"
