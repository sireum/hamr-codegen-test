// Edge shapes for the C GUMBOX's comparison with the Slang runtime (milestone 1, step 2b-4b;
// GumboCOracleTest): every error kind, the first error when two parts fail, errors suppressed by
// short circuits and a quantifier's early exit, function calls (and a failure inside one), Z near
// int64_t, wrapped and non-wrapped arithmetic, typed quantifier bounds at a type's extremes,
// Strings, Characters, F64, aggregate equality with floats, NaN across calls, conversions, xor, if,
// out ports, an integration constraint, a datatype invariant indexing its array field. Each clause can
// be true and false, except nonWrapped (always fails), quantForall (never true: its range runs past the
// array) and quantExists (never false), which test failures and their suppression. (Not here: shifts, which SysML GUMBO has no operator for.) Its AIR comes from this
// checkout's front end: an earlier resolver could not index an invariant's array field.
// A model of its own: models/GumboC also feeds arsit's expected outputs.
package GumboCOracle {
    private import HAMR::*;

    part def Arr :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def FRec_i :> Struct {
        part t: HAMR_Base_Types::Float_32;
        part s: HAMR_Base_Types::Integer_8;
    }

    part def AH_i :> Struct {
        part a: Arr;
        language "GUMBO" /*{
            invariants
                inv nonDecreasing "an invariant that indexes its array field":
                    a#(0) <= a#(1);
        }*/
    }

    part def o_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port x: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port y: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port w: DataPort { in :>> type : HAMR_Base_Types::Integer_64; }
        port u: DataPort { in :>> type : HAMR_Base_Types::Unsigned_64; }
        port v: DataPort { in :>> type : HAMR_Base_Types::Unsigned_8; }
        port sb: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port d: DataPort { in :>> type : HAMR_Base_Types::Float_64; }
        port f: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port ch: DataPort { in :>> type : HAMR_Base_Types::Character; }
        port nm: DataPort { in :>> type : HAMR_Base_Types::String; }
        port arr: DataPort { in :>> type : Arr; }
        port p: DataPort { in :>> type : FRec_i; }
        port q: DataPort { in :>> type : FRec_i; }
        port ev: EventDataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port ah: DataPort { in :>> type : AH_i; }
        port o: EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        language "GUMBO" /*{
            state
                k: HAMR_Base_Types::Integer_32;
            functions
                def f3(a: HAMR_Base_Types::Integer_32, b: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Integer_32 := a / b;
                def f2(a: HAMR_Base_Types::Integer_32, b: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Integer_32 := f3(a, b) * 2 [i32];
                def f1(a: HAMR_Base_Types::Integer_32, b: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Integer_32 := f2(a, b) + 1 [i32];
                def fnan(t: HAMR_Base_Types::Float_32): HAMR_Base_Types::Float_32 := t + 1.0 [f32];
            integration
                assume evPos "an integration constraint on an event port":
                    ev > 0 [i32];
            compute
                modifies k;
                // every error kind
                assume divZero "S32 division, by zero":
                    x / y >= 0 [i32];
                assume minDiv "S32 MIN / -1 wraps to MIN (not positive)":
                    x / (0 [i32] - 1 [i32]) > 0 [i32];
                assume remZero "S32 remainder":
                    x % y == 0 [i32];
                assume convRange "S32 to S8":
                    x.toS8 == 0 [i8];
                assume convU16 "S32 to U16":
                    x.toU16 > 1 [u16];
                assume convS8 "U8 to S8":
                    v.toS8 <= 5 [i8];
                assume convS64 "U64 to S64":
                    u.toS64 <= 5 [i64];
                assume convU32 "S64 to U32":
                    w.toU32 > 5 [u32];
                assume convF64 "F32 to F64":
                    f.toF64 > 0.0 [f64];
                assume indexRange "an index from a port":
                    arr#(x.toZ) >= 0 [i8];
                assume absent "an event payload without HasEvent":
                    ev > 0 [i32];
                // (GUMBO reaches a non-wrapped type only through its literals: no conversion yields one)
                assume nonWrapped "Z8 arithmetic leaves its range":
                    120 [z8] + 10 [z8] > 0 [z8];
                assume zLimit "Z beyond int64_t":
                    w.toZ * w.toZ > 4294967296 [z];
                assume zMinDiv "Z MIN / -1":
                    w.toZ / (0 [z] - 1 [z]) >= w.toZ;
                assume u64toZ "U64 above INT64_MAX to Z":
                    u.toZ > 100 [z];
                // the first error when two parts fail (eager &), in both orders
                assume firstDiv "a division, then an index":
                    (x / y <= 5 [i32]) & (arr#(x.toZ) >= 0 [i8]);
                assume firstIdx "an index, then a division":
                    (arr#(x.toZ) >= 0 [i8]) & (x / y <= 5 [i32]);
                // errors suppressed by short circuits
                assume condAnd "no division by zero behind and":
                    (y != 0 [i32]) and (x / y > 0 [i32]);
                assume condOr "no remainder by zero behind or":
                    (y == 0 [i32]) or (x % y == 0 [i32]);
                assume condImply "no payload read behind implies":
                    HasEvent(ev) implies (ev > 0 [i32]);
                // a quantifier's early exit suppresses a later index error
                assume quantExists "exists over 0 .. 4 on a 4-element array":
                    (0 .. 4) -> exists {in i; arr#(i) == 0 [i8]};
                assume quantForall "forAll over 0 .. 4 on a 4-element array":
                    (0 .. 4) -> forAll {in i; arr#(i) != 7 [i8]};
                assume quantIn "forAll within the array":
                    (0 .. 3) -> forAll {in i; arr#(i) < 5 [i8]};
                // typed quantifier bounds at the type's extremes
                assume quantMax "S8 up to 127":
                    (126 [i8] .. 127 [i8]) -> forAll {in j; j > sb};
                assume quantMin "S8 from -128":
                    (-128 [i8] .. -127 [i8]) -> exists {in j; j == sb};
                assume quantU8 "U8 up to 255":
                    (254 [u8] .. 255 [u8]) -> forAll {in j; j >= v};
                // function calls, a failure inside the innermost
                assume calls "three calls deep":
                    f1(x, y) >= 0 [i32];
                // wrapped arithmetic
                assume wrapU8 "U8 wraps":
                    v + v >= v;
                assume wrapS32 "S32 wraps":
                    (x * x >= 0 [i32]) & (0 [i32] - x == -x);
                assume u64Ops "U64 wraps":
                    u + u >= u;
                assume u64Big "U64 above INT64_MAX":
                    u > 9223372036854775807 [u64];
                assume xorB "eager exclusive or":
                    (x > 0 [i32]) xor (y > 0 [i32]);
                assume ite "an if expression":
                    (if x > 0 [i32] ? x else y) >= 0 [i32];
                // Strings, Characters, F64
                assume strEq "a String literal":
                    nm == "abc";
                assume strNe "the empty String":
                    nm != "";
                assume chars "Characters compare as code points":
                    ch < "a" [c];
                assume charToU32 "a Character's code point":
                    ch.toU32 > 127 [u32];
                assume charSub "Character arithmetic":
                    ch - "a" [c] < "z" [c];
                assume f64Gt "F64 arithmetic and comparison":
                    d + 1.0 [f64] > d;
                assume f64Eq "F64 equality is by bits":
                    d * 0.1 [f64] == d / 10.0 [f64];
                // aggregate equality with floats; NaN across a call
                assume recEq "records with a float field":
                    p == q;
                assume nanCall "a computed float through a call":
                    fnan(f) > f;
                assume nanRec "a record field through a call":
                    fnan(p.t) >= 1.0 [f32];
                assume statePre "state in an assume is the pre-state":
                    k >= 0 [i32];
                guarantee statePost "the post-state and In(k)":
                    k >= In(k);
                guarantee sendX "MustSend with a value":
                    MustSend(o, x);
                guarantee noSendO "NoSend, or an out payload":
                    (NoSend(o)) or (o > 0 [i32]);
        }*/
    }

    part def o_p :> Process {
        part t: o_t;
        attribute :>> Domain = 2;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part op: o_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate op to proc;
    }
}
