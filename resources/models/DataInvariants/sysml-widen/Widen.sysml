// Regression model for width conversions after an index in thread contracts (see DataInvariantTests): GclResolverUtil
// keeps an indexed scalar element's type, so `bytes#(1).toS16` becomes `conversions.S8.toS16(bytes(..(1)))`, which
// Slang and the Microkit renderer take (the Slang type checker has no toS16 member on S8).  The conversions follow a
// constant index, a quantified one, an index into an array inside an array's element, an index of a library
// function's result, a state variable's pre-state, and a parameter's index in a library function body; they are in a
// compute guarantee, MustSend's value and an integration assume.  Every clause holds for any value of its type.  No
// port or field is an Integer_32 or an Unsigned_16, the targets of toS32 and toU16 (the Microkit renderer names a base
// type the model does not otherwise use).

package Widen {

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
    }

    part def Recs :> Array {
        part :>> Base_Type : Rec;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 6[byte];
    }

    part def Holder :> Struct {
        part rs: Recs;
    }

    part def Periodic_Rust_Thread :> Thread {
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Period = 1000[ms];
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;
    }

    part def Producer :> Periodic_Rust_Thread {
        port bytes: DataPort { out :>> type : Bytes; }
        port ubytes: DataPort { out :>> type : UBytes; }
        port holder: DataPort { out :>> type : Holder; }
        port wide: EventDataPort { out :>> type : HAMR_Base_Types::Integer_16; }

        language "GUMBO" /*{
            state
                last: Bytes;

            compute
                modifies last;

                guarantee Widen:
                    bytes#(1).toS16 >= -128 [i16];
                guarantee AllWiden:
                    (0 .. 2) -> forAll {in i; bytes#(i).toS32 <= 127 [i32]};
                guarantee Unsigned:
                    ubytes#(0).toU16 <= 255 [u16];
                guarantee Chained:
                    holder.rs#(1).a#(2).toS16 >= -128 [i16];
                guarantee FromCall:
                    WidenLib::GUMBO__Library::bytesOf(holder.rs#(0))#(0).toS16 >= -128 [i16];
                guarantee Old:
                    In(last)#(0).toS16 >= -128 [i16];
                guarantee Sent:
                    (bytes#(0).toS16 > 127 [i16]) implies MustSend(wide, bytes#(0).toS16);
                guarantee Lib:
                    WidenLib::GUMBO__Library::firstWide(bytes);
        }*/
    }

    part def Consumer :> Periodic_Rust_Thread {
        port bytes: DataPort { in :>> type : Bytes; }
        port ubytes: DataPort { in :>> type : UBytes; }
        port holder: DataPort { in :>> type : Holder; }
        port wide: EventDataPort { in :>> type : HAMR_Base_Types::Integer_16; }

        language "GUMBO" /*{
            integration
                assume InWiden:
                    bytes#(0).toS32 >= -128 [i32];
        }*/
    }

    part def Producer_p :> Process {
        port bytes: DataPort { out :>> type : Bytes; }
        port ubytes: DataPort { out :>> type : UBytes; }
        port holder: DataPort { out :>> type : Holder; }
        port wide: EventDataPort { out :>> type : HAMR_Base_Types::Integer_16; }
        part producer: Producer;
        connection c1: PortConnection connect producer.bytes to bytes;
        connection c2: PortConnection connect producer.ubytes to ubytes;
        connection c3: PortConnection connect producer.holder to holder;
        connection c4: PortConnection connect producer.wide to wide;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port bytes: DataPort { in :>> type : Bytes; }
        port ubytes: DataPort { in :>> type : UBytes; }
        port holder: DataPort { in :>> type : Holder; }
        port wide: EventDataPort { in :>> type : HAMR_Base_Types::Integer_16; }
        part consumer: Consumer;
        connection c1: PortConnection connect bytes to consumer.bytes;
        connection c2: PortConnection connect ubytes to consumer.ubytes;
        connection c3: PortConnection connect holder to consumer.holder;
        connection c4: PortConnection connect wide to consumer.wide;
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

        connection c1: PortConnection connect producer.bytes to consumer.bytes;
        connection c2: PortConnection connect producer.ubytes to consumer.ubytes;
        connection c3: PortConnection connect producer.holder to consumer.holder;
        connection c4: PortConnection connect producer.wide to consumer.wide;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}

package WidenLib {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            def firstWide(b: Widen::Bytes): HAMR_Base_Types::Boolean :=
                b#(0).toS16 >= -128 [i16];
            def bytesOf(r: Widen::Rec): Widen::Bytes :=
                r.a;
    }*/
}
