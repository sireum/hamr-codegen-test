// Negative cases for the C GUMBOX normalization (milestone 1, step 2b-2; GumboCNormTest): clauses
// the front end and resolver accept but the C GUMBOX must reject with a positioned error, and one
// valid clause the arsit GumboX cannot compile (so it is not in models/GumboC).
package GumboCNeg {
    private import HAMR::*;

    part def Arr :> Array {
        part :>> Base_Type : Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    language "GUMBO" /*{
        library
          functions
            def libReal(x: Base_Types::Float): Base_Types::Boolean := x == x;
    }*/

    part def q_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : Base_Types::Integer_8; }
        port fl: DataPort { in :>> type : Base_Types::Float; }
        port zi: DataPort { in :>> type : Base_Types::Integer; }
        port nm: DataPort { in :>> type : Base_Types::String; }
        language "GUMBO" /*{
            state
                k: Base_Types::Integer_32;
                sa: Arr;
            functions
                def fr(x: Base_Types::Float): Base_Types::Boolean := x == x;
            initialize
                modifies k, sa;
                guarantee initIn "no pre-state in initialize":
                    k == In(k);
                guarantee initPort "no in-port reads in initialize":
                    a >= 0 [i8];
            compute
                modifies k, sa;
                // valid: the resolver leaves k (inside the index) bare; an assume reads it as pre-state
                assume aIdxState "a state array indexed by state, in an assume":
                    sa#(k.toZ) >= -128 [i8];
                guarantee realEq "Base_Types::Float is outside the profile":
                    fl == fl;
                guarantee intEq "Base_Types::Integer is outside the profile":
                    zi == zi;
                guarantee realFn "a function over Base_Types::Float":
                    fr(fl);
                guarantee realLib "a library function over Base_Types::Float":
                    GumboCNeg::GUMBO__Library::libReal(fl);
                guarantee temporal "temporal operators":
                    Globally[0,3] (a > 0 [i8]);
        }*/
    }

    part def q_p :> Process {
        part t: q_t;
        attribute :>> Domain = 2;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part qp: q_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate qp to proc;
    }
}
