// Acceptance model of milestone 1, step 3 (~/devel/archive/ros2-unit-testing/m1/step3/PLAN.md): the C
// GUMBOX's predicates against arsit's Slang GumboX on the cases the design names -- indexing in and
// out of range, non-wrapped z8/n8/u1/u9 (each overflowing) beside wrapped u8/u16, signed Character intermediates,
// eager implication, two distinguishable errors in array elements (their order), exact floats (signed
// zero, NaN payloads, by bits), and
// a handler-only thread. Errors that depend on a non-wrapped constant are guarded by a port, so they
// occur on some vectors only.
package GumboCConform {
    private import HAMR::*;

    part def Arr4 :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // an invariant with two distinguishable errors: division by zero when k is 0, an index outside
    // the array otherwise -- an array of them tells which element is checked first
    part def E_i :> Struct {
        part k: HAMR_Base_Types::Integer_8;
        part d: HAMR_Base_Types::Integer_8;
        part a: Arr4;
        language "GUMBO" /*{
            invariants
                inv twoKinds "a division or an index, by k":
                    (if k == 0 [i8] ? (10 [i8] / d) else a#(d.toZ)) >= -128 [i8];
        }*/
    }

    part def EArr :> Array {
        part :>> Base_Type : E_i;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def c_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port idx: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port arr: DataPort { in :>> type : Arr4; }
        port ch: DataPort { in :>> type : HAMR_Base_Types::Character; }
        port w8: DataPort { in :>> type : HAMR_Base_Types::Unsigned_8; }
        port w16: DataPort { in :>> type : HAMR_Base_Types::Unsigned_16; }
        port f: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port f2: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port g: DataPort { in :>> type : HAMR_Base_Types::Float_64; }
        port es: DataPort { in :>> type : EArr; }
        port o: EventDataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        language "GUMBO" /*{
            integration
                assume idxSmall "idx is within a few of the array":
                    (idx >= -2 [i32]) & (idx <= 6 [i32]);
            compute
                assume notMin "w16 is not zero":
                    w16 != 0 [u16];
                guarantee indexed "an index from a port, in or out of range":
                    arr#(idx.toZ) >= 0 [i8];
                guarantee u9Range "u9 arithmetic past its maximum, when w8 is large":
                    (w8 > 200 [u8]) implies (511 [u9] + 1 [u9] > 0 [u9]);
                guarantee z8Range "z8 arithmetic past its maximum, when w8 is above 100":
                    (w8 > 100 [u8]) implies (120 [z8] + 10 [z8] > 0 [z8]);
                // (guarded by w16, not w8: z8Range before it already fails for every w8 above 100)
                guarantee u1Range "u1 arithmetic past its maximum (1), when w16 is above 60000":
                    (w16 > 60000 [u16]) implies (1 [u1] + 1 [u1] > 0 [u1]);
                guarantee n8Range "n8 arithmetic past its maximum (255), when w8 is above 50":
                    (w8 > 50 [u8]) implies (200 [n8] + 100 [n8] > 0 [n8]);
                guarantee smallLits "u1 and n8 literals beside wrapped u8 and u16 arithmetic":
                    (1 [u1] > 0 [u1]) & (8 [n8] > 7 [n8]) & (w8 + 1 [u8] != w8) & (w16 + 1 [u16] != w16);
                guarantee charSigned "the complement of a Character compares signed":
                    (~ch) < ch;
                guarantee eagerImpl "an eager implication evaluates its consequent":
                    '->:'(idx > 100 [i32], (10 [i32] / idx) > 0 [i32]);
                guarantee quantOrder "the first failing element of a quantifier":
                    (0 .. 1) -> forAll {in i; (if i == 0 ? (10 [i8] / arr#(0)) else arr#(arr#(1).toZ)) >= -128 [i8]};
                guarantee floatBits "signed zero and NaN bits":
                    (f == 0.0 [f32]) | (f == -0.0 [f32]) | (f < 1.0 [f32]) | (g >= 1.0 [f64]);
                // exact floats: == compares bits (Slang's F32.equals), so these differ from numeric ==
                guarantee zeroSign "minus zero, by bits (plus zero is not)":
                    f == -0.0 [f32];
                guarantee selfEq "a float equals itself by bits, a NaN included":
                    f == f;
                guarantee nanBits "two floats equal by bits (NaNs with different payloads are not)":
                    f == f2;
                guarantee wraps "wrapped u8 arithmetic":
                    w8 * 2 [u8] >= 0 [u8];
                compute_cases
                    case big "a large w16":
                        assume w16 > 1000 [u16];
                        guarantee MustSend(o, idx);
        }*/
    }

    // a handler-only thread: its only compute contracts are a handler's guarantees
    part def h_t :> Thread {
        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1[s];
        port e: EventDataPort { in :>> type : HAMR_Base_Types::Integer_16; }
        port q: EventDataPort { out :>> type : HAMR_Base_Types::Integer_16; }
        language "GUMBO" /*{
            compute
                handle e:
                    guarantee echoed "what arrives is sent, plus one":
                        MustSend(q, e + 1 [i16]);
        }*/
    }

    part def c_p :> Process {
        part t: c_t;
        attribute :>> Domain = 2;
    }

    part def h_p :> Process {
        part t: h_t;
        attribute :>> Domain = 3;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part cp: c_p;
        part hp: h_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate cp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate hp to proc;
    }
}
