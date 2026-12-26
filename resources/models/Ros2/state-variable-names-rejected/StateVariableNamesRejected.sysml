//@ HAMR: --platform ros2

/*============================================================
    State Variable Names Rejected

    A strict C++ node declares its GUMBO state variables as members of
    its base class, with get_/put_ in its test API (milestone 3 of
    doc/CppPythonTestingAndMonitoring-design.md), so a state variable
    may not take a name C++ or the generated node already uses
    (RosLinter.checkStateVariableNames): one state variable per rule.
  ============================================================*/

package StateVariableNamesRejected {
    private import HAMR::*;

    part def NamesSystem :> System {
        part proc : NamesProcess;
    }

    part def NamesProcess :> Process {
        part source : Source;
        part sink   : Sink;

        connection cReading : PortConnection connect source.reading to sink.reading;
    }

    part def Source :> Thread {
        out port reading : EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def Sink :> Thread {
        in port reading : EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            state
                delete : HAMR_Base_Types::Integer_32;
                level_ : HAMR_Base_Types::Integer_32;
                get_level : HAMR_Base_Types::Integer_32;
                invoke : HAMR_Base_Types::Integer_32;
                proc_sink_count : HAMR_Base_Types::Integer_32;
        }*/
    }
}
