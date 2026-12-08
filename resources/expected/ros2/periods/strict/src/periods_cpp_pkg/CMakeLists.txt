cmake_minimum_required(VERSION 3.8)
project(periods_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/periods_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(periods_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_executable(proc_fast_exe src/base_code/proc_fast_runner.cpp src/user_code/proc_fast_src.cpp src/base_code/proc_fast_base_src.cpp)
ament_target_dependencies(proc_fast_exe rclcpp periods_cpp_pkg_interfaces)

add_executable(proc_half_exe src/base_code/proc_half_runner.cpp src/user_code/proc_half_src.cpp src/base_code/proc_half_base_src.cpp)
ament_target_dependencies(proc_half_exe rclcpp periods_cpp_pkg_interfaces)

add_executable(proc_odd_exe src/base_code/proc_odd_runner.cpp src/user_code/proc_odd_src.cpp src/base_code/proc_odd_base_src.cpp)
ament_target_dependencies(proc_odd_exe rclcpp periods_cpp_pkg_interfaces)

add_executable(proc_slow_exe src/base_code/proc_slow_runner.cpp src/user_code/proc_slow_src.cpp src/base_code/proc_slow_base_src.cpp)
ament_target_dependencies(proc_slow_exe rclcpp periods_cpp_pkg_interfaces)

add_executable(proc_counter_exe src/base_code/proc_counter_runner.cpp src/user_code/proc_counter_src.cpp src/base_code/proc_counter_base_src.cpp)
ament_target_dependencies(proc_counter_exe rclcpp periods_cpp_pkg_interfaces)

install(TARGETS
    proc_fast_exe
    proc_half_exe
    proc_odd_exe
    proc_slow_exe
    proc_counter_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
