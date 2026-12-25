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
    // consumer, for the harness (3e): component failures and the data output's last value
    TickThrows,       // handle_tick echoes, then throws: a component failure although its guarantees would hold
    InitThrows,       // initialize throws: the construction fails
    InitReadsWidths,  // initialize reads the data input widths, which has no value yet: a recorded failure
    InitNoSeenOut,    // initialize does not write the data output seenOut: no value for the post-state
    TextSilent,       // handle_text writes no output: seenOut keeps the value last released
    // consumer, for shrinking (3f2): two faults in handle_ch, the second where shrinking the first one's vectors heads
    TwoFaultsCh,      // a ch above 'm' is kept as ch - 1 (keepsChar broken); a ' ' with nothing seen counts (sameSeen broken)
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
