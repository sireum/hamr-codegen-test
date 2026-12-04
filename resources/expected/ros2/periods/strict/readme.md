<!-- This file will not be overwritten if HAMR codegen is rerun -->

# periods — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `proc_fast_exe` | `periods_cpp_pkg` | Periodic |
| `proc_half_exe` | `periods_cpp_pkg` | Periodic |
| `proc_odd_exe` | `periods_cpp_pkg` | Periodic |
| `proc_slow_exe` | `periods_cpp_pkg` | Periodic |
| `proc_counter_exe` | `periods_cpp_pkg` | Sporadic |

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
# proc_fast
ros2 run periods_cpp_pkg proc_fast_exe

# proc_half
ros2 run periods_cpp_pkg proc_half_exe

# proc_odd
ros2 run periods_cpp_pkg proc_odd_exe

# proc_slow
ros2 run periods_cpp_pkg proc_slow_exe

# proc_counter
ros2 run periods_cpp_pkg proc_counter_exe
```
