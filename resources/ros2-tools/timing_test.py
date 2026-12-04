#!/usr/bin/env python3
"""Timer-period tests for HAMR's generated ROS 2 nodes, C++ or Python.

Runs against a built and sourced workspace generated from the Ros2/periods model
(doc/Ros2PythonNodes-design.md, milestone 4).  Each periodic thread of that model publishes once a
period, at 5, 500, 1001 and 1500 ms.

- The generated timer's period is exactly the modeled period in integer nanoseconds: read from the
  timer of each instantiated Python node, or from the generated C++ source.  1001 ms is the case a
  conversion through floating-point seconds gets wrong (1,000,999,999 ns); 500 and 1500 ms the cases
  integer millisecond-to-second arithmetic gets wrong (0 s and 1 s).
- The Python timer runs on the steady clock, as C++'s create_wall_timer does.
- Each node's executable, started with use_sim_time and no /clock publisher (simulated time
  paused at zero), still publishes at its period: a timer on ROS time would never fire.

Usage: python3 timing_test.py <workspace>
"""

import fcntl
import os
import random
import re
import signal
import subprocess
import sys
import tempfile
import time
import traceback



def reserve_domain():
    # A ROS domain held for the life of the process: given by the caller (HAMR_ROS_DOMAINS=a,...),
    # or reserved with a lock file per domain, so runs side by side on one host never share one
    given = os.environ.get("HAMR_ROS_DOMAINS")
    if given:
        return int(given.split(",")[0])
    for d in random.sample(range(1, 101), 100):
        f = open(os.path.join(tempfile.gettempdir(), f"hamr-ros2-domain-{d}.lock"), "w")
        try:
            fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            f.close()
            continue
        _held.append(f)
        return d
    raise SystemExit("no free ROS domain")


_held = []
# Discovery stays within this host (and container), in a domain of this run's own, so tests running
# side by side do not see each other's nodes; the nodes started below inherit both.
os.environ["ROS_AUTOMATIC_DISCOVERY_RANGE"] = "LOCALHOST"
os.environ["ROS_DOMAIN_ID"] = str(reserve_domain())

import importlib  # noqa: E402

import rclpy  # noqa: E402
from rclpy.clock import ClockType  # noqa: E402
from rclpy.executors import SingleThreadedExecutor  # noqa: E402
from rclpy.node import Node  # noqa: E402
from rclpy.qos import QoSProfile  # noqa: E402
from rcl_interfaces.srv import GetParameters  # noqa: E402
from rosidl_runtime_py.utilities import get_message  # noqa: E402

PERIODS_NS = {
    "proc_fast": 5_000_000,
    "proc_half": 500_000_000,
    "proc_odd": 1_001_000_000,
    "proc_slow": 1_500_000_000,
}
SYSTEM_TOPICS = ("/rosout", "/parameter_events")
OBSERVE_SECONDS = 9.0

results = []


def test(fn):
    try:
        fn()
        results.append((fn.__name__, None))
        print(f"PASS {fn.__name__}", flush=True)
    except Exception:
        results.append((fn.__name__, traceback.format_exc()))
        print(f"FAIL {fn.__name__}\n{traceback.format_exc()}", flush=True)
    return fn


def check(cond, what):
    if not cond:
        raise AssertionError(what)


def language(ws):
    src = os.path.join(ws, "src")
    if os.path.isdir(os.path.join(src, "periods_py_pkg")):
        return "python", "periods_py_pkg"
    if os.path.isdir(os.path.join(src, "periods_cpp_pkg")):
        return "cpp", "periods_cpp_pkg"
    raise SystemExit(f"{ws} is not a workspace generated from the Ros2/periods model")


def static_tests(ws, lang, pkg):
    if lang == "python":
        @test
        def python_timer_period_and_clock():
            for name, period in PERIODS_NS.items():
                cls = getattr(importlib.import_module(f"{pkg}.user_code.{name}_src"), name)
                node = cls()
                try:
                    timer = node.periodTimer_
                    check(timer.timer_period_ns == period,
                          f"{name}: timer period {timer.timer_period_ns} ns, expected {period}")
                    check(timer.clock.clock_type == ClockType.STEADY_TIME,
                          f"{name}: timer clock {timer.clock.clock_type}, expected STEADY_TIME")
                finally:
                    node.destroy_node()
    else:
        @test
        def cpp_timer_period():
            for name, period in PERIODS_NS.items():
                path = os.path.join(ws, "src", pkg, "src", "base_code", f"{name}_base_src.cpp")
                with open(path) as f:
                    found = re.findall(r"create_wall_timer\(std::chrono::nanoseconds\((\d+)\)", f.read())
                check(found == [str(period)], f"{name}: create_wall_timer periods {found}, expected [{period}]")


