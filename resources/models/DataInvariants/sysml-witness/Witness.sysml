// Regression model for the witness defaults (GumboRustWitness, plan step 2 of
// hamr/codegen/doc/GumboVerusInvariants-design.md; see DataInvariantTests).  Each type exercises
// one rule of the derivation:
//  - Neg: an interval that excludes 0 picks the bound nearest 0 (m = -3);
//  - Child: n in 5..9 picks 5; k >= 2 picks 2;
//  - Flags: bool and enum equalities (armed, not ready, mode == Run);
//  - Coupled: disjunctions chosen together across clauses, in either clause order (x = y = 1);
//  - Parent: its own clause constrains child.n, so child is solved together with Child's
//    clauses (n = 5, not 0; k keeps Child's 2), while other keeps Child_WITNESS; third.n >= 7
//    writes out a Child unlike Child_WITNESS (n = 7), so Parent's witness lemma must not hide
//    Child's D-Inv, whose lemma covers only Child_WITNESS;
//  - Range: an arithmetic clause the derivation doesn't recognize: a candidate (lo = 0, hi = 1,
//    which satisfies it) in the editable Range.witness.rs, with a warning;
//  - Band: bounds and a relation between fields (temp-control's SetPoint shape): solved, the
//    relation met by moving hi up to lo (lo = hi = 50);
//  - Partial: a clause recognized in part: its bounds still apply, so the candidate is lo = 50,
//    hi = 0 (which satisfies the arithmetic part too);
//  - Pick: a disjunction of an unrecognized disjunct and a recognized, complete one: solved
//    through the latter (a = 7);
//  - Top3: a clause on mid.grand.n, two levels down, brings in Grand's clauses (n = 5, not 0);
//  - Wide: n = m = 300 meets n <= m, but the array of Small (whose own n is an i8) keeps its
//    elements' default n = 0;
//  - Wrapper: a clause on child.n the derivation doesn't recognize: a candidate that keeps
//    Child_WITNESS; the Verus test writes out another Child in Wrapper.witness.rs, which needs
//    Child's D-Inv from the hint's ensures (Wrapper's lemma hides it);
//  - Extra: no clauses of its own, only fields with witnesses (two of them candidates).

