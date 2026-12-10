// #Sireum

package handler_only__JVM.HandlerOnly

import org.sireum._
import handler_only__JVM._
import org.sireum.S32._

// This file will not be overwritten if HAMR codegen is rerun

// Behaviour fixture for the handler-only behavior test: satisfies Filter's handler guarantees, and
// its initialise sends an event on result so that an earlier entry point's released event output
// would be visible to later dispatches if ART kept it (see Filter_p_flt_Sequence_Test).
object Filter_p_flt {

  // Test switches for MonitorAttributionTest only; the generated tests never set them.  They make
  // handle_b put a value on result (overwriting what handle_a put in the same dispatch) or fail.
  var testPutOnB: Option[Base_Types.Integer_32] = None()
  var testThrowOnB: B = F

  // BEGIN STATE VARS
  var lastA: Base_Types.Integer_32 = Base_Types.Integer_32_example()
  // END STATE VARS

  def initialise(api: Filter_Initialization_Api): Unit = {
    Contract(
      Requires(
        // BEGIN INITIALIZES REQUIRES
        // assume AADL_Requirement
        //   All outgoing event ports must be empty
        api.result.isEmpty
        // END INITIALIZES REQUIRES
      ),
      Modifies(
        // BEGIN INITIALIZES MODIFIES
        lastA
        // END INITIALIZES MODIFIES
      ),
      Ensures(
        // BEGIN INITIALIZES ENSURES
        // guarantee initLastA
        //   lastA starts at zero
        lastA == s32"0"
        // END INITIALIZES ENSURES
      )
    )
    // example api usage

    api.logInfo("Example info logging")
    api.logDebug("Example debug logging")
    api.logError("Example error logging")

    lastA = s32"0"
    api.put_result(Base_Types.Integer_32_example())
  }

  def handle_a(api: Filter_Operational_Api, value: Base_Types.Integer_32): Unit = {
    Contract(
      Requires(
        // BEGIN COMPUTE REQUIRES a
        // assume HAMR-Guarantee built-in
        //   The spec var corresponding to the handled event must be non-empty and
        //   the passed in payload must be the same as the spec var's value
        api.a.nonEmpty &&
        api.a.get == value,
        // assume AADL_Requirement
        //   All outgoing event ports must be empty
        api.result.isEmpty
        // END COMPUTE REQUIRES a
      ),
      Modifies(
        // BEGIN COMPUTE MODIFIES a
        lastA
        // END COMPUTE MODIFIES a
      ),
      Ensures(
        // BEGIN COMPUTE ENSURES a
        // guarantees forwardA
        //   an event on a is forwarded to result and remembered
        api.result.nonEmpty &&
          api.result.get == api.a.get &
          lastA == api.a.get
        // END COMPUTE ENSURES a
      )
    )
    api.put_result(value)
    lastA = value
    api.logInfo("example handle_a implementation")
    api.logInfo(s"  received $value")
    // example api usage

    val apiUsage_a: Option[Base_Types.Integer_32] = api.get_a()
    api.logInfo(s"Received on event data port a: ${apiUsage_a}")
    val apiUsage_b: Option[Base_Types.Integer_32] = api.get_b()
    api.logInfo(s"Received on event data port b: ${apiUsage_b}")
  }

  def handle_b(api: Filter_Operational_Api, value: Base_Types.Integer_32): Unit = {
    Contract(
      Requires(
        // BEGIN COMPUTE REQUIRES b
        // assume HAMR-Guarantee built-in
        //   The spec var corresponding to the handled event must be non-empty and
        //   the passed in payload must be the same as the spec var's value
        api.b.nonEmpty &&
        api.b.get == value,
        // assume AADL_Requirement
        //   All outgoing event ports must be empty
        api.result.isEmpty
        // END COMPUTE REQUIRES b
      ),
      Ensures(
        // BEGIN COMPUTE ENSURES b
        // guarantees bQuiet
        //   an event on b produces no output and leaves lastA alone
        api.result.isEmpty &
          lastA == In(lastA)
        // END COMPUTE ENSURES b
      )
    )
    if (testThrowOnB) {
      halt("handle_b: failure requested by the test")
    }
    testPutOnB match {
      case Some(v) => api.put_result(v)
      case _ =>
    }
    api.logInfo("example handle_b implementation")
    api.logInfo(s"  received $value")
  }

  def finalise(api: Filter_Operational_Api): Unit = { }
}
