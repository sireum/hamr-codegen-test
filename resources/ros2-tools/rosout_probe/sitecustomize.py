# Loaded by every Python process of the Python system that topic_parity_test.py launches (through
# PYTHONPATH), when HAMR_ROSOUT_PROBE_DIR is set.  For each /rosout subscription it counts, per
# node, in <dir>/<node>.json: "received", the calls of the subscription's callback, and "handled",
# the calls of the port's user handler handle_<port> -- in a strict node the callback only queues
# the record and the dispatch worker calls the handler later, so receipt alone does not show that
# the handler ran.  This is evidence that a node subscribed to /rosout handles the records, which
# its handler deliberately does not log (that would feed them back).  The probe itself neither
# logs nor publishes.
import json
import os
import re
import threading

_probe_dir = os.environ.get("HAMR_ROSOUT_PROBE_DIR")
if _probe_dir:
    try:
        import rclpy.node as _rclpy_node

        _create_subscription = _rclpy_node.Node.create_subscription

        def _probing_create_subscription(self, msg_type, topic, callback, *args, **kwargs):
            if topic != "/rosout":
                return _create_subscription(self, msg_type, topic, callback, *args, **kwargs)
            path = os.path.join(_probe_dir, self.get_fully_qualified_name().strip("/").replace("/", ".") + ".json")
            counts = {"received": 0, "handled": 0}
            lock = threading.Lock()

            def bump(*kinds):
                # the callback and the handler can run on several threads at once; the probe must
                # never fail the node, and a reader must never see the file half written
                try:
                    with lock:
                        for kind in kinds:
                            counts[kind] += 1
                        tmp = f"{path}.{threading.get_ident()}.tmp"
                        with open(tmp, "w") as f:
                            json.dump(counts, f)
                        os.replace(tmp, path)
                except Exception:
                    pass

            # the generated callback is accept_<port> (strict), event_handle_<port> or the user's
            # handle_<port> itself (lax)
            name = getattr(callback, "__name__", "")
            handler = "handle_" + re.sub(r"^(accept_|event_handle_|handle_)", "", name)
            if name == handler:
                def probed(msg):
                    bump("received", "handled")
                    return callback(msg)
            else:
                def probed(msg):
                    bump("received")
                    return callback(msg)
                user = getattr(self, handler, None)
                if user is not None:
                    # the generated code calls self.handle_<port>, which this instance attribute
                    # now answers
                    def handled(*a, **kw):
                        bump("handled")
                        return user(*a, **kw)
                    setattr(self, handler, handled)
            return _create_subscription(self, msg_type, topic, probed, *args, **kwargs)

        _rclpy_node.Node.create_subscription = _probing_create_subscription
    except Exception:
        pass
