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

        part x                : Base_Types::Float_32;
        part y                : Base_Types::Float_32;
        part theta            : Base_Types::Float_32;
        part linear_velocity  : Base_Types::Float_32;
        part angular_velocity : Base_Types::Float_32;
    }
}
