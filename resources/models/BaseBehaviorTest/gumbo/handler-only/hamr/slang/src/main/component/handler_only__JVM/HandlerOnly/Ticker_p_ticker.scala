// #Sireum

package handler_only__JVM.HandlerOnly

import org.sireum._
import handler_only__JVM._
import org.sireum.S32._

// This file will not be overwritten if HAMR codegen is rerun
object Ticker_p_ticker {

  def initialise(api: Ticker_Initialization_Api): Unit = {
    // example api usage

    api.logInfo("Example info logging")
    api.logDebug("Example debug logging")
    api.logError("Example error logging")

  }

  def timeTriggered(api: Ticker_Operational_Api): Unit = {
    Contract(
      Ensures(
        // BEGIN COMPUTE ENSURES timeTriggered
        // guarantee alwaysHolds
        //   a clause over no ports or state variables
        s32"1" == s32"1"
        // END COMPUTE ENSURES timeTriggered
      )
    )
    // example api usage


  }

  def finalise(api: Ticker_Operational_Api): Unit = { }
}
