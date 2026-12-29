// Regression model for width conversions after an index in data invariants (see DataInvariantTests): GclResolverUtil
// keeps an indexed scalar element's type, so `a#(0).toS16` becomes `conversions.S8.toS16(a(..(0)))`, after a constant
// index, a quantified one and an index into an array inside an array's element; `.toZ` after an index becomes a
// conversion too, and a literal's `.toZ` after an indexed operand stays the literal's own (the earlier operand's type
// does not reach it).  The JVM platform takes these invariants; for Microkit, a data invariant's run-time checker can't
// take a conversion yet, nor can its predicate a conversion to Z, so these are positioned codegen errors.  No port or
// field is an Integer_16, an Integer_32 or an Unsigned_16, the conversions' targets.

package WidenInv {

    private import HAMR::*;

    part def Bytes :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_8;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 3[byte];
    }

    part def UBytes :> Array {
        part :>> Base_Type : HAMR_Base_Types::Unsigned_8;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 3[byte];
    }

    part def Rec :> Struct {
        part a: Bytes;
        part u: UBytes;

        language "GUMBO" /*{
            invariants
                inv Widen:
                    a#(0).toS16 >= -128 [i16];
                inv AllWiden:
                    (0 .. 2) -> forAll {in i; a#(i).toS32 >= -128 [i32]};
                inv Unsigned:
                    u#(0).toU16 <= 255 [u16];
                inv ToZ:
                    a#(1).toZ >= -128;
                inv Leak:
                    (a#(2) >= -128 [i8]) & ((0 [u8]).toZ >= 0);
        }*/
    }

    part def Recs :> Array {
        part :>> Base_Type : Rec;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 12[byte];
    }

    part def Holder :> Struct {
        part rs: Recs;

        language "GUMBO" /*{
            invariants
                inv Chained:
                    rs#(1).a#(2).toS16 >= -128 [i16];
        }*/
    }

    part def Periodic_Rust_Thread :> Thread {
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Period = 1000[ms];
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;
    }

    part def Producer :> Periodic_Rust_Thread {
        port holder: DataPort { out :>> type : Holder; }
    }

    part def Consumer :> Periodic_Rust_Thread {
        port holder: DataPort { in :>> type : Holder; }
    }

    part def Producer_p :> Process {
        port holder: DataPort { out :>> type : Holder; }
        part producer: Producer;
        connection c1: PortConnection connect producer.holder to holder;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port holder: DataPort { in :>> type : Holder; }
        part consumer: Consumer;
        connection c1: PortConnection connect holder to consumer.holder;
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

        connection c1: PortConnection connect producer.holder to consumer.holder;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
