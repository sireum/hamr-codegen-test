cmake_minimum_required(VERSION 3.8)
project(dispatch_baseline_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/dispatch_baseline_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(dispatch_baseline_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(proc_source_lib STATIC src/base_code/proc_source_base_src.cpp src/base_code/proc_source_ctor.cpp src/user_code/proc_source_src.cpp)
set_target_properties(proc_source_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_source_lib rclcpp dispatch_baseline_cpp_pkg_interfaces)
target_include_directories(proc_source_lib PUBLIC include)
if(DEFINED proc_source_EXTRA_SOURCES)
    target_sources(proc_source_lib PRIVATE ${proc_source_EXTRA_SOURCES})
endif()
if(DEFINED proc_source_EXTRA_LIBRARIES)
    target_link_libraries(proc_source_lib ${proc_source_EXTRA_LIBRARIES})
endif()
add_executable(proc_source_exe src/base_code/proc_source_runner.cpp)
target_link_libraries(proc_source_exe proc_source_lib)
ament_target_dependencies(proc_source_exe rclcpp dispatch_baseline_cpp_pkg_interfaces)

add_library(proc_ssink_lib STATIC src/base_code/proc_ssink_base_src.cpp src/base_code/proc_ssink_ctor.cpp src/user_code/proc_ssink_src.cpp)
set_target_properties(proc_ssink_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_ssink_lib rclcpp dispatch_baseline_cpp_pkg_interfaces)
target_include_directories(proc_ssink_lib PUBLIC include)
if(DEFINED proc_ssink_EXTRA_SOURCES)
    target_sources(proc_ssink_lib PRIVATE ${proc_ssink_EXTRA_SOURCES})
endif()
if(DEFINED proc_ssink_EXTRA_LIBRARIES)
    target_link_libraries(proc_ssink_lib ${proc_ssink_EXTRA_LIBRARIES})
endif()
add_executable(proc_ssink_exe src/base_code/proc_ssink_runner.cpp)
target_link_libraries(proc_ssink_exe proc_ssink_lib)
ament_target_dependencies(proc_ssink_exe rclcpp dispatch_baseline_cpp_pkg_interfaces)

add_library(proc_psink_lib STATIC src/base_code/proc_psink_base_src.cpp src/base_code/proc_psink_ctor.cpp src/user_code/proc_psink_src.cpp)
set_target_properties(proc_psink_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_psink_lib rclcpp dispatch_baseline_cpp_pkg_interfaces)
target_include_directories(proc_psink_lib PUBLIC include)
if(DEFINED proc_psink_EXTRA_SOURCES)
    target_sources(proc_psink_lib PRIVATE ${proc_psink_EXTRA_SOURCES})
endif()
if(DEFINED proc_psink_EXTRA_LIBRARIES)
    target_link_libraries(proc_psink_lib ${proc_psink_EXTRA_LIBRARIES})
endif()
add_executable(proc_psink_exe src/base_code/proc_psink_runner.cpp)
target_link_libraries(proc_psink_exe proc_psink_lib)
ament_target_dependencies(proc_psink_exe rclcpp dispatch_baseline_cpp_pkg_interfaces)

add_library(proc_monitor_lib STATIC src/base_code/proc_monitor_base_src.cpp src/base_code/proc_monitor_ctor.cpp src/user_code/proc_monitor_src.cpp)
set_target_properties(proc_monitor_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_monitor_lib rclcpp dispatch_baseline_cpp_pkg_interfaces)
target_include_directories(proc_monitor_lib PUBLIC include)
if(DEFINED proc_monitor_EXTRA_SOURCES)
    target_sources(proc_monitor_lib PRIVATE ${proc_monitor_EXTRA_SOURCES})
endif()
if(DEFINED proc_monitor_EXTRA_LIBRARIES)
    target_link_libraries(proc_monitor_lib ${proc_monitor_EXTRA_LIBRARIES})
endif()
add_executable(proc_monitor_exe src/base_code/proc_monitor_runner.cpp)
target_link_libraries(proc_monitor_exe proc_monitor_lib)
ament_target_dependencies(proc_monitor_exe rclcpp dispatch_baseline_cpp_pkg_interfaces)

install(TARGETS
    proc_source_exe
    proc_ssink_exe
    proc_psink_exe
    proc_monitor_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
