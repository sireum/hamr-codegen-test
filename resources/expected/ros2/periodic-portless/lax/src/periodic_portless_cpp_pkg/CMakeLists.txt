cmake_minimum_required(VERSION 3.8)
project(periodic_portless_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/periodic_portless_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(periodic_portless_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_executable(proc_heartbeat_exe src/base_code/proc_heartbeat_runner.cpp src/user_code/proc_heartbeat_src.cpp src/base_code/proc_heartbeat_base_src.cpp)
ament_target_dependencies(proc_heartbeat_exe rclcpp periodic_portless_cpp_pkg_interfaces)

add_executable(proc_source_exe src/base_code/proc_source_runner.cpp src/user_code/proc_source_src.cpp src/base_code/proc_source_base_src.cpp)
ament_target_dependencies(proc_source_exe rclcpp periodic_portless_cpp_pkg_interfaces)

add_executable(proc_sink_exe src/base_code/proc_sink_runner.cpp src/user_code/proc_sink_src.cpp src/base_code/proc_sink_base_src.cpp)
ament_target_dependencies(proc_sink_exe rclcpp periodic_portless_cpp_pkg_interfaces)

install(TARGETS
    proc_heartbeat_exe
    proc_source_exe
    proc_sink_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
