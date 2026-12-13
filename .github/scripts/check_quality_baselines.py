"""Report legacy findings and reject additions to established baselines."""

import argparse
from collections import Counter
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


DETEKT = Path("config/quality/detekt-baseline.xml")
ANDROID_LINT = Path("app/lint-baseline.xml")


def findings(path, xml):
    root = ET.fromstring(xml)
    if path == DETEKT:
        if root.tag != "SmellBaseline":
            raise ValueError(f"Invalid Detekt baseline: {path}")
        return Counter(issue.text for issue in root.findall("./*/ID"))
    if root.tag != "issues":
        raise ValueError(f"Invalid Android Lint baseline: {path}")
    return Counter(
        (
            issue.attrib["id"],
            issue.attrib["message"],
            tuple(location.attrib["file"] for location in issue.findall("location")),
        )
        for issue in root.findall("issue")
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", help="Base commit of the pull request")
    args = parser.parse_args()
    failed = False
    for path in (DETEKT, ANDROID_LINT):
        current = findings(path, path.read_bytes())
        counts = Counter()
        for finding, count in current.items():
            rule = finding.partition(":")[0] if isinstance(finding, str) else finding[0]
            counts[rule] += count
        print(f"{path} ({current.total()} findings)")
        for rule, count in sorted(counts.items()):
            print(f"  {rule}: {count}")
        if args.base:
            baseline_ref = f"{args.base}:{path.as_posix()}"
            files = subprocess.check_output(["git", "ls-tree", args.base, "--", path])
            if files:
                previous = findings(path, subprocess.check_output(["git", "show", baseline_ref]))
                for finding, added in sorted((current - previous).items()):
                    print(f"  Added {added} baseline occurrence(s): {finding}")
                    failed = True
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
