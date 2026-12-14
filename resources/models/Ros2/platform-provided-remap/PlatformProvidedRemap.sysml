//@ HAMR: --platform ros2

/*============================================================
    Platform-Provided Remap

    A stock turtlesim whose topics are moved at launch, the way
    Dataspeed's launch file moves dbw_node's can_tx/can_rx.  The
    turtle's port definitions state the executable's own topic names
    (Native_Name, Turtlesim.sysml); the usage site below says where
    this deployment puts them (Ros_Topic_Name).  Where the two resolve
    to different topics under the turtle's namespace, codegen emits a
    topic-only remap rule on the turtle's launch entry.

      port         native (resolved)          graph                remap
      cmdVel       /sim/turtle1/cmd_vel       /rover/cmd_vel       yes, absolute target
      pose         /sim/turtle1/pose          /sim/pose            yes, relative target
      poseEcho     /sim/turtle1/pose          /sim/pose            no: same native topic as pose
                   (spelled absolute)                              (an in port), so it shares
                                                                   pose's rule
      colorSensor  /sim/turtle1/color_sensor  (same)               no: Native_Name only
      clearTopic   /sim/clear                 /elsewhere/clear     yes; turtlesim's clear SERVICE
                                                                   must not move
  ============================================================*/

package PlatformProvidedRemap {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def RemapSystem :> System {
        part proc : RemapProcess;
    }

    part def RemapProcess :> Process {
        part turtle : turtlesim::turtlesim_node {
            attribute :>> Ros_Namespace = "sim";

            port :>> cmdVel {
                attribute :>> Ros_Topic_Name = "/rover/cmd_vel";
            }

            port :>> pose {
                attribute :>> Ros_Topic_Name = "pose";
            }

            port :>> poseEcho {
                attribute :>> Native_Name = "/sim/turtle1/pose";
                attribute :>> Ros_Topic_Name = "/sim/pose";
            }

            port :>> clearTopic {
                attribute :>> Ros_Topic_Name = "/elsewhere/clear";
            }
        }

        part pilot : Pilot {
            attribute :>> Ros_Namespace = "rover";
        }

        connection cVel   : PortConnection connect pilot.cmdVel     to turtle.cmdVel;
        connection cPose  : PortConnection connect turtle.pose        to pilot.pose;
        connection cColor : PortConnection connect turtle.colorSensor to pilot.color;
    }

    part def Pilot :> Thread {
        out port cmdVel : DataPort { out :>> type : geometry_msgs::Twist; }
        in  port pose   : DataPort { in  :>> type : turtlesim::Pose; }
        in  port color  : DataPort { in  :>> type : turtlesim::Color; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
    }
}
