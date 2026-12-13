"""Reject new Android lint suppressions while allowing existing debt to shrink."""

from collections import Counter
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET


BASELINE = "app/lint-baseline.xml"


def read_baseline(source):
    root = ET.fromstring(source)
    if root.tag != "issues":
        raise ValueError("Expected an Android lint issues document")
    entries = Counter()
    for issue in root:
        if issue.tag != "issue":
            raise ValueError(f"Unexpected baseline element: {issue.tag}")
        rule = issue.attrib["id"]
        message = issue.attrib["message"]
        paths = tuple(sorted({location.attrib["file"] for location in issue.findall("location")}))
        if not paths:
            raise ValueError(f"Missing source location for {rule}")
        # Ignore line/column movement; preserve rule, message, path and multiplicity.
        entries[(rule, message, paths)] += 1
    return entries


def increases(previous, current):
    return current - previous


def counts_by_rule(entries):
    counts = Counter()
    for (rule, _message, _paths), count in entries.items():
        counts[rule] += count
    return counts


def report(entries):
    print(f"Android lint baseline: {sum(entries.values())} issues")
    for rule, count in sorted(counts_by_rule(entries).items()):
        print(f"  {rule}: {count}")


def main(base):
    current = read_baseline(Path(BASELINE).read_text(encoding="utf-8"))
    report(current)
    if not base:
        return 0
    previous = read_baseline(subprocess.check_output(
        ["git", "show", f"{base}:{BASELINE}"], text=True
    ))
    added = increases(previous, current)
    for (rule, message, paths), count in sorted(added.items()):
        print(f"New suppression ({count}): {rule}: {message} [{', '.join(paths)}]")
    return int(bool(added))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: check_lint_baseline.py BASE_SHA (empty for report only)")
    raise SystemExit(main(sys.argv[1]))
