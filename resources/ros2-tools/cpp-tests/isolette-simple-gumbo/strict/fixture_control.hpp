// Milestone 3 fixture (3a'): the Simple Isolette's user code meets its contracts (as the Slang fixture of the JVM
// oracle does), unless fixture::fault selects one of its deliberate faults -- the broken variants the property
// tests must find (doc/CppPythonTestingAndMonitoring-design.md, milestone 3).  The tests reach the user code
// through these globals.
#pragma once

namespace fixture {

enum class Fault {
    None,
    // thermostat
    Boundary,           // current <= lower (not <) turns the heat On: REQ_THERM_4 broken at current == lower
    MissedStateUpdate,  // lastCmd is not updated: lastCmd broken
    WrongOutput,        // the display shows the lower set point: REQ_THERM_7 broken
    InitOn,             // initialize sends heat On: REQ_THERM_1 (and initlastCmd) broken
    TwoFaults,          // Boundary and MissedStateUpdate together
    // temp_sensor
    SensorRange         // a reading of 104: temp_range broken
};

inline Fault fault = Fault::None;

inline bool has(Fault f) {
    return fault == f || (fault == Fault::TwoFaults && (f == Fault::Boundary || f == Fault::MissedStateUpdate));
}

}  // namespace fixture
