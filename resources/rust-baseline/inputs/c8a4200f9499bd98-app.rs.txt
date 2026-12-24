// This file will not be overwritten if HAMR codegen is rerun

// SystemTestingTests fixture (models/SystemTesting/injection): snd sends its `name` on `msg`, and
// a record carrying its text on `tagged`, at every dispatch; it never changes `name` itself.

use data::*;
use crate::bridge::sndp_snd_api::*;
use vstd::prelude::*;

#[verus_verify]
pub struct sndp_snd {
  // BEGIN MARKER STATE VARS
  pub name: SystemTestingInjection::Named_i,
  // END MARKER STATE VARS
}

#[verus_verify]
impl sndp_snd {
  pub fn new() -> Self
  {
    Self {
      // BEGIN MARKER STATE VAR INIT
      name: SystemTestingInjection::Named_i::default(),
      // END MARKER STATE VAR INIT
    }
  }

  #[verus_spec(
    ensures
      // PLACEHOLDER MARKER INITIALIZATION ENSURES
  )]
  pub fn initialize<API: sndp_snd_Put_Api> (
    &mut self,
    api: &mut sndp_snd_Application_Api<API>)
  {
    log_info("initialize entrypoint invoked");
  }

  #[verus_spec(
    requires
      // BEGIN MARKER TIME TRIGGERED REQUIRES
      // assume AADL_Requirement
      //   All outgoing event ports must be empty
      old(api).msg.is_none(),
      old(api).initial.is_none(),
      // END MARKER TIME TRIGGERED REQUIRES
    ensures
      // BEGIN MARKER TIME TRIGGERED ENSURES
      // guarantee keepName
      //   snd never changes its name
      final(self).name == old(self).name,
      // guarantee sends
      //   snd sends its name
      final(api).msg.is_some() &&
        (final(api).msg.unwrap() == final(self).name),
      // END MARKER TIME TRIGGERED ENSURES
  )]
  pub fn timeTriggered<API: sndp_snd_Full_Api> (
    &mut self,
    api: &mut sndp_snd_Application_Api<API>)
  {
    log_info("compute entrypoint invoked");
    api.put_msg(self.name);
    api.put_tagged(SystemTestingInjection::Tagged_i {
      tag: self.name.text, n: 1, on: true, mode: SystemTestingInjection::Mode::Run });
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
