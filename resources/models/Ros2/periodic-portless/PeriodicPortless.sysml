//@ HAMR: --platform ros2

/*============================================================
    Periodic Portless

    The smallest shape the ROS 2 generators must handle: a periodic
    thread with no ports at all.  Its compute entry point has nothing
    to read and nothing to publish, so the generated user stub has no
    example code -- which, in Python, would leave a function whose
    body is only a comment unless the generator supplies one
    (doc/Ros2PythonNodes-design.md, milestone 2).  A second thread
    with ports keeps the rest of the generated workspace ordinary.
  ============================================================*/

package PeriodicPortless {
    private import HAMR::*;

    part def PortlessSystem :> System {
        part proc : PortlessProcess;
    }

    part def PortlessProcess :> Process {
        part heartbeat : Heartbeat;
        part source    : Source;
        part sink      : Sink;

        connection cTick : PortConnection connect source.tick to sink.tick;
    }

    // Periodic, no ports: the case under test.
    part def Heartbeat :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 500 [ms];
    }

    part def Source :> Thread {
        out port tick : EventPort;

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def Sink :> Thread {
        in port tick : EventPort;

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
