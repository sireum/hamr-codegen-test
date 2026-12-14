/*============================================================
    The turtlesim ROS package for the platform-provided-remap-topology
    test model: its message types, and the stock node with its ports'
    NATIVE topic names (HAMR::Native_Name).  Pose is mirrored so a
    micro-ROS node can size it.
  ============================================================*/

package turtlesim {
    private import HAMR_AADL_Preview::*;
    private import HAMR::*;

    // turtlesim/msg/Pose
    part def Pose :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;

        part x                : Base_Types::Float_32;
        part y                : Base_Types::Float_32;
        part theta            : Base_Types::Float_32;
        part linear_velocity  : Base_Types::Float_32;
        part angular_velocity : Base_Types::Float_32;
    }

    // turtlesim/msg/Color, opaque
    part def Color :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }

    part def turtlesim_node :> Thread {
        attribute :>> Component_Provenance = Provenances::Platform_Provided;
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

        out port colorSensor : DataPort {
            out :>> type : Color;
            attribute :>> Native_Name = "turtle1/color_sensor";
        }
    }
}
