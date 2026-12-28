// Regression model for the witness defaults (see DataInvariantTests): Empty's invariants admit
// no value, which the derivation recognizes, so codegen reports a positioned error instead of
// writing a witness that can't be proved.

package Infeasible {

    private import HAMR::*;

    part def Empty :> Struct {
        part n: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv AtLeast5: n >= 5 [i32];
                inv AtMost3: n <= 3 [i32];
        }*/
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port e: DataPort { out :>> type : Empty; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port e: DataPort { in :>> type : Empty; }
    }

    part def Producer_p :> Process {
        port e: DataPort { out :>> type : Empty; }
        part producer: Producer;
        connection c1: PortConnection connect producer.e to e;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port e: DataPort { in :>> type : Empty; }
        part consumer: Consumer;
        connection c1: PortConnection connect e to consumer.e;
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

        connection c1: PortConnection connect producer.e to consumer.e;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
