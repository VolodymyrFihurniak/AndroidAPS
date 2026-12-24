"""Counts the results of all test XML files and lists the failed tests. Drop it before a merge."""
import collections, pathlib, sys
import xml.etree.ElementTree as ET

total = collections.Counter()
modules = collections.defaultdict(collections.Counter)
failed = []
for f in pathlib.Path(".").glob("**/build/**/TEST-*.xml"):
    if "test-results" not in f.parts and "androidTest-results" not in f.parts:
        continue
    root = ET.parse(f).getroot()
    module = ":" + ":".join(f.parts[: f.parts.index("build")])
    for case in root.iter("testcase"):
        kind = "passed"
        problem = case.find("failure") if case.find("failure") is not None else case.find("error")
        if problem is not None:
            kind = "failed"
            failed.append(f"{module} {case.get('classname')} > {case.get('name')}\n" + "\n".join((problem.text or "").splitlines()[:25] + ["causes:"] + [l for l in (problem.text or "").splitlines()[25:] if "Caused by" in l or "app.aaps" in l][:25]))
        elif case.find("skipped") is not None:
            kind = "skipped"
        total[kind] += 1
        modules[module][kind] += 1
print("TOTAL", dict(total))
for name in sorted(modules):
    print(name, dict(modules[name]))
print("\nFAILED TESTS", len(failed))
print("\n\n".join(failed))