def start(pkg, name):
    # output goes to a file: a node that logs every 5 ms would fill a pipe nobody reads
    log = tempfile.TemporaryFile(mode="w+")
    proc = subprocess.Popen(
        ["ros2", "run", pkg, f"{name}_exe", "--ros-args", "-p", "use_sim_time:=true"],
        stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
    proc.log = log
    return proc


def output(proc):
    proc.log.seek(0)
    return proc.log.read()[-2000:]


def stop(proc):
    if proc.poll() is None:
        os.killpg(proc.pid, signal.SIGINT)
        try:
            proc.wait(10)
        except subprocess.TimeoutExpired:
            os.killpg(proc.pid, signal.SIGKILL)
            proc.wait()


def own_topic(observer, name):
    # the one topic the node publishes besides the ones every node has
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        try:
            pubs = observer.get_publisher_names_and_types_by_node(name, "/")
        except Exception:
            pubs = []
        own = [(t, ty[0]) for (t, ty) in pubs if t not in SYSTEM_TOPICS]
        if own:
            check(len(own) == 1, f"{name} publishes {own}")
            return own[0]
        time.sleep(0.2)
    raise AssertionError(f"{name} did not appear in the graph")


def sim_time_on(observer, executor, name):
    # asked through the node's parameter service rather than `ros2 param get`, which starts the ros2
    # daemon, a process that outlives the command and keeps its output open
    client = observer.create_client(GetParameters, f"/{name}/get_parameters")
    try:
        check(client.wait_for_service(timeout_sec=30), f"{name}: no parameter service")
        future = client.call_async(GetParameters.Request(names=["use_sim_time"]))
        deadline = time.monotonic() + 30
        while not future.done() and time.monotonic() < deadline:
            executor.spin_once(timeout_sec=0.05)
        check(future.done(), f"{name}: get_parameters did not answer")
        return future.result().values[0].bool_value
    finally:
        observer.destroy_client(client)


def dynamic_tests(pkg):
    @test
    def runs_at_period_with_sim_time_paused():
        procs = {name: start(pkg, name) for name in PERIODS_NS}
        observer = Node("timing_observer")
        executor = SingleThreadedExecutor()
        executor.add_node(observer)
        arrivals = {name: [] for name in PERIODS_NS}
        try:
            for name in PERIODS_NS:
                topic, type_name = own_topic(observer, name)
                observer.create_subscription(
                    get_message(type_name), topic,
                    lambda msg, n=name: arrivals[n].append(time.monotonic()), QoSProfile(depth=1000))
            for name in PERIODS_NS:
                check(sim_time_on(observer, executor, name),
                      f"{name}: use_sim_time is not set, so the test proves nothing")
            # let the subscriptions match, then observe
            settle = time.monotonic() + 2.0
            while time.monotonic() < settle:
                executor.spin_once(timeout_sec=0.05)
            for name in PERIODS_NS:
                arrivals[name].clear()
            end = time.monotonic() + OBSERVE_SECONDS
            while time.monotonic() < end:
                executor.spin_once(timeout_sec=0.05)
            for name, proc in procs.items():
                check(proc.poll() is None, f"{name} exited:\n{output(proc)}")
        finally:
            executor.shutdown()
            observer.destroy_node()
            for proc in procs.values():
                stop(proc)

        # The count bounds the rate of the 5 ms node, whose single intervals are noise; the
        # slower nodes' mean interval, over several periods, must be within 5% of the period.
        problems = []
        for name, period_ns in PERIODS_NS.items():
            times = arrivals[name]
            period = period_ns / 1e9
            expected = OBSERVE_SECONDS / period
            intervals = [b - a for a, b in zip(times, times[1:])]
            mean = sum(intervals) / len(intervals) if intervals else float("nan")
            print(f"  {name}: {len(times)} messages in {OBSERVE_SECONDS} s (about {expected:.0f} expected), "
                  f"mean interval {mean:.4f} s", flush=True)
            if not 0.8 * expected <= len(times) <= 1.2 * expected + 1:
                problems.append(f"{name}: {len(times)} messages in {OBSERVE_SECONDS} s, expected about {expected:.0f}")
            elif period >= 0.1 and abs(mean - period) > 0.05 * period:
                problems.append(f"{name}: mean interval {mean:.4f} s, expected {period:.3f} s")
        check(not problems, "; ".join(problems))


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    ws = os.path.abspath(sys.argv[1])
    lang, pkg = language(ws)
    print(f"timing tests: {lang} workspace {ws}", flush=True)
    rclpy.init()
    try:
        static_tests(ws, lang, pkg)
        dynamic_tests(pkg)
    finally:
        rclpy.shutdown()
    failed = [n for (n, e) in results if e is not None]
    print(f"{len(results) - len(failed)} passed, {len(failed)} failed", flush=True)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
