//@ HAMR: --platform ros2

/*============================================================
    Platform-provided remap, rejected: legacy-alias

    a Native_Name port and a Ros_Topic_Name-only port on one native topic, bound to two topics (V5, legacy reading).  Apart from that one violation the model is valid, so the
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
        out port la : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "foo";
        }
        in port lb : DataPort {
            in :>> type : std_msgs::String;
            attribute :>> Ros_Topic_Name = "foo";
        }
    }
}

package Remap_legacy_alias {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def RemapSystem :> System {
        part proc : RemapProcess;
    }

    part def RemapProcess :> Process {
        part node : stock::stock_node {
            attribute :>> Ros_Namespace = "sim";
            port :>> la {
                attribute :>> Ros_Topic_Name = "/bar";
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
