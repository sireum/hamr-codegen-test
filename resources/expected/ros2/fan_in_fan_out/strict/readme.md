<!-- This file will not be overwritten if HAMR codegen is rerun -->

# fan_in_fan_out_system — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `fanIn_producer1_exe` | `fan_in_fan_out_system_cpp_pkg` | Periodic |
| `fanIn_producer2_exe` | `fan_in_fan_out_system_cpp_pkg` | Periodic |
| `fanIn_consumer_exe` | `fan_in_fan_out_system_cpp_pkg` | Sporadic |
| `fanOut_producer_exe` | `fan_in_fan_out_system_cpp_pkg` | Periodic |
| `fanOut_consumer1_exe` | `fan_in_fan_out_system_cpp_pkg` | Sporadic |
| `fanOut_consumer2_exe` | `fan_in_fan_out_system_cpp_pkg` | Sporadic |

## Quick Start

| Target | Description |
|---|---|
| `make build` | Build the ROS2 packages |
| `make launch` | Build, then bring the system up with `ros2 launch` (Python launch file) |
| `make launch-py` | Same as `make launch` |
| `make launch-xml` | Build, then bring the system up using the XML launch file instead |
| `make` | Build and launch all nodes in separate terminals |
| `make run` | Same as `make` |
| `make stop` | Kill all running nodes |
| `make clean` | Remove build artifacts |

`make launch` and `make run` are alternatives: the launch targets start everything from
one launch file in the foreground, `run` opens a terminal per node.  Set launch
arguments with `LAUNCH_ARGS`:

```bash
make launch LAUNCH_ARGS="log_file:=run1.txt"
```

## Application Code

Each node's behavior goes in its user file, which codegen creates once and never
overwrites:

| Node | User code |
|---|---|
| `fanIn_producer1` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanIn_producer1_src.cpp` |
| `fanIn_producer2` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanIn_producer2_src.cpp` |
| `fanIn_consumer` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanIn_consumer_src.cpp` |
| `fanOut_producer` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanOut_producer_src.cpp` |
| `fanOut_consumer1` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanOut_consumer1_src.cpp` |
| `fanOut_consumer2` | `src/fan_in_fan_out_system_cpp_pkg/src/user_code/fanOut_consumer2_src.cpp` |

- Each rclcpp node's class is declared in
  `src/fan_in_fan_out_system_cpp_pkg/include/fan_in_fan_out_system_cpp_pkg/user_headers/<node>_src.hpp`.  Regenerating
  rewrites that header except the block between its markers, where your own declarations
  (fields, helper methods) go.
- Everything under `base_code/` and `base_headers/` -- the base classes, which hold the ports and
  the dispatch, and the runners -- is regenerated on every run: do not edit it.
- What a node package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`) and `CMakeLists.txt` (`find_package`, extra sources and
  libraries); codegen preserves those blocks.

## Manual Steps

The Makefile targets automate the following steps.

### Build

```bash
source /opt/ros/$ROS_DISTRO/setup.bash
colcon build
source install/setup.bash
```

### Run

Each terminal requires:

```bash
source /opt/ros/$ROS_DISTRO/setup.bash && source install/setup.bash
```

```bash
# fanIn_producer1
ros2 run fan_in_fan_out_system_cpp_pkg fanIn_producer1_exe

# fanIn_producer2
ros2 run fan_in_fan_out_system_cpp_pkg fanIn_producer2_exe

# fanIn_consumer
ros2 run fan_in_fan_out_system_cpp_pkg fanIn_consumer_exe

# fanOut_producer
ros2 run fan_in_fan_out_system_cpp_pkg fanOut_producer_exe

# fanOut_consumer1
ros2 run fan_in_fan_out_system_cpp_pkg fanOut_consumer1_exe

# fanOut_consumer2
ros2 run fan_in_fan_out_system_cpp_pkg fanOut_consumer2_exe
```
