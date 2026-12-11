//@ HAMR: --platform ros2

/*============================================================
    Platform-Provided Field Rejected

    A generated record type with a field of a platform-provided type
    (std_msgs::Header).  Codegen emits no .msg for a platform-provided
    type and does not descend into one, so a generated message cannot
    reference it yet; generation must be refused with an error
    (RosUtil.getTouchedTypes).  This used to crash with "Infeasible"
    while ordering the generated types, before the error was shown.
  ============================================================*/

package std_msgs {
    private import HAMR::*;

    // std_msgs/msg/Header, opaque
    part def Header :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}

package PlatformProvidedFieldRejected {
    private import HAMR::*;
    private import AADL::*;

    part def StatusSystem :> System {
        part proc : StatusProcess;
    }

    part def StatusProcess :> Process {
        part source : Source;
        part sink   : Sink;

        connection cStatus : PortConnection connect source.status to sink.status;
    }

    part def Status :> Data {
        part header : std_msgs::Header;
        part ok     : Base_Types::Boolean;
    }

    part def Source :> Thread {
        out port status : DataPort { out :>> type : Status; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def Sink :> Thread {
        in port status : DataPort { in :>> type : Status; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }
}
