cmake_minimum_required(VERSION 3.8)
project(temp_control_mixed_u_ros_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/temp_control_mixed_u_ros_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(temp_control_mixed_u_ros_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(temp_control_mixed_u_ros_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(temp_control_mixed_u_ros_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(temp_control_mixed_u_ros_cpp_pkg_enum_converter rclcpp temp_control_mixed_u_ros_cpp_pkg_interfaces)

add_library(tcp_fan_lib STATIC src/base_code/tcp_fan_base_src.cpp src/base_code/tcp_fan_ctor.cpp src/user_code/tcp_fan_src.cpp)
set_target_properties(tcp_fan_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_fan_lib rclcpp temp_control_mixed_u_ros_cpp_pkg_interfaces)
target_include_directories(tcp_fan_lib PUBLIC include)
target_link_libraries(tcp_fan_lib temp_control_mixed_u_ros_cpp_pkg_enum_converter)
if(DEFINED tcp_fan_EXTRA_SOURCES)
    target_sources(tcp_fan_lib PRIVATE ${tcp_fan_EXTRA_SOURCES})
endif()
if(DEFINED tcp_fan_EXTRA_LIBRARIES)
    target_link_libraries(tcp_fan_lib ${tcp_fan_EXTRA_LIBRARIES})
endif()
add_executable(tcp_fan_exe src/base_code/tcp_fan_runner.cpp)
target_link_libraries(tcp_fan_exe tcp_fan_lib)
ament_target_dependencies(tcp_fan_exe rclcpp temp_control_mixed_u_ros_cpp_pkg_interfaces)

add_library(tcp_opInterface_lib STATIC src/base_code/tcp_opInterface_base_src.cpp src/base_code/tcp_opInterface_ctor.cpp src/user_code/tcp_opInterface_src.cpp)
set_target_properties(tcp_opInterface_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(tcp_opInterface_lib rclcpp temp_control_mixed_u_ros_cpp_pkg_interfaces)
target_include_directories(tcp_opInterface_lib PUBLIC include)
target_link_libraries(tcp_opInterface_lib temp_control_mixed_u_ros_cpp_pkg_enum_converter)
if(DEFINED tcp_opInterface_EXTRA_SOURCES)
    target_sources(tcp_opInterface_lib PRIVATE ${tcp_opInterface_EXTRA_SOURCES})
endif()
if(DEFINED tcp_opInterface_EXTRA_LIBRARIES)
    target_link_libraries(tcp_opInterface_lib ${tcp_opInterface_EXTRA_LIBRARIES})
endif()
add_executable(tcp_opInterface_exe src/base_code/tcp_opInterface_runner.cpp)
target_link_libraries(tcp_opInterface_exe tcp_opInterface_lib)
ament_target_dependencies(tcp_opInterface_exe rclcpp temp_control_mixed_u_ros_cpp_pkg_interfaces)

install(TARGETS
    tcp_fan_exe
    tcp_opInterface_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
