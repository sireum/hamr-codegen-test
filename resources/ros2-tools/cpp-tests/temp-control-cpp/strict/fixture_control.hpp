// Milestone 3 fixture (3a'): the temperature controller's user code meets its contracts (as the Slang fixture of
// the JVM oracle does), unless fixture::fault selects one of its deliberate faults -- the broken variants the
// property tests must find (doc/CppPythonTestingAndMonitoring-design.md, milestone 3).  The tests reach the user
// code through these globals.
#pragma once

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
    OpInvalidSetPoint     // sends a set point with low 40: SetPoint_Data_Invariant broken
};

inline Fault fault = Fault::None;

inline bool has(Fault f) {
    return fault == f || (fault == Fault::TwoFaults && (f == Fault::Boundary || f == Fault::MissedStateUpdate));
}

inline int sensorStep = 0;  // tempSensor's reading cycle

}  // namespace fixture
