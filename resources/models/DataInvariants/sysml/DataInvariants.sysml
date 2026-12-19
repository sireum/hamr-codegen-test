// Regression model for the generated data-invariant predicates (the data_inv crate,
// GumboRustDataInv; plan step 1 of hamr/codegen/doc/GumboVerusInvariants-design.md): a struct
// with an invariant, an array of it (element composition), a struct holding that array with an
// invariant of its own, and the array type used directly as a port.  There is no GUMBO library,
// so data_inv must be generated on its own.  See DataInvariantTests.
//
// Not covered: an invariant that indexes an array field (`temps#(i)`); the sireum.jar this
// model's AIR was generated with rejects the index's type in a data invariant.

package DataInvariants {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounds "within the temperatures recorded on Earth":
                    (degrees >= -128 [i32]) & (degrees <= 134 [i32]);
        }*/
    }

    part def Temps :> Array {
        part :>> Base_Type : Temp;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 12[byte];
    }

    part def Reading :> Struct {
        part temps: Temps;
        part count: Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv CountInRange:
                    (count >= 0 [i32]) & (count <= 3 [i32]);
        }*/
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port reading: DataPort { out :>> type : Reading; }
        port temps: DataPort { out :>> type : Temps; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port reading: DataPort { in :>> type : Reading; }
        port temps: DataPort { in :>> type : Temps; }
    }

    part def Producer_p :> Process {
        port reading: DataPort { out :>> type : Reading; }
        port temps: DataPort { out :>> type : Temps; }
        part producer: Producer;
        connection c1: PortConnection connect producer.reading to reading;
        connection c2: PortConnection connect producer.temps to temps;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port reading: DataPort { in :>> type : Reading; }
        port temps: DataPort { in :>> type : Temps; }
        part consumer: Consumer;
        connection c1: PortConnection connect reading to consumer.reading;
        connection c2: PortConnection connect temps to consumer.temps;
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

        connection c1: PortConnection connect producer.reading to consumer.reading;
        connection c2: PortConnection connect producer.temps to consumer.temps;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
