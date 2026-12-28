// Regression model for the data-invariant predicates (see DataInvariantTests): names that
// collide (Codex's review of plan step 1), both positioned codegen errors.
//  - T's guard predicate and Guard_T's D-Inv would both be D_Inv_Guard_T_spec.
//  - A GUMBO library named data_inv would collide with the generated data_inv crate.
//  - A package named DInvFailure, with a data invariant, would put a module next to
//    data_inv_exec's DInvFailure type (Codex's review of the plan step 7 implementation).

package Clash {

    private import HAMR::*;

    part def T :> Struct {
        part n: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv NonNeg:
                    n >= 0 [i32];
        }*/
    }

    part def Guard_T :> Struct {
        part t: T;
        part u: DInvFailure::U;
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port g: DataPort { out :>> type : Guard_T; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port g: DataPort { in :>> type : Guard_T; }
    }

    part def Producer_p :> Process {
        port g: DataPort { out :>> type : Guard_T; }
        part producer: Producer;
        connection c1: PortConnection connect producer.g to g;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port g: DataPort { in :>> type : Guard_T; }
        part consumer: Consumer;
        connection c1: PortConnection connect g to consumer.g;
        attribute :>> Domain = 3;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part producer: Producer_p;
        part consumer: Consumer_p;

        connection c1: PortConnection connect producer.g to consumer.g;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}

package data_inv {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            def isSmall(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                x < 10 [i32];
    }*/
}

package DInvFailure {
    private import HAMR::*;

    part def U :> Struct {
        part n: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Pos:
                    n > 0 [i32];
        }*/
    }
}
