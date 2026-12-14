// This file will not be overwritten if HAMR codegen is rerun

// SystemTestingTests fixture (models/SystemTesting/injection): rcv latches what arrives on `msg`
// into `got`, and reads its other inputs.

use data::*;
use crate::bridge::rcvp_rcv_api::*;
use vstd::prelude::*;

#[verus_verify]
pub struct rcvp_rcv {
  // BEGIN MARKER STATE VARS
  pub got: SystemTestingInjection::Named_i,
  // END MARKER STATE VARS
}

#[verus_verify]
impl rcvp_rcv {
  pub fn new() -> Self
  {
    Self {
      // BEGIN MARKER STATE VAR INIT
      got: SystemTestingInjection::Named_i::default(),
      // END MARKER STATE VAR INIT
    }
  }

  #[verus_spec(
    ensures
      // PLACEHOLDER MARKER INITIALIZATION ENSURES
  )]
  pub fn initialize<API: rcvp_rcv_Put_Api> (
    &mut self,
    api: &mut rcvp_rcv_Application_Api<API>)
  {
    log_info("initialize entrypoint invoked");
  }

  #[verus_spec(
    requires
      // PLACEHOLDER MARKER TIME TRIGGERED REQUIRES
    ensures
      // BEGIN MARKER TIME TRIGGERED ENSURES
      // guarantee latch
      //   rcv latches what arrives on msg
      final(api).msg.is_some() ==>
        (final(self).got == final(api).msg.unwrap()),
      // guarantee hold
      //   nothing arrives, nothing changes
      !(final(api).msg.is_some()) ==>
        (final(self).got == old(self).got),
      // END MARKER TIME TRIGGERED ENSURES
  )]
  pub fn timeTriggered<API: rcvp_rcv_Full_Api> (
    &mut self,
    api: &mut rcvp_rcv_Application_Api<API>)
  {
    log_info("compute entrypoint invoked");
    if let Some(m) = api.get_msg() {
      self.got = m;
    }
    let _ = api.get_tagged();
    let _ = api.get_cfg();
    let _ = api.get_note();
  }

  pub fn notify(
    &mut self,
    channel: microkit_channel)
  {
    // this method is called when the monitor does not handle the passed in channel
    match channel {
      _ => {
        log_warn_channel(channel)
      }
    }
  }
}

#[verus_verify(external_body)]
pub fn log_info(msg: &str)
{
  log::info!("{0}", msg);
}

#[verus_verify(external_body)]
pub fn log_warn_channel(channel: u32)
{
  log::warn!("Unexpected channel: {0}", channel);
}

// PLACEHOLDER MARKER GUMBO METHODS
