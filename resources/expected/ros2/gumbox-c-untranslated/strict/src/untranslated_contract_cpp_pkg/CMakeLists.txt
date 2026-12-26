cmake_minimum_required(VERSION 3.8)
project(untranslated_contract_cpp_pkg)

# Content between markers will be preserved if codegen is rerun

# Export compile commands (build/untranslated_contract_cpp_pkg/compile_commands.json with colcon's default
# layout) for editors' include paths, unless the build sets CMAKE_EXPORT_COMPILE_COMMANDS itself
if("${CMAKE_EXPORT_COMPILE_COMMANDS}" STREQUAL "")
    set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
endif()

if(CMAKE_COMPILER_IS_GNUCXX OR CMAKE_CXX_COMPILER_ID MATCHES "Clang")
    add_compile_options(-Wall -Wextra -Wpedantic)
endif()

find_package(ament_cmake REQUIRED)
find_package(rclcpp REQUIRED)
find_package(untranslated_contract_cpp_pkg_interfaces REQUIRED)

# Additions within these tags will be preserved when re-running Codegen

# Additions within these tags will be preserved when re-running Codegen

include_directories(include)

add_library(proc_sender_lib STATIC src/base_code/proc_sender_base_src.cpp src/base_code/proc_sender_ctor.cpp src/user_code/proc_sender_src.cpp)
set_target_properties(proc_sender_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_sender_lib rclcpp untranslated_contract_cpp_pkg_interfaces)
target_include_directories(proc_sender_lib PUBLIC include)
if(DEFINED proc_sender_EXTRA_SOURCES)
    target_sources(proc_sender_lib PRIVATE ${proc_sender_EXTRA_SOURCES})
endif()
if(DEFINED proc_sender_EXTRA_LIBRARIES)
    target_link_libraries(proc_sender_lib ${proc_sender_EXTRA_LIBRARIES})
endif()
add_executable(proc_sender_exe src/base_code/proc_sender_runner.cpp)
target_link_libraries(proc_sender_exe proc_sender_lib)
ament_target_dependencies(proc_sender_exe rclcpp untranslated_contract_cpp_pkg_interfaces)

add_library(proc_receiver_lib STATIC src/base_code/proc_receiver_base_src.cpp src/base_code/proc_receiver_ctor.cpp src/user_code/proc_receiver_src.cpp)
set_target_properties(proc_receiver_lib PROPERTIES POSITION_INDEPENDENT_CODE ON)
ament_target_dependencies(proc_receiver_lib rclcpp untranslated_contract_cpp_pkg_interfaces)
target_include_directories(proc_receiver_lib PUBLIC include)
if(DEFINED proc_receiver_EXTRA_SOURCES)
    target_sources(proc_receiver_lib PRIVATE ${proc_receiver_EXTRA_SOURCES})
endif()
if(DEFINED proc_receiver_EXTRA_LIBRARIES)
    target_link_libraries(proc_receiver_lib ${proc_receiver_EXTRA_LIBRARIES})
endif()
add_executable(proc_receiver_exe src/base_code/proc_receiver_runner.cpp)
target_link_libraries(proc_receiver_exe proc_receiver_lib)
ament_target_dependencies(proc_receiver_exe rclcpp untranslated_contract_cpp_pkg_interfaces)

install(TARGETS
    proc_sender_exe
    proc_receiver_exe
    DESTINATION lib/${PROJECT_NAME}
)

