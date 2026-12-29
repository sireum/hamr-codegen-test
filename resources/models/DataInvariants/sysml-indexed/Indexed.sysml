// Regression model for indexed data invariants (see DataInvariantTests; plan step 9d of
// hamr/codegen/doc/GumboVerusInvariants-design.md): clauses that index an array field by a
// constant and by a quantified variable, with `size`, a guard that keeps the index in bounds, an
// empty range, sibling quantifiers that reuse a name, a nested quantifier, `exists`, an index
// into an array inside an array's element, guards from `|` and from both branches of `if`, an
// indexed field in a library function the checker inlines, a clause named like a quantifier
// helper, and a doubly quantified clause on Grid over Rows' Readings (Grid's witness lemma must
// hide Rows' D-Inv: unfolded, Reading's quantified clauses crashed Z3).  Reading is declared before
// the array it indexes (the order the indexing type's fingerprint import must survive).  Every
// clause holds for all-zero values, so the witness candidates verify.

package Indexed {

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
                // a constant index, and a field of the element
                inv FirstNonNeg:
                    temps#(0).degrees >= 0 [i32];
                // a quantified index and size
                inv Sorted:
                    (0 .. size(temps) - 2) -> forAll {in i; temps#(i).degrees <= temps#(i + 1).degrees};
                // exists
                inv SomeNonNeg:
                    (0 .. 2) -> exists {in i; temps#(i).degrees >= 0 [i32]};
                // only the guard keeps the index in bounds
                inv Guarded:
                    (0 .. 5) -> forAll {in i; i < 3 implies temps#(i).degrees <= 134 [i32]};
                // an empty range
                inv Empty:
                    (1 .. 0) -> forAll {in i; temps#(i).degrees == 1 [i32]};
                // sibling quantifiers reuse a name
                inv Siblings:
                    ((0 .. 2) -> forAll {in i; temps#(i).degrees >= -128 [i32]}) &
                    ((0 .. 2) -> forAll {in i; temps#(i).degrees <= 134 [i32]});
                // a nested quantifier (the outer one indexes by its own variable too, for its trigger)
                inv Nested:
                    (0 .. 2) -> forAll {in i; temps#(i).degrees >= -128 [i32] &
                        (0 .. i) -> exists {in j; temps#(j).degrees <= temps#(i).degrees}};
                // only the left operand of an or keeps the indices in bounds, also in the nested
                // quantifier's helper, which requires it
                inv GuardedOr:
                    (0 .. 5) -> forAll {in i; (i >= 3) | (temps#(i).degrees <= 134 [i32] &
                        ((0 .. i) -> exists {in j; temps#(j).degrees <= temps#(i).degrees}))};
                // the condition keeps the indices in bounds in the then branch, its negation in the
                // else branch, also in the nested quantifiers' helpers
                inv GuardedIf:
                    (0 .. 5) -> forAll {in i;
                        (if i < 3 ? (temps#(i).degrees <= 134 [i32] &
                            ((0 .. i) -> exists {in j; temps#(j).degrees <= temps#(i).degrees})) else true) &
                        (if i >= 3 ? true else (temps#(i).degrees >= -128 [i32] &
                            ((0 .. i) -> exists {in j; temps#(j).degrees >= temps#(i).degrees})))};
                // an indexed field in a library function the checker inlines
                inv LibIndexed:
                    IdxLib::GUMBO__Library::firstNonNeg(temps);
                // named like SomeNonNeg's quantifier helper, which takes another name
                inv SomeNonNeg__q0:
                    temps#(1).degrees >= -128 [i32];
        }*/
    }

    part def Temps :> Array {
        part :>> Base_Type : Temp;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 12[byte];
    }

    part def Rows :> Array {
        part :>> Base_Type : Reading;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 32[byte];
    }

    part def Grid :> Struct {
        part rows: Rows;

        language "GUMBO" /*{
            invariants
                // an index into an array inside an array's element (parenthesized: the SysML parser
                // drops the first index and the field of an unparenthesized rows#(1).temps#(2))
                inv Corner:
                    (rows#(1)).temps#(2).degrees >= -128 [i32];
                // every cell of every row (the outer quantifier indexes by its own variable too, for
                // its trigger)
                inv AllCells:
                    (0 .. 1) -> forAll {in i; rows#(i).temps#(0).degrees <= 134 [i32] &
                        (0 .. 2) -> forAll {in j; rows#(i).temps#(j).degrees <= 134 [i32]}};
        }*/
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { out :>> type : Grid; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port level: DataPort { in :>> type : Grid; }
    }

    part def Producer_p :> Process {
        port level: DataPort { out :>> type : Grid; }
        part producer: Producer;
        connection c1: PortConnection connect producer.level to level;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port level: DataPort { in :>> type : Grid; }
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
            def firstNonNeg(ts: Indexed::Temps): HAMR_Base_Types::Boolean :=
                ts#(0).degrees >= 0 [i32];
    }*/
}
