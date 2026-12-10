// #Sireum

package handler_only__JVM

import org.sireum._
import org.sireum.Random.Gen64

/*
GENERATED FROM

Base_Types.scala

Producer_p_producer_Containers.scala

Filter_p_flt_Containers.scala

Sink_p_sink_Containers.scala

Ticker_p_ticker_Containers.scala

ObservationKind.scala

Container.scala

DataContent.scala

Aux_Types.scala

*/
@datatype class Config_String(minSize: Z, maxSize: Z, attempts: Z, verbose: B, filter: String => B) {}
@datatype class Config_Z(low: Option[Z], high: Option[Z], attempts: Z, verbose: B, filter: Z => B) {}

@datatype class Config_B(attempts: Z, verbose: B, filter: B => B) {}

@datatype class Config_C(low: Option[C], high: Option[C], attempts: Z, verbose: B, filter: C => B) {}

@datatype class Config_R(low: Option[R], high: Option[R], attempts: Z, verbose: B, filter: R => B) {}

@datatype class Config_F32(low: Option[F32], high: Option[F32], attempts: Z, verbose: B, filter: F32 => B) {}

@datatype class Config_F64(low: Option[F64], high: Option[F64], attempts: Z, verbose: B, filter: F64 => B) {}

@datatype class Config_S8(low: Option[S8], high: Option[S8], attempts: Z, verbose: B, filter: S8 => B) {}

@datatype class Config_S16(low: Option[S16], high: Option[S16], attempts: Z, verbose: B, filter: S16 => B) {}

@datatype class Config_S32(low: Option[S32], high: Option[S32], attempts: Z, verbose: B, filter: S32 => B) {}

@datatype class Config_S64(low: Option[S64], high: Option[S64], attempts: Z, verbose: B, filter: S64 => B) {}

@datatype class Config_U8(low: Option[U8], high: Option[U8], attempts: Z, verbose: B, filter: U8 => B) {}

@datatype class Config_U16(low: Option[U16], high: Option[U16], attempts: Z, verbose: B, filter: U16 => B) {}

@datatype class Config_U32(low: Option[U32], high: Option[U32], attempts: Z, verbose: B, filter: U32 => B) {}

@datatype class Config_U64(low: Option[U64], high: Option[U64], attempts: Z, verbose: B, filter: U64 => B) {}

@datatype class Config__artDataContent(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[_artDataContent_DataTypeId.Type], filter: art.DataContent => B) {}

@datatype class Config__artEmpty(attempts: Z, verbose: B, filter: art.Empty => B) {}

@datatype class Config_Base_TypesBoolean_Payload(attempts: Z, verbose: B, filter: Base_Types.Boolean_Payload => B) {}

@datatype class Config_Base_TypesInteger_Payload(attempts: Z, verbose: B, filter: Base_Types.Integer_Payload => B) {}

@datatype class Config_Base_TypesInteger_8_Payload(attempts: Z, verbose: B, filter: Base_Types.Integer_8_Payload => B) {}

@datatype class Config_Base_TypesInteger_16_Payload(attempts: Z, verbose: B, filter: Base_Types.Integer_16_Payload => B) {}

@datatype class Config_Base_TypesInteger_32_Payload(attempts: Z, verbose: B, filter: Base_Types.Integer_32_Payload => B) {}

@datatype class Config_Base_TypesInteger_64_Payload(attempts: Z, verbose: B, filter: Base_Types.Integer_64_Payload => B) {}

@datatype class Config_Base_TypesUnsigned_8_Payload(attempts: Z, verbose: B, filter: Base_Types.Unsigned_8_Payload => B) {}

@datatype class Config_Base_TypesUnsigned_16_Payload(attempts: Z, verbose: B, filter: Base_Types.Unsigned_16_Payload => B) {}

@datatype class Config_Base_TypesUnsigned_32_Payload(attempts: Z, verbose: B, filter: Base_Types.Unsigned_32_Payload => B) {}

@datatype class Config_Base_TypesUnsigned_64_Payload(attempts: Z, verbose: B, filter: Base_Types.Unsigned_64_Payload => B) {}

