/*============================================================
    Platform-provided message types that share a name.

    turtlesim/msg/Pose and geometry_msgs/msg/Pose are different
    messages with the same name, and the model below generates a
    third Pose of its own.  Structural convention (see
    doc/ros/PlatformProvidedTypes-design.md): SysML package name =
    ROS package name, part def name = message name.

    turtlesim::Pose is declared with mirror fields; geometry_msgs::Pose
    is opaque (no fields), the minimum declaration.
  ============================================================*/

package turtlesim {
    private import HAMR::*;

    // turtlesim/msg/Pose
    part def Pose :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;

        part x                : HAMR_Base_Types::Float_32;
        part y                : HAMR_Base_Types::Float_32;
        part theta            : HAMR_Base_Types::Float_32;
        part linear_velocity  : HAMR_Base_Types::Float_32;
        part angular_velocity : HAMR_Base_Types::Float_32;
    }
}

package geometry_msgs {
    private import HAMR::*;

    // geometry_msgs/msg/Pose
    //   native: Point position ; Quaternion orientation
    part def Pose :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}
