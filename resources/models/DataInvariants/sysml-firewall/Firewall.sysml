// Regression model for an enum-only data invariant (see DataInvariantTests; plan step 9 of
// hamr/codegen/doc/GumboVerusInvariants-design.md): firewall-simple's StructuredEthernetMessage_i
// (INSPECTA open-platform-models), whose invariant relates the frame protocol to the ARP type.
// In firewall-simple itself every port that carries the type is commented out, so codegen never
// touches it; here an event data port of a Rust producer and consumer carries it.

package Firewall {

    private import HAMR::*;

    enum def FrameProtocol {
        enum ARP;
        enum TCP;
    }

    enum def ARP_Type {
        enum REQUEST;
        enum REPLY;
        enum NA;
    }

    part def StructuredEthernetMessage :> Struct {
        attribute frameProtocol : FrameProtocol;
        attribute arpType : ARP_Type;
        part portIsWhitelisted: HAMR_Base_Types::Boolean;

        language "GUMBO" /*{
            invariants
                inv relateFrameProtocolToArpType:
                    (frameProtocol == Firewall::FrameProtocol.TCP & arpType == Firewall::ARP_Type.NA) |
                    (frameProtocol == Firewall::FrameProtocol.ARP &
                        (arpType == Firewall::ARP_Type.REQUEST | arpType == Firewall::ARP_Type.REPLY));
        }*/
    }

    part def Producer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port frames: EventDataPort { out :>> type : StructuredEthernetMessage; }
    }

    part def Consumer :> Thread {
        attribute :>> Period = 1000[ms];
        attribute :>> Dispatch_Protocol = Supported_Dispatch_Protocols::Periodic;
        attribute :>> Implementation_Language = Implementation_Languages::Rust;
        attribute :>> Compute_Execution_Time = 10[ms] .. 10[ms] as Compute_Execution_Time;
        attribute :>> Stack_Size = 1048576[byte] as Size;

        port frames: EventDataPort { in :>> type : StructuredEthernetMessage; }
    }

    part def Producer_p :> Process {
        port frames: EventDataPort { out :>> type : StructuredEthernetMessage; }
        part producer: Producer;
        connection c1: PortConnection connect producer.frames to frames;
        attribute :>> Domain = 2;
    }

    part def Consumer_p :> Process {
        port frames: EventDataPort { in :>> type : StructuredEthernetMessage; }
        part consumer: Consumer;
        connection c1: PortConnection connect frames to consumer.frames;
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

        connection c1: PortConnection connect producer.frames to consumer.frames;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate producer to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate consumer to proc;
    }
}
