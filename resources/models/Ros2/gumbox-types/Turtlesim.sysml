/*============================================================
    A platform-provided message type with mirror fields
    (doc/ros/PlatformProvidedTypes-design.md): SysML package name =
    ROS package name, part def name = message name.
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
