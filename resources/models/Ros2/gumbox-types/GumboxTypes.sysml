//@ HAMR: --platform ros2

/*============================================================
    GUMBOX Types

    The type model of milestone 3 of doc/CppPythonTestingAndMonitoring-design.md
    (C++ unit testing): the values the generated property tests must
    carry between ROS 2 messages, the C GUMBOX containers and the
    generators.

    - every fixed numeric width, a Boolean and an enum (Widths);
    - a record with an invariant and a fixed array of it (Sample_i,
      Samples);
    - a record used only by a state variable, which holds the array,
      a Character and a String (History);
    - Character and String ports;
    - a thread with no GUMBO of its own, whose only contract is the
      invariant of its port type (InvariantOnly);
    - a platform-provided type with mirror fields (turtlesim::Pose,
      Turtlesim.sysml) read by a contract (MirrorReader).
  ============================================================*/

package GumboxTypes {
    private import HAMR::*;

    enum def Mode { Idle; Run; Stop; }

    // every fixed width (the unbounded Integer and Float are outside the C GUMBOX profile)
    part def Widths :> Struct {
        part i8  : HAMR_Base_Types::Integer_8;
        part i16 : HAMR_Base_Types::Integer_16;
        part i32 : HAMR_Base_Types::Integer_32;
        part i64 : HAMR_Base_Types::Integer_64;
        part u8  : HAMR_Base_Types::Unsigned_8;
        part u16 : HAMR_Base_Types::Unsigned_16;
        part u32 : HAMR_Base_Types::Unsigned_32;
        part u64 : HAMR_Base_Types::Unsigned_64;
        part f32 : HAMR_Base_Types::Float_32;
        part f64 : HAMR_Base_Types::Float_64;
        part b   : HAMR_Base_Types::Boolean;
        attribute mode : Mode;
    }

    part def Sample_i :> Struct {
        part id    : HAMR_Base_Types::Unsigned_16;
        part level : HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv levelRange "the level stays within one thousand of zero":
                    (-1000 [i32] <= level) & (level <= 1000 [i32]);
        }*/
    }

    part def Samples :> Array {
        part :>> Base_Type : Sample_i;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // used only by the state variable consumer.history: no port carries it
    part def History :> Struct {
        part last     : Samples;
        part count    : HAMR_Base_Types::Unsigned_32;
        part lastChar : HAMR_Base_Types::Character;
        part lastText : HAMR_Base_Types::String;
    }

    part def TypesSystem :> System {
        part proc : TypesProcess;
    }

    part def TypesProcess :> Process {
        part producer      : Producer;
        part consumer      : Consumer;
        part invariantOnly : InvariantOnly;
        part mirrorReader  : MirrorReader;

        connection cWidths  : PortConnection connect producer.widths to consumer.widths;
        connection cSamples : PortConnection connect producer.samples to consumer.samples;
        connection cText    : PortConnection connect producer.text to consumer.text;
        connection cCh      : PortConnection connect producer.ch to consumer.ch;
        connection cTick    : PortConnection connect producer.tick to consumer.tick;
        connection cOne     : PortConnection connect producer.one to invariantOnly.one;
        connection cPose    : PortConnection connect producer.pose to mirrorReader.pose;
    }

    part def Producer :> Thread {
        out port widths  : DataPort { out :>> type : Widths; }
        out port samples : EventDataPort { out :>> type : Samples; }
        out port text    : EventDataPort { out :>> type : HAMR_Base_Types::String; }
        out port ch      : EventDataPort { out :>> type : HAMR_Base_Types::Character; }
        out port tick    : EventPort;
        out port one     : DataPort { out :>> type : Sample_i; }
        out port pose    : EventDataPort { out :>> type : turtlesim::Pose; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            integration
                guarantee smallU8 "the producer's u8 stays at or below 200":
                    widths.u8 <= 200 [u8];

            initialize
                guarantee idle "the producer starts Idle":
                    widths.mode == Mode.Idle;
        }*/
    }

    part def Consumer :> Thread {
        in port widths  : DataPort { in :>> type : Widths; }
        in port samples : EventDataPort { in :>> type : Samples; }
        in port text    : EventDataPort { in :>> type : HAMR_Base_Types::String; }
        in port ch      : EventDataPort { in :>> type : HAMR_Base_Types::Character; }
        in port tick    : EventPort;
        out port echo   : EventDataPort { out :>> type : Widths; }
        out port seenOut : DataPort { out :>> type : HAMR_Base_Types::Unsigned_32; }

        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            state
                history : History;
                seen    : HAMR_Base_Types::Unsigned_32;

            integration
                assume smallU8In "the consumer's u8 stays at or below 200":
                    widths.u8 <= 200 [u8];

            initialize
                modifies history, seen;

                guarantee noneSeen "nothing has been seen":
                    (seen == 0 [u32]) & (history.count == 0 [u32]);

                guarantee publishesSeen "the seen count is published":
                    seenOut == seen;

            compute
                modifies history, seen;

                assume roomToCount "the count can still grow":
                    seen < 1000000 [u32];

                guarantee publishesSeen "the seen count is published":
                    seenOut == seen;

                handle samples:
                    modifies history, seen;

                    guarantee keepsSamples "the samples are kept":
                        history.last == samples;

                    guarantee counts "each samples event is counted":
                        (seen == In(seen) + 1 [u32]) & (history.count == seen);

                    guarantee noEcho "samples are not echoed":
                        NoSend(echo);

                handle ch:
                    guarantee keepsChar "the character is kept":
                        history.lastChar == ch;

                    guarantee sameSeen "the count does not change":
                        seen == In(seen);

                handle text:
                    guarantee keepsText "the text is kept":
                        history.lastText == text;

                    guarantee sameSeen "the count does not change":
                        seen == In(seen);

                handle tick:
                    guarantee echoes "a tick echoes the widths":
                        MustSend(echo, widths);

                    guarantee sameSeen "the count does not change":
                        seen == In(seen);
        }*/
    }

    // no GUMBO subclause: the only contract is Sample_i's invariant
    part def InvariantOnly :> Thread {
        in port one    : DataPort { in :>> type : Sample_i; }
        out port level : DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
    }

    part def MirrorReader :> Thread {
        in port pose : EventDataPort { in :>> type : turtlesim::Pose; }

        attribute :>> Dispatch_Protocol = Sporadic;
        attribute :>> Period = 1000 [ms];

        language "GUMBO" /*{
            state
                lastX : HAMR_Base_Types::Float_32;

            initialize
                modifies lastX;

                guarantee origin "the reader starts at the origin":
                    lastX == 0.0 [f32];

            compute
                modifies lastX;

                handle pose:
                    guarantee keepsX "the mirror field x is kept":
                        lastX == pose.x;
        }*/
    }
}
