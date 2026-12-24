#!/usr/bin/env python3
"""Dispatch-semantics tests for HAMR's generated ROS 2 Python nodes.

Runs against a built and sourced workspace generated from the Ros2/periodic-events model
(doc/Ros2PythonNodes-design.md, milestone 3), in strict or lax mode -- the mode is read from the
generated code.  The generated nodes are driven directly: subscription callbacks, timer callbacks
and entry points are called from the test, and the user handlers are overridden in subclasses, so
no other node and no executor is needed.

Usage: python3 dispatch_semantics_test.py <workspace>
"""

import importlib
import sys
import threading
import time
import traceback

import rclpy

PKG = "periodic_events_py_pkg"
MSG_PKG = "periodic_events_cpp_pkg_interfaces"

msgs = importlib.import_module(f"{MSG_PKG}.msg")
Integer32 = msgs.Integer32
Empty = msgs.Empty


def user_class(name):
    return getattr(importlib.import_module(f"{PKG}.user_code.{name}_src"), name)


def i32(v):
    return Integer32(data=v)


results = []


class SlowCopy:
    # Stands for a message whose deep copy takes long: copying it waits for gate (releasing the GIL,
    # as a long copy lets other threads run), then yields an Int32 holding value.
    def __init__(self, value):
        self.value = value
        self.copying = threading.Event()
        self.gate = threading.Event()

    def __deepcopy__(self, memo):
        self.copying.set()
        self.gate.wait()
        return i32(self.value)


def stop_during_copy(n, slow):
    # With slow's copy in progress on the dispatch worker, an acceptor and stop_dispatching must not
    # wait for it.  A watchdog ends the copy should either never return, so the test fails instead
    # of hanging.  Returns how long the acceptor and the stop took.
    check(slow.copying.wait(5), "copy did not start")
    watchdog = threading.Timer(20.0, slow.gate.set)
    watchdog.daemon = True
    watchdog.start()
    try:
        t0 = time.monotonic()
        n.accept_reading(i32(2))
        accept_elapsed = time.monotonic() - t0
        t0 = time.monotonic()
        n.stop_dispatching()
        stop_elapsed = time.monotonic() - t0
    finally:
        watchdog.cancel()
        slow.gate.set()
    check(accept_elapsed < 1.0, f"an acceptor waited {accept_elapsed:.2f} s for a copy")
    check(stop_elapsed < 15.0, f"stop_dispatching took {stop_elapsed:.2f} s during a copy")


class RecordingLogger:
    # Wraps a node's logger, recording error and warning messages
    def __init__(self, inner, errors, warnings):
        self.inner = inner
        self.errors = errors
        self.warnings = warnings

    def error(self, message, *args, **kwargs):
        self.errors.append(message)
        return self.inner.error(message, *args, **kwargs)

    def warning(self, message, *args, **kwargs):
        self.warnings.append(message)
        return self.inner.warning(message, *args, **kwargs)

    def __getattr__(self, name):
        return getattr(self.inner, name)


def test(fn):
    name = fn.__name__
    try:
        fn()
        results.append((name, None))
        print(f"PASS {name}")
    except Exception:
        results.append((name, traceback.format_exc()))
        print(f"FAIL {name}\n{traceback.format_exc()}")
    return fn


def check(cond, what):
    if not cond:
        raise AssertionError(what)


# ------------------------------------------------------------------------------------------------
# strict mode
# ------------------------------------------------------------------------------------------------

def drain(node, timeout=10.0):
    # Dispatches are serialized in request order, so once a marker requested now has run, every
    # dispatch requested before it has finished.
    done = threading.Event()
    with node.state_lock_:
        node.request_dispatch_(done.set)
    check(done.wait(timeout), "dispatch worker did not drain")


