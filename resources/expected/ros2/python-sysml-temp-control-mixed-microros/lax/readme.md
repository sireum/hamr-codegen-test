<!-- This file will not be overwritten if HAMR codegen is rerun -->

# temp_control_mixed_u_ros — Mixed ROS2 / microROS Workspace

- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Middleware](#middleware)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Type | Dispatch |
|---|---|---|---|
| `tcp_fan_exe` | `temp_control_mixed_u_ros_py_pkg` | ROS2 (rclpy) | Periodic |
| `tcp_opInterface_exe` | `temp_control_mixed_u_ros_py_pkg` | ROS2 (rclpy) | Periodic |
| `tcp_tempSensor_exe` | `temp_control_mixed_u_ros_microros_pkg` | microROS (rclc + rmw_microxrcedds) | Periodic |
| `tcp_tempControl_exe` | `temp_control_mixed_u_ros_microros_pkg` | microROS (rclc + rmw_microxrcedds) | Sporadic |

The microROS node(s) communicate via a micro-XRCE-DDS agent that bridges them to the ROS2 DDS bus.

## Prerequisites

- [ROS2 Jazzy](https://docs.ros.org/en/jazzy/Installation.html) (the Python nodes target its Python 3.12)
- Cyclone DDS for the lax Python nodes (`sudo apt install ros-jazzy-rmw-cyclonedds-cpp`; see
  [Middleware](#middleware))
- micro-ROS Firmware Workspace (one-time setup)

  microROS nodes require a firmware workspace containing the micro-ROS client stack and agent.
  This workspace is built once and shared across all your microROS projects — set `MICROROS_WS`
  to a stable location outside any individual project and reuse it everywhere.

  **Step 1 — choose a location** (edit this, then add it to your shell profile):

  ```bash
  export MICROROS_WS=/path/to/microros_ws
  ```

  **Step 2 — build the firmware workspace** (copy-paste as-is once `MICROROS_WS` is set):

  ```bash
  mkdir -p "$MICROROS_WS" && cd "$MICROROS_WS"
  source /opt/ros/$ROS_DISTRO/setup.bash

  # 1. Add micro_ros_setup and build it
  git clone -b $ROS_DISTRO https://github.com/micro-ROS/micro_ros_setup.git src/micro_ros_setup
  colcon build --packages-select micro_ros_setup
  source install/setup.bash

  # 2. Download the micro-ROS client stack
  ros2 run micro_ros_setup create_firmware_ws.sh host

  # 3. Ignore packages with known build failures that are not needed
  touch src/ros2/example_interfaces/COLCON_IGNORE
  touch src/uros/micro-ROS-demos/COLCON_IGNORE

  # 4. Build the full micro-ROS stack (takes a while, but only done once)
  ros2 run micro_ros_setup build_firmware.sh
  source install/setup.bash

  # 5. Build the micro-XRCE-DDS agent
  ros2 run micro_ros_setup create_agent_ws.sh
  ros2 run micro_ros_setup build_agent.sh
  source install/setup.bash
  ```

## Quick Start

Run from this directory with `MICROROS_WS` set.

| Target | Description |
|---|---|
| `make build` | Build the micro-ROS app in `MICROROS_WS` and the ROS2 packages here (without their tests) |
| `make` | Same as `make build` |
| `make test` | After `make build`: build the ROS2 packages here with their tests, run them (`colcon test`) and report each result (`colcon test-result --verbose`); fails if a test fails or none ran.  The micro-ROS app is not tested |
| `make launch` | Build, then bring the system up with `ros2 launch` (Python launch file) in this terminal |
| `make launch-xml` | Same as `make launch`, using the XML launch file |
| `make launch-terminals` | Build, then start the agent and each node in a terminal window of its own |
| `make stop` | Send SIGTERM to processes whose command line matches the micro-ROS agent (`micro_ros_agent udp4`) or the nodes' `ros2 run` commands; the match is not limited to this workspace or ROS domain |
| `make clean` | Remove local build artifacts and copied packages from `MICROROS_WS` |
| `make microros-config` | Apply `microros_apps/colcon.meta` to `MICROROS_WS` and rebuild the micro-ROS stack (see below) |

`make launch` and `make launch-terminals` both bring up the whole system.  `launch` runs
one launch file in the foreground, with every node's output in this terminal; Ctrl-C
stops it.  `launch-terminals` opens a window per node in `NODE_TERMINAL`
(`gnome-terminal`, the default, or `terminator`); `make stop` sends SIGTERM to
processes whose command line matches the agent or the nodes (see the table), and child
processes whose own command line does not match can keep running.  `make run`, its
former name, still works.  Set launch arguments with `LAUNCH_ARGS`, and pick a different
launch file with `LAUNCH_FILE`:

```bash
make launch LAUNCH_ARGS="log_file:=run1.txt"
make launch LAUNCH_FILE=TempControlSystem_Instance_ros2
make launch-terminals NODE_TERMINAL=terminator
```

## Firmware Configuration

`microros_apps/colcon.meta` holds the build configuration the generated nodes need
from the micro-ROS middleware -- `rmw_microxrcedds`, `microxrcedds_client` and the
typesupport packages.  Those live in the firmware workspace and were built by step 4
above, not by `make build`, which builds only the application packages.

To have any effect it must be installed into that workspace, as
`$MICROROS_WS/src/colcon.meta` -- the path `micro_ros_setup`'s host `build.sh` reads,
via `colcon build --metas src`.  Sitting in `microros_apps/` it does nothing.
Installing it is therefore a separate step:

```bash
make microros-config
```

Run it once after generating, and again whenever `colcon.meta` changes.  Settings that
fail quietly if it is never applied:

- `RMW_UXRCE_MAX_PUBLISHERS` / `RMW_UXRCE_MAX_SUBSCRIPTIONS` -- these are derived from
  the model's port counts and regenerated on every codegen run.  The publisher count
  carries one extra beyond the model's ports when rcl logging is on, for the `/rosout`
  publisher `rcl_node_init` creates per node.  If the firmware's pools are smaller than
  the nodes need, entity creation fails: `rcl_publisher_init` reports `error not set`,
  because the rmw returns NULL without setting an error.  Re-apply after adding ports.
  `RMW_UXRCE_TRANSPORT` and the agent address are in the same package, so they apply on
  every target, host included.
- `RCL_COMMAND_LINE_ENABLED=ON` -- **embedded targets only.**  It restores the rcl
  argument parsing that `micro_ros_setup` disables in its cross-compiled configs;
  without it the rcl arguments in each node's `node_options` block (topic remap rules
  in particular) are parsed by nothing.  The option defaults to ON and the host config
  does not touch it, so on host the rules are parsed regardless -- and if `rcl` is not
  rebuilt in the firmware workspace at all, the nodes simply link the ROS
  distribution's `librcl`.  The same reasoning covers `RCL_LOGGING_ENABLED` and
  `RCL_LOGGING_IMPLEMENTATION`.

Entries outside the marked blocks in `colcon.meta` are derived from the model and are
overwritten on each run; the marked blocks (build profile, transport and tuning) are
preserved.  To override a derived value, restate its `-D` flag inside a marked block --
colcon passes `cmake-args` through in order and CMake takes the last occurrence.

`create_firmware_ws.sh` seeds that same path with micro-ROS's stock profile, and
`MICROROS_WS` is shared across projects, so when a different `colcon.meta` is already
there, `make microros-config` first copies it to `colcon.meta.bak` (and stops if that
copy fails), then replaces it.  The stock profile it displaces sizes the
`RMW_UXRCE_MAX_*` pools generously and enables `UCLIENT_PROFILE_MULTITHREAD`; the
generated one sizes the pools from your model and turns multithreading off, since a
generated node drives its XRCE session from a single thread.  If you maintain your own
firmware configuration, merge the two rather than letting one replace the other.

### On a host workspace the `rcl` entry is inert

A firmware workspace created for the **host** platform
(`create_firmware_ws.sh host generic`) does not check out `rcl` at all -- on host,
micro-ROS is `rmw_microxrcedds` and `rclc` layered over the ROS 2 distribution's own
`rcl`, so there is no micro-ROS `rcl` to configure.  The `rcl` entry below therefore
matches no package and is silently inert on host; `find_package(rcl)` keeps resolving
to `/opt/ros/$ROS_DISTRO`.  The other entries -- `microxrcedds_client`,
`rmw_microxrcedds`, and the typesupport packages -- do apply, since those are checked
out and built there.

This is usually invisible, because the distribution's `rcl` is built with both
argument parsing and logging enabled -- the very things the flags above turn on.  So
remap rules and `/rosout` routing work on host whether or not this step is ever run.
They stop working the moment the same model is deployed to an embedded target, where
the micro-ROS `rcl` fork is used and ships with both features off.  Applying the
configuration matters there, and an embedded workspace
(`create_firmware_ws.sh <rtos> <board>`) does check `rcl` out, under
`firmware/mcu_ws`.

One setting to revisit when moving off host: `RCL_LOGGING_IMPLEMENTATION` is emitted
as `rcl_logging_spdlog`, which suits a host build.  Embedded targets generally want
`rcl_logging_noop`.

## Application Code

Each node's behavior goes in its user file, which codegen creates once and never
overwrites:

| Node | User code |
|---|---|
| `tcp_fan` | `src/temp_control_mixed_u_ros_py_pkg/temp_control_mixed_u_ros_py_pkg/user_code/tcp_fan_src.py` |
| `tcp_opInterface` | `src/temp_control_mixed_u_ros_py_pkg/temp_control_mixed_u_ros_py_pkg/user_code/tcp_opInterface_src.py` |
| `tcp_tempSensor` | `microros_apps/temp_control_mixed_u_ros_microros_pkg/src/user_code/tcp_tempSensor_src.c` |
| `tcp_tempControl` | `microros_apps/temp_control_mixed_u_ros_microros_pkg/src/user_code/tcp_tempControl_src.c` |

- A micro-ROS node's header, `microros_apps/temp_control_mixed_u_ros_microros_pkg/include/temp_control_mixed_u_ros_microros_pkg/user_headers/<node>_src.h`,
  is regenerated whole: keep your own declarations in the `.c` file.
- Everything under `base_code/` and `base_headers/` -- the base classes, which hold the ports and
  the dispatch, and the runners -- is regenerated on every run: do not edit it.
- The exceptions are the marked blocks in a micro-ROS node's `base_code/<node>_base_src.c`,
  which codegen preserves: NODE OPTIONS (rcl arguments, such as remap rules), and USER
  DECLARATIONS and USER INIT (storage for message fields codegen cannot size from the
  model, and attaching it).
- What the Python package needs beyond the generated code goes between the markers of
  its `package.xml` (`<depend>`, `<exec_depend>`) and `setup.py` (`extra_data_files`,
  `extra_install_requires`, `extra_console_scripts`, which the generated `setup()` call
  appends to its own), and what the micro-ROS package needs between those of its
  `package.xml` and `CMakeLists.txt`; codegen preserves those blocks.
- `colcon test --packages-select temp_control_mixed_u_ros_py_pkg` runs the package's flake8 and pep257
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

Run from this directory. Requires `MICROROS_WS` to be set to the firmware workspace above.

```bash
source /opt/ros/$ROS_DISTRO/setup.bash && source "$MICROROS_WS/install/setup.bash"

# Copy the interfaces and microROS app into the firmware workspace and build them
cp -r src/temp_control_mixed_u_ros_cpp_pkg_interfaces "$MICROROS_WS/src/"
cp -r microros_apps/temp_control_mixed_u_ros_microros_pkg "$MICROROS_WS/src/"
cd "$MICROROS_WS" && colcon build --packages-select temp_control_mixed_u_ros_cpp_pkg_interfaces temp_control_mixed_u_ros_microros_pkg

# Build the ROS2 packages from this workspace
cd - && colcon build
source install/setup.bash
```

### Run

Each terminal requires:

```bash
source /opt/ros/$ROS_DISTRO/setup.bash && source "$MICROROS_WS/install/setup.bash"
```

Terminals running ROS2 nodes also need:

```bash
source "<path-to-this-workspace>/install/setup.bash"
export RMW_IMPLEMENTATION=rmw_cyclonedds_cpp
```

Start the agent before the microROS node(s).

```bash
# Terminal 1 — micro-XRCE-DDS agent (must start first)
ros2 run micro_ros_agent micro_ros_agent udp4 --port 8888

# tcp_tempSensor — microROS node
RMW_IMPLEMENTATION=rmw_microxrcedds ros2 run temp_control_mixed_u_ros_microros_pkg tcp_tempSensor_exe

# tcp_tempControl — microROS node
RMW_IMPLEMENTATION=rmw_microxrcedds ros2 run temp_control_mixed_u_ros_microros_pkg tcp_tempControl_exe

# tcp_fan — ROS2 node
ros2 run temp_control_mixed_u_ros_py_pkg tcp_fan_exe

# tcp_opInterface — ROS2 node
ros2 run temp_control_mixed_u_ros_py_pkg tcp_opInterface_exe
```
