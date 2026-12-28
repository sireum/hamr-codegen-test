// Regression model for the GUMBOX `<contract>_failing` companions, which name the false parts of a
// contract for the runtime observers' and the unit-test harness's messages (2026-12-26;
// hamr/codegen/doc/GumboVerusInvariants-design.md, section 4.4, "Messages that say what failed"):
// - Sender: initialize guarantees where an earlier one guards a later division (the companion must
//   stop where IEP-Post's `&&` chain stops), an integration guarantee on an out event data port
//   (vacuous when nothing is sent), a compute guarantee that reads the out event's value (false
//   when nothing is sent), a guarantee relating pre- and post-state, an assume, and two cases (one
//   whose assumption is false, one whose assumption holds);
// - Receiver: an integration assume on an in event data port of a type with a data invariant, an
//   assume on an in data port, and a state variable of that type (a broken state is reported
//   apart from a broken input);
// - Plain: no GUMBO subclause, an in data port of a type with a data invariant (a CEP-Pre with
//   no named parts);
// - Many: ten compute guarantees, at most one of which holds (more false parts than an
//   explanation lists);
// - Warm: only an integration guarantee (a contract whose parts are all integration constraints);
// - Odd: state variables named like the companions' locals and the harness's message helper;
// - Shadow: a Boolean state variable named like the contracts' own locals (`r0`), read by a
//   guarantee and a case after the first (which binds `r0`);
// - Getter: a state variable named like the harness's getter of its out port (`get_o`, port `o`);
// - Paired: an in port of Pairs, whose invariant calls a library function (FailLib) inside a
//   quantifier nested in one over `arg__0`, the name of the checker's first argument local.
// See DataInvariantTests.

