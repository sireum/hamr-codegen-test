// Milestone 3 fixture (3a'): the type model's user code meets its contracts (as the Slang fixture of the JVM oracle
// does), unless fixture::fault selects one of its deliberate faults -- the broken variants the property tests must
// find (doc/CppPythonTestingAndMonitoring-design.md, milestone 3).  The tests reach the user code through these
// globals.
#pragma once

namespace fixture {

enum class Fault {
    None,
    // consumer
    MissedCount,      // handle_samples does not count: counts broken
    TextDropped,      // handle_text does not keep the text: keepsText broken
    EchoMissing,      // handle_tick does not echo: echoes (MustSend) broken
    NoSendBroken,     // handle_samples echoes: noEcho (NoSend) broken
    WrongPublish,     // handle_ch publishes seen + 1: the general guarantee publishesSeen broken by one handler
    // producer
    ProducerInitRun,  // initialize sends mode Run: idle broken
    ProducerU8,       // timeTriggered sends u8 201: smallU8 broken
    // mirrorReader
    MirrorY           // handle_pose keeps the mirror field y: keepsX broken
};

inline Fault fault = Fault::None;

inline bool has(Fault f) {
    return fault == f;
}

}  // namespace fixture
