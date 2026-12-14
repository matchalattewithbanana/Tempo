"""Retry only dependency-resolution failures, never failed checks or assertions."""

import json
import os
import random
import re
import subprocess
import sys
import time

from repository_telemetry import RepositoryTelemetry

RESOLUTION_FAILURE = re.compile(
    r"Could not (?:resolve|find|download|GET|HEAD)\b"
    r"|Plugin \[id: .*\] was not found"
    r"|(?:Connection|Read|Connect) timed out"
    r"|(?:status code|HTTP(?:/\d(?:\.\d)?)?) (?:429|502|503|504)\b",
    re.IGNORECASE,
)
NON_RETRYABLE = re.compile(
    r"format violations|There were \d+ lint error|ktlint\(standard:"
    r"|There were failing tests|\btests? completed, [1-9]\d* failed"
    r"|^e: |^.*AssertionError"
    r"|Dependency verification failed|checksum.*(?:mismatch|does not match)",
    re.IGNORECASE,
)


def should_retry(lines):
    return any(RESOLUTION_FAILURE.search(line) for line in lines) and not any(
        NON_RETRYABLE.search(line) for line in lines
    )


def run_gradle(args):
    telemetry = RepositoryTelemetry() if os.getenv("TEMPO_REPOSITORY_TELEMETRY") == "1" else None
    command = ["bash", "./gradlew", *args]
    if telemetry is not None:
        # Debug may include credentials, URLs and headers. Never forward this stream.
        command.extend(["--debug", "--console=plain", "--no-scan"])
        print("Repository telemetry enabled; raw Gradle output is suppressed.", flush=True)
    with subprocess.Popen(
        command,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        errors="replace",
    ) as process:
        evidence = []
        for line in process.stdout:
            if telemetry is None:
                print(line, end="", flush=True)
            else:
                telemetry.feed(line)
                # Debug/INFO chatter is not trustworthy failure evidence.
                if "[DEBUG]" in line or "[INFO]" in line:
                    continue
                line = re.sub(r"^.*?\[(?:ERROR|WARN|LIFECYCLE|QUIET)\]\s+\[[^\]]+\]\s*", "", line)
            if RESOLUTION_FAILURE.search(line) or NON_RETRYABLE.search(line):
                evidence.append(line)
        code = process.wait()
        if telemetry is not None:
            print("REPOSITORY_TELEMETRY " + json.dumps(telemetry.report(code), sort_keys=True), flush=True)
        return code, evidence


def main(args):
    code, evidence = run_gradle(args)
    if code == 0 or not should_retry(evidence):
        return code

    # Never invalidate cached metadata during a dependency outage. Stagger retries
    # across concurrent jobs and keep both the count and delay bounded.
    for backoff in (60, 120):
        delay = backoff + random.randint(0, 15)
        print(f"Dependency resolution failed; retrying after {delay} seconds.", flush=True)
        time.sleep(delay)
        code, evidence = run_gradle(args)
        if code == 0 or not should_retry(evidence):
            return code
    return code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
