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

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # dispatch_baseline_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_source_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_source_test test/proc_source_test.cpp)
        target_link_libraries(proc_source_test proc_source_lib)
        ament_target_dependencies(proc_source_test rclcpp dispatch_baseline_cpp_pkg_interfaces)
        if(DEFINED proc_source_TEST_LIBRARIES)
            target_link_libraries(proc_source_test ${proc_source_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_ssink_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_ssink_test test/proc_ssink_test.cpp)
        target_link_libraries(proc_ssink_test proc_ssink_lib)
        ament_target_dependencies(proc_ssink_test rclcpp dispatch_baseline_cpp_pkg_interfaces)
        if(DEFINED proc_ssink_TEST_LIBRARIES)
            target_link_libraries(proc_ssink_test ${proc_ssink_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_psink_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_psink_test test/proc_psink_test.cpp)
        target_link_libraries(proc_psink_test proc_psink_lib)
        ament_target_dependencies(proc_psink_test rclcpp dispatch_baseline_cpp_pkg_interfaces)
        if(DEFINED proc_psink_TEST_LIBRARIES)
            target_link_libraries(proc_psink_test ${proc_psink_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_monitor_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_monitor_test test/proc_monitor_test.cpp)
        target_link_libraries(proc_monitor_test proc_monitor_lib)
        ament_target_dependencies(proc_monitor_test rclcpp dispatch_baseline_cpp_pkg_interfaces)
        if(DEFINED proc_monitor_TEST_LIBRARIES)
            target_link_libraries(proc_monitor_test ${proc_monitor_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
