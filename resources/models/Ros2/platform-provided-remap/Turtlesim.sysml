/*============================================================
    The turtlesim ROS package: its message types, and the stock node
    declared as a PLATFORM-PROVIDED COMPONENT whose ports state their
    NATIVE topic names (HAMR::Native_Name).

    Native_Name on a port of a platform-provided component is the name
    the stock executable itself gives the topic.  It is a fact about
    the executable, so it stays here at the definition.  Where a
    deployment wants the topic elsewhere, the usage site refines the
    port with Ros_Topic_Name, and codegen emits a topic-only launch
    remap from the native name to it (see PlatformProvidedRemap.sysml).
  ============================================================*/

package turtlesim {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    // turtlesim/msg/Pose, opaque
    part def Pose :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }

    // turtlesim/msg/Color, opaque
    part def Color :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }

    part def turtlesim_node :> Thread {
        attribute :>> Component_Provenance = Provenances::Platform_Provided;

        // for the reader and for scheduling analysis only; no code is
        // generated for a platform-provided component
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 16 [ms];

        in port cmdVel : DataPort {
            in :>> type : geometry_msgs::Twist;
            attribute :>> Native_Name = "turtle1/cmd_vel";
        }

        out port pose : DataPort {
            out :>> type : Pose;
            attribute :>> Native_Name = "turtle1/pose";
        }

        // TEST FIXTURE: a subscription on the executable's own pose topic,
        // so the node both publishes and subscribes on one native topic.
        // Its native name is given at the usage site, spelled differently
        // from pose's; the two ports must share one remap rule.
        in port poseEcho : DataPort {
            in :>> type : Pose;
        }

        out port colorSensor : DataPort {
            out :>> type : Color;
            attribute :>> Native_Name = "turtle1/color_sensor";
        }

        // TEST FIXTURE, not a real turtlesim topic: turtlesim has a
        // SERVICE named "clear" and no topic of that name.  The remap
        // of this port must move no service (the rules are topic-only).
        out port clearTopic : EventDataPort {
            out :>> type : std_msgs::Empty;
            attribute :>> Native_Name = "clear";
        }
    }
}
