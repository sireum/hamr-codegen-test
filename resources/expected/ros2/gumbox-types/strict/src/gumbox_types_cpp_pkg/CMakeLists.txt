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
    # The C GUMBOX (include/gumbox_types_cpp_pkg/gumbox and src/gumbox, regenerated) of the nodes with contracts, and
    # each such node's generated property test, test/<node>_gumbox_test.cpp, built as <node>_gumbox_test
    # (milestone 3 of doc/CppPythonTestingAndMonitoring-design.md).  They fetch RapidCheck: build with
    # -DHAMR_PROPERTY_TESTS=OFF to leave them out (an offline build without the source override below).
    option(HAMR_PROPERTY_TESTS "Build the C GUMBOX property tests (fetches RapidCheck)" ON)
    if(HAMR_PROPERTY_TESTS)
    if(CMAKE_VERSION VERSION_LESS 3.15)
        message(FATAL_ERROR "The C GUMBOX property tests need CMake 3.15 or later (FetchContent, generator expressions); build with -DHAMR_PROPERTY_TESTS=OFF")
    endif()
    find_package(Threads REQUIRED)
    add_library(gumbox_types_cpp_pkg_gumbox STATIC
        src/gumbox/hamr_desc.c
        src/gumbox/hamr_codec.c
        src/gumbox/hamr_rawbits.c
        src/gumbox/hamr_replay.c
        src/gumbox/hamr_codec_sergen_json.c
        src/gumbox/hamr_gumbox_invariants.c
        src/gumbox/gx_TypesSystem_Instance_proc_producer_gumbox.c
        src/gumbox/gx_TypesSystem_Instance_proc_consumer_gumbox.c
        src/gumbox/gx_TypesSystem_Instance_proc_invariantOnly_gumbox.c
        src/gumbox/gx_TypesSystem_Instance_proc_mirrorReader_gumbox.c
        src/gumbox/hamr_gumbox_desc.c
        src/gumbox/hamr_gumbox_sergen_json.c)
    set_target_properties(gumbox_types_cpp_pkg_gumbox PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON C_EXTENSIONS OFF
        POSITION_INDEPENDENT_CODE ON)
    target_include_directories(gumbox_types_cpp_pkg_gumbox PUBLIC include/gumbox_types_cpp_pkg/gumbox)
    target_link_libraries(gumbox_types_cpp_pkg_gumbox PUBLIC Threads::Threads)
    # the C GUMBOX's float semantics: no contraction of float expressions (and no -ffast-math), in the C GUMBOX
    # and in the C++ that links it
    target_compile_options(gumbox_types_cpp_pkg_gumbox PUBLIC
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
    ament_add_ros_isolated_gtest(proc_producer_gumbox_test test/proc_producer_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(proc_producer_gumbox_test proc_producer_lib gumbox_types_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(proc_producer_gumbox_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
    target_compile_features(proc_producer_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED proc_producer_TEST_LIBRARIES)
        target_link_libraries(proc_producer_gumbox_test ${proc_producer_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/proc_producer_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/proc_producer_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET proc_producer_test)
        target_link_libraries(proc_producer_test gumbox_types_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of proc_producer for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_proc_producer "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_producer_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_producer_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_producer_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_producer_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_proc_producer "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_producer_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_producer_src.hpp")
    endif()
    target_compile_definitions(proc_producer_gumbox_test PRIVATE HAMR_IMPLEMENTATION_proc_producer="${HAMR_IMPLEMENTATION_proc_producer}")
    if(TARGET proc_producer_test)
        target_compile_definitions(proc_producer_test PRIVATE HAMR_IMPLEMENTATION_proc_producer="${HAMR_IMPLEMENTATION_proc_producer}")
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(proc_consumer_gumbox_test test/proc_consumer_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(proc_consumer_gumbox_test proc_consumer_lib gumbox_types_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(proc_consumer_gumbox_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
    target_compile_features(proc_consumer_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED proc_consumer_TEST_LIBRARIES)
        target_link_libraries(proc_consumer_gumbox_test ${proc_consumer_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/proc_consumer_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/proc_consumer_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET proc_consumer_test)
        target_link_libraries(proc_consumer_test gumbox_types_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of proc_consumer for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_proc_consumer "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_consumer_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_consumer_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_consumer_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_consumer_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_proc_consumer "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_consumer_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_consumer_src.hpp")
    endif()
    target_compile_definitions(proc_consumer_gumbox_test PRIVATE HAMR_IMPLEMENTATION_proc_consumer="${HAMR_IMPLEMENTATION_proc_consumer}")
    if(TARGET proc_consumer_test)
        target_compile_definitions(proc_consumer_test PRIVATE HAMR_IMPLEMENTATION_proc_consumer="${HAMR_IMPLEMENTATION_proc_consumer}")
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(proc_invariantOnly_gumbox_test test/proc_invariantOnly_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(proc_invariantOnly_gumbox_test proc_invariantOnly_lib gumbox_types_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(proc_invariantOnly_gumbox_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
    target_compile_features(proc_invariantOnly_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED proc_invariantOnly_TEST_LIBRARIES)
        target_link_libraries(proc_invariantOnly_gumbox_test ${proc_invariantOnly_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/proc_invariantOnly_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/proc_invariantOnly_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET proc_invariantOnly_test)
        target_link_libraries(proc_invariantOnly_test gumbox_types_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of proc_invariantOnly for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_proc_invariantOnly "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_invariantOnly_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_invariantOnly_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_invariantOnly_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_invariantOnly_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_proc_invariantOnly "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_invariantOnly_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_invariantOnly_src.hpp")
    endif()
    target_compile_definitions(proc_invariantOnly_gumbox_test PRIVATE HAMR_IMPLEMENTATION_proc_invariantOnly="${HAMR_IMPLEMENTATION_proc_invariantOnly}")
    if(TARGET proc_invariantOnly_test)
        target_compile_definitions(proc_invariantOnly_test PRIVATE HAMR_IMPLEMENTATION_proc_invariantOnly="${HAMR_IMPLEMENTATION_proc_invariantOnly}")
    endif()
    # its own main: the crash supervisor's (hamr_gumbox_supervisor_gtest.hpp)
    ament_add_ros_isolated_gtest(proc_mirrorReader_gumbox_test test/proc_mirrorReader_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(proc_mirrorReader_gumbox_test proc_mirrorReader_lib gumbox_types_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(proc_mirrorReader_gumbox_test rclcpp gumbox_types_cpp_pkg_interfaces turtlesim)
    target_compile_features(proc_mirrorReader_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED proc_mirrorReader_TEST_LIBRARIES)
        target_link_libraries(proc_mirrorReader_gumbox_test ${proc_mirrorReader_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/proc_mirrorReader_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/proc_mirrorReader_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET proc_mirrorReader_test)
        target_link_libraries(proc_mirrorReader_test gumbox_types_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of proc_mirrorReader for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_proc_mirrorReader "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_mirrorReader_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_mirrorReader_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_mirrorReader_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_mirrorReader_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_proc_mirrorReader "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_mirrorReader_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/gumbox_types_cpp_pkg/user_headers/proc_mirrorReader_src.hpp")
    endif()
    target_compile_definitions(proc_mirrorReader_gumbox_test PRIVATE HAMR_IMPLEMENTATION_proc_mirrorReader="${HAMR_IMPLEMENTATION_proc_mirrorReader}")
    if(TARGET proc_mirrorReader_test)
        target_compile_definitions(proc_mirrorReader_test PRIVATE HAMR_IMPLEMENTATION_proc_mirrorReader="${HAMR_IMPLEMENTATION_proc_mirrorReader}")
    endif()
    endif()
endif()

ament_package()
