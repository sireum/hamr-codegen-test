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
    # The C GUMBOX (include/isolette_cpp_pkg/gumbox and src/gumbox, regenerated) of the nodes with contracts, and
    # each such node's generated property test, test/<node>_gumbox_test.cpp, built as <node>_gumbox_test
    # (milestone 3 of doc/CppPythonTestingAndMonitoring-design.md).  They fetch RapidCheck: build with
    # -DHAMR_PROPERTY_TESTS=OFF to leave them out (an offline build without the source override below).
    option(HAMR_PROPERTY_TESTS "Build the C GUMBOX property tests (fetches RapidCheck)" ON)
    if(HAMR_PROPERTY_TESTS)
    if(CMAKE_VERSION VERSION_LESS 3.15)
        message(FATAL_ERROR "The C GUMBOX property tests need CMake 3.15 or later (FetchContent, generator expressions); build with -DHAMR_PROPERTY_TESTS=OFF")
    endif()
    find_package(Threads REQUIRED)
    add_library(isolette_cpp_pkg_gumbox STATIC
        src/gumbox/hamr_desc.c
        src/gumbox/hamr_codec.c
        src/gumbox/hamr_rawbits.c
        src/gumbox/hamr_replay.c
        src/gumbox/hamr_codec_sergen_json.c
        src/gumbox/gx_Isolette_System_Instance_temp_sensor_temp_sensor_gumbox.c
        src/gumbox/gx_Isolette_System_Instance_operator_interface_operator_interface_gumbox.c
        src/gumbox/gx_Isolette_System_Instance_thermostat_thermostat_gumbox.c
        src/gumbox/hamr_gumbox_desc.c
        src/gumbox/hamr_gumbox_sergen_json.c)
    set_target_properties(isolette_cpp_pkg_gumbox PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON C_EXTENSIONS OFF
        POSITION_INDEPENDENT_CODE ON)
    target_include_directories(isolette_cpp_pkg_gumbox PUBLIC include/isolette_cpp_pkg/gumbox)
    target_link_libraries(isolette_cpp_pkg_gumbox PUBLIC Threads::Threads)
    # the C GUMBOX's float semantics: no contraction of float expressions (and no -ffast-math), in the C GUMBOX
    # and in the C++ that links it
    target_compile_options(isolette_cpp_pkg_gumbox PUBLIC
        $<$<COMPILE_LANG_AND_ID:C,GNU,Clang,AppleClang>:-ffp-contract=off>
        $<$<COMPILE_LANG_AND_ID:CXX,GNU,Clang,AppleClang>:-ffp-contract=off>)
    # RapidCheck: the pinned commit's archive, hash-checked; for an offline build set
    # FETCHCONTENT_SOURCE_DIR_RAPIDCHECK to an unpacked copy of that commit.  Its tests, examples and test
    # framework integrations stay off (ament's googletest is the only one), and it is not installed.
    include(FetchContent)
    if(POLICY CMP0135)
        cmake_policy(SET CMP0135 NEW)
    endif()
    foreach(HAMR_RC_OPTION RC_ENABLE_TESTS RC_ENABLE_EXAMPLES RC_INSTALL_ALL_EXTRAS RC_ENABLE_GTEST RC_ENABLE_GMOCK
            RC_ENABLE_CATCH RC_ENABLE_DOCTEST RC_ENABLE_BOOST RC_ENABLE_BOOST_TEST)
        set(${HAMR_RC_OPTION} OFF CACHE BOOL "" FORCE)
    endforeach()
    FetchContent_Declare(rapidcheck
        URL https://github.com/emil-e/rapidcheck/archive/2c3c4365aca21ef4e612768fdc95b1ce8b39a651.tar.gz
        URL_HASH SHA256=d7c87d2a728b9cd7adec09aed44f34938cd1b0928b373f9b490c5b2f6d5ab9dc)
    FetchContent_GetProperties(rapidcheck)
    if(NOT rapidcheck_POPULATED)
        FetchContent_Populate(rapidcheck)
        add_subdirectory(${rapidcheck_SOURCE_DIR} ${rapidcheck_BINARY_DIR} EXCLUDE_FROM_ALL)
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(temp_sensor_temp_sensor_gumbox_test test/temp_sensor_temp_sensor_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(temp_sensor_temp_sensor_gumbox_test temp_sensor_temp_sensor_lib isolette_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(temp_sensor_temp_sensor_gumbox_test rclcpp isolette_cpp_pkg_interfaces)
    target_compile_features(temp_sensor_temp_sensor_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED temp_sensor_temp_sensor_TEST_LIBRARIES)
        target_link_libraries(temp_sensor_temp_sensor_gumbox_test ${temp_sensor_temp_sensor_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/temp_sensor_temp_sensor_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/temp_sensor_temp_sensor_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET temp_sensor_temp_sensor_test)
        target_link_libraries(temp_sensor_temp_sensor_test isolette_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of temp_sensor_temp_sensor for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_temp_sensor_temp_sensor "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/temp_sensor_temp_sensor_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/temp_sensor_temp_sensor_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/temp_sensor_temp_sensor_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/temp_sensor_temp_sensor_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_temp_sensor_temp_sensor "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/temp_sensor_temp_sensor_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/temp_sensor_temp_sensor_src.hpp")
    endif()
    target_compile_definitions(temp_sensor_temp_sensor_gumbox_test PRIVATE HAMR_IMPLEMENTATION_temp_sensor_temp_sensor="${HAMR_IMPLEMENTATION_temp_sensor_temp_sensor}")
    if(TARGET temp_sensor_temp_sensor_test)
        target_compile_definitions(temp_sensor_temp_sensor_test PRIVATE HAMR_IMPLEMENTATION_temp_sensor_temp_sensor="${HAMR_IMPLEMENTATION_temp_sensor_temp_sensor}")
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(operator_interface_operator_interface_gumbox_test test/operator_interface_operator_interface_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(operator_interface_operator_interface_gumbox_test operator_interface_operator_interface_lib isolette_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(operator_interface_operator_interface_gumbox_test rclcpp isolette_cpp_pkg_interfaces)
    target_compile_features(operator_interface_operator_interface_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED operator_interface_operator_interface_TEST_LIBRARIES)
        target_link_libraries(operator_interface_operator_interface_gumbox_test ${operator_interface_operator_interface_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/operator_interface_operator_interface_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/operator_interface_operator_interface_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET operator_interface_operator_interface_test)
        target_link_libraries(operator_interface_operator_interface_test isolette_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of operator_interface_operator_interface for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_operator_interface_operator_interface "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/operator_interface_operator_interface_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/operator_interface_operator_interface_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/operator_interface_operator_interface_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/operator_interface_operator_interface_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_operator_interface_operator_interface "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/operator_interface_operator_interface_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/operator_interface_operator_interface_src.hpp")
    endif()
    target_compile_definitions(operator_interface_operator_interface_gumbox_test PRIVATE HAMR_IMPLEMENTATION_operator_interface_operator_interface="${HAMR_IMPLEMENTATION_operator_interface_operator_interface}")
    if(TARGET operator_interface_operator_interface_test)
        target_compile_definitions(operator_interface_operator_interface_test PRIVATE HAMR_IMPLEMENTATION_operator_interface_operator_interface="${HAMR_IMPLEMENTATION_operator_interface_operator_interface}")
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(thermostat_thermostat_gumbox_test test/thermostat_thermostat_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(thermostat_thermostat_gumbox_test thermostat_thermostat_lib isolette_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(thermostat_thermostat_gumbox_test rclcpp isolette_cpp_pkg_interfaces)
    target_compile_features(thermostat_thermostat_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED thermostat_thermostat_TEST_LIBRARIES)
        target_link_libraries(thermostat_thermostat_gumbox_test ${thermostat_thermostat_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/thermostat_thermostat_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/thermostat_thermostat_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET thermostat_thermostat_test)
        target_link_libraries(thermostat_thermostat_test isolette_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of thermostat_thermostat for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_thermostat_thermostat "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/thermostat_thermostat_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/thermostat_thermostat_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/thermostat_thermostat_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/thermostat_thermostat_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_thermostat_thermostat "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/thermostat_thermostat_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/isolette_cpp_pkg/user_headers/thermostat_thermostat_src.hpp")
    endif()
    target_compile_definitions(thermostat_thermostat_gumbox_test PRIVATE HAMR_IMPLEMENTATION_thermostat_thermostat="${HAMR_IMPLEMENTATION_thermostat_thermostat}")
    if(TARGET thermostat_thermostat_test)
        target_compile_definitions(thermostat_thermostat_test PRIVATE HAMR_IMPLEMENTATION_thermostat_thermostat="${HAMR_IMPLEMENTATION_thermostat_thermostat}")
    endif()
    endif()
endif()

ament_package()
