// C names the C GUMBOX would define twice (milestone 1, step 2c): two thread paths that mangle
// alike (a_b.t and a.b_t), and case ids X and X_u (the generated `_u` form of X).
package GumboCCollide {
    private import HAMR::*;

    part def t_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : Base_Types::Integer_8; }
        language "GUMBO" /*{
            compute
                guarantee g "a is not the minimum":
                    a != -128 [i8];
        }*/
    }

    part def c_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : Base_Types::Integer_8; }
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

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part a_b: p1;
        part a: p2;
        part cp: p3;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate a_b to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate a to proc;
        allocation b2: Deployment_Properties::Actual_Processor_Binding
            allocate cp to proc;
    }
}
