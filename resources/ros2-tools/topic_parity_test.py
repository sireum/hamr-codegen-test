#!/usr/bin/env python3
"""Topic parity between a model's generated Python nodes and its generated C++ nodes.

Runs against two built workspaces generated from the same model, mode and topic orientation, one
with --ros2-nodes-language Python and one with Cpp (doc/Ros2PythonNodes-design.md, milestone 4).
Each system is launched in turn from its bringup package -- the system's rclcpp/rclpy launch file;
micro-ROS nodes need an agent and their hardware, so the test stands in for them (below) -- in a
ROS domain of its own with discovery limited to this host, and observed in a running graph.

- Inventory: the graph must reach the number of nodes the launch file starts, stay unchanged for a
  few seconds, and still be unchanged after the observation.  The launch file is read with Python's
  parser, so customized launch files count right (a rebound declaration, a node wrapped in an
  action such as a TimerAction, other actions), and a node's launch name, namespace and remappings
  carry over to the port bindings below, resolved as ROS resolves them; forms the test cannot
  resolve (a non-literal package or executable, wildcard, node-specific or deprecated-form
  remappings, a pushed namespace) stop it with an error, as does a launched node of a generated
  package it cannot map to its generated code.  Every binding must be a subscription in the graph.
- Endpoints: every node's publishers and subscriptions -- topic, types and QoS (reliability,
  durability, history, depth) -- must be the same in both systems.  Namespaces, relative and
  absolute topic names, fan-in and fan-out in either orientation, native and generated types,
  disconnected ports and platform-provided nodes started by the launch file all show up here.
  The endpoints every node has (its /rosout and /parameter_events publishers, its
  /parameter_events subscription) are left out; a /rosout subscription is a model port and is kept.
- Delivery: the test publishes default messages on every subscribed topic no node of the system
  publishes -- what a micro-ROS node or an off-model peer would send -- and log records on /rosout.
  The topics the system's nodes then publish on must be the same in both systems, and so must the
  inputs that log handling a message ("Received <port>"; the C++ example code logs no event input of
  a periodic node, so the C++ set must be contained in the Python one).  There must be some of
  either.  Every arrival-driven input whose topic carried messages must log handling them.  Each
  message is attributed to its publisher by gid (publisher_census, a small rclcpp program, as rclpy
  does not report it): on a topic several system nodes publish to, every one must be heard, and
  every (topic, publishing node) heard in the C++ system must be heard in the Python one.
- Contention: on every subscribed topic whose message is a single integer `data` field, two
  publishers interleave distinguishable increasing values.  The receiving node's own log records
  ("Received <port>: <value>", from the generated example code) are the evidence that it handled
  them, per input.  Inputs are classified from the generated Python: arrival-driven (a sporadic
  node's event or event-data input) or sampled.  An arrival-driven input must handle at least
  CONTENTION_EVIDENCE of the values, values from both publishers among them.  An input short of
  either gets up to CONTENTION_RETRIES more rounds on its own topics, injected at twice the rate of
  any generated node publishing to the topic (whose messages would otherwise mostly fill its
  depth-one queue).  In strict mode each publisher's values must be handled in increasing order (lax
  handlers run concurrently on the executor, so lax order is reported, not required).  The C++
  example code logs no event input of a periodic node, which the Python example code does, so the
  C++ system's set of arrival-driven inputs showing injected values must be contained in the Python
  system's (a sampled input shows them by chance: when its node dispatches, it may hold the
  system's own value).
- Hold: each sampled input on such a topic that the example code logs (the Python system), or that
  logged (the C++ system), is then held at a sentinel value of its own, published far faster than
  the system publishes there, while its node dispatches (a sporadic node on default messages on its
  arrival-driven inputs, a periodic node on its period, for at least two periods; one topic at a
  time, as an input subscribed to several, by inverted fan-in, keeps only the newest); it must log
  the sentinel, so one that never stores what arrives fails.  Values are read from the records as
  signed integers and compared exactly.
- Every input of the Python system whose generated example code logs it ("Received <port>") must
  log when its topic carries messages, arrival-driven or sampled.
- /rosout feedback: a node that subscribes to /rosout must have received the injected records and
  must not log for what it receives, or each record it logs comes back to it: at most a few /rosout
  records per such node are allowed.  In the Python system a probe (rosout_probe/sitecustomize.py,
  which neither logs nor publishes) counts the calls of each such node's /rosout callback and of
  its user handler, which must run at least ROSOUT_RECEIPTS times (in a strict node the callback
  only queues the record for the dispatch worker).

Both systems run on the middleware RMW_IMPLEMENTATION names.  Ros2TestUtil chooses Cyclone DDS:
on Jazzy's Fast DDS the multi-threaded executor of lax Python nodes busy-loops
(ros2/rmw_fastrtps#929) and they drop most of their inputs.

Usage: python3 topic_parity_test.py <python_workspace> <cpp_workspace>
"""

import ast
import fcntl
import glob
import hashlib
import json
import os
import random
import re
import signal
import subprocess
import sys
import tempfile
import threading
import time

SYSTEM_PUBLICATIONS = ("/rosout", "/parameter_events")
SYSTEM_SUBSCRIPTIONS = ("/parameter_events",)
OBSERVER = "topic_parity_observer"
STIMULUS_LOGGER = "topic_parity_stimulus"
SETTLE_TIMEOUT = 90.0
STABLE_SECONDS = 4.0
DELIVERY_SECONDS = 12.0
CONTENTION_RATE = 20.0  # values per second from each injecting publisher, in the first round
CONTENTION_SECONDS = 5.0
CONTENTION_MAX_RATE = 900.0
QUIET_SECONDS = 2.0
DRAIN_LIMIT = 20.0
HOLD_SECONDS = 5.0
HOLD_RATE = 200.0  # sentinel values per second on each held sampled input's topic
TRIGGER_RATE = 20.0  # messages per second on the arrival-driven inputs of their nodes
ROSOUT_ALLOWANCE = 5
ROSOUT_RECEIPTS = 10
CONTENTION_EVIDENCE = 10
CONTENTION_RETRIES = 2
CONTENTION_RANGE = 10000
INTEGER_TYPES = ("int32", "int64", "uint32", "uint64")


def system_launch_file(ws):
    # The system's launch file, <System>_Instance.launch.py; with micro-ROS nodes it is split, and
    # <System>_Instance_ros2.launch.py starts the rclcpp/rclpy nodes.  (The bringup package also
    # has a launch file per process, which the system's includes.)
    files = glob.glob(os.path.join(ws, "src", "*_bringup", "launch", "*_Instance*.launch.py"))
    ros2 = [f for f in files if f.endswith("_Instance_ros2.launch.py")]
    plain = [f for f in files if f.endswith("_Instance.launch.py")]
    chosen = ros2 if ros2 else plain
    if len(chosen) != 1:
        raise SystemExit(f"{ws}: expected one rclcpp/rclpy launch file, found {chosen}")
    return chosen[0]