def strict_sporadic():
    base = user_class("proc_ssink")

    class SSink(base):
        def __init__(self):
            self.behavior = lambda node, msg: None
            self.sent = []
            self.active = 0
            self.max_active = 0
            self.dispatched = []
            self.discarded = 0
            self.ticks = 0
            self.errors = []
            self.warnings = []
            self.publish_gate = None
            self.publishing = threading.Event()
            super().__init__()

        def get_logger(self):
            return RecordingLogger(super().get_logger(), self.errors, self.warnings)

        def sendOut_result(self, msg):
            # publish_gate, when set, holds the publish before it reaches its publisher; the real
            # publisher then runs, and the test may have destroyed the node meanwhile
            if self.publish_gate is not None:
                self.publishing.set()
                self.publish_gate.wait()
                super().sendOut_result(msg)
            self.sent.append(("result", msg.data))

        def sendOut_finished(self, msg):
            self.sent.append(("finished", None))

        def handle_reading(self, msg):
            self.active += 1
            self.max_active = max(self.max_active, self.active)
            try:
                self.dispatched.append(msg.data)
                self.behavior(self, msg)
            finally:
                self.active -= 1

        def handle_tick(self):
            self.ticks += 1

        def discard_outputs_(self):
            self.discarded += 1
            super().discard_outputs_()

    def fresh():
        n = SSink()
        n.start_dispatching()
        return n

    @test
    def strict_sporadic_concurrent_arrivals_serialized():
        n = fresh()
        baseline = threading.active_count()
        peak = [baseline]

        def slow(node, msg):
            peak[0] = max(peak[0], threading.active_count())
            time.sleep(0.001)
        n.behavior = slow

        def burst(k):
            for i in range(200):
                n.accept_reading(i32(k * 1000 + i))
        workers = [threading.Thread(target=burst, args=(k,)) for k in range(8)]
        for w in workers:
            w.start()
        for w in workers:
            w.join()
        drain(n)
        check(n.max_active == 1, f"dispatches overlapped (max {n.max_active} at once)")
        check(1 <= len(n.dispatched) <= 1600, f"{len(n.dispatched)} dispatches for 1600 arrivals")
        check(n.discarded == 0, "an entry point raised")
        # the 8 burst threads are gone by the time the peak is sampled late; the worker is the only
        # thread the node adds
        check(peak[0] <= baseline + 8, f"threads grew to {peak[0]} from {baseline}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_sporadic_inputs_stable_within_dispatch():
        n = fresh()
        seen = []
        started = threading.Event()

        def reads_twice(node, msg):
            seen.append(node.get_level().data)
            started.set()
            time.sleep(0.3)
            seen.append(node.get_level().data)
        n.behavior = reads_twice
        n.accept_level(i32(1))
        n.accept_reading(i32(0))
        check(started.wait(5), "dispatch did not start")
        n.accept_level(i32(2))
        drain(n)
        check(seen == [1, 1], f"level changed within one dispatch: {seen}")
        # the next dispatch sees the new value
        seen.clear()
        n.behavior = lambda node, msg: seen.append(node.get_level().data)
        n.accept_reading(i32(0))
        drain(n)
        check(seen == [2], f"next dispatch saw {seen}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_put_copies():
        n = fresh()

        def put_then_mutate(node, msg):
            m = i32(7)
            node.put_result(m)
            m.data = 99
        n.behavior = put_then_mutate
        n.accept_reading(i32(0))
        drain(n)
        check(n.sent == [("result", 7)], f"sent {n.sent}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_get_copies():
        n = fresh()
        seen = []

        def mutate_get(node, msg):
            a = node.get_level()
            a.data = 1234
            seen.append(node.get_level().data)
        n.behavior = mutate_get
        n.accept_level(i32(5))
        n.accept_reading(i32(0))
        drain(n)
        check(seen == [5], f"mutating get_level's result changed the input: {seen}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_dispatched_value_is_a_copy():
        n = fresh()
        got = []

        def keep_and_mutate(node, msg):
            got.append(msg)
            msg.data = 99
        n.behavior = keep_and_mutate
        received = i32(3)
        n.accept_reading(received)
        drain(n)
        check(len(got) == 1, f"handler ran {len(got)} times")
        check(got[0] is not received, "the handler got the received object itself")
        check(received.data == 3, f"mutating the handler's argument changed the received message: {received.data}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_init_copies():
        n = fresh()
        seen = []
        m = i32(8)
        n.init_level(m)
        m.data = 80
        n.behavior = lambda node, msg: seen.append(node.get_level().data)
        n.accept_reading(i32(0))
        drain(n)
        check(seen == [8], f"mutating init_level's argument changed the input: {seen}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_depth_one_replacement():
        n = fresh()
        gate = threading.Event()
        running = threading.Event()

        def block_first(node, msg):
            if msg.data == 1:
                running.set()
                gate.wait(5)
        n.behavior = block_first
        n.accept_reading(i32(1))
        check(running.wait(5), "first dispatch did not start")
        for v in (2, 3, 4, 5):
            n.accept_reading(i32(v))
        gate.set()
        drain(n)
        check(n.dispatched == [1, 5], f"dispatched {n.dispatched}; expected the newest arrival only")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_exception_reported_outputs_dropped_worker_survives():
        n = fresh()

        def fail_on_13(node, msg):
            node.put_result(i32(msg.data))
            if msg.data == 13:
                raise RuntimeError("deliberate")
        n.behavior = fail_on_13
        n.accept_reading(i32(13))
        drain(n)
        n.accept_reading(i32(14))
        drain(n)
        check(n.discarded == 1, f"discard_outputs_ ran {n.discarded} times")
        check(n.sent == [("result", 14)], f"sent {n.sent}")
        check(len(n.errors) == 1 and "deliberate" in n.errors[0], f"errors logged: {n.errors}")
        check(n.dispatch_worker_.is_alive(), "worker died")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_event_port_dispatch():
        n = fresh()
        n.accept_tick(Empty())
        drain(n)
        check(n.ticks == 1, f"handle_tick ran {n.ticks} times")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_shutdown():
        n = fresh()
        worker = n.dispatch_worker_
        t0 = time.monotonic()
        n.stop_dispatching()
        check(time.monotonic() - t0 < 1.0, "idle stop was slow")
        check(not worker.is_alive(), "worker still alive after stop")
        n.accept_reading(i32(1))
        time.sleep(0.2)
        check(n.dispatched == [], f"dispatched after stop: {n.dispatched}")
        n.start_dispatching()
        check(n.dispatch_worker_ is worker, "dispatching restarted after stop")
        n.destroy_node()

        # stopping while an entry point runs waits for it
        n = fresh()
        running = threading.Event()

        def slow(node, msg):
            running.set()
            time.sleep(0.5)
        n.behavior = slow
        n.accept_reading(i32(1))
        check(running.wait(5), "dispatch did not start")
        worker = n.dispatch_worker_
        n.stop_dispatching()
        check(not worker.is_alive(), "worker still alive after stop with a running dispatch")
        check(n.dispatched == [1], f"dispatched {n.dispatched}")
        n.destroy_node()

    @test
    def strict_shutdown_timeout_closes_publishing():
        # an entry point that outlives stop_dispatching's join must not publish afterwards, when the
        # runner has destroyed the node.  The entry point is held until stop has returned, so the
        # outcome does not depend on scheduling.
        n = fresh()
        running = threading.Event()
        release = threading.Event()
        finished = threading.Event()

        def outlives_stop(node, msg):
            running.set()
            release.wait()
            node.put_result(i32(1))
            finished.set()
        n.behavior = outlives_stop
        n.accept_reading(i32(1))
        check(running.wait(5), "dispatch did not start")
        worker = n.dispatch_worker_
        # releases the entry point should stop never return, so the test fails instead of hanging
        watchdog = threading.Timer(20.0, release.set)
        watchdog.daemon = True
        watchdog.start()
        try:
            t0 = time.monotonic()
            n.stop_dispatching()
            elapsed = time.monotonic() - t0
        finally:
            watchdog.cancel()
            release.set()
        check(4.5 <= elapsed < 15.0, f"stop_dispatching took {elapsed:.2f} s, not its 5 s bound")
        check(any("still running" in w for w in n.warnings), f"warnings: {n.warnings}")
        n.destroy_node()
        check(finished.wait(5), "entry point did not finish")
        worker.join(5)
        check(n.sent == [], f"published after dispatching stopped: {n.sent}")

    @test
    def strict_shutdown_bounded_during_a_copy():
        # put_ copies the message; a copy that takes long holds up neither an acceptor nor the stop,
        # and what is put after the stop is not published
        n = fresh()
        slow = SlowCopy(1)
        n.behavior = lambda node, msg: node.put_result(slow)
        n.accept_reading(i32(1))
        worker = n.dispatch_worker_
        stop_during_copy(n, slow)
        check(any("still running" in w for w in n.warnings), f"warnings: {n.warnings}")
        n.destroy_node()
        worker.join(5)
        check(not worker.is_alive(), "worker did not finish once the copy returned")
        check(n.sent == [], f"sent {n.sent}")

    def publish_in_progress_at_stop(destroy_before_release):
        # A dispatch puts two outputs; the first publish is held before it reaches its publisher
        # while stop_dispatching runs.  Stop must return at its bound, and the second publish must
        # never start.  Returns the node, released, its worker finished.
        n = fresh()
        n.publish_gate = threading.Event()

        def two_outputs(node, msg):
            node.put_result(i32(1))
            node.put_finished()
        n.behavior = two_outputs
        n.accept_reading(i32(1))
        check(n.publishing.wait(5), "publish did not start")
        worker = n.dispatch_worker_
        # releases the publish should stop never return (a stop that waits for it unboundedly), so
        # the test fails instead of hanging
        watchdog = threading.Timer(20.0, n.publish_gate.set)
        watchdog.daemon = True
        watchdog.start()
        try:
            t0 = time.monotonic()
            n.stop_dispatching()
            elapsed = time.monotonic() - t0
        finally:
            watchdog.cancel()
            if not destroy_before_release:
                n.publish_gate.set()
        if destroy_before_release:
            n.destroy_node()
            n.publish_gate.set()
        check(elapsed < 15.0, f"stop_dispatching took {elapsed:.2f} s with a publish in progress")
        check(any("publish was still in progress" in w for w in n.warnings), f"warnings: {n.warnings}")
        worker.join(5)
        check(not worker.is_alive(), "worker did not finish once the publish was released")
        return n

    @test
    def strict_shutdown_bounded_with_a_publish_in_progress():
        # the publish in progress completes through the live node; the next one never starts
        n = publish_in_progress_at_stop(destroy_before_release=False)
        check(n.sent == [("result", 1)], f"sent {n.sent}")
        check(n.errors == [], f"errors: {n.errors}")
        n.destroy_node()

    @test
    def strict_shutdown_publish_meets_destroyed_node():
        # the runner destroys the node before the publish reaches its publisher: rclpy refuses the
        # destroyed handle, and the publish is dropped, not reported; the next one never starts
        n = publish_in_progress_at_stop(destroy_before_release=True)
        check(n.sent == [], f"sent {n.sent}")
        check(n.errors == [], f"errors: {n.errors}")


def strict_periodic():
    base = user_class("proc_psink")

    class PSink(base):
        def __init__(self):
            self.record = []
            self.behavior = None
            self.sent = []
            super().__init__()

        def sendOut_echo(self, msg):
            self.sent.append(msg.data)

        def timeTriggered(self):
            if self.behavior is not None:
                self.behavior(self)
                return
            tick = self.get_tick()
            reading = self.get_reading()
            level = self.get_level()
            self.record.append((tick is not None, None if reading is None else reading.data,
                                None if level is None else level.data))

    def fresh():
        n = PSink()
        n.start_dispatching()
        return n

    def tick(n):
        n.request_time_triggered_()
        drain(n)

    @test
    def strict_periodic_event_absence():
        n = fresh()
        n.accept_reading(i32(5))
        n.accept_tick(Empty())
        n.accept_level(i32(9))
        tick(n)
        tick(n)
        n.accept_reading(i32(6))
        tick(n)
        check(n.record == [(True, 5, 9), (False, None, 9), (False, 6, 9)], f"record {n.record}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_periodic_data_default_before_first_value():
        n = PSink.__new__(PSink)
        # a node whose initialize entry point does not initialize the data port still reads a
        # value: the base class seeds every incoming data port with a default (value-initialized)
        # message before initialize, so the level is Integer32's 0, not None
        PSink.initialize = lambda self: None
        try:
            n.__init__()
        finally:
            del PSink.initialize
        n.start_dispatching()
        tick(n)
        check(n.record == [(False, None, 0)], f"record {n.record}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_periodic_put_copies_and_publishes():
        n = fresh()

        def put_then_mutate(node):
            m = i32(4)
            node.put_echo(m)
            m.data = 40
        n.behavior = put_then_mutate
        tick(n)
        check(n.sent == [4], f"sent {n.sent}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_periodic_event_input_is_a_copy():
        # the frozen event input must not share the object the middleware delivered: changing that
        # object during the dispatch must not change what get_<port> returns
        n = fresh()
        received = i32(3)
        seen = []

        def mutate_received(node):
            seen.append(node.get_reading().data)
            received.data = 99
            seen.append(node.get_reading().data)
        n.behavior = mutate_received
        n.accept_reading(received)
        tick(n)
        check(seen == [3, 3], f"get_reading returned {seen}")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def strict_periodic_shutdown_bounded_during_input_freeze():
        # freezing a data input copies it; a copy that takes long holds up neither an acceptor nor
        # the stop
        n = fresh()
        slow = SlowCopy(7)
        n.accept_level(slow)
        n.request_time_triggered_()
        worker = n.dispatch_worker_
        stop_during_copy(n, slow)
        n.destroy_node()
        worker.join(5)
        check(not worker.is_alive(), "worker did not finish once the copy returned")

    @test
    def strict_periodic_ticks_coalesce():
        n = fresh()
        gate = threading.Event()
        running = threading.Event()
        runs = []

        def block_first(node):
            runs.append(1)
            if len(runs) == 1:
                running.set()
                gate.wait(5)
        n.behavior = block_first
        n.request_time_triggered_()
        check(running.wait(5), "first dispatch did not start")
        for _ in range(5):
            n.request_time_triggered_()
        gate.set()
        drain(n)
        check(len(runs) == 2, f"{len(runs)} dispatches for 6 ticks, one running and five while it ran")
        n.stop_dispatching()
        n.destroy_node()

    @test
    def deepcopy_isolates_rosidl_containers():
        # the generated copies rely on copy.deepcopy for every message shape: nested messages,
        # sequences (array.array, lists) and fixed arrays (numpy)
        import copy
        from rcl_interfaces.msg import Parameter, ParameterValue
        p = Parameter(name="x", value=ParameterValue(double_array_value=[1.0, 2.0],
                                                     string_array_value=["a"]))
        q = copy.deepcopy(p)
        q.value.double_array_value[0] = 9.0
        q.value.string_array_value.append("b")
        check(list(p.value.double_array_value) == [1.0, 2.0], "sequence shared")
        check(list(p.value.string_array_value) == ["a"], "string sequence shared")
        try:
            from geometry_msgs.msg import PoseWithCovariance
        except ImportError:
            print("     (geometry_msgs not installed; fixed-size array case skipped)")
            return
        c = PoseWithCovariance()
        c.covariance[0] = 1.0
        d = copy.deepcopy(c)
        d.covariance[0] = 5.0
        d.pose.position.x = 3.0
        check(c.covariance[0] == 1.0, "fixed-size (numpy) array shared")
        check(c.pose.position.x == 0.0, "nested message shared")

    @test
    def strict_periodic_exception_still_consumes_events():
        n = fresh()

        def fail(node):
            raise RuntimeError("deliberate")
        n.behavior = fail
        n.accept_reading(i32(5))
        tick(n)
        n.behavior = None
        tick(n)
        check(n.record == [(False, None, 0)], f"record {n.record}")
        n.stop_dispatching()
        n.destroy_node()


# ------------------------------------------------------------------------------------------------
# lax mode
# ------------------------------------------------------------------------------------------------

def lax():
    pbase = user_class("proc_psink")
    sbase = user_class("proc_ssink")

    class PSink(pbase):
        def __init__(self):
            self.record = []
            self.gate = None
            self.running = threading.Event()
            self.changed_during_dispatch = False
            super().__init__()

        def timeTriggered(self):
            reading = self.get_reading()
            if self.gate is not None:
                self.running.set()
                self.gate.wait(5)
            # read again after any wait: the dispatch's events must not change while it runs
            if self.get_reading() is not reading:
                self.changed_during_dispatch = True
            self.record.append((self.get_tick() is not None, None if reading is None else reading.data))

    class SSink(sbase):
        def __init__(self):
            self.ticks = 0
            super().__init__()

        def handle_tick(self):
            self.ticks += 1

    @test
    def lax_periodic_event_absence():
        n = PSink()
        # through the subscriptions' own callbacks, as the executor would call them
        n.reading_subscription_.callback(i32(5))
        n.tick_subscription_.callback(Empty())
        n.timeTriggeredCaller()
        n.timeTriggeredCaller()
        n.reading_subscription_.callback(i32(6))
        n.timeTriggeredCaller()
        check(n.record == [(True, 5), (False, None), (False, 6)], f"record {n.record}")
        check(n.periodTimer_.callback == n.timeTriggeredCaller, "timer is not bound to timeTriggeredCaller")
        n.destroy_node()

    @test
    def lax_periodic_overlapping_ticks():
        # the timer's callback group is reentrant, so a tick can come while a dispatch still runs
        n = PSink()
        n.gate = threading.Event()
        n.reading_subscription_.callback(i32(5))
        first = threading.Thread(target=n.timeTriggeredCaller)
        first.start()
        check(n.running.wait(5), "first dispatch did not start")
        n.reading_subscription_.callback(i32(6))
        n.timeTriggeredCaller()          # a tick during the dispatch: skipped
        n.gate.set()
        first.join(5)
        n.gate = None
        n.timeTriggeredCaller()          # the next tick sees what arrived meanwhile
        n.timeTriggeredCaller()
        check(n.record == [(False, 5), (False, 6), (False, None)], f"record {n.record}")
        check(not n.changed_during_dispatch, "a dispatch's event changed while it ran")
        n.destroy_node()

    @test
    def lax_periodic_get_aliases_stored_message():
        # lax mode keeps the C++ lax contract: get_<port> returns the stored message itself
        n = PSink()
        m = i32(3)
        n.level_subscription_.callback(m)
        check(n.get_level() is m, "lax get_level did not return the stored message")
        n.destroy_node()

    @test
    def lax_sporadic_event_port():
        n = SSink()
        n.tick_subscription_.callback(Empty())
        check(n.ticks == 1, f"handle_tick ran {n.ticks} times")
        n.destroy_node()


def main():
    ws = sys.argv[1] if len(sys.argv) > 1 else "."
    rclpy.init()
    try:
        strict = hasattr(user_class("proc_ssink"), "start_dispatching")
        print(f"workspace {ws}: {'strict' if strict else 'lax'} mode")
        if strict:
            strict_sporadic()
            strict_periodic()
        else:
            lax()
    finally:
        rclpy.try_shutdown()
    failed = [n for (n, e) in results if e is not None]
    print(f"{len(results) - len(failed)} passed, {len(failed)} failed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
