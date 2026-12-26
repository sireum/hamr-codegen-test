//@ HAMR: --platform ros2

/*============================================================
    GUMBOX C Untranslated

    A contract the C GUMBOX cannot translate (generated with a String
    capacity of 8 bytes, Receiver's literal needs more) must not stop the
    ROS 2 generation: Receiver gets no C GUMBOX and no property test, with
    warnings; Sender keeps its own (milestone 3 of
    doc/CppPythonTestingAndMonitoring-design.md).
  ============================================================*/

package UntranslatedContract {
    private import HAMR::*;

    part def UntranslatedSystem :> System {
        part proc : UntranslatedProcess;
    }

    part def UntranslatedProcess :> Process {
        part sender   : Sender;
        part receiver : Receiver;

        connection cText  : PortConnection connect sender.text to receiver.text;
        connection cLevel : PortConnection connect sender.level to receiver.level;
    }

    part def Sender :> Thread {
        out port text  : EventDataPort { out :>> type : HAMR_Base_Types::String; }
        out port level : DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            integration
                guarantee nonNegative "the level is not negative":
                    level >= 0 [i32];
        }*/
    }

    part def Receiver :> Thread {
        in port text  : EventDataPort { in :>> type : HAMR_Base_Types::String; }
        in port level : DataPort { in :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            compute
                handle text:
                    guarantee notTheLongOne "the text is not the long literal":
                        text != "a literal longer than eight bytes";
        }*/
    }
}
