// Milestone 3 fixture (3a'): the temperature controller's user code meets its contracts (as the Slang fixture of
// the JVM oracle does), unless fixture::fault selects one of its deliberate faults -- the broken variants the
// property tests must find (doc/CppPythonTestingAndMonitoring-design.md, milestone 3).  The tests reach the user
// code through these globals.
#pragma once

#include <cstdlib>
#include <string>

namespace fixture {

enum class Fault {
    None,
    // tempControl
    Boundary,             // low <= latest (not <) forces the fan Off: TC_Req_03 broken at latest == low
    MissedStateUpdate,    // handle_setPoint does not store the set point: setPointChanged broken
    WrongOutput,          // a fan change sends the previous state: mustSendFanCmd broken
    NoSendBroken,         // handle_fanAck sends a fan command: noEventsSent broken
    GeneralBroken,        // handle_setPoint does not re-evaluate the fan: TC_Req_01/02 broken by one handler
    TwoFaults,            // Boundary and MissedStateUpdate together
    // tempSensor
    SensorInit,           // initialize sends 73, not defaultTempDegrees(): initializes broken
    SensorRange,          // timeTriggered sends 130: Sensor_Temperature_Range broken
    // opInterface
    OpInvalidSetPoint,    // sends a set point with low 40: SetPoint_Data_Invariant broken
    // milestone review: a fault that needs the configuration's test_reset() to show
    ResetDependent,       // after test_reset() (fixture::armed), a fan change sends the previous state, as WrongOutput
    // 3g: crashes, for the crash supervisor of the generated property test (selected by HAMR_FIXTURE_FAULT, below)
    CrashInHandler,       // handle_tempChanged raises SIGSEGV for a reading above 100
    CrashWhileShrinking,  // a reading above 110 first leaves the fan Off (TC_Req_02 broken), then raises SIGSEGV
    CrashInInitialize,    // initialize aborts
    CrashInTeardown,      // the node's context aborts as it shuts down
    ExitInHandler,        // handle_tempChanged exits with status 0 (std::_Exit) for a reading above 100
    CrashAtExit           // the test process aborts in its exit (a static destructor)
};

/// The fault named by HAMR_FIXTURE_FAULT, for a process that cannot set fixture::fault itself (the generated property
/// test, run by the fixture's Supervisor tests); None without it
inline Fault faultFromEnvironment() {
    const char *e = std::getenv("HAMR_FIXTURE_FAULT");
    const std::string s = e != nullptr ? e : "";
    if (s == "CrashInHandler") return Fault::CrashInHandler;
    if (s == "CrashWhileShrinking") return Fault::CrashWhileShrinking;
    if (s == "CrashInInitialize") return Fault::CrashInInitialize;
    if (s == "CrashInTeardown") return Fault::CrashInTeardown;
    if (s == "ExitInHandler") return Fault::ExitInHandler;
    if (s == "CrashAtExit") return Fault::CrashAtExit;
    return Fault::None;
}

inline Fault fault = faultFromEnvironment();

inline bool failedOnce = false;

inline bool armed = false;  // ResetDependent: set by the configuration's test_reset() (tcp_tempControl_gumbox_configs.hpp)  // CrashWhileShrinking: the first hot reading has broken the contract

inline bool has(Fault f) {
    return fault == f || (fault == Fault::TwoFaults && (f == Fault::Boundary || f == Fault::MissedStateUpdate));
}

inline int sensorStep = 0;  // tempSensor's reading cycle

}  // namespace fixture
