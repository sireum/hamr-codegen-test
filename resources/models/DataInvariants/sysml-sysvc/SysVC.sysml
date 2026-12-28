// Data invariants in the system VCs (plan step 6 of GumboVerusInvariants-design.md), for
// DataInvariantTests.  Level's data invariant is 1 <= v <= 100.
//
//   src  (C)    sends Levels on an event data port; no GUMBO contract, so the data invariant
//               of what it sends is trusted;
//   prod (Rust) writes a Level on an out data port, with an integration guarantee v <= 50;
//   cons (Rust) reads prod's Level (assumes v <= 50: needs prod's guarantee), src's Level
//               (assumes v >= 1: implied by the data invariant alone) and an environment Level
//               on an unconnected in port (trusted), and keeps a Level state variable.
//
// LevelLoop binds every place and holds only because of the data invariants (Init-State and
// prod's Next-Assert); ConsBest binds only cons's place, so prod's contract is not used.
package SysVC {
    private import HAMR::*;

    part def Level :> Struct {
        part v: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv InRange:
                    (v >= 1 [i32]) & (v <= 100 [i32]);
        }*/
    }

    part def Periodic_Thread :> Thread {
        attribute :>> Period = 1[s];
        attribute :>> Dispatch_Protocol = Periodic;
    }

    part def Periodic_Rust_Thread :> Periodic_Thread {
        attribute :>> Implementation_Language = Rust;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def src_t :> Periodic_Thread {
        port ext: EventDataPort { out :>> type : Level; }
    }

    part def src_p :> Process {
        port ext: EventDataPort { out :>> type : Level; }
        part src: src_t;
        connection c1: PortConnection
            connect src.ext to ext;
        attribute :>> Domain = 2;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def prod_t :> Periodic_Rust_Thread {
        port lvl: DataPort { out :>> type : Level; }

        language "GUMBO" /*{
            integration
                guarantee Capped:
                    lvl.v <= 50 [i32];
        }*/
    }

    part def prod_p :> Process {
        port lvl: DataPort { out :>> type : Level; }
        part prod: prod_t;
        connection c1: PortConnection
            connect prod.lvl to lvl;
        attribute :>> Domain = 3;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def cons_t :> Periodic_Rust_Thread {
        port lvl: DataPort { in :>> type : Level; }
        port ext: EventDataPort { in :>> type : Level; }
        // unconnected: the environment's
        port env: DataPort { in :>> type : Level; }

        language "GUMBO" /*{
            state
                best: Level;

            integration
                assume Capped:
                    lvl.v <= 50 [i32];
                assume ExtPositive:
                    ext.v >= 1 [i32];
        }*/
    }

    part def cons_p :> Process {
        port lvl: DataPort { in :>> type : Level; }
        port ext: EventDataPort { in :>> type : Level; }
        port env: DataPort { in :>> type : Level; }
        part cons: cons_t;
        connection c1: PortConnection
            connect lvl to cons.lvl;
        connection c2: PortConnection
            connect ext to cons.ext;
        connection c3: PortConnection
            connect env to cons.env;
        attribute :>> Domain = 4;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def Top_impl :> System {
        part proc: proc_impl;
        part srcp: src_p;
        part prodp: prod_p;
        part consp: cons_p;
        connection v1: PortConnection
            connect srcp.ext to consp.ext;
        connection v2: PortConnection
            connect prodp.lvl to consp.lvl;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate srcp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate prodp to proc;
        allocation b2: Deployment_Properties::Actual_Processor_Binding
            allocate consp to proc;

        language "GUMBO" /*{
            composition nominal {
                components
                    src  = srcp.src;
                    prod = prodp.prod;
                    cons = consp.cons;

                ports
                    p_lvl = prod.lvl;
                    c_env = cons.env;

                state
                    c_best = cons.best;

                schema {
                    src;
                    prod;
                    cons
                }

                property LevelLoop "prod's level is at least 1, everywhere" {
                    at START "after initialize":
                        p_lvl.v >= 1 [i32];
                    after src "src writes no level":
                        p_lvl.v >= 1 [i32];
                    after prod "prod's data invariant":
                        p_lvl.v >= 1 [i32];
                    after cons "cons writes no level":
                        p_lvl.v >= 1 [i32];
                    at END "the loop closes":
                        p_lvl.v >= 1 [i32];
                }

                property ConsBest "cons's state and its environment input are in range" {
                    after cons "cons's data invariants":
                        (c_best.v >= 1 [i32]) & (c_env.v <= 100 [i32]);
                }
            }
        }*/
    }
}
