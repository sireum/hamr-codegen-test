<!-- This file will not be overwritten if HAMR codegen is rerun -->

# periodic_events — ROS2 Workspace

## Table of Contents

- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `proc_source_exe` | `periodic_events_py_pkg` | Periodic |
| `proc_psink_exe` | `periodic_events_py_pkg` | Periodic |
| `proc_ssink_exe` | `periodic_events_py_pkg` | Sporadic |

## Prerequisites

- [ROS2 Jazzy](https://docs.ros.org/en/jazzy/Installation.html) (the Python nodes target its Python 3.12)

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
| `proc_source` | `src/periodic_events_py_pkg/periodic_events_py_pkg/user_code/proc_source_src.py` |
| `proc_psink` | `src/periodic_events_py_pkg/periodic_events_py_pkg/user_code/proc_psink_src.py` |
| `proc_ssink` | `src/periodic_events_py_pkg/periodic_events_py_pkg/user_code/proc_ssink_src.py` |

- Everything under `base_code/` -- the base classes, which hold the ports and
  the dispatch, and the runners -- is regenerated on every run: do not edit it.
- What the package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`, `<exec_depend>`) and `setup.py` (`extra_data_files`,
  `extra_install_requires`, `extra_console_scripts`, which the generated `setup()` call
  appends to its own); codegen preserves those blocks.
- `colcon test --packages-select periodic_events_py_pkg` runs the package's flake8 and pep257
  tests, and `colcon test-result --verbose` lists what failed.  The generated code passes
  them; keep your code passing them too.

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
# proc_source
ros2 run periodic_events_py_pkg proc_source_exe

# proc_psink
ros2 run periodic_events_py_pkg proc_psink_exe

# proc_ssink
ros2 run periodic_events_py_pkg proc_ssink_exe
```
