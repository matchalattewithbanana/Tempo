"""Retry only dependency-resolution failures, never failed checks or assertions."""

import re
import subprocess
import sys
import time

RESOLUTION_FAILURE = re.compile(
    r"Could not (?:resolve|find|download|GET|HEAD)\b"
    r"|Plugin \[id: .*\] was not found"
    r"|(?:Connection|Read|Connect) timed out"
    r"|(?:status code|HTTP(?:/\d(?:\.\d)?)?) (?:429|502|503|504)\b",
    re.IGNORECASE,
)
NON_RETRYABLE = re.compile(
    r"format violations|There were \d+ lint error|ktlint\(standard:"
    r"|There were failing tests|\btests? completed, \d+ failed"
    r"|^e: |^.*AssertionError"
    r"|Dependency verification failed|checksum.*(?:mismatch|does not match)",
    re.IGNORECASE,
)


def should_retry(lines):
    return any(RESOLUTION_FAILURE.search(line) for line in lines) and not any(
        NON_RETRYABLE.search(line) for line in lines
    )


def run_gradle(args):
    with subprocess.Popen(
        ["bash", "./gradlew", *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        errors="replace",
    ) as process:
        evidence = []
        for line in process.stdout:
            print(line, end="", flush=True)
            if RESOLUTION_FAILURE.search(line) or NON_RETRYABLE.search(line):
                evidence.append(line)
        return process.wait(), evidence


def main(args):
    code, evidence = run_gradle(args)
    if code == 0 or not should_retry(evidence):
        return code
    print("Dependency resolution failed; retrying once after 15 seconds.", flush=True)
    time.sleep(15)
    code, _ = run_gradle([*args, "--refresh-dependencies"])
    return code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
