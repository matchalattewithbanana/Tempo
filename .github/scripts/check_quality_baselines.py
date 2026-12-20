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



def canonical_detekt_id(finding):
    """Ignore formatting at parentheses without altering literals or comments."""
    prefix, separator, code = finding.partition(":")
    if not separator:
        return finding
    result = []
    i = 0
    quote = None
    while i < len(code):
        if quote:
            if quote == '"""' and code.startswith(quote, i):
                result.append(quote)
                i += 3
                quote = None
            elif quote != '"""' and code[i] == "\\" and i + 1 < len(code):
                result.append(code[i:i + 2])
                i += 2
            elif quote != '"""' and code[i] == quote:
                result.append(code[i])
                i += 1
                quote = None
            else:
                result.append(code[i])
                i += 1
        elif code.startswith("//", i):
            end = code.find("\n", i)
            end = len(code) if end < 0 else end
            result.append(code[i:end])
            i = end
        elif code.startswith("/*", i):
            end = code.find("*/", i + 2)
            end = len(code) if end < 0 else end + 2
            result.append(code[i:end])
            i = end
        elif code.startswith('"""', i):
            quote = '"""'
            result.append(quote)
            i += 3
        elif code[i] in ('"', "'"):
            quote = code[i]
            result.append(code[i])
            i += 1
        elif code[i] == "," and code[i + 1:].lstrip().startswith(")"):
            i += 1
        elif code[i].isspace() and (result and result[-1].endswith("(") or code[i:].lstrip().startswith(")")):
            i += 1
        else:
            result.append(code[i])
            i += 1
    return prefix + separator + "".join(result)


def comparable_findings(path, counts):
    if path != DETEKT:
        return counts
    result = Counter()
    for finding, count in counts.items():
        result[canonical_detekt_id(finding)] += count
    return result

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
                for finding, added in sorted((comparable_findings(path, current) - comparable_findings(path, previous)).items()):
                    print(f"  Added {added} baseline occurrence(s): {finding}")
                    failed = True
    return int(failed)


if __name__ == "__main__":
    raise SystemExit(main())
