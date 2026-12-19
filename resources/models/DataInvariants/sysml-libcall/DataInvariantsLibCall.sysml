// Regression model for the data-invariant predicates (see DataInvariantTests): a data invariant
// that calls a GUMBO library function, which codegen rejects for Verus until the library specs
// move into the data_inv crate (plan step 8 of hamr/codegen/doc/GumboVerusInvariants-design.md).

package DataInvariantsLibCall {

    private import HAMR::*;

    part def Level :> Struct {
        part amount: Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv NonNegative:
                    LevelLib::GUMBO__Library::nonNegative(amount);
        }*/
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { out :>> type : Level; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { in :>> type : Level; }
    }

    part def Producer_p :> Process {
        port level: DataPort { out :>> type : Level; }
        part producer: Producer;
        connection c1: PortConnection connect producer.level to level;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port level: DataPort { in :>> type : Level; }
        part consumer: Consumer;
        connection c1: PortConnection connect level to consumer.level;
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

        connection c1: PortConnection connect producer.level to consumer.level;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}

package LevelLib {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            def nonNegative(x: Base_Types::Integer_32): Base_Types::Boolean :=
                x >= 0 [i32];
    }*/
}
