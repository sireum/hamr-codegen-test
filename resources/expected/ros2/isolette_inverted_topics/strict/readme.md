<!-- This file will not be overwritten if HAMR codegen is rerun -->

# isolette — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `thermostat_regulate_temperature_manage_regulator_interface_mrit_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_regulate_temperature_manage_heat_source_mhst_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_regulate_temperature_manage_regulator_mode_mrmt_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_alarm_mat_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_monitor_interface_mmit_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_monitor_temperature_manage_monitor_mode_mmmt_exe` | `isolette_cpp_pkg` | Periodic |
| `operator_interface_oip_oit_exe` | `isolette_cpp_pkg` | Periodic |
| `temperature_sensor_cpi_thermostat_exe` | `isolette_cpp_pkg` | Periodic |
| `heat_source_cpi_heat_controller_exe` | `isolette_cpp_pkg` | Periodic |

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
| `thermostat_regulate_temperature_manage_regulator_interface_mrit` | `src/isolette_cpp_pkg/src/user_code/thermostat_regulate_temperature_manage_regulator_interface_mrit_src.cpp` |
| `thermostat_regulate_temperature_manage_heat_source_mhst` | `src/isolette_cpp_pkg/src/user_code/thermostat_regulate_temperature_manage_heat_source_mhst_src.cpp` |
| `thermostat_regulate_temperature_manage_regulator_mode_mrmt` | `src/isolette_cpp_pkg/src/user_code/thermostat_regulate_temperature_manage_regulator_mode_mrmt_src.cpp` |
| `thermostat_monitor_temperature_manage_alarm_mat` | `src/isolette_cpp_pkg/src/user_code/thermostat_monitor_temperature_manage_alarm_mat_src.cpp` |
| `thermostat_monitor_temperature_manage_monitor_interface_mmit` | `src/isolette_cpp_pkg/src/user_code/thermostat_monitor_temperature_manage_monitor_interface_mmit_src.cpp` |
| `thermostat_monitor_temperature_manage_monitor_mode_mmmt` | `src/isolette_cpp_pkg/src/user_code/thermostat_monitor_temperature_manage_monitor_mode_mmmt_src.cpp` |
| `operator_interface_oip_oit` | `src/isolette_cpp_pkg/src/user_code/operator_interface_oip_oit_src.cpp` |
| `temperature_sensor_cpi_thermostat` | `src/isolette_cpp_pkg/src/user_code/temperature_sensor_cpi_thermostat_src.cpp` |
| `heat_source_cpi_heat_controller` | `src/isolette_cpp_pkg/src/user_code/heat_source_cpi_heat_controller_src.cpp` |

- Each rclcpp node's class is declared in
  `src/isolette_cpp_pkg/include/isolette_cpp_pkg/user_headers/<node>_src.hpp`.  Regenerating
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
  the dispatch, the C++ nodes' constructors (`<node>_ctor.cpp`), the shared support and
  message-printing headers, and the runners -- is regenerated on every run, and so are the
  test APIs under `include/isolette_cpp_pkg/test/`: do not edit them.
- Each C++ node is built as a library, `<node>_lib` (the base class, the constructor and your
  code), and an executable, `<node>_exe`, with only the runner's `main`.
- A node's unit test is a GoogleTest file you write,
  `src/isolette_cpp_pkg/test/<node>_test.cpp`.  When the file exists, the generated
  `CMakeLists.txt` builds it as the target `<node>_test` (do not define that target
  yourself), linking the node's library, and runs it in an isolated ROS domain.  It
  includes the node's test API, `isolette_cpp_pkg/test/<node>_test_api.hpp`, whose class
  `<node>_test_access` constructs the node in test mode under the test's own context
  (`hamr::TestContext`): outputs are captured instead of published, and no executor, timer or
  dispatch thread runs the node.  The test puts inputs as arrivals (`put_<port>`,
  `put_concrete_inputs`), calls entry points, which run the production dispatch (`call_<port>`,
  `dispatch_<port>`, `call_timeTriggered`), and reads the outputs (`get_<port>`, `captured_<port>`)
  and each call's `hamr::TestResult`.  `set(<node>_TEST_LIBRARIES ...)` in the `CMakeLists.txt`
  block links more, such as another node's library for a test of two node types.  `make test`
  builds and runs the tests.
- What a node package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`) and `CMakeLists.txt`; codegen preserves those blocks.  The
  `CMakeLists.txt` block comes before the node targets: there go `find_package` calls, a
  node's extra sources and libraries as `set(<node>_EXTRA_SOURCES src/user_code/helper.cpp)`
  and `set(<node>_EXTRA_LIBRARIES ...)` (the generated targets add them to the node's
  library), and a node test's `set(<node>_TEST_LIBRARIES ...)`.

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
```

```bash
# thermostat_regulate_temperature_manage_regulator_interface_mrit
ros2 run isolette_cpp_pkg thermostat_regulate_temperature_manage_regulator_interface_mrit_exe

# thermostat_regulate_temperature_manage_heat_source_mhst
ros2 run isolette_cpp_pkg thermostat_regulate_temperature_manage_heat_source_mhst_exe

# thermostat_regulate_temperature_manage_regulator_mode_mrmt
ros2 run isolette_cpp_pkg thermostat_regulate_temperature_manage_regulator_mode_mrmt_exe

# thermostat_monitor_temperature_manage_alarm_mat
ros2 run isolette_cpp_pkg thermostat_monitor_temperature_manage_alarm_mat_exe

# thermostat_monitor_temperature_manage_monitor_interface_mmit
ros2 run isolette_cpp_pkg thermostat_monitor_temperature_manage_monitor_interface_mmit_exe

# thermostat_monitor_temperature_manage_monitor_mode_mmmt
ros2 run isolette_cpp_pkg thermostat_monitor_temperature_manage_monitor_mode_mmmt_exe

# operator_interface_oip_oit
ros2 run isolette_cpp_pkg operator_interface_oip_oit_exe

# temperature_sensor_cpi_thermostat
ros2 run isolette_cpp_pkg temperature_sensor_cpi_thermostat_exe

# heat_source_cpi_heat_controller
ros2 run isolette_cpp_pkg heat_source_cpi_heat_controller_exe
```
