// This file will not be overwritten if HAMR codegen is rerun

use data::*;
use crate::bridge::thermostat_mt_mmm_mmm_api::*;
use vstd::prelude::*;

verus! {

  pub struct thermostat_mt_mmm_mmm {
    // BEGIN MARKER STATE VARS
    pub lastMonitorMode: Isolette_Data_Model::Monitor_Mode,
    // END MARKER STATE VARS
  }

  impl thermostat_mt_mmm_mmm {
    pub fn new() -> Self
    {
      Self {
        // BEGIN MARKER STATE VAR INIT
        lastMonitorMode: Isolette_Data_Model::Monitor_Mode::default(),
        // END MARKER STATE VAR INIT
      }
    }

    pub fn initialize<API: thermostat_mt_mmm_mmm_Put_Api> (
      &mut self,
      api: &mut thermostat_mt_mmm_mmm_Application_Api<API>)
      ensures
        // BEGIN MARKER INITIALIZATION ENSURES
        // guarantee REQ_MMM_1
        //   Upon the first dispatch of the thread, the monitor mode is Init.
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Init_Monitor_Mode,
        // guarantee update_lastMonitorMode
        final(self).lastMonitorMode == final(api).monitor_mode,
        // AADL: initialize puts output data port monitor_mode
        final(api).monitor_mode_put,
        // END MARKER INITIALIZATION ENSURES
    {
      log_info("initialize entrypoint invoked");

      // AADL requires initialize to put every output data port (Verus checks it)
      api.put_monitor_mode(Isolette_Data_Model::Monitor_Mode::Init_Monitor_Mode); // initial value from GUMBO guarantee REQ_MMM_1
    }

    pub fn timeTriggered<API: thermostat_mt_mmm_mmm_Full_Api> (
      &mut self,
      api: &mut thermostat_mt_mmm_mmm_Application_Api<API>)
      requires
        // BEGIN MARKER TIME TRIGGERED REQUIRES
        // D-Inv Isolette_Data_Model::TempWstatus.i, in port current_tempWstatus
        data_inv::Isolette_Data_Model::D_Inv_TempWstatus_i_spec(old(api).current_tempWstatus),
        // END MARKER TIME TRIGGERED REQUIRES
      ensures
        // BEGIN MARKER TIME TRIGGERED ENSURES
        // case REQ_MMM_2
        //   If the current mode is Init, then
        //   the mode is set to NORMAL iff the monitor status is true (valid) (see Table A-15), i.e.,
        //   if  NOT (Monitor Interface Failure OR Monitor Internal Failure)
        //   AND Current Temperature.Status = Valid.
        //   Formalized as an iff per the requirement text (with the Init timeout
        //   transition of REQ-MMM-4 excluded so the two cases cannot conflict);
        //   the converse direction is needed at the system level to conclude
        //   that NORMAL mode implies no monitor interface failure.
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        (old(self).lastMonitorMode == Isolette_Data_Model::Monitor_Mode::Init_Monitor_Mode) ==>
          ((monitor_status(final(api).interface_failure, final(api).internal_failure, final(api).current_tempWstatus) && !(timeout_condition_satisfied())) == (final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Normal_Monitor_Mode)),
        // case REQ_MMM_Maintain_Normal
        //   'maintaining NORMAL, NORMAL to NORMAL'
        //   If the current monitor mode is Normal and the monitor status is true
        //   (no interface/internal failure and the current temperature is valid),
        //   the monitor mode stays Normal.
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        ((old(self).lastMonitorMode == Isolette_Data_Model::Monitor_Mode::Normal_Monitor_Mode) &&
          monitor_status(old(api).interface_failure, old(api).internal_failure, old(api).current_tempWstatus)) ==>
          (final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Normal_Monitor_Mode),
        // case REQ_MMM_3
        //   If the current Monitor mode is Normal, then
        //   the Monitor mode is set to Failed iff
        //   the Monitor status is false, i.e.,
        //   if  (Monitor Interface Failure OR Monitor Internal Failure)
        //   OR NOT(Current Temperature.Status = Valid)
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        (old(self).lastMonitorMode == Isolette_Data_Model::Monitor_Mode::Normal_Monitor_Mode) ==>
          (!(monitor_status(final(api).interface_failure, final(api).internal_failure, final(api).current_tempWstatus)) == (final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Failed_Monitor_Mode)),
        // case REQ_MMM_4
        //   If the current mode is Init, then
        //   the mode is set to Failed iff the time during
        //   which the thread has been in Init mode exceeds the
        //   Monitor Init Timeout value.
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        (old(self).lastMonitorMode == Isolette_Data_Model::Monitor_Mode::Init_Monitor_Mode) ==>
          (timeout_condition_satisfied() == (final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Failed_Monitor_Mode)),
        // case Failed_Mode_Absorbing
        //   If the current mode is Failed, the mode remains Failed.
        //   Derived requirement -- not numbered in the requirements spec, but
        //   implied by Figure A-6: the monitor mode state machine has no
        //   transitions out of the Failed mode.  The diagram's implicit frame
        //   (no arc drawn means no transition) must be stated explicitly here:
        //   a contract that is silent for lastMonitorMode == Failed allows any
        //   mode value (e.g., Failed to Normal while the interface is still
        //   failing), which would break the system-level property that NORMAL
        //   mode implies no monitor interface failure.
        //   https://www.faa.gov/sites/faa.gov/files/aircraft/air_cert/design_approvals/air_software/AR-08-32.pdf#page=114 
        (old(self).lastMonitorMode == Isolette_Data_Model::Monitor_Mode::Failed_Monitor_Mode) ==>
          (final(api).monitor_mode == Isolette_Data_Model::Monitor_Mode::Failed_Monitor_Mode),
        // END MARKER TIME TRIGGERED ENSURES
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

  // BEGIN MARKER GUMBO METHODS
  pub open spec fn monitor_status(
    interface_failure: Isolette_Data_Model::Failure_Flag_i,
    internal_failure: Isolette_Data_Model::Failure_Flag_i,
    current_tempWstatus: Isolette_Data_Model::TempWstatus_i) -> bool
  {
    !(interface_failure.flag || internal_failure.flag) &&
      (current_tempWstatus.status == Isolette_Data_Model::ValueStatus::Valid)
  }

  pub open spec fn timeout_condition_satisfied() -> bool
  {
    false
  }
  // END MARKER GUMBO METHODS

}
