cmake_minimum_required(VERSION 3.8)
project(gumbox_types_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/gumbox_types_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(gumbox_types_cpp_pkg_interfaces REQUIRED)
find_package(turtlesim REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(gumbox_types_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(gumbox_types_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(gumbox_types_cpp_pkg_enum_converter rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)

add_library(proc_producer_lib STATIC src/base_code/proc_producer_base_src.cpp src/base_code/proc_producer_ctor.cpp src/user_code/proc_producer_src.cpp)
set_target_properties(proc_producer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_producer_lib rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
target_include_directories(proc_producer_lib PUBLIC include)
target_link_libraries(proc_producer_lib gumbox_types_cpp_pkg_enum_converter)
if(DEFINED proc_producer_EXTRA_SOURCES)
    target_sources(proc_producer_lib PRIVATE ${proc_producer_EXTRA_SOURCES})
endif()
if(DEFINED proc_producer_EXTRA_LIBRARIES)
    target_link_libraries(proc_producer_lib ${proc_producer_EXTRA_LIBRARIES})
endif()
add_executable(proc_producer_exe src/base_code/proc_producer_runner.cpp)
target_link_libraries(proc_producer_exe proc_producer_lib)
ament_target_dependencies(proc_producer_exe rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)

add_library(proc_consumer_lib STATIC src/base_code/proc_consumer_base_src.cpp src/base_code/proc_consumer_ctor.cpp src/user_code/proc_consumer_src.cpp)
set_target_properties(proc_consumer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_consumer_lib rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
target_include_directories(proc_consumer_lib PUBLIC include)
target_link_libraries(proc_consumer_lib gumbox_types_cpp_pkg_enum_converter)
if(DEFINED proc_consumer_EXTRA_SOURCES)
    target_sources(proc_consumer_lib PRIVATE ${proc_consumer_EXTRA_SOURCES})
endif()
if(DEFINED proc_consumer_EXTRA_LIBRARIES)
    target_link_libraries(proc_consumer_lib ${proc_consumer_EXTRA_LIBRARIES})
endif()
add_executable(proc_consumer_exe src/base_code/proc_consumer_runner.cpp)
target_link_libraries(proc_consumer_exe proc_consumer_lib)
ament_target_dependencies(proc_consumer_exe rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)

add_library(proc_invariantOnly_lib STATIC src/base_code/proc_invariantOnly_base_src.cpp src/base_code/proc_invariantOnly_ctor.cpp src/user_code/proc_invariantOnly_src.cpp)
set_target_properties(proc_invariantOnly_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_invariantOnly_lib rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
target_include_directories(proc_invariantOnly_lib PUBLIC include)
target_link_libraries(proc_invariantOnly_lib gumbox_types_cpp_pkg_enum_converter)
if(DEFINED proc_invariantOnly_EXTRA_SOURCES)
    target_sources(proc_invariantOnly_lib PRIVATE ${proc_invariantOnly_EXTRA_SOURCES})
endif()
if(DEFINED proc_invariantOnly_EXTRA_LIBRARIES)
    target_link_libraries(proc_invariantOnly_lib ${proc_invariantOnly_EXTRA_LIBRARIES})
endif()
add_executable(proc_invariantOnly_exe src/base_code/proc_invariantOnly_runner.cpp)
target_link_libraries(proc_invariantOnly_exe proc_invariantOnly_lib)
ament_target_dependencies(proc_invariantOnly_exe rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)

add_library(proc_mirrorReader_lib STATIC src/base_code/proc_mirrorReader_base_src.cpp src/base_code/proc_mirrorReader_ctor.cpp src/user_code/proc_mirrorReader_src.cpp)
set_target_properties(proc_mirrorReader_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_mirrorReader_lib rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
target_include_directories(proc_mirrorReader_lib PUBLIC include)
target_link_libraries(proc_mirrorReader_lib gumbox_types_cpp_pkg_enum_converter)
if(DEFINED proc_mirrorReader_EXTRA_SOURCES)
    target_sources(proc_mirrorReader_lib PRIVATE ${proc_mirrorReader_EXTRA_SOURCES})
endif()
if(DEFINED proc_mirrorReader_EXTRA_LIBRARIES)
    target_link_libraries(proc_mirrorReader_lib ${proc_mirrorReader_EXTRA_LIBRARIES})
endif()
add_executable(proc_mirrorReader_exe src/base_code/proc_mirrorReader_runner.cpp)
target_link_libraries(proc_mirrorReader_exe proc_mirrorReader_lib)
ament_target_dependencies(proc_mirrorReader_exe rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)

install(TARGETS
    proc_producer_exe
    proc_consumer_exe
    proc_invariantOnly_exe
    proc_mirrorReader_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # gumbox_types_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_producer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_producer_test test/proc_producer_test.cpp)
        target_link_libraries(proc_producer_test proc_producer_lib)
        ament_target_dependencies(proc_producer_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
        if(DEFINED proc_producer_TEST_LIBRARIES)
            target_link_libraries(proc_producer_test ${proc_producer_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_consumer_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_consumer_test test/proc_consumer_test.cpp)
        target_link_libraries(proc_consumer_test proc_consumer_lib)
        ament_target_dependencies(proc_consumer_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
        if(DEFINED proc_consumer_TEST_LIBRARIES)
            target_link_libraries(proc_consumer_test ${proc_consumer_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_invariantOnly_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_invariantOnly_test test/proc_invariantOnly_test.cpp)
        target_link_libraries(proc_invariantOnly_test proc_invariantOnly_lib)
        ament_target_dependencies(proc_invariantOnly_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
        if(DEFINED proc_invariantOnly_TEST_LIBRARIES)
            target_link_libraries(proc_invariantOnly_test ${proc_invariantOnly_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_mirrorReader_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_mirrorReader_test test/proc_mirrorReader_test.cpp)
        target_link_libraries(proc_mirrorReader_test proc_mirrorReader_lib)
        ament_target_dependencies(proc_mirrorReader_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
        if(DEFINED proc_mirrorReader_TEST_LIBRARIES)
            target_link_libraries(proc_mirrorReader_test ${proc_mirrorReader_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
