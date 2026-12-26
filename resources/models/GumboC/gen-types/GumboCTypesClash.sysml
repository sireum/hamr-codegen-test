// A type named like another type's generated NaN helper (milestone 1, step 2): FRec_i holds a float,
// so the C GUMBOX may define hamr_GumboCTypesClash_FRec_i_has_nan, which is also FRec_i_has_nan's C
// name. The clash is a generation error, and no thread gets files (the types header would not compile).
package GumboCTypesClash {
    private import HAMR::*;

    part def FRec_i :> Struct {
        part x: HAMR_Base_Types::Float_32;
    }

    part def FRec_i_has_nan :> Struct {
        part y: HAMR_Base_Types::Integer_8;
    }

    part def h_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port f: DataPort { in :>> type : FRec_i; }
        port g: DataPort { in :>> type : FRec_i_has_nan; }
        language "GUMBO" /*{
            compute
                guarantee fEq "observes f's float bits":
                    f == f;
        }*/
    }

    part def h_p :> Process {
        part t: h_t;
        attribute :>> Domain = 2;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part hp: h_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate hp to proc;
    }
}
