cmake_minimum_required(VERSION 3.8)
project(native_names_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/native_names_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(native_names_cpp_pkg_interfaces REQUIRED)
find_package(turtlesim REQUIRED)
find_package(geometry_msgs REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(proc_producer_lib STATIC src/base_code/proc_producer_base_src.cpp src/base_code/proc_producer_ctor.cpp src/user_code/proc_producer_src.cpp)
set_target_properties(proc_producer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_producer_lib rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)
target_include_directories(proc_producer_lib PUBLIC include)
if(DEFINED proc_producer_EXTRA_SOURCES)
    target_sources(proc_producer_lib PRIVATE ${proc_producer_EXTRA_SOURCES})
endif()
if(DEFINED proc_producer_EXTRA_LIBRARIES)
    target_link_libraries(proc_producer_lib ${proc_producer_EXTRA_LIBRARIES})
endif()
add_executable(proc_producer_exe src/base_code/proc_producer_runner.cpp)
target_link_libraries(proc_producer_exe proc_producer_lib)
ament_target_dependencies(proc_producer_exe rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)

add_library(proc_consumer_lib STATIC src/base_code/proc_consumer_base_src.cpp src/base_code/proc_consumer_ctor.cpp src/user_code/proc_consumer_src.cpp)
set_target_properties(proc_consumer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_consumer_lib rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)
target_include_directories(proc_consumer_lib PUBLIC include)
if(DEFINED proc_consumer_EXTRA_SOURCES)
    target_sources(proc_consumer_lib PRIVATE ${proc_consumer_EXTRA_SOURCES})
endif()
if(DEFINED proc_consumer_EXTRA_LIBRARIES)
    target_link_libraries(proc_consumer_lib ${proc_consumer_EXTRA_LIBRARIES})
endif()
add_executable(proc_consumer_exe src/base_code/proc_consumer_runner.cpp)
target_link_libraries(proc_consumer_exe proc_consumer_lib)
ament_target_dependencies(proc_consumer_exe rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)

install(TARGETS
    proc_producer_exe
    proc_consumer_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # native_names_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_producer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_producer_test test/proc_producer_test.cpp)
        target_link_libraries(proc_producer_test proc_producer_lib)
        ament_target_dependencies(proc_producer_test rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)
        if(DEFINED proc_producer_TEST_LIBRARIES)
            target_link_libraries(proc_producer_test ${proc_producer_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_consumer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_consumer_test test/proc_consumer_test.cpp)
        target_link_libraries(proc_consumer_test proc_consumer_lib)
        ament_target_dependencies(proc_consumer_test rclcpp native_names_cpp_pkg_interfaces turtlesim geometry_msgs)
        if(DEFINED proc_consumer_TEST_LIBRARIES)
            target_link_libraries(proc_consumer_test ${proc_consumer_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
