cmake_minimum_required(VERSION 3.8)
project(platform_provided_remap_topology_microros_pkg)

# Content between markers will be preserved if codegen is rerun

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclc REQUIRED)
find_package(rcutils REQUIRED)
find_package(platform_provided_remap_topology_cpp_pkg_interfaces REQUIRED)
find_package(turtlesim REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_executable(proc_mon_exe src/base_code/proc_mon_runner.c src/user_code/proc_mon_src.c src/base_code/proc_mon_base_src.c)
ament_target_dependencies(proc_mon_exe rclc rcutils platform_provided_remap_topology_cpp_pkg_interfaces turtlesim)

install(TARGETS
    proc_mon_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