def call_name(call):
    f = call.func
    return f.id if isinstance(f, ast.Name) else f.attr if isinstance(f, ast.Attribute) else None


def node_arguments(call, path):
    args = {}
    for kw in call.keywords:
        if kw.arg is None:
            raise SystemExit(f"{path}: a launched node takes **arguments, so the test cannot tell the "
                             f"node's effective names")
        try:
            args[kw.arg] = ast.literal_eval(kw.value)
        except ValueError:
            if kw.arg in ("package", "executable", "name", "namespace", "remappings", "ros_arguments", "arguments"):
                raise SystemExit(f"{path}: the {kw.arg} of a launched node is not a literal, so the test "
                                 f"cannot tell which node it is or its effective names")
    return args


# Launch actions that change the names of the nodes inside them; a launch file using them is not
# read (the test would bind the ports to the wrong names)
NAME_CHANGING_ACTIONS = ("PushRosNamespace", "PushROSNamespace", "SetRemap")


def launched_in(expr, bound, path):
    # The nodes an expression of the launch file stands for: a Node(...) call; an
    # IncludeLaunchDescription (the included files' nodes); a variable bound to nodes; a list or
    # tuple of them; or a call of anything else given nodes as arguments -- an
    # action wrapping them, such as TimerAction(period=2.0, actions=[n]) or GroupAction([n]), or a
    # helper of the launch file's such as the generated preamble's delayed(n, 2), all of which
    # launch the nodes they are given.  (Should a call not launch them, the graph has fewer nodes
    # than expected and the test fails, rather than passing with ports unchecked.)
    if isinstance(expr, ast.Name):
        return list(bound.get(expr.id, []))
    if isinstance(expr, (ast.List, ast.Tuple)):
        return [n for e in expr.elts for n in launched_in(e, bound, path)]
    if isinstance(expr, ast.Call):
        if call_name(expr) == "Node":
            return [node_arguments(expr, path)]
        if call_name(expr) == "IncludeLaunchDescription":
            return included(expr, path)
        return [n for e in list(expr.args) + [kw.value for kw in expr.keywords]
                for n in launched_in(e, bound, path)]
    return []


def included(call, path):
    # The nodes of the launch files an IncludeLaunchDescription names as string constants, from
    # the including file's directory (the generated system launch file includes its processes')
    found = []
    for c in ast.walk(call):
        if isinstance(c, ast.Constant) and isinstance(c.value, str) and c.value.endswith(".launch.py"):
            sub = os.path.join(os.path.dirname(path), os.path.basename(c.value))
            if os.path.exists(sub) and os.path.abspath(sub) != os.path.abspath(path):
                found += launch_nodes(sub)
            else:
                raise SystemExit(f"{path}: includes {c.value}, which the test cannot find beside it")
    return found


def launch_nodes(path):
    # The nodes the launch file starts, read with Python's own parser: each Node the file adds with
    # ld.add_action, directly or inside a wrapping action or a variable (launched_in) -- with the
    # arguments of the declaration bound when it is added, so one rebound in a LAUNCH OVERRIDE
    # region counts once, as itself -- and, through IncludeLaunchDescription (also wrapped or
    # bound), those of the launch files it includes from the same directory.  Other actions
    # (launch arguments) are not nodes.
    with open(path) as f:
        tree = ast.parse(f.read())
    for c in ast.walk(tree):
        if isinstance(c, ast.Call) and call_name(c) in NAME_CHANGING_ACTIONS:
            raise SystemExit(f"{path}: uses {call_name(c)}, which changes the names of the nodes it "
                             f"wraps; the test cannot tell their effective names")
    body = next(fn.body for fn in ast.walk(tree)
                if isinstance(fn, ast.FunctionDef) and fn.name == "generate_launch_description")
    bound, nodes = {}, []
    for stmt in body:
        if isinstance(stmt, ast.Assign):
            held = launched_in(stmt.value, bound, path)
            for target in stmt.targets:
                if isinstance(target, ast.Name):
                    if held:
                        bound[target.id] = held
                    else:
                        bound.pop(target.id, None)
        elif isinstance(stmt, ast.Expr) and isinstance(stmt.value, ast.Call) \
                and call_name(stmt.value) == "add_action" and stmt.value.args:
            nodes += launched_in(stmt.value.args[0], bound, path)
    return nodes


def strict_mode(ws):
    # Strict nodes dispatch on one worker per node, which keeps each input's arrivals in order; lax
    # nodes run their handlers on the multi-threaded executor in a reentrant callback group, as the
    # C++ lax nodes do, so two arrivals on one port can be handled at once and their order is not
    # kept (doc/Ros2PythonNodes-design.md, "Python runtime correctness")
    for path in glob.glob(os.path.join(ws, "src", "*_py_pkg", "*", "base_code", "*_base_src.py")):
        with open(path) as f:
            if "dispatch_worker_" in f.read():
                return True
    return False


def expand(name, ns, node):
    # A ROS name expanded as rcl does for a node named node in namespace ns: absolute, private
    # (~ is the node's own fully qualified name) or relative to the namespace
    fqn = ns.rstrip("/") + "/" + node
    if name == "~":
        return fqn
    if name.startswith("~/"):
        return fqn + name[1:]
    if name.startswith("/"):
        return name
    return ns.rstrip("/") + "/" + name


# rcl's ROS arguments (after --ros-args, up to --): those taking a value, and plain flags
ROS_ARGUMENT_OPTIONS = ("-r", "--remap", "-p", "--param", "--params-file", "-e", "--enclave",
                        "--log-level", "--log-file-name", "--log-config-file")
ROS_ARGUMENT_FLAGS = ("--enable-rosout-logs", "--disable-rosout-logs", "--enable-stdout-logs",
                      "--disable-stdout-logs", "--enable-external-lib-logs", "--disable-external-lib-logs")


def ros_argument_remaps(launched, path):
    # The remapping rules a node gets from its launch arguments, in the order launch_ros puts them
    # on its command line (Jazzy launch_ros/actions/node.py): `arguments` (ROS arguments only
    # after --ros-args), then `ros_arguments` (all ROS arguments).  An argument the test does not
    # know is refused, as it might be a rule.
    def rules(tokens, ros):
        found, i = [], 0
        tokens = [str(t) for t in tokens]
        while i < len(tokens):
            t = tokens[i]
            if t == "--ros-args":
                ros = True
            elif t == "--":
                ros = False
            elif ros and t in ROS_ARGUMENT_OPTIONS:
                if i + 1 >= len(tokens):
                    raise SystemExit(f"{path}: the ROS argument {t} has no value")
                if t in ("-r", "--remap"):
                    rule = tokens[i + 1]
                    if ":=" not in rule:
                        raise SystemExit(f"{path}: the remapping {rule} has no :=")
                    a, b = rule.split(":=", 1)
                    found.append((a, b))
                i += 1
            elif ros and t not in ROS_ARGUMENT_FLAGS:
                raise SystemExit(f"{path}: the ROS argument {t} is one the test does not know")
            elif not ros and ":=" in t:
                # rcl still takes a from:=to outside --ros-args as a remapping (deprecated), at a
                # place in the rule order of its own
                raise SystemExit(f"{path}: the argument {t} is a deprecated-form remapping; the test "
                                 f"reads only --ros-args -r rules")
            i += 1
        return found
    return rules(launched.get("arguments", []), False) + rules(launched.get("ros_arguments", []), True)


