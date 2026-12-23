cmake_minimum_required(VERSION 3.8)
project(turtle_control_logging_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/turtle_control_logging_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(turtle_control_logging_cpp_pkg_interfaces REQUIRED)
find_package(turtlesim REQUIRED)
find_package(geometry_msgs REQUIRED)
find_package(rcl_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(turtle_control_logging_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(turtle_control_logging_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(turtle_control_logging_cpp_pkg_enum_converter rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)

add_library(proc_pilot_lib STATIC src/base_code/proc_pilot_base_src.cpp src/base_code/proc_pilot_ctor.cpp src/user_code/proc_pilot_src.cpp)
set_target_properties(proc_pilot_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_pilot_lib rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)
target_include_directories(proc_pilot_lib PUBLIC include)
target_link_libraries(proc_pilot_lib turtle_control_logging_cpp_pkg_enum_converter)
if(DEFINED proc_pilot_EXTRA_SOURCES)
    target_sources(proc_pilot_lib PRIVATE ${proc_pilot_EXTRA_SOURCES})
endif()
if(DEFINED proc_pilot_EXTRA_LIBRARIES)
    target_link_libraries(proc_pilot_lib ${proc_pilot_EXTRA_LIBRARIES})
endif()
add_executable(proc_pilot_exe src/base_code/proc_pilot_runner.cpp)
target_link_libraries(proc_pilot_exe proc_pilot_lib)
ament_target_dependencies(proc_pilot_exe rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)

add_library(proc_logger_lib STATIC src/base_code/proc_logger_base_src.cpp src/base_code/proc_logger_ctor.cpp src/user_code/proc_logger_src.cpp)
set_target_properties(proc_logger_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_logger_lib rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)
target_include_directories(proc_logger_lib PUBLIC include)
target_link_libraries(proc_logger_lib turtle_control_logging_cpp_pkg_enum_converter)
if(DEFINED proc_logger_EXTRA_SOURCES)
    target_sources(proc_logger_lib PRIVATE ${proc_logger_EXTRA_SOURCES})
endif()
if(DEFINED proc_logger_EXTRA_LIBRARIES)
    target_link_libraries(proc_logger_lib ${proc_logger_EXTRA_LIBRARIES})
endif()
add_executable(proc_logger_exe src/base_code/proc_logger_runner.cpp)
target_link_libraries(proc_logger_exe proc_logger_lib)
ament_target_dependencies(proc_logger_exe rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)

install(TARGETS
    proc_pilot_exe
    proc_logger_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # turtle_control_logging_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_pilot_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_pilot_test test/proc_pilot_test.cpp)
        target_link_libraries(proc_pilot_test proc_pilot_lib)
        ament_target_dependencies(proc_pilot_test rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)
        if(DEFINED proc_pilot_TEST_LIBRARIES)
            target_link_libraries(proc_pilot_test ${proc_pilot_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_logger_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_logger_test test/proc_logger_test.cpp)
        target_link_libraries(proc_logger_test proc_logger_lib)
        ament_target_dependencies(proc_logger_test rclcpp turtle_control_logging_cpp_pkg_interfaces turtlesim geometry_msgs rcl_interfaces)
        if(DEFINED proc_logger_TEST_LIBRARIES)
            target_link_libraries(proc_logger_test ${proc_logger_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
