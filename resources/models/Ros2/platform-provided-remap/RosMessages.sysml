/*============================================================
    Platform-provided ROS 2 message types used by the
    platform-provided-remap test model.  Opaque declarations: enough
    for wiring, no fields.
  ============================================================*/

package geometry_msgs {
    private import HAMR::*;

    // geometry_msgs/msg/Twist
    part def Twist :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}

package std_msgs {
    private import HAMR::*;

    // std_msgs/msg/Empty
    part def Empty :> Data {
        attribute :>> Type_Provenance = Provenances::Platform_Provided;
    }
}
