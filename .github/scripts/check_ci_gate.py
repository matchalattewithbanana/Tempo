"""Evaluate the results of blocking CI jobs without accepting missing checks."""

import json
import os
import sys


ALWAYS_REQUIRED = (
    "performance-paths",
    "build-and-test",
    "android-platform-tests",
    "browser-extension-validation",
    "supply-chain",
    "lint-baseline",
)


def gate_failures(needs, event):
    required = set(ALWAYS_REQUIRED)
    failures = []
    detector = needs.get("performance-paths", {})
    outputs = detector.get("outputs", {})
    if detector.get("result") == "success":
        # A successful detector must make an explicit choice for each optional job.
        for key, job in (
            ("changed", "performance-fixture"),
            ("candidate-required", "dependency-candidate"),
        ):
            value = outputs.get(key)
            if value not in ("true", "false"):
                failures.append(f"performance-paths.{key}=missing or invalid")
            elif value == "true" and (job != "performance-fixture" or event != "schedule"):
                required.add(job)
    for name in sorted(required):
        result = needs.get(name, {}).get("result", "missing")
        if result != "success":
            failures.append(f"{name}={result}")
    return failures


def main():
    needs = json.loads(os.environ["NEEDS_JSON"])
    event = os.environ["GITHUB_EVENT_NAME"]
    for name, data in sorted(needs.items()):
        print(f"{name}: {data.get('result', 'missing')}")
    failures = gate_failures(needs, event)
    for failure in failures:
        print(f"::error::Required CI check did not succeed: {failure}")
    return int(bool(failures))


if __name__ == "__main__":
    sys.exit(main())
