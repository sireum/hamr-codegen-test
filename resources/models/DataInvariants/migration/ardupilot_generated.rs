// This file will not be overwritten if HAMR codegen is rerun

use data::*;
use crate::bridge::seL4_ArduPilot_ArduPilot_api::*;
use vstd::prelude::*;

verus! {

  pub struct seL4_ArduPilot_ArduPilot {
    // PLACEHOLDER MARKER STATE VARS
  }

  impl seL4_ArduPilot_ArduPilot {
    pub fn new() -> Self
    {
      Self {
        // PLACEHOLDER MARKER STATE VAR INIT
      }
    }

    pub fn initialize<API: seL4_ArduPilot_ArduPilot_Put_Api> (
      &mut self,
      api: &mut seL4_ArduPilot_ArduPilot_Application_Api<API>)
      ensures
        // PLACEHOLDER MARKER INITIALIZATION ENSURES
    {
      log_info("initialize entrypoint invoked");
    }

    pub fn timeTriggered<API: seL4_ArduPilot_ArduPilot_Full_Api> (
      &mut self,
      api: &mut seL4_ArduPilot_ArduPilot_Application_Api<API>)
      requires
        // BEGIN MARKER TIME TRIGGERED REQUIRES
        // D-Inv SW::StructuredEthernetMessage.i, in port EthernetFramesRx
        data_inv::SW::D_Inv_Guard_StructuredEthernetMessage_i_spec(old(api).EthernetFramesRx),
        // END MARKER TIME TRIGGERED REQUIRES
      ensures
        // PLACEHOLDER MARKER TIME TRIGGERED ENSURES
    {
      log_info("compute entrypoint invoked");
    }

    pub fn notify(
      &mut self,
      channel: microkit_channel)
      requires
        // PLACEHOLDER MARKER NOTIFY REQUIRES
      ensures
        // PLACEHOLDER MARKER NOTIFY ENSURES
    {
      // this method is called when the monitor does not handle the passed in channel
      match channel {
        _ => {
          log_warn_channel(channel)
        }
      }
    }
  }

  #[verifier::external_body]
  pub fn log_info(msg: &str)
  {
    log::info!("{0}", msg);
  }

  #[verifier::external_body]
  pub fn log_warn_channel(channel: u32)
  {
    log::warn!("Unexpected channel: {0}", channel);
  }

  // PLACEHOLDER MARKER GUMBO METHODS

}
