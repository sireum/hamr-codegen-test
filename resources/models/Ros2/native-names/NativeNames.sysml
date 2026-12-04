//@ HAMR: --platform ros2

/*============================================================
    Native Names

    Three message types named Pose, for doc/Ros2PythonNodes-design.md,
    milestone 4: turtlesim/Pose and geometry_msgs/Pose, both
    platform-provided (RosMessages.sysml), and NativeNames::Pose,
    which codegen generates into the interfaces package.  C++ tells
    them apart by namespace; Python imports each under its own name.
    One node publishes all three, another receives them, so a running
    graph shows each topic carrying its own type.
  ============================================================*/

package NativeNames {
    private import HAMR::*;
    private import AADL::*;

    part def Pose :> Data {
        part heading : Base_Types::Float_32;
    }

    part def NamesSystem :> System {
        part proc : NamesProcess;
    }

    part def NamesProcess :> Process {
        part producer : Producer;
        part consumer : Consumer;

        connection cTurtle   : PortConnection connect producer.turtlePose to consumer.turtlePose;
        connection cGeometry : PortConnection connect producer.geometryPose to consumer.geometryPose;
        connection cOwn      : PortConnection connect producer.ownPose to consumer.ownPose;
    }

    part def Producer :> Thread {
        out port turtlePose   : EventDataPort { out :>> type : turtlesim::Pose; }
        out port geometryPose : EventDataPort { out :>> type : geometry_msgs::Pose; }
        out port ownPose      : EventDataPort { out :>> type : Pose; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def Consumer :> Thread {
        in port turtlePose   : EventDataPort { in :>> type : turtlesim::Pose; }
        in port geometryPose : EventDataPort { in :>> type : geometry_msgs::Pose; }
        in port ownPose      : EventDataPort { in :>> type : Pose; }

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
