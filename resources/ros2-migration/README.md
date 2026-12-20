# Workspaces generated before a generator change, for the migration tests (Ros2TestUtil.testRosMigration)

`dispatch-baseline-pre-m2/{strict,lax}`: the C++ workspaces the ROS 2 generator produced for the
`Ros2/dispatch-baseline` model before milestone 2 of doc/CppPythonTestingAndMonitoring-design.md (the node
library split, the constructor file, the support header). The test copies one, adds user edits (user code,
preserved regions), regenerates into it with the current generator and checks what survives and what changed.

`isolette-pre-m2/strict`: the same for `Ros2/isolette` (strict), taken from the expected tree committed before
milestone 2: nine nodes and an enum converter, which moved from every executable into a package library.

Never regenerate these: they stand for users' existing workspaces.
