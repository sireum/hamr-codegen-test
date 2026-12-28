// Regression model for the data invariants in the component contracts (plan step 3 of
// hamr/codegen/doc/GumboVerusInvariants-design.md, §4.3, O4, O7): ports and state variables of
// types with a D-Inv, on
// - Producer: a GUMBO component with a state variable, an integration guarantee, initialize and
//   compute clauses; out data ports (a struct holding a nested D-Inv type, an array), an out event
//   data port, an in data port;
// - Consumer: no GUMBO subclause; in data ports and an out data port;
// - Watcher: an R2U2-monitored component with a state variable and an in event data port (its
//   input peek and verdict handler) with an integration assume (B1, plan step 4).
// See DataInvariantTests.

package Contracts {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounds "within the temperatures recorded on Earth":
                    (degrees >= -128 [i32]) & (degrees <= 134 [i32]);
        }*/
    }

    part def Temps :> Array {
        part :>> Base_Type : Temp;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 8[byte];
    }

    part def Reading :> Struct {
        part t: Temp;
        part count: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv CountInRange:
                    (count >= 0 [i32]) & (count <= 3 [i32]);
        }*/
    }

    // plan step 5: a guarded unsigned division, whose checker verifies only because the guard
    // short-circuits (the witness, d == 0, comes from the recognized disjunct)
    part def Ratio :> Struct {
        part d: HAMR_Base_Types::Unsigned_32;

        language "GUMBO" /*{
            invariants
                inv Guarded:
                    (d == 0 [u32]) | (100 [u32] / d >= 1 [u32]);
        }*/
    }

    // plan step 5: temp-control's SetPoint shape (bounds on nested fields and a relation between
    // them), which full-range test generators can't meet
    part def Band :> Struct {
        part low: Temp;
        part high: Temp;
        part r: Ratio;

        language "GUMBO" /*{
            invariants
                inv Ordered:
                    (low.degrees >= 50 [i32]) & (high.degrees <= 110 [i32]) & (low.degrees <= high.degrees);
        }*/
    }

    // plan step 5 implementation review: an equality between full-range fields, which a filter
    // would almost never meet (the generator copies one side to the other instead)
    part def Same :> Struct {
        part x: HAMR_Base_Types::Integer_32;
        part y: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Equal:
                    x == y;
        }*/
    }

    part def Periodic_Rust_Thread :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;
    }

    part def Producer :> Periodic_Rust_Thread {
        port reading: DataPort { out :>> type : Reading; }
        port temps: DataPort { out :>> type : Temps; }
        port alarm: EventDataPort { out :>> type : Temp; }
        port setting: DataPort { in :>> type : Temp; }
        in port alarm_alert: EventPort;

        language "GUMBO" /*{
            state
                last: Reading;
                band: Band;
                same: Same;

            integration
                guarantee FewReadings:
                    reading.count <= 2 [i32];

                // what the watcher's HotAlarm assumes (Codex step 4 implementation review)
                guarantee HotAlarmSent:
                    alarm.degrees >= 30 [i32];

            initialize
                modifies last;

                guarantee initLast:
                    last.count == 0 [i32];

            compute
                modifies last;

                guarantee lastKept:
                    last.count <= 3 [i32];
        }*/
    }

    part def Consumer :> Periodic_Rust_Thread {
        port reading: DataPort { in :>> type : Reading; }
        port temps: DataPort { in :>> type : Temps; }
        port setting: DataPort { out :>> type : Temp; }
    }

    part def Watcher :> Periodic_Rust_Thread {
        port alarm: EventDataPort { in :>> type : Temp; }
        out port alarm_alert: EventPort;

        language "GUMBO" /*{
            state
                seen: Temp;

            integration
                assume HotAlarm:
                    alarm.degrees >= 30 [i32];

            monitor
                guarantee alarm_arrives "An alarm arrives now or within the next two dispatches":
                    Eventually[0,2] (HasEvent(alarm));

                alert alarm_arrives on alarm_alert;
        }*/
    }

    part def Producer_p :> Process {
        port reading: DataPort { out :>> type : Reading; }
        port temps: DataPort { out :>> type : Temps; }
        port alarm: EventDataPort { out :>> type : Temp; }
        port setting: DataPort { in :>> type : Temp; }
        in port alarm_alert: EventPort;
        part producer: Producer;
        connection c1: PortConnection connect producer.reading to reading;
        connection c2: PortConnection connect producer.temps to temps;
        connection c3: PortConnection connect producer.alarm to alarm;
        connection c4: PortConnection connect setting to producer.setting;
        connection c5: PortConnection connect alarm_alert to producer.alarm_alert;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port reading: DataPort { in :>> type : Reading; }
        port temps: DataPort { in :>> type : Temps; }
        port setting: DataPort { out :>> type : Temp; }
        part consumer: Consumer;
        connection c1: PortConnection connect reading to consumer.reading;
        connection c2: PortConnection connect temps to consumer.temps;
        connection c3: PortConnection connect consumer.setting to setting;
        attribute :>> Domain = 3;
    }

    part def Watcher_p :> Process {
        port alarm: EventDataPort { in :>> type : Temp; }
        out port alarm_alert: EventPort;
        part watcher: Watcher;
        connection c1: PortConnection connect alarm to watcher.alarm;
        connection c2: PortConnection connect watcher.alarm_alert to alarm_alert;
        attribute :>> Domain = 4;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000 [ms];
        attribute :>> Clock_Period = 1 [ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part producer: Producer_p;
        part consumer: Consumer_p;
        part watcher: Watcher_p;

        connection c1: PortConnection connect producer.reading to consumer.reading;
        connection c2: PortConnection connect producer.temps to consumer.temps;
        connection c3: PortConnection connect consumer.setting to producer.setting;
        connection c4: PortConnection connect producer.alarm to watcher.alarm;
        connection c5: PortConnection connect watcher.alarm_alert to producer.alarm_alert;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
        allocation pb2: Deployment_Properties::Actual_Processor_Binding allocate watcher to proc;

        attribute :>> Scheduling = MCS;
    }
}