if(BUILD_TESTING)
    find_package(ament_cmake_gtest REQUIRED)
    find_package(ament_cmake_ros REQUIRED)
    # A node's test, test/<node>_test.cpp, is built when the file exists (adding or deleting one
    # reconfigures): a gtest run in an isolated ROS domain (an inherited ROS_DOMAIN_ID turns the isolation
    # off) that links the node's library and includes its test API,
    # untranslated_contract_cpp_pkg/test/<node>_test_api.hpp.  Define no <node>_test target yourself.
    # <node>_TEST_LIBRARIES, set in the preserved block above, adds libraries (another node's, for a test of
    # two node types).
    file(GLOB HAMR_NODE_TESTS CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/test/*_test.cpp")
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_sender_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_sender_test test/proc_sender_test.cpp)
        target_link_libraries(proc_sender_test proc_sender_lib)
        ament_target_dependencies(proc_sender_test rclcpp untranslated_contract_cpp_pkg_interfaces)
        if(DEFINED proc_sender_TEST_LIBRARIES)
            target_link_libraries(proc_sender_test ${proc_sender_TEST_LIBRARIES})
        endif()
    endif()
    if("${CMAKE_CURRENT_SOURCE_DIR}/test/proc_receiver_test.cpp" IN_LIST HAMR_NODE_TESTS)
        ament_add_ros_isolated_gtest(proc_receiver_test test/proc_receiver_test.cpp)
        target_link_libraries(proc_receiver_test proc_receiver_lib)
        ament_target_dependencies(proc_receiver_test rclcpp untranslated_contract_cpp_pkg_interfaces)
        if(DEFINED proc_receiver_TEST_LIBRARIES)
            target_link_libraries(proc_receiver_test ${proc_receiver_TEST_LIBRARIES})
        endif()
    endif()
    # The C GUMBOX (include/untranslated_contract_cpp_pkg/gumbox and src/gumbox, regenerated) of the nodes with contracts, and
    # each such node's generated property test, test/<node>_gumbox_test.cpp, built as <node>_gumbox_test
    # (milestone 3 of doc/CppPythonTestingAndMonitoring-design.md).  They fetch RapidCheck: build with
    # -DHAMR_PROPERTY_TESTS=OFF to leave them out (an offline build without the source override below).
    option(HAMR_PROPERTY_TESTS "Build the C GUMBOX property tests (fetches RapidCheck)" ON)
    if(HAMR_PROPERTY_TESTS)
    if(CMAKE_VERSION VERSION_LESS 3.15)
        message(FATAL_ERROR "The C GUMBOX property tests need CMake 3.15 or later (FetchContent, generator expressions); build with -DHAMR_PROPERTY_TESTS=OFF")
    endif()
    find_package(Threads REQUIRED)
    add_library(untranslated_contract_cpp_pkg_gumbox STATIC
        src/gumbox/hamr_desc.c
        src/gumbox/hamr_codec.c
        src/gumbox/hamr_rawbits.c
        src/gumbox/hamr_replay.c
        src/gumbox/hamr_codec_sergen_json.c
        src/gumbox/gx_UntranslatedSystem_Instance_proc_sender_gumbox.c
        src/gumbox/hamr_gumbox_desc.c
        src/gumbox/hamr_gumbox_sergen_json.c)
    set_target_properties(untranslated_contract_cpp_pkg_gumbox PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED ON C_EXTENSIONS OFF
        POSITION_INDEPENDENT_CODE ON)
    target_include_directories(untranslated_contract_cpp_pkg_gumbox PUBLIC include/untranslated_contract_cpp_pkg/gumbox)
    target_link_libraries(untranslated_contract_cpp_pkg_gumbox PUBLIC Threads::Threads)
    # the C GUMBOX's float semantics: no contraction of float expressions (and no -ffast-math), in the C GUMBOX
    # and in the C++ that links it
    target_compile_options(untranslated_contract_cpp_pkg_gumbox PUBLIC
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
    ament_add_ros_isolated_gtest(proc_sender_gumbox_test test/proc_sender_gumbox_test.cpp SKIP_LINKING_MAIN_LIBRARIES)
    target_link_libraries(proc_sender_gumbox_test proc_sender_lib untranslated_contract_cpp_pkg_gumbox rapidcheck)
    ament_target_dependencies(proc_sender_gumbox_test rclcpp untranslated_contract_cpp_pkg_interfaces)
    target_compile_features(proc_sender_gumbox_test PRIVATE cxx_std_17)
    if(DEFINED proc_sender_TEST_LIBRARIES)
        target_link_libraries(proc_sender_gumbox_test ${proc_sender_TEST_LIBRARIES})
    endif()
    # a replay test pasted into test/proc_sender_test.cpp runs the C GUMBOX harness, with the configurations' reset
    # (test/proc_sender_gumbox_configs.hpp, which includes the properties and RapidCheck)
    if(TARGET proc_sender_test)
        target_link_libraries(proc_sender_test untranslated_contract_cpp_pkg_gumbox rapidcheck)
    endif()
    # the implementation identity of proc_sender for its replay records (a mismatch only warns): its user source and
    # header's SHA-256, computed when CMake configures (editing either reconfigures)
    set(HAMR_IMPLEMENTATION_proc_sender "unknown")
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_sender_src.cpp" AND EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/include/untranslated_contract_cpp_pkg/user_headers/proc_sender_src.hpp")
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_sender_src.cpp" HAMR_IMPLEMENTATION_SRC)
        file(READ "${CMAKE_CURRENT_SOURCE_DIR}/include/untranslated_contract_cpp_pkg/user_headers/proc_sender_src.hpp" HAMR_IMPLEMENTATION_HDR)
        string(SHA256 HAMR_IMPLEMENTATION_proc_sender "${HAMR_IMPLEMENTATION_SRC}${HAMR_IMPLEMENTATION_HDR}")
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/user_code/proc_sender_src.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/include/untranslated_contract_cpp_pkg/user_headers/proc_sender_src.hpp")
    endif()
    target_compile_definitions(proc_sender_gumbox_test PRIVATE HAMR_IMPLEMENTATION_proc_sender="${HAMR_IMPLEMENTATION_proc_sender}")
    if(TARGET proc_sender_test)
        target_compile_definitions(proc_sender_test PRIVATE HAMR_IMPLEMENTATION_proc_sender="${HAMR_IMPLEMENTATION_proc_sender}")
    endif()
    endif()
endif()

ament_package()
