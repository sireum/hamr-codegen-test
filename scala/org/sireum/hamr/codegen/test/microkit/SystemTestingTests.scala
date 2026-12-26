package org.sireum.hamr.codegen.test.microkit

// Regression tests for the test controller's run-time contract checking
// (hamr/codegen/doc/TestScheduler-design.md, stage 7).
//
// Each test generates models/SystemTesting with the test scheduler.  The model has
//
//   src   (Rust) reads an injected `mode`, sends it on `val` and remembers it,
//   dst1  (Rust) latches what arrives on `val`,
//   dst2  (C)    forwards what arrives on `val`,
//
// so `val` has two consumers, one of them a C thread, and a composition whose `Echoed`
// assertion relates dst1 to src.  The behaviour code in models/SystemTesting/qemu breaks a
// contract on request -- a test injects the mode that triggers it -- and overruns its
// watchdog once, so a single image holds both the faults and the nominal behaviour.
//
// Most tests check the generated code.  The opt-in one boots the system under QEMU in four
// builds -- default, GUMBO_CHECKS=off, both checks off, and a listing -- and checks every
// system test's verdict and TEST lines against what that build must produce.

import org.sireum._
import org.sireum.hamr.codegen.CodeGen
import org.sireum.hamr.codegen.arsit.plugin.ArsitPlugin
import org.sireum.hamr.codegen.common.CommonUtil.Store
import org.sireum.hamr.codegen.common.reporting.CodegenReporting
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.microkit.plugins.MicrokitPlugins
import org.sireum.hamr.codegen.test.util.TestUtil
import org.sireum.hamr.ir
import org.sireum.hamr.ir.Aadl
import org.sireum.message.Reporter
import org.sireum.test.TestSuite
import org.sireum.hamr.codegen.microkit.plugins.testing.TestSchedulerPlugin

class SystemTestingTests extends TestSuite with TestScratch {

  val modelDir: Os.Path = MicrokitTestUtil.resourcesDir / "models" / "SystemTesting"
  val sysmlDir: Os.Path = modelDir / "sysml"
  val fixtures: Os.Path = modelDir / "qemu"
  val scratch: Os.Path = scratchBase / "hamr-system-testing-test"

  def loadModel(): Aadl =
    TestUtil.getModel(Some(sysmlDir / ".slang" / "top_impl_Instance.json"), None(), sysmlDir, ISZ(), "st", F)

  def runCodegen(out: Os.Path): Reporter = runCodegen(out, F)

  def runCodegen(out: Os.Path, runtimeMonitoring: B): Reporter = runCodegen(out, runtimeMonitoring, loadModel())

  def runCodegen(out: Os.Path, runtimeMonitoring: B, model: Aadl): Reporter =
    runCodegenIn(out, sysmlDir, runtimeMonitoring, model)

  def runCodegenIn(out: Os.Path, workspace: Os.Path, runtimeMonitoring: B, model: Aadl, testScheduler: B = T): Reporter = {
    out.removeAll()
    val opts = MicrokitTests.baseOptions(
      workspaceRootDir = Some(workspace.canon.value),
      packageName = Some("st"),
      outputDir = Some(out.canon.value),
      slangOutputDir = Some((out / "slang").value),
      slangOutputCDir = Some((out / "c").value),
      sel4OutputDir = Some((out / "microkit").value),
      runtimeMonitoring = runtimeMonitoring,
      scheduling = HamrCli.CodegenScheduling.UserLand,
      verusAttributeSyntax = T,
      systemTesting = testScheduler)
    val reporter = Reporter.create
    val store: Store = CodegenReporting.addCodegenReport(CodegenReporting.KEY_TOOL_REPORT,
      CodegenReporting.emptyToolReport, Map.empty)
    CodeGen.codeGen(model, T, opts, ArsitPlugin.gumboEnhancedPlugins ++ MicrokitPlugins.defaultMicrokitPlugins,
      store, reporter, (_, _) => 0, _ => 0, (_, _) => 0, (_, _) => 0)
    return reporter
  }

  // The model with the Queue_Size of the port at `port` set to `size`.
  def withQueueSize(model: Aadl, port: ISZ[String], size: Z): Aadl = {
    def isQueueSize(p: ir.Property): B =
      p.name.name.nonEmpty && ops.StringOps(p.name.name(p.name.name.size - 1)).endsWith("Queue_Size")
    def feature(f: ir.Feature): ir.Feature = f match {
      case fe: ir.FeatureEnd if fe.identifier.name == port =>
        fe(properties = fe.properties.map((p: ir.Property) =>
          if (isQueueSize(p)) p(propertyValues = ISZ[ir.PropertyValue](ir.UnitProp(value = size.string, unit = None()))) else p))
      case _ => f
    }
    def component(c: ir.Component): ir.Component =
      c(features = c.features.map(feature _), subComponents = c.subComponents.map(component _))
    return model(components = model.components.map(component _))
  }

  // The model without its GUMBO annexes -- for the model without thread contracts, its
  // compositions.
  def withoutAnnexes(model: Aadl): Aadl = {
    def component(c: ir.Component): ir.Component =
      c(annexes = ISZ(), subComponents = c.subComponents.map(component _))
    return model(components = model.components.map(component _))
  }

  // The model with the connection into `dstPort` rerouted to come from `srcPort` of
  // `srcComponent` instead.
  def withConnectionFrom(model: Aadl, dstPort: ISZ[String], srcComponent: ISZ[String], srcPort: ISZ[String]): Aadl = {
    def conn(ci: ir.ConnectionInstance): ir.ConnectionInstance =
      if (ci.dst.feature.nonEmpty && ci.dst.feature.get.name == dstPort)
        ci(src = ci.src(component = ci.src.component(name = srcComponent), feature = Some(ci.src.feature.get(name = srcPort))))
      else ci
    def component(c: ir.Component): ir.Component =
      c(connectionInstances = c.connectionInstances.map(conn _), subComponents = c.subComponents.map(component _))
    return model(components = model.components.map(component _))
  }

