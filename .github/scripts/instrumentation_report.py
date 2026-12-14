"""Convert Android's raw instrumentation protocol to JUnit XML; fail closed."""

import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def report(raw, transport_status, *, required=(), excluded=(), only=None):
    suite = ET.Element("testsuite", name="android.instrumentation")
    fields = {}
    active = None
    expected = set()
    seen = set()
    problems = []
    final = []
    field = None

    for line in raw.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, sep, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            if sep:
                fields[key] = value
                field = key
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            field = None
            try:
                code = int(line.split(": ", 1)[1])
            except ValueError:
                problems.append("Invalid instrumentation status")
                fields.clear()
                continue
            cls, test = fields.get("class"), fields.get("test")
            current = fields.get("current")
            identity = (cls, test, current)
            if "numtests" in fields:
                try:
                    expected.add(int(fields["numtests"]))
                except ValueError:
                    problems.append("Invalid expected test count")
            if code == 1:
                if active is not None or not cls or not test:
                    problems.append("Overlapping or unnamed test start")
                active = identity
            elif code in (0, -1, -2, -3, -4):
                # Ignored tests can report a terminal status without starting.
                if not cls or not test or (active != identity and code != -3):
                    problems.append("Terminal status without matching test start")
                elif identity in seen:
                    problems.append("Duplicate terminal test status")
                else:
                    seen.add(identity)
                    case = ET.SubElement(suite, "testcase", classname=cls, name=test)
                    if code in (-1, -2):
                        tag = "error" if code == -1 else "failure"
                        ET.SubElement(case, tag, message="Instrumentation test failed").text = (
                            fields.get("stack") or fields.get("stream") or "No stack provided"
                        )
                    elif code in (-3, -4):
                        ET.SubElement(case, "skipped", message="Ignored or assumption failed")
                active = None
            else:
                problems.append(f"Unexpected test status {code}")
            fields.clear()
        elif line.startswith("INSTRUMENTATION_CODE: "):
            field = None
            final.append(line.split(": ", 1)[1].strip())
        elif line.startswith("INSTRUMENTATION_RESULT: "):
            field = None
            if line.startswith(("INSTRUMENTATION_RESULT: shortMsg=", "INSTRUMENTATION_RESULT: longMsg=")):
                problems.append("Instrumentation reported a runner error")
        elif line.startswith(("INSTRUMENTATION_FAILED:", "INSTRUMENTATION_ABORTED:")):
            field = None
            problems.append("Instrumentation failed or aborted")
        elif field in ("stack", "stream"):
            fields[field] += "\n" + line

    if transport_status:
        problems.append(f"ADB or timeout returned {transport_status}")
    if final != ["-1"]:
        problems.append("Missing or unsuccessful final instrumentation code")
    if active is not None:
        problems.append("Test did not finish")
    if len(expected) != 1 or next(iter(expected), 0) != len(seen) or not seen:
        problems.append("Missing or incomplete test results")
    if "FAILURES!!!" in raw and not any(case.find("failure") is not None or case.find("error") is not None for case in suite):
        problems.append("Runner reported failures without individual results")
    identities = {f"{case.get('classname')}#{case.get('name')}" for case in suite}
    completed = {
        f"{case.get('classname')}#{case.get('name')}"
        for case in suite if case.find("skipped") is None
    }
    for identity in required:
        if identity not in completed:
            problems.append(f"Required test did not execute: {identity}")
    for identity in excluded:
        if identity in identities:
            problems.append(f"Excluded test unexpectedly executed: {identity}")
    if only is not None and identities != {only}:
        problems.append("Unexpected test selection in quarantined run")
    if problems:
        case = ET.SubElement(suite, "testcase", classname="ci.instrumentation", name="runner")
        ET.SubElement(case, "error", message="; ".join(dict.fromkeys(problems)))
    failures = sum(case.find("failure") is not None for case in suite)
    errors = sum(case.find("error") is not None for case in suite)
    skipped = sum(case.find("skipped") is not None for case in suite)
    suite.attrib.update(tests=str(len(suite)), failures=str(failures), errors=str(errors), skipped=str(skipped))
    return suite, bool(failures or errors)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("raw", type=Path)
    cli.add_argument("destination", type=Path)
    cli.add_argument("transport", type=int)
    cli.add_argument("--require", action="append", default=[])
    cli.add_argument("--exclude", action="append", default=[])
    cli.add_argument("--only")
    args = cli.parse_args()
    suite, failed = report(
        args.raw.read_text(encoding="utf-8", errors="replace"),
        args.transport,
        required=args.require,
        excluded=args.exclude,
        only=args.only,
    )
    ET.indent(suite)
    ET.ElementTree(suite).write(args.destination, encoding="utf-8", xml_declaration=True)
    # Keep potentially sensitive stack traces in retained CI diagnostics, not logs.
    print("Instrumentation:", ", ".join(f"{key}={suite.get(key)}" for key in ("tests", "failures", "errors", "skipped")))
    for case in suite:
        if case.find("failure") is not None or case.find("error") is not None:
            print(f"Failed: {case.get('classname')}#{case.get('name')}")
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