@datatype class Config_Base_TypesFloat_Payload(attempts: Z, verbose: B, filter: Base_Types.Float_Payload => B) {}

@datatype class Config_Base_TypesFloat_32_Payload(attempts: Z, verbose: B, filter: Base_Types.Float_32_Payload => B) {}

@datatype class Config_Base_TypesFloat_64_Payload(attempts: Z, verbose: B, filter: Base_Types.Float_64_Payload => B) {}

@datatype class Config_Base_TypesCharacter_Payload(attempts: Z, verbose: B, filter: Base_Types.Character_Payload => B) {}

@datatype class Config_Base_TypesString_Payload(attempts: Z, verbose: B, filter: Base_Types.String_Payload => B) {}

@datatype class Config_ISZB(minSize: Z, maxSize: Z, attempts: Z, verbose: B, filter: ISZ[B] => B) {}

@datatype class Config_Base_TypesBits_Payload(attempts: Z, verbose: B, filter: Base_Types.Bits_Payload => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PreState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyFilter_p_flt_PreState_Container_DataTypeId.Type], filter: HandlerOnly.Filter_p_flt_PreState_Container => B) {}

@datatype class Config_OptionS32(minSize: Z, maxSize: Z, attempts: Z, verbose: B, filter: Option[S32] => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PreState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Filter_p_flt_PreState_Container_P => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PreState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Filter_p_flt_PreState_Container_PS => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PostState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyFilter_p_flt_PostState_Container_DataTypeId.Type], filter: HandlerOnly.Filter_p_flt_PostState_Container => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PostState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Filter_p_flt_PostState_Container_P => B) {}

@datatype class Config_HandlerOnlyFilter_p_flt_PostState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Filter_p_flt_PostState_Container_PS => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PreState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyProducer_p_producer_PreState_Container_DataTypeId.Type], filter: HandlerOnly.Producer_p_producer_PreState_Container => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PreState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Producer_p_producer_PreState_Container_P => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PreState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Producer_p_producer_PreState_Container_PS => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PostState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyProducer_p_producer_PostState_Container_DataTypeId.Type], filter: HandlerOnly.Producer_p_producer_PostState_Container => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PostState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Producer_p_producer_PostState_Container_P => B) {}

@datatype class Config_HandlerOnlyProducer_p_producer_PostState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Producer_p_producer_PostState_Container_PS => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PreState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlySink_p_sink_PreState_Container_DataTypeId.Type], filter: HandlerOnly.Sink_p_sink_PreState_Container => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PreState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Sink_p_sink_PreState_Container_P => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PreState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Sink_p_sink_PreState_Container_PS => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PostState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlySink_p_sink_PostState_Container_DataTypeId.Type], filter: HandlerOnly.Sink_p_sink_PostState_Container => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PostState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Sink_p_sink_PostState_Container_P => B) {}

@datatype class Config_HandlerOnlySink_p_sink_PostState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Sink_p_sink_PostState_Container_PS => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PreState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyTicker_p_ticker_PreState_Container_DataTypeId.Type], filter: HandlerOnly.Ticker_p_ticker_PreState_Container => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PreState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Ticker_p_ticker_PreState_Container_P => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PreState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PostState_Container(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[HandlerOnlyTicker_p_ticker_PostState_Container_DataTypeId.Type], filter: HandlerOnly.Ticker_p_ticker_PostState_Container => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PostState_Container_P(attempts: Z, verbose: B, filter: HandlerOnly.Ticker_p_ticker_PostState_Container_P => B) {}

@datatype class Config_HandlerOnlyTicker_p_ticker_PostState_Container_PS(attempts: Z, verbose: B, filter: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => B) {}

@datatype class Config_utilContainer(attempts: Z, verbose: B, additiveTypeFiltering: B, typeFilter: ISZ[utilContainer_DataTypeId.Type], filter: util.Container => B) {}

@datatype class Config_utilEmptyContainer(attempts: Z, verbose: B, filter: util.EmptyContainer => B) {}

@datatype class Config_runtimemonitorObservationKindType(attempts: Z, verbose: B, filter: runtimemonitor.ObservationKind.Type => B) {}


