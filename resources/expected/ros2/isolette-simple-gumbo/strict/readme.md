<!-- This file will not be overwritten if HAMR codegen is rerun -->

# isolette — ROS2 Workspace

## Table of Contents

- [Quick Start](#quick-start)
- [Application Code](#application-code)
- [Property Tests](#property-tests)
- [Manual Steps](#manual-steps)
  - [Build](#build)
  - [Run](#run)

| Node | Package | Dispatch |
|---|---|---|
| `temp_sensor_temp_sensor_exe` | `isolette_cpp_pkg` | Periodic |
| `operator_interface_operator_interface_exe` | `isolette_cpp_pkg` | Periodic |
| `thermostat_thermostat_exe` | `isolette_cpp_pkg` | Periodic |
| `heat_source_heat_source_exe` | `isolette_cpp_pkg` | Periodic |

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
| `temp_sensor_temp_sensor` | `src/isolette_cpp_pkg/src/user_code/temp_sensor_temp_sensor_src.cpp` |
| `operator_interface_operator_interface` | `src/isolette_cpp_pkg/src/user_code/operator_interface_operator_interface_src.cpp` |
| `thermostat_thermostat` | `src/isolette_cpp_pkg/src/user_code/thermostat_thermostat_src.cpp` |
| `heat_source_heat_source` | `src/isolette_cpp_pkg/src/user_code/heat_source_heat_source_src.cpp` |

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

## Property Tests

Property tests check the GUMBO contracts of these nodes:
`temp_sensor_temp_sensor`, `operator_interface_operator_interface`, `thermostat_thermostat`.
`make test` builds and runs them with the other tests.  For each entry point (`initialize`, each
`compute_<port>` of a sporadic node, `compute_timeTriggered` of a periodic one), a node's property
test generates input vectors with RapidCheck, runs the entry point on a fresh node in test mode,
and checks the node's contracts with the C GUMBOX, a translation of them into C with Slang's
semantics.  A failing vector is shrunk to a minimal one and reported with a replay test.

| File | Regenerated | What it holds |
|---|---|---|
| `src/isolette_cpp_pkg/include/isolette_cpp_pkg/gumbox/`, `src/isolette_cpp_pkg/src/gumbox/` | yes | the C GUMBOX and its runtime, built as the library `isolette_cpp_pkg_gumbox` |
| `src/isolette_cpp_pkg/include/isolette_cpp_pkg/test/<node>_gumbox_harness.hpp` | yes | the harness: one entry point on a fresh node, its pre-state and post-state checked |
| `src/isolette_cpp_pkg/include/isolette_cpp_pkg/test/<node>_gumbox_properties.hpp`, `hamr_gumbox_generators.hpp` | yes | the generators, `DefaultProfile`, the properties and their reports |
| `src/isolette_cpp_pkg/test/<node>_gumbox_test.cpp` | yes | the property test, built as `<node>_gumbox_test`: one GoogleTest per entry point |
| `src/isolette_cpp_pkg/test/<node>_gumbox_configs.hpp` | no: yours | the configurations each property runs, and `test_reset()` |
| `src/isolette_cpp_pkg/test/<node>_gumbox_profiles.hpp` | no: yours | your profiles, the generators the configurations use |
| `src/isolette_cpp_pkg/test/<node>_test.cpp` | no: yours | the node's unit test; codegen writes an example once when there is none |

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
# temp_sensor_temp_sensor
ros2 run isolette_cpp_pkg temp_sensor_temp_sensor_exe

# operator_interface_operator_interface
ros2 run isolette_cpp_pkg operator_interface_operator_interface_exe

# thermostat_thermostat
ros2 run isolette_cpp_pkg thermostat_thermostat_exe

# heat_source_heat_source
ros2 run isolette_cpp_pkg heat_source_heat_source_exe
```
