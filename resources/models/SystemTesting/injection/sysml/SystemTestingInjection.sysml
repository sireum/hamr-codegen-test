// Model for SystemTestingTests' injection-validation tests (CppPythonTestingAndMonitoring-design.md,
// section 11, "The FFI interface"; TestScheduler-design.md, the known-defect note): a test's
// injection of a value the receiving dequeue would drop must fail the test and change nothing.
//
//   snd  (Rust) sends its `name` state variable on `msg`, and a `Tagged_i` record carrying it on
//              `tagged`; it never changes `name` itself.
//   rcv  (Rust) latches what arrives on `msg` into its `got` state variable.  `cfg` (a data port)
//              and `note` (an event data port) are unconnected inputs, written only by tests.
//
// Every injectable value has invalid bit patterns: each is a record holding a String, which must
// hold a NUL within its bounds, and `Tagged_i` also holds a Boolean and an enum.  The Strings are
// inside records because system testing does not support a bare String port or state variable:
// the generated controller and observers default-construct values with `Default::default()`,
// which Rust does not implement for a 257-byte array.  (snd's `initial` carries a Character only
// because codegen needs the model to use Character wherever it uses strings.)
package SystemTestingInjection {
    private import HAMR::*;

    enum def Mode { Idle; Run; }

    part def Named_i :> Struct {
        part text: HAMR_Base_Types::String;
    }

    part def Tagged_i :> Struct {
        part tag: HAMR_Base_Types::String;
        part n: HAMR_Base_Types::Integer_32;
        part on: HAMR_Base_Types::Boolean;
        attribute mode: Mode;
    }

    part def Periodic_Rust_Thread :> Thread {
        attribute :>> Period = 1[s];
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Implementation_Language = Rust;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def snd_t :> Periodic_Rust_Thread {
        port msg: EventDataPort { out :>> type : Named_i; }
        port tagged: DataPort { out :>> type : Tagged_i; }
        port initial: EventDataPort { out :>> type : HAMR_Base_Types::Character; }
        language "GUMBO" /*{
            state
                name: Named_i;
            compute
                modifies name;
                guarantee keepName "snd never changes its name":
                    name == In(name);
                guarantee sends "snd sends its name":
                    MustSend(msg, name);
        }*/
    }

    part def snd_p :> Process {
        port msg: EventDataPort { out :>> type : Named_i; }
        port tagged: DataPort { out :>> type : Tagged_i; }
        part snd: snd_t;
        connection c1: PortConnection
            connect snd.msg to msg;
        connection c2: PortConnection
            connect snd.tagged to tagged;
        attribute :>> Domain = 2;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def rcv_t :> Periodic_Rust_Thread {
        port msg: EventDataPort { in :>> type : Named_i; }
        port tagged: DataPort { in :>> type : Tagged_i; }
        // unconnected: only the test controller writes them
        port cfg: DataPort { in :>> type : Named_i; }
        port note: EventDataPort { in :>> type : Named_i; }
        language "GUMBO" /*{
            state
                got: Named_i;
            compute
                modifies got;
                guarantee latch "rcv latches what arrives on msg":
                    HasEvent(msg) implies (got == msg);
                guarantee hold "nothing arrives, nothing changes":
                    (not HasEvent(msg)) implies (got == In(got));
        }*/
    }

    part def rcv_p :> Process {
        port msg: EventDataPort { in :>> type : Named_i; }
        port tagged: DataPort { in :>> type : Tagged_i; }
        part rcv: rcv_t;
        connection c1: PortConnection
            connect msg to rcv.msg;
        connection c2: PortConnection
            connect tagged to rcv.tagged;
        attribute :>> Domain = 3;
    }

    ///////////////////////////////////////////////////////////////////////////
    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part sndp: snd_p;
        part rcvp: rcv_p;
        connection v1: PortConnection
            connect sndp.msg to rcvp.msg;
        connection v2: PortConnection
            connect sndp.tagged to rcvp.tagged;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate sndp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate rcvp to proc;
    }
}
