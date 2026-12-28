// Regression model for the data invariants an executable checker can't (yet) be generated for
// (plan step 5 of hamr/codegen/doc/GumboVerusInvariants-design.md): each is a positioned codegen
// error.  See DataInvariantTests.

package Unsupported {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: HAMR_Base_Types::Integer_32;
    }

    // signed division: Verus specs round it differently from Rust and Slang for negative operands
    part def SignedDiv :> Struct {
        part a: HAMR_Base_Types::Integer_32;
        part b: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Halves:
                    (b > 0 [i32]) & (a / b >= 0 [i32]);
        }*/
    }

    // a product that may exceed the 128-bit range the checker computes in
    part def BigMul :> Struct {
        part x: HAMR_Base_Types::Unsigned_64;
        part y: HAMR_Base_Types::Unsigned_64;

        language "GUMBO" /*{
            invariants
                inv Product:
                    x * y >= 0 [u64];
        }*/
    }

    // equality of records
    part def Pair :> Struct {
        part p: Temp;
        part q: Temp;

        language "GUMBO" /*{
            invariants
                inv Same:
                    p == q;
        }*/
    }

    // an integer-valued conditional (its spec rendering mixes int and i32 branches)
    part def Cond :> Struct {
        part c: HAMR_Base_Types::Boolean;
        part x: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Shifted:
                    (if c ? x + 1 [i32] else x) >= 0 [i32];
        }*/
    }

    part def T :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port s: DataPort { in :>> type : SignedDiv; }
        port m: DataPort { in :>> type : BigMul; }
        port p: DataPort { in :>> type : Pair; }
        port c: DataPort { in :>> type : Cond; }
    }

    part def P :> Process {
        port s: DataPort { in :>> type : SignedDiv; }
        port m: DataPort { in :>> type : BigMul; }
        port p: DataPort { in :>> type : Pair; }
        port c: DataPort { in :>> type : Cond; }
        part t: T;
        connection c1: PortConnection connect s to t.s;
        connection c2: PortConnection connect m to t.m;
        connection c3: PortConnection connect p to t.p;
        connection c4: PortConnection connect c to t.c;
        attribute :>> Domain = 2;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part p: P;
        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate p to proc;
    }
}
