// C names the C GUMBOX would define twice (milestone 1, step 2c): two thread paths that mangle
// alike (a_b.t and a.b_t) or differ only in case (cq.t and CQ.t), and case ids X and X_u (the
// generated `_u` form of X); and an invariant no thread uses that calls a recursive function (it is
// reported, not silently dropped). A type named like another's NaN helper is in gen-types.
package GumboCCollide {
    private import HAMR::*;

    language "GUMBO" /*{
        library
          functions
            def libEven(n: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := if n == 0 [i32] ? true else libOdd(n - 1 [i32]);
            def libOdd(n: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := if n == 0 [i32] ? false else libEven(n - 1 [i32]);
    }*/

    // used only by a process port: no thread's error would mention it
    part def Rec2_i :> Struct {
        part n: HAMR_Base_Types::Integer_32;
        language "GUMBO" /*{
            invariants
                inv even "n is even, recursively":
                    GumboCCollide::GUMBO__Library::libEven(n);
        }*/
    }

    part def t_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        language "GUMBO" /*{
            compute
                guarantee g "a is not the minimum":
                    a != -128 [i8];
        }*/
    }

    part def c_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        language "GUMBO" /*{
            compute
                compute_cases
                    case X "a case":
                        assume a > 0 [i8];
                        guarantee a > -1 [i8];
                    case X_u "a case named like X's generated _u form":
                        assume a > 0 [i8];
                        guarantee a > -2 [i8];
        }*/
    }

    part def p1 :> Process {
        part t: t_t;
        attribute :>> Domain = 2;
    }

    part def p2 :> Process {
        part b_t: t_t;
        attribute :>> Domain = 3;
    }

    part def p3 :> Process {
        part c: c_t;
        attribute :>> Domain = 4;
    }

    part def p4 :> Process {
        part t: t_t;
        attribute :>> Domain = 5;
    }

    part def p6 :> Process {
        part t: t_t;
        attribute :>> Domain = 7;
    }

    part def p5 :> Process {
        port r2: DataPort { out :>> type : Rec2_i; }
        part t: t_t;
        attribute :>> Domain = 6;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part a_b: p1;
        part a: p2;
        part cp: p3;
        part cq: p4;
        part CQ: p6;
        part hp: p5;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate a_b to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate a to proc;
        allocation b2: Deployment_Properties::Actual_Processor_Binding
            allocate cp to proc;
        allocation b3: Deployment_Properties::Actual_Processor_Binding
            allocate cq to proc;
        allocation b4: Deployment_Properties::Actual_Processor_Binding
            allocate CQ to proc;
        allocation b5: Deployment_Properties::Actual_Processor_Binding
            allocate hp to proc;
    }
}
