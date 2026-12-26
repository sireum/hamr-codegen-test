//@ HAMR: --platform ros2

/*============================================================
    Dispatch Baseline

    The fixture of milestone 2 of doc/CppPythonTestingAndMonitoring-design.md:
    today's dispatch recorded before the test-mode refactor, and replayed
    against it afterwards.

    A sporadic node has two event-data inputs a and b, an event input e and
    a data input d: two pending events (a and b), two arrivals on one port,
    and the data value read by every handler. Its event-data output res fans
    out to a periodic node and to a monitor, so a publish per destination is
    visible. The periodic node reads an event, an event-data and a data
    input each period (whether an event is consumed by the period that sees
    it, and that a data value persists), and both its initialization and its
    dispatch write the data output echo, so the release of initialization
    outputs is visible.
  ============================================================*/

package DispatchBaseline {
    private import HAMR::*;

    part def BaselineSystem :> System {
        part proc : BaselineProcess;
    }

    part def BaselineProcess :> Process {
        part source  : Source;
        part ssink   : SporadicSink;
        part psink   : PeriodicSink;
        part monitor : Monitor;

        connection cA   : PortConnection connect source.a to ssink.a;
        connection cB   : PortConnection connect source.b to ssink.b;
        connection cE   : PortConnection connect source.e to ssink.e;
        connection cD   : PortConnection connect source.d to ssink.d;
        connection cPE  : PortConnection connect source.e to psink.e;
        connection cPD  : PortConnection connect source.d to psink.d;
        connection cRes : PortConnection connect ssink.res to psink.r;
        connection cMon : PortConnection connect ssink.res to monitor.r;
    }

    part def Source :> Thread {
        out port a : EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        out port b : EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        out port e : EventPort;
        out port d : DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def SporadicSink :> Thread {
        in port a : EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        in port b : EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        in port e : EventPort;
        in port d : DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        out port res  : EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        out port done : EventPort;

        attribute :>> Dispatch_Protocol = Sporadic;
    }

    part def PeriodicSink :> Thread {
        in port e : EventPort;
        in port r : EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        in port d : DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        out port echo : DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 500 [ms];
    }

    part def Monitor :> Thread {
        in port r : EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
