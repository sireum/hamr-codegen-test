// GumboTest model: a sporadic thread whose only compute contracts are handler guarantees -- no
// general guarantees, no cases, no integration guarantees on its outputs and no datatype
// invariants.  arsit must still emit compute_CEP_Post for it; it used to emit it only when one of
// those other kinds was present.  Sink receives result, so delivery can be observed; Ticker has no
// ports or state and one constant compute guarantee, so its CEP-Post takes no parameters (the
// harness used to skip such a predicate).
package HandlerOnly {
    private import HAMR::*;

    part def Producer :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port b: EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
    }

    part def Filter :> Thread {
        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1[s];
        port a: EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port b: EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port result: EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        language "GUMBO" /*{
            state
                lastA: HAMR_Base_Types::Integer_32;
            initialize
                modifies lastA;
                guarantee initLastA "lastA starts at zero":
                    lastA == 0 [i32];
            compute
                handle a:
                    modifies lastA;
                    guarantee forwardA "an event on a is forwarded to result and remembered":
                        MustSend(result, a) & lastA == a;
                handle b:
                    guarantee bQuiet "an event on b produces no output and leaves lastA alone":
                        NoSend(result) & lastA == In(lastA);
        }*/
    }

    part def Sink :> Thread {
        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1[s];
        port inp: EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
    }

    part def Ticker :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        language "GUMBO" /*{
            compute
                guarantee alwaysHolds "a clause over no ports or state variables":
                    1 [i32] == 1 [i32];
        }*/
    }

    part def P :> Process {
        part producer: Producer;
        part flt: Filter;
        part sink: Sink;
        part ticker: Ticker;
        connection c1: PortConnection connect producer.a to flt.a;
        connection c2: PortConnection connect producer.b to flt.b;
        connection c3: PortConnection connect flt.result to sink.inp;
    }

    part def S :> System {
        part p: P;
    }

    part top: S;
}
