cmake_minimum_required(VERSION 3.8)
project(temp_control_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/temp_control_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(temp_control_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(temp_control_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(temp_control_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(temp_control_cpp_pkg_enum_converter rclcpp temp_control_cpp_pkg_interfaces)

add_library(tcp_tempSensor_lib STATIC src/base_code/tcp_tempSensor_base_src.cpp src/base_code/tcp_tempSensor_ctor.cpp src/user_code/tcp_tempSensor_src.cpp)
set_target_properties(tcp_tempSensor_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_tempSensor_lib rclcpp temp_control_cpp_pkg_interfaces)
target_include_directories(tcp_tempSensor_lib PUBLIC include)
target_link_libraries(tcp_tempSensor_lib temp_control_cpp_pkg_enum_converter)
if(DEFINED tcp_tempSensor_EXTRA_SOURCES)
    target_sources(tcp_tempSensor_lib PRIVATE ${tcp_tempSensor_EXTRA_SOURCES})
endif()
if(DEFINED tcp_tempSensor_EXTRA_LIBRARIES)
    target_link_libraries(tcp_tempSensor_lib ${tcp_tempSensor_EXTRA_LIBRARIES})
endif()
add_executable(tcp_tempSensor_exe src/base_code/tcp_tempSensor_runner.cpp)
target_link_libraries(tcp_tempSensor_exe tcp_tempSensor_lib)
ament_target_dependencies(tcp_tempSensor_exe rclcpp temp_control_cpp_pkg_interfaces)

add_library(tcp_tempControl_lib STATIC src/base_code/tcp_tempControl_base_src.cpp src/base_code/tcp_tempControl_ctor.cpp src/user_code/tcp_tempControl_src.cpp)
set_target_properties(tcp_tempControl_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_tempControl_lib rclcpp temp_control_cpp_pkg_interfaces)
target_include_directories(tcp_tempControl_lib PUBLIC include)
target_link_libraries(tcp_tempControl_lib temp_control_cpp_pkg_enum_converter)
if(DEFINED tcp_tempControl_EXTRA_SOURCES)
    target_sources(tcp_tempControl_lib PRIVATE ${tcp_tempControl_EXTRA_SOURCES})
endif()
if(DEFINED tcp_tempControl_EXTRA_LIBRARIES)
    target_link_libraries(tcp_tempControl_lib ${tcp_tempControl_EXTRA_LIBRARIES})
endif()
add_executable(tcp_tempControl_exe src/base_code/tcp_tempControl_runner.cpp)
target_link_libraries(tcp_tempControl_exe tcp_tempControl_lib)
ament_target_dependencies(tcp_tempControl_exe rclcpp temp_control_cpp_pkg_interfaces)

add_library(tcp_fan_lib STATIC src/base_code/tcp_fan_base_src.cpp src/base_code/tcp_fan_ctor.cpp src/user_code/tcp_fan_src.cpp)
set_target_properties(tcp_fan_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_fan_lib rclcpp temp_control_cpp_pkg_interfaces)
target_include_directories(tcp_fan_lib PUBLIC include)
target_link_libraries(tcp_fan_lib temp_control_cpp_pkg_enum_converter)
if(DEFINED tcp_fan_EXTRA_SOURCES)
    target_sources(tcp_fan_lib PRIVATE ${tcp_fan_EXTRA_SOURCES})
endif()
if(DEFINED tcp_fan_EXTRA_LIBRARIES)
    target_link_libraries(tcp_fan_lib ${tcp_fan_EXTRA_LIBRARIES})
endif()
add_executable(tcp_fan_exe src/base_code/tcp_fan_runner.cpp)
target_link_libraries(tcp_fan_exe tcp_fan_lib)
ament_target_dependencies(tcp_fan_exe rclcpp temp_control_cpp_pkg_interfaces)

add_library(tcp_opInterface_lib STATIC src/base_code/tcp_opInterface_base_src.cpp src/base_code/tcp_opInterface_ctor.cpp src/user_code/tcp_opInterface_src.cpp)
set_target_properties(tcp_opInterface_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_opInterface_lib rclcpp temp_control_cpp_pkg_interfaces)
target_include_directories(tcp_opInterface_lib PUBLIC include)
target_link_libraries(tcp_opInterface_lib temp_control_cpp_pkg_enum_converter)
if(DEFINED tcp_opInterface_EXTRA_SOURCES)
    target_sources(tcp_opInterface_lib PRIVATE ${tcp_opInterface_EXTRA_SOURCES})
endif()
if(DEFINED tcp_opInterface_EXTRA_LIBRARIES)
    target_link_libraries(tcp_opInterface_lib ${tcp_opInterface_EXTRA_LIBRARIES})
endif()
add_executable(tcp_opInterface_exe src/base_code/tcp_opInterface_runner.cpp)
target_link_libraries(tcp_opInterface_exe tcp_opInterface_lib)
ament_target_dependencies(tcp_opInterface_exe rclcpp temp_control_cpp_pkg_interfaces)

install(TARGETS
    tcp_tempSensor_exe
    tcp_tempControl_exe
    tcp_fan_exe
    tcp_opInterface_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # temp_control_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/tcp_tempSensor_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(tcp_tempSensor_test test/tcp_tempSensor_test.cpp)
        target_link_libraries(tcp_tempSensor_test tcp_tempSensor_lib)
        ament_target_dependencies(tcp_tempSensor_test rclcpp temp_control_cpp_pkg_interfaces)
        if(DEFINED tcp_tempSensor_TEST_LIBRARIES)
            target_link_libraries(tcp_tempSensor_test ${tcp_tempSensor_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/tcp_tempControl_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(tcp_tempControl_test test/tcp_tempControl_test.cpp)
        target_link_libraries(tcp_tempControl_test tcp_tempControl_lib)
        ament_target_dependencies(tcp_tempControl_test rclcpp temp_control_cpp_pkg_interfaces)
        if(DEFINED tcp_tempControl_TEST_LIBRARIES)
            target_link_libraries(tcp_tempControl_test ${tcp_tempControl_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/tcp_fan_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(tcp_fan_test test/tcp_fan_test.cpp)
        target_link_libraries(tcp_fan_test tcp_fan_lib)
        ament_target_dependencies(tcp_fan_test rclcpp temp_control_cpp_pkg_interfaces)
        if(DEFINED tcp_fan_TEST_LIBRARIES)
            target_link_libraries(tcp_fan_test ${tcp_fan_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/tcp_opInterface_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(tcp_opInterface_test test/tcp_opInterface_test.cpp)
        target_link_libraries(tcp_opInterface_test tcp_opInterface_lib)
        ament_target_dependencies(tcp_opInterface_test rclcpp temp_control_cpp_pkg_interfaces)
        if(DEFINED tcp_opInterface_TEST_LIBRARIES)
            target_link_libraries(tcp_opInterface_test ${tcp_opInterface_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
