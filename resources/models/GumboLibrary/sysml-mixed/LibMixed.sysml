// Regression model for the verified executable GUMBO library functions (GumboLibraryTests; plan
// step 8b of hamr/codegen/doc/GumboVerusInvariants-design.md): an integer-valued conditional whose
// branches the Verus spec renders at different types (int and u32), which codegen does not verify.
// Codegen only: the spec itself doesn't type-check, so data_inv fails Verus.

package LibMixed {

    private import HAMR::*;

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port value: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port value: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
    }

    part def Producer_p :> Process {
        port value: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        part producer: Producer;
        connection c1: PortConnection connect producer.value to value;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port value: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        part consumer: Consumer;
        connection c1: PortConnection connect value to consumer.value;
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

        connection c1: PortConnection connect producer.value to consumer.value;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}

package Mixed {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            // not verified: the spec's branches are int (a + 0) and u32 (a)
            def mixedBranches(a: HAMR_Base_Types::Unsigned_32, b: HAMR_Base_Types::Unsigned_32): HAMR_Base_Types::Boolean :=
                (if b != 0 [u32] ? a + 0 [u32] else a) == a;
    }*/
}
