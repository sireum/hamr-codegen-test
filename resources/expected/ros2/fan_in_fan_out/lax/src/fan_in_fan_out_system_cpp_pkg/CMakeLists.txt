cmake_minimum_required(VERSION 3.8)
project(fan_in_fan_out_system_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/fan_in_fan_out_system_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(fan_in_fan_out_system_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(fanIn_producer1_lib STATIC src/base_code/fanIn_producer1_base_src.cpp src/base_code/fanIn_producer1_ctor.cpp src/user_code/fanIn_producer1_src.cpp)
set_target_properties(fanIn_producer1_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanIn_producer1_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanIn_producer1_lib PUBLIC include)
if(DEFINED fanIn_producer1_EXTRA_SOURCES)
    target_sources(fanIn_producer1_lib PRIVATE ${fanIn_producer1_EXTRA_SOURCES})
endif()
if(DEFINED fanIn_producer1_EXTRA_LIBRARIES)
    target_link_libraries(fanIn_producer1_lib ${fanIn_producer1_EXTRA_LIBRARIES})
endif()
add_executable(fanIn_producer1_exe src/base_code/fanIn_producer1_runner.cpp)
target_link_libraries(fanIn_producer1_exe fanIn_producer1_lib)
ament_target_dependencies(fanIn_producer1_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

add_library(fanIn_producer2_lib STATIC src/base_code/fanIn_producer2_base_src.cpp src/base_code/fanIn_producer2_ctor.cpp src/user_code/fanIn_producer2_src.cpp)
set_target_properties(fanIn_producer2_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanIn_producer2_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanIn_producer2_lib PUBLIC include)
if(DEFINED fanIn_producer2_EXTRA_SOURCES)
    target_sources(fanIn_producer2_lib PRIVATE ${fanIn_producer2_EXTRA_SOURCES})
endif()
if(DEFINED fanIn_producer2_EXTRA_LIBRARIES)
    target_link_libraries(fanIn_producer2_lib ${fanIn_producer2_EXTRA_LIBRARIES})
endif()
add_executable(fanIn_producer2_exe src/base_code/fanIn_producer2_runner.cpp)
target_link_libraries(fanIn_producer2_exe fanIn_producer2_lib)
ament_target_dependencies(fanIn_producer2_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

add_library(fanIn_consumer_lib STATIC src/base_code/fanIn_consumer_base_src.cpp src/base_code/fanIn_consumer_ctor.cpp src/user_code/fanIn_consumer_src.cpp)
set_target_properties(fanIn_consumer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanIn_consumer_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanIn_consumer_lib PUBLIC include)
if(DEFINED fanIn_consumer_EXTRA_SOURCES)
    target_sources(fanIn_consumer_lib PRIVATE ${fanIn_consumer_EXTRA_SOURCES})
endif()
if(DEFINED fanIn_consumer_EXTRA_LIBRARIES)
    target_link_libraries(fanIn_consumer_lib ${fanIn_consumer_EXTRA_LIBRARIES})
endif()
add_executable(fanIn_consumer_exe src/base_code/fanIn_consumer_runner.cpp)
target_link_libraries(fanIn_consumer_exe fanIn_consumer_lib)
ament_target_dependencies(fanIn_consumer_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

add_library(fanOut_producer_lib STATIC src/base_code/fanOut_producer_base_src.cpp src/base_code/fanOut_producer_ctor.cpp src/user_code/fanOut_producer_src.cpp)
set_target_properties(fanOut_producer_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanOut_producer_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanOut_producer_lib PUBLIC include)
if(DEFINED fanOut_producer_EXTRA_SOURCES)
    target_sources(fanOut_producer_lib PRIVATE ${fanOut_producer_EXTRA_SOURCES})
endif()
if(DEFINED fanOut_producer_EXTRA_LIBRARIES)
    target_link_libraries(fanOut_producer_lib ${fanOut_producer_EXTRA_LIBRARIES})
endif()
add_executable(fanOut_producer_exe src/base_code/fanOut_producer_runner.cpp)
target_link_libraries(fanOut_producer_exe fanOut_producer_lib)
ament_target_dependencies(fanOut_producer_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

add_library(fanOut_consumer1_lib STATIC src/base_code/fanOut_consumer1_base_src.cpp src/base_code/fanOut_consumer1_ctor.cpp src/user_code/fanOut_consumer1_src.cpp)
set_target_properties(fanOut_consumer1_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanOut_consumer1_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanOut_consumer1_lib PUBLIC include)
if(DEFINED fanOut_consumer1_EXTRA_SOURCES)
    target_sources(fanOut_consumer1_lib PRIVATE ${fanOut_consumer1_EXTRA_SOURCES})
endif()
if(DEFINED fanOut_consumer1_EXTRA_LIBRARIES)
    target_link_libraries(fanOut_consumer1_lib ${fanOut_consumer1_EXTRA_LIBRARIES})
endif()
add_executable(fanOut_consumer1_exe src/base_code/fanOut_consumer1_runner.cpp)
target_link_libraries(fanOut_consumer1_exe fanOut_consumer1_lib)
ament_target_dependencies(fanOut_consumer1_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

add_library(fanOut_consumer2_lib STATIC src/base_code/fanOut_consumer2_base_src.cpp src/base_code/fanOut_consumer2_ctor.cpp src/user_code/fanOut_consumer2_src.cpp)
set_target_properties(fanOut_consumer2_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(fanOut_consumer2_lib rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)
target_include_directories(fanOut_consumer2_lib PUBLIC include)
if(DEFINED fanOut_consumer2_EXTRA_SOURCES)
    target_sources(fanOut_consumer2_lib PRIVATE ${fanOut_consumer2_EXTRA_SOURCES})
endif()
if(DEFINED fanOut_consumer2_EXTRA_LIBRARIES)
    target_link_libraries(fanOut_consumer2_lib ${fanOut_consumer2_EXTRA_LIBRARIES})
endif()
add_executable(fanOut_consumer2_exe src/base_code/fanOut_consumer2_runner.cpp)
target_link_libraries(fanOut_consumer2_exe fanOut_consumer2_lib)
ament_target_dependencies(fanOut_consumer2_exe rclcpp fan_in_fan_out_system_cpp_pkg_interfaces)

install(TARGETS
    fanIn_producer1_exe
    fanIn_producer2_exe
    fanIn_consumer_exe
    fanOut_producer_exe
    fanOut_consumer1_exe
    fanOut_consumer2_exe
    DESTINATION lib/${PROJECT_NAME}
)

ament_package()
