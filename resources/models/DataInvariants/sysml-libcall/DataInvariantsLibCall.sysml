// Regression model for the data-invariant predicates and checkers (see DataInvariantTests): data
// invariants that call GUMBO library functions (plan step 8 of
// hamr/codegen/doc/GumboVerusInvariants-design.md).  The checkers inline a library function's body
// (also one that calls another), keep the invariant's guard in force over an inlined division, and
// call the developer's checker realization of a spec method (8c).  LevelLib's own crate doesn't
// verify: per divides by a parameter nothing keeps nonzero (8b checks it as written).

package DataInvariantsLibCall {

    private import HAMR::*;

    part def Level :> Struct {
        part amount: HAMR_Base_Types::Integer_32;
        part count: HAMR_Base_Types::Unsigned_32;

        language "GUMBO" /*{
            invariants
                inv NonNegative:
                    LevelLib::GUMBO__Library::nonNegative(amount);
                // the library function guards its own division
                inv PerOk:
                    LevelLib::GUMBO__Library::perOk(count);
                // the invariant's guard keeps the inlined division's divisor nonzero
                inv PerGuarded:
                    count == 0 [u32] or LevelLib::GUMBO__Library::per(count) <= 100 [u32];
                // a spec method: the checker calls the developer's realization
                inv Acceptable:
                    LevelLib::GUMBO__Library::acceptable(amount);
                // an argument with a product, evaluated once at the call (its bound's proof stays exec)
                inv Square:
                    LevelLib::GUMBO__Library::squareOk((count % 256 [u32]) * (count % 256 [u32]));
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
            // calls another library function, which the checker inlines too
            def nonNegative(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                atLeast(x, 0 [i32]);

            def atLeast(x: HAMR_Base_Types::Integer_32, lo: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                x >= lo;

            def perOk(x: HAMR_Base_Types::Unsigned_32): HAMR_Base_Types::Boolean :=
                x == 0 [u32] or 100 [u32] / x <= 100 [u32];

            def per(x: HAMR_Base_Types::Unsigned_32): HAMR_Base_Types::Unsigned_32 :=
                100 [u32] / x;

            @spec def acceptable(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean;

            def squareOk(x: HAMR_Base_Types::Unsigned_32): HAMR_Base_Types::Boolean :=
                x * x >= 0 [u32];
    }*/
}
