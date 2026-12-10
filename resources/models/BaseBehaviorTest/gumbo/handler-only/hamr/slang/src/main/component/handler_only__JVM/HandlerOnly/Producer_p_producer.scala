// #Sireum

package handler_only__JVM.HandlerOnly

import org.sireum._
import handler_only__JVM._

// This file will not be overwritten if HAMR codegen is rerun
object Producer_p_producer {

  def initialise(api: Producer_Initialization_Api): Unit = {
    // example api usage

    api.logInfo("Example info logging")
    api.logDebug("Example debug logging")
    api.logError("Example error logging")

    api.put_a(Base_Types.Integer_32_example())
    api.put_b(Base_Types.Integer_32_example())
  }

  def timeTriggered(api: Producer_Operational_Api): Unit = {
    // example api usage


  }

  def finalise(api: Producer_Operational_Api): Unit = { }
}
