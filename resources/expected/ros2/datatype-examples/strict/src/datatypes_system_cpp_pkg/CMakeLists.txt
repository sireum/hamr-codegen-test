cmake_minimum_required(VERSION 3.8)
project(datatypes_system_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/datatypes_system_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(datatypes_system_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(datatypes_system_cpp_pkg_enum_converter STATIC src/base_code/enum_converter.cpp)
set_target_properties(datatypes_system_cpp_pkg_enum_converter PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(datatypes_system_cpp_pkg_enum_converter rclcpp datatypes_system_cpp_pkg_interfaces)

add_library(producer_producer_lib STATIC src/base_code/producer_producer_base_src.cpp src/base_code/producer_producer_ctor.cpp src/user_code/producer_producer_src.cpp)
set_target_properties(producer_producer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(producer_producer_lib rclcpp datatypes_system_cpp_pkg_interfaces)
target_include_directories(producer_producer_lib PUBLIC include)
target_link_libraries(producer_producer_lib datatypes_system_cpp_pkg_enum_converter)
if(DEFINED producer_producer_EXTRA_SOURCES)
    target_sources(producer_producer_lib PRIVATE ${producer_producer_EXTRA_SOURCES})
endif()
if(DEFINED producer_producer_EXTRA_LIBRARIES)
    target_link_libraries(producer_producer_lib ${producer_producer_EXTRA_LIBRARIES})
endif()
add_executable(producer_producer_exe src/base_code/producer_producer_runner.cpp)
target_link_libraries(producer_producer_exe producer_producer_lib)
ament_target_dependencies(producer_producer_exe rclcpp datatypes_system_cpp_pkg_interfaces)

add_library(consumer_consumer_lib STATIC src/base_code/consumer_consumer_base_src.cpp src/base_code/consumer_consumer_ctor.cpp src/user_code/consumer_consumer_src.cpp)
set_target_properties(consumer_consumer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(consumer_consumer_lib rclcpp datatypes_system_cpp_pkg_interfaces)
target_include_directories(consumer_consumer_lib PUBLIC include)
target_link_libraries(consumer_consumer_lib datatypes_system_cpp_pkg_enum_converter)
if(DEFINED consumer_consumer_EXTRA_SOURCES)
    target_sources(consumer_consumer_lib PRIVATE ${consumer_consumer_EXTRA_SOURCES})
endif()
if(DEFINED consumer_consumer_EXTRA_LIBRARIES)
    target_link_libraries(consumer_consumer_lib ${consumer_consumer_EXTRA_LIBRARIES})
endif()
add_executable(consumer_consumer_exe src/base_code/consumer_consumer_runner.cpp)
target_link_libraries(consumer_consumer_exe consumer_consumer_lib)
ament_target_dependencies(consumer_consumer_exe rclcpp datatypes_system_cpp_pkg_interfaces)

install(TARGETS
    producer_producer_exe
    consumer_consumer_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
