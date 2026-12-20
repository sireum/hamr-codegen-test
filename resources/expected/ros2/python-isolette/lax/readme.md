<!-- This file will not be overwritten if HAMR codegen is rerun -->

# isolette — ROS2 Workspace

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
| `thermostat_regulate_temperature_manage_regulator_interface_mrit_exe` | `isolette_py_pkg` | Periodic |
| `thermostat_regulate_temperature_manage_heat_source_mhst_exe` | `isolette_py_pkg` | Periodic |
| `thermostat_regulate_temperature_manage_regulator_mode_mrmt_exe` | `isolette_py_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_alarm_mat_exe` | `isolette_py_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_monitor_interface_mmit_exe` | `isolette_py_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_monitor_mode_mmmt_exe` | `isolette_py_pkg` | Periodic |
| `operator_interface_oip_oit_exe` | `isolette_py_pkg` | Periodic |
| `temperature_sensor_cpi_thermostat_exe` | `isolette_py_pkg` | Periodic |
| `heat_source_cpi_heat_controller_exe` | `isolette_py_pkg` | Periodic |

## Prerequisites

- [ROS2 Jazzy](https://docs.ros.org/en/jazzy/Installation.html) (the Python nodes target its Python 3.12)
- Cyclone DDS for the lax Python nodes (`sudo apt install ros-jazzy-rmw-cyclonedds-cpp`; see
  [Middleware](#middleware))

## Quick Start

| Target | Description |
|---|---|
| `make build` | Build the ROS2 packages (without their tests) |
| `make` | Same as `make build` |
| `make test` | Build the ROS2 packages with their tests, run them (`colcon test`) and report each result (`colcon test-result --verbose`); fails if a test fails or none ran |
| `make launch` | Build, then bring the system up with `ros2 launch` (Python launch file) in this terminal |
| `make launch-xml` | Same as `make launch`, using the XML launch file |
| `make launch-terminals` | Build, then start each node in a terminal window of its own |
| `make stop` | Send SIGTERM to processes whose command line matches the nodes' `ros2 run` commands; the match is not limited to this workspace or ROS domain |
| `make clean` | Remove build artifacts |

`make launch` and `make launch-terminals` both bring up the whole system.  `launch` runs
one launch file in the foreground, with every node's output in this terminal; Ctrl-C
stops it.  `launch-terminals` opens a window per node in `NODE_TERMINAL`
(`gnome-terminal`, the default, or `terminator`); `make stop` sends SIGTERM to
processes whose command line matches the nodes (see the table), and child processes
whose own command line does not match can keep running.  `make run`, its former name,
still works.  Set launch arguments with `LAUNCH_ARGS`:

```bash
make launch LAUNCH_ARGS="log_file:=run1.txt"
make launch-terminals NODE_TERMINAL=terminator
```

## Application Code

Each node's behavior goes in its user file, which codegen creates once and never
overwrites:

| Node | User code |
|---|---|
| `thermostat_regulate_temperature_manage_regulator_interface_mrit` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_regulate_temperature_manage_regulator_interface_mrit_src.py` |
| `thermostat_regulate_temperature_manage_heat_source_mhst` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_regulate_temperature_manage_heat_source_mhst_src.py` |
| `thermostat_regulate_temperature_manage_regulator_mode_mrmt` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_regulate_temperature_manage_regulator_mode_mrmt_src.py` |
| `thermostat_monitor_temperature_manage_alarm_mat` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_monitor_temperature_manage_alarm_mat_src.py` |
| `thermostat_monitor_temperature_manage_monitor_interface_mmit` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_monitor_temperature_manage_monitor_interface_mmit_src.py` |
| `thermostat_monitor_temperature_manage_monitor_mode_mmmt` | `src/isolette_py_pkg/isolette_py_pkg/user_code/thermostat_monitor_temperature_manage_monitor_mode_mmmt_src.py` |
| `operator_interface_oip_oit` | `src/isolette_py_pkg/isolette_py_pkg/user_code/operator_interface_oip_oit_src.py` |
| `temperature_sensor_cpi_thermostat` | `src/isolette_py_pkg/isolette_py_pkg/user_code/temperature_sensor_cpi_thermostat_src.py` |
| `heat_source_cpi_heat_controller` | `src/isolette_py_pkg/isolette_py_pkg/user_code/heat_source_cpi_heat_controller_src.py` |

- Everything under `base_code/` -- the base classes, which hold the ports and
  the dispatch, and the runners -- is regenerated on every run: do not edit it.
- What the package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`, `<exec_depend>`) and `setup.py` (`extra_data_files`,
  `extra_install_requires`, `extra_console_scripts`, which the generated `setup()` call
  appends to its own); codegen preserves those blocks.
- `colcon test --packages-select isolette_py_pkg` runs the package's flake8 and pep257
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
colcon build --cmake-args -DBUILD_TESTING=OFF
source install/setup.bash
```

### Test

```bash
source /opt/ros/$ROS_DISTRO/setup.bash
colcon build --cmake-args -DBUILD_TESTING=ON
colcon test-result --delete-yes
colcon test
colcon test-result --verbose
```

### Run

Each terminal requires:

```bash
source /opt/ros/$ROS_DISTRO/setup.bash && source install/setup.bash
export RMW_IMPLEMENTATION=rmw_cyclonedds_cpp
```

```bash
# thermostat_regulate_temperature_manage_regulator_interface_mrit
ros2 run isolette_py_pkg thermostat_regulate_temperature_manage_regulator_interface_mrit_exe

# thermostat_regulate_temperature_manage_heat_source_mhst
ros2 run isolette_py_pkg thermostat_regulate_temperature_manage_heat_source_mhst_exe

# thermostat_regulate_temperature_manage_regulator_mode_mrmt
ros2 run isolette_py_pkg thermostat_regulate_temperature_manage_regulator_mode_mrmt_exe

# thermostat_monitor_temperature_manage_alarm_mat
ros2 run isolette_py_pkg thermostat_monitor_temperature_manage_alarm_mat_exe

# thermostat_monitor_temperature_manage_monitor_interface_mmit
ros2 run isolette_py_pkg thermostat_monitor_temperature_manage_monitor_interface_mmit_exe

# thermostat_monitor_temperature_manage_monitor_mode_mmmt
ros2 run isolette_py_pkg thermostat_monitor_temperature_manage_monitor_mode_mmmt_exe

# operator_interface_oip_oit
ros2 run isolette_py_pkg operator_interface_oip_oit_exe

# temperature_sensor_cpi_thermostat
ros2 run isolette_py_pkg temperature_sensor_cpi_thermostat_exe

# heat_source_cpi_heat_controller
ros2 run isolette_py_pkg heat_source_cpi_heat_controller_exe
```
