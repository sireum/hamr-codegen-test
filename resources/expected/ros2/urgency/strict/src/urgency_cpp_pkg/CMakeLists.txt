cmake_minimum_required(VERSION 3.8)
project(urgency_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/urgency_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(urgency_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(p_producer_lib STATIC src/base_code/p_producer_base_src.cpp src/base_code/p_producer_ctor.cpp src/user_code/p_producer_src.cpp)
set_target_properties(p_producer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(p_producer_lib rclcpp urgency_cpp_pkg_interfaces)
target_include_directories(p_producer_lib PUBLIC include)
if(DEFINED p_producer_EXTRA_SOURCES)
    target_sources(p_producer_lib PRIVATE ${p_producer_EXTRA_SOURCES})
endif()
if(DEFINED p_producer_EXTRA_LIBRARIES)
    target_link_libraries(p_producer_lib ${p_producer_EXTRA_LIBRARIES})
endif()
add_executable(p_producer_exe src/base_code/p_producer_runner.cpp)
target_link_libraries(p_producer_exe p_producer_lib)
ament_target_dependencies(p_producer_exe rclcpp urgency_cpp_pkg_interfaces)

add_library(p_consumer_default_lib STATIC src/base_code/p_consumer_default_base_src.cpp src/base_code/p_consumer_default_ctor.cpp src/user_code/p_consumer_default_src.cpp)
set_target_properties(p_consumer_default_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(p_consumer_default_lib rclcpp urgency_cpp_pkg_interfaces)
target_include_directories(p_consumer_default_lib PUBLIC include)
if(DEFINED p_consumer_default_EXTRA_SOURCES)
    target_sources(p_consumer_default_lib PRIVATE ${p_consumer_default_EXTRA_SOURCES})
endif()
if(DEFINED p_consumer_default_EXTRA_LIBRARIES)
    target_link_libraries(p_consumer_default_lib ${p_consumer_default_EXTRA_LIBRARIES})
endif()
add_executable(p_consumer_default_exe src/base_code/p_consumer_default_runner.cpp)
target_link_libraries(p_consumer_default_exe p_consumer_default_lib)
ament_target_dependencies(p_consumer_default_exe rclcpp urgency_cpp_pkg_interfaces)

add_library(p_consumer_dispatch_trigger_1_2x_lib STATIC src/base_code/p_consumer_dispatch_trigger_1_2x_base_src.cpp src/base_code/p_consumer_dispatch_trigger_1_2x_ctor.cpp src/user_code/p_consumer_dispatch_trigger_1_2x_src.cpp)
set_target_properties(p_consumer_dispatch_trigger_1_2x_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(p_consumer_dispatch_trigger_1_2x_lib rclcpp urgency_cpp_pkg_interfaces)
target_include_directories(p_consumer_dispatch_trigger_1_2x_lib PUBLIC include)
if(DEFINED p_consumer_dispatch_trigger_1_2x_EXTRA_SOURCES)
    target_sources(p_consumer_dispatch_trigger_1_2x_lib PRIVATE ${p_consumer_dispatch_trigger_1_2x_EXTRA_SOURCES})
endif()
if(DEFINED p_consumer_dispatch_trigger_1_2x_EXTRA_LIBRARIES)
    target_link_libraries(p_consumer_dispatch_trigger_1_2x_lib ${p_consumer_dispatch_trigger_1_2x_EXTRA_LIBRARIES})
endif()
add_executable(p_consumer_dispatch_trigger_1_2x_exe src/base_code/p_consumer_dispatch_trigger_1_2x_runner.cpp)
target_link_libraries(p_consumer_dispatch_trigger_1_2x_exe p_consumer_dispatch_trigger_1_2x_lib)
ament_target_dependencies(p_consumer_dispatch_trigger_1_2x_exe rclcpp urgency_cpp_pkg_interfaces)

add_library(p_consumer_dispatch_trigger_2_3x_lib STATIC src/base_code/p_consumer_dispatch_trigger_2_3x_base_src.cpp src/base_code/p_consumer_dispatch_trigger_2_3x_ctor.cpp src/user_code/p_consumer_dispatch_trigger_2_3x_src.cpp)
set_target_properties(p_consumer_dispatch_trigger_2_3x_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(p_consumer_dispatch_trigger_2_3x_lib rclcpp urgency_cpp_pkg_interfaces)
target_include_directories(p_consumer_dispatch_trigger_2_3x_lib PUBLIC include)
if(DEFINED p_consumer_dispatch_trigger_2_3x_EXTRA_SOURCES)
    target_sources(p_consumer_dispatch_trigger_2_3x_lib PRIVATE ${p_consumer_dispatch_trigger_2_3x_EXTRA_SOURCES})
endif()
if(DEFINED p_consumer_dispatch_trigger_2_3x_EXTRA_LIBRARIES)
    target_link_libraries(p_consumer_dispatch_trigger_2_3x_lib ${p_consumer_dispatch_trigger_2_3x_EXTRA_LIBRARIES})
endif()
add_executable(p_consumer_dispatch_trigger_2_3x_exe src/base_code/p_consumer_dispatch_trigger_2_3x_runner.cpp)
target_link_libraries(p_consumer_dispatch_trigger_2_3x_exe p_consumer_dispatch_trigger_2_3x_lib)
ament_target_dependencies(p_consumer_dispatch_trigger_2_3x_exe rclcpp urgency_cpp_pkg_interfaces)

add_library(p_consumer_dispatch_trigger_1_3x_lib STATIC src/base_code/p_consumer_dispatch_trigger_1_3x_base_src.cpp src/base_code/p_consumer_dispatch_trigger_1_3x_ctor.cpp src/user_code/p_consumer_dispatch_trigger_1_3x_src.cpp)
set_target_properties(p_consumer_dispatch_trigger_1_3x_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(p_consumer_dispatch_trigger_1_3x_lib rclcpp urgency_cpp_pkg_interfaces)
target_include_directories(p_consumer_dispatch_trigger_1_3x_lib PUBLIC include)
if(DEFINED p_consumer_dispatch_trigger_1_3x_EXTRA_SOURCES)
    target_sources(p_consumer_dispatch_trigger_1_3x_lib PRIVATE ${p_consumer_dispatch_trigger_1_3x_EXTRA_SOURCES})
endif()
if(DEFINED p_consumer_dispatch_trigger_1_3x_EXTRA_LIBRARIES)
    target_link_libraries(p_consumer_dispatch_trigger_1_3x_lib ${p_consumer_dispatch_trigger_1_3x_EXTRA_LIBRARIES})
endif()
add_executable(p_consumer_dispatch_trigger_1_3x_exe src/base_code/p_consumer_dispatch_trigger_1_3x_runner.cpp)
target_link_libraries(p_consumer_dispatch_trigger_1_3x_exe p_consumer_dispatch_trigger_1_3x_lib)
ament_target_dependencies(p_consumer_dispatch_trigger_1_3x_exe rclcpp urgency_cpp_pkg_interfaces)

install(TARGETS
    p_producer_exe
    p_consumer_default_exe
    p_consumer_dispatch_trigger_1_2x_exe
    p_consumer_dispatch_trigger_2_3x_exe
    p_consumer_dispatch_trigger_1_3x_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # urgency_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/p_producer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(p_producer_test test/p_producer_test.cpp)
        target_link_libraries(p_producer_test p_producer_lib)
        ament_target_dependencies(p_producer_test rclcpp urgency_cpp_pkg_interfaces)
        if(DEFINED p_producer_TEST_LIBRARIES)
            target_link_libraries(p_producer_test ${p_producer_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/p_consumer_default_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(p_consumer_default_test test/p_consumer_default_test.cpp)
        target_link_libraries(p_consumer_default_test p_consumer_default_lib)
        ament_target_dependencies(p_consumer_default_test rclcpp urgency_cpp_pkg_interfaces)
        if(DEFINED p_consumer_default_TEST_LIBRARIES)
            target_link_libraries(p_consumer_default_test ${p_consumer_default_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/p_consumer_dispatch_trigger_1_2x_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(p_consumer_dispatch_trigger_1_2x_test test/p_consumer_dispatch_trigger_1_2x_test.cpp)
        target_link_libraries(p_consumer_dispatch_trigger_1_2x_test p_consumer_dispatch_trigger_1_2x_lib)
        ament_target_dependencies(p_consumer_dispatch_trigger_1_2x_test rclcpp urgency_cpp_pkg_interfaces)
        if(DEFINED p_consumer_dispatch_trigger_1_2x_TEST_LIBRARIES)
            target_link_libraries(p_consumer_dispatch_trigger_1_2x_test ${p_consumer_dispatch_trigger_1_2x_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/p_consumer_dispatch_trigger_2_3x_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(p_consumer_dispatch_trigger_2_3x_test test/p_consumer_dispatch_trigger_2_3x_test.cpp)
        target_link_libraries(p_consumer_dispatch_trigger_2_3x_test p_consumer_dispatch_trigger_2_3x_lib)
        ament_target_dependencies(p_consumer_dispatch_trigger_2_3x_test rclcpp urgency_cpp_pkg_interfaces)
        if(DEFINED p_consumer_dispatch_trigger_2_3x_TEST_LIBRARIES)
            target_link_libraries(p_consumer_dispatch_trigger_2_3x_test ${p_consumer_dispatch_trigger_2_3x_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/p_consumer_dispatch_trigger_1_3x_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(p_consumer_dispatch_trigger_1_3x_test test/p_consumer_dispatch_trigger_1_3x_test.cpp)
        target_link_libraries(p_consumer_dispatch_trigger_1_3x_test p_consumer_dispatch_trigger_1_3x_lib)
        ament_target_dependencies(p_consumer_dispatch_trigger_1_3x_test rclcpp urgency_cpp_pkg_interfaces)
        if(DEFINED p_consumer_dispatch_trigger_1_3x_TEST_LIBRARIES)
            target_link_libraries(p_consumer_dispatch_trigger_1_3x_test ${p_consumer_dispatch_trigger_1_3x_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
