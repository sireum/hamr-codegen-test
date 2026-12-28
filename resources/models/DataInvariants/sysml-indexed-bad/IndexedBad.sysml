// Regression model for indexed data invariants a checker can't take (see DataInvariantTests; plan
// step 9d of hamr/codegen/doc/GumboVerusInvariants-design.md): each clause is a positioned codegen
// error for Microkit; the JVM platform takes them all.

package IndexedBad {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounds:
                    (degrees >= -128 [i32]) & (degrees <= 134 [i32]);
        }*/
    }

    part def Reading :> Struct {
        part temps: Temps;
        part count: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                // the inner quantifier's variable has the name of the outer one
                inv Shadowed:
                    (0 .. 2) -> forAll {in i; temps#(i).degrees >= -128 [i32] &
                        (i .. 2) -> exists {in i; temps#(i).degrees >= 0 [i32]}};
                // the outer quantifier's variable is indexed only inside the inner one
                inv NoTrigger:
                    (0 .. 2) -> forAll {in i; (0 .. i) -> exists {in j; temps#(j).degrees <= temps#(i).degrees}};
                // a literal index outside the array
                inv OutOfBounds:
                    temps#(3).degrees >= 0 [i32];
                // a quantified variable named like the checker's parameter
                inv NamedValue:
                    (0 .. 2) -> forAll {in value; temps#(value).degrees >= -128 [i32]};
                // a quantifier in a library function an invariant calls
                inv LibraryQuantifier:
                    IdxLib::GUMBO__Library::allNonNeg(temps);
                // a range of a machine integer type, not of Z
                inv MachineRange:
                    (0 [i32] .. 2 [i32]) -> forAll {in i; IdxLib::GUMBO__Library::small(i)};
                // array operations other than size (which the JVM platform takes)
                inv NonEmpty:
                    temps.nonEmpty;
                inv IsEmpty:
                    temps.isEmpty | (count >= 0 [i32]);
        }*/
    }

    part def Temps :> Array {
        part :>> Base_Type : Temp;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 12[byte];
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { out :>> type : Reading; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { in :>> type : Reading; }
    }

    part def Producer_p :> Process {
        port level: DataPort { out :>> type : Reading; }
        part producer: Producer;
        connection c1: PortConnection connect producer.level to level;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port level: DataPort { in :>> type : Reading; }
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

package IdxLib {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            def allNonNeg(ts: IndexedBad::Temps): HAMR_Base_Types::Boolean :=
                (0 .. 2) -> forAll {in k; ts#(k).degrees >= 0 [i32]};
            def small(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                x <= 134 [i32];
    }*/
}