def name_rules(launched, name, ns, path):
    # The node's effective name and namespace, and its topic remapping rules, from the launch
    # file's name, namespace, remappings and ROS arguments (doc: design.ros2.org "Remapping Names").  The node
    # name and namespace rules (__node or __name, __ns) and plain topic rules are understood; the
    # first rule that matches applies, and each side of a topic rule is expanded with the node's
    # effective name and namespace.  Anything else -- a node-specific rule (node:from), wildcards,
    # substitutions, a node or namespace rule with the launch file's own name or namespace -- is
    # refused, rather than bound to the wrong names.
    # launch_ros passes the arguments' rules first, then the name and namespace, then the
    # remappings; a node or namespace rule along with the launch file's own name or namespace is
    # refused below, so only the topic rules' order matters
    remappings = ros_argument_remaps(launched, path) + \
        [(str(a), str(b)) for (a, b) in launched.get("remappings", [])]
    rules = []
    node_rule, ns_rule = None, None
    for (a, b) in remappings:
        if a in ("__node", "__name"):
            node_rule = b if node_rule is None else node_rule
        elif a == "__ns":
            ns_rule = b if ns_rule is None else ns_rule
        elif any(c in a + b for c in "*{}:") or a.startswith("__") or b.startswith("__"):
            raise SystemExit(f"{path}: the remapping {a} -> {b} is of a form the test does not resolve")
        else:
            rules.append((a, b))
    if (node_rule is not None and "name" in launched) or (ns_rule is not None and "namespace" in launched):
        raise SystemExit(f"{path}: a node is both named and renamed by a remapping; the test cannot "
                         f"tell which applies")
    name = node_rule if node_rule is not None else launched.get("name", name)
    ns = "/" + str(ns_rule if ns_rule is not None else launched.get("namespace", ns)).strip("/")
    return name, ns, [(expand(a, ns, name), expand(b, ns, name)) for (a, b) in rules]


def remapped(topic, rules):
    return next((b for (a, b) in rules if a == topic), topic)


def python_ports(ws, meta=None):
    # For every node the Python system launches: effective subscribed topic -> the
    # [port, arrival-driven] bindings to it (two inputs of one node can share a topic).  The node's
    # name, namespace and topics come from its generated base class, as the launch file's name,
    # namespace and remappings change them.  An input is arrival-driven when its arrival dispatches the node: a sporadic
    # node's event or event-data input.  Strict: its accept_<port> requests a dispatch.  Lax: the
    # node has no period timer and the subscription calls event_handle_<port> or the abstract user
    # handle_<port> (a data input's handle_<port> only stores the message).  Every input of a
    # periodic node, and every data input, is sampled instead.  When meta is given, it gets, per
    # node, its period in seconds (None for a sporadic node) and the ports its generated example
    # code logs ("Received <port>"), each with the methods that log it (logs_expected).
    ports = {}
    generated = {os.path.basename(d) for d in glob.glob(os.path.join(ws, "src", "*_py_pkg"))}
    for launched in launch_nodes(system_launch_file(ws)):
        executable = str(launched.get("executable", ""))
        found = glob.glob(os.path.join(ws, "src", str(launched.get("package", "")), "*", "base_code",
                                       f"{executable[:-len('_exe')]}_base_src.py")) \
            if executable.endswith("_exe") else []
        init = None
        if found:
            # read with Python's own parser: the generated code's layout (quotes, lines split for a
            # long name, # noqa comments) does not matter
            with open(found[0]) as f:
                code = f.read()
            init, subscriptions, methods = python_node_structure(code)
        if not init:
            if launched.get("package") in generated:
                # every launched node of a generated package must have its ports checked
                raise SystemExit(f"{system_launch_file(ws)}: launches {launched.get('package')} "
                                 f"{executable}, which the test cannot map to a generated node")
            continue  # not a generated Python node (a platform-provided one, say)
        name, ns, rules = name_rules(launched, init[0], init[1], system_launch_file(ws))
        fqn = ns.rstrip("/") + "/" + name
        periodic = "self.periodTimer_" in code

        def body(method):
            return methods.get(method, "")
        node = {}
        for (topic, callback) in subscriptions:
            port = re.sub(r"^(accept_|event_handle_|handle_)", "", callback)
            if callback.startswith("accept_"):
                driven = "request_dispatch_" in body(callback)
            elif callback.startswith("event_handle_"):
                driven = not periodic
            else:
                driven = not periodic and "NotImplementedError" in body(callback)
            effective = remapped(expand(topic, ns, name), rules)
            node.setdefault(effective, []).append([port, driven])
        ports[fqn] = node
        if meta is not None:
            period = re.search(r"timer_period_ns = (\d+)", code)
            user = os.path.join(os.path.dirname(os.path.dirname(found[0])), "user_code",
                                os.path.basename(found[0]).replace("_base_src.py", "_src.py"))
            # port -> the example code's methods that log it: its own handle_<port>, another port's
            # handler (a data input logged when an event arrives), or timeTriggered
            logged = {}
            if os.path.exists(user):
                with open(user) as f:
                    method = None
                    for line in f:
                        d = re.match(r"    def (\w+)\(", line)
                        if d:
                            method = d.group(1)
                        elif method:
                            for port in re.findall(r"""['"]Received (\w+)""", line):
                                logged.setdefault(port, []).append(method)
            in_ports = {b[0] for bs in node.values() for b in bs}
            meta[fqn] = {"period": int(period.group(1)) / 1e9 if periodic and period else None,
                         "logged": {p: sorted(ms) for p, ms in logged.items() if p in in_ports}}
    return ports


def logs_expected(meta, fqn, port, handled):
    # Whether the Python example code must have logged port, given the inputs that logged: it does
    # in timeTriggered (the node dispatches on its period), in the port's own handler (its arrival
    # dispatches it), or in another port's handler once that port logged (it was dispatched)
    return any(m == "timeTriggered" or m == f"handle_{port}" or
               (m.startswith("handle_") and (fqn, m[len("handle_"):]) in handled)
               for m in meta.get(fqn, {}).get("logged", {}).get(port, []))