  // Generated once and shared by the tests that inspect the output.
  lazy val generated: Os.Path = {
    val out = scratch / "generated"
    val r = runCodegen(out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/SystemTesting reported errors")
    out / "microkit"
  }

  def read(rel: String): ops.StringOps = ops.StringOps((generated / rel).read)

  // ------------------------------------------------------------------------------------------
  // The generated code
  // ------------------------------------------------------------------------------------------

  // D39 stage 1: clearing a pending event

  "an event input's setup field is an Option, and a data input's and a state variable's are not" in {
    val inspect = read("crates/test_controller/src/system_tests/inspect.rs")
    for (f <- Seq("pub val: Option<i32>,", "pub ping: Option<u8>,", "pub cmd: Option<i32>,", "pub ack: Option<i32>,"))
      assert(inspect.contains(f), s"no '$f' in inspect.rs")
    for (f <- Seq("pub mode: i32,", "pub sv_latest: i32,", "pub sv_gotCmd: bool,"))
      assert(inspect.contains(f), s"no '$f' in inspect.rs")
    // the container's event fields go through the setup batch's setters (D39 stage 2)
    assert(inspect.contains(
      "match s.val {\n    Some(v) => setup_some_d2p_dst_val(v),\n    None => setup_none_d2p_dst_val(),\n  }"),
      "set_d2p_dst does not set val through the setup batch")
    assert(inspect.contains("pub fn clear_d1p_dst_cmd() {"), "no clear_ for an unconnected event input")
  }

  "a setup field on a broadcast connection names the connection's other consumers" in {
    val inspect = read("crates/test_controller/src/system_tests/inspect.rs")
    for ((self, other) <- Seq(("d1p_dst", "d2p_dst"), ("d2p_dst", "d1p_dst"))) {
      val note = s"/// One connection with `$other.val`: `Some(v)` is pending for"
      assert(inspect.contains(s"pub struct ${self}_PreState {\n  $note"), s"${self}_PreState.val does not name $other")
    }
    // an unconnected input and a single-consumer one say nothing
    assert(!inspect.contains("One connection with `d1p_dst.cmd`"))
    assert(!inspect.contains("One connection with `srcp_src.ack`"))
  }

  "a data setup field on a fan-out says it sets the producer's output for every consumer" in {
    import org.sireum.hamr.codegen.microkit.plugins.testing.{PreStateField, StaticContent, ThreadPreState}
    def field(name: String): PreStateField = PreStateField(fieldName = name, rustTypeName = "SystemMode",
      setter = "put_mm_out", accessor = "mm_out", isEvent = F)
    val out = StaticContent.systemTests_inspect_rs(regions = ISZ(), injectables = ISZ(), channels = ISZ(),
      preStates = ISZ(ThreadPreState("rx", ISZ(field("currentMode"))), ThreadPreState("tx", ISZ(field("mode"))),
        ThreadPreState("solo", ISZ(field("mode")(accessor = "other_out")))), hasObserve = F).render
    // ST.render ends lines with System.lineSeparator, so normalize CRLF for Windows
    val s = ops.StringOps(ops.StringOps(out).replaceAllLiterally("\r\n", "\n"))
    assert(s.contains("pub struct rx_PreState {\n  /// One connection with `tx.mode`: this sets the producer's\n" +
      "  /// output, so they read the value too; there is no value for this consumer alone (D39).\n" +
      "  pub currentMode: SystemMode,"), out.value)
    assert(s.contains("/// One connection with `rx.currentMode`: this sets the producer's"))
    assert(s.contains("pub struct solo_PreState {\n  pub mode: SystemMode,"))
  }

  "a consumer applies a clear request before anything in its dispatch reads a port" in {
    for (t <- Seq("d1p_dst", "d2p_dst")) {
      val bridge = read(s"components/$t/src/$t.c")
      val dispatch = bridge.stringIndexOf("case PORT_FROM_MON:")
      val apply = bridge.stringIndexOf("if (inj_clr_requests != NULL) {")
      val compute = bridge.stringIndexOf(s"${t}_timeTriggered();")
      assert(dispatch >= 0 && apply > dispatch && compute > apply,
        s"$t's dispatch does not apply its clear requests before computing")
      // the cursor moves forward only, and the comparison survives a wrap
      assert(bridge.contains("if ((intmax_t) (cutoff - val_recv_queue.numRecv) > 0) {"), s"$t does not compare wrap-safely")
      // the request's sequence number is read before its cutoff
      val seq = bridge.stringIndexOf("inj_clr_applied[0] = inj_clr_requests[0];")
      val fence = bridge.stringIndexOf("__atomic_thread_fence(__ATOMIC_ACQUIRE);")
      val cutoff = bridge.stringIndexOf("sb_event_counter_t cutoff = inj_clr_requests[1];")
      assert(seq >= 0 && fence > seq && cutoff > fence, s"$t reads the cutoff before the sequence number")
    }
  }

  "the controller writes a clear request's cutoff before its sequence number" in {
    val ctrl = read("components/test_controller_process_test_controller_thread/src/test_controller_process_test_controller_thread.c")
    assert(ctrl.contains(
      "void test_clear_d1p_dst_cmd(sb_event_counter_t cutoff) {\n  tc_inj_d1p_dst_clr[5] = cutoff;\n" +
        "  __atomic_thread_fence(__ATOMIC_RELEASE);\n  tc_inj_d1p_dst_clr[4] = tc_inj_d1p_dst_clr[4] + 1;\n"),
      "test_clear_d1p_dst_cmd is not cutoff, release fence, then sequence number")
    assert(ctrl.contains("sb_event_counter_t test_sent_srcp_src_val(void) {\n  return tc_srcp_src_val_queue->numSent;\n}"),
      "no test_sent_ for the val connection")
  }

  // D39 stage 2: setup batches

  "a setup batch ends at every command and at each test's start" in {
    val api = read("crates/test_controller/src/system_tests/api.rs")
    val issue = api.stringIndexOf("fn issue(typ: u32")
    val end = api.stringIndexOf("crate::system_tests::inspect::end_setup_batches();")
    val exchange = api.stringIndexOf("let st = exchange(typ")
    assert(issue >= 0 && end > issue && exchange > end, "issue() does not end the setup batches before exchanging")
    val harness = read("crates/test_controller/src/system_tests/harness.rs")
    val runnerEnd = harness.stringIndexOf("crate::system_tests::inspect::end_setup_batches();")
    val begin = harness.stringIndexOf("line(format_args!(\"TEST | BEGIN {}\", name));")
    assert(runnerEnd >= 0 && begin > runnerEnd, "the runner does not end the setup batches before a test begins")
  }

  "an explicit put_ ends its connection's batch, and the setters inject without ending it" in {
    val inspect = read("crates/test_controller/src/system_tests/inspect.rs")
    // the value is checked first: a refused injection has no side effect, not even ending the batch
    assert(inspect.contains("pub fn put_srcp_src_val(value: i32) {\n" +
      "  if !preflight_srcp_src_val(&value) {\n    return;\n  }\n" +
      "  end_setup_batch_srcp_src_val();\n  inject_srcp_src_val(value);\n}"),
      "put_srcp_src_val does not validate the value, then end the batch, before sending")
    // the consumers of val: both are batched, and a None one is re-sent its cutoff after an injection
    assert(inspect.contains("static mut SETUP_BATCH_srcp_src_val: Option<(u64, i32, &'static str)> = None;"), "no batch for val")
    for (c <- Seq("d1p_dst_val", "d2p_dst_val"))
      assert(inspect.contains(s"if SETUP_NONE_$c { test_clear_$c(sent); }"), s"$c is not re-sent its None cutoff")
    // Some: the first injects once and records itself; a different value fails the test
    // (an injection the consumers' dequeue would drop is refused: then nothing is recorded)
    assert(inspect.contains("if !inject_srcp_src_val(value.clone()) {\n          return;\n        }\n" +
      "        SETUP_BATCH_srcp_src_val = Some((s0, value, \"d2p_dst.val\"));"),
      "the first Some on val does not inject and record the batch")
    assert(inspect.contains("setup conflict on {}: {} set {:?} and d2p_dst.val set {:?}"), "a conflicting Some does not fail the test")
    // a connection with one consumer is still a batch: cmd is d1p_dst's unconnected input
    assert(inspect.contains("fn end_setup_batch_d1p_dst_cmd() {"), "no batch for an unconnected event input")
    assert(inspect.contains("pub(crate) fn end_setup_batches() {"), "no end_setup_batches")
  }

  "the clear-request regions are read-only for their thread and mapped where the controller writes them" in {
    val test = read("test_scheduler.meta.py")
    val ctrl = read("components/test_controller_process_test_controller_thread/src/test_controller_process_test_controller_thread.c")
    for (t <- Seq("srcp_src", "d1p_dst", "d2p_dst")) {
      assert(test.contains(s"""$t.add_map(Map(inj_${t}_clr, """) &&
        test.contains("""perms="r", setvar_vaddr="inj_clr_requests"))"""), s"$t does not map its clear region read-only")
      // the controller's map and the address compiled into its bridge agree
      val mapAt = test.stringIndexOf(s"test_controller_process_test_controller_thread.add_map(Map(inj_${t}_clr, 0x")
      assert(mapAt >= 0, s"the controller does not map inj_${t}_clr")
      val mapped = test.s.value.substring(mapAt.toInt).split(',')(1).trim.replace("_", "").toUpperCase
      assert(ctrl.contains(s"*tc_inj_${t}_clr = (volatile sb_event_counter_t *) ${mapped.replace("0X", "0x")};"),
        s"the controller's address for inj_${t}_clr is not the one it is mapped at ($mapped)")
    }
  }

  // D39 stage 3: the checks see a clear

  "a clear moves the cleared reader's checks cursor, and the system cursor only for an unconnected input" in {
    val ctrl = read("components/test_controller_process_test_controller_thread/src/test_controller_process_test_controller_thread.c")
    def body(fn: Predef.String): Predef.String = {
      val i = ctrl.stringIndexOf(s"void $fn(sb_event_counter_t cutoff) {")
      assert(i >= 0, s"no $fn")
      val s0 = ctrl.s.value.substring(i.toInt)
      s0.substring(0, s0.indexOf("\n}\n") + 2)
    }
    def moves(fn: Predef.String, cursor: Predef.String): scala.Boolean =
      body(fn).contains(s"tc_obs_${cursor}_recv.numRecv =\n    ((intmax_t) (cutoff - tc_obs_${cursor}_clr_base) > 0)")
    // val is src's output, read by dst1 and dst2: each clear moves only its own reader's cursor,
    // and the system value -- what the frame carried -- is left alone (D27)
    assert(moves("test_clear_d2p_dst_val", "srcp_src_val__d2p_dst"), "clearing d2p_dst.val does not move its checks cursor")
    assert(!moves("test_clear_d2p_dst_val", "srcp_src_val__d1p_dst"), "clearing d2p_dst.val moves d1p_dst's cursor")
    assert(!moves("test_clear_d2p_dst_val", "srcp_src_val__sys"), "clearing a connected input moves the system cursor")
    assert(!moves("test_clear_d2p_dst_val", "srcp_src_val__srcp_src"), "clearing a consumer moves the producer's cursor")
    // cmd is dst1's unconnected input: its system value is what dst1 received, so sys moves too
    assert(moves("test_clear_d1p_dst_cmd", "d1p_dst_cmd__d1p_dst"), "clearing d1p_dst.cmd does not move its checks cursor")
    assert(moves("test_clear_d1p_dst_cmd", "d1p_dst_cmd__sys"), "clearing an unconnected input does not move the system cursor")
  }

  // D39 review fixes

  "a clear region holds 256 event inputs per page" in {
    def kib(n: Int): Z = TestSchedulerPlugin.clearRegionKiBytes(Z(n))
    assert(kib(1) == Z(4) && kib(256) == Z(4), "256 inputs do not fit one page")
    assert(kib(257) == Z(8) && kib(512) == Z(8) && kib(513) == Z(12), "more than 256 inputs are not given another page")
  }

  "a clear moves the checks cursor as the consumer will move, within the window since its last read" in {
    val ctrl = read("components/test_controller_process_test_controller_thread/src/test_controller_process_test_controller_thread.c")
    val c = "srcp_src_val__d2p_dst"
    // the window opens at the first request after a read, at the cursor's position then ...
    assert(ctrl.contains(s"if (!tc_obs_${c}_clr_open) {\n    tc_obs_${c}_clr_base = tc_obs_${c}_recv.numRecv;\n    tc_obs_${c}_clr_open = true;"),
      "the first clear after a read does not record where the cursor stood")
    // ... every request in it takes the newest cutoff against that position, so it can move back
    assert(ctrl.contains(s"tc_obs_${c}_recv.numRecv =\n    ((intmax_t) (cutoff - tc_obs_${c}_clr_base) > 0) ? cutoff : tc_obs_${c}_clr_base;"),
      "a clear does not apply the newest cutoff against the window's base")
    // ... a read closes it, and a rejected dispatch's rewind restores it with the cursor
    assert(ctrl.contains(s"tc_obs_${c}_clr_open = false;\n  return "), "a read does not close the clear window")
    assert(ctrl.contains(s"tc_obs_${c}_clr_open = tc_obs_${c}_mark_clr_open;"), "a rewind does not restore the clear window")
  }

  "a C thread's contracts are checked, from executable GUMBOX predicates" in {
    val components = read("crates/observers/src/components.rs")
    assert(components.contains("crate::Thread::d2p_dst => {"), "dst2 (C) has no checks")
    assert((generated / "crates" / "observers" / "src" / "gumbox" / "d2p_dst_GUMBOX.rs").exists,
      "no GUMBOX predicates for dst2 (C)")
    // and nothing for it in a Rust crate, which a C thread does not have
    assert(!(generated / "crates" / "d2p_dst").exists, "a C thread got a Rust crate")
  }

  "MustSend's expected value may name a port" in {
    // dst2's `forward` is MustSend(fwd, val): the expected value is the incoming port, which
    // must be read through the API like any other port reference -- it was left as a bare
    // `val` that nothing declares
    val gumbox = read("crates/observers/src/gumbox/d2p_dst_GUMBOX.rs")
    assert(gumbox.contains("api_fwd.unwrap() == api_val"), "MustSend's expected value was not rewritten to the port")
  }

  "an event port with two consumers is observed through one cursor per consumer" in {
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    for (reader <- ISZ[String]("srcp_src", "d1p_dst", "d2p_dst", "sys")) {
      assert(observe.contains(s"fn test_obs_get_srcp_src_val__$reader("), s"no cursor on val for $reader")
    }
  }

  "a rejected dispatch puts back what its thread received, as well as its cursors" in {
    // src's ack is a connected input nominal aliases (s_ack): latched at src's dispatch, so a
    // rejected one (D36) must restore the latch, or a later frame's places see an event src
    // never received
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    assert(observe.contains("self.saved_recv_d1p_dst_ack__srcp_src = self.recv_d1p_dst_ack__srcp_src.clone();"),
      "mark_cursors does not save src's latched ack")
    assert(observe.contains("self.recv_d1p_dst_ack__srcp_src = self.saved_recv_d1p_dst_ack__srcp_src.clone();"),
      "rewind_cursors does not restore src's latched ack")
  }

  "the test controller decides an explanation before the companions run: never for an expected violation, a bounded number per test" in {
    // the observers evaluate a violation's GUMBOX companions only if the sink's explain says so
    // (Codex's review of the observer messages: deciding at print time bounded the output, not the work)
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    val i = observe.stringIndexOf("fn explain(&mut self, thread: Thread, check: observers::Check) -> bool {")
    assert(i >= 0, "TestSink has no explain")
    val body = ops.StringOps(observe.substring(i, observe.s.size))
    val explain = ops.StringOps(body.substring(0, body.stringIndexOf("\n  }\n")))
    assert(explain.contains("if !in_window() {") && explain.contains("if is_expected(k, thread) {") &&
      explain.contains("if n < EXPLAIN_BUDGET {"), s"explain does not decide on the window, the expectations and the budget:\n${explain.s}")
    assert(observe.contains("EXPLAINED = [0; observers::NUM_THREADS * observers::NUM_CHECKS];"), "the budget is not reset per test")
  }

  "the checks' switches are restored when a test ends, before the runner's normalization" in {
    // normalization dispatches, and so rejects, as the build says -- not as the last test left
    // the switches
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    val i = observe.stringIndexOf("pub(crate) fn end_test()")
    assert(i >= 0, "no end_test")
    val body = ops.StringOps(observe.substring(i, observe.s.size))
    val end = body.stringIndexOf("\n}\n")
    val endTest = ops.StringOps(body.substring(0, end))
    assert(endTest.contains("GUMBO_ON = GUMBO_LIVE;") && endTest.contains("SYSVERIF_ON = SYSVERIF_LIVE;"),
      "end_test does not restore the build's switches")
  }

  "an output whose consumers have different queue sizes is rejected, not given clashing accessors" in {
    // src's val goes to dst1 with queue size 1, and here to dst2 with 2: two regions for one
    // port, which the controller's accessors, named after the port, cannot tell apart.  On the
    // model without thread contracts, and without its compositions, which read both inputs:
    // only there is a deeper queue allowed (see the next two tests)
    val dir = modelDir / "compositions-only" / "sysml"
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "sco", F)
    val r = runCodegenIn(scratch / "queue-sizes", dir, F,
      withQueueSize(withoutAnnexes(model), ISZ("top_impl_Instance", "d2p", "dst", "val"), 2))
    assert(r.hasError, "codegen accepted an output whose consumers have different queue sizes")
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isError &&
      ops.StringOps(m.text).contains("'srcp_src_val': its consumers have different queue sizes (")),
      "no error naming the port")
  }

  "a thread with contracts may not have an event queue deeper than one" in {
    // the contracts and their run-time checks see one element per dispatch, which matches the
    // thread only when its queue holds one -- for C threads as for Rust ones
    val r = runCodegen(scratch / "deep-queue", F,
      withQueueSize(loadModel(), ISZ("top_impl_Instance", "d2p", "dst", "val"), 2))
    assert(r.hasError, "codegen accepted a deeper queue on a thread with contracts")
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isError &&
      ops.StringOps(m.text).contains("d2p_dst has GUMBO contracts, so its event ports must have single-element queues, but val has a Queue_Size of 2")),
      "no error naming the thread and the port")
  }

  "without system testing or runtime monitoring, a deeper queue on a thread with contracts is a warning" in {
    // nothing then reads the queue one element per dispatch at run time; a Verus proof of the
    // thread does not read it that way
    val r = runCodegenIn(scratch / "deep-queue-unchecked", sysmlDir, F,
      withQueueSize(loadModel(), ISZ("top_impl_Instance", "d2p", "dst", "val"), 2), testScheduler = F)
    assert(!r.hasError, "codegen rejected a deeper queue though no run-time checks were requested")
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isWarning &&
      ops.StringOps(m.text).contains("d2p_dst has GUMBO contracts, so its event ports must have single-element queues, but val has a Queue_Size of 2; this is an error when system testing or runtime monitoring is requested")),
      "no warning naming the thread and the port")
  }

  "an event port a composition reads may not have a queue deeper than one, on a thread without contracts too" in {
    // the system assertions see one element per dispatch as well: nominal reads dst2's val
    val dir = modelDir / "compositions-only" / "sysml"
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "sco", F)
    val r = runCodegenIn(scratch / "deep-queue-composition", dir, F,
      withQueueSize(model, ISZ("top_impl_Instance", "d2p", "dst", "val"), 2))
    assert(r.hasError, "codegen accepted a deeper queue on a port a composition reads")
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isError &&
      ops.StringOps(m.text).contains("Composition nominal reads d2p_dst's val, so it must have a single-element queue, but it has a Queue_Size of 2")),
      "no error naming the composition, the thread and the port")
  }

  "the scheduler on the host: stale expiries, late completions, parks, UNREACHABLE, saturated counts" in {
    // Cases QEMU cannot time: models/SystemTesting/host/scheduler_harness.c includes the
    // generated scheduler, stubs Microkit and the sDDF timer, and drives notified() itself.
    val cc: Predef.String = Os.env("CC") match {
      case Some(c) => c.value
      case _ => "cc"
    }
    if (!Os.proc(ISZ(cc, "--version")).run().ok)
      cancel(s"needs a C compiler ($cc, or set CC)")
    val host = modelDir / "host"
    val sched = generated / "scheduler"
    val bin = scratch / "scheduler_harness"
    val build = Os.proc(ISZ(cc, "-std=gnu11", "-Wall", "-Werror", "-Wno-unused-function",
      s"-I${host / "include"}", s"-I${sched / "include"}", s"-I${sched / "src"}",
      // Mach-O rejects the scheduler's ELF section names; the sections do not matter here
      "-D__section__(x)=unused",
      (host / "scheduler_harness.c").value, "-o", bin.value)).console.run()
    assert(build.ok, s"the harness did not build:\n${build.out}${build.err}")
    val run = Os.proc(ISZ(bin.value)).run()
    assert(run.ok && ops.StringOps(run.out).contains("HARNESS OK"), s"the harness failed:\n${run.out}${run.err}")
  }

  "a composition's alias of a connected input reads what the reader received" in {
    // Acked reads src.ack, fed back from dst1 which runs later: the value src got, latched at
    // its dispatch -- not what dst1 sent this frame, which it has not yet at "after src"
    val lib = read("crates/observers/src/lib.rs")
    assert(lib.contains("fn get_recv_srcp_src_ack(&mut self)"), "the alias has no getter of its own")
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    assert(observe.contains("fn latch_received(&mut self, t: Thread)") &&
      observe.contains("let got = unsafe { test_obs_get_d1p_dst_ack__srcp_src(&mut v) };"),
      "the controller does not latch what src receives at its dispatch")
  }

  // Injections the receiving dequeue would drop (CppPythonTestingAndMonitoring-design.md, section
  // 11, "The FFI interface"; TestScheduler-design.md, the known-defect note), on
  // models/SystemTesting/injection, whose every injectable value has invalid bit patterns.

  val injectionDir: Os.Path = modelDir / "injection" / "sysml"
  val injectionFixtures: Os.Path = modelDir / "injection" / "qemu"

  def runInjectionCodegen(out: Os.Path): Reporter = {
    val model = TestUtil.getModel(Some(injectionDir / ".slang" / "top_impl_Instance.json"), None(), injectionDir, ISZ(), "sti", F)
    return runCodegenIn(out, injectionDir, F, model)
  }

  lazy val injectionGenerated: Os.Path = {
    val out = scratch / "injection-generated"
    val r = runInjectionCodegen(out)
    r.printMessages()
    assert(!r.hasError, "codegen of models/SystemTesting/injection reported errors")
    out / "microkit"
  }

  def controllerBridgeC(microkit: Os.Path): ops.StringOps = {
    val cs = Os.Path.walk(microkit / "components", F, F, (p: Os.Path) => p.ext == String("c"))
    val bridge = cs.filter((p: Os.Path) => ops.StringOps(p.read).contains("test_put_"))
    assert(bridge.size == 1, s"expected one controller C file with the accessors, found ${bridge.size}")
    return ops.StringOps(bridge(0).read)
  }

  "the controller refuses, before enqueueing, an injection the receiving dequeue would drop" in {
    val c = controllerBridgeC(injectionGenerated)
    // one exported validator per C type, over the static inline one the dequeue uses
    for (t <- ISZ[Predef.String]("SystemTestingInjection_Named_i", "SystemTestingInjection_Tagged_i")) {
      assert(c.contains(s"bool test_valid_$t(const $t *value) {"), s"no exported validator for $t")
      assert(c.contains(s"return ${t}_is_valid(value);"), s"test_valid_$t does not use ${t}_is_valid")
    }
    // deduplicated: Named_i serves three ports and two state variables
    val firstValid = c.stringIndexOf("bool test_valid_SystemTestingInjection_Named_i(const")
    assert(c.stringIndexOfFrom("bool test_valid_SystemTestingInjection_Named_i(const", firstValid + 1) < 0,
      "test_valid_SystemTestingInjection_Named_i is emitted more than once")
    // every putter checks first and reports whether it enqueued
    for (acc <- ISZ[Predef.String]("sndp_snd_msg", "sndp_snd_tagged", "rcvp_rcv_cfg", "rcvp_rcv_note",
                                   "sndp_snd_sv_name", "rcvp_rcv_sv_got")) {
      val at = c.stringIndexOf(s"bool test_put_$acc(")
      assert(at >= 0, s"no bool test_put_$acc")
      val body = ops.StringOps(c.substring(at, c.stringIndexOfFrom("\n}\n", at)))
      val guard = body.stringIndexOf("_is_valid(value)) {")
      val enqueue = body.stringIndexOf("_enqueue(")
      assert(guard >= 0 && guard < enqueue, s"test_put_$acc does not validate before it enqueues:\n${body.s}")
      assert(body.contains("return false;") && body.contains("return true;"), s"test_put_$acc does not report the outcome")
    }
  }

  // The model with every enum label `from` renamed `to`, in every enum's Enumerators property.
  def withEnumLabel(model: Aadl, from: Predef.String, to: Predef.String): Aadl = {
    def prop(p: ir.Property): ir.Property =
      if (p.name.name.nonEmpty && ops.StringOps(p.name.name(p.name.name.size - 1)).endsWith("Enumerators"))
        p(propertyValues = p.propertyValues.map((v: ir.PropertyValue) => v match {
          case ir.ValueProp(x) if x.value == from => ir.ValueProp(String(to))
          case _ => v
        }))
      else p
    def component(c: ir.Component): ir.Component =
      c(properties = c.properties.map(prop _), subComponents = c.subComponents.map(component _))
    return model(components = model.components.map(component _), dataComponents = model.dataComponents.map(component _))
  }

  // The model with its GUMBO state variables but no contracts: no initialize, compute or
  // integration clauses and no invariants, so no contract checks are generated, while the state
  // variables -- and their injection -- remain.
  def withoutContracts(model: Aadl): Aadl = {
    def annex(a: ir.Annex): ir.Annex = a.clause match {
      case g: ir.GclSubclause =>
        a(clause = g(initializes = None(), compute = None(), integration = None(), invariants = ISZ()))
      case _ => a
    }
    def component(c: ir.Component): ir.Component =
      c(annexes = c.annexes.map(annex _), subComponents = c.subComponents.map(component _))
    return model(components = model.components.map(component _))
  }

  "an enum label equal to a controller function is an error, but only for an enum codegen emits" in {
    val base = TestUtil.getModel(Some(injectionDir / ".slang" / "top_impl_Instance.json"), None(), injectionDir, ISZ(), "sti", F)
    val clash = "test_valid_SystemTestingInjection_Named_i"
    // Mode is a port type's field, so its enumerators are C identifiers
    val emitted = runCodegenIn(scratch / "enum-clash", injectionDir, F, withEnumLabel(base, "Idle", clash))
    assert(emitted.hasError && emitted.messages.elements.exists(m => ops.StringOps(m.text).contains(s"named '$clash'")),
      "a colliding label of an emitted enum was not reported")
    // Data_Model's IEEE754_Precision is not used by any port, so it is not emitted
    val unused = runCodegenIn(scratch / "enum-unused", injectionDir, F, withEnumLabel(base, "Simple", clash))
    assert(!unused.messages.elements.exists(m => ops.StringOps(m.text).contains(s"named '$clash'")),
      "a label of an enum that is never emitted was reported as a collision")
  }

  "every inspect setter checks its value before any side effect, and a container checks every field first" in {
    val rs = ops.StringOps((injectionGenerated / "crates" / "test_controller" / "src" / "system_tests" / "inspect.rs").read)
    def body(fn: Predef.String): ops.StringOps = {
      val at = rs.stringIndexOf(s"$fn(")
      assert(at >= 0, s"no $fn")
      return ops.StringOps(rs.substring(at, rs.stringIndexOfFrom("\n}\n", at)))
    }
    // a port: the check, then the batch end, then the send
    // each position must exist: a missing call is -1, which would pass a bare comparison
    def before(b: ops.StringOps, first: Predef.String, second: Predef.String): scala.Boolean = {
      val i = b.stringIndexOf(first)
      val j = b.stringIndexOf(second)
      i >= 0 && j >= 0 && i < j
    }
    val put = body("pub fn put_sndp_snd_msg")
    assert(before(put, "preflight_sndp_snd_msg(&value)", "end_setup_batch_sndp_snd_msg()"),
      s"put_sndp_snd_msg does not check before it ends the setup batch:\n${put.s}")
    // a state variable: the check, then the enqueue, and only then the pending value
    val sv = body("pub fn put_sndp_snd_sv_name")
    val pre = sv.stringIndexOf("preflight_sndp_snd_sv_name(&value)")
    val enq = sv.stringIndexOf("test_put_sndp_snd_sv_name(&mut v)")
    val pending = sv.stringIndexOf("observe::injected_sndp_snd_sv_name(v)")
    assert(0 <= pre && pre < enq && enq < pending, s"put_sndp_snd_sv_name is out of order:\n${sv.s}")
    // a setup batch's Some: the check before any of the batch's state
    val some = body("fn setup_some_rcvp_rcv_msg")
    assert(before(some, "preflight_sndp_snd_msg(&value)", "SETUP_NONE_rcvp_rcv_msg = false"),
      s"setup_some_rcvp_rcv_msg does not check before it changes the batch:\n${some.s}")
    // a container: every field is checked before the first setter runs
    val set = body("pub fn set_rcvp_rcv")
    val lastCheck = set.stringIndexOf("if !ok {")
    for (f <- ISZ[Predef.String]("preflight_sndp_snd_msg(v)", "preflight_sndp_snd_tagged(&s.tagged)",
                                 "preflight_rcvp_rcv_cfg(&s.cfg)", "preflight_rcvp_rcv_note(v)", "preflight_rcvp_rcv_sv_got(&s.sv_got)")) {
      val at = set.stringIndexOf(f)
      assert(0 <= at && at < lastCheck, s"set_rcvp_rcv does not check '$f' first:\n${set.s}")
    }
    assert(lastCheck >= 0 && before(set, "if !ok {", "setup_some_rcvp_rcv_msg(v)") && before(set, "if !ok {", "put_rcvp_rcv_cfg(s.cfg)"),
      s"set_rcvp_rcv applies a field before checking them all:\n${set.s}")
  }

  // Safe Rust cannot build an invalid Boolean or enum, so the C boundary is tested on the host: the
  // generated putters and validator wrappers, cut out of the controller's C file and compiled
  // against the generated queues, with the queues in ordinary memory.
  "the controller's putters refuse invalid Boolean, enum and String bytes and leave the queue untouched (host C)" in {
    val cc: scala.Option[Predef.String] = List("clang", "cc", "gcc").find(n => Os.proc(ISZ[String]("which", n)).run().ok)
    if (cc.isEmpty) cancel("no host C compiler")
    val c = controllerBridgeC(injectionGenerated)
    def fn(sig: Predef.String): Predef.String = {
      val at = c.stringIndexOf(sig)
      assert(at >= 0, s"no $sig")
      c.substring(at, c.stringIndexOfFrom("\n}\n", at) + 2).value
    }
    val dir = scratch / "injection-host"
    dir.removeAll()
    dir.mkdirAll()
    (dir / "printf.h").writeOver("")
    val tq = "sb_queue_SystemTestingInjection_Tagged_i_1"
    val sq = "sb_queue_SystemTestingInjection_Named_i_1"
    val harness =
      s"""#include <sb_aadl_types.h>
         |#include <$tq.h>
         |#include <$sq.h>
         |#include <stddef.h>
         |#include <stdint.h>
         |#include <stdio.h>
         |#include <string.h>
         |
         |static ${tq}_t tq;
         |static ${sq}_t sq;
         |volatile ${tq}_t *tc_sndp_snd_tagged_queue = &tq;
         |volatile ${sq}_t *tc_inj_sndp_snd_sv_name_queue = &sq;
         |
         |${fn("bool test_put_sndp_snd_tagged(")}
         |${fn("bool test_put_sndp_snd_sv_name(")}
         |${fn("bool test_valid_SystemTestingInjection_Tagged_i(")}
         |${fn("bool test_valid_SystemTestingInjection_Named_i(")}
         |
         |static int failures = 0;
         |#define CHECK(cond, what) do { if (!(cond)) { failures++; printf("FAIL %s\\n", what); } } while (0)
         |
         |int main(void) {
         |  ${tq}_init(&tq);
         |  ${sq}_init(&sq);
         |  SystemTestingInjection_Tagged_i v;
         |  memset(&v, 0, sizeof v);
         |  v.tag[0] = 'a';
         |  v.n = 1;
         |  v.on = true;
         |  v.mode = Run;
         |  CHECK(test_valid_SystemTestingInjection_Tagged_i(&v), "a valid record is invalid");
         |  CHECK(test_put_sndp_snd_tagged(&v), "a valid record was refused");
         |  CHECK(tq.numSent == 1, "a valid record was not enqueued");
         |
         |  // a Boolean byte 2 and an enum 5, by byte copy: assigning to a C bool would normalize it
         |  const unsigned char two = 2;
         |  const uint32_t five = 5;
         |  SystemTestingInjection_Tagged_i bad[2];
         |  bad[0] = v;
         |  memcpy((unsigned char *) &bad[0] + offsetof(SystemTestingInjection_Tagged_i, on), &two, 1);
         |  bad[1] = v;
         |  memcpy((unsigned char *) &bad[1] + offsetof(SystemTestingInjection_Tagged_i, mode), &five, sizeof five);
         |  for (int i = 0; i < 2; i++) {
         |    ${tq}_t before = tq;
         |    CHECK(!test_valid_SystemTestingInjection_Tagged_i(&bad[i]), i == 0 ? "bool 2 is valid" : "enum 5 is valid");
         |    CHECK(!test_put_sndp_snd_tagged(&bad[i]), i == 0 ? "bool 2 was enqueued" : "enum 5 was enqueued");
         |    CHECK(memcmp(&before, &tq, sizeof tq) == 0, "a refused record changed the queue");
         |  }
         |
         |  // a String with no NUL in bounds; one whose NUL is the last byte is valid
         |  SystemTestingInjection_Named_i u;
         |  memset(u.text, 'x', sizeof u.text);
         |  ${sq}_t sbefore = sq;
         |  CHECK(!test_valid_SystemTestingInjection_Named_i(&u), "an unterminated String is valid");
         |  CHECK(!test_put_sndp_snd_sv_name(&u), "an unterminated String was enqueued");
         |  CHECK(memcmp(&sbefore, &sq, sizeof sq) == 0, "a refused String changed the queue");
         |  u.text[sizeof u.text - 1] = 0;
         |  CHECK(test_put_sndp_snd_sv_name(&u), "a String terminated in its last byte was refused");
         |  CHECK(sq.numSent == 1, "a String terminated in its last byte was not enqueued");
         |
         |  printf("%d failures\\n", failures);
         |  return failures == 0 ? 0 : 1;
         |}
         |""".stripMargin
    (dir / "harness.c").writeOver(harness)
    val types = injectionGenerated / "types"
    val queues = Os.Path.walk(types / "src", F, F, (p: Os.Path) => p.ext == String("c"))
    val exe = dir / "harness"
    val build = Os.proc(ISZ[String](cc.get, "-std=c11", "-D_FORTIFY_SOURCE=0", "-Wall", "-Wno-unused-function",
      s"-I${(types / "include").value}", s"-I${dir.value}", "-o", exe.value, (dir / "harness.c").value) ++
      (for (q <- queues) yield q.value)).run()
    assert(build.ok, s"the host harness does not build:\n${build.out}\n${build.err}")
    val run = Os.proc(ISZ[String](exe.value)).run()
    assert(run.ok, s"the host harness failed:\n${run.out}\n${run.err}")
  }

  /** A rejected injection: exactly its one FAIL, the test's own `verified:` marker after its
    * unchanged-state assertions, and no other failure or violation. */
  def rejectedOnly(r: Run, test: Predef.String, target: Predef.String): Unit = {
    failsWith(r, s"injection::$test", s"injection into $target", "rejected: not a valid")
    val o = r(s"injection::$test")
    assert(o.has(s"verified: $test"), s"$test: the unchanged-state assertions did not all hold:\n${o.lines.mkString("\n")}")
    assert(!o.has("also failed") && !o.has("VIOLATION"), s"$test: more than the rejection failed:\n${o.lines.mkString("\n")}")
  }

  // Opt-in: needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo.
  "under QEMU: an injection the receiving dequeue would drop fails the test and changes nothing" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")
    def build(name: Predef.String, model: Aadl): Os.Path = {
      val out = scratch / name
      val r = runCodegenIn(out, injectionDir, F, model)
      r.printMessages()
      assert(!r.hasError, s"codegen failed ($name)")
      val microkit = out / "microkit"
      (injectionFixtures / "sndp_snd_app.rs").copyOverTo(microkit / "crates" / "sndp_snd" / "src" / "component" / "sndp_snd_app.rs")
      (injectionFixtures / "rcvp_rcv_app.rs").copyOverTo(microkit / "crates" / "rcvp_rcv" / "src" / "component" / "rcvp_rcv_app.rs")
      (injectionFixtures / "tests.rs").copyOverTo(microkit / "crates" / "test_controller" / "src" / "system_tests" / "tests.rs")
      microkit
    }
    val model = TestUtil.getModel(Some(injectionDir / ".slang" / "top_impl_Instance.json"), None(), injectionDir, ISZ(), "sti", F)
    val withChecks = build("injection-qemu", model)
    // rejection does not depend on the contract checks: with them on, switched off at run time
    // (GUMBO_CHECKS=off), and not generated at all (the model without its GUMBO contracts)
    val runs = ISZ[(Predef.String, Os.Path, ISZ[(String, String)])](
      ("checks on", withChecks, ISZ()),
      ("GUMBO_CHECKS=off", withChecks, ISZ((String("GUMBO_CHECKS"), String("off")))),
      ("no checks generated", build("injection-qemu-nochecks", withoutContracts(model)), ISZ()))
    // the state variables keep the observers crate, with an empty component layer: nothing reported
    val layer = ops.StringOps((runs(2)._2 / "crates" / "observers" / "src" / "components.rs").read)
    assert(!layer.contains("out.report("), "the model without contracts still has contract checks")
    for (run <- runs) {
      println(s"---- ${run._1}")
      val d = runSystemTests(run._2, ISZ(), run._3)
      assert(d.has("DONE  matched=9 passed=2 failed=7 init=ok"), s"unexpected totals (${run._1})")
      rejectedOnly(d, "rejected_state_keeps_the_state", "sndp_snd.name (SystemTestingInjection::Named_i)")
      rejectedOnly(d, "rejected_event_port_sends_nothing", "sndp_snd_msg (SystemTestingInjection::Named_i)")
      rejectedOnly(d, "rejected_record_sends_nothing", "sndp_snd_tagged (SystemTestingInjection::Tagged_i)")
      // two rejections in one test: the second is reported as INFO, and is the only other line allowed
      val two = d("injection::rejected_unconnected_inputs_send_nothing")
      failsWith(d, "injection::rejected_unconnected_inputs_send_nothing", "injection into rcvp_rcv_cfg")
      assert(two.count("also failed") == 1 && two.has("also failed: injection into rcvp_rcv_note") &&
        !two.has("VIOLATION") && two.has("verified: rejected_unconnected_inputs_send_nothing"),
        s"rejected_unconnected_inputs_send_nothing: more than its two rejections (${run._1}):\n${two.lines.mkString("\n")}")
      rejectedOnly(d, "rejected_event_some_in_a_container", "sndp_snd_msg (SystemTestingInjection::Named_i)")
      rejectedOnly(d, "rejected_while_a_valid_value_is_pending", "sndp_snd.name (SystemTestingInjection::Named_i)")
      rejectedOnly(d, "rejected_container_applies_nothing", "rcvp_rcv.got (SystemTestingInjection::Named_i)")
      passes(d, "injection::edge_values_are_accepted")
      passes(d, "injection::valid_container_applies_everything")
    }
  }

  "a generated String strategy always terminates the String" in {
    val gens = Os.Path.walk(injectionGenerated / "crates", F, F, (p: Os.Path) => p.name == String("generators.rs"))
    assert(gens.nonEmpty, "no generators.rs")
    for (g <- gens) {
      val text = ops.StringOps(g.read)
      val at = text.stringIndexOf("pub fn Base_Types_String_strategy_default(")
      if (at >= 0) {
        val fn = ops.StringOps(text.substring(at, text.stringIndexOfFrom("\n}\n", at)))
        assert(fn.contains("s[n] = 0;"), s"$g: the default String strategy does not terminate:\n${fn.s}")
      }
    }
  }

  "a thread connected directly to itself is rejected" in {
    // reroute the feedback edge dst1.ack -> src.ack to come from src itself
    val src = ISZ[String]("top_impl_Instance", "srcp", "src")
    val r = runCodegen(scratch / "self", F,
      withConnectionFrom(loadModel(), src :+ "ack", src, src :+ "val"))
    val selfErrors = r.messages.filter((m: org.sireum.message.Message) => m.isError &&
      ops.StringOps(m.text).contains("A component cannot be connected directly to itself but src is (val -> ack)"))
    assert(selfErrors.size == 1, s"expected one error for a thread connected to itself, got ${selfErrors.size}")
  }

  "a composition may leave threads out: the schedule check passes over them, and codegen warns about feeding writes" in {
    // `partial` covers src and dst2; dst1, which runs between them and writes ack (read by
    // src), is left out
    val r = runCodegen(scratch / "partial")
    assert(!r.hasError, "codegen failed")
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isWarning &&
      ops.StringOps(m.text).contains("d1p_dst is not in composition 'partial' but writes ack, which srcp_src in it reads")),
      "no warning that a left-out thread writes what the composition reads")
    // `head` reads dst2's output but never fires it; dst2 feeds nothing head reads, so no
    // feed warning.  Both warnings count only aliases a property reads (Noted, Untracked).
    assert(ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isWarning &&
      ops.StringOps(m.text).contains("d2p_dst is named in composition 'head' but its schema never fires it")),
      "no warning that a composition names a thread its schema never fires")
    assert(!ops.ISZOps(r.messages).exists((m: org.sireum.message.Message) => m.isWarning &&
      ops.StringOps(m.text).contains("in composition 'head' but writes")),
      "a feed warning for a thread whose output head does not read")
    val partial = ops.StringOps((scratch / "partial" / "microkit" / "crates" / "observers" / "src" / "sys_partial.rs").read)
    assert(partial.contains("if !COMPONENT_TRANSITIONS.iter().any(|&(t_th, _, _)| th == Some(t_th)) {"),
      "the schedule check does not pass over threads the composition leaves out")
    assert(!partial.contains("crate::Thread::d1p_dst, "), "dst1 got a transition in a composition that leaves it out")
  }

  "each generated layer can be switched, and only those" in {
    val observe = read("crates/test_controller/src/system_tests/observe.rs")
    assert(observe.contains("pub fn set_gumbo(on: bool)"), "no GUMBO switch")
    assert(observe.contains("pub fn set_sysverif(on: bool)"), "no system-verification switch")
    assert(observe.contains("pub const Echoed: &str = \"Echoed\";"), "no constant naming the Echoed property")
    val mk = read("system.mk")
    // each named, so GUMBO_CHECKS=off and SYSVERIF_CHECKS=off do not hash alike
    assert(mk.contains("GUMBO_CHECKS=${GUMBO_CHECKS} SYSVERIF_CHECKS=${SYSVERIF_CHECKS}"),
      "the switches are not in the rebuild hash, by name")
  }

  "the shipping build does not compile the test controller, and the system proofs leave it out" in {
    val ctrl = "test_controller_process_test_controller_thread"
    val mk = read("system.mk")
    val images = ops.StringOps(mk.substring(mk.stringIndexOf("IMAGES := "), mk.size))
    val imagesDecl = images.substring(0, images.stringIndexOf("\n\n"))
    assert(!ops.StringOps(imagesDecl).contains(ctrl), "system.mk builds the test controller by default")
    assert(ops.StringOps(imagesDecl).contains("$(EXTRA_IMAGES)"), "system.mk has no hook for variant-only images")
    assert(read("test_scheduler.mk").contains(s"export EXTRA_IMAGES := $ctrl.elf ${ctrl}_MON.elf"),
      "the test variant does not add the test controller's images")
    for (comp <- ISZ[String]("nominal", "partial", "head")) {
      val actions = read(s"crates/sys_${comp}_proof/src/actions.rs")
      assert(!actions.contains("test_controller"), s"the $comp system proof models the test controller")
      val state = read(s"crates/sys_${comp}_proof/src/system_state.rs")
      assert(!state.contains("sv_last"), s"the $comp system proof models the synthetic sv_ ports")
    }
    // the synthetic sv_ ports get no test accessors
    assert(!read("crates/srcp_src/src/test/util/test_apis.rs").contains("get_sv_"),
      "the component test API exposes a synthetic port")
  }

  "the image that ships has no test controller, and the test variant keeps its pad where production has it" in {
    // generated without --runtime-monitoring: no monitor rebuilt "normal", so the test
    // scheduler must strip its controller from it itself
    val normal = read("meta.py")
    assert(!normal.contains("test_controller"), "the default image contains the test controller")
    // nor the state variables' regions, which would make the threads publish their state
    assert(!normal.contains("srcp_src_sv_last"), "the default image carries the sv_ regions")
    val test = read("test_scheduler.meta.py")
    assert(test.contains("test_controller"), "the test variant has no test controller")
    def padLast(meta: ops.StringOps): B = {
      val sched = ops.StringOps(meta.substring(meta.stringIndexOf("user_schedule = schedule("), meta.size))
      val body = sched.substring(0, sched.stringIndexOf(")\n"))
      return ops.StringOps(ops.StringOps(body).trim).endsWith("ts_pad")
    }
    assert(padLast(normal) == padLast(test), "the test variant puts the pad elsewhere than production")
  }

  "with runtime monitoring too, the test variant keeps its pad where the shipped image has it" in {
    // a monitor rebuilds the shipped schedule with the pad first; the test variant must follow
    val r = runCodegen(scratch / "rm-pad", T)
    assert(!r.hasError, "codegen failed")
    val dir = scratch / "rm-pad" / "microkit"
    def firstSlot(meta: Predef.String): Predef.String = {
      val m = ops.StringOps(meta)
      val sched = ops.StringOps(m.substring(m.stringIndexOf("user_schedule = schedule("), m.size))
      return ops.StringOps(sched.substring(0, sched.stringIndexOf(")\n"))).split((c: C) => c == C('\n'))(1).value.trim
    }
    assert(firstSlot((dir / "meta.py").read.value) == "ts_pad,", "the shipped image does not start with the pad")
    assert(firstSlot((dir / "test_scheduler.meta.py").read.value) == "ts_pad,",
      "the test variant puts the pad elsewhere than the shipped image")
    // a monitor drains each event port at the start of a run and keeps the latest, as the
    // controller does -- one element per run would leave the rest to arrive later as new events
    val mon = ops.StringOps((dir / "crates" / "sys_nominal_monitor" / "src" / "component" /
      "sys_nominal_monitor_process_sys_nominal_monitor_thread_app.rs").read)
    assert(mon.contains("while let Some(v) = api.get_srcp_src_val() {"), "a monitor takes one event per run")
    assert(!mon.contains("if let Some(v) = api.get_srcp_src_val() {"), "a monitor takes one event per run")
    // a pure event port read by a contract and by a composition: one getter type, Option of
    // the empty payload, polled through the bool API (`Pinged`, src's `pinged`)
    assert(mon.contains("while api.get_srcp_src_ping() {"), "the composition's pure event port is not polled through its bool API")
    val lib = ops.StringOps((dir / "crates" / "observers" / "src" / "lib.rs").read)
    assert(lib.contains("fn get_srcp_src_ping(&mut self) -> Option<"), "a pure event port's getter is not Option of its payload")
    assert(lib.contains("fn get_recv_d1p_dst_ping(&mut self) -> Option<"), "the received pure event alias is not Option of its payload")
  }

  "a monitor polls a pure event port a contract reads through its bool API" in {
    // the contract (GUMBOX) reads a pure event port as Option<payload>; the monitor's API
    // returns bool.  The poll must follow the port kind, not the getter's type, or the
    // monitor crate does not compile (gumbo-verus/pure_event_port).  Through testResources, which
    // clones INSPECTA-models if it is not there yet -- this suite can run alone (CI's QEMU job)
    val dir = MicrokitTestUtil.testResources.modelsDir / "micro-examples" / "microkit" /
      "gumbo-verus" / "pure_event_port" / "sysml"
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "pep", F)
    val out = scratch / "pure-event"
    val r = runCodegenIn(out, dir, T, model)
    assert(!r.hasError, "codegen failed")
    val app = ops.StringOps((out / "microkit" / "crates" / "gumbo_monitor" / "src" / "component" /
      "gumbo_monitor_process_gumbo_monitor_thread_app.rs").read)
    assert(app.contains("while api.get_snd_p_snd_evt() {"), "the pure event port is not polled through its bool API")
    assert(!app.contains("while let Some(v) = api.get_snd_p_snd_evt()"), "the pure event port is polled as event data")
    // Opt-in, as the QEMU tests: the monitor image must actually build
    if (Os.env("HAMR_ST_QEMU").nonEmpty || Os.prop("HAMR_ST_QEMU").nonEmpty) {
      val build = Os.proc(ISZ[String]("make", "-C", (out / "microkit").value, "CONFIG=gumbo_monitor.mk",
        "RUST_MAKE_TARGET=build-release")).run()
      assert(build.ok, s"the gumbo monitor image does not build:\n${build.out}\n${build.err}")
    }
  }

  "with runtime monitoring, contracts without state variables still get the GUMBO and composition monitors" in {
    // the monitors check a thread's contracts over its ports alone; they used to be gated on
    // state variables, and a model with none got only the userland monitor, silently
    val dir = modelDir / "stateless" / "sysml"
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "sts", F)
    val out = scratch / "stateless"
    val r = runCodegenIn(out, dir, T, model)
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    val monitors = ISZ[Predef.String]("gumbo_monitor", "sys_nominal_monitor", "sys_head_monitor")
    for (m <- monitors) {
      assert((microkit / "crates" / m).exists, s"no $m crate")
      assert((microkit / s"$m.mk").exists, s"no $m variant")
    }
    assert((microkit / "crates" / "observers").exists, "no observers crate")
    // every thread has an event output, so the match on Thread in note_dispatch covers them
    // all: a catch-all arm would be unreachable, and rustc warns about it
    val app = ops.StringOps((microkit / "crates" / "gumbo_monitor" / "src" / "component" /
      "gumbo_monitor_process_gumbo_monitor_thread_app.rs").read)
    val begin = app.stringIndexOf("pub fn note_dispatch(")
    assert(begin >= 0, "no note_dispatch")
    val noteDispatch = ops.StringOps(app.substring(begin, app.stringIndexOfFrom("\n}\n", begin)))
    assert(noteDispatch.contains("observers::Thread::d2p_dst =>"), "note_dispatch does not cover every thread")
    assert(!noteDispatch.contains("_ => {}"), "note_dispatch has an unreachable catch-all arm")
    // Opt-in, as the QEMU tests: the monitor images must actually build
    if (Os.env("HAMR_ST_QEMU").nonEmpty || Os.prop("HAMR_ST_QEMU").nonEmpty) {
      for (m <- monitors) {
        val build = Os.proc(ISZ[String]("make", "-C", microkit.value, s"CONFIG=$m.mk",
          "RUST_MAKE_TARGET=build-release")).run()
        assert(build.ok, s"the $m image does not build:\n${build.out}\n${build.err}")
      }
    }
  }

  "with runtime monitoring, compositions over threads without contracts still get their monitors" in {
    // the system layer reads ports and state variables, not the threads' contracts; the
    // sys-assert monitors used to be built on the GUMBO monitor's generated code, so a model
    // with no thread contracts got no monitor at all, silently
    val dir = modelDir / "compositions-only" / "sysml"
    val model = TestUtil.getModel(Some(dir / ".slang" / "top_impl_Instance.json"), None(), dir, ISZ(), "sco", F)
    val out = scratch / "compositions-only"
    val r = runCodegenIn(out, dir, T, model)
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    val crates = microkit / "crates"
    val monitors = ISZ[Predef.String]("sys_nominal_monitor", "sys_head_monitor")
    for (m <- monitors) {
      assert((crates / m).exists, s"no $m crate")
      assert((microkit / s"$m.mk").exists, s"no $m variant")
      val app = ops.StringOps((crates / m / "src" / "component" / s"${m}_process_${m}_thread_app.rs").read)
      assert(app.contains("pub fn sys_assert_monitor<"), s"$m has no sys_assert_monitor")
      assert(!app.contains("gumbo_monitor"), s"$m refers to the GUMBO layer, which the model does not have")
      assert(app.contains("let run = self.sync.begin(api);\n    self.sys_assert_monitor(api, &run);"), s"$m's timeTriggered does not start the run and check")
    }
    // no thread contracts: no GUMBO monitor, and an observers crate with the system layer only
    assert(!(crates / "gumbo_monitor").exists, "a GUMBO monitor for a model without thread contracts")
    assert((crates / "observers").exists, "no observers crate")
    assert(!(crates / "observers" / "src" / "components.rs").exists, "a component layer without thread contracts")
    // the test controller hosts the system layer too
    assert((crates / "test_controller" / "src" / "system_tests" / "observe.rs").exists, "the test controller hosts no checks")
    // Opt-in, as the QEMU tests: each monitor image builds, validates the schedule, and runs
    // clean -- the stub behaviour sends nothing, so every assertion holds
    if (Os.env("HAMR_ST_QEMU").nonEmpty || Os.prop("HAMR_ST_QEMU").nonEmpty) {
      val violations = List("SYS ASSERT VIOLATION", "SCHEDULE CONFORMANCE VIOLATION", "conformance check failed",
        "panicked", "PANIC")
      for (m <- monitors) {
        val log = boot(microkit, s"$m.mk", 30)
        val bad = log.split('\n').filter(l => violations.exists(v => l.contains(v)))
        assert(bad.isEmpty, s"$m reported:\n${bad.take(12).mkString("\n")}")
        assert(log.contains("Schedule conformance check passed"), s"$m: the schedule was not validated")
      }
    }
  }

  "run-tests.cmd rejects a filter make would rewrite" in {
    // make expands `$` in the value it hashes and hands on, and the hash's echo reads `\`
    for (f <- ISZ[Predef.String]("a$b", "a\\c")) {
      val r = Os.proc(ISZ[String](sireum.value, "slang", "run", (generated / "bin" / "run-tests.cmd").value, String(f))).run()
      assert(!r.ok, s"run-tests.cmd accepted the filter '$f'")
      assert(r.err.value.contains("a test filter cannot contain"), s"no reason given for the filter '$f':\n${r.out}\n${r.err}")
    }
  }

  "meta.py's plugin contributions are regenerated, not written once" in {
    // the state-variable injection regions depend on the model, so they sit in a marker
    // region of their own, as does the test-selection block
    val test = read("test_scheduler.meta.py")
    val begin = test.stringIndexOf("BEGIN META TEMPLATE MARKER")
    val end = test.stringIndexOf("END META TEMPLATE MARKER")
    assert(begin >= 0 && end > begin, "no template marker region")
    assert(ops.StringOps(test.substring(begin, end)).contains("inj_srcp_src_sv_last = MemoryRegion("),
      "the injection regions are outside the template marker region")
    val tBegin = test.stringIndexOf("BEGIN META TAIL MARKER")
    val tEnd = test.stringIndexOf("END META TAIL MARKER")
    assert(tBegin >= 0 && tEnd > tBegin && ops.StringOps(test.substring(tBegin, tEnd)).contains("TEST SELECTION"),
      "the test-selection block is outside the tail marker region")
  }

  // ------------------------------------------------------------------------------------------
  // The host driver's verdict, from crafted serial output
  // ------------------------------------------------------------------------------------------

  /** Runs the generated run-tests.cmd with `console` standing in for the serial output
    * (RUN_TESTS_TARGET_CMD), so its stop condition and verdict run without an SDK or QEMU.
    * `later`, if given, is printed three seconds after `console` -- long enough for the driver
    * to have stopped the run if it was going to stop it early.  Returns whether the run passed,
    * and everything it printed.  Cancelled on Windows: there is no Microkit SDK for it, so
    * run-tests.cmd never runs there, and its POSIX shell driver does not survive Windows'
    * command-line quoting. */
  def verdict(args: ISZ[String], console: Predef.String, later: Predef.String = "",
              env: ISZ[(String, String)] = ISZ()): (scala.Boolean, Predef.String) = {
    if (Os.isWin) {
      cancel("run-tests.cmd needs a Microkit SDK, which is not available on Windows")
    }
    val dir = Os.tempDirFix("hamr-st-console")
    val first = dir / "first.txt"
    val second = dir / "second.txt"
    first.writeOver(console)
    second.writeOver(later)
    val target = s"cat '${first.value}'; sleep 3; cat '${second.value}'; sleep 600"
    val r = Os.proc(ISZ[String](sireum.value, "slang", "run", (generated / "bin" / "run-tests.cmd").value) ++ args)
      .env(ISZ[(String, String)]((String("RUN_TESTS_TARGET_CMD"), String(target))) ++ env).run()
    dir.removeAll()
    (r.ok, r.out.value + r.err.value)
  }

  val table: Predef.String = "TEST | LIST  nominal::a\nTEST | LIST  nominal::b\n"

  "a test message that mentions DONE does not stop the run before the real DONE" in {
    val (ok, out) = verdict(ISZ[String](),
      console = table + "TEST | BEGIN nominal::a\nTEST | INFO  waiting for TEST | DONE  matched=1 passed=1 failed=0 init=ok\n",
      later = "TEST | PASS  nominal::a\nTEST | BEGIN nominal::b\nTEST | PASS  nominal::b\n" +
        "TEST | DONE  matched=2 passed=2 failed=0 init=ok\n")
    assert(ok, s"the run was stopped at the INFO line, before the real DONE:\n$out")
    assert(out.contains("OK: 2 of 2 tests passed"), out)
  }

  "a run that reaches the QEMU bound says so, and QEMU_TIMEOUT sets the bound" in {
    val (ok, out) = verdict(ISZ[String](), console = table + "TEST | BEGIN nominal::a\n",
      env = ISZ[(String, String)]((String("QEMU_TIMEOUT"), String("5"))))
    assert(!ok, s"a run with no DONE passed:\n$out")
    assert(out.contains("the QEMU bound of 5 s was reached"), s"the verdict does not name the bound:\n$out")
    val (badOk, badOut) = verdict(ISZ[String](), console = table,
      env = ISZ[(String, String)]((String("QEMU_TIMEOUT"), String("soon"))))
    assert(!badOk && badOut.contains("QEMU_TIMEOUT must be a positive number"), s"a malformed QEMU_TIMEOUT was accepted:\n$badOut")
  }

  "the serial log is kept, with the components' own output, and SERIAL_LOG moves it" in {
    val console = table + "consumer: consumed value=42\nTEST | DONE  matched=0 passed=0 failed=0 init=ok list=1\n"
    val (_, out) = verdict(ISZ[String]("--list"), console)
    val kept = generated / "build" / "system-tests" / "serial.log"
    assert(kept.exists && ops.StringOps(kept.read).contains("consumer: consumed value=42"),
      s"the serial log was not kept at $kept:\n$out")
    assert(out.contains(s"Serial log: $kept"), s"the driver does not print where the log is:\n$out")
    val elsewhere = Os.tempDirFix("hamr-st-serial") / "serial.log"
    val (_, out2) = verdict(ISZ[String]("--list"), console,
      env = ISZ[(String, String)]((String("SERIAL_LOG"), elsewhere.string)))
    assert(elsewhere.exists && ops.StringOps(elsewhere.read).contains("consumer: consumed value=42"),
      s"SERIAL_LOG did not move the log:\n$out2")
    elsewhere.up.removeAll()
  }

  "a listing verdict fails a run that asked for tests" in {
    val (ok, out) = verdict(ISZ[String](), table + "TEST | DONE  matched=2 passed=0 failed=0 init=ok list=1\n")
    assert(!ok, s"a list=1 verdict passed a run that asked for tests:\n$out")
    assert(out.contains("only listed the tests"), out)
  }

  "a run that asked for a listing fails if the image ran the tests" in {
    val (ok, out) = verdict(ISZ[String]("--list"),
      table + "TEST | BEGIN nominal::a\nTEST | PASS  nominal::a\nTEST | BEGIN nominal::b\nTEST | PASS  nominal::b\n" +
        "TEST | DONE  matched=2 passed=2 failed=0 init=ok\n")
    assert(!ok, s"--list passed a run that ran the tests:\n$out")
    assert(out.contains("--list was requested"), out)
  }

  "a listing passes only when it is well formed" in {
    val good = table + "TEST | DONE  matched=2 passed=0 failed=0 init=ok list=1\n"
    val (ok, out) = verdict(ISZ[String]("--list"), good)
    assert(ok && out.contains("OK: listed 2 test(s)"), s"a well-formed listing failed:\n$out")

    def rejects(console: Predef.String, why: Predef.String): Unit = {
      val (ok, out) = verdict(ISZ[String]("--list"), console)
      assert(!ok, s"a listing that $why passed:\n$out")
    }
    rejects(table + "TEST | DONE  matched=2 passed=0 failed=1 init=ok list=1\n", "reports a failure")
    rejects(table + "TEST | DONE  matched=2 passed=0 failed=0 init=failed list=1\n", "reports a broken initialization")
    rejects("TEST | LIST  nominal::a\nTEST | DONE  matched=2 passed=0 failed=0 init=ok list=1\n",
      "lost a line of its table")
  }

  // ------------------------------------------------------------------------------------------
  // Under QEMU
  // ------------------------------------------------------------------------------------------

  /** One system test's verdict and the TEST lines between its BEGIN and its verdict. */
  case class Outcome(passed: scala.Boolean, lines: List[Predef.String]) {
    def has(s: Predef.String): scala.Boolean = lines.exists(_.contains(s))
    def count(s: Predef.String): Int = lines.count(_.contains(s))
  }

  case class Run(tests: scala.collection.immutable.Map[Predef.String, Outcome], lines: List[Predef.String]) {
    def apply(name: Predef.String): Outcome = {
      assert(tests.contains(name), s"$name did not run")
      tests(name)
    }
    def has(s: Predef.String): scala.Boolean = lines.exists(_.contains(s))
  }

  /** Groups the TEST lines by the test that printed them -- from its BEGIN to the next BEGIN
    * or DONE, which includes its FAIL line -- and takes its verdict from its PASS line. */
  def parse(out: Predef.String): Run = {
    val lines = out.replace("\r", "").split('\n').toList.filter(_.startsWith("TEST | "))
    var tests = scala.collection.immutable.Map[Predef.String, Outcome]()
    var current: scala.Option[Predef.String] = scala.None
    var acc: List[Predef.String] = Nil
    def close(): Unit = current.foreach { n =>
      tests = tests + (n -> Outcome(passed = acc.exists(_.startsWith("TEST | PASS  ")), lines = acc.reverse))
    }
    for (l <- lines) {
      if (l.startsWith("TEST | BEGIN ")) {
        close()
        current = scala.Some(l.stripPrefix("TEST | BEGIN ").trim)
        acc = Nil
      } else if (l.startsWith("TEST | DONE ")) {
        close()
        current = scala.None
      } else if (current.nonEmpty) {
        acc = l :: acc
      }
    }
    Run(tests, lines)
  }

  lazy val sireum: Os.Path = TestUtil.getSireum

  /** Builds and runs the system tests under QEMU with `env`, via the generated host driver. */
  def runSystemTests(microkit: Os.Path, args: ISZ[String], env: ISZ[(String, String)]): Run = {
    val r = Os.proc(ISZ[String](sireum.value, "slang", "run", (microkit / "bin" / "run-tests.cmd").value) ++ args)
      .env(env).run()
    val out = r.out.value
    println(out.split('\n').filter(l => l.startsWith("TEST | ") || l.startsWith("OK") || l.startsWith("FAILED")).mkString("\n"))
    assert(out.contains("TEST | DONE"), s"the run produced no DONE line:\n${r.out}\n${r.err}")
    parse(out)
  }

  def failsWith(r: Run, test: Predef.String, expected: Predef.String*): Unit = {
    val o = r(test)
    assert(!o.passed, s"$test passed")
    assert(o.count("TEST | FAIL  ") == 1, s"$test printed ${o.count("TEST | FAIL  ")} FAIL lines:\n${o.lines.mkString("\n")}")
    for (e <- expected) assert(o.has(e), s"$test: no line containing '$e':\n${o.lines.mkString("\n")}")
  }

  def passes(r: Run, test: Predef.String, expected: Predef.String*): Unit = {
    val o = r(test)
    assert(o.passed, s"$test failed:\n${o.lines.mkString("\n")}")
    for (e <- expected) assert(o.has(e), s"$test: no line containing '$e':\n${o.lines.mkString("\n")}")
  }

  def installFixtures(microkit: Os.Path): Unit = {
    (fixtures / "srcp_src_app.rs").copyOverTo(microkit / "crates" / "srcp_src" / "src" / "component" / "srcp_src_app.rs")
    (fixtures / "d1p_dst_app.rs").copyOverTo(microkit / "crates" / "d1p_dst" / "src" / "component" / "d1p_dst_app.rs")
    (fixtures / "d2p_dst_user.c").copyOverTo(microkit / "components" / "d2p_dst" / "src" / "d2p_dst_user.c")
    (fixtures / "tests.rs").copyOverTo(microkit / "crates" / "test_controller" / "src" / "system_tests" / "tests.rs")
  }

  /** Boots `config` under QEMU for `seconds` and returns the console log. */
  def boot(microkit: Os.Path, config: Predef.String, seconds: Int): Predef.String = {
    val build = Os.proc(ISZ[String]("make", "-C", microkit.value, s"CONFIG=$config", "RUST_MAKE_TARGET=build-release")).run()
    assert(build.ok, s"$config did not build:\n${build.out}\n${build.err}")
    val log = scratch / s"$config.log"
    val driver =
      """set -u
        |"$@" > "$LOG" 2>&1 &
        |mpid=$!
        |sleep "$SECS"
        |pkill -P $mpid 2>/dev/null
        |kill $mpid 2>/dev/null
        |wait $mpid 2>/dev/null
        |exit 0""".stripMargin
    Os.proc(ISZ[String]("sh", "-c", driver, "sh", "make", "-C", microkit.value, s"CONFIG=$config",
      "RUST_MAKE_TARGET=build-release", "qemu"))
      .env(ISZ(("LOG", log.value), ("SECS", seconds.toString))).timeout((seconds + 60) * 1000).run()
    log.read.value.replace("\r", "")
  }

  // Opt-in: needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo, and takes several minutes.
  "under QEMU: a contract violation fails the test that caused it, and the switches, expectations and watchdog behave" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")

    val out = scratch / "qemu"
    val r = runCodegen(out)
    r.printMessages()
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    installFixtures(microkit)

    // ---- default build: both layers live and on
    val d = runSystemTests(microkit, ISZ(), ISZ())
    assert(d.has("DONE  matched=46 passed=33 failed=13 init=ok"), "unexpected totals")
    passes(d, "checks::nominal_frame")
    // one FAIL for two violations: src's guarantee and the composition's assertion
    // an unexpected violation says which part of the contract failed (src sends 14 for 13: echo)
    failsWith(d, "checks::thread_and_system_violation",
      "VIOLATION CEP_Post srcp_src", "VIOLATION SysAssert nominal/Echoed", "contract violation (2 in this test)",
      "TEST | INFO  srcp_src: guarantee echo is false")
    passes(d, "checks::expected_violations_pass",
      "expected violation: CEP_Post srcp_src", "expected violation: SysAssert nominal/Echoed")
    // an expected one, like its pre/post values, is not explained
    assert(!d("checks::expected_violations_pass").has("is false"), "an expected violation was explained")
    failsWith(d, "checks::expected_but_absent", "expected violation did not occur: CepPost(srcp_src)")
    // identical expectations are each met by an occurrence of their own
    passes(d, "checks::expected_twice_occurs_twice", "expected violation: CEP_Post srcp_src")
    assert(d("checks::expected_twice_occurs_twice").count("expected violation: CEP_Post srcp_src") == 2,
      "two identical expectations: expected two occurrences")
    failsWith(d, "checks::expected_twice_occurs_once", "expected violation did not occur: CepPost(srcp_src)")
    // sys_check_eq! records the failure and returns false; the test runs on
    failsWith(d, "checks::sys_check_records_without_returning",
      "inspect::get_srcp_src_sv_last() == Some(mode)")
    passes(d, "checks::taken_violations_pass")
    // a negative test leaves nothing behind
    passes(d, "checks::nominal_after_negative")
    assert(!d("checks::nominal_after_negative").has("VIOLATION"), "a violation leaked into the next test")
    // a broken assumption is a violation, and its dispatch is rejected: src does not run (D36)
    passes(d, "checks::assumption_not_met_rejects_the_dispatch",
      "expected violation: CEP_Pre srcp_src", "not dispatched at hp=")
    assert(!d("checks::assumption_not_met_rejects_the_dispatch").has("CEP_Post srcp_src"),
      "a rejected dispatch was checked for its guarantee")
    failsWith(d, "checks::assumption_not_met_fails", "VIOLATION CEP_Pre srcp_src", "not dispatched at hp=",
      "TEST | INFO  srcp_src: assume nonNegative is false")
    // the C thread's guarantee, through the second consumer's own cursor
    failsWith(d, "checks::c_thread_violation", "VIOLATION CEP_Post d2p_dst")
    // src's first dispatch after its rejected ones: the ack it did not consume then is still
    // there for it, and for its check -- the rejection put the check's cursor back
    assert(!d("checks::c_thread_violation").has("CEP_Post srcp_src"),
      "a rejected dispatch consumed an event its thread never received")
    // the violating dispatch is the command's last: still this test's
    failsWith(d, "checks::last_slot_violation_charged", "VIOLATION CEP_Post srcp_src")
    // a rejected dispatch of a C thread, the hyperperiod's last: what its check latched for the
    // system layers is put back, so the next frame's places before it see nothing it received
    passes(d, "checks::rejected_last_dispatch_leaves_nothing_received",
      "expected violation: CEP_Pre d2p_dst", "not dispatched at hp=", "system assertions resumed")
    assert(!d("checks::rejected_last_dispatch_leaves_nothing_received").has("VIOLATION SysAssert"),
      "a rejected dispatch left what it latched visible to the next frame")
    // a test's injection into an event port is not read back as its producer's output
    passes(d, "checks::injected_output_is_not_the_producers")
    assert(!d("checks::injected_output_is_not_the_producers").has("VIOLATION"),
      "an injected value was taken for the producer's own output")
    passes(d, "checks::nothing_dispatched_nothing_checked")
    assert(!d("checks::nothing_dispatched_nothing_checked").has("VIOLATION"), "a command that dispatched nothing was checked")
    // ... but its consumers do receive it, and so the system assertions see it
    passes(d, "checks::injected_output_reaches_the_system_assertions", "expected violation: SysAssert nominal/Sent")
    // ... also when injected at the frame's start, before its first park
    passes(d, "checks::injection_at_frame_start_belongs_to_that_frame", "expected violation: SysAssert nominal/Sent")
    // an injection after a consumer ran reaches it next hyperperiod; the controller says so
    passes(d, "checks::injection_after_a_consumer_ran_is_noted",
      "srcp_src_val injected after d1p_dst ran in hp=")
    // an event on an unconnected input is this frame's for every assertion that reads it
    passes(d, "checks::injected_input_is_seen_by_every_assertion")
    assert(!d("checks::injected_input_is_seen_by_every_assertion").has("VIOLATION"),
      "a second assertion did not see the event the first one read")
    // an injected state variable is its owner's next pre-state, not its state for everyone now
    passes(d, "checks::injected_state_is_the_owners_only")
    assert(!d("checks::injected_state_is_the_owners_only").has("VIOLATION"),
      "the system assertions read a state variable's injected value before its thread adopted it")
    // suite and test switches
    failsWith(d, "switched::expecting_a_switched_off_layer_fails",
      "expected violation CepPost(srcp_src) cannot be reported: the GUMBO checks are off")
    passes(d, "switched::suite_hides_gumbo")
    assert(!d("switched::suite_hides_gumbo").has("CEP_Post"), "gumbo = off still reported a CEP_Post")
    // the normalization after a gumbo = off test checks, and rejects, as the build says: the
    // rejection happens between the two tests, so its INFO line is in the first one's output --
    // without it the second test's check would hold vacuously
    passes(d, "switched::leaves_dst2_out_of_contract", "not dispatched at hp=")
    passes(d, "switched::normalization_checks_as_the_build_says")
    passes(d, "toggles::next_suite_checks_again", "VIOLATION CEP_Post srcp_src")
    // same name as checks::nominal_frame, in another suite
    passes(d, "toggles::nominal_frame")
    passes(d, "toggles::off_then_on_within_a_test")
    assert(d("toggles::off_then_on_within_a_test").count("VIOLATION CEP_Post") == 1, "off then on: expected one CEP_Post")
    passes(d, "toggles::reenable_gumbo")
    passes(d, "toggles::parks_only_while_live")
    // D39: clearing what is pending for a consumer, and the setup batches
    def clean(name: Predef.String): Unit =
      assert(!d(name).has("VIOLATION"), s"$name reported a violation")
    // one consumer cleared: the other receives, and the cleared one's checks see nothing arrive
    passes(d, "clearing::clearing_one_consumer_leaves_the_other")
    clean("clearing::clearing_one_consumer_leaves_the_other")
    // every consumer cleared: what src sent is still what the frame carried (D27)
    passes(d, "clearing::clearing_every_consumer_leaves_what_was_sent")
    clean("clearing::clearing_every_consumer_leaves_what_was_sent")
    // the result does not depend on the order of the setters; Sent is the injection's, declared
    passes(d, "clearing::mixed_setup_none_first", "expected violation: SysAssert nominal/Sent")
    passes(d, "clearing::mixed_setup_some_first", "expected violation: SysAssert nominal/Sent")
    passes(d, "clearing::put_ends_the_setup_batch", "expected violation: SysAssert nominal/Sent")
    failsWith(d, "clearing::conflicting_setup_fails",
      "setup conflict on srcp_src_val: d1p_dst.val set 1 and d2p_dst.val set 2")
    passes(d, "clearing::a_command_ends_the_setup_batch", "expected violation: SysAssert nominal/Sent")
    // the system cursor of an unconnected input moves with its reader's: CmdFirst holds
    passes(d, "clearing::clearing_an_unconnected_input")
    clean("clearing::clearing_an_unconnected_input")
    // a rejected dispatch leaves its event pending; cleared, it is not rejected again
    // Some, None, then Some again for one consumer in one batch: dst2 receives 7, and its checks
    // see it arrive too -- no `quiet` violation
    passes(d, "clearing::some_none_some_in_one_batch", "expected violation: SysAssert nominal/Sent")
    assert(!d("clearing::some_none_some_in_one_batch").has("CEP_Post"),
      "the checks did not see the event the consumer received")
    passes(d, "clearing::clearing_after_a_rejected_dispatch", "not dispatched at hp=")
    assert(d("clearing::clearing_after_a_rejected_dispatch").count("not dispatched at hp=") == 1,
      "dst2 was rejected again after its pending event was cleared")

    // the watchdog
    // the system assertions stay suspended for the rest of the frame the overrun is in (the
    // aborted dispatch's output still reaches the consumers there) and resume in the next
    // hyperperiod, in the next test; the GUMBO checks see the 13 fault at once
    failsWith(d, "watchdog::overrun_fails_the_test",
      "overran its slot; saved pre-states dropped, system assertions suspended until the next frame",
      "sstep failed: a thread overran its slot's watchdog",
      "VIOLATION CEP_Post srcp_src")
    assert(!d("watchdog::overrun_fails_the_test").has("SysAssert") &&
      !d("watchdog::overrun_fails_the_test").has("system assertions resumed"),
      "the system assertions checked the frame the overrun is in")
    passes(d, "watchdog::after_overrun", "system assertions resumed")
    assert(!d("watchdog::after_overrun").has("VIOLATION"), "an overrun produced false violations")
    // what the overran dispatch sent is not taken for its re-dispatch's output
    failsWith(d, "watchdog::overrun_then_quiet", "sstep failed: a thread overran its slot's watchdog")
    assert(!d("watchdog::overrun_then_quiet").has("VIOLATION"),
      "the overran dispatch's output was taken for its re-dispatch's")
    // the frame the system assertions resume in starts at the hyperperiod, not at the resume:
    // what the test injected at its first stop is that frame's
    passes(d, "watchdog::injection_at_frame_start_after_overrun",
      "system assertions resumed", "expected violation: SysAssert nominal/Sent")
    // ... also when the stop before the resume is on the trailing pad of the frame before
    failsWith(d, "watchdog::injection_on_the_trailing_pad_after_overrun",
      "sstep failed: a thread overran its slot's watchdog", "system assertions resumed",
      "expected violation: SysAssert nominal/Sent")
    // after the hyperperiod's last dispatch an injection is the next frame's: nothing to note
    assert(!d("watchdog::injection_on_the_trailing_pad_after_overrun").has("injected after"),
      "an injection on the trailing pad was noted as if it were in the frame before")
    failsWith(d, "watchdog::stop_is_a_failure", "sstep failed: the session was stopped")

    // ---- GUMBO_CHECKS=off: no thread contract is tracked; system assertions still are
    val g = runSystemTests(microkit, ISZ(), ISZ(("GUMBO_CHECKS", "off")))
    passes(g, "checks::nominal_frame")
    failsWith(g, "checks::thread_and_system_violation", "VIOLATION SysAssert nominal/Echoed")
    assert(!g.has("VIOLATION CEP_Post"), "GUMBO_CHECKS=off still reported a CEP_Post")
    passes(g, "checks::c_thread_violation")
    failsWith(g, "toggles::reenable_gumbo", "(GUMBO_CHECKS=off); a test cannot turn them back on")
    passes(g, "toggles::parks_only_while_live")
    // clearing works with the thread checks out of the build, and the system assertions still
    // see an unconnected input as its reader received it
    passes(g, "clearing::clearing_one_consumer_leaves_the_other")
    passes(g, "clearing::clearing_an_unconnected_input")
    assert(!g("clearing::clearing_an_unconnected_input").has("VIOLATION"),
      "GUMBO_CHECKS=off: a cleared unconnected input was seen by the system assertions")

    // ---- both off: nothing tracked, no parks; command failures still fail a test
    val n = runSystemTests(microkit, ISZ(), ISZ(("GUMBO_CHECKS", "off"), ("SYSVERIF_CHECKS", "off")))
    assert(!n.has("VIOLATION"), "a run with both checks off reported a violation")
    passes(n, "checks::thread_and_system_violation")
    passes(n, "toggles::parks_only_while_live")
    failsWith(n, "watchdog::overrun_fails_the_test", "sstep failed: a thread overran its slot's watchdog")
    // clearing needs no checks: what the consumers receive is the same
    passes(n, "clearing::clearing_one_consumer_leaves_the_other")
    passes(n, "clearing::clearing_every_consumer_leaves_what_was_sent")

    // ---- a listing: the table, and nothing run
    val l = runSystemTests(microkit, ISZ("--list", "checks::"), ISZ())
    assert(l.has("DONE  matched=21 passed=0 failed=0 init=ok list=1"), "unexpected listing totals")
    assert(l.lines.count(_.startsWith("TEST | LIST  ")) == 46, "the table does not list every test")
    assert(l.lines.count(x => x.startsWith("TEST | LIST  ") && x.endsWith("(not selected)")) == 25,
      "the table does not mark the unselected tests")
    assert(!l.has("TEST | BEGIN"), "a listing ran a test")
  }

  "under QEMU: a monitor reports a thread that overran its slot instead of checking it mid-dispatch" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")

    // The monitor variants' scheduler gives each slot a fixed time and does not wait for the
    // thread.  A thread still running when the monitor's slot starts was read mid-dispatch and
    // reported as breaking its contract; the scheduler now publishes whether it completed.
    val out = scratch / "monitor-overrun"
    val r = runCodegen(out, T)
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    installFixtures(microkit)
    // dst1 spins far past its 50 ms slot once, between receiving val and acknowledging it
    val app = microkit / "crates" / "d1p_dst" / "src" / "component" / "d1p_dst_app.rs"
    val original = app.read.value
    val ack = "      self.latest = v;\n      api.put_ack(v);"
    assert(original.contains(ack) && original.contains("pub struct d1p_dst {"), "the dst1 fixture changed")
    app.writeOver(String(original
      .replace("#[verus_verify]\npub struct d1p_dst {", "static mut DISPATCHES: u32 = 0;\n\n#[verus_verify]\npub struct d1p_dst {")
      .replace(ack,
        """      self.latest = v;
          |      unsafe {
          |        DISPATCHES += 1;
          |        if DISPATCHES == 10 {
          |          log_info("OVERRUN TEST: spinning past the slot");
          |          let mut x: u64 = 0;
          |          for i in 0..400_000_000u64 { x = core::hint::black_box(x.wrapping_add(i)); }
          |          log_info("OVERRUN TEST: done spinning");
          |        }
          |      }
          |      api.put_ack(v);""".stripMargin)))
    val violations = List("CONTRACT VIOLATION", "SYS ASSERT VIOLATION", "panicked", "PANIC")
    for (config <- List("gumbo_monitor.mk", "sys_head_monitor.mk")) {
      val log = boot(microkit, config, 40)
      assert(log.contains("OVERRUN TEST: done spinning"), s"$config: dst1 did not overrun")
      assert(log.contains("*** OVERRUN: d1p_dst did not complete within its slot"), s"$config: the overrun was not reported")
      val bad = log.split('\n').filter(l => violations.exists(v => l.contains(v)))
      assert(bad.isEmpty, s"$config reported:\n${bad.take(12).mkString("\n")}")
      if (config == "sys_head_monitor.mk")
        assert(log.contains("system assertions of composition head resumed"), s"$config: the system assertions did not resume")
    }
  }

  "under QEMU: a thread that faults or panics does not stop the monitors checking the others" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")

    // A faulted thread is left suspended and never notifies back.  The monitor variants'
    // scheduler counts each dispatch until it does, and a monitor treats any dispatch still
    // counted as an overrun -- so one fault used to stop every check for the rest of the run.
    // The faulted thread's _MON now answers its dispatches: no OVERRUN is reported, and the
    // GUMBO layer goes on checking -- here it reports dst1, which no longer acknowledges what
    // arrives -- and the system layer is never suspended.
    val out = scratch / "monitor-fault"
    val r = runCodegen(out, T)
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    installFixtures(microkit)
    val app = microkit / "crates" / "d1p_dst" / "src" / "component" / "d1p_dst_app.rs"
    val original = app.read.value
    val ack = "      self.latest = v;\n      api.put_ack(v);"
    assert(original.contains(ack) && original.contains("pub struct d1p_dst {"), "the dst1 fixture changed")
    // dst1 stops once, at its 10th dispatch, between receiving val and acknowledging it: with a
    // fault, or with a panic, which the generated panic handler turns into one
    def stopDst1(how: Predef.String): Unit =
      app.writeOver(String(original
        .replace("#[verus_verify]\npub struct d1p_dst {", "static mut DISPATCHES: u32 = 0;\n\n#[verus_verify]\npub struct d1p_dst {")
        .replace(ack,
          s"""      self.latest = v;
             |      unsafe {
             |        DISPATCHES += 1;
             |        if DISPATCHES == 10 {
             |          log_info("FAULT TEST: faulting");
             |          $how
             |        }
             |      }
             |      api.put_ack(v);""".stripMargin)))
    // After the fault dst1 "completes" every dispatch doing nothing, so it no longer acknowledges
    // what arrives: the checks that go on running report that again every hyperperiod -- dst1's
    // own guarantee in the GUMBO layer, and head's Acks in the system layer.  Requiring several
    // shows checking continues, not just the first run after the fault.
    def countOf(text: Predef.String, s: Predef.String): Int = text.sliding(s.length).count(_ == s)
    for (how <- List("core::ptr::write_volatile(8 as *mut u32, 1);", "panic!(\"FAULT TEST: panicking\");");
         (config, evidence) <- List(
           ("gumbo_monitor.mk", "CONTRACT VIOLATION: d1p_dst CEP_Post"),
           ("sys_head_monitor.mk", "SYS ASSERT VIOLATION: property Acks"))) {
      stopDst1(how)
      val log = boot(microkit, config, 40)
      assert(log.contains("FAULT TEST: faulting") && log.contains("d1p_dst_MON | FAULT in user PD"), s"$config: dst1 did not fault")
      val after = log.substring(log.indexOf("FAULT in user PD"))
      // the stopped thread taken for one still running is the failure; another thread's
      // occasional overrun is a real one -- the violations now logged every frame are slow
      // debug output, which can push a later slot past its end -- and checking resumes after it
      assert(!log.contains("OVERRUN: d1p_dst"), s"$config: the stopped thread was taken for one still running:\n${log.split('\n').filter(_.contains("OVERRUN")).take(4).mkString("\n")}")
      assert(countOf(after, evidence) >= 3, s"$config: checking did not go on after the fault (${countOf(after, evidence)} x '$evidence')")
      assert(!after.contains("suspended"), s"$config: the system assertions were suspended after the fault")
      // dst1's own panic is the one expected; any other is a monitor's
      val panics = log.split('\n').filter(l => (l.contains("panicked") || l.contains("PANIC")) && !l.contains("FAULT TEST"))
      assert(how.startsWith("panic") && panics.forall(_.contains("d1p_dst")) || panics.isEmpty,
        s"$config: an unexpected panic:\n${panics.take(4).mkString("\n")}")
    }

    // The monitor variants compile _MON with the fault answer (MON_CFLAGS); the test variant
    // must not link their objects, which share build/ with it: switching variant recompiles them.
    // (system.mk's CFLAGS stamp guarantees it; sDDF's stamp, which the HAMR stamp's rule deletes,
    // happens to as well, so this guards the outcome rather than either mechanism.)
    val switched = Os.proc(ISZ[String]("make", "-C", microkit.value, "CONFIG=test_scheduler.mk", "RUST_MAKE_TARGET=build-release")).run()
    assert(switched.ok, s"test_scheduler.mk did not build:\n${switched.out}\n${switched.err}")
    assert(switched.out.value.contains("-o d1p_dst_MON.o") || switched.out.value.contains("d1p_dst_MON.c -o d1p_dst_MON.o"),
      "switching to the test variant reused the monitor variant's _MON object")
  }

  "under QEMU: a thread that panics before the schedule starts fails the run at once, saying why" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")

    // A thread that panics while initializing never reports ready, so the test scheduler never
    // hands over and no DONE can come.  run-tests.cmd stops QEMU as soon as it sees the panic,
    // instead of waiting out its timeout, and quotes it.
    val out = scratch / "init-panic"
    val r = runCodegen(out)
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    installFixtures(microkit)
    val app = microkit / "crates" / "d1p_dst" / "src" / "component" / "d1p_dst_app.rs"
    val original = app.read.value
    val init = """    log_info("initialize entrypoint invoked");"""
    assert(original.contains(init), "the dst1 fixture changed")
    app.writeOver(String(original.replace(init, init + "\n    panic!(\"INIT PANIC TEST\");")))
    // built first, so the time below is QEMU's (and a relink), not a cold build's
    val build = Os.proc(ISZ[String]("make", "-C", microkit.value, "CONFIG=test_scheduler.mk", "RUST_MAKE_TARGET=build-release")).run()
    assert(build.ok, s"test_scheduler.mk did not build:\n${build.out}\n${build.err}")
    val start = System.currentTimeMillis()
    val run = Os.proc(ISZ[String](sireum.value, "slang", "run", (microkit / "bin" / "run-tests.cmd").value)).run()
    val seconds = (System.currentTimeMillis() - start) / 1000
    assert(!run.ok, "a run whose thread panicked during initialization passed")
    val err = run.err.value
    assert(err.contains("faulted or panicked") && err.contains("INIT PANIC TEST"),
      s"the failure does not quote the panic:\n${err.take(2000)}")
    assert(seconds < 240, s"run-tests.cmd waited ${seconds}s: it did not stop at the panic")
  }

  // Opt-in, as above.  With runtime monitoring and no injected faults (src's mode stays 0), the
  // monitors must report nothing.  dst2's dispatch is not in the monitor slot after src's
  // completion -- dst1 runs between them -- so a monitor reading `val` through one cursor gave
  // dst2's check no event, and its `quiet` guarantee a false violation; each reader now keeps
  // its own count.
  "under QEMU: the monitor images check every thread, the C one included, with no false violations" in {
    if (Os.env("HAMR_ST_QEMU").isEmpty && Os.prop("HAMR_ST_QEMU").isEmpty)
      cancel("set the environment variable or system property HAMR_ST_QEMU to run (needs MICROKIT_SDK, sDDF, qemu-system-aarch64 and cargo)")

    val out = scratch / "monitors"
    val r = runCodegen(out, T)
    r.printMessages()
    assert(!r.hasError, "codegen failed")
    val microkit = out / "microkit"
    installFixtures(microkit)
    val violations = List("CONTRACT VIOLATION", "SYS ASSERT VIOLATION", "SCHEDULE CONFORMANCE VIOLATION",
      "conformance check failed", "panicked", "PANIC")
    // sys_partial_monitor checks a composition that leaves dst1 out: its schedule check must
    // pass over dst1's slot
    // sys_head_monitor checks a composition that ends at dst1, before the others
    for (config <- List("gumbo_monitor.mk", "sys_nominal_monitor.mk", "sys_partial_monitor.mk", "sys_head_monitor.mk")) {
      val log = boot(microkit, config, 30)
      val bad = log.split('\n').filter(l => violations.exists(v => l.contains(v)))
      assert(bad.isEmpty, s"$config reported:\n${bad.take(12).mkString("\n")}")
      // and the system ran: the threads computed, and the sys-assert monitor validated the schedule
      assert(log.contains("compute entrypoint invoked"), s"$config: no thread ran")
      if (config != "gumbo_monitor.mk")
        assert(log.contains("Schedule conformance check passed"), s"$config: the schedule was not validated")
    }
  }
}