package Failing {

    private import HAMR::*;

    part def Temp :> Struct {
        part degrees: HAMR_Base_Types::Integer_32;

        language "GUMBO" /*{
            invariants
                inv Bounds "within the temperatures recorded on Earth":
                    (degrees >= -128 [i32]) & (degrees <= 134 [i32]);
        }*/
    }

    part def Pair :> Array {
        part :>> Base_Type : HAMR_Base_Types::Integer_32;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
        attribute :>> Data_Size = 8[byte];
    }

    part def Pairs :> Struct {
        part xs: Pair;

        language "GUMBO" /*{
            invariants
                // the inner quantifier's helper takes arg__0 as a parameter, and the library call's
                // first argument goes into a local: one named arg__0 would make the second argument
                // index xs with the first's value (out of bounds for [5, 6])
                inv Apart:
                    (0 .. 1) -> forAll {in arg__0; xs#(arg__0) >= 0 [i32] &
                        ((0 .. 1) -> forAll {in j; FailLib::GUMBO__Library::okPair(xs#(j) + 0 [i32], xs#(arg__0))})};
        }*/
    }

    part def Periodic_Rust_Thread :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1000 [ms];
        attribute :>> Compute_Execution_Time = 10 [ms] .. 10 [ms];
        attribute :>> Implementation_Language = Rust;
        attribute :>> Stack_Size = 1048576[byte] as Size;
    }

    part def Sender :> Periodic_Rust_Thread {
        port cmd: EventDataPort { out :>> type : Temp; }
        port level: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port t: DataPort { out :>> type : Temp; }

        language "GUMBO" /*{
            state
                x: HAMR_Base_Types::Integer_32;
                count: HAMR_Base_Types::Integer_32;

            integration
                guarantee CmdWarm:
                    cmd.degrees >= 0 [i32];

            initialize
                modifies x, count;

                guarantee nonZero:
                    x != 0 [i32];
                guarantee divides "guarded by nonZero":
                    100 [i32] / x > 0 [i32];
                guarantee countZero:
                    count == 0 [i32];

            compute
                modifies x, count;

                assume xPositive:
                    x > 0 [i32];

                guarantee cmdSent "reads the value sent on cmd":
                    cmd.degrees == 20 [i32];
                guarantee keepsX:
                    x == In(x);

                compute_cases
                    case Up "counts up while x is positive":
                        assume x > 0 [i32];
                        guarantee count == In(count) + 1 [i32];

                    case Down "counts down while x is negative":
                        assume x < 0 [i32];
                        guarantee count == In(count) - 1 [i32];
        }*/
    }

    part def Receiver :> Periodic_Rust_Thread {
        port cmd: EventDataPort { in :>> type : Temp; }
        port level: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }

        language "GUMBO" /*{
            state
                last: Temp;

            integration
                assume CmdCold:
                    cmd.degrees <= 50 [i32];

            initialize
                modifies last;

                guarantee lastInit:
                    last.degrees == 0 [i32];

            compute
                modifies last;

                assume levelPositive:
                    level > 0 [i32];
        }*/
    }

    part def Plain :> Periodic_Rust_Thread {
        port t: DataPort { in :>> type : Temp; }
    }

    part def Many :> Periodic_Rust_Thread {
        language "GUMBO" /*{
            state
                n: HAMR_Base_Types::Integer_32;

            initialize
                modifies n;

                guarantee nInit:
                    n == 0 [i32];

            compute
                modifies n;

                guarantee n1: n == 1 [i32];
                guarantee n2: n == 2 [i32];
                guarantee n3: n == 3 [i32];
                guarantee n4: n == 4 [i32];
                guarantee n5: n == 5 [i32];
                guarantee n6: n == 6 [i32];
                guarantee n7: n == 7 [i32];
                guarantee n8: n == 8 [i32];
                guarantee n9: n == 9 [i32];
                guarantee n10: n == 10 [i32];
        }*/
    }

    part def Warm :> Periodic_Rust_Thread {
        port w: EventDataPort { out :>> type : Temp; }

        language "GUMBO" /*{
            integration
                guarantee WarmOut:
                    w.degrees >= 0 [i32];
        }*/
    }

    part def Odd :> Periodic_Rust_Thread {
        language "GUMBO" /*{
            state
                failing_names: HAMR_Base_Types::Integer_32;
                failing_n: HAMR_Base_Types::Integer_32;
                failing_message: HAMR_Base_Types::Integer_32;

            initialize
                modifies failing_names, failing_n, failing_message;

                guarantee namesZero:
                    failing_names == 0 [i32];
                guarantee nZero:
                    failing_n == 0 [i32];
                guarantee messageZero:
                    failing_message == 0 [i32];

            compute
                modifies failing_names, failing_n, failing_message;

                guarantee keepsNames:
                    failing_names == In(failing_names);
                guarantee keepsN:
                    failing_n == In(failing_n);
                guarantee keepsMessage:
                    failing_message == In(failing_message);
        }*/
    }

    part def Shadow :> Periodic_Rust_Thread {
        language "GUMBO" /*{
            state
                r0: HAMR_Base_Types::Boolean;

            initialize
                modifies r0;

                guarantee r0Init:
                    not r0;

            compute
                modifies r0;

                guarantee keeps:
                    r0 == In(r0);
                guarantee set "reads the state variable r0 after keeps":
                    r0;

                compute_cases
                    case Was "when r0 was false":
                        assume not r0;
                        guarantee not r0;

                    case Now "reads the state variable r0 after Was":
                        assume r0;
                        guarantee r0;
        }*/
    }

    part def Getter :> Periodic_Rust_Thread {
        port o: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }

        language "GUMBO" /*{
            state
                get_o: HAMR_Base_Types::Integer_32;

            initialize
                modifies get_o;

                guarantee oInit:
                    get_o == 0 [i32];
        }*/
    }

    part def Paired :> Periodic_Rust_Thread {
        port ps: DataPort { in :>> type : Pairs; }
    }

    part def Sender_p :> Process {
        port cmd: EventDataPort { out :>> type : Temp; }
        port level: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        port t: DataPort { out :>> type : Temp; }
        part sender: Sender;
        connection c1: PortConnection connect sender.cmd to cmd;
        connection c2: PortConnection connect sender.level to level;
        connection c3: PortConnection connect sender.t to t;
        attribute :>> Domain = 2;
    }

    part def Receiver_p :> Process {
        port cmd: EventDataPort { in :>> type : Temp; }
        port level: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        part receiver: Receiver;
        connection c1: PortConnection connect cmd to receiver.cmd;
        connection c2: PortConnection connect level to receiver.level;
        attribute :>> Domain = 3;
    }

    part def Plain_p :> Process {
        port t: DataPort { in :>> type : Temp; }
        part plain: Plain;
        connection c1: PortConnection connect t to plain.t;
        attribute :>> Domain = 4;
    }

    part def Many_p :> Process {
        part many: Many;
        attribute :>> Domain = 5;
    }

    part def Warm_p :> Process {
        port w: EventDataPort { out :>> type : Temp; }
        part warm: Warm;
        connection c1: PortConnection connect warm.w to w;
        attribute :>> Domain = 6;
    }

    part def Odd_p :> Process {
        part odd: Odd;
        attribute :>> Domain = 7;
    }

    part def Shadow_p :> Process {
        part shadow: Shadow;
        attribute :>> Domain = 8;
    }

    part def Getter_p :> Process {
        port o: DataPort { out :>> type : HAMR_Base_Types::Integer_32; }
        part getter: Getter;
        connection c1: PortConnection connect getter.o to o;
        attribute :>> Domain = 9;
    }

    part def Paired_p :> Process {
        port ps: DataPort { in :>> type : Pairs; }
        part paired: Paired;
        connection c1: PortConnection connect ps to paired.ps;
        attribute :>> Domain = 10;
    }

    part def Proc :> Processor {
        attribute :>> Frame_Period = 1000 [ms];
        attribute :>> Clock_Period = 1 [ms];
    }

    part def Top_impl :> System {
        part proc: Proc;
        part sender: Sender_p;
        part receiver: Receiver_p;
        part plain: Plain_p;
        part many: Many_p;
        part warm: Warm_p;
        part odd: Odd_p;
        part shadow: Shadow_p;
        part getter: Getter_p;
        part paired: Paired_p;

        connection c1: PortConnection connect sender.cmd to receiver.cmd;
        connection c2: PortConnection connect sender.level to receiver.level;
        connection c3: PortConnection connect sender.t to plain.t;

        allocation pb0: Deployment_Properties::Actual_Processor_Binding allocate sender to proc;
        allocation pb1: Deployment_Properties::Actual_Processor_Binding allocate receiver to proc;
        allocation pb2: Deployment_Properties::Actual_Processor_Binding allocate plain to proc;
        allocation pb3: Deployment_Properties::Actual_Processor_Binding allocate many to proc;
        allocation pb4: Deployment_Properties::Actual_Processor_Binding allocate warm to proc;
        allocation pb5: Deployment_Properties::Actual_Processor_Binding allocate odd to proc;
        allocation pb6: Deployment_Properties::Actual_Processor_Binding allocate shadow to proc;
        allocation pb7: Deployment_Properties::Actual_Processor_Binding allocate getter to proc;
        allocation pb8: Deployment_Properties::Actual_Processor_Binding allocate paired to proc;

        attribute :>> Scheduling = MCS;
    }
}

package FailLib {
    private import HAMR::*;

    language "GUMBO" /*{
        library

        functions
            def okPair(a: HAMR_Base_Types::Integer_32, b: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean :=
                (a >= 0 [i32]) & (b >= 0 [i32]);
    }*/
}
