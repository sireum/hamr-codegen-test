// This file will not be overwritten if HAMR codegen is rerun

//! System tests for models/SystemTesting/injection, run by SystemTestingTests under QEMU: a test's
//! injection of a value the receiving dequeue would drop fails the test and changes nothing
//! (CppPythonTestingAndMonitoring-design.md, section 11, "The FFI interface").
//!
//! The `rejected_*` tests are MEANT to fail, with exactly the rejection line.  Each then checks
//! that nothing changed and prints a `verified:` marker; SystemTestingTests requires the
//! rejection FAIL, the marker, and no other failure, so a rejection that also changed something
//! cannot pass as a rejection.
//!
//! snd sends its `name` on `msg` (and its text in a record on `tagged`) at every dispatch; rcv
//! latches `msg` into `got`.  snd runs before rcv in each hyperperiod.  Every value carries its
//! String inside a record (the model says why).

use data::*;
use crate::system_tests::api;
use crate::system_tests::harness;
use crate::system_tests::inspect;
use crate::{system_tests, sys_assert_eq};

const DIM: usize = Base_Types::Base_Types_String_DIM_0;

/// A String holding `text`, NUL-terminated.
fn text(t: &[u8]) -> Base_Types::String {
  let mut a = [0u8; DIM];
  a[..t.len()].copy_from_slice(t);
  a
}

fn named(t: Base_Types::String) -> SystemTestingInjection::Named_i {
  SystemTestingInjection::Named_i { text: t }
}

/// A name holding `t`.
fn s(t: &[u8]) -> SystemTestingInjection::Named_i {
  named(text(t))
}

/// A String with no NUL within its bounds: its dequeue drops it.
fn unterminated_text() -> Base_Types::String {
  [b'x'; DIM]
}

fn unterminated() -> SystemTestingInjection::Named_i {
  named(unterminated_text())
}

/// Valid: the NUL is the last byte the String may hold.
fn full_text() -> Base_Types::String {
  let mut a = [b'y'; DIM];
  a[DIM - 1] = 0;
  a
}

fn full() -> SystemTestingInjection::Named_i {
  named(full_text())
}

/// Terminated but not UTF-8: the dequeue accepts it (UTF-8 is the checks' concern).
fn not_utf8() -> SystemTestingInjection::Named_i {
  let mut a = [0u8; DIM];
  a[0] = 0xff;
  a[1] = 0xfe;
  named(a)
}

fn tagged(tag: Base_Types::String) -> SystemTestingInjection::Tagged_i {
  SystemTestingInjection::Tagged_i { tag, n: 1, on: true, mode: SystemTestingInjection::Mode::Run }
}

fn verified(name: &str) {
  harness::line(format_args!("TEST | INFO  verified: {}", name));
}

/// Forget what the test's own view of each region has not read yet, so that a later get_ shows
/// only what happened after this call.
fn drain() {
  while inspect::get_sndp_snd_msg().is_some() {}
  while inspect::get_sndp_snd_tagged().is_some() {}
  while inspect::get_rcvp_rcv_cfg().is_some() {}
  while inspect::get_rcvp_rcv_note().is_some() {}
  while inspect::get_sndp_snd_sv_name().is_some() {}
  while inspect::get_rcvp_rcv_sv_got().is_some() {}
}

/// One frame in which snd adopts `name` (and sends it, and rcv latches it).
fn frame_named(name: &[u8]) {
  let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
  inspect::put_sndp_snd_sv_name(s(name));
  let _ = api::hstep(1);
}

