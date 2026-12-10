package handler_only__JVM.HandlerOnly

import org.sireum._
import org.sireum.S32._
import handler_only__JVM.GumboXUtil.GumboXResult

// Deterministic checks for a thread whose only compute contracts are handler guarantees.
class Filter_p_flt_Sequence_Test extends Filter_p_flt_GumboX_TestHarness_ScalaTest {

  val verbose: B = F

  // The ART test set-up has already run initialise, which sent an event on result.  A later
  // dispatch that sends nothing must not observe it, nor a result sent by an earlier dispatch.
  test("initialise, b, a, b: each dispatch sees only its own event outputs") {
    assert(testInitialiseCB() == GumboXResult.Post_Condition_Pass)
    assert(testComputeCB(None(), Some(s32"7")) == GumboXResult.Post_Condition_Pass, "b after initialise")
    assert(testComputeCB(Some(s32"5"), None()) == GumboXResult.Post_Condition_Pass, "a")
    assert(testComputeCB(None(), Some(s32"9")) == GumboXResult.Post_Condition_Pass, "b after a sent")
  }

  test("the handler guarantees are checked: compute_CEP_Post rejects wrong behaviour") {
    val post = Filter_p_flt_GumboX.compute_CEP_Post _
    // handler a: forwards a to result and remembers it
    assert(post(s32"0", s32"5", Some(s32"5"), None(), Some(s32"5")))
    assert(!post(s32"0", s32"5", Some(s32"5"), None(), None()), "missing output")
    assert(!post(s32"0", s32"5", Some(s32"5"), None(), Some(s32"6")), "wrong output")
    assert(!post(s32"0", s32"4", Some(s32"5"), None(), Some(s32"5")), "lastA not updated")
    // handler b: sends nothing and leaves lastA alone
    assert(post(s32"3", s32"3", None(), Some(s32"7"), None()))
    assert(!post(s32"3", s32"3", None(), Some(s32"7"), Some(s32"1")), "output under b")
    assert(!post(s32"3", s32"4", None(), Some(s32"7"), None()), "lastA changed under b")
    // no trigger: both handler guarantees are guarded by their trigger's presence
    assert(post(s32"3", s32"8", None(), None(), Some(s32"1")))
  }
}
