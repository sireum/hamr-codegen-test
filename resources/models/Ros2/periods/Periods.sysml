//@ HAMR: --platform ros2

/*============================================================
    Periods

    Timer periods for doc/Ros2PythonNodes-design.md, milestone 4.
    The generated timer must run at exactly the modeled period, in
    integer nanoseconds: 5 ms (the shortest period in the test
    models), 500 ms and 1500 ms (which integer millisecond-to-second
    arithmetic turns into 0 s and 1 s), and 1001 ms (which a
    conversion through floating-point seconds turns into
    1,000,999,999 ns).  Each periodic thread publishes a count every
    period to a sporadic counter, so a running graph shows the rate.
  ============================================================*/

package Periods {
    private import HAMR::*;
    private import AADL::*;

    part def PeriodsSystem :> System {
        part proc : PeriodsProcess;
    }

    part def PeriodsProcess :> Process {
        part fast    : Fast;
        part half    : Half;
        part odd     : Odd;
        part slow    : Slow;
        part counter : Counter;

        connection cFast : PortConnection connect fast.tick to counter.fastTick;
        connection cHalf : PortConnection connect half.tick to counter.halfTick;
        connection cOdd  : PortConnection connect odd.tick to counter.oddTick;
        connection cSlow : PortConnection connect slow.tick to counter.slowTick;
    }

    part def Fast :> Thread {
        out port tick : EventDataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 5 [ms];
    }

    part def Half :> Thread {
        out port tick : EventDataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 500 [ms];
    }

    part def Odd :> Thread {
        out port tick : EventDataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1001 [ms];
    }

    part def Slow :> Thread {
        out port tick : EventDataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1500 [ms];
    }

    part def Counter :> Thread {
        in port fastTick : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port halfTick : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port oddTick  : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port slowTick : EventDataPort { in :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
