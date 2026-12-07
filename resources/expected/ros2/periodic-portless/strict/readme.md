<!-- This file will not be overwritten if HAMR codegen is rerun -->

# periodic_portless — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `proc_heartbeat_exe` | `periodic_portless_cpp_pkg` | Periodic |
| `proc_source_exe` | `periodic_portless_cpp_pkg` | Periodic |
| `proc_sink_exe` | `periodic_portless_cpp_pkg` | Sporadic |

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
| `proc_heartbeat` | `src/periodic_portless_cpp_pkg/src/user_code/proc_heartbeat_src.cpp` |
| `proc_source` | `src/periodic_portless_cpp_pkg/src/user_code/proc_source_src.cpp` |
| `proc_sink` | `src/periodic_portless_cpp_pkg/src/user_code/proc_sink_src.cpp` |

- Each rclcpp node's class is declared in
  `src/periodic_portless_cpp_pkg/include/periodic_portless_cpp_pkg/user_headers/<node>_src.hpp`.  Regenerating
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
# proc_heartbeat
ros2 run periodic_portless_cpp_pkg proc_heartbeat_exe

# proc_source
ros2 run periodic_portless_cpp_pkg proc_source_exe

# proc_sink
ros2 run periodic_portless_cpp_pkg proc_sink_exe
```
