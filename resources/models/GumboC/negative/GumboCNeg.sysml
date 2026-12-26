// Negative cases for the C GUMBOX normalization (milestone 1, step 2b-2; GumboCNormTest): clauses
// the front end and resolver accept but the C GUMBOX must reject with a positioned error, and one
// valid clause the arsit GumboX cannot compile (so it is not in models/GumboC).
package GumboCNeg {
    private import HAMR::*;

    part def Arr :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def Grid :> Array {
        part :>> Base_Type : Arr;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def Cell_i :> Struct {
        part cells: Arr;
    }

    part def Cells :> Array {
        part :>> Base_Type : Cell_i;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    language "GUMBO" /*{
        library
          functions
            def libReal(x: HAMR_Base_Types::Float): HAMR_Base_Types::Boolean := x == x;
            def libPos(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := x >= 0 [i32];
            // mutual recursion: valid GUMBO, rejected by the C GUMBOX (an unbounded C stack)
            def libEven(n: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := if n == 0 [i32] ? true else libOdd(n - 1 [i32]);
            def libOdd(n: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := if n == 0 [i32] ? false else libEven(n - 1 [i32]);
    }*/

    part def q_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port fl: DataPort { in :>> type : HAMR_Base_Types::Float; }
        port zi: DataPort { in :>> type : HAMR_Base_Types::Integer; }
        port nm: DataPort { in :>> type : HAMR_Base_Types::String; }
        language "GUMBO" /*{
            state
                k: HAMR_Base_Types::Integer_32;
                sa: Arr;
            functions
                def fr(x: HAMR_Base_Types::Float): HAMR_Base_Types::Boolean := x == x;
            initialize
                modifies k, sa;
                guarantee initIn "no pre-state in initialize":
                    k == In(k);
                guarantee initPort "no in-port reads in initialize":
                    a >= 0 [i8];
            compute
                modifies k, sa;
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

    // valid, in a thread inside the profile: a state variable inside an assume's index is the
    // pre-state (the resolver once left k bare there, which arsit's CEP_Pre could not compile);
    // chained indexing (the SysML AST builder once indexed the base expression each time).
    part def idx_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port a: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        language "GUMBO" /*{
            state
                k: HAMR_Base_Types::Integer_32;
                sa: Arr;
                gr: Grid;
                cs: Cells;
            compute
                modifies k, sa, gr, cs;
                assume aIdxState "a state array indexed by state, in an assume":
                    sa#(k.toZ) >= -128 [i8];
                guarantee usesLib "a library function":
                    GumboCNeg::GUMBO__Library::libPos(k);
                guarantee usesRec "a recursive library function":
                    GumboCNeg::GUMBO__Library::libEven(k);
                guarantee chained "an array of arrays, indexed twice":
                    gr#(1)#(2) == 5 [i8];
                guarantee chainedField "a field of an element, indexed":
                    cs#(1).cells#(2) == 6 [i8];
        }*/
    }

    part def idx_p :> Process {
        part t: idx_t;
        attribute :>> Domain = 3;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part qp: q_p;
        part ip: idx_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate qp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate ip to proc;
    }
}
