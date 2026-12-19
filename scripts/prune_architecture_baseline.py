#!/usr/bin/env python3
"""Rewrite app/src/test/resources/architecture-baseline.tsv to the current findings (only ever lowers counts).

Usage: run `./gradlew :app:testDebugUnitTest --tests '*TempoArchitectureTest*'` first; the test writes
app/build/architecture-findings.tsv. Exits 0 and writes nothing when there is nothing to prune.
"""
from pathlib import Path
import sys

BASELINE = Path("app/src/test/resources/architecture-baseline.tsv")
FINDINGS = Path("app/build/architecture-findings.tsv")


def read(path):
    entries, header = {}, []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        if line.startswith("#"):
            header.append(line)
            continue
        count, key = line.split("\t", 1)
        entries[key] = int(count)
    return entries, header


def main():
    if not FINDINGS.exists():
        print(f"{FINDINGS} not found; run the architecture test first", file=sys.stderr)
        return 2
    baseline, header = read(BASELINE)
    findings, _ = read(FINDINGS)
    new_keys = findings.keys() - baseline.keys()
    if new_keys:
        for key in sorted(new_keys):
            print(f"refusing to prune with new finding: {key}", file=sys.stderr)
        return 1
    pruned = {}
    for key, count in baseline.items():
        now = findings.get(key, 0)
        if now > count:
            print(f"refusing to raise {key}: {count} -> {now}", file=sys.stderr)
            return 1
        if now > 0:
            pruned[key] = now
    removed = sum(baseline.values()) - sum(pruned.values())
    if pruned == baseline:
        print("Baseline already minimal")
        return 0
    lines = header + [f"{count}\t{key}" for key, count in sorted(pruned.items())]
    BASELINE.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Pruned {removed} occurrence(s); {len(baseline) - len(pruned)} entr(ies) removed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
