//@ HAMR: --platform ros2

/*============================================================
    Platform-provided remap, rejected: target

    a valid Native_Name remapped to an invalid Ros_Topic_Name (V4, target side).  Apart from that one violation the model is valid, so the
    violation alone must stop generation (RosUtil.validatePortNativeNames).
  ============================================================*/

package std_msgs {
    private import HAMR::*;

    // std_msgs/msg/String, opaque
    part def String :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}

package stock {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def stock_node :> Thread {
        attribute :>> Component_Provenance = Provenances::Platform_Provided;
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];

        out port out1 : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "out1";
        }
        out port tgt : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "pose";
        }
    }
}

package Remap_target {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def RemapSystem :> System {
        part proc : RemapProcess;
    }

    part def RemapProcess :> Process {
        part node : stock::stock_node {
            attribute :>> Ros_Namespace = "sim";
            port :>> tgt {
                attribute :>> Ros_Topic_Name = "/x//y";
            }
        }

        part gen : Gen;

        connection c : PortConnection connect node.out1 to gen.in1;
    }

    part def Gen :> Thread {
        in port in1 : DataPort {
            in :>> type : std_msgs::String;
        }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
    }
}