def python_node_structure(code):
    # From a generated base class: its node name and namespace (super().__init__'s arguments), its
    # subscriptions as (topic, callback method) in order, and its methods' source by name
    tree = ast.parse(code)
    init = None
    subscriptions = []
    methods = {}
    for node in ast.walk(tree):
        if isinstance(node, ast.FunctionDef):
            methods[node.name] = ast.get_source_segment(code, node) or ""
        if not isinstance(node, ast.Call) or not isinstance(node.func, ast.Attribute):
            continue
        f = node.func
        if f.attr == "__init__" and isinstance(f.value, ast.Call) and isinstance(f.value.func, ast.Name) \
                and f.value.func.id == "super" and node.args and isinstance(node.args[0], ast.Constant):
            namespace = next((k.value.value for k in node.keywords
                              if k.arg == "namespace" and isinstance(k.value, ast.Constant)), "")
            init = (node.args[0].value, namespace)
        elif f.attr == "create_subscription" and len(node.args) >= 3 and isinstance(node.args[1], ast.Constant) \
                and isinstance(node.args[2], ast.Attribute):
            subscriptions.append((node.args[1].value, node.args[2].attr))
    return init, subscriptions, methods


def bindings(ports, fqn, topic):
    return [tuple(b) for b in ports.get(fqn, {}).get(topic, [])]


def port_topics(ports, fqn, port):
    return sorted(t for t, bs in ports.get(fqn, {}).items() if any(b[0] == port for b in bs))


def port_driven(ports, fqn, port):
    return any(b[0] == port and b[1] for bs in ports.get(fqn, {}).values() for b in bs)


def integers(text):
    # The integer values in a log record, signed, whole tokens only (not parts of names or of
    # floating-point numbers)
    return [int(v) for v in re.findall(r"(?<![\w.\-])-?\d+(?!\w|\.\d)", text)]


def received_port(text):
    m = re.match(r"Received (\w+)", text)
    return m.group(1) if m else None


def logger_name(fqn):
    # the rcl logger name of node /ns/name: ns.name
    return fqn.lstrip("/").replace("/", ".")


# ---------------------------------------------------------------------------------------------------
# Snapshot: runs in a process with the workspace sourced
# ---------------------------------------------------------------------------------------------------

