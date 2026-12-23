// This file will not be overwritten if HAMR codegen is rerun

use data::*;
use crate::bridge::tcp_tct_api::*;
use vstd::prelude::*;

#[verus_verify]
pub struct tcp_tct {
  // BEGIN MARKER STATE VARS
  pub currentSetPoint: TempControl_SysVerif::SetPoint,
  pub currentFanState: TempControl_SysVerif::FanCmd,
  pub latestTemp: TempControl_SysVerif::Temperature,
  pub fanError: bool,
  // END MARKER STATE VARS
}

#[verus_verify]
impl tcp_tct {
  pub fn new() -> Self
  {
    Self {
      // BEGIN MARKER STATE VAR INIT
      currentSetPoint: TempControl_SysVerif::SetPoint::default(),
      currentFanState: TempControl_SysVerif::FanCmd::default(),
      latestTemp: TempControl_SysVerif::Temperature::default(),
      fanError: false,
      // END MARKER STATE VAR INIT
    }
  }

  #[verus_spec(
    ensures
      // BEGIN MARKER INITIALIZATION ENSURES
      // guarantee defaultSetPoint
      (final(self).currentSetPoint.low.degrees == 70i32) &&
        (final(self).currentSetPoint.high.degrees == 90i32),
      // guarantee defaultFanStates
      final(self).currentFanState == TempControl_SysVerif::FanCmd::Off,
      // guarantee defaultLatestTemp
      final(self).latestTemp.degrees == 72i32,
      // D-Inv TempControl_SysVerif::SetPoint::SetPoint_Data_Invariant, state variable currentSetPoint
      data_inv::TempControl_SysVerif::SetPoint_SetPoint_Data_Invariant_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature (field low), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.low),
      // D-Inv TempControl_SysVerif::Temperature (field high), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.high),
      // D-Inv TempControl_SysVerif::SetPoint, state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature::AbsZero, state variable latestTemp
      data_inv::TempControl_SysVerif::Temperature_AbsZero_spec(final(self).latestTemp),
      // D-Inv TempControl_SysVerif::Temperature, state variable latestTemp
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).latestTemp),
      // END MARKER INITIALIZATION ENSURES
  )]
  pub fn initialize<API: tcp_tct_Put_Api> (
    &mut self,
    api: &mut tcp_tct_Application_Api<API>)
  {
    log_info("initialize entrypoint invoked");
  }

  #[verus_spec(
    requires
      // BEGIN MARKER TIME TRIGGERED REQUIRES
      // assume AADL_Requirement
      //   All outgoing event ports must be empty
      old(api).fanCmd.is_none(),
      // assume a1
      //   If the previously received currentTemp was less than the previously
      //   received setPoint then the last fan command must have been Off
      (!(old(self).fanError) &&
        ((old(self).latestTemp).degrees < (old(self).currentSetPoint).low.degrees)) ==>
        (old(self).currentFanState == TempControl_SysVerif::FanCmd::Off),
      // assume a2
      //   If the previously received currentTemp was more than the previously
      //   received setPoint then the last fan command must have been On
      (!(old(self).fanError) &&
        ((old(self).latestTemp).degrees > (old(self).currentSetPoint).high.degrees)) ==>
        (old(self).currentFanState == TempControl_SysVerif::FanCmd::On),
      (old(api).currentTemp.is_none() ||
        // assume currentTempRange
        crate::component::tcp_tct_app::validRange(if (true) {
          (old(api).currentTemp.unwrap().degrees + 0i32) as i32
        } else {
          old(api).currentTemp.unwrap().degrees
        })),
      // D-Inv TempControl_SysVerif::SetPoint, state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(old(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature, state variable latestTemp
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(old(self).latestTemp),
      // D-Inv TempControl_SysVerif::Temperature, in port currentTemp
      data_inv::TempControl_SysVerif::D_Inv_Guard_Temperature_spec(old(api).currentTemp),
      // D-Inv TempControl_SysVerif::SetPoint, in port setPoint
      data_inv::TempControl_SysVerif::D_Inv_Guard_SetPoint_spec(old(api).setPoint),
      // END MARKER TIME TRIGGERED REQUIRES
    ensures
      // BEGIN MARKER TIME TRIGGERED ENSURES
      // guarantee errorState
      //   If the fan sent FanAck.Error then continue sending the
      //   last fan command until the fan sends FanAck.Ok
      final(self).fanError ==>
        ((old(self).currentFanState == final(self).currentFanState) &&
          (final(api).fanCmd.is_some() &&
            (final(api).fanCmd.unwrap() == final(self).currentFanState))),
      // guarantee TC_Req_01
      //   If the current temperature is less than the set point, then the fan state shall be Off.
      (!final(self).fanError &&
        (final(self).latestTemp.degrees < final(self).currentSetPoint.low.degrees)) ==>
        (final(self).currentFanState == TempControl_SysVerif::FanCmd::Off),
      // guarantee TC_Req_02
      //   If the current temperature is greater than the set point,
      //   then the fan state shall be On.
      (!final(self).fanError &&
        (final(self).latestTemp.degrees > final(self).currentSetPoint.high.degrees)) ==>
        (final(self).currentFanState == TempControl_SysVerif::FanCmd::On),
      // guarantee TC_Req_03
      //   If the current temperature is greater than or equal to the
      //   current low set point and less than or equal to the current high set point,
      //   then the current fan state is maintained.
      ((!final(self).fanError &&
        (final(self).latestTemp.degrees >= final(self).currentSetPoint.low.degrees)) &&
        (final(self).latestTemp.degrees <= final(self).currentSetPoint.high.degrees)) ==>
        (final(self).currentFanState == old(self).currentFanState),
      // guarantee mustSendFanCmd
      //   If the local record of the fan state was updated,
      //   then send a fan command event with this updated value.
      ((!final(self).fanError &&
        (old(self).currentFanState != final(self).currentFanState)) ==>
        final(api).fanCmd.is_some() &&
          (final(api).fanCmd.unwrap() == final(self).currentFanState)) &&
        ((!final(self).fanError &&
          (final(self).currentFanState == old(self).currentFanState)) ==>
          final(api).fanCmd.is_none()),
      // guarantee setPointChanged
      final(api).setPoint.is_some() ==>
        (final(self).currentSetPoint == final(api).setPoint.unwrap()),
      // guarantee fanAck_setPointNotModified
      (final(api).fanAck.is_some() && !(final(api).setPoint.is_some())) ==>
        (final(self).currentSetPoint == old(self).currentSetPoint),
      // guarantee currentTemp_setPointNotModified
      (final(api).currentTemp.is_some() && !(final(api).setPoint.is_some())) ==>
        (final(self).currentSetPoint == old(self).currentSetPoint),
      // guarantee tempChanged
      final(api).currentTemp.is_some() ==>
        (final(self).latestTemp == final(api).currentTemp.unwrap()),
      // guarantee setPoint_latestTempNotModified
      (final(api).setPoint.is_some() && !(final(api).currentTemp.is_some())) ==>
        (final(self).latestTemp == old(self).latestTemp),
      // guarantee fanAck_latestTempNotModified
      (final(api).fanAck.is_some() && !(final(api).currentTemp.is_some())) ==>
        (final(self).latestTemp == old(self).latestTemp),
      // guarantee manageErrorState
      final(api).fanAck.is_some() ==>
        (((final(api).fanAck.unwrap() == TempControl_SysVerif::FanAck::Ok) ==>
          !final(self).fanError) &&
          ((final(api).fanAck.unwrap() == TempControl_SysVerif::FanAck::Error) ==>
            final(self).fanError)),
      // D-Inv TempControl_SysVerif::SetPoint::SetPoint_Data_Invariant, state variable currentSetPoint
      data_inv::TempControl_SysVerif::SetPoint_SetPoint_Data_Invariant_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature (field low), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.low),
      // D-Inv TempControl_SysVerif::Temperature (field high), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.high),
      // D-Inv TempControl_SysVerif::SetPoint, state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature::AbsZero, state variable latestTemp
      data_inv::TempControl_SysVerif::Temperature_AbsZero_spec(final(self).latestTemp),
      // D-Inv TempControl_SysVerif::Temperature, state variable latestTemp
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).latestTemp),
      // END MARKER TIME TRIGGERED ENSURES
  )]
  pub fn timeTriggered<API: tcp_tct_Full_Api> (
    &mut self,
    api: &mut tcp_tct_Application_Api<API>)
  {
    log_info("compute entrypoint invoked");
  }

  #[verus_spec(
    requires
      // BEGIN MARKER NOTIFY REQUIRES
      // D-Inv TempControl_SysVerif::SetPoint, state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(old(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature, state variable latestTemp
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(old(self).latestTemp),
      // END MARKER NOTIFY REQUIRES
    ensures
      // BEGIN MARKER NOTIFY ENSURES
      // D-Inv TempControl_SysVerif::SetPoint::SetPoint_Data_Invariant, state variable currentSetPoint
      data_inv::TempControl_SysVerif::SetPoint_SetPoint_Data_Invariant_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature (field low), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.low),
      // D-Inv TempControl_SysVerif::Temperature (field high), state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).currentSetPoint.high),
      // D-Inv TempControl_SysVerif::SetPoint, state variable currentSetPoint
      data_inv::TempControl_SysVerif::D_Inv_SetPoint_spec(final(self).currentSetPoint),
      // D-Inv TempControl_SysVerif::Temperature::AbsZero, state variable latestTemp
      data_inv::TempControl_SysVerif::Temperature_AbsZero_spec(final(self).latestTemp),
      // D-Inv TempControl_SysVerif::Temperature, state variable latestTemp
      data_inv::TempControl_SysVerif::D_Inv_Temperature_spec(final(self).latestTemp),
      // END MARKER NOTIFY ENSURES
  )]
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

verus! {

  // BEGIN MARKER GUMBO METHODS
  pub open spec fn validRange(temp: i32) -> bool
  {
    (temp >= -129i32) &&
      (temp <= 134i32)
  }
  // END MARKER GUMBO METHODS

}
