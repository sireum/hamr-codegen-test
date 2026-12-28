// Regression model for the data-invariant predicates (see DataInvariantTests): names that the
// generator used to get wrong (Codex's review of plan step 1).
//  - Item's invariant names an enum of package Shared, which also holds a GUMBO library: the
//    enum path `Shared::Kind::Good` is not a library call.
//  - Parent's invariant reads its child's field `size`: a field, not a collection's size.

package Shared {

    private import HAMR::*;

    enum def Kind {
        enum Good;
        enum Bad;
    }

    part def Item :> Struct {
        attribute kind : Kind;
        part count: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv IsGood:
                    kind == Shared::Kind.Good;
        }*/
    }

    part def Child :> Struct {
        part size: HAMR_Base_Types::Integer_32;
    }

    part def Parent :> Struct {
        part child: Child;

        language "GUMBO" /*{
            invariants
                inv ChildSize:
                    child.size >= 0 [i32];
        }*/
    }

    language "GUMBO" /*{
        library

        functions
            def isPositive(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                x > 0 [i32];
    }*/

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port thing: DataPort { out :>> type : Item; }
        port parent: DataPort { out :>> type : Parent; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port thing: DataPort { in :>> type : Item; }
        port parent: DataPort { in :>> type : Parent; }
    }

    part def Producer_p :> Process {
        port thing: DataPort { out :>> type : Item; }
        port parent: DataPort { out :>> type : Parent; }
        part producer: Producer;
        connection c1: PortConnection connect producer.thing to thing;
        connection c2: PortConnection connect producer.parent to parent;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port thing: DataPort { in :>> type : Item; }
        port parent: DataPort { in :>> type : Parent; }
        part consumer: Consumer;
        connection c1: PortConnection connect thing to consumer.thing;
        connection c2: PortConnection connect parent to consumer.parent;
        attribute :>> Domain = 3;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part producer: Producer_p;
        part consumer: Consumer_p;

        connection c1: PortConnection connect producer.thing to consumer.thing;
        connection c2: PortConnection connect producer.parent to consumer.parent;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
