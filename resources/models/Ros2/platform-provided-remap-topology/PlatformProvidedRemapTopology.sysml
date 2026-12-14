//@ HAMR: --platform ros2

/*============================================================
    Platform-Provided Remap: topology

    Remap rules for a stock node in the graph shapes that
    platform-provided-remap does not cover.  Generated and compared
    only; it is not launched (it has two turtlesims).

      proc.turtle (namespace sim)
        pose         native turtle1/pose -> "pose" (/sim/pose): one rule,
                     and the topic FANS OUT to an rclcpp node (pilot) and
                     a micro-ROS node (mon), both bound to /sim/pose
        colorSensor  native turtle1/color_sensor, Ros_Topic_Name
                     /sim/turtle1/color_sensor: the same topic, so NO rule
        cmdVel       Native_Name only: no rule; pilot binds to
                     /sim/turtle1/cmd_vel

      remote.proc.turtle2 (namespace remote), in a NESTED SYSTEM
        cmdVel       native turtle1/cmd_vel -> /remote_cmd_vel: its rule
                     appears in the nested system's own launch file

    The test also runs with --invert-topic-binding: explicit names
    govern both ends of an edge, so every binding must be the same.
  ============================================================*/

package PlatformProvidedRemapTopology {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    part def TopologySystem :> System {
        part proc   : TopologyProcess;
        part remote : RemoteSystem;
    }

    part def TopologyProcess :> Process {
        part turtle : turtlesim::turtlesim_node {
            attribute :>> Ros_Namespace = "sim";

            port :>> pose {
                attribute :>> Ros_Topic_Name = "pose";
            }

            port :>> colorSensor {
                attribute :>> Ros_Topic_Name = "/sim/turtle1/color_sensor";
            }
        }

        part pilot : Pilot {
            attribute :>> Ros_Namespace = "rover";
        }

        part mon : Monitor {
            attribute :>> Ros_Namespace = "rover";
        }

        connection cPosePilot : PortConnection connect turtle.pose        to pilot.pose;
        connection cPoseMon   : PortConnection connect turtle.pose        to mon.pose;
        connection cColor     : PortConnection connect turtle.colorSensor to pilot.color;
        connection cVel       : PortConnection connect pilot.cmdVel       to turtle.cmdVel;
    }

    part def RemoteSystem :> System {
        part proc : RemoteProcess;
    }

    part def RemoteProcess :> Process {
        part turtle2 : turtlesim::turtlesim_node {
            attribute :>> Ros_Namespace = "remote";

            port :>> cmdVel {
                attribute :>> Ros_Topic_Name = "/remote_cmd_vel";
            }
        }
    }

    part def Pilot :> Thread {
        out port cmdVel : DataPort { out :>> type : geometry_msgs::Twist; }
        in  port pose   : DataPort { in  :>> type : turtlesim::Pose; }
        in  port color  : DataPort { in  :>> type : turtlesim::Color; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
        attribute :>> Ros_Node_Kind = ros2;
    }

    part def Monitor :> Thread {
        in port pose : DataPort { in :>> type : turtlesim::Pose; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
        attribute :>> Ros_Node_Kind = microRos;
    }
}
