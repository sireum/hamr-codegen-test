//@ HAMR: --platform ros2

/*============================================================
    Periodic Events

    Every kind of input on both dispatch protocols, for the dispatch
    semantics of doc/Ros2PythonNodes-design.md, milestone 3.

    A periodic sink reads an event, an event-data and a data input:
    an event or event-data input is consumed by the dispatch that
    sees it, so the next dispatch finds nothing unless something new
    arrived, while a data input keeps its newest value.  A sporadic
    sink receives the same three inputs: its event and event-data
    inputs each dispatch, and its data input is read.  Both publish,
    so outputs are exercised from either protocol.  The source fans
    each output out to both sinks.
  ============================================================*/

package PeriodicEvents {
    private import HAMR::*;
    private import AADL::*;

    part def EventsSystem :> System {
        part proc : EventsProcess;
    }

    part def EventsProcess :> Process {
        part source : Source;
        part psink  : PeriodicSink;
        part ssink  : SporadicSink;

        connection cTickP    : PortConnection connect source.tick to psink.tick;
        connection cTickS    : PortConnection connect source.tick to ssink.tick;
        connection cReadingP : PortConnection connect source.reading to psink.reading;
        connection cReadingS : PortConnection connect source.reading to ssink.reading;
        connection cLevelP   : PortConnection connect source.level to psink.level;
        connection cLevelS   : PortConnection connect source.level to ssink.level;
    }

    part def Source :> Thread {
        out port tick    : EventPort;
        out port reading : EventDataPort { out :>> type : Base_Types::Integer_32; }
        out port level   : DataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def PeriodicSink :> Thread {
        in port tick    : EventPort;
        in port reading : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port level   : DataPort { in :>> type : Base_Types::Integer_32; }
        out port echo   : DataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 500 [ms];
    }

    part def SporadicSink :> Thread {
        in port tick    : EventPort;
        in port reading : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port level   : DataPort { in :>> type : Base_Types::Integer_32; }
        out port result : EventDataPort { out :>> type : Base_Types::Integer_32; }
        out port done   : EventPort;

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
