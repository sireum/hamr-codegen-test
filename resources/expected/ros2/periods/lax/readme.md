<!-- This file will not be overwritten if HAMR codegen is rerun -->

# periods — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Application Code](#application-code)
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
| `make` | Same as `make build` |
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
| `proc_fast` | `src/periods_cpp_pkg/src/user_code/proc_fast_src.cpp` |
| `proc_half` | `src/periods_cpp_pkg/src/user_code/proc_half_src.cpp` |
| `proc_odd` | `src/periods_cpp_pkg/src/user_code/proc_odd_src.cpp` |
| `proc_slow` | `src/periods_cpp_pkg/src/user_code/proc_slow_src.cpp` |
| `proc_counter` | `src/periods_cpp_pkg/src/user_code/proc_counter_src.cpp` |

- Each rclcpp node's class is declared in
  `src/periods_cpp_pkg/include/periods_cpp_pkg/user_headers/<node>_src.hpp`.  Regenerating
  rewrites that header except the block between its markers, where your own declarations
  (fields, helper methods) go.
- Editors find the include paths, including those of the generated message headers under
  `install/`, in the compile commands that the package exports by default and colcon
  collects in `build/compile_commands.json` (with colcon's default build folder; build
  once before opening the code).  clangd finds that file by itself.  For the VS Code
  C/C++ extension, with this folder open, set
  `"C_Cpp.default.compileCommands": "${workspaceFolder}/build/compile_commands.json"`
  in `.vscode/settings.json` (a folder above it opened instead: adjust the path).  To turn
  the export off, build with `--cmake-args -DCMAKE_EXPORT_COMPILE_COMMANDS=OFF`.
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
