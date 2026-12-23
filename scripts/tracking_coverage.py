#!/usr/bin/env python3
"""Summarize local player/OEM evidence without treating missing runs as passes."""

import argparse
import json
from pathlib import Path

from summarize_tracking_trace import audit, compare_plays, summarize


def report(manifest_path):
    manifest_path = Path(manifest_path)
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if not isinstance(manifest, dict) or manifest.get("version") != 1:
        raise ValueError("Expected coverage manifest version 1")
    runs = manifest.get("runs")
    if not isinstance(runs, list):
        raise ValueError("runs must be a list")
    cells = []
    for run in runs:
        if not isinstance(run, dict):
            raise ValueError("Each run must be an object")
        fields = ("player", "player_version", "oem", "android_version", "power_state")
        if any(not isinstance(run.get(key), str) or not run[key].strip() for key in fields):
            raise ValueError("Each run needs player, version, OEM, Android and power state")

        def read_file(key):
            name = run.get(key)
            if not isinstance(name, str) or not name:
                raise ValueError(f"Each run needs a {key} file")
            return (manifest_path.parent / name).read_text(encoding="utf-8").splitlines()

        trace_lines = read_file("trace")
        trace = summarize(trace_lines)
        comparison = compare_plays(read_file("reference"))
        targets = audit(comparison, read_file("measurements"), trace)
        statuses = {value["status"] for value in targets.values()}
        if "invalid_trace" in statuses:
            status = "invalid_trace"
        elif "fail" in statuses:
            status = "fail"
        elif "unmeasured" in statuses or sum(bool(line.strip()) for line in trace_lines) < 2:
            status = "incomplete"
        else:
            status = "pass"
        cells.append({key: run[key] for key in fields} | {
            "status": status,
            "targets": targets,
            "trace_truncated": trace["trace_truncated"],
            "expected_plays": comparison["expected_plays"],
        })
    return {
        "version": 1,
        "runs": cells,
        "note": "Pass means only that supplied samples meet targets; missing coverage is unmeasured.",
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    try:
        print(json.dumps(report(args.manifest), indent=2))
    except (OSError, ValueError) as failure:
        parser.error(str(failure))


if __name__ == "__main__":
    main()
