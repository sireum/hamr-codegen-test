#!/usr/bin/env python3
"""Checks every generated ROS 2 Python node package in a built workspace
(doc/Ros2PythonNodes-design.md in hamr-codegen, milestone 2).

Run with the workspace's install/setup.bash sourced:

    python3 validate_python_workspace.py <workspace>

Checks, for the whole workspace and for each <model>_py_pkg under <workspace>/src:
  - every .py file under src/ parses (launch files and lint tests included), without writing bytecode;
  - every node-package module imports on its own, each in a fresh interpreter, so no module depends
    on another having been imported first;
  - every node class can be instantiated, and its node destroyed again;
  - the console entry points are exactly <node>_exe -> <pkg>.base_code.<node>_runner:main, one per
    node, plus those the user adds in setup.py's preserved region (extra_console_scripts), each
    resolving to its function, and every node executable starts and keeps running;
  - enumToString covers every enum message the interfaces packages declare, labels each value
    "<Enum> <value>" with the value matching its constant, reports an undeclared value as unknown,
    and rejects a message that is not an enum.
Exits nonzero if any check fails.
"""
import ast
import json
import os
import re
import signal
import subprocess
import sys
import textwrap
import time

failures = []

# how long each executable must stay up for "starts and keeps running"
RUN_SECONDS = 3.0


def report(ok, what, detail=""):
    print(f"{'ok  ' if ok else 'FAIL'} {what}")
    if not ok:
        failures.append(what)
        if detail.strip():
            print(textwrap.indent(detail.strip(), "    "))


def run_python(code):
    r = subprocess.run([sys.executable, "-c", code], capture_output=True, text=True, timeout=120)
    return r.returncode, r.stdout + r.stderr


def check_parse(ws):
    bad = []
    count = 0
    for d, dirs, files in os.walk(os.path.join(ws, "src")):
        for f in files:
            if f.endswith(".py"):
                count += 1
                p = os.path.join(d, f)
                try:
                    ast.parse(open(p).read(), p)
                except SyntaxError as e:
                    bad.append(f"{os.path.relpath(p, ws)}:{e.lineno}: {e.msg}")
    report(not bad, f"parse {count} .py files under src/", "\n".join(bad))


# The enum messages the interfaces packages declare: every message with constants
# (uint8 <FIELD>_<VALUE>=<n>) and the one uint8 field they select.  Read from the .msg files, so the
# expected coverage does not depend on what the converter imports.
def declared_enums(ws):
    enums = {}
    for pkg in os.listdir(os.path.join(ws, "src")):
        msg_dir = os.path.join(ws, "src", pkg, "msg")
        if not pkg.endswith("_interfaces") or not os.path.isdir(msg_dir):
            continue
        for f in sorted(os.listdir(msg_dir)):
            lines = [l.strip() for l in open(os.path.join(msg_dir, f)) if l.strip() and not l.startswith("#")]
            consts = {}
            fields = []
            for l in lines:
                m = re.fullmatch(r"uint8 ([A-Z][A-Z0-9_]*)=(\d+)", l)
                if m:
                    consts[m.group(1)] = int(m.group(2))
                elif re.fullmatch(r"\S+ \w+", l):
                    fields.append(l.split()[1])
            if consts:
                enums[f[:-len(".msg")]] = (pkg, fields, consts)
    return enums


def declared_console_scripts(ws, pkg):
    # The console scripts the package's setup.py declares -- the generated ones and those the user
    # adds in its preserved region (extra_console_scripts) -- as name -> target: setup.py run as
    # setuptools would run it, in a fresh interpreter in the package directory, with setuptools'
    # own setup() replaced by one that only records what it is given (the rest of setuptools,
    # find_packages included, works as in a build)
    rc, out = run_python(textwrap.dedent(f"""
        import json, os, runpy, setuptools
        os.chdir({os.path.join(ws, "src", pkg)!r})
        given = {{}}
        setuptools.setup = lambda **kw: given.update(kw)
        runpy.run_path("setup.py", run_name="__main__")
        scripts = given.get("entry_points", {{}}).get("console_scripts", [])
        print("DECLARED " + json.dumps(dict((n.strip(), t.strip()) for n, t in (s.split("=", 1) for s in scripts))))
        """))
    declared = [line for line in out.splitlines() if line.startswith("DECLARED ")]
    report(rc == 0 and len(declared) == 1, f"setup.py of {pkg} declares its console scripts", out)
    return json.loads(declared[0][len("DECLARED "):]) if rc == 0 and len(declared) == 1 else {}


