package handler_only__JVM.HandlerOnly

import org.scalatest.BeforeAndAfterEach
import org.scalatest.funsuite.AnyFunSuite
import org.sireum._
import org.sireum.S32._
import art._
import handler_only__JVM._
import handler_only__JVM.runtimemonitor._

// One sporadic dispatch of flt with events on a and b (a runs first).  The runtime monitor observes
// each handler separately while ART releases the dispatch's outputs once, after the last handler:
// each handler's post-state must show only the event outputs that handler put, and what is staged
// for release (and delivered to sink) must be exactly what it would be without monitoring.
class MonitorAttributionTest extends AnyFunSuite with BeforeAndAfterEach {
  System.setProperty("java.awt.headless", "true")

  val flt = Arch.S_Instance_p_flt
  val resultId: Art.PortId = flt.operational_api.result_Id
  val sinkInpId: Art.PortId = Arch.S_Instance_p_sink.operational_api.inp_Id

  override def beforeEach(): Unit = {
    MonitorAttributionTest.reset()
    // the monitor deregisters external listeners when a system test finalises, so register per test
    RuntimeMonitor_Ext.registerListener(MonitorAttributionTest.recorder)
    Filter_p_flt.testPutOnB = None()
    Filter_p_flt.testThrowOnB = F
    Platform.setup()
    val scheduler = Schedulers.getStaticSchedulerH(MNone())
    Art.initSystemTest(Arch.ad, scheduler)
    Art.initializePhase(scheduler)
    ArtNative_Ext.inInfrastructurePorts.clear() // drop what initialization delivered
  }

  override def afterEach(): Unit = {
    Filter_p_flt.testPutOnB = None()
    Filter_p_flt.testThrowOnB = F
    Art.finalizeSystemTest()
    Platform.tearDown()
  }

  def dispatchAThenB(): Unit = {
    Art.insertInInfrastructurePort(flt.operational_api.a_Id, Base_Types.Integer_32_Payload(s32"5"))
    Art.insertInInfrastructurePort(flt.operational_api.b_Id, Base_Types.Integer_32_Payload(s32"7"))
    flt.entryPoints.compute()
  }

  def delivered: scala.Option[ArtMessage] = ArtNative_Ext.inInfrastructurePorts.get(sinkInpId.toZ)

  test("b's post-state does not show a's result; a's result is delivered with its original put time") {
    dispatchAThenB()
    assert(MonitorAttributionTest.results == Seq(Some(s32"5"), None()))
    assert(delivered.map(_.data) == scala.Some(Base_Types.Integer_32_Payload(s32"5")))
    assert(delivered.get.putValueTimestamp == MonitorAttributionTest.putTimeSeenAtFirstPost,
      "the released message keeps the time a put it")
  }

  test("when b overwrites result, each post-state shows its own value and b's is delivered") {
    Filter_p_flt.testPutOnB = Some(s32"99")
    dispatchAThenB()
    assert(MonitorAttributionTest.results == Seq(Some(s32"5"), Some(s32"99")))
    assert(delivered.map(_.data) == scala.Some(Base_Types.Integer_32_Payload(s32"99")))
  }

  test("when b throws, a's result stays staged in ART, as without monitoring") {
    Filter_p_flt.testThrowOnB = T
    assertThrows[Throwable](dispatchAThenB())
    assert(MonitorAttributionTest.results == Seq(Some(s32"5")))
    assert(Art.observeOutPortVariable(resultId) == Some[DataContent](Base_Types.Integer_32_Payload(s32"5")))
  }
}

object MonitorAttributionTest {
  var results: Seq[Option[Base_Types.Integer_32]] = Seq()
  var putTimeSeenAtFirstPost: Art.Time = org.sireum.S64(-1)

  def reset(): Unit = {
    results = Seq()
    putTimeSeenAtFirstPost = org.sireum.S64(-1)
  }

  // records flt's compute post-states; checks no contracts (the overwrite case breaks b's guarantee)
  object recorder extends RuntimeMonitorListener {
    def init(modelInfo: ModelInfo): Unit = {}
    def finalise(): Unit = {}
    def observeInitialisePostState(bridgeId: Art.BridgeId, k: ObservationKind.Type, post: DataContent): Unit = {}
    def observeComputePreState(bridgeId: Art.BridgeId, k: ObservationKind.Type, pre: Option[DataContent]): Unit = {}
    def observeComputePrePostState(bridgeId: Art.BridgeId, k: ObservationKind.Type, pre: Option[DataContent], post: DataContent): Unit = {
      post match {
        case p: Filter_p_flt_PostState_Container_PS =>
          if (results.isEmpty) {
            putTimeSeenAtFirstPost = ArtNative_Ext.outPortVariables(Arch.S_Instance_p_flt.operational_api.result_Id.toZ).putValueTimestamp
          }
          results = results :+ p.api_result
        case _ =>
      }
    }
    override def string: String = "MonitorAttributionTest.recorder"
    override def $clonable: Boolean = false
    override def $clonable_=(b: Boolean): org.sireum.$internal.MutableMarker = this
    override def $owned: Boolean = false
    override def $owned_=(b: Boolean): org.sireum.$internal.MutableMarker = this
    override def $clone: org.sireum.$internal.MutableMarker = this
  }

}
