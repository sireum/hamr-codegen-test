//@ HAMR: --platform ros2

/*============================================================
    Queue Size Rejected

    A periodic thread whose event-data input declares Queue_Size 2.
    The ROS 2 backend realizes only depth-one queues, on rclcpp, rclpy
    and micro-ROS nodes alike, so generation must be refused rather
    than produce a port that silently drops what the model says it
    buffers (RosLinter.checkQueueSize; doc/Ros2PythonNodes-design.md,
    milestone 3).
  ============================================================*/

package QueueSizeRejected {
    private import HAMR::*;
    private import AADL::*;

    part def QueueSystem :> System {
        part proc : QueueProcess;
    }

    part def QueueProcess :> Process {
        part source : Source;
        part sink   : Sink;

        connection cReading : PortConnection connect source.reading to sink.reading;
    }

    part def Source :> Thread {
        out port reading : EventDataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def Sink :> Thread {
        in port reading : EventDataPort { in :>> type : Base_Types::Integer_32; attribute :>> Queue_Size = 2; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 500 [ms];
    }
}
