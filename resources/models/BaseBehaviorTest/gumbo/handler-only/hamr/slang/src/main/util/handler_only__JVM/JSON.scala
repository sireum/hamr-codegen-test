// #Sireum
// @formatter:off

// This file is auto-generated from Base_Types.scala, Producer_p_producer_Containers.scala, Filter_p_flt_Containers.scala, Sink_p_sink_Containers.scala, Ticker_p_ticker_Containers.scala, ObservationKind.scala, Container.scala, DataContent.scala, Aux_Types.scala

package handler_only__JVM

import org.sireum._
import org.sireum.Json.Printer._

object JSON {

  object Printer {

    @pure def printBase_TypesBoolean_Payload(o: Base_Types.Boolean_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Boolean_Payload""""),
        ("value", printB(o.value))
      ))
    }

    @pure def printBase_TypesInteger_Payload(o: Base_Types.Integer_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Integer_Payload""""),
        ("value", printZ(o.value))
      ))
    }

    @pure def printBase_TypesInteger_8_Payload(o: Base_Types.Integer_8_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Integer_8_Payload""""),
        ("value", printS8(o.value))
      ))
    }

    @pure def printBase_TypesInteger_16_Payload(o: Base_Types.Integer_16_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Integer_16_Payload""""),
        ("value", printS16(o.value))
      ))
    }

    @pure def printBase_TypesInteger_32_Payload(o: Base_Types.Integer_32_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Integer_32_Payload""""),
        ("value", printS32(o.value))
      ))
    }

    @pure def printBase_TypesInteger_64_Payload(o: Base_Types.Integer_64_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Integer_64_Payload""""),
        ("value", printS64(o.value))
      ))
    }

    @pure def printBase_TypesUnsigned_8_Payload(o: Base_Types.Unsigned_8_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Unsigned_8_Payload""""),
        ("value", printU8(o.value))
      ))
    }

    @pure def printBase_TypesUnsigned_16_Payload(o: Base_Types.Unsigned_16_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Unsigned_16_Payload""""),
        ("value", printU16(o.value))
      ))
    }

    @pure def printBase_TypesUnsigned_32_Payload(o: Base_Types.Unsigned_32_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Unsigned_32_Payload""""),
        ("value", printU32(o.value))
      ))
    }

    @pure def printBase_TypesUnsigned_64_Payload(o: Base_Types.Unsigned_64_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Unsigned_64_Payload""""),
        ("value", printU64(o.value))
      ))
    }

    @pure def printBase_TypesFloat_Payload(o: Base_Types.Float_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Float_Payload""""),
        ("value", printR(o.value))
      ))
    }

    @pure def printBase_TypesFloat_32_Payload(o: Base_Types.Float_32_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Float_32_Payload""""),
        ("value", printF32(o.value))
      ))
    }

    @pure def printBase_TypesFloat_64_Payload(o: Base_Types.Float_64_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Float_64_Payload""""),
        ("value", printF64(o.value))
      ))
    }

    @pure def printBase_TypesCharacter_Payload(o: Base_Types.Character_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Character_Payload""""),
        ("value", printC(o.value))
      ))
    }

    @pure def printBase_TypesString_Payload(o: Base_Types.String_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.String_Payload""""),
        ("value", printString(o.value))
      ))
    }

    @pure def printBase_TypesBits_Payload(o: Base_Types.Bits_Payload): ST = {
      return printObject(ISZ(
        ("type", st""""Base_Types.Bits_Payload""""),
        ("value", printISZ(T, o.value, printB _))
      ))
    }

    @pure def printHandlerOnlyProducer_p_producer_PreState_Container(o: HandlerOnly.Producer_p_producer_PreState_Container): ST = {
      o match {
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => return printHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => return printHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyProducer_p_producer_PreState_Container_P(o: HandlerOnly.Producer_p_producer_PreState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Producer_p_producer_PreState_Container_P"""")
      ))
    }

    @pure def printHandlerOnlyProducer_p_producer_PreState_Container_PS(o: HandlerOnly.Producer_p_producer_PreState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Producer_p_producer_PreState_Container_PS"""")
      ))
    }

    @pure def printHandlerOnlyProducer_p_producer_PostState_Container(o: HandlerOnly.Producer_p_producer_PostState_Container): ST = {
      o match {
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => return printHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => return printHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyProducer_p_producer_PostState_Container_P(o: HandlerOnly.Producer_p_producer_PostState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Producer_p_producer_PostState_Container_P""""),
        ("api_a", printOption(T, o.api_a, printS32 _)),
        ("api_b", printOption(T, o.api_b, printS32 _))
      ))
    }

    @pure def printHandlerOnlyProducer_p_producer_PostState_Container_PS(o: HandlerOnly.Producer_p_producer_PostState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Producer_p_producer_PostState_Container_PS""""),
        ("api_a", printOption(T, o.api_a, printS32 _)),
        ("api_b", printOption(T, o.api_b, printS32 _))
      ))
    }

    @pure def printHandlerOnlyFilter_p_flt_PreState_Container(o: HandlerOnly.Filter_p_flt_PreState_Container): ST = {
      o match {
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => return printHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => return printHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyFilter_p_flt_PreState_Container_P(o: HandlerOnly.Filter_p_flt_PreState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Filter_p_flt_PreState_Container_P""""),
        ("api_a", printOption(T, o.api_a, printS32 _)),
        ("api_b", printOption(T, o.api_b, printS32 _))
      ))
    }

    @pure def printHandlerOnlyFilter_p_flt_PreState_Container_PS(o: HandlerOnly.Filter_p_flt_PreState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Filter_p_flt_PreState_Container_PS""""),
        ("In_lastA", printS32(o.In_lastA)),
        ("api_a", printOption(T, o.api_a, printS32 _)),
        ("api_b", printOption(T, o.api_b, printS32 _))
      ))
    }

    @pure def printHandlerOnlyFilter_p_flt_PostState_Container(o: HandlerOnly.Filter_p_flt_PostState_Container): ST = {
      o match {
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => return printHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => return printHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyFilter_p_flt_PostState_Container_P(o: HandlerOnly.Filter_p_flt_PostState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Filter_p_flt_PostState_Container_P""""),
        ("api_result", printOption(T, o.api_result, printS32 _))
      ))
    }

    @pure def printHandlerOnlyFilter_p_flt_PostState_Container_PS(o: HandlerOnly.Filter_p_flt_PostState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Filter_p_flt_PostState_Container_PS""""),
        ("lastA", printS32(o.lastA)),
        ("api_result", printOption(T, o.api_result, printS32 _))
      ))
    }

    @pure def printHandlerOnlySink_p_sink_PreState_Container(o: HandlerOnly.Sink_p_sink_PreState_Container): ST = {
      o match {
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => return printHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => return printHandlerOnlySink_p_sink_PreState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlySink_p_sink_PreState_Container_P(o: HandlerOnly.Sink_p_sink_PreState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Sink_p_sink_PreState_Container_P""""),
        ("api_inp", printOption(T, o.api_inp, printS32 _))
      ))
    }

    @pure def printHandlerOnlySink_p_sink_PreState_Container_PS(o: HandlerOnly.Sink_p_sink_PreState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Sink_p_sink_PreState_Container_PS""""),
        ("api_inp", printOption(T, o.api_inp, printS32 _))
      ))
    }

    @pure def printHandlerOnlySink_p_sink_PostState_Container(o: HandlerOnly.Sink_p_sink_PostState_Container): ST = {
      o match {
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => return printHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => return printHandlerOnlySink_p_sink_PostState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlySink_p_sink_PostState_Container_P(o: HandlerOnly.Sink_p_sink_PostState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Sink_p_sink_PostState_Container_P"""")
      ))
    }

    @pure def printHandlerOnlySink_p_sink_PostState_Container_PS(o: HandlerOnly.Sink_p_sink_PostState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Sink_p_sink_PostState_Container_PS"""")
      ))
    }

    @pure def printHandlerOnlyTicker_p_ticker_PreState_Container(o: HandlerOnly.Ticker_p_ticker_PreState_Container): ST = {
      o match {
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => return printHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => return printHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyTicker_p_ticker_PreState_Container_P(o: HandlerOnly.Ticker_p_ticker_PreState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Ticker_p_ticker_PreState_Container_P"""")
      ))
    }

    @pure def printHandlerOnlyTicker_p_ticker_PreState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Ticker_p_ticker_PreState_Container_PS"""")
      ))
    }

    @pure def printHandlerOnlyTicker_p_ticker_PostState_Container(o: HandlerOnly.Ticker_p_ticker_PostState_Container): ST = {
      o match {
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => return printHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => return printHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
      }
    }

    @pure def printHandlerOnlyTicker_p_ticker_PostState_Container_P(o: HandlerOnly.Ticker_p_ticker_PostState_Container_P): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Ticker_p_ticker_PostState_Container_P"""")
      ))
    }

    @pure def printHandlerOnlyTicker_p_ticker_PostState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS): ST = {
      return printObject(ISZ(
        ("type", st""""HandlerOnly.Ticker_p_ticker_PostState_Container_PS"""")
      ))
    }

    @pure def printruntimemonitorObservationKindType(o: runtimemonitor.ObservationKind.Type): ST = {
      val value: String = o match {
        case runtimemonitor.ObservationKind.S_Instance_p_producer_postInit => "S_Instance_p_producer_postInit"
        case runtimemonitor.ObservationKind.S_Instance_p_producer_preCompute => "S_Instance_p_producer_preCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_producer_postCompute => "S_Instance_p_producer_postCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_flt_postInit => "S_Instance_p_flt_postInit"
        case runtimemonitor.ObservationKind.S_Instance_p_flt_preCompute => "S_Instance_p_flt_preCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_flt_postCompute => "S_Instance_p_flt_postCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_sink_postInit => "S_Instance_p_sink_postInit"
        case runtimemonitor.ObservationKind.S_Instance_p_sink_preCompute => "S_Instance_p_sink_preCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_sink_postCompute => "S_Instance_p_sink_postCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_ticker_postInit => "S_Instance_p_ticker_postInit"
        case runtimemonitor.ObservationKind.S_Instance_p_ticker_preCompute => "S_Instance_p_ticker_preCompute"
        case runtimemonitor.ObservationKind.S_Instance_p_ticker_postCompute => "S_Instance_p_ticker_postCompute"
      }
      return printObject(ISZ(
        ("type", printString("runtimemonitor.ObservationKind")),
        ("value", printString(value))
      ))
    }

    @pure def printutilContainer(o: util.Container): ST = {
      o match {
        case o: util.EmptyContainer => return printutilEmptyContainer(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => return printHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => return printHandlerOnlySink_p_sink_PreState_Container_PS(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => return printHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => return printHandlerOnlySink_p_sink_PostState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => return printHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => return printHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => return printHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => return printHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => return printHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => return printHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => return printHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => return printHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => return printHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => return printHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => return printHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => return printHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    @pure def printutilEmptyContainer(o: util.EmptyContainer): ST = {
      return printObject(ISZ(
        ("type", st""""util.EmptyContainer"""")
      ))
    }

    @pure def print_artDataContent(o: art.DataContent): ST = {
      o match {
        case o: art.Empty => return print_artEmpty(o)
        case o: Base_Types.Boolean_Payload => return printBase_TypesBoolean_Payload(o)
        case o: Base_Types.Integer_Payload => return printBase_TypesInteger_Payload(o)
        case o: Base_Types.Integer_8_Payload => return printBase_TypesInteger_8_Payload(o)
        case o: Base_Types.Integer_16_Payload => return printBase_TypesInteger_16_Payload(o)
        case o: Base_Types.Integer_32_Payload => return printBase_TypesInteger_32_Payload(o)
        case o: Base_Types.Integer_64_Payload => return printBase_TypesInteger_64_Payload(o)
        case o: Base_Types.Unsigned_8_Payload => return printBase_TypesUnsigned_8_Payload(o)
        case o: Base_Types.Unsigned_16_Payload => return printBase_TypesUnsigned_16_Payload(o)
        case o: Base_Types.Unsigned_32_Payload => return printBase_TypesUnsigned_32_Payload(o)
        case o: Base_Types.Unsigned_64_Payload => return printBase_TypesUnsigned_64_Payload(o)
        case o: Base_Types.Float_Payload => return printBase_TypesFloat_Payload(o)
        case o: Base_Types.Float_32_Payload => return printBase_TypesFloat_32_Payload(o)
        case o: Base_Types.Float_64_Payload => return printBase_TypesFloat_64_Payload(o)
        case o: Base_Types.Character_Payload => return printBase_TypesCharacter_Payload(o)
        case o: Base_Types.String_Payload => return printBase_TypesString_Payload(o)
        case o: Base_Types.Bits_Payload => return printBase_TypesBits_Payload(o)
        case o: util.EmptyContainer => return printutilEmptyContainer(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => return printHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => return printHandlerOnlySink_p_sink_PreState_Container_PS(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => return printHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => return printHandlerOnlySink_p_sink_PostState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => return printHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => return printHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => return printHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => return printHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => return printHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => return printHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => return printHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => return printHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => return printHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => return printHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => return printHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => return printHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    @pure def print_artEmpty(o: art.Empty): ST = {
      return printObject(ISZ(
        ("type", st""""art.Empty"""")
      ))
    }

  }

  @record class Parser(val input: String) {
    val parser: Json.Parser = Json.Parser.create(input)

    def errorOpt: Option[Json.ErrorMsg] = {
      return parser.errorOpt
    }

    def parseBase_TypesBoolean_Payload(): Base_Types.Boolean_Payload = {
      val r = parseBase_TypesBoolean_PayloadT(F)
      return r
    }

    def parseBase_TypesBoolean_PayloadT(typeParsed: B): Base_Types.Boolean_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Boolean_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseB()
      parser.parseObjectNext()
      return Base_Types.Boolean_Payload(value)
    }

    def parseBase_TypesInteger_Payload(): Base_Types.Integer_Payload = {
      val r = parseBase_TypesInteger_PayloadT(F)
      return r
    }

    def parseBase_TypesInteger_PayloadT(typeParsed: B): Base_Types.Integer_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Integer_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseZ()
      parser.parseObjectNext()
      return Base_Types.Integer_Payload(value)
    }

    def parseBase_TypesInteger_8_Payload(): Base_Types.Integer_8_Payload = {
      val r = parseBase_TypesInteger_8_PayloadT(F)
      return r
    }

    def parseBase_TypesInteger_8_PayloadT(typeParsed: B): Base_Types.Integer_8_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Integer_8_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseS8()
      parser.parseObjectNext()
      return Base_Types.Integer_8_Payload(value)
    }

    def parseBase_TypesInteger_16_Payload(): Base_Types.Integer_16_Payload = {
      val r = parseBase_TypesInteger_16_PayloadT(F)
      return r
    }

    def parseBase_TypesInteger_16_PayloadT(typeParsed: B): Base_Types.Integer_16_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Integer_16_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseS16()
      parser.parseObjectNext()
      return Base_Types.Integer_16_Payload(value)
    }

    def parseBase_TypesInteger_32_Payload(): Base_Types.Integer_32_Payload = {
      val r = parseBase_TypesInteger_32_PayloadT(F)
      return r
    }

    def parseBase_TypesInteger_32_PayloadT(typeParsed: B): Base_Types.Integer_32_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Integer_32_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseS32()
      parser.parseObjectNext()
      return Base_Types.Integer_32_Payload(value)
    }

    def parseBase_TypesInteger_64_Payload(): Base_Types.Integer_64_Payload = {
      val r = parseBase_TypesInteger_64_PayloadT(F)
      return r
    }

    def parseBase_TypesInteger_64_PayloadT(typeParsed: B): Base_Types.Integer_64_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Integer_64_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseS64()
      parser.parseObjectNext()
      return Base_Types.Integer_64_Payload(value)
    }

    def parseBase_TypesUnsigned_8_Payload(): Base_Types.Unsigned_8_Payload = {
      val r = parseBase_TypesUnsigned_8_PayloadT(F)
      return r
    }

    def parseBase_TypesUnsigned_8_PayloadT(typeParsed: B): Base_Types.Unsigned_8_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Unsigned_8_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseU8()
      parser.parseObjectNext()
      return Base_Types.Unsigned_8_Payload(value)
    }

    def parseBase_TypesUnsigned_16_Payload(): Base_Types.Unsigned_16_Payload = {
      val r = parseBase_TypesUnsigned_16_PayloadT(F)
      return r
    }

    def parseBase_TypesUnsigned_16_PayloadT(typeParsed: B): Base_Types.Unsigned_16_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Unsigned_16_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseU16()
      parser.parseObjectNext()
      return Base_Types.Unsigned_16_Payload(value)
    }

    def parseBase_TypesUnsigned_32_Payload(): Base_Types.Unsigned_32_Payload = {
      val r = parseBase_TypesUnsigned_32_PayloadT(F)
      return r
    }

    def parseBase_TypesUnsigned_32_PayloadT(typeParsed: B): Base_Types.Unsigned_32_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Unsigned_32_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseU32()
      parser.parseObjectNext()
      return Base_Types.Unsigned_32_Payload(value)
    }

    def parseBase_TypesUnsigned_64_Payload(): Base_Types.Unsigned_64_Payload = {
      val r = parseBase_TypesUnsigned_64_PayloadT(F)
      return r
    }

    def parseBase_TypesUnsigned_64_PayloadT(typeParsed: B): Base_Types.Unsigned_64_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Unsigned_64_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseU64()
      parser.parseObjectNext()
      return Base_Types.Unsigned_64_Payload(value)
    }

    def parseBase_TypesFloat_Payload(): Base_Types.Float_Payload = {
      val r = parseBase_TypesFloat_PayloadT(F)
      return r
    }

    def parseBase_TypesFloat_PayloadT(typeParsed: B): Base_Types.Float_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Float_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseR()
      parser.parseObjectNext()
      return Base_Types.Float_Payload(value)
    }

    def parseBase_TypesFloat_32_Payload(): Base_Types.Float_32_Payload = {
      val r = parseBase_TypesFloat_32_PayloadT(F)
      return r
    }

    def parseBase_TypesFloat_32_PayloadT(typeParsed: B): Base_Types.Float_32_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Float_32_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseF32()
      parser.parseObjectNext()
      return Base_Types.Float_32_Payload(value)
    }

    def parseBase_TypesFloat_64_Payload(): Base_Types.Float_64_Payload = {
      val r = parseBase_TypesFloat_64_PayloadT(F)
      return r
    }

    def parseBase_TypesFloat_64_PayloadT(typeParsed: B): Base_Types.Float_64_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Float_64_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseF64()
      parser.parseObjectNext()
      return Base_Types.Float_64_Payload(value)
    }

    def parseBase_TypesCharacter_Payload(): Base_Types.Character_Payload = {
      val r = parseBase_TypesCharacter_PayloadT(F)
      return r
    }

    def parseBase_TypesCharacter_PayloadT(typeParsed: B): Base_Types.Character_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Character_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseC()
      parser.parseObjectNext()
      return Base_Types.Character_Payload(value)
    }

    def parseBase_TypesString_Payload(): Base_Types.String_Payload = {
      val r = parseBase_TypesString_PayloadT(F)
      return r
    }

    def parseBase_TypesString_PayloadT(typeParsed: B): Base_Types.String_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.String_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseString()
      parser.parseObjectNext()
      return Base_Types.String_Payload(value)
    }

    def parseBase_TypesBits_Payload(): Base_Types.Bits_Payload = {
      val r = parseBase_TypesBits_PayloadT(F)
      return r
    }

    def parseBase_TypesBits_PayloadT(typeParsed: B): Base_Types.Bits_Payload = {
      if (!typeParsed) {
        parser.parseObjectType("Base_Types.Bits_Payload")
      }
      parser.parseObjectKey("value")
      val value = parser.parseISZ(parser.parseB _)
      parser.parseObjectNext()
      return Base_Types.Bits_Payload(value)
    }

    def parseHandlerOnlyProducer_p_producer_PreState_Container(): HandlerOnly.Producer_p_producer_PreState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Producer_p_producer_PreState_Container_P", "HandlerOnly.Producer_p_producer_PreState_Container_PS"))
      t.native match {
        case "HandlerOnly.Producer_p_producer_PreState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PreState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyProducer_p_producer_PreState_Container_P(): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyProducer_p_producer_PreState_Container_PT(typeParsed: B): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Producer_p_producer_PreState_Container_P")
      }
      return HandlerOnly.Producer_p_producer_PreState_Container_P()
    }

    def parseHandlerOnlyProducer_p_producer_PreState_Container_PS(): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyProducer_p_producer_PreState_Container_PST(typeParsed: B): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Producer_p_producer_PreState_Container_PS")
      }
      return HandlerOnly.Producer_p_producer_PreState_Container_PS()
    }

    def parseHandlerOnlyProducer_p_producer_PostState_Container(): HandlerOnly.Producer_p_producer_PostState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Producer_p_producer_PostState_Container_P", "HandlerOnly.Producer_p_producer_PostState_Container_PS"))
      t.native match {
        case "HandlerOnly.Producer_p_producer_PostState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PostState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyProducer_p_producer_PostState_Container_P(): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyProducer_p_producer_PostState_Container_PT(typeParsed: B): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Producer_p_producer_PostState_Container_P")
      }
      parser.parseObjectKey("api_a")
      val api_a = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      parser.parseObjectKey("api_b")
      val api_b = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Producer_p_producer_PostState_Container_P(api_a, api_b)
    }

    def parseHandlerOnlyProducer_p_producer_PostState_Container_PS(): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyProducer_p_producer_PostState_Container_PST(typeParsed: B): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Producer_p_producer_PostState_Container_PS")
      }
      parser.parseObjectKey("api_a")
      val api_a = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      parser.parseObjectKey("api_b")
      val api_b = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Producer_p_producer_PostState_Container_PS(api_a, api_b)
    }

    def parseHandlerOnlyFilter_p_flt_PreState_Container(): HandlerOnly.Filter_p_flt_PreState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Filter_p_flt_PreState_Container_P", "HandlerOnly.Filter_p_flt_PreState_Container_PS"))
      t.native match {
        case "HandlerOnly.Filter_p_flt_PreState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PreState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyFilter_p_flt_PreState_Container_P(): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyFilter_p_flt_PreState_Container_PT(typeParsed: B): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Filter_p_flt_PreState_Container_P")
      }
      parser.parseObjectKey("api_a")
      val api_a = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      parser.parseObjectKey("api_b")
      val api_b = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Filter_p_flt_PreState_Container_P(api_a, api_b)
    }

    def parseHandlerOnlyFilter_p_flt_PreState_Container_PS(): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyFilter_p_flt_PreState_Container_PST(typeParsed: B): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Filter_p_flt_PreState_Container_PS")
      }
      parser.parseObjectKey("In_lastA")
      val In_lastA = parser.parseS32()
      parser.parseObjectNext()
      parser.parseObjectKey("api_a")
      val api_a = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      parser.parseObjectKey("api_b")
      val api_b = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Filter_p_flt_PreState_Container_PS(In_lastA, api_a, api_b)
    }

    def parseHandlerOnlyFilter_p_flt_PostState_Container(): HandlerOnly.Filter_p_flt_PostState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Filter_p_flt_PostState_Container_P", "HandlerOnly.Filter_p_flt_PostState_Container_PS"))
      t.native match {
        case "HandlerOnly.Filter_p_flt_PostState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PostState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyFilter_p_flt_PostState_Container_P(): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyFilter_p_flt_PostState_Container_PT(typeParsed: B): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Filter_p_flt_PostState_Container_P")
      }
      parser.parseObjectKey("api_result")
      val api_result = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Filter_p_flt_PostState_Container_P(api_result)
    }

    def parseHandlerOnlyFilter_p_flt_PostState_Container_PS(): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyFilter_p_flt_PostState_Container_PST(typeParsed: B): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Filter_p_flt_PostState_Container_PS")
      }
      parser.parseObjectKey("lastA")
      val lastA = parser.parseS32()
      parser.parseObjectNext()
      parser.parseObjectKey("api_result")
      val api_result = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Filter_p_flt_PostState_Container_PS(lastA, api_result)
    }

    def parseHandlerOnlySink_p_sink_PreState_Container(): HandlerOnly.Sink_p_sink_PreState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Sink_p_sink_PreState_Container_P", "HandlerOnly.Sink_p_sink_PreState_Container_PS"))
      t.native match {
        case "HandlerOnly.Sink_p_sink_PreState_Container_P" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PreState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlySink_p_sink_PreState_Container_P(): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      val r = parseHandlerOnlySink_p_sink_PreState_Container_PT(F)
      return r
    }

    def parseHandlerOnlySink_p_sink_PreState_Container_PT(typeParsed: B): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Sink_p_sink_PreState_Container_P")
      }
      parser.parseObjectKey("api_inp")
      val api_inp = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Sink_p_sink_PreState_Container_P(api_inp)
    }

    def parseHandlerOnlySink_p_sink_PreState_Container_PS(): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      val r = parseHandlerOnlySink_p_sink_PreState_Container_PST(F)
      return r
    }

    def parseHandlerOnlySink_p_sink_PreState_Container_PST(typeParsed: B): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Sink_p_sink_PreState_Container_PS")
      }
      parser.parseObjectKey("api_inp")
      val api_inp = parser.parseOption(parser.parseS32 _)
      parser.parseObjectNext()
      return HandlerOnly.Sink_p_sink_PreState_Container_PS(api_inp)
    }

    def parseHandlerOnlySink_p_sink_PostState_Container(): HandlerOnly.Sink_p_sink_PostState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Sink_p_sink_PostState_Container_P", "HandlerOnly.Sink_p_sink_PostState_Container_PS"))
      t.native match {
        case "HandlerOnly.Sink_p_sink_PostState_Container_P" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PostState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlySink_p_sink_PostState_Container_P(): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      val r = parseHandlerOnlySink_p_sink_PostState_Container_PT(F)
      return r
    }

    def parseHandlerOnlySink_p_sink_PostState_Container_PT(typeParsed: B): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Sink_p_sink_PostState_Container_P")
      }
      return HandlerOnly.Sink_p_sink_PostState_Container_P()
    }

    def parseHandlerOnlySink_p_sink_PostState_Container_PS(): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      val r = parseHandlerOnlySink_p_sink_PostState_Container_PST(F)
      return r
    }

    def parseHandlerOnlySink_p_sink_PostState_Container_PST(typeParsed: B): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Sink_p_sink_PostState_Container_PS")
      }
      return HandlerOnly.Sink_p_sink_PostState_Container_PS()
    }

    def parseHandlerOnlyTicker_p_ticker_PreState_Container(): HandlerOnly.Ticker_p_ticker_PreState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Ticker_p_ticker_PreState_Container_P", "HandlerOnly.Ticker_p_ticker_PreState_Container_PS"))
      t.native match {
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyTicker_p_ticker_PreState_Container_P(): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyTicker_p_ticker_PreState_Container_PT(typeParsed: B): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Ticker_p_ticker_PreState_Container_P")
      }
      return HandlerOnly.Ticker_p_ticker_PreState_Container_P()
    }

    def parseHandlerOnlyTicker_p_ticker_PreState_Container_PS(): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(typeParsed: B): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Ticker_p_ticker_PreState_Container_PS")
      }
      return HandlerOnly.Ticker_p_ticker_PreState_Container_PS()
    }

    def parseHandlerOnlyTicker_p_ticker_PostState_Container(): HandlerOnly.Ticker_p_ticker_PostState_Container = {
      val t = parser.parseObjectTypes(ISZ("HandlerOnly.Ticker_p_ticker_PostState_Container_P", "HandlerOnly.Ticker_p_ticker_PostState_Container_PS"))
      t.native match {
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
      }
    }

    def parseHandlerOnlyTicker_p_ticker_PostState_Container_P(): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PT(F)
      return r
    }

    def parseHandlerOnlyTicker_p_ticker_PostState_Container_PT(typeParsed: B): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Ticker_p_ticker_PostState_Container_P")
      }
      return HandlerOnly.Ticker_p_ticker_PostState_Container_P()
    }

    def parseHandlerOnlyTicker_p_ticker_PostState_Container_PS(): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(F)
      return r
    }

    def parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(typeParsed: B): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      if (!typeParsed) {
        parser.parseObjectType("HandlerOnly.Ticker_p_ticker_PostState_Container_PS")
      }
      return HandlerOnly.Ticker_p_ticker_PostState_Container_PS()
    }

    def parseruntimemonitorObservationKindType(): runtimemonitor.ObservationKind.Type = {
      val r = parseruntimemonitorObservationKindT(F)
      return r
    }

    def parseruntimemonitorObservationKindT(typeParsed: B): runtimemonitor.ObservationKind.Type = {
      if (!typeParsed) {
        parser.parseObjectType("runtimemonitor.ObservationKind")
      }
      parser.parseObjectKey("value")
      var i = parser.offset
      val s = parser.parseString()
      parser.parseObjectNext()
      runtimemonitor.ObservationKind.byName(s) match {
        case Some(r) => return r
        case _ =>
          parser.parseException(i, s"Invalid element name '$s' for runtimemonitor.ObservationKind.")
          return runtimemonitor.ObservationKind.byOrdinal(0).get
      }
    }

    def parseutilContainer(): util.Container = {
      val t = parser.parseObjectTypes(ISZ("util.EmptyContainer", "HandlerOnly.Sink_p_sink_PreState_Container_P", "HandlerOnly.Sink_p_sink_PreState_Container_PS", "HandlerOnly.Sink_p_sink_PostState_Container_P", "HandlerOnly.Sink_p_sink_PostState_Container_PS", "HandlerOnly.Filter_p_flt_PreState_Container_P", "HandlerOnly.Filter_p_flt_PreState_Container_PS", "HandlerOnly.Filter_p_flt_PostState_Container_P", "HandlerOnly.Filter_p_flt_PostState_Container_PS", "HandlerOnly.Ticker_p_ticker_PreState_Container_P", "HandlerOnly.Ticker_p_ticker_PreState_Container_PS", "HandlerOnly.Ticker_p_ticker_PostState_Container_P", "HandlerOnly.Ticker_p_ticker_PostState_Container_PS", "HandlerOnly.Producer_p_producer_PreState_Container_P", "HandlerOnly.Producer_p_producer_PreState_Container_PS", "HandlerOnly.Producer_p_producer_PostState_Container_P", "HandlerOnly.Producer_p_producer_PostState_Container_PS"))
      t.native match {
        case "util.EmptyContainer" => val r = parseutilEmptyContainerT(T); return r
        case "HandlerOnly.Sink_p_sink_PreState_Container_P" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PreState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case "HandlerOnly.Sink_p_sink_PostState_Container_P" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PostState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case "HandlerOnly.Filter_p_flt_PreState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PreState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case "HandlerOnly.Filter_p_flt_PostState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PostState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case "HandlerOnly.Producer_p_producer_PreState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PreState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case "HandlerOnly.Producer_p_producer_PostState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PostState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
      }
    }

    def parseutilEmptyContainer(): util.EmptyContainer = {
      val r = parseutilEmptyContainerT(F)
      return r
    }

    def parseutilEmptyContainerT(typeParsed: B): util.EmptyContainer = {
      if (!typeParsed) {
        parser.parseObjectType("util.EmptyContainer")
      }
      return util.EmptyContainer()
    }

    def parse_artDataContent(): art.DataContent = {
      val t = parser.parseObjectTypes(ISZ("art.Empty", "Base_Types.Boolean_Payload", "Base_Types.Integer_Payload", "Base_Types.Integer_8_Payload", "Base_Types.Integer_16_Payload", "Base_Types.Integer_32_Payload", "Base_Types.Integer_64_Payload", "Base_Types.Unsigned_8_Payload", "Base_Types.Unsigned_16_Payload", "Base_Types.Unsigned_32_Payload", "Base_Types.Unsigned_64_Payload", "Base_Types.Float_Payload", "Base_Types.Float_32_Payload", "Base_Types.Float_64_Payload", "Base_Types.Character_Payload", "Base_Types.String_Payload", "Base_Types.Bits_Payload", "util.EmptyContainer", "HandlerOnly.Sink_p_sink_PreState_Container_P", "HandlerOnly.Sink_p_sink_PreState_Container_PS", "HandlerOnly.Sink_p_sink_PostState_Container_P", "HandlerOnly.Sink_p_sink_PostState_Container_PS", "HandlerOnly.Filter_p_flt_PreState_Container_P", "HandlerOnly.Filter_p_flt_PreState_Container_PS", "HandlerOnly.Filter_p_flt_PostState_Container_P", "HandlerOnly.Filter_p_flt_PostState_Container_PS", "HandlerOnly.Ticker_p_ticker_PreState_Container_P", "HandlerOnly.Ticker_p_ticker_PreState_Container_PS", "HandlerOnly.Ticker_p_ticker_PostState_Container_P", "HandlerOnly.Ticker_p_ticker_PostState_Container_PS", "HandlerOnly.Producer_p_producer_PreState_Container_P", "HandlerOnly.Producer_p_producer_PreState_Container_PS", "HandlerOnly.Producer_p_producer_PostState_Container_P", "HandlerOnly.Producer_p_producer_PostState_Container_PS"))
      t.native match {
        case "art.Empty" => val r = parse_artEmptyT(T); return r
        case "Base_Types.Boolean_Payload" => val r = parseBase_TypesBoolean_PayloadT(T); return r
        case "Base_Types.Integer_Payload" => val r = parseBase_TypesInteger_PayloadT(T); return r
        case "Base_Types.Integer_8_Payload" => val r = parseBase_TypesInteger_8_PayloadT(T); return r
        case "Base_Types.Integer_16_Payload" => val r = parseBase_TypesInteger_16_PayloadT(T); return r
        case "Base_Types.Integer_32_Payload" => val r = parseBase_TypesInteger_32_PayloadT(T); return r
        case "Base_Types.Integer_64_Payload" => val r = parseBase_TypesInteger_64_PayloadT(T); return r
        case "Base_Types.Unsigned_8_Payload" => val r = parseBase_TypesUnsigned_8_PayloadT(T); return r
        case "Base_Types.Unsigned_16_Payload" => val r = parseBase_TypesUnsigned_16_PayloadT(T); return r
        case "Base_Types.Unsigned_32_Payload" => val r = parseBase_TypesUnsigned_32_PayloadT(T); return r
        case "Base_Types.Unsigned_64_Payload" => val r = parseBase_TypesUnsigned_64_PayloadT(T); return r
        case "Base_Types.Float_Payload" => val r = parseBase_TypesFloat_PayloadT(T); return r
        case "Base_Types.Float_32_Payload" => val r = parseBase_TypesFloat_32_PayloadT(T); return r
        case "Base_Types.Float_64_Payload" => val r = parseBase_TypesFloat_64_PayloadT(T); return r
        case "Base_Types.Character_Payload" => val r = parseBase_TypesCharacter_PayloadT(T); return r
        case "Base_Types.String_Payload" => val r = parseBase_TypesString_PayloadT(T); return r
        case "Base_Types.Bits_Payload" => val r = parseBase_TypesBits_PayloadT(T); return r
        case "util.EmptyContainer" => val r = parseutilEmptyContainerT(T); return r
        case "HandlerOnly.Sink_p_sink_PreState_Container_P" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PreState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case "HandlerOnly.Sink_p_sink_PostState_Container_P" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case "HandlerOnly.Sink_p_sink_PostState_Container_PS" => val r = parseHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case "HandlerOnly.Filter_p_flt_PreState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PreState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case "HandlerOnly.Filter_p_flt_PostState_Container_P" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case "HandlerOnly.Filter_p_flt_PostState_Container_PS" => val r = parseHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PreState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_P" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case "HandlerOnly.Ticker_p_ticker_PostState_Container_PS" => val r = parseHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case "HandlerOnly.Producer_p_producer_PreState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PreState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case "HandlerOnly.Producer_p_producer_PostState_Container_P" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case "HandlerOnly.Producer_p_producer_PostState_Container_PS" => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ => val r = parseHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
      }
    }

    def parse_artEmpty(): art.Empty = {
      val r = parse_artEmptyT(F)
      return r
    }

    def parse_artEmptyT(typeParsed: B): art.Empty = {
      if (!typeParsed) {
        parser.parseObjectType("art.Empty")
      }
      return art.Empty()
    }

    def eof(): B = {
      val r = parser.eof()
      return r
    }

  }

  def to[T](s: String, f: Parser => T): Either[T, Json.ErrorMsg] = {
    val parser = Parser(s)
    val r = f(parser)
    parser.eof()
    parser.errorOpt match {
      case Some(e) => return Either.Right(e)
      case _ => return Either.Left(r)
    }
  }

  def fromBase_TypesBoolean_Payload(o: Base_Types.Boolean_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesBoolean_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesBoolean_Payload(s: String): Either[Base_Types.Boolean_Payload, Json.ErrorMsg] = {
    def fBase_TypesBoolean_Payload(parser: Parser): Base_Types.Boolean_Payload = {
      val r = parser.parseBase_TypesBoolean_Payload()
      return r
    }
    val r = to(s, fBase_TypesBoolean_Payload _)
    return r
  }

  def fromBase_TypesInteger_Payload(o: Base_Types.Integer_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesInteger_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesInteger_Payload(s: String): Either[Base_Types.Integer_Payload, Json.ErrorMsg] = {
    def fBase_TypesInteger_Payload(parser: Parser): Base_Types.Integer_Payload = {
      val r = parser.parseBase_TypesInteger_Payload()
      return r
    }
    val r = to(s, fBase_TypesInteger_Payload _)
    return r
  }

  def fromBase_TypesInteger_8_Payload(o: Base_Types.Integer_8_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesInteger_8_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesInteger_8_Payload(s: String): Either[Base_Types.Integer_8_Payload, Json.ErrorMsg] = {
    def fBase_TypesInteger_8_Payload(parser: Parser): Base_Types.Integer_8_Payload = {
      val r = parser.parseBase_TypesInteger_8_Payload()
      return r
    }
    val r = to(s, fBase_TypesInteger_8_Payload _)
    return r
  }

  def fromBase_TypesInteger_16_Payload(o: Base_Types.Integer_16_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesInteger_16_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesInteger_16_Payload(s: String): Either[Base_Types.Integer_16_Payload, Json.ErrorMsg] = {
    def fBase_TypesInteger_16_Payload(parser: Parser): Base_Types.Integer_16_Payload = {
      val r = parser.parseBase_TypesInteger_16_Payload()
      return r
    }
    val r = to(s, fBase_TypesInteger_16_Payload _)
    return r
  }

  def fromBase_TypesInteger_32_Payload(o: Base_Types.Integer_32_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesInteger_32_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesInteger_32_Payload(s: String): Either[Base_Types.Integer_32_Payload, Json.ErrorMsg] = {
    def fBase_TypesInteger_32_Payload(parser: Parser): Base_Types.Integer_32_Payload = {
      val r = parser.parseBase_TypesInteger_32_Payload()
      return r
    }
    val r = to(s, fBase_TypesInteger_32_Payload _)
    return r
  }

  def fromBase_TypesInteger_64_Payload(o: Base_Types.Integer_64_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesInteger_64_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesInteger_64_Payload(s: String): Either[Base_Types.Integer_64_Payload, Json.ErrorMsg] = {
    def fBase_TypesInteger_64_Payload(parser: Parser): Base_Types.Integer_64_Payload = {
      val r = parser.parseBase_TypesInteger_64_Payload()
      return r
    }
    val r = to(s, fBase_TypesInteger_64_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_8_Payload(o: Base_Types.Unsigned_8_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesUnsigned_8_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesUnsigned_8_Payload(s: String): Either[Base_Types.Unsigned_8_Payload, Json.ErrorMsg] = {
    def fBase_TypesUnsigned_8_Payload(parser: Parser): Base_Types.Unsigned_8_Payload = {
      val r = parser.parseBase_TypesUnsigned_8_Payload()
      return r
    }
    val r = to(s, fBase_TypesUnsigned_8_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_16_Payload(o: Base_Types.Unsigned_16_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesUnsigned_16_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesUnsigned_16_Payload(s: String): Either[Base_Types.Unsigned_16_Payload, Json.ErrorMsg] = {
    def fBase_TypesUnsigned_16_Payload(parser: Parser): Base_Types.Unsigned_16_Payload = {
      val r = parser.parseBase_TypesUnsigned_16_Payload()
      return r
    }
    val r = to(s, fBase_TypesUnsigned_16_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_32_Payload(o: Base_Types.Unsigned_32_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesUnsigned_32_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesUnsigned_32_Payload(s: String): Either[Base_Types.Unsigned_32_Payload, Json.ErrorMsg] = {
    def fBase_TypesUnsigned_32_Payload(parser: Parser): Base_Types.Unsigned_32_Payload = {
      val r = parser.parseBase_TypesUnsigned_32_Payload()
      return r
    }
    val r = to(s, fBase_TypesUnsigned_32_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_64_Payload(o: Base_Types.Unsigned_64_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesUnsigned_64_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesUnsigned_64_Payload(s: String): Either[Base_Types.Unsigned_64_Payload, Json.ErrorMsg] = {
    def fBase_TypesUnsigned_64_Payload(parser: Parser): Base_Types.Unsigned_64_Payload = {
      val r = parser.parseBase_TypesUnsigned_64_Payload()
      return r
    }
    val r = to(s, fBase_TypesUnsigned_64_Payload _)
    return r
  }

  def fromBase_TypesFloat_Payload(o: Base_Types.Float_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesFloat_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesFloat_Payload(s: String): Either[Base_Types.Float_Payload, Json.ErrorMsg] = {
    def fBase_TypesFloat_Payload(parser: Parser): Base_Types.Float_Payload = {
      val r = parser.parseBase_TypesFloat_Payload()
      return r
    }
    val r = to(s, fBase_TypesFloat_Payload _)
    return r
  }

  def fromBase_TypesFloat_32_Payload(o: Base_Types.Float_32_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesFloat_32_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesFloat_32_Payload(s: String): Either[Base_Types.Float_32_Payload, Json.ErrorMsg] = {
    def fBase_TypesFloat_32_Payload(parser: Parser): Base_Types.Float_32_Payload = {
      val r = parser.parseBase_TypesFloat_32_Payload()
      return r
    }
    val r = to(s, fBase_TypesFloat_32_Payload _)
    return r
  }

  def fromBase_TypesFloat_64_Payload(o: Base_Types.Float_64_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesFloat_64_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesFloat_64_Payload(s: String): Either[Base_Types.Float_64_Payload, Json.ErrorMsg] = {
    def fBase_TypesFloat_64_Payload(parser: Parser): Base_Types.Float_64_Payload = {
      val r = parser.parseBase_TypesFloat_64_Payload()
      return r
    }
    val r = to(s, fBase_TypesFloat_64_Payload _)
    return r
  }

  def fromBase_TypesCharacter_Payload(o: Base_Types.Character_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesCharacter_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesCharacter_Payload(s: String): Either[Base_Types.Character_Payload, Json.ErrorMsg] = {
    def fBase_TypesCharacter_Payload(parser: Parser): Base_Types.Character_Payload = {
      val r = parser.parseBase_TypesCharacter_Payload()
      return r
    }
    val r = to(s, fBase_TypesCharacter_Payload _)
    return r
  }

  def fromBase_TypesString_Payload(o: Base_Types.String_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesString_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesString_Payload(s: String): Either[Base_Types.String_Payload, Json.ErrorMsg] = {
    def fBase_TypesString_Payload(parser: Parser): Base_Types.String_Payload = {
      val r = parser.parseBase_TypesString_Payload()
      return r
    }
    val r = to(s, fBase_TypesString_Payload _)
    return r
  }

  def fromBase_TypesBits_Payload(o: Base_Types.Bits_Payload, isCompact: B): String = {
    val st = Printer.printBase_TypesBits_Payload(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toBase_TypesBits_Payload(s: String): Either[Base_Types.Bits_Payload, Json.ErrorMsg] = {
    def fBase_TypesBits_Payload(parser: Parser): Base_Types.Bits_Payload = {
      val r = parser.parseBase_TypesBits_Payload()
      return r
    }
    val r = to(s, fBase_TypesBits_Payload _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container(o: HandlerOnly.Producer_p_producer_PreState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PreState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container(s: String): Either[HandlerOnly.Producer_p_producer_PreState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container(parser: Parser): HandlerOnly.Producer_p_producer_PreState_Container = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PreState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PreState_Container _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container_P(o: HandlerOnly.Producer_p_producer_PreState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PreState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container_P(s: String): Either[HandlerOnly.Producer_p_producer_PreState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container_P(parser: Parser): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PreState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container_PS(o: HandlerOnly.Producer_p_producer_PreState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container_PS(s: String): Either[HandlerOnly.Producer_p_producer_PreState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container_PS(parser: Parser): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PreState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container(o: HandlerOnly.Producer_p_producer_PostState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PostState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container(s: String): Either[HandlerOnly.Producer_p_producer_PostState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container(parser: Parser): HandlerOnly.Producer_p_producer_PostState_Container = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PostState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PostState_Container _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container_P(o: HandlerOnly.Producer_p_producer_PostState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PostState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container_P(s: String): Either[HandlerOnly.Producer_p_producer_PostState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container_P(parser: Parser): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PostState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container_PS(o: HandlerOnly.Producer_p_producer_PostState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container_PS(s: String): Either[HandlerOnly.Producer_p_producer_PostState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container_PS(parser: Parser): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      val r = parser.parseHandlerOnlyProducer_p_producer_PostState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyProducer_p_producer_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container(o: HandlerOnly.Filter_p_flt_PreState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PreState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container(s: String): Either[HandlerOnly.Filter_p_flt_PreState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container(parser: Parser): HandlerOnly.Filter_p_flt_PreState_Container = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PreState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PreState_Container _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container_P(o: HandlerOnly.Filter_p_flt_PreState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PreState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container_P(s: String): Either[HandlerOnly.Filter_p_flt_PreState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container_P(parser: Parser): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PreState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container_PS(o: HandlerOnly.Filter_p_flt_PreState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container_PS(s: String): Either[HandlerOnly.Filter_p_flt_PreState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container_PS(parser: Parser): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PreState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container(o: HandlerOnly.Filter_p_flt_PostState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PostState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container(s: String): Either[HandlerOnly.Filter_p_flt_PostState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container(parser: Parser): HandlerOnly.Filter_p_flt_PostState_Container = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PostState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PostState_Container _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container_P(o: HandlerOnly.Filter_p_flt_PostState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PostState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container_P(s: String): Either[HandlerOnly.Filter_p_flt_PostState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container_P(parser: Parser): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PostState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container_PS(o: HandlerOnly.Filter_p_flt_PostState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container_PS(s: String): Either[HandlerOnly.Filter_p_flt_PostState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container_PS(parser: Parser): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      val r = parser.parseHandlerOnlyFilter_p_flt_PostState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyFilter_p_flt_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container(o: HandlerOnly.Sink_p_sink_PreState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PreState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PreState_Container(s: String): Either[HandlerOnly.Sink_p_sink_PreState_Container, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container(parser: Parser): HandlerOnly.Sink_p_sink_PreState_Container = {
      val r = parser.parseHandlerOnlySink_p_sink_PreState_Container()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PreState_Container _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container_P(o: HandlerOnly.Sink_p_sink_PreState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PreState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PreState_Container_P(s: String): Either[HandlerOnly.Sink_p_sink_PreState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container_P(parser: Parser): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      val r = parser.parseHandlerOnlySink_p_sink_PreState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container_PS(o: HandlerOnly.Sink_p_sink_PreState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PreState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PreState_Container_PS(s: String): Either[HandlerOnly.Sink_p_sink_PreState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container_PS(parser: Parser): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      val r = parser.parseHandlerOnlySink_p_sink_PreState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container(o: HandlerOnly.Sink_p_sink_PostState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PostState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PostState_Container(s: String): Either[HandlerOnly.Sink_p_sink_PostState_Container, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container(parser: Parser): HandlerOnly.Sink_p_sink_PostState_Container = {
      val r = parser.parseHandlerOnlySink_p_sink_PostState_Container()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PostState_Container _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container_P(o: HandlerOnly.Sink_p_sink_PostState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PostState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PostState_Container_P(s: String): Either[HandlerOnly.Sink_p_sink_PostState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container_P(parser: Parser): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      val r = parser.parseHandlerOnlySink_p_sink_PostState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container_PS(o: HandlerOnly.Sink_p_sink_PostState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlySink_p_sink_PostState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlySink_p_sink_PostState_Container_PS(s: String): Either[HandlerOnly.Sink_p_sink_PostState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container_PS(parser: Parser): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      val r = parser.parseHandlerOnlySink_p_sink_PostState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlySink_p_sink_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container(o: HandlerOnly.Ticker_p_ticker_PreState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PreState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container(s: String): Either[HandlerOnly.Ticker_p_ticker_PreState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container(parser: Parser): HandlerOnly.Ticker_p_ticker_PreState_Container = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PreState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PreState_Container _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container_P(o: HandlerOnly.Ticker_p_ticker_PreState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container_P(s: String): Either[HandlerOnly.Ticker_p_ticker_PreState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container_P(parser: Parser): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PreState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container_PS(s: String): Either[HandlerOnly.Ticker_p_ticker_PreState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container_PS(parser: Parser): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PreState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container(o: HandlerOnly.Ticker_p_ticker_PostState_Container, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PostState_Container(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container(s: String): Either[HandlerOnly.Ticker_p_ticker_PostState_Container, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container(parser: Parser): HandlerOnly.Ticker_p_ticker_PostState_Container = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PostState_Container()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PostState_Container _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container_P(o: HandlerOnly.Ticker_p_ticker_PostState_Container_P, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container_P(s: String): Either[HandlerOnly.Ticker_p_ticker_PostState_Container_P, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container_P(parser: Parser): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PostState_Container_P()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS, isCompact: B): String = {
    val st = Printer.printHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container_PS(s: String): Either[HandlerOnly.Ticker_p_ticker_PostState_Container_PS, Json.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container_PS(parser: Parser): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      val r = parser.parseHandlerOnlyTicker_p_ticker_PostState_Container_PS()
      return r
    }
    val r = to(s, fHandlerOnlyTicker_p_ticker_PostState_Container_PS _)
    return r
  }

  def fromutilContainer(o: util.Container, isCompact: B): String = {
    val st = Printer.printutilContainer(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toutilContainer(s: String): Either[util.Container, Json.ErrorMsg] = {
    def futilContainer(parser: Parser): util.Container = {
      val r = parser.parseutilContainer()
      return r
    }
    val r = to(s, futilContainer _)
    return r
  }

  def fromutilEmptyContainer(o: util.EmptyContainer, isCompact: B): String = {
    val st = Printer.printutilEmptyContainer(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def toutilEmptyContainer(s: String): Either[util.EmptyContainer, Json.ErrorMsg] = {
    def futilEmptyContainer(parser: Parser): util.EmptyContainer = {
      val r = parser.parseutilEmptyContainer()
      return r
    }
    val r = to(s, futilEmptyContainer _)
    return r
  }

  def from_artDataContent(o: art.DataContent, isCompact: B): String = {
    val st = Printer.print_artDataContent(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def to_artDataContent(s: String): Either[art.DataContent, Json.ErrorMsg] = {
    def f_artDataContent(parser: Parser): art.DataContent = {
      val r = parser.parse_artDataContent()
      return r
    }
    val r = to(s, f_artDataContent _)
    return r
  }

  def from_artEmpty(o: art.Empty, isCompact: B): String = {
    val st = Printer.print_artEmpty(o)
    if (isCompact) {
      return st.renderCompact
    } else {
      return st.render
    }
  }

  def to_artEmpty(s: String): Either[art.Empty, Json.ErrorMsg] = {
    def f_artEmpty(parser: Parser): art.Empty = {
      val r = parser.parse_artEmpty()
      return r
    }
    val r = to(s, f_artEmpty _)
    return r
  }

}