// #Sireum
// @formatter:off

// This file is auto-generated from Base_Types.scala, Producer_p_producer_Containers.scala, Filter_p_flt_Containers.scala, Sink_p_sink_Containers.scala, Ticker_p_ticker_Containers.scala, ObservationKind.scala, Container.scala, DataContent.scala, Aux_Types.scala

package handler_only__JVM

import org.sireum._

object MsgPack {

  object Constants {

    val Base_TypesBoolean_Payload: Z = -32

    val Base_TypesInteger_Payload: Z = -31

    val Base_TypesInteger_8_Payload: Z = -30

    val Base_TypesInteger_16_Payload: Z = -29

    val Base_TypesInteger_32_Payload: Z = -28

    val Base_TypesInteger_64_Payload: Z = -27

    val Base_TypesUnsigned_8_Payload: Z = -26

    val Base_TypesUnsigned_16_Payload: Z = -25

    val Base_TypesUnsigned_32_Payload: Z = -24

    val Base_TypesUnsigned_64_Payload: Z = -23

    val Base_TypesFloat_Payload: Z = -22

    val Base_TypesFloat_32_Payload: Z = -21

    val Base_TypesFloat_64_Payload: Z = -20

    val Base_TypesCharacter_Payload: Z = -19

    val Base_TypesString_Payload: Z = -18

    val Base_TypesBits_Payload: Z = -17

    val HandlerOnlyProducer_p_producer_PreState_Container_P: Z = -16

    val HandlerOnlyProducer_p_producer_PreState_Container_PS: Z = -15

    val HandlerOnlyProducer_p_producer_PostState_Container_P: Z = -14

    val HandlerOnlyProducer_p_producer_PostState_Container_PS: Z = -13

    val HandlerOnlyFilter_p_flt_PreState_Container_P: Z = -12

    val HandlerOnlyFilter_p_flt_PreState_Container_PS: Z = -11

    val HandlerOnlyFilter_p_flt_PostState_Container_P: Z = -10

    val HandlerOnlyFilter_p_flt_PostState_Container_PS: Z = -9

    val HandlerOnlySink_p_sink_PreState_Container_P: Z = -8

    val HandlerOnlySink_p_sink_PreState_Container_PS: Z = -7

    val HandlerOnlySink_p_sink_PostState_Container_P: Z = -6

    val HandlerOnlySink_p_sink_PostState_Container_PS: Z = -5

    val HandlerOnlyTicker_p_ticker_PreState_Container_P: Z = -4

    val HandlerOnlyTicker_p_ticker_PreState_Container_PS: Z = -3

    val HandlerOnlyTicker_p_ticker_PostState_Container_P: Z = -2

    val HandlerOnlyTicker_p_ticker_PostState_Container_PS: Z = -1

    val utilEmptyContainer: Z = 0

    val _artEmpty: Z = 1

  }

  object Writer {

    @record class Default(val writer: MessagePack.Writer.Impl) extends Writer

  }

  @msig trait Writer {

    def writer: MessagePack.Writer

    def writeBase_TypesBoolean_Payload(o: Base_Types.Boolean_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesBoolean_Payload)
      writer.writeB(o.value)
    }

