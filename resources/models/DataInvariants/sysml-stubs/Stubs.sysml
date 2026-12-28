// Regression model for the generated initialize stubs' puts (O3 in
// hamr/codegen/doc/GumboVerusInvariants-design.md, "Generated initialize stubs", revised
// 2026-12-24); see DataInvariantTests.
// - CProducer (C): a 64 KiB array, a struct and an 8-bit integer out data port, each put as a
//   static zero in a block of its own, and an out event data port, which gets no put;
// - RProducer (Rust): an array whose elements have a D-Inv (its witness, after the witness
//   lemma), a type of another package with a D-Inv, a port a GUMBO initialize guarantee fixes, a
//   port whose integration guarantee the default breaks (Verus rejects the stub until a value is
//   chosen), and an out event data port, which gets no put;
// - CConsumer (C): every in port, no put.

package StubTypes {

    private import HAMR::*;

    part def Level :> Struct {
        part v: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv NonNeg:
                    v >= 0 [i32];
        }*/
    }
}

package Stubs {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounds:
                    (degrees >= -128 [i32]) & (degrees <= 134 [i32]);
        }*/
    }

    part def Temps :> Array {
        part :>> Base_Type : Temp;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 12[byte];
    }

    part def Big :> Array {
        part :>> Base_Type : HAMR_Base_Types::Unsigned_8;
        attribute :>> Dimensions = 65536;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 65536[byte];
    }

    part def Rec :> Struct {
        part a: HAMR_Base_Types::Integer_32;
        part b: HAMR_Base_Types::Boolean;
    }

    part def CProducer :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Implementation_Languages::C;

        port big: DataPort { out :>> type : Big; }
        port rec: DataPort { out :>> type : Rec; }
        port n: DataPort { out :>> type : HAMR_Base_Types::Integer_8; }
        port ev: EventDataPort { out :>> type : Rec; }
    }

    part def RProducer :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port temps: DataPort { out :>> type : Temps; }
        port level: DataPort { out :>> type : StubTypes::Level; }
        port mode: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port guarded: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port alarm: EventDataPort { out :>> type : Temp; }

        language "GUMBO" /*{
            integration
                guarantee AtLeastTen:
                    guarded >= 10 [i32];

            initialize
                guarantee ModeSeven:
                    mode == 7 [i32];
        }*/
    }

    part def CConsumer :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Implementation_Languages::C;

        port big: DataPort { in :>> type : Big; }
        port rec: DataPort { in :>> type : Rec; }
        port n: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port ev: EventDataPort { in :>> type : Rec; }
        port temps: DataPort { in :>> type : Temps; }
        port level: DataPort { in :>> type : StubTypes::Level; }
        port mode: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port guarded: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port alarm: EventDataPort { in :>> type : Temp; }
    }

    part def CProducer_p :> Process {
        port big: DataPort { out :>> type : Big; }
        port rec: DataPort { out :>> type : Rec; }
        port n: DataPort { out :>> type : HAMR_Base_Types::Integer_8; }
        port ev: EventDataPort { out :>> type : Rec; }
        part cproducer: CProducer;
        connection c1: PortConnection connect cproducer.big to big;
        connection c2: PortConnection connect cproducer.rec to rec;
        connection c3: PortConnection connect cproducer.n to n;
        connection c4: PortConnection connect cproducer.ev to ev;
        attribute :>> Domain = 2;
    }

    part def RProducer_p :> Process {
        port temps: DataPort { out :>> type : Temps; }
        port level: DataPort { out :>> type : StubTypes::Level; }
        port mode: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port guarded: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port alarm: EventDataPort { out :>> type : Temp; }
        part rproducer: RProducer;
        connection c1: PortConnection connect rproducer.temps to temps;
        connection c2: PortConnection connect rproducer.level to level;
        connection c3: PortConnection connect rproducer.mode to mode;
        connection c4: PortConnection connect rproducer.guarded to guarded;
        connection c5: PortConnection connect rproducer.alarm to alarm;
        attribute :>> Domain = 3;
    }

    part def CConsumer_p :> Process {
        port big: DataPort { in :>> type : Big; }
        port rec: DataPort { in :>> type : Rec; }
        port n: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port ev: EventDataPort { in :>> type : Rec; }
        port temps: DataPort { in :>> type : Temps; }
        port level: DataPort { in :>> type : StubTypes::Level; }
        port mode: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port guarded: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port alarm: EventDataPort { in :>> type : Temp; }
        part cconsumer: CConsumer;
        connection c1: PortConnection connect big to cconsumer.big;
        connection c2: PortConnection connect rec to cconsumer.rec;
        connection c3: PortConnection connect n to cconsumer.n;
        connection c4: PortConnection connect ev to cconsumer.ev;
        connection c5: PortConnection connect temps to cconsumer.temps;
        connection c6: PortConnection connect level to cconsumer.level;
        connection c7: PortConnection connect mode to cconsumer.mode;
        connection c8: PortConnection connect guarded to cconsumer.guarded;
        connection c9: PortConnection connect alarm to cconsumer.alarm;
        attribute :>> Domain = 4;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000 [ms];
        attribute :>> Clock_Period = 1 [ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part cproducer: CProducer_p;
        part rproducer: RProducer_p;
        part cconsumer: CConsumer_p;

        connection c1: PortConnection connect cproducer.big to cconsumer.big;
        connection c2: PortConnection connect cproducer.rec to cconsumer.rec;
        connection c3: PortConnection connect cproducer.n to cconsumer.n;
        connection c4: PortConnection connect cproducer.ev to cconsumer.ev;
        connection c5: PortConnection connect rproducer.temps to cconsumer.temps;
        connection c6: PortConnection connect rproducer.level to cconsumer.level;
        connection c7: PortConnection connect rproducer.mode to cconsumer.mode;
        connection c8: PortConnection connect rproducer.guarded to cconsumer.guarded;
        connection c9: PortConnection connect rproducer.alarm to cconsumer.alarm;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate cproducer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate rproducer to proc;
        allocation pb2: Deployment_Properties::Actual_Processor_Binding allocate cconsumer to proc;
    }
}
