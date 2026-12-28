// Regression model for the names the generated Rust can't use (name audit, 2026-12-26; the
// Microkit linter's checkNames): a port of a Rust component that is a Rust keyword (impl) and one
// the component's generated code uses itself (api), a GUMBO state variable that is a Rust keyword
// (dyn), one that is a Verus keyword (tracked) and one named like a function of its GUMBOX module
// (initialize_start, for the initialize guarantee start), and a field of a data type that is a Rust
// keyword (unsafe), and a port named like another port's count accessor (r_num_invalid).  Each is a
// positioned linter error.  See DataInvariantTests.

package BadNames {

    private import HAMR::*;

    part def Rec :> Struct {
        part unsafe: HAMR_Base_Types::Integer_32;
    }

    part def Bad :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port impl: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port api: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port r: DataPort { out :>> type : Rec; }
        port r_num_invalid: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        language "GUMBO" /*{
            state
                dyn: HAMR_Base_Types::Integer_32;
                tracked: HAMR_Base_Types::Integer_32;
                initialize_start: HAMR_Base_Types::Integer_32;

            initialize
                modifies dyn, tracked, initialize_start;

                guarantee start:
                    initialize_start == 0 [i32];
        }*/
    }

    part def Bad_p :> Process {
        port impl: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port api: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port r: DataPort { out :>> type : Rec; }
        port r_num_invalid: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        part bad: Bad;
        connection c1: PortConnection connect bad.impl to impl;
        connection c2: PortConnection connect bad.api to api;
        connection c3: PortConnection connect bad.r to r;
        connection c4: PortConnection connect bad.r_num_invalid to r_num_invalid;
        attribute :>> Domain = 2;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000 [ms];
        attribute :>> Clock_Period = 1 [ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part bad: Bad_p;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate bad to proc;

        attribute :>> Scheduling = MCS;
    }
}