    def writeBase_TypesInteger_Payload(o: Base_Types.Integer_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesInteger_Payload)
      writer.writeZ(o.value)
    }

    def writeBase_TypesInteger_8_Payload(o: Base_Types.Integer_8_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesInteger_8_Payload)
      writer.writeS8(o.value)
    }

    def writeBase_TypesInteger_16_Payload(o: Base_Types.Integer_16_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesInteger_16_Payload)
      writer.writeS16(o.value)
    }

    def writeBase_TypesInteger_32_Payload(o: Base_Types.Integer_32_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesInteger_32_Payload)
      writer.writeS32(o.value)
    }

    def writeBase_TypesInteger_64_Payload(o: Base_Types.Integer_64_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesInteger_64_Payload)
      writer.writeS64(o.value)
    }

    def writeBase_TypesUnsigned_8_Payload(o: Base_Types.Unsigned_8_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesUnsigned_8_Payload)
      writer.writeU8(o.value)
    }

    def writeBase_TypesUnsigned_16_Payload(o: Base_Types.Unsigned_16_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesUnsigned_16_Payload)
      writer.writeU16(o.value)
    }

    def writeBase_TypesUnsigned_32_Payload(o: Base_Types.Unsigned_32_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesUnsigned_32_Payload)
      writer.writeU32(o.value)
    }

    def writeBase_TypesUnsigned_64_Payload(o: Base_Types.Unsigned_64_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesUnsigned_64_Payload)
      writer.writeU64(o.value)
    }

    def writeBase_TypesFloat_Payload(o: Base_Types.Float_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesFloat_Payload)
      writer.writeR(o.value)
    }

    def writeBase_TypesFloat_32_Payload(o: Base_Types.Float_32_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesFloat_32_Payload)
      writer.writeF32(o.value)
    }

    def writeBase_TypesFloat_64_Payload(o: Base_Types.Float_64_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesFloat_64_Payload)
      writer.writeF64(o.value)
    }

    def writeBase_TypesCharacter_Payload(o: Base_Types.Character_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesCharacter_Payload)
      writer.writeC(o.value)
    }

    def writeBase_TypesString_Payload(o: Base_Types.String_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesString_Payload)
      writer.writeString(o.value)
    }

    def writeBase_TypesBits_Payload(o: Base_Types.Bits_Payload): Unit = {
      writer.writeZ(Constants.Base_TypesBits_Payload)
      writer.writeISZ(o.value, writer.writeB _)
    }

    def writeHandlerOnlyProducer_p_producer_PreState_Container(o: HandlerOnly.Producer_p_producer_PreState_Container): Unit = {
      o match {
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => writeHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => writeHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
      }
    }

    def writeHandlerOnlyProducer_p_producer_PreState_Container_P(o: HandlerOnly.Producer_p_producer_PreState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyProducer_p_producer_PreState_Container_P)
    }

    def writeHandlerOnlyProducer_p_producer_PreState_Container_PS(o: HandlerOnly.Producer_p_producer_PreState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyProducer_p_producer_PreState_Container_PS)
    }

    def writeHandlerOnlyProducer_p_producer_PostState_Container(o: HandlerOnly.Producer_p_producer_PostState_Container): Unit = {
      o match {
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => writeHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => writeHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    def writeHandlerOnlyProducer_p_producer_PostState_Container_P(o: HandlerOnly.Producer_p_producer_PostState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyProducer_p_producer_PostState_Container_P)
      writer.writeOption(o.api_a, writer.writeS32 _)
      writer.writeOption(o.api_b, writer.writeS32 _)
    }

    def writeHandlerOnlyProducer_p_producer_PostState_Container_PS(o: HandlerOnly.Producer_p_producer_PostState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyProducer_p_producer_PostState_Container_PS)
      writer.writeOption(o.api_a, writer.writeS32 _)
      writer.writeOption(o.api_b, writer.writeS32 _)
    }

    def writeHandlerOnlyFilter_p_flt_PreState_Container(o: HandlerOnly.Filter_p_flt_PreState_Container): Unit = {
      o match {
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => writeHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => writeHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
      }
    }

    def writeHandlerOnlyFilter_p_flt_PreState_Container_P(o: HandlerOnly.Filter_p_flt_PreState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyFilter_p_flt_PreState_Container_P)
      writer.writeOption(o.api_a, writer.writeS32 _)
      writer.writeOption(o.api_b, writer.writeS32 _)
    }

    def writeHandlerOnlyFilter_p_flt_PreState_Container_PS(o: HandlerOnly.Filter_p_flt_PreState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyFilter_p_flt_PreState_Container_PS)
      writer.writeS32(o.In_lastA)
      writer.writeOption(o.api_a, writer.writeS32 _)
      writer.writeOption(o.api_b, writer.writeS32 _)
    }

    def writeHandlerOnlyFilter_p_flt_PostState_Container(o: HandlerOnly.Filter_p_flt_PostState_Container): Unit = {
      o match {
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => writeHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => writeHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
      }
    }

    def writeHandlerOnlyFilter_p_flt_PostState_Container_P(o: HandlerOnly.Filter_p_flt_PostState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyFilter_p_flt_PostState_Container_P)
      writer.writeOption(o.api_result, writer.writeS32 _)
    }

    def writeHandlerOnlyFilter_p_flt_PostState_Container_PS(o: HandlerOnly.Filter_p_flt_PostState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyFilter_p_flt_PostState_Container_PS)
      writer.writeS32(o.lastA)
      writer.writeOption(o.api_result, writer.writeS32 _)
    }

    def writeHandlerOnlySink_p_sink_PreState_Container(o: HandlerOnly.Sink_p_sink_PreState_Container): Unit = {
      o match {
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => writeHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => writeHandlerOnlySink_p_sink_PreState_Container_PS(o)
      }
    }

    def writeHandlerOnlySink_p_sink_PreState_Container_P(o: HandlerOnly.Sink_p_sink_PreState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlySink_p_sink_PreState_Container_P)
      writer.writeOption(o.api_inp, writer.writeS32 _)
    }

    def writeHandlerOnlySink_p_sink_PreState_Container_PS(o: HandlerOnly.Sink_p_sink_PreState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlySink_p_sink_PreState_Container_PS)
      writer.writeOption(o.api_inp, writer.writeS32 _)
    }

    def writeHandlerOnlySink_p_sink_PostState_Container(o: HandlerOnly.Sink_p_sink_PostState_Container): Unit = {
      o match {
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => writeHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => writeHandlerOnlySink_p_sink_PostState_Container_PS(o)
      }
    }

    def writeHandlerOnlySink_p_sink_PostState_Container_P(o: HandlerOnly.Sink_p_sink_PostState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlySink_p_sink_PostState_Container_P)
    }

    def writeHandlerOnlySink_p_sink_PostState_Container_PS(o: HandlerOnly.Sink_p_sink_PostState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlySink_p_sink_PostState_Container_PS)
    }

    def writeHandlerOnlyTicker_p_ticker_PreState_Container(o: HandlerOnly.Ticker_p_ticker_PreState_Container): Unit = {
      o match {
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => writeHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => writeHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
      }
    }

    def writeHandlerOnlyTicker_p_ticker_PreState_Container_P(o: HandlerOnly.Ticker_p_ticker_PreState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyTicker_p_ticker_PreState_Container_P)
    }

    def writeHandlerOnlyTicker_p_ticker_PreState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyTicker_p_ticker_PreState_Container_PS)
    }

    def writeHandlerOnlyTicker_p_ticker_PostState_Container(o: HandlerOnly.Ticker_p_ticker_PostState_Container): Unit = {
      o match {
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => writeHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => writeHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
      }
    }

    def writeHandlerOnlyTicker_p_ticker_PostState_Container_P(o: HandlerOnly.Ticker_p_ticker_PostState_Container_P): Unit = {
      writer.writeZ(Constants.HandlerOnlyTicker_p_ticker_PostState_Container_P)
    }

    def writeHandlerOnlyTicker_p_ticker_PostState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS): Unit = {
      writer.writeZ(Constants.HandlerOnlyTicker_p_ticker_PostState_Container_PS)
    }

    def writeruntimemonitorObservationKindType(o: runtimemonitor.ObservationKind.Type): Unit = {
      writer.writeZ(o.ordinal)
    }

    def writeutilContainer(o: util.Container): Unit = {
      o match {
        case o: util.EmptyContainer => writeutilEmptyContainer(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => writeHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => writeHandlerOnlySink_p_sink_PreState_Container_PS(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => writeHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => writeHandlerOnlySink_p_sink_PostState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => writeHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => writeHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => writeHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => writeHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => writeHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => writeHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => writeHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => writeHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => writeHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => writeHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => writeHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => writeHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    def writeutilEmptyContainer(o: util.EmptyContainer): Unit = {
      writer.writeZ(Constants.utilEmptyContainer)
    }

    def write_artDataContent(o: art.DataContent): Unit = {
      o match {
        case o: art.Empty => write_artEmpty(o)
        case o: Base_Types.Boolean_Payload => writeBase_TypesBoolean_Payload(o)
        case o: Base_Types.Integer_Payload => writeBase_TypesInteger_Payload(o)
        case o: Base_Types.Integer_8_Payload => writeBase_TypesInteger_8_Payload(o)
        case o: Base_Types.Integer_16_Payload => writeBase_TypesInteger_16_Payload(o)
        case o: Base_Types.Integer_32_Payload => writeBase_TypesInteger_32_Payload(o)
        case o: Base_Types.Integer_64_Payload => writeBase_TypesInteger_64_Payload(o)
        case o: Base_Types.Unsigned_8_Payload => writeBase_TypesUnsigned_8_Payload(o)
        case o: Base_Types.Unsigned_16_Payload => writeBase_TypesUnsigned_16_Payload(o)
        case o: Base_Types.Unsigned_32_Payload => writeBase_TypesUnsigned_32_Payload(o)
        case o: Base_Types.Unsigned_64_Payload => writeBase_TypesUnsigned_64_Payload(o)
        case o: Base_Types.Float_Payload => writeBase_TypesFloat_Payload(o)
        case o: Base_Types.Float_32_Payload => writeBase_TypesFloat_32_Payload(o)
        case o: Base_Types.Float_64_Payload => writeBase_TypesFloat_64_Payload(o)
        case o: Base_Types.Character_Payload => writeBase_TypesCharacter_Payload(o)
        case o: Base_Types.String_Payload => writeBase_TypesString_Payload(o)
        case o: Base_Types.Bits_Payload => writeBase_TypesBits_Payload(o)
        case o: util.EmptyContainer => writeutilEmptyContainer(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_P => writeHandlerOnlySink_p_sink_PreState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PreState_Container_PS => writeHandlerOnlySink_p_sink_PreState_Container_PS(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_P => writeHandlerOnlySink_p_sink_PostState_Container_P(o)
        case o: HandlerOnly.Sink_p_sink_PostState_Container_PS => writeHandlerOnlySink_p_sink_PostState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_P => writeHandlerOnlyFilter_p_flt_PreState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PreState_Container_PS => writeHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_P => writeHandlerOnlyFilter_p_flt_PostState_Container_P(o)
        case o: HandlerOnly.Filter_p_flt_PostState_Container_PS => writeHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_P => writeHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS => writeHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_P => writeHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
        case o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS => writeHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_P => writeHandlerOnlyProducer_p_producer_PreState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PreState_Container_PS => writeHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_P => writeHandlerOnlyProducer_p_producer_PostState_Container_P(o)
        case o: HandlerOnly.Producer_p_producer_PostState_Container_PS => writeHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
      }
    }

    def write_artEmpty(o: art.Empty): Unit = {
      writer.writeZ(Constants._artEmpty)
    }

    def result: ISZ[U8] = {
      return writer.result
    }

  }

  object Reader {

    @record class Default(val reader: MessagePack.Reader.Impl) extends Reader {
      def errorOpt: Option[MessagePack.ErrorMsg] = {
        return reader.errorOpt
      }
    }

  }

  @msig trait Reader {

    def reader: MessagePack.Reader

    def readBase_TypesBoolean_Payload(): Base_Types.Boolean_Payload = {
      val r = readBase_TypesBoolean_PayloadT(F)
      return r
    }

    def readBase_TypesBoolean_PayloadT(typeParsed: B): Base_Types.Boolean_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesBoolean_Payload)
      }
      val value = reader.readB()
      return Base_Types.Boolean_Payload(value)
    }

    def readBase_TypesInteger_Payload(): Base_Types.Integer_Payload = {
      val r = readBase_TypesInteger_PayloadT(F)
      return r
    }

    def readBase_TypesInteger_PayloadT(typeParsed: B): Base_Types.Integer_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesInteger_Payload)
      }
      val value = reader.readZ()
      return Base_Types.Integer_Payload(value)
    }

    def readBase_TypesInteger_8_Payload(): Base_Types.Integer_8_Payload = {
      val r = readBase_TypesInteger_8_PayloadT(F)
      return r
    }

    def readBase_TypesInteger_8_PayloadT(typeParsed: B): Base_Types.Integer_8_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesInteger_8_Payload)
      }
      val value = reader.readS8()
      return Base_Types.Integer_8_Payload(value)
    }

    def readBase_TypesInteger_16_Payload(): Base_Types.Integer_16_Payload = {
      val r = readBase_TypesInteger_16_PayloadT(F)
      return r
    }

    def readBase_TypesInteger_16_PayloadT(typeParsed: B): Base_Types.Integer_16_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesInteger_16_Payload)
      }
      val value = reader.readS16()
      return Base_Types.Integer_16_Payload(value)
    }

    def readBase_TypesInteger_32_Payload(): Base_Types.Integer_32_Payload = {
      val r = readBase_TypesInteger_32_PayloadT(F)
      return r
    }

    def readBase_TypesInteger_32_PayloadT(typeParsed: B): Base_Types.Integer_32_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesInteger_32_Payload)
      }
      val value = reader.readS32()
      return Base_Types.Integer_32_Payload(value)
    }

    def readBase_TypesInteger_64_Payload(): Base_Types.Integer_64_Payload = {
      val r = readBase_TypesInteger_64_PayloadT(F)
      return r
    }

    def readBase_TypesInteger_64_PayloadT(typeParsed: B): Base_Types.Integer_64_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesInteger_64_Payload)
      }
      val value = reader.readS64()
      return Base_Types.Integer_64_Payload(value)
    }

    def readBase_TypesUnsigned_8_Payload(): Base_Types.Unsigned_8_Payload = {
      val r = readBase_TypesUnsigned_8_PayloadT(F)
      return r
    }

    def readBase_TypesUnsigned_8_PayloadT(typeParsed: B): Base_Types.Unsigned_8_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesUnsigned_8_Payload)
      }
      val value = reader.readU8()
      return Base_Types.Unsigned_8_Payload(value)
    }

    def readBase_TypesUnsigned_16_Payload(): Base_Types.Unsigned_16_Payload = {
      val r = readBase_TypesUnsigned_16_PayloadT(F)
      return r
    }

    def readBase_TypesUnsigned_16_PayloadT(typeParsed: B): Base_Types.Unsigned_16_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesUnsigned_16_Payload)
      }
      val value = reader.readU16()
      return Base_Types.Unsigned_16_Payload(value)
    }

    def readBase_TypesUnsigned_32_Payload(): Base_Types.Unsigned_32_Payload = {
      val r = readBase_TypesUnsigned_32_PayloadT(F)
      return r
    }

    def readBase_TypesUnsigned_32_PayloadT(typeParsed: B): Base_Types.Unsigned_32_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesUnsigned_32_Payload)
      }
      val value = reader.readU32()
      return Base_Types.Unsigned_32_Payload(value)
    }

    def readBase_TypesUnsigned_64_Payload(): Base_Types.Unsigned_64_Payload = {
      val r = readBase_TypesUnsigned_64_PayloadT(F)
      return r
    }

    def readBase_TypesUnsigned_64_PayloadT(typeParsed: B): Base_Types.Unsigned_64_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesUnsigned_64_Payload)
      }
      val value = reader.readU64()
      return Base_Types.Unsigned_64_Payload(value)
    }

    def readBase_TypesFloat_Payload(): Base_Types.Float_Payload = {
      val r = readBase_TypesFloat_PayloadT(F)
      return r
    }

    def readBase_TypesFloat_PayloadT(typeParsed: B): Base_Types.Float_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesFloat_Payload)
      }
      val value = reader.readR()
      return Base_Types.Float_Payload(value)
    }

    def readBase_TypesFloat_32_Payload(): Base_Types.Float_32_Payload = {
      val r = readBase_TypesFloat_32_PayloadT(F)
      return r
    }

    def readBase_TypesFloat_32_PayloadT(typeParsed: B): Base_Types.Float_32_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesFloat_32_Payload)
      }
      val value = reader.readF32()
      return Base_Types.Float_32_Payload(value)
    }

    def readBase_TypesFloat_64_Payload(): Base_Types.Float_64_Payload = {
      val r = readBase_TypesFloat_64_PayloadT(F)
      return r
    }

    def readBase_TypesFloat_64_PayloadT(typeParsed: B): Base_Types.Float_64_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesFloat_64_Payload)
      }
      val value = reader.readF64()
      return Base_Types.Float_64_Payload(value)
    }

    def readBase_TypesCharacter_Payload(): Base_Types.Character_Payload = {
      val r = readBase_TypesCharacter_PayloadT(F)
      return r
    }

    def readBase_TypesCharacter_PayloadT(typeParsed: B): Base_Types.Character_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesCharacter_Payload)
      }
      val value = reader.readC()
      return Base_Types.Character_Payload(value)
    }

    def readBase_TypesString_Payload(): Base_Types.String_Payload = {
      val r = readBase_TypesString_PayloadT(F)
      return r
    }

    def readBase_TypesString_PayloadT(typeParsed: B): Base_Types.String_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesString_Payload)
      }
      val value = reader.readString()
      return Base_Types.String_Payload(value)
    }

    def readBase_TypesBits_Payload(): Base_Types.Bits_Payload = {
      val r = readBase_TypesBits_PayloadT(F)
      return r
    }

    def readBase_TypesBits_PayloadT(typeParsed: B): Base_Types.Bits_Payload = {
      if (!typeParsed) {
        reader.expectZ(Constants.Base_TypesBits_Payload)
      }
      val value = reader.readISZ(reader.readB _)
      return Base_Types.Bits_Payload(value)
    }

    def readHandlerOnlyProducer_p_producer_PreState_Container(): HandlerOnly.Producer_p_producer_PreState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_P => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Producer_p_producer_PreState_Container.")
          val r = readHandlerOnlyProducer_p_producer_PreState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyProducer_p_producer_PreState_Container_P(): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      val r = readHandlerOnlyProducer_p_producer_PreState_Container_PT(F)
      return r
    }

    def readHandlerOnlyProducer_p_producer_PreState_Container_PT(typeParsed: B): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyProducer_p_producer_PreState_Container_P)
      }
      return HandlerOnly.Producer_p_producer_PreState_Container_P()
    }

    def readHandlerOnlyProducer_p_producer_PreState_Container_PS(): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      val r = readHandlerOnlyProducer_p_producer_PreState_Container_PST(F)
      return r
    }

    def readHandlerOnlyProducer_p_producer_PreState_Container_PST(typeParsed: B): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyProducer_p_producer_PreState_Container_PS)
      }
      return HandlerOnly.Producer_p_producer_PreState_Container_PS()
    }

    def readHandlerOnlyProducer_p_producer_PostState_Container(): HandlerOnly.Producer_p_producer_PostState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_P => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Producer_p_producer_PostState_Container.")
          val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyProducer_p_producer_PostState_Container_P(): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      val r = readHandlerOnlyProducer_p_producer_PostState_Container_PT(F)
      return r
    }

    def readHandlerOnlyProducer_p_producer_PostState_Container_PT(typeParsed: B): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyProducer_p_producer_PostState_Container_P)
      }
      val api_a = reader.readOption(reader.readS32 _)
      val api_b = reader.readOption(reader.readS32 _)
      return HandlerOnly.Producer_p_producer_PostState_Container_P(api_a, api_b)
    }

    def readHandlerOnlyProducer_p_producer_PostState_Container_PS(): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(F)
      return r
    }

    def readHandlerOnlyProducer_p_producer_PostState_Container_PST(typeParsed: B): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyProducer_p_producer_PostState_Container_PS)
      }
      val api_a = reader.readOption(reader.readS32 _)
      val api_b = reader.readOption(reader.readS32 _)
      return HandlerOnly.Producer_p_producer_PostState_Container_PS(api_a, api_b)
    }

    def readHandlerOnlyFilter_p_flt_PreState_Container(): HandlerOnly.Filter_p_flt_PreState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_P => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Filter_p_flt_PreState_Container.")
          val r = readHandlerOnlyFilter_p_flt_PreState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyFilter_p_flt_PreState_Container_P(): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      val r = readHandlerOnlyFilter_p_flt_PreState_Container_PT(F)
      return r
    }

    def readHandlerOnlyFilter_p_flt_PreState_Container_PT(typeParsed: B): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyFilter_p_flt_PreState_Container_P)
      }
      val api_a = reader.readOption(reader.readS32 _)
      val api_b = reader.readOption(reader.readS32 _)
      return HandlerOnly.Filter_p_flt_PreState_Container_P(api_a, api_b)
    }

    def readHandlerOnlyFilter_p_flt_PreState_Container_PS(): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      val r = readHandlerOnlyFilter_p_flt_PreState_Container_PST(F)
      return r
    }

    def readHandlerOnlyFilter_p_flt_PreState_Container_PST(typeParsed: B): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyFilter_p_flt_PreState_Container_PS)
      }
      val In_lastA = reader.readS32()
      val api_a = reader.readOption(reader.readS32 _)
      val api_b = reader.readOption(reader.readS32 _)
      return HandlerOnly.Filter_p_flt_PreState_Container_PS(In_lastA, api_a, api_b)
    }

    def readHandlerOnlyFilter_p_flt_PostState_Container(): HandlerOnly.Filter_p_flt_PostState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_P => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Filter_p_flt_PostState_Container.")
          val r = readHandlerOnlyFilter_p_flt_PostState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyFilter_p_flt_PostState_Container_P(): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      val r = readHandlerOnlyFilter_p_flt_PostState_Container_PT(F)
      return r
    }

    def readHandlerOnlyFilter_p_flt_PostState_Container_PT(typeParsed: B): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyFilter_p_flt_PostState_Container_P)
      }
      val api_result = reader.readOption(reader.readS32 _)
      return HandlerOnly.Filter_p_flt_PostState_Container_P(api_result)
    }

    def readHandlerOnlyFilter_p_flt_PostState_Container_PS(): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      val r = readHandlerOnlyFilter_p_flt_PostState_Container_PST(F)
      return r
    }

    def readHandlerOnlyFilter_p_flt_PostState_Container_PST(typeParsed: B): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyFilter_p_flt_PostState_Container_PS)
      }
      val lastA = reader.readS32()
      val api_result = reader.readOption(reader.readS32 _)
      return HandlerOnly.Filter_p_flt_PostState_Container_PS(lastA, api_result)
    }

    def readHandlerOnlySink_p_sink_PreState_Container(): HandlerOnly.Sink_p_sink_PreState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlySink_p_sink_PreState_Container_P => val r = readHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PreState_Container_PS => val r = readHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Sink_p_sink_PreState_Container.")
          val r = readHandlerOnlySink_p_sink_PreState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlySink_p_sink_PreState_Container_P(): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      val r = readHandlerOnlySink_p_sink_PreState_Container_PT(F)
      return r
    }

    def readHandlerOnlySink_p_sink_PreState_Container_PT(typeParsed: B): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlySink_p_sink_PreState_Container_P)
      }
      val api_inp = reader.readOption(reader.readS32 _)
      return HandlerOnly.Sink_p_sink_PreState_Container_P(api_inp)
    }

    def readHandlerOnlySink_p_sink_PreState_Container_PS(): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      val r = readHandlerOnlySink_p_sink_PreState_Container_PST(F)
      return r
    }

    def readHandlerOnlySink_p_sink_PreState_Container_PST(typeParsed: B): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlySink_p_sink_PreState_Container_PS)
      }
      val api_inp = reader.readOption(reader.readS32 _)
      return HandlerOnly.Sink_p_sink_PreState_Container_PS(api_inp)
    }

    def readHandlerOnlySink_p_sink_PostState_Container(): HandlerOnly.Sink_p_sink_PostState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlySink_p_sink_PostState_Container_P => val r = readHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PostState_Container_PS => val r = readHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Sink_p_sink_PostState_Container.")
          val r = readHandlerOnlySink_p_sink_PostState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlySink_p_sink_PostState_Container_P(): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      val r = readHandlerOnlySink_p_sink_PostState_Container_PT(F)
      return r
    }

    def readHandlerOnlySink_p_sink_PostState_Container_PT(typeParsed: B): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlySink_p_sink_PostState_Container_P)
      }
      return HandlerOnly.Sink_p_sink_PostState_Container_P()
    }

    def readHandlerOnlySink_p_sink_PostState_Container_PS(): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      val r = readHandlerOnlySink_p_sink_PostState_Container_PST(F)
      return r
    }

    def readHandlerOnlySink_p_sink_PostState_Container_PST(typeParsed: B): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlySink_p_sink_PostState_Container_PS)
      }
      return HandlerOnly.Sink_p_sink_PostState_Container_PS()
    }

    def readHandlerOnlyTicker_p_ticker_PreState_Container(): HandlerOnly.Ticker_p_ticker_PreState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Ticker_p_ticker_PreState_Container.")
          val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyTicker_p_ticker_PreState_Container_P(): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PT(F)
      return r
    }

    def readHandlerOnlyTicker_p_ticker_PreState_Container_PT(typeParsed: B): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyTicker_p_ticker_PreState_Container_P)
      }
      return HandlerOnly.Ticker_p_ticker_PreState_Container_P()
    }

    def readHandlerOnlyTicker_p_ticker_PreState_Container_PS(): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PST(F)
      return r
    }

    def readHandlerOnlyTicker_p_ticker_PreState_Container_PST(typeParsed: B): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyTicker_p_ticker_PreState_Container_PS)
      }
      return HandlerOnly.Ticker_p_ticker_PreState_Container_PS()
    }

    def readHandlerOnlyTicker_p_ticker_PostState_Container(): HandlerOnly.Ticker_p_ticker_PostState_Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of HandlerOnly.Ticker_p_ticker_PostState_Container.")
          val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PST(T)
          return r
      }
    }

    def readHandlerOnlyTicker_p_ticker_PostState_Container_P(): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PT(F)
      return r
    }

    def readHandlerOnlyTicker_p_ticker_PostState_Container_PT(typeParsed: B): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyTicker_p_ticker_PostState_Container_P)
      }
      return HandlerOnly.Ticker_p_ticker_PostState_Container_P()
    }

    def readHandlerOnlyTicker_p_ticker_PostState_Container_PS(): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PST(F)
      return r
    }

    def readHandlerOnlyTicker_p_ticker_PostState_Container_PST(typeParsed: B): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      if (!typeParsed) {
        reader.expectZ(Constants.HandlerOnlyTicker_p_ticker_PostState_Container_PS)
      }
      return HandlerOnly.Ticker_p_ticker_PostState_Container_PS()
    }

    def readruntimemonitorObservationKindType(): runtimemonitor.ObservationKind.Type = {
      val r = reader.readZ()
      return runtimemonitor.ObservationKind.byOrdinal(r).get
    }

    def readutilContainer(): util.Container = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants.utilEmptyContainer => val r = readutilEmptyContainerT(T); return r
        case Constants.HandlerOnlySink_p_sink_PreState_Container_P => val r = readHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PreState_Container_PS => val r = readHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case Constants.HandlerOnlySink_p_sink_PostState_Container_P => val r = readHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PostState_Container_PS => val r = readHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_P => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_P => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_P => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_P => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of util.Container.")
          val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T)
          return r
      }
    }

    def readutilEmptyContainer(): util.EmptyContainer = {
      val r = readutilEmptyContainerT(F)
      return r
    }

    def readutilEmptyContainerT(typeParsed: B): util.EmptyContainer = {
      if (!typeParsed) {
        reader.expectZ(Constants.utilEmptyContainer)
      }
      return util.EmptyContainer()
    }

    def read_artDataContent(): art.DataContent = {
      val i = reader.curr
      val t = reader.readZ()
      t match {
        case Constants._artEmpty => val r = read_artEmptyT(T); return r
        case Constants.Base_TypesBoolean_Payload => val r = readBase_TypesBoolean_PayloadT(T); return r
        case Constants.Base_TypesInteger_Payload => val r = readBase_TypesInteger_PayloadT(T); return r
        case Constants.Base_TypesInteger_8_Payload => val r = readBase_TypesInteger_8_PayloadT(T); return r
        case Constants.Base_TypesInteger_16_Payload => val r = readBase_TypesInteger_16_PayloadT(T); return r
        case Constants.Base_TypesInteger_32_Payload => val r = readBase_TypesInteger_32_PayloadT(T); return r
        case Constants.Base_TypesInteger_64_Payload => val r = readBase_TypesInteger_64_PayloadT(T); return r
        case Constants.Base_TypesUnsigned_8_Payload => val r = readBase_TypesUnsigned_8_PayloadT(T); return r
        case Constants.Base_TypesUnsigned_16_Payload => val r = readBase_TypesUnsigned_16_PayloadT(T); return r
        case Constants.Base_TypesUnsigned_32_Payload => val r = readBase_TypesUnsigned_32_PayloadT(T); return r
        case Constants.Base_TypesUnsigned_64_Payload => val r = readBase_TypesUnsigned_64_PayloadT(T); return r
        case Constants.Base_TypesFloat_Payload => val r = readBase_TypesFloat_PayloadT(T); return r
        case Constants.Base_TypesFloat_32_Payload => val r = readBase_TypesFloat_32_PayloadT(T); return r
        case Constants.Base_TypesFloat_64_Payload => val r = readBase_TypesFloat_64_PayloadT(T); return r
        case Constants.Base_TypesCharacter_Payload => val r = readBase_TypesCharacter_PayloadT(T); return r
        case Constants.Base_TypesString_Payload => val r = readBase_TypesString_PayloadT(T); return r
        case Constants.Base_TypesBits_Payload => val r = readBase_TypesBits_PayloadT(T); return r
        case Constants.utilEmptyContainer => val r = readutilEmptyContainerT(T); return r
        case Constants.HandlerOnlySink_p_sink_PreState_Container_P => val r = readHandlerOnlySink_p_sink_PreState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PreState_Container_PS => val r = readHandlerOnlySink_p_sink_PreState_Container_PST(T); return r
        case Constants.HandlerOnlySink_p_sink_PostState_Container_P => val r = readHandlerOnlySink_p_sink_PostState_Container_PT(T); return r
        case Constants.HandlerOnlySink_p_sink_PostState_Container_PS => val r = readHandlerOnlySink_p_sink_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_P => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PreState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_P => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyFilter_p_flt_PostState_Container_PS => val r = readHandlerOnlyFilter_p_flt_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PreState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_P => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyTicker_p_ticker_PostState_Container_PS => val r = readHandlerOnlyTicker_p_ticker_PostState_Container_PST(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_P => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PreState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PreState_Container_PST(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_P => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PT(T); return r
        case Constants.HandlerOnlyProducer_p_producer_PostState_Container_PS => val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T); return r
        case _ =>
          reader.error(i, s"$t is not a valid type of art.DataContent.")
          val r = readHandlerOnlyProducer_p_producer_PostState_Container_PST(T)
          return r
      }
    }

    def read_artEmpty(): art.Empty = {
      val r = read_artEmptyT(F)
      return r
    }

    def read_artEmptyT(typeParsed: B): art.Empty = {
      if (!typeParsed) {
        reader.expectZ(Constants._artEmpty)
      }
      return art.Empty()
    }

  }

  def to[T](data: ISZ[U8], f: Reader => T): Either[T, MessagePack.ErrorMsg] = {
    val rd = Reader.Default(MessagePack.reader(data))
    rd.reader.init()
    val r = f(rd)
    rd.errorOpt match {
      case Some(e) => return Either.Right(e)
      case _ => return Either.Left(r)
    }
  }

  def fromBase_TypesBoolean_Payload(o: Base_Types.Boolean_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesBoolean_Payload(o)
    return w.result
  }

  def toBase_TypesBoolean_Payload(data: ISZ[U8]): Either[Base_Types.Boolean_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesBoolean_Payload(reader: Reader): Base_Types.Boolean_Payload = {
      val r = reader.readBase_TypesBoolean_Payload()
      return r
    }
    val r = to(data, fBase_TypesBoolean_Payload _)
    return r
  }

  def fromBase_TypesInteger_Payload(o: Base_Types.Integer_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesInteger_Payload(o)
    return w.result
  }

  def toBase_TypesInteger_Payload(data: ISZ[U8]): Either[Base_Types.Integer_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesInteger_Payload(reader: Reader): Base_Types.Integer_Payload = {
      val r = reader.readBase_TypesInteger_Payload()
      return r
    }
    val r = to(data, fBase_TypesInteger_Payload _)
    return r
  }

  def fromBase_TypesInteger_8_Payload(o: Base_Types.Integer_8_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesInteger_8_Payload(o)
    return w.result
  }

  def toBase_TypesInteger_8_Payload(data: ISZ[U8]): Either[Base_Types.Integer_8_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesInteger_8_Payload(reader: Reader): Base_Types.Integer_8_Payload = {
      val r = reader.readBase_TypesInteger_8_Payload()
      return r
    }
    val r = to(data, fBase_TypesInteger_8_Payload _)
    return r
  }

  def fromBase_TypesInteger_16_Payload(o: Base_Types.Integer_16_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesInteger_16_Payload(o)
    return w.result
  }

  def toBase_TypesInteger_16_Payload(data: ISZ[U8]): Either[Base_Types.Integer_16_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesInteger_16_Payload(reader: Reader): Base_Types.Integer_16_Payload = {
      val r = reader.readBase_TypesInteger_16_Payload()
      return r
    }
    val r = to(data, fBase_TypesInteger_16_Payload _)
    return r
  }

  def fromBase_TypesInteger_32_Payload(o: Base_Types.Integer_32_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesInteger_32_Payload(o)
    return w.result
  }

  def toBase_TypesInteger_32_Payload(data: ISZ[U8]): Either[Base_Types.Integer_32_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesInteger_32_Payload(reader: Reader): Base_Types.Integer_32_Payload = {
      val r = reader.readBase_TypesInteger_32_Payload()
      return r
    }
    val r = to(data, fBase_TypesInteger_32_Payload _)
    return r
  }

  def fromBase_TypesInteger_64_Payload(o: Base_Types.Integer_64_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesInteger_64_Payload(o)
    return w.result
  }

  def toBase_TypesInteger_64_Payload(data: ISZ[U8]): Either[Base_Types.Integer_64_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesInteger_64_Payload(reader: Reader): Base_Types.Integer_64_Payload = {
      val r = reader.readBase_TypesInteger_64_Payload()
      return r
    }
    val r = to(data, fBase_TypesInteger_64_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_8_Payload(o: Base_Types.Unsigned_8_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesUnsigned_8_Payload(o)
    return w.result
  }

  def toBase_TypesUnsigned_8_Payload(data: ISZ[U8]): Either[Base_Types.Unsigned_8_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesUnsigned_8_Payload(reader: Reader): Base_Types.Unsigned_8_Payload = {
      val r = reader.readBase_TypesUnsigned_8_Payload()
      return r
    }
    val r = to(data, fBase_TypesUnsigned_8_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_16_Payload(o: Base_Types.Unsigned_16_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesUnsigned_16_Payload(o)
    return w.result
  }

  def toBase_TypesUnsigned_16_Payload(data: ISZ[U8]): Either[Base_Types.Unsigned_16_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesUnsigned_16_Payload(reader: Reader): Base_Types.Unsigned_16_Payload = {
      val r = reader.readBase_TypesUnsigned_16_Payload()
      return r
    }
    val r = to(data, fBase_TypesUnsigned_16_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_32_Payload(o: Base_Types.Unsigned_32_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesUnsigned_32_Payload(o)
    return w.result
  }

  def toBase_TypesUnsigned_32_Payload(data: ISZ[U8]): Either[Base_Types.Unsigned_32_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesUnsigned_32_Payload(reader: Reader): Base_Types.Unsigned_32_Payload = {
      val r = reader.readBase_TypesUnsigned_32_Payload()
      return r
    }
    val r = to(data, fBase_TypesUnsigned_32_Payload _)
    return r
  }

  def fromBase_TypesUnsigned_64_Payload(o: Base_Types.Unsigned_64_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesUnsigned_64_Payload(o)
    return w.result
  }

  def toBase_TypesUnsigned_64_Payload(data: ISZ[U8]): Either[Base_Types.Unsigned_64_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesUnsigned_64_Payload(reader: Reader): Base_Types.Unsigned_64_Payload = {
      val r = reader.readBase_TypesUnsigned_64_Payload()
      return r
    }
    val r = to(data, fBase_TypesUnsigned_64_Payload _)
    return r
  }

  def fromBase_TypesFloat_Payload(o: Base_Types.Float_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesFloat_Payload(o)
    return w.result
  }

  def toBase_TypesFloat_Payload(data: ISZ[U8]): Either[Base_Types.Float_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesFloat_Payload(reader: Reader): Base_Types.Float_Payload = {
      val r = reader.readBase_TypesFloat_Payload()
      return r
    }
    val r = to(data, fBase_TypesFloat_Payload _)
    return r
  }

  def fromBase_TypesFloat_32_Payload(o: Base_Types.Float_32_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesFloat_32_Payload(o)
    return w.result
  }

  def toBase_TypesFloat_32_Payload(data: ISZ[U8]): Either[Base_Types.Float_32_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesFloat_32_Payload(reader: Reader): Base_Types.Float_32_Payload = {
      val r = reader.readBase_TypesFloat_32_Payload()
      return r
    }
    val r = to(data, fBase_TypesFloat_32_Payload _)
    return r
  }

  def fromBase_TypesFloat_64_Payload(o: Base_Types.Float_64_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesFloat_64_Payload(o)
    return w.result
  }

  def toBase_TypesFloat_64_Payload(data: ISZ[U8]): Either[Base_Types.Float_64_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesFloat_64_Payload(reader: Reader): Base_Types.Float_64_Payload = {
      val r = reader.readBase_TypesFloat_64_Payload()
      return r
    }
    val r = to(data, fBase_TypesFloat_64_Payload _)
    return r
  }

  def fromBase_TypesCharacter_Payload(o: Base_Types.Character_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesCharacter_Payload(o)
    return w.result
  }

  def toBase_TypesCharacter_Payload(data: ISZ[U8]): Either[Base_Types.Character_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesCharacter_Payload(reader: Reader): Base_Types.Character_Payload = {
      val r = reader.readBase_TypesCharacter_Payload()
      return r
    }
    val r = to(data, fBase_TypesCharacter_Payload _)
    return r
  }

  def fromBase_TypesString_Payload(o: Base_Types.String_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesString_Payload(o)
    return w.result
  }

  def toBase_TypesString_Payload(data: ISZ[U8]): Either[Base_Types.String_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesString_Payload(reader: Reader): Base_Types.String_Payload = {
      val r = reader.readBase_TypesString_Payload()
      return r
    }
    val r = to(data, fBase_TypesString_Payload _)
    return r
  }

  def fromBase_TypesBits_Payload(o: Base_Types.Bits_Payload, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeBase_TypesBits_Payload(o)
    return w.result
  }

  def toBase_TypesBits_Payload(data: ISZ[U8]): Either[Base_Types.Bits_Payload, MessagePack.ErrorMsg] = {
    def fBase_TypesBits_Payload(reader: Reader): Base_Types.Bits_Payload = {
      val r = reader.readBase_TypesBits_Payload()
      return r
    }
    val r = to(data, fBase_TypesBits_Payload _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container(o: HandlerOnly.Producer_p_producer_PreState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PreState_Container(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PreState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container(reader: Reader): HandlerOnly.Producer_p_producer_PreState_Container = {
      val r = reader.readHandlerOnlyProducer_p_producer_PreState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PreState_Container _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container_P(o: HandlerOnly.Producer_p_producer_PreState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PreState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PreState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container_P(reader: Reader): HandlerOnly.Producer_p_producer_PreState_Container_P = {
      val r = reader.readHandlerOnlyProducer_p_producer_PreState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PreState_Container_PS(o: HandlerOnly.Producer_p_producer_PreState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PreState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PreState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PreState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PreState_Container_PS(reader: Reader): HandlerOnly.Producer_p_producer_PreState_Container_PS = {
      val r = reader.readHandlerOnlyProducer_p_producer_PreState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container(o: HandlerOnly.Producer_p_producer_PostState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PostState_Container(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PostState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container(reader: Reader): HandlerOnly.Producer_p_producer_PostState_Container = {
      val r = reader.readHandlerOnlyProducer_p_producer_PostState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PostState_Container _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container_P(o: HandlerOnly.Producer_p_producer_PostState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PostState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PostState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container_P(reader: Reader): HandlerOnly.Producer_p_producer_PostState_Container_P = {
      val r = reader.readHandlerOnlyProducer_p_producer_PostState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyProducer_p_producer_PostState_Container_PS(o: HandlerOnly.Producer_p_producer_PostState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyProducer_p_producer_PostState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyProducer_p_producer_PostState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Producer_p_producer_PostState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyProducer_p_producer_PostState_Container_PS(reader: Reader): HandlerOnly.Producer_p_producer_PostState_Container_PS = {
      val r = reader.readHandlerOnlyProducer_p_producer_PostState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyProducer_p_producer_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container(o: HandlerOnly.Filter_p_flt_PreState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PreState_Container(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PreState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container(reader: Reader): HandlerOnly.Filter_p_flt_PreState_Container = {
      val r = reader.readHandlerOnlyFilter_p_flt_PreState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PreState_Container _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container_P(o: HandlerOnly.Filter_p_flt_PreState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PreState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PreState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container_P(reader: Reader): HandlerOnly.Filter_p_flt_PreState_Container_P = {
      val r = reader.readHandlerOnlyFilter_p_flt_PreState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PreState_Container_PS(o: HandlerOnly.Filter_p_flt_PreState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PreState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PreState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PreState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PreState_Container_PS(reader: Reader): HandlerOnly.Filter_p_flt_PreState_Container_PS = {
      val r = reader.readHandlerOnlyFilter_p_flt_PreState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container(o: HandlerOnly.Filter_p_flt_PostState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PostState_Container(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PostState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container(reader: Reader): HandlerOnly.Filter_p_flt_PostState_Container = {
      val r = reader.readHandlerOnlyFilter_p_flt_PostState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PostState_Container _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container_P(o: HandlerOnly.Filter_p_flt_PostState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PostState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PostState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container_P(reader: Reader): HandlerOnly.Filter_p_flt_PostState_Container_P = {
      val r = reader.readHandlerOnlyFilter_p_flt_PostState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyFilter_p_flt_PostState_Container_PS(o: HandlerOnly.Filter_p_flt_PostState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyFilter_p_flt_PostState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyFilter_p_flt_PostState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Filter_p_flt_PostState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyFilter_p_flt_PostState_Container_PS(reader: Reader): HandlerOnly.Filter_p_flt_PostState_Container_PS = {
      val r = reader.readHandlerOnlyFilter_p_flt_PostState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyFilter_p_flt_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container(o: HandlerOnly.Sink_p_sink_PreState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PreState_Container(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PreState_Container(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PreState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container(reader: Reader): HandlerOnly.Sink_p_sink_PreState_Container = {
      val r = reader.readHandlerOnlySink_p_sink_PreState_Container()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PreState_Container _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container_P(o: HandlerOnly.Sink_p_sink_PreState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PreState_Container_P(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PreState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PreState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container_P(reader: Reader): HandlerOnly.Sink_p_sink_PreState_Container_P = {
      val r = reader.readHandlerOnlySink_p_sink_PreState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PreState_Container_PS(o: HandlerOnly.Sink_p_sink_PreState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PreState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PreState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PreState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PreState_Container_PS(reader: Reader): HandlerOnly.Sink_p_sink_PreState_Container_PS = {
      val r = reader.readHandlerOnlySink_p_sink_PreState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container(o: HandlerOnly.Sink_p_sink_PostState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PostState_Container(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PostState_Container(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PostState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container(reader: Reader): HandlerOnly.Sink_p_sink_PostState_Container = {
      val r = reader.readHandlerOnlySink_p_sink_PostState_Container()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PostState_Container _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container_P(o: HandlerOnly.Sink_p_sink_PostState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PostState_Container_P(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PostState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PostState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container_P(reader: Reader): HandlerOnly.Sink_p_sink_PostState_Container_P = {
      val r = reader.readHandlerOnlySink_p_sink_PostState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlySink_p_sink_PostState_Container_PS(o: HandlerOnly.Sink_p_sink_PostState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlySink_p_sink_PostState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlySink_p_sink_PostState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Sink_p_sink_PostState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlySink_p_sink_PostState_Container_PS(reader: Reader): HandlerOnly.Sink_p_sink_PostState_Container_PS = {
      val r = reader.readHandlerOnlySink_p_sink_PostState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlySink_p_sink_PostState_Container_PS _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container(o: HandlerOnly.Ticker_p_ticker_PreState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PreState_Container(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PreState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container(reader: Reader): HandlerOnly.Ticker_p_ticker_PreState_Container = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PreState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PreState_Container _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container_P(o: HandlerOnly.Ticker_p_ticker_PreState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PreState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PreState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container_P(reader: Reader): HandlerOnly.Ticker_p_ticker_PreState_Container_P = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PreState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PreState_Container_P _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PreState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PreState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PreState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PreState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PreState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PreState_Container_PS(reader: Reader): HandlerOnly.Ticker_p_ticker_PreState_Container_PS = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PreState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PreState_Container_PS _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container(o: HandlerOnly.Ticker_p_ticker_PostState_Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PostState_Container(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PostState_Container, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container(reader: Reader): HandlerOnly.Ticker_p_ticker_PostState_Container = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PostState_Container()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PostState_Container _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container_P(o: HandlerOnly.Ticker_p_ticker_PostState_Container_P, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PostState_Container_P(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container_P(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PostState_Container_P, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container_P(reader: Reader): HandlerOnly.Ticker_p_ticker_PostState_Container_P = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PostState_Container_P()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PostState_Container_P _)
    return r
  }

  def fromHandlerOnlyTicker_p_ticker_PostState_Container_PS(o: HandlerOnly.Ticker_p_ticker_PostState_Container_PS, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeHandlerOnlyTicker_p_ticker_PostState_Container_PS(o)
    return w.result
  }

  def toHandlerOnlyTicker_p_ticker_PostState_Container_PS(data: ISZ[U8]): Either[HandlerOnly.Ticker_p_ticker_PostState_Container_PS, MessagePack.ErrorMsg] = {
    def fHandlerOnlyTicker_p_ticker_PostState_Container_PS(reader: Reader): HandlerOnly.Ticker_p_ticker_PostState_Container_PS = {
      val r = reader.readHandlerOnlyTicker_p_ticker_PostState_Container_PS()
      return r
    }
    val r = to(data, fHandlerOnlyTicker_p_ticker_PostState_Container_PS _)
    return r
  }

  def fromutilContainer(o: util.Container, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeutilContainer(o)
    return w.result
  }

  def toutilContainer(data: ISZ[U8]): Either[util.Container, MessagePack.ErrorMsg] = {
    def futilContainer(reader: Reader): util.Container = {
      val r = reader.readutilContainer()
      return r
    }
    val r = to(data, futilContainer _)
    return r
  }

  def fromutilEmptyContainer(o: util.EmptyContainer, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.writeutilEmptyContainer(o)
    return w.result
  }

  def toutilEmptyContainer(data: ISZ[U8]): Either[util.EmptyContainer, MessagePack.ErrorMsg] = {
    def futilEmptyContainer(reader: Reader): util.EmptyContainer = {
      val r = reader.readutilEmptyContainer()
      return r
    }
    val r = to(data, futilEmptyContainer _)
    return r
  }

  def from_artDataContent(o: art.DataContent, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.write_artDataContent(o)
    return w.result
  }

  def to_artDataContent(data: ISZ[U8]): Either[art.DataContent, MessagePack.ErrorMsg] = {
    def f_artDataContent(reader: Reader): art.DataContent = {
      val r = reader.read_artDataContent()
      return r
    }
    val r = to(data, f_artDataContent _)
    return r
  }

  def from_artEmpty(o: art.Empty, pooling: B): ISZ[U8] = {
    val w = Writer.Default(MessagePack.writer(pooling))
    w.write_artEmpty(o)
    return w.result
  }

  def to_artEmpty(data: ISZ[U8]): Either[art.Empty, MessagePack.ErrorMsg] = {
    def f_artEmpty(reader: Reader): art.Empty = {
      val r = reader.read_artEmpty()
      return r
    }
    val r = to(data, f_artEmpty _)
    return r
  }

}