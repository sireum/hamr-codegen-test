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

add_library(proc_fast_lib STATIC src/base_code/proc_fast_base_src.cpp src/base_code/proc_fast_ctor.cpp src/user_code/proc_fast_src.cpp)
set_target_properties(proc_fast_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_fast_lib rclcpp periods_cpp_pkg_interfaces)
target_include_directories(proc_fast_lib PUBLIC include)
if(DEFINED proc_fast_EXTRA_SOURCES)
    target_sources(proc_fast_lib PRIVATE ${proc_fast_EXTRA_SOURCES})
endif()
if(DEFINED proc_fast_EXTRA_LIBRARIES)
    target_link_libraries(proc_fast_lib ${proc_fast_EXTRA_LIBRARIES})
endif()
add_executable(proc_fast_exe src/base_code/proc_fast_runner.cpp)
target_link_libraries(proc_fast_exe proc_fast_lib)
ament_target_dependencies(proc_fast_exe rclcpp periods_cpp_pkg_interfaces)

add_library(proc_half_lib STATIC src/base_code/proc_half_base_src.cpp src/base_code/proc_half_ctor.cpp src/user_code/proc_half_src.cpp)
set_target_properties(proc_half_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_half_lib rclcpp periods_cpp_pkg_interfaces)
target_include_directories(proc_half_lib PUBLIC include)
if(DEFINED proc_half_EXTRA_SOURCES)
    target_sources(proc_half_lib PRIVATE ${proc_half_EXTRA_SOURCES})
endif()
if(DEFINED proc_half_EXTRA_LIBRARIES)
    target_link_libraries(proc_half_lib ${proc_half_EXTRA_LIBRARIES})
endif()
add_executable(proc_half_exe src/base_code/proc_half_runner.cpp)
target_link_libraries(proc_half_exe proc_half_lib)
ament_target_dependencies(proc_half_exe rclcpp periods_cpp_pkg_interfaces)

add_library(proc_odd_lib STATIC src/base_code/proc_odd_base_src.cpp src/base_code/proc_odd_ctor.cpp src/user_code/proc_odd_src.cpp)
set_target_properties(proc_odd_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_odd_lib rclcpp periods_cpp_pkg_interfaces)
target_include_directories(proc_odd_lib PUBLIC include)
if(DEFINED proc_odd_EXTRA_SOURCES)
    target_sources(proc_odd_lib PRIVATE ${proc_odd_EXTRA_SOURCES})
endif()
if(DEFINED proc_odd_EXTRA_LIBRARIES)
    target_link_libraries(proc_odd_lib ${proc_odd_EXTRA_LIBRARIES})
endif()
add_executable(proc_odd_exe src/base_code/proc_odd_runner.cpp)
target_link_libraries(proc_odd_exe proc_odd_lib)
ament_target_dependencies(proc_odd_exe rclcpp periods_cpp_pkg_interfaces)

add_library(proc_slow_lib STATIC src/base_code/proc_slow_base_src.cpp src/base_code/proc_slow_ctor.cpp src/user_code/proc_slow_src.cpp)
set_target_properties(proc_slow_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_slow_lib rclcpp periods_cpp_pkg_interfaces)
target_include_directories(proc_slow_lib PUBLIC include)
if(DEFINED proc_slow_EXTRA_SOURCES)
    target_sources(proc_slow_lib PRIVATE ${proc_slow_EXTRA_SOURCES})
endif()
if(DEFINED proc_slow_EXTRA_LIBRARIES)
    target_link_libraries(proc_slow_lib ${proc_slow_EXTRA_LIBRARIES})
endif()
add_executable(proc_slow_exe src/base_code/proc_slow_runner.cpp)
target_link_libraries(proc_slow_exe proc_slow_lib)
ament_target_dependencies(proc_slow_exe rclcpp periods_cpp_pkg_interfaces)

add_library(proc_counter_lib STATIC src/base_code/proc_counter_base_src.cpp src/base_code/proc_counter_ctor.cpp src/user_code/proc_counter_src.cpp)
set_target_properties(proc_counter_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_counter_lib rclcpp periods_cpp_pkg_interfaces)
target_include_directories(proc_counter_lib PUBLIC include)
if(DEFINED proc_counter_EXTRA_SOURCES)
    target_sources(proc_counter_lib PRIVATE ${proc_counter_EXTRA_SOURCES})
endif()
if(DEFINED proc_counter_EXTRA_LIBRARIES)
    target_link_libraries(proc_counter_lib ${proc_counter_EXTRA_LIBRARIES})
endif()
add_executable(proc_counter_exe src/base_code/proc_counter_runner.cpp)
target_link_libraries(proc_counter_exe proc_counter_lib)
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
