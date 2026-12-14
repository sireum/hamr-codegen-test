// Model for the C GUMBOX generator (CppPythonTestingAndMonitoring-design.md, section 1;
// milestone 1, steps 2 and 3): one clause per construct the lowering must handle, so that the
// resolved ASTs can be inspected and the C predicates compared with arsit's Slang GumboX.
package GumboC {
    private import HAMR::*;

    enum def Mode { Idle; Run; }

    part def Arr :> Array {
        part :>> Base_Type : Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // a record with an invariant that holds an array
    part def Rec_i :> Struct {
        part vals: Arr;
        part mode: Mode;
        part t: Base_Types::Float_32;
        language "GUMBO" /*{
            invariants
                inv nonNegative "t is not negative":
                    t >= 0.0 [f32];
        }*/
    }

    // invariants are recursive: Outer_i and RecArr have none of their own, but hold Rec_i's
    part def Outer_i :> Struct {
        part inner: Rec_i;
        part n: Base_Types::Integer_32;
    }

    part def RecArr :> Array {
        part :>> Base_Type : Rec_i;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // deeper and indirect nesting: a record holding an array of records, and an array of arrays
    part def Holder_i :> Struct {
        part recs: RecArr;
    }

    part def RecArrArr :> Array {
        part :>> Base_Type : RecArr;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // an invariant that can throw (division by zero) or be false: in a record after a false field,
    // and in an array after a false element, the exception is the result -- a false earlier part
    // does not hide it.  (Two distinguishable exceptions are not expressible here: `.toU8` is not
    // rewritten inside a datatype invariant, and / and % by zero throw the same exception.)
    part def Div_i :> Struct {
        part n: Base_Types::Integer_32;
        part d: Base_Types::Integer_32;
        language "GUMBO" /*{
            invariants
                inv quotient "n / d is not negative":
                    (n / d) >= 0 [i32];
        }*/
    }

    part def DivArr :> Array {
        part :>> Base_Type : Div_i;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def Pair_i :> Struct {
        part a: Rec_i;
        part b: Div_i;
    }

    part def Periodic_Thread :> Thread {
        attribute :>> Period = 1[s];
        attribute :>> Dispatch_Protocol = Periodic;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def per_t :> Periodic_Thread {
        port a: DataPort { in :>> type : Base_Types::Integer_8; }
        port b: DataPort { in :>> type : Base_Types::Unsigned_16; }
        port r: DataPort { in :>> type : Rec_i; }
        port o: EventDataPort { out :>> type : Base_Types::Integer_32; }
        port z: DataPort { out :>> type : Base_Types::Integer_64; }
        // (a port named `s` crashes the SysML front end, "TODO: PortUsage": `s` is also the
        // seconds unit in `Period = 1[s]`)
        port nm: DataPort { in :>> type : Base_Types::String; }
        port ch: DataPort { in :>> type : Base_Types::Character; }
        port outer: DataPort { in :>> type : Outer_i; }
        port recs: DataPort { in :>> type : RecArr; }
        port holder: DataPort { in :>> type : Holder_i; }
        port rr: DataPort { in :>> type : RecArrArr; }
        port pair: DataPort { in :>> type : Pair_i; }
        port divs: DataPort { in :>> type : DivArr; }
        language "GUMBO" /*{
            state
                cnt: Base_Types::Integer_32;
            functions
                def twice(x: Base_Types::Integer_8): Base_Types::Integer_8 := x + x;
            integration
                assume aSmall "a is small":
                    (a >= -10 [i8]) & (a <= 10 [i8]);
            initialize
                modifies cnt;
                guarantee initCnt:
                    cnt == 0 [i32];
            compute
                modifies cnt;
                assume convert "a widened stays small":
                    a.toS16 < 100 [i16];
                guarantee counts "cnt counts dispatches":
                    cnt == In(cnt) + 1 [i32];
                guarantee sends "o carries the count":
                    MustSend(o, cnt);
                guarantee doubled "twice is a plus a":
                    twice(a) == a + a;
                guarantee wide "z is b, widened":
                    z == b.toS64;
                guarantee indexed "the first element is not the minimum":
                    r.vals#(0) != -128 [i8];
                guarantee quantified "every element is at least the minimum":
                    (0 .. 3) -> forAll {in i; r.vals#(i) >= -128 [i8]};
                guarantee enumerated "the mode is a mode":
                    (r.mode == GumboC::Mode.Idle) | (r.mode == GumboC::Mode.Run);
                compute_cases
                    case nonNeg "a not negative":
                        assume a >= 0 [i8];
                        guarantee cnt > In(cnt);
        }*/
    }

    part def per_p :> Process {
        port o: EventDataPort { out :>> type : Base_Types::Integer_32; }
        part t: per_t;
        connection c1: PortConnection
            connect t.o to o;
        attribute :>> Domain = 2;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def spo_t :> Thread {
        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1[s];
        port e: EventDataPort { in :>> type : Base_Types::Integer_32; }
        port f: EventDataPort { out :>> type : Base_Types::Integer_32; }
        language "GUMBO" /*{
            state
                last: Base_Types::Integer_32;
            compute
                modifies last;
                handle e:
                    modifies last;
                    guarantee latched "last is what arrived":
                        last == e;
        }*/
    }

    part def spo_p :> Process {
        port e: EventDataPort { in :>> type : Base_Types::Integer_32; }
        port f: EventDataPort { out :>> type : Base_Types::Integer_32; }
        part t: spo_t;
        connection c1: PortConnection
            connect e to t.e;
        connection c2: PortConnection
            connect t.f to f;
        attribute :>> Domain = 3;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part pp: per_p;
        part sp: spo_p;
        connection v1: PortConnection
            connect pp.o to sp.e;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate pp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate sp to proc;
    }
}
