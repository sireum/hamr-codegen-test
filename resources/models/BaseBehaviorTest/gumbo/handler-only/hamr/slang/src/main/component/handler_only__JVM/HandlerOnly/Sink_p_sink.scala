// #Sireum

package handler_only__JVM.HandlerOnly

import org.sireum._
import handler_only__JVM._

// This file will not be overwritten if HAMR codegen is rerun
object Sink_p_sink {

  def initialise(api: Sink_Initialization_Api): Unit = {
    // example api usage

    api.logInfo("Example info logging")
    api.logDebug("Example debug logging")
    api.logError("Example error logging")

  }

  def handle_inp(api: Sink_Operational_Api, value: Base_Types.Integer_32): Unit = {
    api.logInfo("example handle_inp implementation")
    api.logInfo(s"  received $value")
    // example api usage

    val apiUsage_inp: Option[Base_Types.Integer_32] = api.get_inp()
    api.logInfo(s"Received on event data port inp: ${apiUsage_inp}")
  }

  def finalise(api: Sink_Operational_Api): Unit = { }
}
