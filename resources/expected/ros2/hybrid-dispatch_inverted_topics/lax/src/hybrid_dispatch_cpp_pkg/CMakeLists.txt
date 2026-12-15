cmake_minimum_required(VERSION 3.8)
project(hybrid_dispatch_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/hybrid_dispatch_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(hybrid_dispatch_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_executable(proc_left_exe src/base_code/proc_left_runner.cpp src/user_code/proc_left_src.cpp src/base_code/proc_left_base_src.cpp)
ament_target_dependencies(proc_left_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_executable(proc_right_exe src/base_code/proc_right_runner.cpp src/user_code/proc_right_src.cpp src/base_code/proc_right_base_src.cpp)
ament_target_dependencies(proc_right_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_executable(proc_ctrl_exe src/base_code/proc_ctrl_runner.cpp src/user_code/proc_ctrl_src.cpp src/base_code/proc_ctrl_base_src.cpp)
ament_target_dependencies(proc_ctrl_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_executable(proc_pacer_exe src/base_code/proc_pacer_runner.cpp src/user_code/proc_pacer_src.cpp src/base_code/proc_pacer_base_src.cpp)
ament_target_dependencies(proc_pacer_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_executable(proc_sink_exe src/base_code/proc_sink_runner.cpp src/user_code/proc_sink_src.cpp src/base_code/proc_sink_base_src.cpp)
ament_target_dependencies(proc_sink_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

install(TARGETS
    proc_left_exe
    proc_right_exe
    proc_ctrl_exe
    proc_pacer_exe
    proc_sink_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
