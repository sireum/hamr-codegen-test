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

add_library(proc_left_lib STATIC src/base_code/proc_left_base_src.cpp src/base_code/proc_left_ctor.cpp src/user_code/proc_left_src.cpp)
set_target_properties(proc_left_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_left_lib rclcpp hybrid_dispatch_cpp_pkg_interfaces)
target_include_directories(proc_left_lib PUBLIC include)
if(DEFINED proc_left_EXTRA_SOURCES)
    target_sources(proc_left_lib PRIVATE ${proc_left_EXTRA_SOURCES})
endif()
if(DEFINED proc_left_EXTRA_LIBRARIES)
    target_link_libraries(proc_left_lib ${proc_left_EXTRA_LIBRARIES})
endif()
add_executable(proc_left_exe src/base_code/proc_left_runner.cpp)
target_link_libraries(proc_left_exe proc_left_lib)
ament_target_dependencies(proc_left_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_library(proc_right_lib STATIC src/base_code/proc_right_base_src.cpp src/base_code/proc_right_ctor.cpp src/user_code/proc_right_src.cpp)
set_target_properties(proc_right_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_right_lib rclcpp hybrid_dispatch_cpp_pkg_interfaces)
target_include_directories(proc_right_lib PUBLIC include)
if(DEFINED proc_right_EXTRA_SOURCES)
    target_sources(proc_right_lib PRIVATE ${proc_right_EXTRA_SOURCES})
endif()
if(DEFINED proc_right_EXTRA_LIBRARIES)
    target_link_libraries(proc_right_lib ${proc_right_EXTRA_LIBRARIES})
endif()
add_executable(proc_right_exe src/base_code/proc_right_runner.cpp)
target_link_libraries(proc_right_exe proc_right_lib)
ament_target_dependencies(proc_right_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_library(proc_ctrl_lib STATIC src/base_code/proc_ctrl_base_src.cpp src/base_code/proc_ctrl_ctor.cpp src/user_code/proc_ctrl_src.cpp)
set_target_properties(proc_ctrl_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_ctrl_lib rclcpp hybrid_dispatch_cpp_pkg_interfaces)
target_include_directories(proc_ctrl_lib PUBLIC include)
if(DEFINED proc_ctrl_EXTRA_SOURCES)
    target_sources(proc_ctrl_lib PRIVATE ${proc_ctrl_EXTRA_SOURCES})
endif()
if(DEFINED proc_ctrl_EXTRA_LIBRARIES)
    target_link_libraries(proc_ctrl_lib ${proc_ctrl_EXTRA_LIBRARIES})
endif()
add_executable(proc_ctrl_exe src/base_code/proc_ctrl_runner.cpp)
target_link_libraries(proc_ctrl_exe proc_ctrl_lib)
ament_target_dependencies(proc_ctrl_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_library(proc_pacer_lib STATIC src/base_code/proc_pacer_base_src.cpp src/base_code/proc_pacer_ctor.cpp src/user_code/proc_pacer_src.cpp)
set_target_properties(proc_pacer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_pacer_lib rclcpp hybrid_dispatch_cpp_pkg_interfaces)
target_include_directories(proc_pacer_lib PUBLIC include)
if(DEFINED proc_pacer_EXTRA_SOURCES)
    target_sources(proc_pacer_lib PRIVATE ${proc_pacer_EXTRA_SOURCES})
endif()
if(DEFINED proc_pacer_EXTRA_LIBRARIES)
    target_link_libraries(proc_pacer_lib ${proc_pacer_EXTRA_LIBRARIES})
endif()
add_executable(proc_pacer_exe src/base_code/proc_pacer_runner.cpp)
target_link_libraries(proc_pacer_exe proc_pacer_lib)
ament_target_dependencies(proc_pacer_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

add_library(proc_sink_lib STATIC src/base_code/proc_sink_base_src.cpp src/base_code/proc_sink_ctor.cpp src/user_code/proc_sink_src.cpp)
set_target_properties(proc_sink_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_sink_lib rclcpp hybrid_dispatch_cpp_pkg_interfaces)
target_include_directories(proc_sink_lib PUBLIC include)
if(DEFINED proc_sink_EXTRA_SOURCES)
    target_sources(proc_sink_lib PRIVATE ${proc_sink_EXTRA_SOURCES})
endif()
if(DEFINED proc_sink_EXTRA_LIBRARIES)
    target_link_libraries(proc_sink_lib ${proc_sink_EXTRA_LIBRARIES})
endif()
add_executable(proc_sink_exe src/base_code/proc_sink_runner.cpp)
target_link_libraries(proc_sink_exe proc_sink_lib)
ament_target_dependencies(proc_sink_exe rclcpp hybrid_dispatch_cpp_pkg_interfaces)

install(TARGETS
    proc_left_exe
    proc_right_exe
    proc_ctrl_exe
    proc_pacer_exe
    proc_sink_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # hybrid_dispatch_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_left_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_left_test test/proc_left_test.cpp)
        target_link_libraries(proc_left_test proc_left_lib)
        ament_target_dependencies(proc_left_test rclcpp hybrid_dispatch_cpp_pkg_interfaces)
        if(DEFINED proc_left_TEST_LIBRARIES)
            target_link_libraries(proc_left_test ${proc_left_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_right_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_right_test test/proc_right_test.cpp)
        target_link_libraries(proc_right_test proc_right_lib)
        ament_target_dependencies(proc_right_test rclcpp hybrid_dispatch_cpp_pkg_interfaces)
        if(DEFINED proc_right_TEST_LIBRARIES)
            target_link_libraries(proc_right_test ${proc_right_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_ctrl_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_ctrl_test test/proc_ctrl_test.cpp)
        target_link_libraries(proc_ctrl_test proc_ctrl_lib)
        ament_target_dependencies(proc_ctrl_test rclcpp hybrid_dispatch_cpp_pkg_interfaces)
        if(DEFINED proc_ctrl_TEST_LIBRARIES)
            target_link_libraries(proc_ctrl_test ${proc_ctrl_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_pacer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_pacer_test test/proc_pacer_test.cpp)
        target_link_libraries(proc_pacer_test proc_pacer_lib)
        ament_target_dependencies(proc_pacer_test rclcpp hybrid_dispatch_cpp_pkg_interfaces)
        if(DEFINED proc_pacer_TEST_LIBRARIES)
            target_link_libraries(proc_pacer_test ${proc_pacer_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_sink_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_sink_test test/proc_sink_test.cpp)
        target_link_libraries(proc_sink_test proc_sink_lib)
        ament_target_dependencies(proc_sink_test rclcpp hybrid_dispatch_cpp_pkg_interfaces)
        if(DEFINED proc_sink_TEST_LIBRARIES)
            target_link_libraries(proc_sink_test ${proc_sink_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
