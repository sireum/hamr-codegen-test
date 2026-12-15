//@ HAMR: --platform ros2

/*============================================================
    Hybrid Dispatch

    A Hybrid thread is dispatched by each arrival on an event or
    event-data port and also every Period (AS5506C 5.4.2 (42);
    doc/HybridDispatch-design.md).  ctrl has every kind of input, and
    its event-data input has two publishers, so the topic orientation
    matters: one subscription by default, one per publisher with
    inverted topics.  Sporadic and periodic nodes surround it, so the
    trees show that their code stays as it was.  pacer is Hybrid with
    only data inputs.
  ============================================================*/

package HybridDispatch {
    private import HAMR::*;
    private import AADL::*;

    part def HybridSystem :> System {
        part proc : HybridProcess;
    }

    part def HybridProcess :> Process {
        part left  : Operator;
        part right : Operator;
        part ctrl  : Controller;
        part pacer : Pacer;
        part sink  : Actuator;

        connection cPressL   : PortConnection connect left.press to ctrl.press;
        connection cPressR   : PortConnection connect right.press to ctrl.press;
        connection cStop     : PortConnection connect left.stop to ctrl.stop;
        connection cSpeed    : PortConnection connect right.speed to ctrl.speed;
        connection cSpeedP   : PortConnection connect right.speed to pacer.speed;
        connection cCommand  : PortConnection connect ctrl.command to sink.command;
    }

    part def Operator :> Thread {
        out port press : EventDataPort { out :>> type : Base_Types::Integer_32; }
        out port stop  : EventPort;
        out port speed : DataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 100 [ms];
    }

    part def Controller :> Thread {
        in port press    : EventDataPort { in :>> type : Base_Types::Integer_32; }
        in port stop     : EventPort;
        in port speed    : DataPort { in :>> type : Base_Types::Integer_32; }
        out port command : EventDataPort { out :>> type : Base_Types::Integer_32; }
        out port stopped : EventPort;

        attribute :>> Dispatch_Protocol = Hybrid;
        attribute :>> Period = 20 [ms];
    }

    part def Pacer :> Thread {
        in port speed : DataPort { in :>> type : Base_Types::Integer_32; }
        out port pace : DataPort { out :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Hybrid;
        attribute :>> Period = 50 [ms];
    }

    part def Actuator :> Thread {
        in port command : EventDataPort { in :>> type : Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
    }
}
