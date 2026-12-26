// GumboTest model: a handler on an event data port whose type is an array.  arsit took the
// handler port's AADL type from the port's Slang typing, which for an array is IS[I, E] and names
// no AADL type, and halted ("IS is not a base type"); it now takes the port's own AADL type.
package ArrayHandler {
    private import HAMR::*;

    part def Vals :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_32;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def Producer :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port vals: EventDataPort { out :>> type : Vals; }
    }

    part def Keeper :> Thread {
        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1[s];
        port vals: EventDataPort { in :>> type : Vals; }
        language "GUMBO" /*{
            state
                last: Vals;
            initialize
                modifies last;
                guarantee initLast "last starts at zero":
                    (last#(0) == 0 [i32]) & (last#(1) == 0 [i32]);
            compute
                handle vals:
                    modifies last;
                    guarantee keepsVals "an event on vals is remembered":
                        last == vals;
        }*/
    }

    part def P :> Process {
        part producer: Producer;
        part keeper: Keeper;
        connection c1: PortConnection connect producer.vals to keeper.vals;
    }

    part def S :> System {
        part p: P;
    }

    part top: S;
}
