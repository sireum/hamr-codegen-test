// Model for the C GUMBOX predicates (milestone 1, step 2c): what the main model lacks --
// outgoing integration constraints (an unguarded data port's, a guarded event-data port's), a
// clause reading only an event-data port's presence, a GUMBO function with an unused parameter,
// a Boolean event-data payload read only when it arrives, and two clauses observing a NaN before
// one that can fail (the first observation survives the error).
package GumboCGen {
    private import HAMR::*;

    // a datatype with an invariant that no thread uses (only a process port): it gets its D_Inv all
    // the same, as in arsit
    part def Lone_i :> Struct {
        part v: HAMR_Base_Types::Integer_8;
        language "GUMBO" /*{
            invariants
                inv vNonNeg "v is not negative":
                    v >= 0 [i8];
        }*/
    }

    part def g_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port bf: EventDataPort { in :>> type : HAMR_Base_Types::Boolean; }
        port d: DataPort { out :>> type : HAMR_Base_Types::Integer_8; }
        port e: EventDataPort { out :>> type : HAMR_Base_Types::Integer_8; }
        port x: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port dv: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        language "GUMBO" /*{
            state
                k: HAMR_Base_Types::Integer_8;
            functions
                def pick(x: HAMR_Base_Types::Integer_8, y: HAMR_Base_Types::Integer_8): HAMR_Base_Types::Integer_8 := x;
                // a NaN observation inside a function: its site id is distinct from the clauses' own
                def sameF(f: HAMR_Base_Types::Float_32): HAMR_Base_Types::Boolean := (f + 1.0 [f32]) == f;
            integration
                guarantee dNonNeg "d is not negative":
                    d >= 0 [i8];
                guarantee eSmall "what is sent on e is below 100":
                    e < 100 [i8];
            initialize
                modifies k;
                guarantee dInit "d starts at 0":
                    d == 0 [i8];
            compute
                guarantee sendsE "e is sent (its presence only)":
                    MustSend(e);
                guarantee pickA "pick is its first argument":
                    pick(a, 1 [i8]) == a;
                guarantee bfTrue "a bf that arrives is true":
                    HasEvent(bf) implies bf;
                guarantee nanA "observes a computed float":
                    ((x + 1.0 [f32]) == x) | true;
                guarantee nanB "observes another computed float":
                    ((x + 2.0 [f32]) == x) | true;
                guarantee divides "fails when dv is 0":
                    ((10 [i8] / dv) != 0 [i8]) | true;
                guarantee kShadow "a binder named like the state variable k reads the binder":
                    (0 .. 3) -> forAll {in k; k >= 0};
                guarantee nanF "observes a computed float in a function":
                    sameF(x) | true;
        }*/
    }

    // output-only, stateless, constant contracts: its container wrappers read nothing of a container
    part def k_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port q: DataPort { out :>> type : HAMR_Base_Types::Integer_8; }
        language "GUMBO" /*{
            initialize
                guarantee kInit "constant":
                    true;
            compute
                guarantee kTrue "constant":
                    true;
        }*/
    }

    part def g_p :> Process {
        port lp: DataPort { out :>> type : Lone_i; }
        part t: g_t;
        attribute :>> Domain = 2;
    }

    part def k_p :> Process {
        part kt: k_t;
        attribute :>> Domain = 3;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part gp: g_p;
        part kp: k_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate gp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate kp to proc;
    }
}
