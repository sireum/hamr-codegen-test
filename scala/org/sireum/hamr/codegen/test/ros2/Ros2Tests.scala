package org.sireum.hamr.codegen.test.ros2

import org.sireum._
import org.sireum.hamr.codegen.test.util.TestMode
import org.sireum.test.TestSuite
import Ros2Tests._
import org.sireum.hamr.codegen.common.util.HamrCli
import org.sireum.hamr.codegen.ros2.RosUtil
import org.sireum.hamr.ir

class Ros2Tests extends TestSuite with Ros2TestUtil {

  override val generateExpected: B = F || super.generateExpected

  val verbose: B = F

  override def testModes: ISZ[TestMode.Type] =
    super.testModes// :+ TestMode.compile

  val root: Os.Path = Os.path(implicitly[sourcecode.File].value).up.up.up.up.up.up.up.up
  val resourceDir: Os.Path = root / "resources"
  val expectedRoot: Os.Path = resourceDir / "expected" / "ros2"
  val resultsRoot: Os.Path = root / "results" / "ros2"

  val codegen_base: Os.Path = resourceDir / "models" / "CodeGenTest_Base"

  val ros_base: Os.Path = resourceDir / "models" / "Ros2"

  "building_control_gen_mixed_lax" in {
    val testName = "building_control_gen_mixed"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "building_control_gen_mixed_strict" in {
    val testName = "building_control_gen_mixed"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "isolette_lax" in {
    val testName = "isolette"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "isolette_strict" in {
    val testName = "isolette"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // TODO: Fix/implement PCA Pump to-do types
  "pca-pump_lax" ignore {
    val testName = "pca-pump"
    val root = codegen_base / testName
    val airFile = getAir(root / "pca")
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  // TODO: Fix/implement PCA Pump to-do types
  "pca-pump_strict" ignore {
    val testName = "pca-pump"
    val root = codegen_base / testName
    val airFile = getAir(root / "pca")
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "datatype-examples_lax" in {
    val testName = "datatype-examples"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "datatype-examples_strict" in {
    val testName = "datatype-examples"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "fan_in_fan_out_lax" in {
    val testName = "fan_in_fan_out"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "fan_in_fan_out_strict" in {
    val testName = "fan_in_fan_out"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // A port has one publisher or subscription for each topic, which is not one for each connection when the
  // model names topics: a fan-out port with a name has one, and a fan-in port whose writers have names
  // has several.  Whatever declares, creates and uses them has to agree.
  for (microRos <- Seq(false, true); strict <- Seq(false, true); invert <- Seq(false, true); named <- Seq[ir.Direction.Type](ir.Direction.Out, ir.Direction.In)) {
    val testName = s"named-fan-in-fan-out${if (microRos) "-micro-ros" else ""}_${if (strict) "strict" else "lax"}${if (invert) "_inverted_topics" else ""}_$named"
    testName in {
      def alter(c: ir.Component): ir.Component = {
        val features = for (f <- c.features) yield f match {
          case e: ir.FeatureEnd if e.direction == named =>
            e(properties = withProperty(e.properties, property("HAMR_ROS::Ros_Topic_Name", ir.ValueProp(s"/named/${e.identifier.name.elements.takeRight(2).mkString("/")}"))))
          case f => f
        }
        c(features = if (c.category == ir.ComponentCategory.Thread) features else c.features,
          properties = if (c.category == ir.ComponentCategory.Thread && microRos) withProperty(c.properties, property("HAMR_ROS::Ros_Node_Kind", ir.ValueProp("microRos"))) else c.properties,
          subComponents = for (s <- c.subComponents) yield alter(s))
      }
      testAlteredModel(testName, getAir(codegen_base / "fan_in_fan_out"), baseOptions.apply(strictAadlMode = strict, invertTopicBinding = invert),
        m => m(components = for (c <- m.components) yield alter(c)), Seq())

      val files = Os.Path.walk(resultsRoot / testName / "ws", F, F, f => f.isFile && (f.up.name == String("base_headers") || f.up.name == String("base_code") || ops.StringOps(f.name).contains("_base")))
      val code = files.elements.map(_.read.value).mkString("\n")
      def names(regex: Predef.String): Predef.Set[Predef.String] = regex.r.findAllMatchIn(code).map(_.group(1)).toSet
      val endpoints: Seq[(Predef.String, Predef.Set[Predef.String], Seq[Predef.Set[Predef.String]])] =
        if (microRos) Seq(
          ("publishers", names("rcl_publisher_t (\\w+);"), Seq(names("rclc_publisher_init_default\\(\\s*&self->(\\w+)"), names("rcl_publish\\(&self->(\\w+)"))),
          ("subscriptions", names("rcl_subscription_t (\\w+);"), Seq(names("rclc_subscription_init_default\\(\\s*&self->(\\w+)"))))
        else Seq(
          // (a publisher is used through HAMR_PUBLISH, milestone 2's dispatch-hook seam around ->publish; its calls name the
          // port with a string literal, its definition does not)
          ("publishers", names("rclcpp::Publisher<[\\w:]+>::SharedPtr (\\w+);"), Seq(names("(\\w+) = this->create_publisher"),
            names("(\\w+)->publish\\(") ++ names("HAMR_PUBLISH\\(\"[^\"]*\",[^,]+,\\s*(\\w+),"))),
          ("subscriptions", names("rclcpp::Subscription<[\\w:]+>::SharedPtr (\\w+);"), Seq(names("(\\w+) = this->create_subscription"))))
      for ((what, declared, others) <- endpoints) {
        assert(declared.nonEmpty, s"no $what found")
        for (o <- others) {
          assert(o == declared, s"$what declared: $declared; created or used: $o")
        }
      }
    }
  }

  // ----------------------------------
  // Inverted Port/Topic Binding Tests
  // ----------------------------------

  "building_control_gen_mixed_lax_inverted_topics" in {
    val testName = "building_control_gen_mixed_inverted_topics"
    val rootName = "building_control_gen_mixed"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "building_control_gen_mixed_strict_inverted_topics" in {
    val testName = "building_control_gen_mixed_inverted_topics"
    val rootName = "building_control_gen_mixed"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "isolette_lax_inverted_topics" in {
    val testName = "isolette_inverted_topics"
    val rootName = "isolette"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "isolette_strict_inverted_topics" in {
    val testName = "isolette_inverted_topics"
    val rootName = "isolette"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  "fan_in_fan_out_lax_inverted_topics" in {
    val testName = "fan_in_fan_out_inverted_topics"
    val rootName = "fan_in_fan_out"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  "fan_in_fan_out_strict_inverted_topics" in {
    val testName = "fan_in_fan_out_inverted_topics"
    val rootName = "fan_in_fan_out"
    val root = codegen_base / rootName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = true), T, verbose)
  }

  // ----------------------------------
  // Python Node Tests
  // ----------------------------------

  // Each is the Python twin of the C++ case of the same name above: same model, same options,
  // with --ros2-nodes-language Python (doc/Ros2PythonNodes-design.md).  ros2LaunchLanguage is not
  // set, since both launch formats are generated whatever it says.
  def testPython(testName: String, modelRoot: Os.Path, strict: B, inverted: B): Unit = {
    val airFile = getAir(modelRoot)
    assert (modelRoot.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = strict, invertTopicBinding = inverted,
      ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python), T, verbose)
  }

  // A periodic thread with no ports, beside an ordinary connected pair: the user stub's compute
  // entry point has nothing to read or publish (doc/Ros2PythonNodes-design.md, milestone 2)
  "periodic-portless_lax" in {
    val testName = "periodic-portless"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periodic-portless_strict" in {
    val testName = "periodic-portless"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periodic-portless_lax" in {
    testPython("python-periodic-portless", ros_base / "periodic-portless", F, F)
  }

  "python-periodic-portless_strict" in {
    testPython("python-periodic-portless", ros_base / "periodic-portless", T, F)
  }

  // Every input kind on both dispatch protocols: a periodic node consumes an event or event-data input
  // in the dispatch that sees it, a sporadic node dispatches on one (doc/Ros2PythonNodes-design.md,
  // milestone 3)
  "periodic-events_lax" in {
    val testName = "periodic-events"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periodic-events_strict" in {
    val testName = "periodic-events"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periodic-events_lax" in {
    testPython("python-periodic-events", ros_base / "periodic-events", F, F)
  }

  "python-periodic-events_strict" in {
    testPython("python-periodic-events", ros_base / "periodic-events", T, F)
  }

  // Hybrid threads, dispatched by arrivals and by their period, beside periodic and sporadic ones
  // (doc/HybridDispatch-design.md, step 1).  Only lax C++ nodes support them.  With inverted topics the
  // Hybrid node's fan-in port has one subscription per publisher.
  "hybrid-dispatch_lax" in {
    val airFile = getAir(ros_base / "hybrid-dispatch")
    testRos("hybrid-dispatch", airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "hybrid-dispatch_lax_inverted_topics" in {
    val airFile = getAir(ros_base / "hybrid-dispatch")
    testRos("hybrid-dispatch_inverted_topics", airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = true), T, verbose)
  }

  // Where Hybrid is not supported it is an error naming the thread, never a node of another protocol
  val hybridThread: Predef.String = "ctrl has Dispatch_Protocol Hybrid, which is not supported"

  for ((c, config, reason) <- Seq[(Predef.String, HamrCli.CodegenOption, Predef.String)](
    ("strict", baseOptions.apply(strictAadlMode = T), "in strict AADL mode"),
    ("python", baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python), "for Python nodes"),
    ("jvm", baseOptions.apply(platform = HamrCli.CodegenHamrPlatform.JVM), "on JVM"),
    ("sel4", baseOptions.apply(platform = HamrCli.CodegenHamrPlatform.SeL4), "on SeL4"),
    ("microkit", baseOptions.apply(platform = HamrCli.CodegenHamrPlatform.Microkit), "on Microkit"))) {
    s"hybrid-rejected-$c" in {
      testAlteredModel(s"hybrid-rejected-$c", getAir(ros_base / "hybrid-dispatch"), config, m => m, Seq(hybridThread, reason))
    }
  }

  def onCtrl(f: ir.Component => ir.Component): ir.Aadl => ir.Aadl = m => alterComponent(m, "ctrl")(f)

  def onCtrlPort(port: Predef.String, p: ir.Property): ir.Aadl => ir.Aadl = onCtrl(c =>
    c(features = for (f <- c.features) yield f match {
      case e: ir.FeatureEnd if e.identifier.name(e.identifier.name.size - 1) == String(port) => e(properties = withProperty(e.properties, p))
      case x => x
    }))

  def onCtrlThread(p: ir.Property): ir.Aadl => ir.Aadl = onCtrl(c => c(properties = withProperty(c.properties, p)))

  def ctrlProvides(category: ir.FeatureCategory.Type, accessCategory: ir.AccessCategory.Type,
                   accessType: ir.AccessType.Type): ir.Aadl => ir.Aadl = onCtrl(c =>
    c(features = c.features :+ ir.FeatureAccess(
      identifier = ir.Name(c.identifier.name :+ String("service"), c.identifier.pos), category = category,
      classifier = None(), accessType = accessType, accessCategory = accessCategory, properties = ISZ(), uriFrag = String(""))))

  // a GUMBO subclause with only a monitor clause
  val monitorAnnex: ir.Annex = ir.Annex(String("GUMBO"), ir.GclSubclause(
    state = ISZ(), methods = ISZ(), invariants = ISZ(), initializes = None(), integration = None(), compute = None(),
    monitor = Some(ir.GclMonitor(guarantees = ISZ(), alerts = ISZ(), attr = ir.Attr(None()))), compositions = ISZ(), attr = ir.Attr(None())))

  // a Behavior Annex with one transition, taken on the given dispatch condition
  def behaviorAnnex(condition: ir.BTSDispatchCondition): ir.Aadl => ir.Aadl = onCtrl { c =>
    val idle = ir.Name(ISZ("idle"), None())
    c(annexes = c.annexes :+ ir.Annex(String("Behavior_Specification"), ir.BTSBLESSAnnexClause(
      doNotProve = T, assertions = ISZ(), invariant = None(), variables = ISZ(),
      states = ISZ(ir.BTSStateDeclaration(id = idle, categories = ISZ(ir.BTSStateCategory.Initial, ir.BTSStateCategory.Complete), assertion = None())),
      transitions = ISZ(ir.BTSTransition(label = ir.BTSTransitionLabel(id = ir.Name(ISZ("go"), None()), priority = None()),
        sourceStates = ISZ(idle), destState = idle, transitionCondition = Some(condition), actions = None(), assertion = None())))))
  }

  // What the generated nodes do not realize of AADL's dispatch semantics, or of GUMBO
  for ((c, alter, reason) <- Seq[(Predef.String, ir.Aadl => ir.Aadl, Predef.String)](
    ("micro-ros", onCtrlThread(property("HAMR_ROS::Ros_Node_Kind", ir.ValueProp("microRos"))), "for micro-ROS nodes"),
    ("dispatch-trigger", onCtrlThread(property("Thread_Properties::Dispatch_Trigger", ir.ReferenceProp(ir.Name(ISZ("press"), None())))), "together with Thread_Properties::Dispatch_Trigger"),
    ("dispatch-offset", onCtrlThread(property("Timing_Properties::Dispatch_Offset", ir.UnitProp("5", Some("ms")))), "together with Timing_Properties::Dispatch_Offset"),
    ("urgency", onCtrlPort("stop", property("Thread_Properties::Urgency", ir.UnitProp("5", None()))), "together with Thread_Properties::Urgency (on port stop)"),
    ("dequeue", onCtrlPort("press", property("Thread_Properties::Dequeue_Protocol", ir.ValueProp("AllItems"))), "together with Thread_Properties::Dequeue_Protocol (on port press)"),
    ("overflow", onCtrlPort("press", property("Communication_Properties::Overflow_Handling_Protocol", ir.ValueProp("DropNewest"))), "together with Communication_Properties::Overflow_Handling_Protocol (on port press)"),
    ("dequeued-items", onCtrlPort("press", property("Thread_Properties::Dequeued_Items", ir.UnitProp("2", None()))), "together with Thread_Properties::Dequeued_Items (on port press)"),
    ("dispatch-able", onCtrlThread(property("Thread_Properties::Dispatch_Able", ir.ValueProp("false"))), "together with Thread_Properties::Dispatch_Able"),
    ("first-dispatch-time", onCtrlThread(property("Timing_Properties::First_Dispatch_Time", ir.UnitProp("5", Some("ms")))), "together with Timing_Properties::First_Dispatch_Time"),
    ("input-time", onCtrlPort("press", property("Communication_Properties::Input_Time", ir.ValueProp("NoIO"))), "together with Communication_Properties::Input_Time (on port press)"),
    ("queue-processing", onCtrlPort("press", property("Communication_Properties::Queue_Processing_Protocol", ir.ValueProp("LIFO"))), "together with Communication_Properties::Queue_Processing_Protocol (on port press)"),
    ("subprogram", ctrlProvides(ir.FeatureCategory.SubprogramAccess, ir.AccessCategory.Subprogram, ir.AccessType.Provides), "together with a provided subprogram access"),
    ("behavior-annex", behaviorAnnex(ir.BTSDispatchCondition(dispatchTriggers = ISZ(ir.BTSDispatchConjunction(ISZ(
      ir.BTSDispatchTriggerPort(ir.Name(ISZ("press"), None()))))), frozenPorts = ISZ())), "together with a Behavior Annex dispatch condition"),
    ("behavior-annex-frozen", behaviorAnnex(ir.BTSDispatchCondition(dispatchTriggers = ISZ(), frozenPorts = ISZ(ir.Name(ISZ("press"), None())))),
      "together with a Behavior Annex dispatch condition"),
    ("monitor", onCtrl(c => c(annexes = c.annexes :+ monitorAnnex)), "together with a GUMBO monitor clause"))) {
    s"hybrid-rejected-$c" in {
      testAlteredModel(s"hybrid-rejected-$c", getAir(ros_base / "hybrid-dispatch"), baseOptions, alter, Seq(hybridThread, reason))
    }
  }

  "hybrid-rejected-no-period" in {
    testAlteredModel("hybrid-rejected-no-period", getAir(ros_base / "hybrid-dispatch"), baseOptions,
      onCtrl(c => c(properties = c.properties.filter(p => p.name.name(p.name.name.size - 1) != String("Timing_Properties::Period")))),
      Seq("Must specify Timing_Properties::Period for hybrid thread ctrl"))
  }

  // GUMBO handlers still need a sporadic component, and compositions count dispatches per slot
  "hybrid-rejected-handler" in {
    testAlteredModel("hybrid-rejected-handler", getAir(resourceDir / "models" / "GumboTest" / "handler-only"), baseOptions,
      m => toHybrid(m, p => p == "Sporadic"), Seq("Compute handlers can only be used with sporadic components"))
  }

  "hybrid-rejected-composition" in {
    testAlteredModel("hybrid-rejected-composition", getAir(resourceDir / "models" / "SystemTesting" / "sysml"), baseOptions,
      m => toHybrid(m, p => p == "Periodic"), Seq("has Dispatch_Protocol Hybrid, which is not supported in a GUMBO composition (nominal)"))
  }

  "hybrid-rejected-composition-process" in {
    // the same composition, with its component aliases naming the threads' processes
    def toProcesses(c: ir.Component): ir.Component = c(subComponents = for (s <- c.subComponents) yield toProcesses(s),
      annexes = for (a <- c.annexes) yield a.clause match {
        case g: ir.GclSubclause => a(clause = g(compositions = for (x <- g.compositions) yield x(portAliases = ISZ(), stateVarAliases = ISZ(), properties = ISZ(),
          componentAliases = for (ca <- x.componentAliases) yield ca(componentPath = ca.componentPath(name = ops.ISZOps(ca.componentPath.name).dropRight(1))))))
        case _ => a
      })
    testAlteredModel("hybrid-rejected-composition-process", getAir(resourceDir / "models" / "SystemTesting" / "sysml"), baseOptions,
      m => { val h = toHybrid(m, p => p == "Periodic"); h(components = for (c <- h.components) yield toProcesses(c)) },
      Seq("has Dispatch_Protocol Hybrid, which is not supported in a GUMBO composition (nominal)"))
  }

  // Makes every thread with a matching protocol Hybrid, with a period
  def toHybrid(model: ir.Aadl, matches: Predef.String => Boolean): ir.Aadl = {
    val protocol: Predef.String = "Thread_Properties::Dispatch_Protocol"
    def visit(c: ir.Component): ir.Component = {
      val n = c(subComponents = for (s <- c.subComponents) yield visit(s))
      val isMatch = n.category == ir.ComponentCategory.Thread && n.properties.elements.exists(p => p.name.name(p.name.name.size - 1) == String(protocol) &&
        p.propertyValues.elements.exists { case ir.ValueProp(v) => matches(v.value); case _ => false })
      if (!isMatch) n
      else n(properties = withProperty(withProperty(n.properties, property(protocol, ir.ValueProp("Hybrid"))),
        property("Timing_Properties::Period", ir.UnitProp("1000000000", Some("ps")))))
    }
    model(components = for (c <- model.components) yield visit(c))
  }

  // Accepted: defaults stated explicitly, a property of an out port, which does not affect the thread's
  // dispatch, a subprogram the thread only requires, and a platform-provided
  // Hybrid thread, from which nothing is generated
  for ((c, alter) <- Seq[(Predef.String, ir.Aadl => ir.Aadl)](
    ("defaults", m => onCtrlPort("press", property("Thread_Properties::Dequeue_Protocol", ir.ValueProp("OneItem")))(
      onCtrlPort("stop", property("Communication_Properties::Overflow_Handling_Protocol", ir.ValueProp("DropOldest")))(m))),
    ("fifo", onCtrlPort("press", property("Communication_Properties::Queue_Processing_Protocol", ir.ValueProp("Fifo")))),
    ("behavior-annex", behaviorAnnex(ir.BTSDispatchCondition(dispatchTriggers = ISZ(), frozenPorts = ISZ()))),
    ("out-port", onCtrlPort("command", property("Thread_Properties::Urgency", ir.UnitProp("5", None())))),
    ("requires", ctrlProvides(ir.FeatureCategory.SubprogramAccess, ir.AccessCategory.Subprogram, ir.AccessType.Requires)))) {
    s"hybrid-accepted-$c" in {
      testAlteredModel(s"hybrid-accepted-$c", getAir(ros_base / "hybrid-dispatch"), baseOptions, alter, Seq())
      val node = resultsRoot / s"hybrid-accepted-$c" / "ws" / "src" / "hybrid_dispatch_cpp_pkg" / "src" / "base_code" / "proc_ctrl_base_src.cpp"
      assert(node.read.value.contains("CallbackGroupType::MutuallyExclusive") && node.read.value.contains("create_wall_timer"), s"$node is not a Hybrid node")
    }
  }

  "hybrid-accepted-platform-provided" in {
    // the remap model's stock node, in strict mode and with Python nodes
    for (config <- Seq(baseOptions.apply(strictAadlMode = T), baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python))) {
      testAlteredModel("hybrid-accepted-platform-provided", getAir(ros_base / "platform-provided-remap"), config,
        m => alterComponent(m, "turtle")(c => c(properties = withProperty(withProperty(c.properties,
          property("Thread_Properties::Dispatch_Protocol", ir.ValueProp("Hybrid"))),
          property("Timing_Properties::Period", ir.UnitProp("1000000000", Some("ps")))))), Seq())
    }
  }

  // An existing thread becomes Hybrid, or a Hybrid thread gains an event port: the user file stays as it
  // is, and the new methods are declared for the user to define
  val ctrlPress: (Predef.String, Predef.String) = {
    val parameter = "const hybrid_dispatch_cpp_pkg_interfaces::msg::Integer32::SharedPtr msg"
    (s"void handle_press($parameter)", s"void proc_ctrl::handle_press($parameter) { (void)msg; }")
  }
  val ctrlStop: (Predef.String, Predef.String) = ("void handle_stop()", "void proc_ctrl::handle_stop() {}")
  val ctrlTick: (Predef.String, Predef.String) = ("void timeTriggered()", "void proc_ctrl::timeTriggered() {}")

  for ((c, before, added) <- Seq[(Predef.String, ir.Aadl => ir.Aadl, Seq[(Predef.String, Predef.String)])](
    ("periodic-to-hybrid", onCtrlThread(property("Thread_Properties::Dispatch_Protocol", ir.ValueProp("Periodic"))), Seq(ctrlPress, ctrlStop)),
    ("sporadic-to-hybrid", onCtrlThread(property("Thread_Properties::Dispatch_Protocol", ir.ValueProp("Sporadic"))), Seq(ctrlTick)),
    ("hybrid-gains-port", m => withoutPort(m, "ctrl", "stop"), Seq(ctrlStop)))) {
    s"regeneration_$c" in {
      testNodeRegeneration(s"regeneration_$c", getAir(ros_base / "hybrid-dispatch"), baseOptions, "hybrid_dispatch_cpp_pkg", "proc_ctrl",
        before, m => m, added)
    }
  }

  // The fixture of milestone 2 of doc/CppPythonTestingAndMonitoring-design.md: today's dispatch,
  // recorded before the test-mode refactor and replayed against it (two sporadic event-data inputs and
  // an event input, a fanned-out output, a periodic node whose initialization and dispatch write one
  // port)
  "dispatch-baseline_lax" in {
    val testName = "dispatch-baseline"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "dispatch-baseline_strict" in {
    val testName = "dispatch-baseline"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-dispatch-baseline_strict" in {
    testPython("python-dispatch-baseline", ros_base / "dispatch-baseline", T, F)
  }

  // The pilots of milestone 3 of doc/CppPythonTestingAndMonitoring-design.md (C++ unit testing): the
  // temperature controller with every thread an rclcpp node, the Simple Isolette GUMBO solution of the
  // tutorials, and a type model (every fixed width, a fixed array of records with an invariant, a record
  // only a state variable uses, Character and String ports, a thread whose only contract is its port type's
  // invariant, a platform-provided type with mirror fields).  Strict, which milestone 3 tests; the
  // controller also lax, whose tree milestone 3 must leave unchanged

  "temp-control-cpp_strict" in {
    val testName = "temp-control-cpp"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "temp-control-cpp_lax" in {
    val testName = "temp-control-cpp"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "isolette-simple-gumbo_strict" in {
    val testName = "isolette-simple-gumbo"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "gumbox-types_strict" in {
    val testName = "gumbox-types"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // Urgencies (0, none, the maximum) and Dispatch_Trigger subsets: the generated pendingTriggers order and
  // ART's sporadic composition (milestone 2 of doc/CppPythonTestingAndMonitoring-design.md; strict only)
  // The urgency AIR with consumer_dispatch_trigger_1_2x's Dispatch_Trigger values (the first two references to its
  // in1_urgencyMin and in2 after the property's name) renamed to its out ports out1 and out2, written under dir
  def rewriteTriggers(airFile: Os.Path, dir: Os.Path): Os.Path = {
    val text = airFile.read.value
    val prop = text.indexOf("\"consumer_dispatch_trigger_1_2x\", \"Thread_Properties::Dispatch_Trigger\"]")
    assert(prop >= 0, "the urgency AIR has no Dispatch_Trigger for consumer_dispatch_trigger_1_2x")
    var after = text.substring(prop)
    for ((from, to) <- Seq(("in1_urgencyMin", "out1"), ("in2", "out2"))) {
      val ref = s"\"consumer_dispatch_trigger_1_2x\", \"$from\"]"
      assert(after.contains(ref), s"no Dispatch_Trigger reference to $from")
      after = after.replaceFirst(java.util.regex.Pattern.quote(ref),
        java.util.regex.Matcher.quoteReplacement(s"\"consumer_dispatch_trigger_1_2x\", \"$to\"]"))
    }
    dir.removeAll()
    dir.mkdirAll()
    val out = dir / airFile.name
    out.writeOver(String(text.substring(0, prop) + after))
    return out
  }

  "urgency_strict" in {
    val testName = "urgency"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // Dispatch_Trigger (RosLinter.checkDispatchTriggers).  The urgency model with consumer_dispatch_trigger_1_2x's
  // triggers rewritten to name its out ports (out1, out2): a strict C++ sporadic thread whose trigger set names no
  // in event port would never dispatch, so generation is refused; each such value is also warned about
  "dispatch-trigger-rejected" in {
    val airFile = getAir(codegen_base / "urgency")
    val rewritten = rewriteTriggers(airFile, getResultsDir("dispatch-trigger-rejected", "air"))
    testRosRejected("dispatch-trigger-rejected", rewritten, airFile.up,
      baseOptions.apply(strictAadlMode = true, invertTopicBinding = false),
      "names none of its in event or event data ports", verbose)
  }

  // A Dispatch_Trigger thread with a data port (level) and a non-trigger event data port (extra), beside its
  // trigger (trig): the strict C++ trigger semantics on event data and data (milestone 2)
  "trigger-data_strict" in {
    val testName = "trigger-data"
    val root = codegen_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  // The C++ test API's put_concrete_inputs (RosLinter.checkTestApiNames): the trigger-data model with its in port
  // extra renamed to concrete_inputs is refused
  "test-api-name-rejected" in {
    val airFile = getAir(codegen_base / "trigger-data")
    val text = airFile.read.value
    assert(text.contains("\"extra\""), "the trigger-data AIR has no port extra")
    val dir = getResultsDir("test-api-name-rejected", "air")
    dir.removeAll()
    dir.mkdirAll()
    val rewritten = dir / airFile.name
    rewritten.writeOver(String(text.replace("extra", "concrete_inputs")))
    testRosRejected("test-api-name-rejected", rewritten, airFile.up,
      baseOptions.apply(strictAadlMode = true, invertTopicBinding = false),
      "clashes with the test API's put_concrete_inputs", verbose)
  }

  // Lax (and Python) nodes dispatch on every in event port: a model with Dispatch_Trigger gets a warning
  "dispatch-trigger-lax-warned" in {
    val airFile = getAir(codegen_base / "urgency")
    testRosWarned("dispatch-trigger-lax-warned", airFile, airFile.up,
      baseOptions.apply(strictAadlMode = false, invertTopicBinding = false),
      "which only strict C++ ROS 2 nodes honour", verbose)
  }

  // A C++ workspace generated before milestone 2 (the node library split), with user edits, regenerated by
  // the current generator (resources/ros2-migration)
  "migration-pre-m2_lax" in {
    val airFile = getAir(ros_base / "dispatch-baseline")
    testRosMigration(testName = "dispatch-baseline", pre = "dispatch-baseline-pre-m2", airFile = airFile,
      modelDir = airFile.up, config = baseOptions.apply(strictAadlMode = false, invertTopicBinding = false),
      verbose = verbose)
  }

  "migration-pre-m2_strict" in {
    val airFile = getAir(ros_base / "dispatch-baseline")
    testRosMigration(testName = "dispatch-baseline", pre = "dispatch-baseline-pre-m2", airFile = airFile,
      modelDir = airFile.up, config = baseOptions.apply(strictAadlMode = true, invertTopicBinding = false),
      verbose = verbose)
  }

  // nine nodes and an enum converter, which moved from every executable into a package library
  "migration-pre-m2-isolette_strict" in {
    val airFile = getAir(codegen_base / "isolette")
    testRosMigration(testName = "isolette", pre = "isolette-pre-m2", airFile = airFile,
      modelDir = airFile.up, config = baseOptions.apply(strictAadlMode = true, invertTopicBinding = false),
      verbose = verbose)
  }

  // Timer periods of 5, 500, 1001 and 1500 ms, which the generated timers must keep exactly, in integer
  // nanoseconds, on a steady clock (doc/Ros2PythonNodes-design.md, milestone 4)
  "periods_lax" in {
    val testName = "periods"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "periods_strict" in {
    val testName = "periods"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-periods_lax" in {
    testPython("python-periods", ros_base / "periods", F, F)
  }

  "python-periods_strict" in {
    testPython("python-periods", ros_base / "periods", T, F)
  }

  // Three message types named Pose: turtlesim's and geometry_msgs' (platform-provided) and one the model
  // generates (doc/Ros2PythonNodes-design.md, milestone 4)
  "native-names_lax" in {
    val testName = "native-names"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "native-names_strict" in {
    val testName = "native-names"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-native-names_lax" in {
    testPython("python-native-names", ros_base / "native-names", F, F)
  }

  "python-native-names_strict" in {
    testPython("python-native-names", ros_base / "native-names", T, F)
  }

  // A stock node's topics moved at launch: Native_Name on its ports states the executable's own
  // topic names, Ros_Topic_Name at the usage site says where the deployment puts them, and the
  // launch entry carries a topic-only remap rule where the two differ (RosUtil.platformProvidedRemaps)
  "platform-provided-remap_lax" in {
    val testName = "platform-provided-remap"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = false, invertTopicBinding = false), T, verbose)
  }

  "platform-provided-remap_strict" in {
    val testName = "platform-provided-remap"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), T, verbose)
  }

  "python-platform-provided-remap_lax" in {
    testPython("python-platform-provided-remap", ros_base / "platform-provided-remap", F, F)
  }

  "python-platform-provided-remap_strict" in {
    testPython("python-platform-provided-remap", ros_base / "platform-provided-remap", T, F)
  }

  // A Native_Name on a port, or the remap rule it gives rise to, that codegen must refuse
  // (RosUtil.validatePortNativeNames).  Each model has exactly one violation and is otherwise
  // valid; testRosRejectedExactly requires that violation's error and no other, so it alone is
  // what stops generation.  Each error is identified by its port and its reason.  Validation
  // runs before any node-language-specific generation, so these run with C++ nodes only.
  val remapRejected: Seq[(Predef.String, Seq[Predef.String])] = Seq(
    ("generated-port", Seq("HAMR::Native_Name on port gen.out2 names a stock executable's")),
    ("rosout", Seq("HAMR::Native_Name on the reserved port node.rosout")),
    ("lexical", Seq("'turtle1//pose' of port node.lex cannot be used: it contains '//'")),
    ("private", Seq("'~/pose' of port node.priv cannot be used: private names (~) are not supported")),
    ("reserved", Seq("'__node' of port node.res cannot be used: its token '__node' begins with '__'")),
    ("length", Seq("of port node.len cannot be used: it resolves to", "248 characters, more than the 247 ROS allows")),
    // not "target": resources/models/.gitignore ignores directories of that name
    ("remap-target", Seq("'/x//y' of port node.tgt cannot be the target of a remap rule: it contains '//'")),
    ("alias", Seq("Ports node.a and node.b of the platform-provided component", "cannot be remapped to two")),
    ("legacy-alias", Seq("Ports node.la and node.lb of the platform-provided component", "cannot be remapped to two",
      "node.lb has only HAMR_ROS::Ros_Topic_Name")))

  for ((c, fragments) <- remapRejected) {
    s"platform-provided-remap-rejected-$c" in {
      val root = ros_base / "platform-provided-remap-rejected" / c
      val airFile = getAir(root)
      testRosRejectedExactly(s"platform-provided-remap-rejected-$c", airFile, airFile.up, baseOptions, Seq(fragments), verbose)
    }
  }

  // Every violation above in one model, generated once: each must be reported, each by its own
  // error, i.e. the validation collects the errors rather than stopping at the first
  "platform-provided-remap-rejected-all" in {
    val root = ros_base / "platform-provided-remap-rejected" / "all"
    val airFile = getAir(root)
    testRosRejectedExactly("platform-provided-remap-rejected-all", airFile, airFile.up, baseOptions,
      remapRejected.map(_._2), verbose)
  }

  "python-platform-provided-remap-rejected-all" in {
    val root = ros_base / "platform-provided-remap-rejected" / "all"
    val airFile = getAir(root)
    testRosRejectedExactly("python-platform-provided-remap-rejected-all", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python), remapRejected.map(_._2), verbose)
  }

  // The rules a name must meet to appear in a generated remap rule (RosUtil.remapTopicNameProblem),
  // at their edges.  Under namespace "sim", "/sim/" plus 242 characters is 247, the most ROS allows.
  "remap-topic-name-rules" in {
    val accepted: Seq[Predef.String] = Seq("pose", "/pose", "turtle1/cmd_vel", "/a/b_c/D9", "_hidden", "a" * 242, "/" + "a" * 246)
    for (n <- accepted) {
      val problem = RosUtil.remapTopicNameProblem(String(n), String("sim"))
      assert(problem.isEmpty, s"'$n' should be accepted but: $problem")
    }
    val rejected: Seq[(Predef.String, Predef.String)] = Seq(
      ("", "it is empty"),
      ("/", "it ends with '/'"),
      ("pose/", "it ends with '/'"),
      ("//pose", "it contains '//'"),
      ("pose//x", "it contains '//'"),
      ("9pose", "its token '9pose' begins with a digit"),
      ("x/9pose", "its token '9pose' begins with a digit"),
      ("__node", "its token '__node' begins with '__'"),
      ("x/__ns", "its token '__ns' begins with '__'"),
      ("~/pose", "private names (~) are not supported"),
      ("{node}/x", "substitutions ({...}) are not supported"),
      ("a-b", "it contains '-'"),
      ("a:b", "it contains ':'"),
      ("a b", "it contains ' '"),
      ("a" * 243, "248 characters, more than the 247"),
      ("/" + "a" * 247, "248 characters, more than the 247"))
    for ((n, why) <- rejected) {
      RosUtil.remapTopicNameProblem(String(n), String("sim")) match {
        case Some(w) => assert(w.value.contains(why), s"'$n' rejected, but for '$w' rather than '$why'")
        case _ => assert(false, s"'$n' should be rejected: $why")
      }
    }
  }

  // A Queue_Size larger than one is refused for every node language (RosLinter.checkQueueSize)
  "queue-size-rejected" in {
    val root = ros_base / "queue-size-rejected"
    val airFile = getAir(root)
    testRosRejected("queue-size-rejected", airFile, airFile.up, baseOptions,
      "declares Queue_Size 2, but the ROS 2 backend", verbose)
  }

  "python-queue-size-rejected" in {
    val root = ros_base / "queue-size-rejected"
    val airFile = getAir(root)
    testRosRejected("python-queue-size-rejected", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python),
      "declares Queue_Size 2, but the ROS 2 backend", verbose)
  }

  // A contract the C GUMBOX cannot translate (Receiver's String literal is over the String capacity of 8 bytes) does
  // not stop the ROS 2 generation: Receiver gets no C GUMBOX and no property test (warnings), Sender keeps its own
  // (milestone 3 of doc/CppPythonTestingAndMonitoring-design.md)
  "gumbox-c-untranslated_strict" in {
    val testName = "gumbox-c-untranslated"
    val root = ros_base / testName
    val airFile = getAir(root)
    assert (root.exists)

    testRos(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = true, invertTopicBinding = false,
      maxStringSize = 8), T, verbose)
    val tests = getResultsDir(testName, "strict") / "src" / "untranslated_contract_cpp_pkg" / "test"
    assert((tests / "proc_sender_gumbox_test.cpp").exists && !(tests / "proc_receiver_gumbox_test.cpp").exists,
      s"Sender's property test and none of Receiver's expected in ${tests.toUri}")
  }

  // Regeneration with contracts added (milestone 3): the controller without its GUMBO subclause (and the model without
  // the invariants of its datatypes, which the controller's ports carry and the C GUMBOX checks), then with both but
  // without the setPoint handler's guarantee setPointChanged, then as modelled
  "regeneration_gumbo-contracts-added_strict" in {
    val withoutSetPointChanged: ir.Aadl => ir.Aadl = m => alterGumbo(m, "tempControl")(g => Some(g(compute = g.compute.map(c =>
      c(handlers = for (h <- c.handlers) yield h(guarantees = h.guarantees.filter(x => x.id != String("setPointChanged"))))))))
    testContractRegeneration("regeneration_gumbo-contracts-added", getAir(ros_base / "temp-control-cpp"),
      baseOptions.apply(strictAadlMode = true, invertTopicBinding = false), "temp_control_cpp_pkg", "tcp_tempControl",
      "gx_TempControlSystem_Instance_tcp_tempControl_gumbox.c",
      Seq("initialize", "compute_tempChanged", "compute_fanAck", "compute_setPoint"), "setPointChanged",
      Seq(m => withoutDatatypeInvariants(alterGumbo(m, "tempControl")(_ => None())), withoutSetPointChanged, m => m))
  }

  // A strict C++ node declares its GUMBO state variables as members, with get_/put_ in its test API (milestone 3 of
  // doc/CppPythonTestingAndMonitoring-design.md): a state variable named like C++ or the generated node already uses
  // is refused (RosLinter.checkStateVariableNames), one rule per state variable of the model (a state variable
  // named like a port the GUMBO resolver refuses itself)
  "state-variable-names-rejected_keyword" in {
    val root = ros_base / "state-variable-names-rejected"
    val airFile = getAir(root)
    testRosRejected("state-variable-names-rejected_keyword", airFile, airFile.up, baseOptions.apply(strictAadlMode = true),
      "the GUMBO state variable delete is a C++ keyword", verbose)
  }

  "state-variable-names-rejected_trailing-underscore" in {
    val root = ros_base / "state-variable-names-rejected"
    val airFile = getAir(root)
    testRosRejected("state-variable-names-rejected_trailing-underscore", airFile, airFile.up, baseOptions.apply(strictAadlMode = true),
      "the GUMBO state variable level_ ends with '_'", verbose)
  }

  "state-variable-names-rejected_member-prefix" in {
    val root = ros_base / "state-variable-names-rejected"
    val airFile = getAir(root)
    testRosRejected("state-variable-names-rejected_member-prefix", airFile, airFile.up, baseOptions.apply(strictAadlMode = true),
      "the GUMBO state variable get_level starts with get_", verbose)
  }

  "state-variable-names-rejected_member-name" in {
    val root = ros_base / "state-variable-names-rejected"
    val airFile = getAir(root)
    testRosRejected("state-variable-names-rejected_member-name", airFile, airFile.up, baseOptions.apply(strictAadlMode = true),
      "the GUMBO state variable invoke is a member the generated node defines or uses", verbose)
  }

  "state-variable-names-rejected_node-name" in {
    val root = ros_base / "state-variable-names-rejected"
    val airFile = getAir(root)
    testRosRejected("state-variable-names-rejected_node-name", airFile, airFile.up, baseOptions.apply(strictAadlMode = true),
      "the GUMBO state variable proc_sink_count starts with the node's name", verbose)
  }

  // A platform-provided type as a field of a generated type is refused with an error
  // (RosUtil.getTouchedTypes); it used to crash with "Infeasible" while ordering the types
  "platform-provided-field-rejected" in {
    val root = ros_base / "platform-provided-field-rejected"
    val airFile = getAir(root)
    testRosRejected("platform-provided-field-rejected", airFile, airFile.up, baseOptions,
      "is used as a field of the generated type", verbose)
  }

  "python-platform-provided-field-rejected" in {
    val root = ros_base / "platform-provided-field-rejected"
    val airFile = getAir(root)
    testRosRejected("python-platform-provided-field-rejected", airFile, airFile.up,
      baseOptions.apply(ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Python),
      "is used as a field of the generated type", verbose)
  }

  "python-building_control_gen_mixed_lax" in {
    testPython("python-building_control_gen_mixed", codegen_base / "building_control_gen_mixed", F, F)
  }

  "python-building_control_gen_mixed_strict" in {
    testPython("python-building_control_gen_mixed", codegen_base / "building_control_gen_mixed", T, F)
  }

  "python-isolette_lax" in {
    testPython("python-isolette", codegen_base / "isolette", F, F)
  }

  "python-isolette_strict" in {
    testPython("python-isolette", codegen_base / "isolette", T, F)
  }

  "python-datatype-examples_lax" in {
    testPython("python-datatype-examples", ros_base / "datatype-examples", F, F)
  }

  "python-datatype-examples_strict" in {
    testPython("python-datatype-examples", ros_base / "datatype-examples", T, F)
  }

  "python-fan_in_fan_out_lax" in {
    testPython("python-fan_in_fan_out", codegen_base / "fan_in_fan_out", F, F)
  }

  "python-fan_in_fan_out_strict" in {
    testPython("python-fan_in_fan_out", codegen_base / "fan_in_fan_out", T, F)
  }

  "python-building_control_gen_mixed_lax_inverted_topics" in {
    testPython("python-building_control_gen_mixed_inverted_topics", codegen_base / "building_control_gen_mixed", F, T)
  }

  "python-building_control_gen_mixed_strict_inverted_topics" in {
    testPython("python-building_control_gen_mixed_inverted_topics", codegen_base / "building_control_gen_mixed", T, T)
  }

  "python-isolette_lax_inverted_topics" in {
    testPython("python-isolette_inverted_topics", codegen_base / "isolette", F, T)
  }

  "python-isolette_strict_inverted_topics" in {
    testPython("python-isolette_inverted_topics", codegen_base / "isolette", T, T)
  }

  "python-fan_in_fan_out_lax_inverted_topics" in {
    testPython("python-fan_in_fan_out_inverted_topics", codegen_base / "fan_in_fan_out", F, T)
  }

  "python-fan_in_fan_out_strict_inverted_topics" in {
    testPython("python-fan_in_fan_out_inverted_topics", codegen_base / "fan_in_fan_out", T, T)
  }

  // ----------------------------------
  // File Change Persistence Tests
  // ----------------------------------

  // Regeneration (doc/Ros2PythonNodes-design.md, milestone 5; Ros2TestUtil.testRosRegeneration):
  // user files and preserved regions edited, the case regenerated with the topic orientation
  // inverted, and the result compared with a fresh generation -- in both node languages and modes,
  // with per-process launch files (isolette) and micro-ROS nodes (temp control)
  def testRegeneration(testName: String, modelRoot: Os.Path, strict: B, language: HamrCli.CodegenNodesCodeLanguage.Type): Unit = {
    val airFile = getAir(modelRoot)
    testRosRegeneration(testName, airFile, airFile.up, baseOptions.apply(strictAadlMode = strict, invertTopicBinding = F,
      ros2NodesLanguage = language), verbose)
  }

  "regeneration_fan_in_fan_out_lax" in {
    testRegeneration("regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", F, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "regeneration_fan_in_fan_out_strict" in {
    testRegeneration("regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", T, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_fan_in_fan_out_lax" in {
    testRegeneration("python-regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", F, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "python-regeneration_fan_in_fan_out_strict" in {
    testRegeneration("python-regeneration_fan_in_fan_out", codegen_base / "fan_in_fan_out", T, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "regeneration_isolette_strict" in {
    testRegeneration("regeneration_isolette", codegen_base / "isolette", T, HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_isolette_strict" in {
    testRegeneration("python-regeneration_isolette", codegen_base / "isolette", T, HamrCli.CodegenNodesCodeLanguage.Python)
  }

  "regeneration_temp_control_mixed_microros_lax" in {
    testRegeneration("regeneration_temp_control_mixed_microros", ros_base / "sysml-temp-control-mixed-microros", F,
      HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_temp_control_mixed_microros_lax" in {
    testRegeneration("python-regeneration_temp_control_mixed_microros", ros_base / "sysml-temp-control-mixed-microros", F,
      HamrCli.CodegenNodesCodeLanguage.Python)
  }

  // A stock node whose launch entries carry generated remap rules
  "regeneration_platform_provided_remap_lax" in {
    testRegeneration("regeneration_platform_provided_remap", ros_base / "platform-provided-remap", F,
      HamrCli.CodegenNodesCodeLanguage.Cpp)
  }

  "python-regeneration_platform_provided_remap_lax" in {
    testRegeneration("python-regeneration_platform_provided_remap", ros_base / "platform-provided-remap", F,
      HamrCli.CodegenNodesCodeLanguage.Python)
  }

  // A user's rule for the same native topic in the stock node's preserved block: it survives, the
  // generated rule comes first in both launch formats, and the Python launch file still parses
  "regeneration_platform_provided_remap_user_rule" in {
    val airFile = getAir(ros_base / "platform-provided-remap")
    testRemapRegenerationWithUserRule("regeneration_platform_provided_remap_user_rule", airFile, airFile.up, baseOptions,
      launchDir = "platform_provided_remap_cpp_pkg_bringup", launchName = "RemapSystem_Instance",
      nodeMarker = "LAUNCH CONFIG proc_turtle - additions within these tags will be preserved when re-running Codegen",
      generatedXml = """<remap from="rostopic://turtle1/cmd_vel" to="/rover/cmd_vel"/>""",
      userXml = """<remap from="turtle1/cmd_vel" to="/hand/cmd_vel"/>""",
      generatedPy = """"-r", "rostopic://turtle1/cmd_vel:=/rover/cmd_vel"""",
      userPy = """remappings=[("turtle1/cmd_vel", "/hand/cmd_vel")],""",
      verbose = verbose)
  }
}

object Ros2Tests {
  val baseOptions = HamrCli.CodegenOption(
    help = "",
    args = ISZ(),
    msgpack = F,
    verbose = F,
    runtimeMonitoring = F,
    platform = HamrCli.CodegenHamrPlatform.Ros2,
    outputDir = None(),
    airOutput = None(),
    airOutputFormat = HamrCli.CodegenAirOutputFormat.Json,
    parseableMessages = F,
    //
    slangOutputDir = None(),
    packageName = None(),
    noProyekIve = T,
    noEmbedArt = F,
    devicesAsThreads = T,
    genSbtMill = T,
    //
    slangAuxCodeDirs = ISZ(),
    slangOutputCDir = None(),
    excludeComponentImpl = F,
    bitWidth = 64,
    maxStringSize = 256,
    maxArraySize = 1,
    runTranspiler = F,
    //
    scheduling = HamrCli.CodegenScheduling.Domain,
    verusAttributeSyntax = F,
    sel4OutputDir = None(),
    sel4AuxCodeDirs = ISZ(),
    sel4AuxCodeSymlink = F,
    systemTesting = F,
    workspaceRootDir = None(),
    // ros2 options
    strictAadlMode = F,
    ros2OutputWorkspaceDir = None(),
    ros2Dir = None(),
    ros2NodesLanguage = HamrCli.CodegenNodesCodeLanguage.Cpp,
    ros2LaunchLanguage = HamrCli.CodegenLaunchCodeLanguage.Xml,
    invertTopicBinding = F,
    //
    experimentalOptions = ISZ()
  )

  def getAir(path: Os.Path): Os.Path = {
    val p = path / ".slang"
    val ps = Os.Path.walk(path = p, includeDir = F, followLink = F, p => p.ext.native == "json" && !ops.StringOps(p.name).contains("_result"))
    assert (ps.size == 1, s"Found ${ps.size} air files in $p")
    return ps(0)
  }
}