def check_package(ws, pkg, enums):
    base_dir = os.path.join(ws, "src", pkg, pkg)
    modules = []
    for sub in ("base_code", "user_code"):
        d = os.path.join(base_dir, sub)
        for f in sorted(os.listdir(d)):
            if f.endswith(".py") and f != "__init__.py":
                modules.append(f"{pkg}.{sub}.{f[:-3]}")

    for m in modules:
        rc, out = run_python(f"import importlib; importlib.import_module({m!r})")
        report(rc == 0, f"import {m}", out)

    nodes = [m.rsplit(".", 1)[1][:-len("_src")] for m in modules if ".user_code." in m and m.endswith("_src")]
    for n in nodes:
        rc, out = run_python(textwrap.dedent(f"""
            import importlib, rclpy
            rclpy.init()
            try:
                node = getattr(importlib.import_module({pkg + ".user_code." + n + "_src"!r}), {n!r})()
                node.destroy_node()
            finally:
                rclpy.shutdown()
            """))
        report(rc == 0, f"instantiate {n}", out)

    # entry points: exactly one per node, named and targeted as the generator promises, and the
    # user's own from setup.py's preserved region
    expected = {f"{n}_exe": f"{pkg}.base_code.{n}_runner:main" for n in nodes}
    declared = declared_console_scripts(ws, pkg)
    for exe, target in sorted(expected.items()):
        report(declared.get(exe) == target, f"setup.py of {pkg} declares {exe} -> {target}",
               f"declared: {declared.get(exe)}")
    rc, out = run_python(textwrap.dedent(f"""
        import importlib
        from importlib.metadata import entry_points
        # setuptools records the distribution name normalized, with dashes for underscores
        canon = lambda n: n.replace("_", "-").lower()
        eps = [ep for ep in entry_points(group="console_scripts")
               if ep.dist is not None and canon(ep.dist.name) == canon({pkg!r})]
        found = {{ep.name: ep.value for ep in eps}}
        assert found == {declared!r}, f"entry points {{found}}, expected {declared!r}"
        for ep in eps:
            # the target as the entry point parses it: module and attribute, the attribute possibly
            # dotted (Class.method), any extras suffix ("main [feature]") left out
            target = importlib.import_module(ep.module)
            for a in ep.attr.split("."):
                target = getattr(target, a)
            # equal, not identical: a bound method (a classmethod's) is a new object per lookup
            assert ep.load() == target, ep.name
            assert callable(target), f"{{ep.name}}: {{ep.value}} is not callable"
        """))
    report(rc == 0, f"console entry points of {pkg}: {' '.join(sorted(declared))}", out)

    # every executable starts and is still running after RUN_SECONDS
    lib = os.path.join(ws, "install", pkg, "lib", pkg)
    procs = {}
    for exe in sorted(expected):
        path = os.path.join(lib, exe)
        if not os.access(path, os.X_OK):
            report(False, f"run {exe}", f"no executable at {path}")
            continue
        procs[exe] = subprocess.Popen([path], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                      start_new_session=True)
    time.sleep(RUN_SECONDS)
    for exe, p in procs.items():
        alive = p.poll() is None
        if alive:
            os.killpg(p.pid, signal.SIGINT)
        try:
            out, _ = p.communicate(timeout=10)
        except subprocess.TimeoutExpired:
            os.killpg(p.pid, signal.SIGKILL)
            out, _ = p.communicate()
        report(alive, f"run {exe} for {RUN_SECONDS:g} s", "" if alive else f"exited with {p.returncode}:\n{out}")

    if os.path.exists(os.path.join(base_dir, "base_code", "enum_converter.py")) or enums:
        rc, out = run_python(textwrap.dedent(f"""
            import importlib
            enums = {enums!r}
            conv = importlib.import_module({pkg + ".base_code.enum_converter"!r})
            for name, (ipkg, fields, consts) in enums.items():
                cls = getattr(importlib.import_module(ipkg + ".msg"), name)
                assert len(fields) == 1, f"{{name}}: expected one selector field, found {{fields}}"
                field = fields[0]
                for const, val in consts.items():
                    msg = cls(); setattr(msg, field, val)
                    label = conv.enumToString(msg)
                    suffix = const[len(field.upper()) + 1:]
                    prefix = name + " "
                    assert const.startswith(field.upper() + "_"), f"{{name}}.{{const}} is not named for {{field}}"
                    assert label.startswith(prefix) and label[len(prefix):].upper() == suffix, \\
                        f"{{name}}.{{const}} -> {{label!r}}, expected {{prefix!r}} + a value matching {{suffix}}"
                    print(f"{{name}}.{{const}} -> {{label}}")
                undeclared = [v for v in range(256) if v not in consts.values()]
                if undeclared:
                    msg = cls(); setattr(msg, field, undeclared[0])
                    label = conv.enumToString(msg)
                    assert label.startswith("Unknown"), f"{{name}}: undeclared {{undeclared[0]}} -> {{label!r}}"
            try:
                conv.enumToString(object())
                raise AssertionError("a non-enum value was accepted")
            except TypeError:
                pass
            """))
        report(rc == 0, f"enumToString covers {', '.join(sorted(enums)) or 'no enum'}", out)


ws = os.path.abspath(sys.argv[1])
check_parse(ws)
enums = declared_enums(ws)
pkgs = sorted(p for p in os.listdir(os.path.join(ws, "src"))
              if p.endswith("_py_pkg") and os.path.exists(os.path.join(ws, "src", p, "setup.py")))
if not pkgs:
    print("no Python node package in", ws)
for p in pkgs:
    print(f"== {p}")
    check_package(ws, p, enums)
print(f"{len(failures)} failure(s)")
sys.exit(1 if failures else 0)
