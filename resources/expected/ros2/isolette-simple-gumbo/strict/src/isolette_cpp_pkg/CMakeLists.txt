cmake_minimum_required(VERSION 3.8)
project(isolette_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/isolette_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(isolette_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(isolette_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(isolette_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(isolette_cpp_pkg_enum_converter rclcpp isolette_cpp_pkg_interfaces)

add_library(temp_sensor_temp_sensor_lib STATIC src/base_code/temp_sensor_temp_sensor_base_src.cpp src/base_code/temp_sensor_temp_sensor_ctor.cpp src/user_code/temp_sensor_temp_sensor_src.cpp)
set_target_properties(temp_sensor_temp_sensor_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(temp_sensor_temp_sensor_lib rclcpp isolette_cpp_pkg_interfaces)
target_include_directories(temp_sensor_temp_sensor_lib PUBLIC include)
target_link_libraries(temp_sensor_temp_sensor_lib isolette_cpp_pkg_enum_converter)
if(DEFINED temp_sensor_temp_sensor_EXTRA_SOURCES)
    target_sources(temp_sensor_temp_sensor_lib PRIVATE ${temp_sensor_temp_sensor_EXTRA_SOURCES})
endif()
if(DEFINED temp_sensor_temp_sensor_EXTRA_LIBRARIES)
    target_link_libraries(temp_sensor_temp_sensor_lib ${temp_sensor_temp_sensor_EXTRA_LIBRARIES})
endif()
add_executable(temp_sensor_temp_sensor_exe src/base_code/temp_sensor_temp_sensor_runner.cpp)
target_link_libraries(temp_sensor_temp_sensor_exe temp_sensor_temp_sensor_lib)
ament_target_dependencies(temp_sensor_temp_sensor_exe rclcpp isolette_cpp_pkg_interfaces)

add_library(operator_interface_operator_interface_lib STATIC src/base_code/operator_interface_operator_interface_base_src.cpp src/base_code/operator_interface_operator_interface_ctor.cpp src/user_code/operator_interface_operator_interface_src.cpp)
set_target_properties(operator_interface_operator_interface_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(operator_interface_operator_interface_lib rclcpp isolette_cpp_pkg_interfaces)
target_include_directories(operator_interface_operator_interface_lib PUBLIC include)
target_link_libraries(operator_interface_operator_interface_lib isolette_cpp_pkg_enum_converter)
if(DEFINED operator_interface_operator_interface_EXTRA_SOURCES)
    target_sources(operator_interface_operator_interface_lib PRIVATE ${operator_interface_operator_interface_EXTRA_SOURCES})
endif()
if(DEFINED operator_interface_operator_interface_EXTRA_LIBRARIES)
    target_link_libraries(operator_interface_operator_interface_lib ${operator_interface_operator_interface_EXTRA_LIBRARIES})
endif()
add_executable(operator_interface_operator_interface_exe src/base_code/operator_interface_operator_interface_runner.cpp)
target_link_libraries(operator_interface_operator_interface_exe operator_interface_operator_interface_lib)
ament_target_dependencies(operator_interface_operator_interface_exe rclcpp isolette_cpp_pkg_interfaces)

add_library(thermostat_thermostat_lib STATIC src/base_code/thermostat_thermostat_base_src.cpp src/base_code/thermostat_thermostat_ctor.cpp src/user_code/thermostat_thermostat_src.cpp)
set_target_properties(thermostat_thermostat_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(thermostat_thermostat_lib rclcpp isolette_cpp_pkg_interfaces)
target_include_directories(thermostat_thermostat_lib PUBLIC include)
target_link_libraries(thermostat_thermostat_lib isolette_cpp_pkg_enum_converter)
if(DEFINED thermostat_thermostat_EXTRA_SOURCES)
    target_sources(thermostat_thermostat_lib PRIVATE ${thermostat_thermostat_EXTRA_SOURCES})
endif()
if(DEFINED thermostat_thermostat_EXTRA_LIBRARIES)
    target_link_libraries(thermostat_thermostat_lib ${thermostat_thermostat_EXTRA_LIBRARIES})
endif()
add_executable(thermostat_thermostat_exe src/base_code/thermostat_thermostat_runner.cpp)
target_link_libraries(thermostat_thermostat_exe thermostat_thermostat_lib)
ament_target_dependencies(thermostat_thermostat_exe rclcpp isolette_cpp_pkg_interfaces)

add_library(heat_source_heat_source_lib STATIC src/base_code/heat_source_heat_source_base_src.cpp src/base_code/heat_source_heat_source_ctor.cpp src/user_code/heat_source_heat_source_src.cpp)
set_target_properties(heat_source_heat_source_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(heat_source_heat_source_lib rclcpp isolette_cpp_pkg_interfaces)
target_include_directories(heat_source_heat_source_lib PUBLIC include)
target_link_libraries(heat_source_heat_source_lib isolette_cpp_pkg_enum_converter)
if(DEFINED heat_source_heat_source_EXTRA_SOURCES)
    target_sources(heat_source_heat_source_lib PRIVATE ${heat_source_heat_source_EXTRA_SOURCES})
endif()
if(DEFINED heat_source_heat_source_EXTRA_LIBRARIES)
    target_link_libraries(heat_source_heat_source_lib ${heat_source_heat_source_EXTRA_LIBRARIES})
endif()
add_executable(heat_source_heat_source_exe src/base_code/heat_source_heat_source_runner.cpp)
target_link_libraries(heat_source_heat_source_exe heat_source_heat_source_lib)
ament_target_dependencies(heat_source_heat_source_exe rclcpp isolette_cpp_pkg_interfaces)

install(TARGETS
    temp_sensor_temp_sensor_exe
    operator_interface_operator_interface_exe
    thermostat_thermostat_exe
    heat_source_heat_source_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # isolette_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/temp_sensor_temp_sensor_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(temp_sensor_temp_sensor_test test/temp_sensor_temp_sensor_test.cpp)
        target_link_libraries(temp_sensor_temp_sensor_test temp_sensor_temp_sensor_lib)
        ament_target_dependencies(temp_sensor_temp_sensor_test rclcpp isolette_cpp_pkg_interfaces)
        if(DEFINED temp_sensor_temp_sensor_TEST_LIBRARIES)
            target_link_libraries(temp_sensor_temp_sensor_test ${temp_sensor_temp_sensor_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/operator_interface_operator_interface_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(operator_interface_operator_interface_test test/operator_interface_operator_interface_test.cpp)
        target_link_libraries(operator_interface_operator_interface_test operator_interface_operator_interface_lib)
        ament_target_dependencies(operator_interface_operator_interface_test rclcpp isolette_cpp_pkg_interfaces)
        if(DEFINED operator_interface_operator_interface_TEST_LIBRARIES)
            target_link_libraries(operator_interface_operator_interface_test ${operator_interface_operator_interface_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/thermostat_thermostat_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(thermostat_thermostat_test test/thermostat_thermostat_test.cpp)
        target_link_libraries(thermostat_thermostat_test thermostat_thermostat_lib)
        ament_target_dependencies(thermostat_thermostat_test rclcpp isolette_cpp_pkg_interfaces)
        if(DEFINED thermostat_thermostat_TEST_LIBRARIES)
            target_link_libraries(thermostat_thermostat_test ${thermostat_thermostat_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/heat_source_heat_source_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(heat_source_heat_source_test test/heat_source_heat_source_test.cpp)
        target_link_libraries(heat_source_heat_source_test heat_source_heat_source_lib)
        ament_target_dependencies(heat_source_heat_source_test rclcpp isolette_cpp_pkg_interfaces)
        if(DEFINED heat_source_heat_source_TEST_LIBRARIES)
            target_link_libraries(heat_source_heat_source_test ${heat_source_heat_source_TEST_LIBRARIES})
        endif()
    endif()
endif()

ament_package()
