//@ HAMR: --platform ros2

/*============================================================
    Platform-provided remap, rejected: all

    Every violation of the isolated models at once; each must be reported in the one run.  Apart from that one violation the model is valid, so the
    violation alone must stop generation (RosUtil.validatePortNativeNames).
  ============================================================*/

package std_msgs {
    private import HAMR::*;

    // std_msgs/msg/String, opaque
    part def String :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}

package rcl_interfaces {
    private import HAMR::*;

    // rcl_interfaces/msg/Log, opaque
    part def Log :> Data {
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
        out port rosout : EventDataPort {
            out :>> type : rcl_interfaces::Log;
            attribute :>> Native_Name = "rosout";
        }
        out port lex : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "turtle1//pose";
        }
        out port priv : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "~/pose";
        }
        out port res : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "__node";
        }
        out port len : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        }
        out port tgt : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "pose";
        }
        in port a : DataPort {
            in :>> type : std_msgs::String;
            attribute :>> Native_Name = "chatter";
        }
        out port b : DataPort {
            out :>> type : std_msgs::String;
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

package Remap_all {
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
            port :>> a {
                attribute :>> Ros_Topic_Name = "/a";
            }
            port :>> b {
                attribute :>> Native_Name = "/sim/chatter";
                attribute :>> Ros_Topic_Name = "/b";
            }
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
        out port out2 : DataPort {
            out :>> type : std_msgs::String;
            attribute :>> Native_Name = "out2";
        }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
    }
}
