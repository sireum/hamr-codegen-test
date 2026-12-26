// A datatype invariant that indexes an array field (GumboXIndexedInvariantTest): the resolver once left its
// index a bare Z, and arsit wrote the explicit `this` of `(this).a(i)` into D_Inv_<T>. The same model
// as hamr/sysml's resolver-crashes/invariant-index.
package Invariant_Index {
    private import HAMR::*;

    part def Arr :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_8;
        attribute :>> Dimensions = 4;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def AH_i :> Struct {
        part a: Arr;
        language "GUMBO" /*{
            invariants
                inv nonDecreasing "the first two elements are in order":
                    a#(0) <= a#(1);
        }*/
    }

    part def t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port ah: DataPort { in :>> type : AH_i; }
    }

    part def p :> Process {
        part tt: t;
        attribute :>> Domain = 2;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part pp: p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate pp to proc;
    }
}
