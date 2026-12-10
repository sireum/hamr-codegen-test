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

@enum object _artDataContent_DataTypeId {
   "_artEmpty_Id"
   "Base_TypesBits_Payload_Id"
   "Base_TypesBoolean_Payload_Id"
   "Base_TypesCharacter_Payload_Id"
   "Base_TypesFloat_32_Payload_Id"
   "Base_TypesFloat_64_Payload_Id"
   "Base_TypesFloat_Payload_Id"
   "Base_TypesInteger_16_Payload_Id"
   "Base_TypesInteger_32_Payload_Id"
   "Base_TypesInteger_64_Payload_Id"
   "Base_TypesInteger_8_Payload_Id"
   "Base_TypesInteger_Payload_Id"
   "Base_TypesString_Payload_Id"
   "Base_TypesUnsigned_16_Payload_Id"
   "Base_TypesUnsigned_32_Payload_Id"
   "Base_TypesUnsigned_64_Payload_Id"
   "Base_TypesUnsigned_8_Payload_Id"
   "HandlerOnlyFilter_p_flt_PostState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PostState_Container_PS_Id"
   "HandlerOnlyFilter_p_flt_PreState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PreState_Container_PS_Id"
   "HandlerOnlyProducer_p_producer_PostState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PostState_Container_PS_Id"
   "HandlerOnlyProducer_p_producer_PreState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PreState_Container_PS_Id"
   "HandlerOnlySink_p_sink_PostState_Container_P_Id"
   "HandlerOnlySink_p_sink_PostState_Container_PS_Id"
   "HandlerOnlySink_p_sink_PreState_Container_P_Id"
   "HandlerOnlySink_p_sink_PreState_Container_PS_Id"
   "HandlerOnlyTicker_p_ticker_PostState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PostState_Container_PS_Id"
   "HandlerOnlyTicker_p_ticker_PreState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PreState_Container_PS_Id"
   "utilEmptyContainer_Id"
}

@enum object HandlerOnlyFilter_p_flt_PreState_Container_DataTypeId {
   "HandlerOnlyFilter_p_flt_PreState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PreState_Container_PS_Id"
}

@enum object HandlerOnlyFilter_p_flt_PostState_Container_DataTypeId {
   "HandlerOnlyFilter_p_flt_PostState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PostState_Container_PS_Id"
}

@enum object HandlerOnlyProducer_p_producer_PreState_Container_DataTypeId {
   "HandlerOnlyProducer_p_producer_PreState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PreState_Container_PS_Id"
}

@enum object HandlerOnlyProducer_p_producer_PostState_Container_DataTypeId {
   "HandlerOnlyProducer_p_producer_PostState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PostState_Container_PS_Id"
}

@enum object HandlerOnlySink_p_sink_PreState_Container_DataTypeId {
   "HandlerOnlySink_p_sink_PreState_Container_P_Id"
   "HandlerOnlySink_p_sink_PreState_Container_PS_Id"
}

@enum object HandlerOnlySink_p_sink_PostState_Container_DataTypeId {
   "HandlerOnlySink_p_sink_PostState_Container_P_Id"
   "HandlerOnlySink_p_sink_PostState_Container_PS_Id"
}

@enum object HandlerOnlyTicker_p_ticker_PreState_Container_DataTypeId {
   "HandlerOnlyTicker_p_ticker_PreState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PreState_Container_PS_Id"
}

@enum object HandlerOnlyTicker_p_ticker_PostState_Container_DataTypeId {
   "HandlerOnlyTicker_p_ticker_PostState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PostState_Container_PS_Id"
}

@enum object utilContainer_DataTypeId {
   "HandlerOnlyFilter_p_flt_PostState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PostState_Container_PS_Id"
   "HandlerOnlyFilter_p_flt_PreState_Container_P_Id"
   "HandlerOnlyFilter_p_flt_PreState_Container_PS_Id"
   "HandlerOnlyProducer_p_producer_PostState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PostState_Container_PS_Id"
   "HandlerOnlyProducer_p_producer_PreState_Container_P_Id"
   "HandlerOnlyProducer_p_producer_PreState_Container_PS_Id"
   "HandlerOnlySink_p_sink_PostState_Container_P_Id"
   "HandlerOnlySink_p_sink_PostState_Container_PS_Id"
   "HandlerOnlySink_p_sink_PreState_Container_P_Id"
   "HandlerOnlySink_p_sink_PreState_Container_PS_Id"
   "HandlerOnlyTicker_p_ticker_PostState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PostState_Container_PS_Id"
   "HandlerOnlyTicker_p_ticker_PreState_Container_P_Id"
   "HandlerOnlyTicker_p_ticker_PreState_Container_PS_Id"
   "utilEmptyContainer_Id"
}

