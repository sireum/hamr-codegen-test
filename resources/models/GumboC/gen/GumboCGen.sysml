// Model for the C GUMBOX predicates (milestone 1, step 2c): what the main model lacks --
// outgoing integration constraints (an unguarded data port's, a guarded event-data port's), a
// clause reading only an event-data port's presence, a GUMBO function with an unused parameter,
// and a Boolean event-data payload read only when it arrives.
package GumboCGen {
    private import HAMR::*;

    part def g_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : Base_Types::Integer_8; }
        port bf: EventDataPort { in :>> type : Base_Types::Boolean; }
        port d: DataPort { out :>> type : Base_Types::Integer_8; }
        port e: EventDataPort { out :>> type : Base_Types::Integer_8; }
        language "GUMBO" /*{
            functions
                def pick(x: Base_Types::Integer_8, y: Base_Types::Integer_8): Base_Types::Integer_8 := x;
            integration
                guarantee dNonNeg "d is not negative":
                    d >= 0 [i8];
                guarantee eSmall "what is sent on e is below 100":
                    e < 100 [i8];
            initialize
                guarantee dInit "d starts at 0":
                    d == 0 [i8];
            compute
                guarantee sendsE "e is sent (its presence only)":
                    MustSend(e);
                guarantee pickA "pick is its first argument":
                    pick(a, 1 [i8]) == a;
                guarantee bfTrue "a bf that arrives is true":
                    HasEvent(bf) implies bf;
        }*/
    }

    part def g_p :> Process {
        part t: g_t;
        attribute :>> Domain = 2;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part gp: g_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate gp to proc;
    }
}