system_tests! {
  suite injection {
    // FAILS (rejection): snd keeps its name, and its checks' pre-state is that name -- its
    // `keepName` guarantee holds, so no violation is reported
    fn rejected_state_keeps_the_state() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
      drain();
      inspect::put_sndp_snd_sv_name(unterminated());
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_sndp_snd_sv_name(), Some(s(b"alpha")));
      sys_assert_eq!(inspect::get_sndp_snd_msg(), Some(s(b"alpha")));
      verified("rejected_state_keeps_the_state");
    }

    // FAILS (rejection): an event data port with a producer -- nothing is enqueued, and rcv
    // receives only what snd sent
    fn rejected_event_port_sends_nothing() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::put_sndp_snd_msg(unterminated());
      sys_assert_eq!(inspect::get_sndp_snd_msg(), None);
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_rcvp_rcv_sv_got(), Some(s(b"alpha")));
      verified("rejected_event_port_sends_nothing");
    }

    // FAILS (rejection): a data port carrying a record whose String is unterminated
    fn rejected_record_sends_nothing() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::put_sndp_snd_tagged(tagged(unterminated_text()));
      sys_assert_eq!(inspect::get_sndp_snd_tagged(), None);
      verified("rejected_record_sends_nothing");
    }

    // FAILS (rejection): unconnected inputs, a data port and an event data port
    fn rejected_unconnected_inputs_send_nothing() {
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::put_rcvp_rcv_cfg(unterminated());
      inspect::put_rcvp_rcv_note(unterminated());
      sys_assert_eq!(inspect::get_rcvp_rcv_cfg(), None);
      sys_assert_eq!(inspect::get_rcvp_rcv_note(), None);
      verified("rejected_unconnected_inputs_send_nothing");
    }

    // FAILS (rejection): one invalid field and no field of the container is applied -- not
    // msg's None (a clear request), not cfg, not note
    fn rejected_container_applies_nothing() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      inspect::put_rcvp_rcv_cfg(s(b"old"));
      let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
      inspect::put_sndp_snd_sv_name(s(b"beta"));
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::set_rcvp_rcv(inspect::rcvp_rcv_PreState {
        msg: None,
        tagged: tagged(text(b"t")),
        cfg: s(b"new"),
        note: Some(s(b"n")),
        sv_got: unterminated(),
      });
      sys_assert_eq!(inspect::get_rcvp_rcv_cfg(), None);
      sys_assert_eq!(inspect::get_rcvp_rcv_note(), None);
      sys_assert_eq!(inspect::get_sndp_snd_tagged(), None);
      let _ = api::sstep(1);
      // msg's None was not applied: rcv received what snd sent this frame
      sys_assert_eq!(inspect::get_rcvp_rcv_sv_got(), Some(s(b"beta")));
      verified("rejected_container_applies_nothing");
    }

    // FAILS (rejection): an invalid event `Some` in a container -- the container's check refuses
    // it before the setup batch is touched, so msg's batch is not started and rcv receives what
    // snd sent
    fn rejected_event_some_in_a_container() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::set_rcvp_rcv(inspect::rcvp_rcv_PreState {
        msg: Some(unterminated()),
        tagged: tagged(text(b"t")),
        cfg: s(b"new"),
        note: None,
        sv_got: s(b"seed"),
      });
      sys_assert_eq!(inspect::get_sndp_snd_msg(), None);
      sys_assert_eq!(inspect::get_rcvp_rcv_cfg(), None);
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_rcvp_rcv_sv_got(), Some(s(b"alpha")));
      verified("rejected_event_some_in_a_container");
    }

    // FAILS (rejection): a valid injection is pending when an invalid one is refused -- the valid
    // one stays: snd adopts it, and its checks' pre-state is it (keepName holds)
    fn rejected_while_a_valid_value_is_pending() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
      drain();
      inspect::put_sndp_snd_sv_name(s(b"beta"));
      inspect::put_sndp_snd_sv_name(unterminated());
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_sndp_snd_sv_name(), Some(s(b"beta")));
      sys_assert_eq!(inspect::get_sndp_snd_msg(), Some(s(b"beta")));
      verified("rejected_while_a_valid_value_is_pending");
    }

    // valid values at the edges are accepted and arrive
    fn edge_values_are_accepted() {
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::put_rcvp_rcv_cfg(full());
      sys_assert_eq!(inspect::get_rcvp_rcv_cfg(), Some(full()));
      inspect::put_rcvp_rcv_note(not_utf8());
      sys_assert_eq!(inspect::get_rcvp_rcv_note(), Some(not_utf8()));
      inspect::put_sndp_snd_tagged(tagged(full_text()));
      sys_assert_eq!(inspect::get_sndp_snd_tagged(), Some(tagged(full_text())));
      let _ = api::run_to_thread(inspect::channels::sndp_snd_MON);
      inspect::put_sndp_snd_sv_name(full());
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_sndp_snd_sv_name(), Some(full()));
    }

    // a container whose fields are all valid applies them all
    fn valid_container_applies_everything() {
      frame_named(b"alpha");
      let _ = api::run_to_thread(inspect::channels::rcvp_rcv_MON);
      drain();
      inspect::set_rcvp_rcv(inspect::rcvp_rcv_PreState {
        msg: Some(s(b"gamma")),
        tagged: tagged(text(b"t")),
        cfg: s(b"new"),
        note: Some(s(b"n")),
        sv_got: s(b"seed"),
      });
      sys_assert_eq!(inspect::get_rcvp_rcv_cfg(), Some(s(b"new")));
      sys_assert_eq!(inspect::get_rcvp_rcv_note(), Some(s(b"n")));
      let _ = api::sstep(1);
      sys_assert_eq!(inspect::get_rcvp_rcv_sv_got(), Some(s(b"gamma")));
    }
  }
}