def snapshot(ws, out_path, ports_path):
    shuffle = random.Random().shuffle
    import rclpy
    from rclpy.executors import SingleThreadedExecutor
    from rclpy.node import Node
    from rclpy.qos import QoSProfile
    from rosidl_runtime_py.utilities import get_message
    from rcl_interfaces.msg import Log

    with open(ports_path) as f:
        loaded = json.load(f)
    ports, meta = loaded["ports"], loaded["meta"]
    python_system = os.environ.get("HAMR_PARITY_SYSTEM") == "Python"
    launch_path = system_launch_file(ws)
    expected_nodes = len(launch_nodes(launch_path))
    bringup = os.path.basename(os.path.dirname(os.path.dirname(launch_path)))
    proc = subprocess.Popen(["ros2", "launch", bringup, os.path.basename(launch_path)],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
    rclpy.init()
    observer = Node(OBSERVER)
    executor = SingleThreadedExecutor()
    executor.add_node(observer)

    def spin(seconds):
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            executor.spin_once(timeout_sec=0.01)

    def is_system(name):
        # the observer, and the ros2 CLI daemon or launch's own node should either appear
        return name != OBSERVER and not name.startswith("_ros2cli") and not name.startswith("launch_ros_")

    def endpoint_of(info):
        q = info.qos_profile
        return [info.topic_type, q.reliability.name, q.durability.name, q.history.name, q.depth]

    def graph():
        nodes = {}
        for (name, ns) in observer.get_node_names_and_namespaces():
            if not is_system(name):
                continue
            fqn = ns.rstrip("/") + "/" + name
            try:
                pubs = observer.get_publisher_names_and_types_by_node(name, ns)
                subs = observer.get_subscriber_names_and_types_by_node(name, ns)
            except Exception:
                return None  # the node went away while it was being read
            nodes[fqn] = {
                "pub": sorted([t, sorted(ty)] for (t, ty) in pubs if t not in SYSTEM_PUBLICATIONS),
                "sub": sorted([t, sorted(ty)] for (t, ty) in subs if t not in SYSTEM_SUBSCRIPTIONS),
            }
        for fqn, eps in nodes.items():
            for kind, lookup in (("pub", observer.get_publishers_info_by_topic),
                                 ("sub", observer.get_subscriptions_info_by_topic)):
                for ep in eps[kind]:
                    infos = [i for i in lookup(ep[0])
                             if (i.node_namespace.rstrip("/") + "/" + i.node_name) == fqn]
                    ep.append(sorted(endpoint_of(i) for i in infos))
        return nodes

    try:
        # discovery settles: every launched node is there and the graph stays the same
        deadline = time.monotonic() + SETTLE_TIMEOUT
        last, stable_since = None, time.monotonic()
        while True:
            spin(0.5)
            current = graph()
            if current != last:
                last, stable_since = current, time.monotonic()
            elif current is not None and len(current) >= expected_nodes \
                    and time.monotonic() - stable_since >= STABLE_SECONDS:
                break
            if time.monotonic() > deadline:
                raise SystemExit(f"{ws}: the graph did not settle with the {expected_nodes} launched nodes "
                                 f"within {SETTLE_TIMEOUT} s; last seen: {sorted(last or {})}")
        nodes = last

        published = {t for eps in nodes.values() for (t, _, _) in eps["pub"]}
        subscribed = {}
        type_of = {}
        for eps in nodes.values():
            for (t, types, _) in eps["sub"]:
                subscribed[t] = types[0]
                type_of[t] = types[0]
            for (t, types, _) in eps["pub"]:
                type_of[t] = types[0]
        boundary = sorted(t for t in subscribed if t not in published and t != "/rosout")
        listeners = {logger_name(fqn): fqn for fqn, eps in nodes.items()
                     if any(t == "/rosout" for (t, _, _) in eps["sub"])}
        node_of_logger = {logger_name(fqn): fqn for fqn in nodes}

        # /rosout: feedback counts, and the "Received" records that show a node handled an input
        rosout_counts = {fqn: 0 for fqn in listeners.values()}
        received = []  # (fqn, text); injected values are told apart by their range
        last_received = {"t": time.monotonic()}
        handled = set()  # (node, port) that logged handling a message, in the delivery or contention phase
        phase = {"handling": True}

        def on_rosout(msg):
            if msg.name in listeners:
                rosout_counts[listeners[msg.name]] += 1
            if msg.name in node_of_logger and "Received" in msg.msg:
                received.append((node_of_logger[msg.name], msg.msg))
                if phase["handling"] and received_port(msg.msg):
                    handled.add((node_of_logger[msg.name], received_port(msg.msg)))
                if any(v >= CONTENTION_RANGE for v in integers(msg.msg)):  # an injected value
                    last_received["t"] = time.monotonic()
        observer.create_subscription(Log, "/rosout", on_rosout, QoSProfile(depth=10000))

        # delivery: stand in for the absent publishers, count what system nodes publish
        traffic = {t: 0 for t in published if t != "/rosout"}
        counters = [observer.create_subscription(get_message(type_of[t]), t,
                                                 lambda msg, t=t: traffic.__setitem__(t, traffic[t] + 1),
                                                 QoSProfile(depth=100))
                    for t in traffic]
        # Which publisher sent each message: rclpy's message info does not say, so a small rclcpp
        # program counts them by publisher gid (publisher_census), mapped back to nodes below.  On a
        # topic several generated nodes publish to (normal-binding fan-in), a silent one is then
        # seen, though their messages are alike.
        # The census runs on Fast DDS whatever the system runs on: Cyclone DDS reports a sample's
        # instance handle as its publisher gid, not the publisher's GUID, which the graph's endpoint
        # gids are; Fast DDS reports the GUID, also of a publisher on another DDS implementation
        # (DDS interoperates on the wire)
        # Its stderr goes to a file, not a pipe: nothing reads the pipes until it ends, and Fast DDS
        # can log enough to fill one and stall it.  It is shown only if the census fails.
        census_err = tempfile.TemporaryFile(mode="w+")
        census_cmd = ([os.environ["HAMR_PUBLISHER_CENSUS"], str(DELIVERY_SECONDS)] +
                      [f"{t}={type_of[t]}" for t in sorted(traffic)])
        census = subprocess.Popen(census_cmd,
                                  env=dict(os.environ, RMW_IMPLEMENTATION="rmw_fastrtps_cpp"),
                                  stdout=subprocess.PIPE, stderr=census_err, text=True)
        stimuli = [(observer.create_publisher(get_message(subscribed[t]), t, 10), get_message(subscribed[t]))
                   for t in boundary]
        rosout_pub = observer.create_publisher(Log, "/rosout", 10)

        def stimulate():
            for (pub, cls) in stimuli:
                pub.publish(cls())
            if listeners:
                rosout_pub.publish(Log(name=STIMULUS_LOGGER, msg="stimulus", level=Log.INFO))
        timer = observer.create_timer(0.2, stimulate)
        spin(DELIVERY_SECONDS)
        rosout_reached = rosout_pub.get_subscription_count()
        observer.destroy_timer(timer)
        delivered = sorted(t for (t, n) in traffic.items() if n > 0)
        census_out, _ = census.communicate(timeout=60)
        if census.returncode != 0:
            census_err.seek(0)
            err_tail = census_err.read()[-3000:].rstrip() or "(no stderr)"
            raise SystemExit(f"{ws}: the publisher census failed ({census.returncode})\n"
                             f"  command: {' '.join(census_cmd)}\n"
                             f"  stdout: {census_out[-1000:].rstrip() or '(none)'}\n"
                             f"  stderr:\n{err_tail}")
        census_err.close()
        heard_gids = {}
        for line in census_out.splitlines():
            fields = line.split()
            if len(fields) == 4 and fields[0] == "CENSUS":  # anything else is not the census's
                heard_gids.setdefault(fields[1], {})[fields[2]] = int(fields[3])
        system_rate = {t: sum(gids.values()) / DELIVERY_SECONDS for t, gids in heard_gids.items()}
        heard = set()  # (topic, publishing node) heard during the delivery phase
        quiet_publishers = []
        for t in sorted(traffic):
            endpoints = [(i.node_namespace.rstrip("/") + "/" + i.node_name, bytes(i.endpoint_gid).hex())
                         for i in observer.get_publishers_info_by_topic(t) if is_system(i.node_name)]
            for (fqn, gid) in endpoints:
                if heard_gids.get(t, {}).get(gid, 0) > 0:
                    heard.add((t, fqn))
            silent = sorted(fqn for (fqn, gid) in endpoints if heard_gids.get(t, {}).get(gid, 0) == 0)
            if len(endpoints) > 1 and t in delivered and silent:
                quiet_publishers.append(f"{t}: {len(endpoints)} publishers, not heard from {silent}")
        silent = sorted(t for (t, n) in traffic.items() if n == 0)
        # the observer runs on one thread: what it no longer needs it stops taking, so that it keeps
        # up with the injection and the log records below
        for sub in counters:
            observer.destroy_subscription(sub)

        # contention: two publishers per integer topic, interleaving distinguishable values
        def single_integer(t):
            fields = get_message(subscribed[t]).get_fields_and_field_types()
            return list(fields) == ["data"] and fields["data"] in INTEGER_TYPES
        injectable = sorted(t for t in subscribed if t != "/rosout" and single_integer(t))
        ranges = {}
        sources = []
        for k, t in enumerate(injectable):
            cls = get_message(subscribed[t])
            for s in (0, 1):
                base = CONTENTION_RANGE * (1 + 2 * k + s)
                ranges[(t, s)] = base
                readers = sum(1 for eps in nodes.values() if any(st == t for (st, _, _) in eps["sub"]))
                sources.append((t, observer.create_publisher(cls, t, 10), cls, base, readers))

        def contend(topics, first, rate):
            # rate values per second, for CONTENTION_SECONDS, from each publisher of the given topics,
            # numbered from first within its range; returns how many each sent
            active = [src for src in sources if src[0] in topics]
            count = int(rate * CONTENTION_SECONDS)

            def inject():
                # The publishers go in a random order each tick.  A depth-one queue keeps the newest
                # message, so with a fixed or merely alternating order the same publisher would
                # always be newest when a slow handler -- or a periodic node sampling a data port --
                # takes it, more so when one input subscribes to several topics (inverted fan-in);
                # a random order makes every publisher equally likely to be the one handled, which
                # the both-publishers requirement relies on.  The ticks are paced on a thread of
                # their own, evenly at any rate, while the executor takes the log records.
                start = time.monotonic()
                for i in range(count):
                    order = list(active)
                    shuffle(order)
                    for (_, pub, cls, base, _) in order:
                        pub.publish(cls(data=base + first + i))
                    delay = start + (i + 1) / rate - time.monotonic()
                    if delay > 0:
                        time.sleep(delay)
            # inject once every publisher has matched every system node that subscribes to its topic
            match_end = time.monotonic() + 15.0
            while any(pub.get_subscription_count() < readers for (_, pub, _, _, readers) in active):
                if time.monotonic() > match_end:
                    raise SystemExit(f"{ws}: the injecting publishers did not match the subscribers within 15 s")
                spin(0.2)
            spin(0.5)
            injector = threading.Thread(target=inject, daemon=True)
            injector.start()
            while injector.is_alive():
                spin(0.1)
            # then until the nodes' "Received" records stop coming (a slow node catches up)
            drain_end = time.monotonic() + DRAIN_LIMIT
            while time.monotonic() < drain_end and time.monotonic() - last_received["t"] < QUIET_SECONDS:
                spin(0.2)
            return count

        def evidence():
            # "fqn port topic" -> {source: [values]}: per port and topic, as two ports can share a
            # topic and one port can subscribe to several (inverted fan-in)
            seen = {}
            for (fqn, text) in received:
                port = received_port(text)
                topics = port_topics(ports, fqn, port)
                for value in integers(text):
                    for (t, s), base in ranges.items():
                        if base <= value < base + CONTENTION_RANGE and t in topics:
                            seen.setdefault(f"{fqn} {port} {t}", {}).setdefault(str(s), []).append(value)
            return seen

        # the arrival-driven inputs on injected topics, which must show both publishers' values
        driven_inputs = {f"{fqn} {port} {t}": [t]
                         for fqn, node in ports.items() for t, bs in node.items() if t in injectable
                         for (port, driven) in bs if driven}

        def counts_of(seen, key):
            return [len(set(seen.get(key, {}).get(str(s), []))) for s in (0, 1)]

        def short(seen):
            # too few values handled to compare the two publishers
            return {key: topics for key, topics in driven_inputs.items() if sum(counts_of(seen, key)) < CONTENTION_EVIDENCE}

        def lacking(seen):
            # too few values, or none from one publisher (which can happen by chance, 2 * 0.5^n)
            return {key: topics for key, topics in driven_inputs.items()
                    if sum(counts_of(seen, key)) < CONTENTION_EVIDENCE or min(counts_of(seen, key)) == 0}
        seen = {}
        retries = 0
        retry_rates = []
        if sources:
            used = contend(set(injectable), 0, CONTENTION_RATE)
            seen = evidence()
            # An input lacking evidence gets more rounds, on its own topics, with values not sent
            # before.  Where generated nodes publish to such a topic too, its depth-one queue mostly
            # keeps their messages, so each publisher injects at twice the rate the system's own
            # publishers did in the delivery phase: four of five messages arriving are injected.
            while lacking(seen) and retries < CONTENTION_RETRIES:
                retries += 1
                topics = {t for ts in lacking(seen).values() for t in ts}
                rate = min(CONTENTION_MAX_RATE, max([CONTENTION_RATE] + [2 * system_rate.get(t, 0.0) for t in topics]))
                retry_rates.append(rate)
                used += contend(topics, used, rate)
                seen = evidence()
        insufficient = sorted(short(seen))

        # Hold: a sampled input logs the value it holds when its node dispatches, which in the
        # contention may well be the system's own (a sink that logs its data input on a tick that
        # comes with the source's own value), so whether it shows injected values is chance.  So
        # that a sampled input that never stores what arrives (it would keep logging its initial
        # value) still fails, each sampled input that logs (it handled something above) on an
        # integer topic is held at a sentinel value of its own, published far faster than the
        # system publishes there, while the node is dispatched: a sporadic node by default
        # messages on its arrival-driven inputs, a periodic node by its period.  It must log the
        # sentinel at least once.
        sentinel_base = CONTENTION_RANGE * (1 + 2 * len(injectable))
        # In the Python system the inputs held are those its example code logs, whether or not they
        # logged anything so far (an input that never stores what arrives may never have); the C++
        # example code logs no event input of a periodic node, so there they are those that logged
        held = sorted({(fqn, port, t) for fqn, node in ports.items() for t, bs in node.items()
                       if t in injectable for (port, driven) in bs
                       if not driven and (port in meta.get(fqn, {}).get("logged", {}) if python_system
                                          else (fqn, port) in handled)})
        sentinel_of = {t: sentinel_base + injectable.index(t) for (_, _, t) in held}
        triggers = sorted({t for (fqn, _, _) in held for t, bs in ports[fqn].items()
                           if any(driven for (_, driven) in bs) and t in subscribed})

        def readers_of(t):
            return sum(1 for eps in nodes.values() if any(st == t for (st, _, _) in eps["sub"]))
        def held_evidence():
            return {f"{fqn} {port} {t}": any(f == fqn and received_port(text) == port and
                                             sentinel_of[t] in integers(text) for (f, text) in received)
                    for (fqn, port, t) in held}
        # long enough for every held node to dispatch twice on its period, and over as soon as
        # every held input has logged its sentinel
        periods = [meta[fqn]["period"] for (fqn, _, _) in held if meta.get(fqn, {}).get("period")]
        hold_seconds = max([HOLD_SECONDS] + [2 * p + 1 for p in periods])
        # A sampled input subscribed to several topics (inverted fan-in) keeps only the newest of
        # their values, so the topics are held one at a time: two topics held together could both
        # belong to one input, even when each phase takes only one topic of each input (another
        # input may share the second)
        phases = [[t] for t in sorted({t for (_, _, t) in held})]
        if held:
            holders = [(observer.create_publisher(get_message(subscribed[t]), t, 10), get_message(subscribed[t]), v, t)
                       for t, v in sorted(sentinel_of.items())]
            pokers = [(observer.create_publisher(get_message(subscribed[t]), t, 10), get_message(subscribed[t]))
                      for t in triggers]
            match_end = time.monotonic() + 15.0
            while any(pub.get_subscription_count() < readers_of(t)
                      for (pub, t) in [(h[0], t) for h, t in zip(holders, sorted(sentinel_of))] +
                      [(k[0], t) for k, t in zip(pokers, triggers)]):
                if time.monotonic() > match_end:
                    raise SystemExit(f"{ws}: the holding publishers did not match the subscribers within 15 s")
                spin(0.2)
            spin(0.5)

            def hold(phase_holders, stop):
                start = time.monotonic()
                every = max(1, int(HOLD_RATE / TRIGGER_RATE))
                for i in range(int(hold_seconds * HOLD_RATE)):
                    if stop.is_set():
                        break
                    for (pub, cls, v, _) in phase_holders:
                        pub.publish(cls(data=v))
                    if i % every == every - 1:
                        # after the sentinels, so the dispatch finds them held
                        for (pub, cls) in pokers:
                            pub.publish(cls())
                    delay = start + (i + 1) / HOLD_RATE - time.monotonic()
                    if delay > 0:
                        time.sleep(delay)
            for phase_topics in phases:
                stop = threading.Event()
                holder = threading.Thread(target=hold, daemon=True,
                                          args=([h for h in holders if h[3] in phase_topics], stop))
                holder.start()
                while holder.is_alive():
                    spin(0.1)
                    seen_now = held_evidence()
                    if all(seen_now[f"{fqn} {port} {t}"] for (fqn, port, t) in held if t in phase_topics):
                        stop.set()
                holder.join()
            drain_end = time.monotonic() + DRAIN_LIMIT
            while time.monotonic() < drain_end and time.monotonic() - last_received["t"] < QUIET_SECONDS:
                spin(0.2)
        held_seen = held_evidence()
        phase["handling"] = False

        rosout_received = {}
        probe_dir = os.environ.get("HAMR_ROSOUT_PROBE_DIR")
        if probe_dir:
            for fqn in listeners.values():
                path = os.path.join(probe_dir, logger_name(fqn) + ".json")
                rosout_received[fqn] = {"received": 0, "handled": 0}
                if os.path.exists(path):
                    with open(path) as f:
                        rosout_received[fqn] = json.load(f)
        final = graph()
        with open(out_path, "w") as f:
            json.dump({
                "expected_nodes": expected_nodes,
                "nodes": nodes,
                "unchanged": final == nodes,
                "final_nodes": sorted(final or {}),
                "boundary": boundary,
                "delivered": delivered,
                "silent": silent,
                "handled": sorted([f, p] for (f, p) in handled),
                # what reached the inputs: the system's traffic, the stand-ins, the injected values
                "fed": sorted(set(delivered) | set(boundary) | set(injectable)),
                "quiet_publishers": quiet_publishers,
                "heard": sorted([t, f] for (t, f) in heard),
                "rosout": rosout_counts,
                "rosout_reached": rosout_reached,
                "rosout_received": rosout_received,
                "injectable": injectable,
                "contention": seen,
                "contention_retries": retries,
                "contention_retry_rates": retry_rates,
                "contention_insufficient": insufficient,
                "held": held_seen,
                "sentinel": {t: v for t, v in sentinel_of.items()},
                "hold_seconds": hold_seconds if held else 0,
            }, f, indent=1)
    finally:
        executor.shutdown()
        observer.destroy_node()
        rclpy.shutdown()
        if proc.poll() is None:
            os.killpg(proc.pid, signal.SIGINT)
            try:
                proc.wait(20)
            except subprocess.TimeoutExpired:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait()


# ---------------------------------------------------------------------------------------------------
# Comparison
# ---------------------------------------------------------------------------------------------------

def take(ws, domain, ports_path, probe):
    out = tempfile.NamedTemporaryFile(suffix=".json", delete=False).name
    env = dict(os.environ, ROS_DOMAIN_ID=str(domain), ROS_AUTOMATIC_DISCOVERY_RANGE="LOCALHOST",
               QT_QPA_PLATFORM="offscreen")
    if probe:
        env["HAMR_PARITY_SYSTEM"] = "Python"
        # the Python nodes count the /rosout records they receive (rosout_probe/sitecustomize.py)
        env["HAMR_ROSOUT_PROBE_DIR"] = tempfile.mkdtemp(prefix="hamr-rosout-probe-")
        tools = os.path.dirname(os.path.abspath(__file__))
        env["PYTHONPATH"] = os.pathsep.join([os.path.join(tools, "rosout_probe")] +
                                            ([env["PYTHONPATH"]] if env.get("PYTHONPATH") else []))
    setup = os.path.join(ws, "install", "setup.bash")
    cmd = f". '{setup}' && python3 '{os.path.abspath(__file__)}' --snapshot '{ws}' '{out}' '{ports_path}'"
    done = subprocess.run(["bash", "-c", cmd], env=env)
    if done.returncode != 0:
        raise SystemExit(f"{ws}: snapshot failed ({done.returncode})")
    with open(out) as f:
        return json.load(f)


def check_one(lang, snap, strict, notes, ports, meta):
    problems = []
    if len(snap["nodes"]) != snap["expected_nodes"]:
        problems.append(f"{lang}: {len(snap['nodes'])} nodes in the graph, the launch file starts "
                        f"{snap['expected_nodes']}")
    if not snap["unchanged"]:
        problems.append(f"{lang}: the graph changed during the observation; at the end: {snap['final_nodes']}")
    if not snap["delivered"] and not snap["handled"]:
        problems.append(f"{lang}: the system's nodes neither published nor logged handling an input")
    for q in snap["quiet_publishers"]:
        problems.append(f"{lang} {q}")
    # The port bindings read from the generated code and the launch file must be what the running
    # graph subscribes to; a launch customization the test misread would show here
    for fqn, node in sorted(ports.items()):
        subs = {t for (t, _, _) in snap["nodes"].get(fqn, {}).get("sub", [])}
        if fqn not in snap["nodes"]:
            problems.append(f"{lang} {fqn}: a node the launch file starts, by the test's reading, is not in the graph")
            continue
        for t in sorted(set(node) - subs):
            problems.append(f"{lang} {fqn}: the test binds its input(s) {[b[0] for b in node[t]]} to {t}, "
                            f"which the node does not subscribe to")
    handled = {(f, p) for (f, p) in snap["handled"]}
    for fqn, node in sorted(ports.items()):
        for t, bs in sorted(node.items()):
            for (port, driven) in bs:
                if driven and t != "/rosout" and t in snap["fed"] and (fqn, port) not in handled:
                    problems.append(f"{lang} {fqn} {port}: {t} carried messages, but its handler logged none")
                elif not driven and t != "/rosout" and t in snap["fed"] and (fqn, port) not in handled \
                        and logs_expected(meta, fqn, port, handled):
                    # meta is the Python system's: its example code logs this sampled input
                    problems.append(f"{lang} {fqn} {port}: {t} carried messages, but the node never logged "
                                    f"this input, which its example code logs")
    for fqn, n in sorted(snap["rosout"].items()):
        if n > ROSOUT_ALLOWANCE:
            problems.append(f"{lang} {fqn} subscribes to /rosout and logged {n} records to it")
    for fqn, n in sorted(snap["rosout_received"].items()):
        # counted by the probe in the node's /rosout callback and in its user handler (Python
        # system only)
        if n["handled"] < ROSOUT_RECEIPTS:
            problems.append(f"{lang} {fqn} subscribes to /rosout, but its callback ran {n['received']} "
                            f"times and its handler {n['handled']} times")
    if snap["rosout"] and snap["rosout_reached"] < len(snap["rosout"]) + 1:
        problems.append(f"{lang}: the injected /rosout records reached {snap['rosout_reached']} "
                        f"subscriptions, fewer than the {len(snap['rosout'])} /rosout listener(s) and the observer")
    if snap["injectable"] and not snap["contention"]:
        problems.append(f"{lang}: no node logged any of the values injected on {snap['injectable']}")
    # An arrival-driven input must handle enough injected values to compare the two publishers
    # (CONTENTION_EVIDENCE, after up to CONTENTION_RETRIES more rounds on its own topics, injected
    # faster where generated nodes publish to them too)
    for key in snap["contention_insufficient"]:
        counts = {s: len(set(snap["contention"].get(key, {}).get(s, []))) for s in ("0", "1")}
        rates = ", ".join(f"{r:.0f}" for r in snap["contention_retry_rates"])
        problems.append(f"{lang} {key}: handled only {counts['0']} and {counts['1']} of the two publishers' "
                        f"values after {snap['contention_retries']} retries (at {rates} values/s)")
    for key, seen in sorted(snap["held"].items()):
        if not seen:
            t = key.split(" ", 2)[2]
            problems.append(f"{lang} {key}: held at {snap['sentinel'][t]}, the sampled input never logged it")
    for key, by_source in sorted(snap["contention"].items()):
        # Once an arrival-driven input has handled enough values, it must have handled both
        # publishers': if each publisher's value is as likely to be handled, n handled values all
        # from one has probability 2 * 0.5^n, under 0.2% at n >= 10, and an input in that case gets
        # the retries too, which must all come out the same way.  A sampled input (a data
        # input, or any input of a periodic node) logs the newest at each period and may see one.
        fqn, port, _ = key.split(" ", 2)
        driven = port_driven(ports, fqn, port)
        counts = {s: len(set(by_source.get(s, []))) for s in ("0", "1")}
        for s in ("0", "1"):
            values = by_source.get(s, [])
            if not values:
                if driven and sum(counts.values()) >= CONTENTION_EVIDENCE:
                    problems.append(f"{lang} {key}: handled {counts['0']} values from publisher 0 "
                                    f"and {counts['1']} from publisher 1")
            elif any(b < a for a, b in zip(values, values[1:])):
                if strict:
                    problems.append(f"{lang} {key}: publisher {s}'s values logged out of order: {values}")
                else:
                    notes.append(f"{lang} {key}: publisher {s}'s values handled out of order (lax): {values}")
    return problems


def compare(py, cpp, strict, notes, ports, meta):
    problems = check_one("Python", py, strict, notes, ports, meta) + check_one("C++", cpp, strict, notes, ports, {})
    py_nodes, cpp_nodes = py["nodes"], cpp["nodes"]
    for fqn in sorted(set(py_nodes) | set(cpp_nodes)):
        if fqn not in py_nodes:
            problems.append(f"{fqn}: only in the C++ graph")
            continue
        if fqn not in cpp_nodes:
            problems.append(f"{fqn}: only in the Python graph")
            continue
        for kind in ("pub", "sub"):
            p = {json.dumps(e) for e in py_nodes[fqn][kind]}
            c = {json.dumps(e) for e in cpp_nodes[fqn][kind]}
            for e in sorted(p - c):
                problems.append(f"{fqn} {kind} {e}: Python only")
            for e in sorted(c - p):
                problems.append(f"{fqn} {kind} {e}: C++ only")
    for t in sorted(set(py["delivered"]) - set(cpp["delivered"])):
        problems.append(f"{t}: carries messages in the Python graph only")
    for t in sorted(set(cpp["delivered"]) - set(py["delivered"])):
        problems.append(f"{t}: carries messages in the C++ graph only")
    for (t, fqn) in sorted({tuple(h) for h in cpp["heard"]} - {tuple(h) for h in py["heard"]}):
        problems.append(f"{t}: the C++ node {fqn} published on it, the Python node did not")
    for (fqn, port) in sorted({tuple(h) for h in cpp["handled"]} - {tuple(h) for h in py["handled"]}):
        problems.append(f"{fqn} {port}: the C++ node logged handling this input, the Python node did not")
    for key in sorted(set(cpp["contention"]) - set(py["contention"])):
        # An arrival-driven input logs every value it handles.  A sampled input logs the value it
        # holds when its node dispatches, which may be an injected one or the system's own -- in
        # periodic-events the sink logs its data input on each tick, which comes with the source's
        # own value -- so for it this is chance, and only noted.
        fqn, port, _ = key.split(" ", 2)
        if port_driven(ports, fqn, port):
            problems.append(f"{key}: the C++ node logged the injected values, the Python node did not")
        else:
            notes.append(f"{key}: the C++ node sampled injected values, the Python node did not this time")
    return problems


def build_census():
    # Builds publisher_census (beside this script) once per source version, in the temp directory
    src = os.path.join(os.path.dirname(os.path.abspath(__file__)), "publisher_census")
    with open(os.path.join(src, "publisher_census.cpp"), "rb") as f:
        key = hashlib.sha256(f.read()).hexdigest()[:12]
    build = os.path.join(tempfile.gettempdir(), f"hamr-publisher-census-{key}")
    exe = os.path.join(build, "publisher_census")
    if not os.path.exists(exe):
        os.makedirs(build, exist_ok=True)
        done = subprocess.run(["bash", "-c", f"cmake -S '{src}' -B '{build}' && make -C '{build}'"],
                              stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
        if done.returncode != 0:
            raise SystemExit(f"building publisher_census failed:\n{done.stderr[-3000:]}")
    return exe


_held_domains = []


def reserve_domains(n):
    # ROS domains for this run's systems, held for the life of the process: given by the caller
    # (HAMR_ROS_DOMAINS=a,b), or reserved with a lock file per domain, so runs side by side on one
    # host never share one (containers each have their own network, and discovery stays on the host)
    given = os.environ.get("HAMR_ROS_DOMAINS")
    if given:
        domains = [int(d) for d in given.split(",")]
        if len(domains) < n:
            raise SystemExit(f"HAMR_ROS_DOMAINS gives {len(domains)} domain(s), {n} needed")
        return domains[:n]
    chosen = []
    for d in random.sample(range(1, 101), 100):
        f = open(os.path.join(tempfile.gettempdir(), f"hamr-ros2-domain-{d}.lock"), "w")
        try:
            fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            f.close()
            continue
        _held_domains.append(f)
        chosen.append(d)
        if len(chosen) == n:
            return chosen
    raise SystemExit("no free ROS domain")


def main():
    if len(sys.argv) == 5 and sys.argv[1] == "--snapshot":
        snapshot(os.path.abspath(sys.argv[2]), sys.argv[3], sys.argv[4])
        return
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    py_ws, cpp_ws = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
    print(f"topic parity: {py_ws} vs {cpp_ws}", flush=True)
    os.environ["HAMR_PUBLISHER_CENSUS"] = build_census()
    py_domain, cpp_domain = reserve_domains(2)
    meta = {}
    ports = python_ports(py_ws, meta)
    ports_path = tempfile.NamedTemporaryFile(suffix=".json", delete=False).name
    with open(ports_path, "w") as f:
        json.dump({"ports": ports, "meta": meta}, f)
    py = take(py_ws, py_domain, ports_path, probe=True)
    cpp = take(cpp_ws, cpp_domain, ports_path, probe=False)
    endpoints = sum(len(e["pub"]) + len(e["sub"]) for e in py["nodes"].values())
    print(f"Python graph: {len(py['nodes'])} nodes, {endpoints} endpoints, "
          f"{len(py['delivered'])} topics with traffic, {len(py['silent'])} silent, "
          f"{len(py['handled'])} input(s) handled (C++ {len(cpp['handled'])}), "
          f"{len(py['boundary'])} stood in for, {len(py['contention'])} contention pair(s) "
          f"(C++ {len(cpp['contention'])}), {len(py['held'])} sampled input(s) held (C++ {len(cpp['held'])})", flush=True)
    for lang, snap in (("Python", py), ("C++", cpp)):
        if snap["contention_retries"]:
            rates = ", ".join(f"{r:.0f}" for r in snap["contention_retry_rates"])
            print(f"{lang}: {snap['contention_retries']} more contention round(s), at {rates} values/s", flush=True)
    strict = strict_mode(py_ws)
    notes = []
    problems = compare(py, cpp, strict, notes, ports, meta)
    print(f"mode: {'strict' if strict else 'lax'}; middleware: {os.environ.get('RMW_IMPLEMENTATION', 'the default')}", flush=True)
    for n in notes:
        print(f"  note: {n}", flush=True)
    for p in problems:
        print(f"  {p}", flush=True)
    if problems:
        print(f"FAIL topic parity ({len(problems)} problem(s))", flush=True)
        sys.exit(1)
    print("PASS topic parity", flush=True)


if __name__ == "__main__":
    main()
