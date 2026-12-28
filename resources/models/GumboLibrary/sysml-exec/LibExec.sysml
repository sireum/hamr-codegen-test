// Regression model for the verified executable GUMBO library functions (GumboLibraryTests; plan
// step 8b of hamr/codegen/doc/GumboVerusInvariants-design.md): a library whose functions verify
// only because of their parameters' data invariants and their own guards, and two that are not
// verified (signed division, and a call of it).

package LibExec {

    private import HAMR::*;

    part def Level :> Struct {
        part amount: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounded:
                    amount >= 0 [s32] and amount <= 1000 [s32];
        }*/
    }

    part def Levels :> Array {
        part :>> Base_Type : Level;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 16[byte];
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

package LevelOps {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            // can't overflow: the parameter's invariant bounds it
            def next(l: LibExec::Level): HAMR_Base_Types::Integer_32 :=
                l.amount + 1 [s32];

            // a result whose type has an invariant
            def keep(l: LibExec::Level): LibExec::Level :=
                l;

            // a quantifier whose body calls a function that requires the elements' invariant
            def allNext(ls: LibExec::Levels): HAMR_Base_Types::Boolean :=
                (0 .. 3) -> forAll {in i; next(ls#(i)) > 0 [s32]};

            // the guard keeps the divisor nonzero
            def ratio(a: HAMR_Base_Types::Unsigned_32, b: HAMR_Base_Types::Unsigned_32): HAMR_Base_Types::Boolean :=
                b != 0 [u32] implies a / b <= a;

            // a parameter named r and a quantified variable named lo: the helper's own names avoid them
            def renamed(r: LibExec::Levels): HAMR_Base_Types::Boolean :=
                (0 .. 3) -> forAll {in lo; next(r#(lo)) > 0 [s32]};

            // a nested quantifier: its helper requires the enclosing range, which keeps i in bounds
            // (the outer body also indexes ls by i: Verus's spec needs a trigger for i outside the inner one)
            def nested(ls: LibExec::Levels): HAMR_Base_Types::Boolean :=
                (0 .. 3) -> forAll {in i; ls#(i).amount >= 0 [s32] and (0 .. i) -> exists {in j; ls#(j).amount <= ls#(i).amount}};

            // an inclusive range that ends at the largest value the helper computes in (i128::MAX)
            def lastValue(ls: LibExec::Levels): HAMR_Base_Types::Boolean :=
                (170141183460469231731687303715884105727 .. 170141183460469231731687303715884105727) -> forAll {in i; ls#(i - 170141183460469231731687303715884105727).amount >= 0 [s32]};

            // a spec method: the developer's realization may assume the parameter's invariant
            @spec def acceptable(l: LibExec::Level): HAMR_Base_Types::Boolean;

            // not verified: signed division
            def half(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Integer_32 :=
                x / 2 [s32];

            // not verified: it calls half
            def halfPositive(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                half(x) > 0 [s32];
    }*/
}
