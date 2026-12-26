<!-- This file will not be overwritten if HAMR codegen is rerun -->

# temp_control_mixed_u_ros — Mixed ROS2 / microROS Workspace

- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Property Tests](#property-tests)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Type | Dispatch |
|---|---|---|---|
| `tcp_fan_exe` | `temp_control_mixed_u_ros_cpp_pkg` | ROS2 (rclcpp) | Periodic |
| `tcp_opInterface_exe` | `temp_control_mixed_u_ros_cpp_pkg` | ROS2 (rclcpp) | Periodic |
| `tcp_tempSensor_exe` | `temp_control_mixed_u_ros_microros_pkg` | microROS (rclc + rmw_microxrcedds) | Periodic |
| `tcp_tempControl_exe` | `temp_control_mixed_u_ros_microros_pkg` | microROS (rclc + rmw_microxrcedds) | Sporadic |

The microROS node(s) communicate via a micro-XRCE-DDS agent that bridges them to the ROS2 DDS bus.

## Prerequisites

- [ROS2 Humble](https://docs.ros.org/en/humble/Installation.html)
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
| `tcp_fan` | `src/temp_control_mixed_u_ros_cpp_pkg/src/user_code/tcp_fan_src.cpp` |
| `tcp_opInterface` | `src/temp_control_mixed_u_ros_cpp_pkg/src/user_code/tcp_opInterface_src.cpp` |
| `tcp_tempSensor` | `microros_apps/temp_control_mixed_u_ros_microros_pkg/src/user_code/tcp_tempSensor_src.c` |
| `tcp_tempControl` | `microros_apps/temp_control_mixed_u_ros_microros_pkg/src/user_code/tcp_tempControl_src.c` |

- Each rclcpp node's class is declared in
  `src/temp_control_mixed_u_ros_cpp_pkg/include/temp_control_mixed_u_ros_cpp_pkg/user_headers/<node>_src.hpp`.  Regenerating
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
- A micro-ROS node's header, `microros_apps/temp_control_mixed_u_ros_microros_pkg/include/temp_control_mixed_u_ros_microros_pkg/user_headers/<node>_src.h`,
  is regenerated whole: keep your own declarations in the `.c` file.
- Everything under `base_code/` and `base_headers/` -- the base classes, which hold the ports and
  the dispatch, the C++ nodes' constructors (`<node>_ctor.cpp`), the shared support and
  message-printing headers, and the runners -- is regenerated on every run, and so are the
  test APIs under `include/temp_control_mixed_u_ros_cpp_pkg/test/`: do not edit them.
- Each C++ node is built as a library, `<node>_lib` (the base class, the constructor and your
  code), and an executable, `<node>_exe`, with only the runner's `main`.
- A node's unit test is a GoogleTest file you write,
  `src/temp_control_mixed_u_ros_cpp_pkg/test/<node>_test.cpp`.  When the file exists, the generated
  `CMakeLists.txt` builds it as the target `<node>_test` (do not define that target
  yourself), linking the node's library, and runs it in an isolated ROS domain.  It
  includes the node's test API, `temp_control_mixed_u_ros_cpp_pkg/test/<node>_test_api.hpp`, whose class
  `<node>_test_access` constructs the node in test mode under the test's own context
  (`hamr::TestContext`): outputs are captured instead of published, and no executor, timer or
  dispatch thread runs the node.  The test puts inputs as arrivals (`put_<port>`,
  `put_concrete_inputs`), calls entry points, which run the production dispatch (`call_<port>`,
  `dispatch_<port>`, `call_timeTriggered`), and reads the outputs (`get_<port>`, `captured_<port>`)
  and each call's `hamr::TestResult`.  `set(<node>_TEST_LIBRARIES ...)` in the `CMakeLists.txt`
  block links more, such as another node's library for a test of two node types.  `make test`
  builds and runs the tests.
- The exceptions are the marked blocks in a micro-ROS node's `base_code/<node>_base_src.c`,
  which codegen preserves: NODE OPTIONS (rcl arguments, such as remap rules), and USER
  DECLARATIONS and USER INIT (storage for message fields codegen cannot size from the
  model, and attaching it).
- What a node package needs beyond the generated code goes between the markers of its
  `package.xml` (`<depend>`) and `CMakeLists.txt`; codegen preserves those blocks.  The
  `CMakeLists.txt` block comes before the node targets: there go `find_package` calls, a
  node's extra sources and libraries as `set(<node>_EXTRA_SOURCES src/user_code/helper.cpp)`
  and `set(<node>_EXTRA_LIBRARIES ...)` (the generated targets add them to the node's
  library), and a node test's `set(<node>_TEST_LIBRARIES ...)`.

## Property Tests

Property tests check the GUMBO contracts of these nodes:
`tcp_opInterface`.
`make test` builds and runs them with the other tests.  For each entry point (`initialize`, each
`compute_<port>` of a sporadic node, `compute_timeTriggered` of a periodic one), a node's property
test generates input vectors with RapidCheck, runs the entry point on a fresh node in test mode,
and checks the node's contracts with the C GUMBOX, a translation of them into C with Slang's
semantics.  A failing vector is shrunk to a minimal one and reported with a replay test.

| File | Regenerated | What it holds |
|---|---|---|
| `src/temp_control_mixed_u_ros_cpp_pkg/include/temp_control_mixed_u_ros_cpp_pkg/gumbox/`, `src/temp_control_mixed_u_ros_cpp_pkg/src/gumbox/` | yes | the C GUMBOX and its runtime, built as the library `temp_control_mixed_u_ros_cpp_pkg_gumbox` |
| `src/temp_control_mixed_u_ros_cpp_pkg/include/temp_control_mixed_u_ros_cpp_pkg/test/<node>_gumbox_harness.hpp` | yes | the harness: one entry point on a fresh node, its pre-state and post-state checked |
| `src/temp_control_mixed_u_ros_cpp_pkg/include/temp_control_mixed_u_ros_cpp_pkg/test/<node>_gumbox_properties.hpp`, `hamr_gumbox_generators.hpp` | yes | the generators, `DefaultProfile`, the properties and their reports |
| `src/temp_control_mixed_u_ros_cpp_pkg/test/<node>_gumbox_test.cpp` | yes | the property test, built as `<node>_gumbox_test`: one GoogleTest per entry point |
| `src/temp_control_mixed_u_ros_cpp_pkg/test/<node>_gumbox_configs.hpp` | no: yours | the configurations each property runs, and `test_reset()` |
| `src/temp_control_mixed_u_ros_cpp_pkg/test/<node>_gumbox_profiles.hpp` | no: yours | your profiles, the generators the configurations use |
| `src/temp_control_mixed_u_ros_cpp_pkg/test/<node>_test.cpp` | no: yours | the node's unit test; codegen writes an example once when there is none |

- **Configurations.**  Every configuration that `configurations()` returns runs every
  property.  `numTests` is the number of passing trials wanted.  A vector that does not meet
  the entry point's assumptions (assume clauses, integration constraints, invariants) is
  discarded, within a budget of `numTestVectorGenRetries` discards per wanted trial; when
  RapidCheck gives up, `failOnUnsatPreconditions` says whether that fails the test or only
  warns (giving up without any passing trial always fails).  The `seed` is fixed, so a run is
  reproducible: change it to search elsewhere.  `form` `"PS"` (the default) generates the
  GUMBO state variables with the inputs and installs them before the call; `"P"` keeps the
  state the node's `initialize()` left.  An invalid configuration fails the test with its
  message.
- **Profiles.**  The default generators cover each value's type, narrowed where an integration
  constraint or an assume bounds a port or state variable.  A profile derives from
  `<node>_gumbox::DefaultProfile` and replaces the generators it narrows (`api_<port>` for an
  input, `In_<state variable>` for a state variable's pre-state) with RapidCheck generators;
  `hamr::gumbox::gen::inclusive(lo, hi)` includes both ends.  A property that reaches no vector
  of a compute case passes with a warning: a profile that reaches the case tests its
  guarantees.
- **Isolation.**  Every trial constructs a fresh node.  What your code keeps outside the node
  (globals, files, threads) is yours to reset, in `test_reset()`, which runs before each
  construction.  Every call starts from the outputs `initialize()` left: a data output the
  entry point does not write keeps that value (the vector holds no output state).  A contract
  over it can then fail spuriously, and a fault that only a sequence of calls shows (a call
  that should write the output and does not) can go unnoticed; system tests cover sequences.
- **Failures and replay.**  A property prints its report when it fails, gives up or misses a
  compute case, and always when the configuration sets `verbose`: trials, discards, case
  coverage, and for a failure the clause, the minimal pre-state, the seed and a replay test,
  `TEST(Replay, ...)`.  Paste the replay test at the end of `<node>_test.cpp` to keep the case:
  it runs the recorded vector through the same harness, after the configuration's
  `test_reset()`, and asserts the same failure, so it passes while the failure reproduces;
  once the bug is fixed, change its expectation (to `EXPECT_TRUE(t.outcome.passed())`) to keep
  the case as a regression test.  A failing initialization prints one too.
  The record names the model, the contracts (with the library functions and invariants they
  use), the codec and the configuration, and a replay against changed contracts is refused.
  A changed implementation only warns, and it is detected only in the node's user source and
  header, not in `<node>_EXTRA_SOURCES` or libraries.
- **Crashes.**  A property test runs its tests in a child process of itself.  When the child
  dies by a signal, exits during an entry point or stops before its tests finish, the parent
  reports the test, the property, the trial (or the shrink candidate), the phase
  (construction, call, post-check, teardown) and the vector, unminimized, prints a replay test
  of the crash, which (unlike a failure's) fails while the crash reproduces and passes once
  the vector runs and meets its contract, writes the JUnit result CTest reads, and fails.  Set `HAMR_GUMBOX_NO_SUPERVISOR` (to anything) to run the tests in one process,
  under a debugger for instance.
- **Building.**  The property tests fetch RapidCheck (a pinned commit, hash-checked) when CMake
  configures the package with tests.  To build them offline, pass
  `-DFETCHCONTENT_SOURCE_DIR_RAPIDCHECK=<an unpacked copy of that commit>`; to leave them out,
  `-DHAMR_PROPERTY_TESTS=OFF`.  `make build` builds without tests and fetches nothing.
- **Which nodes.**  Only strict C++ nodes get property tests for now, and not one with a
  contract the C GUMBOX cannot translate yet (codegen warns about it).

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
ros2 run temp_control_mixed_u_ros_cpp_pkg tcp_fan_exe

# tcp_opInterface — ROS2 node
ros2 run temp_control_mixed_u_ros_cpp_pkg tcp_opInterface_exe
```
