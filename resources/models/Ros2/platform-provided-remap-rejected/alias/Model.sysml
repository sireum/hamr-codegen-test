//@ HAMR: --platform ros2

/*============================================================
    Platform-provided remap, rejected: alias

    two Native_Name ports on one native topic (spelled relative and absolute) remapped to two topics (V5).  Apart from that one violation the model is valid, so the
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
        in port a : DataPort {
            in :>> type : std_msgs::String;
            attribute :>> Native_Name = "chatter";
        }
        out port b : DataPort {
            out :>> type : std_msgs::String;
        }
    }
}

package Remap_alias {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def RemapSystem :> System {
        part proc : RemapProcess;
    }

    part def RemapProcess :> Process {
        part node : stock::stock_node {
            attribute :>> Ros_Namespace = "sim";
            port :>> a {
                attribute :>> Ros_Topic_Name = "/a";
            }
            port :>> b {
                attribute :>> Native_Name = "/sim/chatter";
                attribute :>> Ros_Topic_Name = "/b";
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
