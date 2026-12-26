#!/usr/bin/env python3
"""Checks the passing trials of a C++ package's C GUMBOX property tests (milestone 3 of
doc/CppPythonTestingAndMonitoring-design.md) after colcon test.

    check_property_trials.py <workspace> <package>

Every <node>_gumbox_test's gtest result (build/<package>/test_results/<package>/<node>_gumbox_test.gtest.xml)
must exist and hold every compute_<trigger> test its generated source (src/<package>/test/<node>_gumbox_test.cpp)
declares, and each of them must record, per configuration, its passing trials
(hamr_trials_<i> = "<configuration>: <passed> of <wanted> passing trials, <RapidCheck outcome>"), with as many
passing trials as wanted and the outcome Success: a property that passed having given up (fewer trials, its
configuration's failOnUnsatPreconditions off) fails the check.  gtest 1.10 (Humble) writes the properties as
attributes of the testcase, later versions as <property> elements; both are read.  Prints one line per
configuration of each property.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

TRIALS = re.compile(r"^(?P<config>.*): (?P<passed>\d+) of (?P<wanted>\d+) passing trials, (?P<outcome>\w+)$")


def properties(case):
    found = {k: v for k, v in case.attrib.items() if k.startswith("hamr_trials_")}
    for p in case.iter("property"):
        name = p.get("name", "")
        if name.startswith("hamr_trials_"):
            found[name] = p.get("value", "")
    return found


def main(ws, pkg):
    results = os.path.join(ws, "build", pkg, "test_results", pkg)
    tests = sorted(glob.glob(os.path.join(ws, "src", pkg, "test", "*_gumbox_test.cpp")))
    if not tests:
        print(f"no property test under {ws}/src/{pkg}/test")
        return 1
    problems = []
    for test in tests:
        target = os.path.basename(test)[:-len(".cpp")]
        xml = os.path.join(results, f"{target}.gtest.xml")
        if not os.path.exists(xml):
            problems.append(f"{target}: no gtest result {xml}")
            continue
        cases = [c for c in ET.parse(xml).getroot().iter("testcase") if c.get("name", "").startswith("compute_")]
        expected = re.findall(r"^TEST\((\w+), (compute_\w+)\)", open(test).read(), re.M)
        ran = {(c.get("classname", "").split(".")[-1], c.get("name")) for c in cases}
        for suite, name in expected:
            if (suite, name) not in ran:
                problems.append(f"{target}: {suite}.{name} did not run")
        if not cases:
            problems.append(f"{target}: no compute_ property ran")
        for case in cases:
            prop = f"{case.get('classname')}.{case.get('name')}"
            recorded = properties(case)
            if not recorded:
                problems.append(f"{prop}: no hamr_trials_<i> recorded")
            for key in sorted(recorded):
                m = TRIALS.match(recorded[key])
                if not m:
                    problems.append(f"{prop}: {key} is not '<configuration>: <n> of <m> passing trials, <outcome>': {recorded[key]!r}")
                    continue
                print(f"{prop} {recorded[key]}")
                if m.group("outcome") != "Success" or m.group("passed") != m.group("wanted"):
                    problems.append(f"{prop}: {recorded[key]}")
    for p in problems:
        print(f"property trials: {p}")
    return 1 if problems else 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1], sys.argv[2]))