package Witness {

    private import HAMR::*;

    enum def Mode {
        enum Off;
        enum Idle;
        enum Run;
    }

    part def Neg :> Struct {
        part m: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Below: m <= -3 [i32];
        }*/
    }

    part def Child :> Struct {
        part n: HAMR_Base_Types::Integer_32;
        part k: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv NInRange: (n >= 5 [i32]) & (n <= 9 [i32]);
                inv KAtLeast2: k >= 2 [i32];
        }*/
    }

    part def Flags :> Struct {
        part armed: HAMR_Base_Types::Boolean;
        part ready: HAMR_Base_Types::Boolean;
        attribute mode : Mode;

        language "GUMBO" /*{
            invariants
                inv Armed: armed;
                inv NotReady: not ready;
                inv Running: mode == Witness::Mode.Run;
        }*/
    }

    part def Coupled :> Struct {
        part x: HAMR_Base_Types::Integer_32;
        part y: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv XA: (x == 0 [i32]) | (x == 1 [i32]);
                inv XB: (x == 2 [i32]) | (x == 1 [i32]);
                inv YB: (y == 2 [i32]) | (y == 1 [i32]);
                inv YA: (y == 0 [i32]) | (y == 1 [i32]);
        }*/
    }

    part def Parent :> Struct {
        part child: Child;
        part other: Child;
        part third: Child;

        language "GUMBO" /*{
            invariants
                inv ChildN: child.n <= 7 [i32];
                inv ThirdN: third.n >= 7 [i32];
        }*/
    }

    part def Wrapper :> Struct {
        part child: Child;

        language "GUMBO" /*{
            invariants
                inv Shifted: child.n + 1 [i32] >= 6 [i32];
        }*/
    }

    part def Range :> Struct {
        part lo: HAMR_Base_Types::Integer_32;
        part hi: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Ordered: lo + 1 [i32] <= hi;
                inv HiPositive: hi >= 1 [i32];
        }*/
    }

    part def Band :> Struct {
        part lo: HAMR_Base_Types::Integer_32;
        part hi: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv InBand: (lo >= 50 [i32]) & (hi <= 110 [i32]) & (lo <= hi);
        }*/
    }

    part def Partial :> Struct {
        part lo: HAMR_Base_Types::Integer_32;
        part hi: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv InBandish: (lo >= 50 [i32]) & (hi <= 110 [i32]) & (lo - hi >= 0 [i32]);
        }*/
    }

    part def Pick :> Struct {
        part a: HAMR_Base_Types::Integer_32;
        part b: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv OrderedOrSeven: (a + 1 [i32] <= b) | (a == 7 [i32]);
        }*/
    }

    part def Grand :> Struct {
        part n: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv NInRange: (n >= 5 [i32]) & (n <= 9 [i32]);
        }*/
    }

    part def Mid :> Struct {
        part grand: Grand;
    }

    part def Top3 :> Struct {
        part mid: Mid;

        language "GUMBO" /*{
            invariants
                inv DeepN: mid.grand.n <= 7 [i32];
        }*/
    }

    part def Small :> Struct {
        part n: HAMR_Base_Types::Integer_8;
    }

    part def Smalls :> Array {
        part :>> Base_Type : Small;
        attribute :>> Dimensions = 1;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 1[byte];
    }

    part def Wide :> Struct {
        part n: HAMR_Base_Types::Integer_32;
        part m: HAMR_Base_Types::Integer_32;
        part items: Smalls;

        language "GUMBO" /*{
            invariants
                inv Big: (n >= 300 [i32]) & (n <= m);
        }*/
    }

    part def Extra :> Struct {
        part band: Band;
        part pick: Pick;
        part partial: Partial;
        part top3: Top3;
        part wide: Wide;
        part wrapper: Wrapper;
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port neg: DataPort { out :>> type : Neg; }
        port flags: DataPort { out :>> type : Flags; }
        port coupled: DataPort { out :>> type : Coupled; }
        port parent: DataPort { out :>> type : Parent; }
        port rng: DataPort { out :>> type : Range; }
        port extra: DataPort { out :>> type : Extra; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port neg: DataPort { in :>> type : Neg; }
        port flags: DataPort { in :>> type : Flags; }
        port coupled: DataPort { in :>> type : Coupled; }
        port parent: DataPort { in :>> type : Parent; }
        port rng: DataPort { in :>> type : Range; }
        port extra: DataPort { in :>> type : Extra; }
    }

    part def Producer_p :> Process {
        port neg: DataPort { out :>> type : Neg; }
        port flags: DataPort { out :>> type : Flags; }
        port coupled: DataPort { out :>> type : Coupled; }
        port parent: DataPort { out :>> type : Parent; }
        port rng: DataPort { out :>> type : Range; }
        port extra: DataPort { out :>> type : Extra; }
        part producer: Producer;
        connection c1: PortConnection connect producer.neg to neg;
        connection c2: PortConnection connect producer.flags to flags;
        connection c3: PortConnection connect producer.coupled to coupled;
        connection c4: PortConnection connect producer.parent to parent;
        connection c5: PortConnection connect producer.rng to rng;
        connection c6: PortConnection connect producer.extra to extra;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port neg: DataPort { in :>> type : Neg; }
        port flags: DataPort { in :>> type : Flags; }
        port coupled: DataPort { in :>> type : Coupled; }
        port parent: DataPort { in :>> type : Parent; }
        port rng: DataPort { in :>> type : Range; }
        port extra: DataPort { in :>> type : Extra; }
        part consumer: Consumer;
        connection c1: PortConnection connect neg to consumer.neg;
        connection c2: PortConnection connect flags to consumer.flags;
        connection c3: PortConnection connect coupled to consumer.coupled;
        connection c4: PortConnection connect parent to consumer.parent;
        connection c5: PortConnection connect rng to consumer.rng;
        connection c6: PortConnection connect extra to consumer.extra;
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

        connection c1: PortConnection connect producer.neg to consumer.neg;
        connection c2: PortConnection connect producer.flags to consumer.flags;
        connection c3: PortConnection connect producer.coupled to consumer.coupled;
        connection c4: PortConnection connect producer.parent to consumer.parent;
        connection c5: PortConnection connect producer.rng to consumer.rng;
        connection c6: PortConnection connect producer.extra to consumer.extra;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
