<!-- This file will not be overwritten if HAMR codegen is rerun -->

# fan_in_fan_out_system — ROS2 Workspace

## Table of Contents

- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Middleware](#middleware)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `fanIn_producer1_exe` | `fan_in_fan_out_system_py_pkg` | Periodic |
| `fanIn_producer2_exe` | `fan_in_fan_out_system_py_pkg` | Periodic |
| `fanIn_consumer_exe` | `fan_in_fan_out_system_py_pkg` | Sporadic |
| `fanOut_producer_exe` | `fan_in_fan_out_system_py_pkg` | Periodic |
| `fanOut_consumer1_exe` | `fan_in_fan_out_system_py_pkg` | Sporadic |
| `fanOut_consumer2_exe` | `fan_in_fan_out_system_py_pkg` | Sporadic |

## Prerequisites

- [ROS2 Jazzy](https://docs.ros.org/en/jazzy/Installation.html) (the Python nodes target its Python 3.12)
- Cyclone DDS for the lax Python nodes (`sudo apt install ros-jazzy-rmw-cyclonedds-cpp`; see
  [Middleware](#middleware))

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
| `fanIn_producer1` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanIn_producer1_src.py` |
| `fanIn_producer2` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanIn_producer2_src.py` |
| `fanIn_consumer` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanIn_consumer_src.py` |
| `fanOut_producer` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanOut_producer_src.py` |
| `fanOut_consumer1` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanOut_consumer1_src.py` |
| `fanOut_consumer2` | `src/fan_in_fan_out_system_py_pkg/fan_in_fan_out_system_py_pkg/user_code/fanOut_consumer2_src.py` |

- Everything under `base_code/` -- the base classes, which hold the ports and
  the dispatch, and the runners -- is regenerated on every run: do not edit it.
- What the package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`, `<exec_depend>`) and `setup.py` (`extra_data_files`,
  `extra_install_requires`, `extra_console_scripts`, which the generated `setup()` call
  appends to its own); codegen preserves those blocks.
- `colcon test --packages-select fan_in_fan_out_system_py_pkg` runs the package's flake8 and pep257
  tests, and `colcon test-result --verbose` lists what failed.  The generated code passes
  them; keep your code passing them too.

## Middleware

The nodes are lax Python nodes, which run on rclpy's multi-threaded executor.  On Jazzy's
default middleware, Fast DDS, that executor busy-loops while a message waits to be taken
([ros2/rmw_fastrtps#929](https://github.com/ros2/rmw_fastrtps/issues/929); the fix's Jazzy
backport is pending), and a busy node drops most of its inputs.  The Makefile therefore runs
the ROS 2 nodes on Cyclone DDS (`RMW_IMPLEMENTATION ?= rmw_cyclonedds_cpp`), which needs
`ros-jazzy-rmw-cyclonedds-cpp`.  When starting them by hand, export it in each terminal:

```bash
export RMW_IMPLEMENTATION=rmw_cyclonedds_cpp
```

Strict Python nodes, whose subscriptions only hand an arrival to the node's dispatch
thread, do not show the problem, and their workspaces keep the default.  Once the backport
is released, `make launch RMW_IMPLEMENTATION=rmw_fastrtps_cpp` (or deleting the line from
the Makefile) returns to the default here too.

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
export RMW_IMPLEMENTATION=rmw_cyclonedds_cpp
```

```bash
# fanIn_producer1
ros2 run fan_in_fan_out_system_py_pkg fanIn_producer1_exe

# fanIn_producer2
ros2 run fan_in_fan_out_system_py_pkg fanIn_producer2_exe

# fanIn_consumer
ros2 run fan_in_fan_out_system_py_pkg fanIn_consumer_exe

# fanOut_producer
ros2 run fan_in_fan_out_system_py_pkg fanOut_producer_exe

# fanOut_consumer1
ros2 run fan_in_fan_out_system_py_pkg fanOut_consumer1_exe

# fanOut_consumer2
ros2 run fan_in_fan_out_system_py_pkg fanOut_consumer2_exe
```
