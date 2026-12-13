"""Allow only removals and lower counts in the architecture baseline."""

from pathlib import Path
import subprocess
import sys


BASELINE = "app/src/test/resources/architecture-baseline.tsv"


def read_baseline(text):
    entries = {}
    for line in text.splitlines():
        if not line or line.startswith("#"):
            continue
        count, key = line.split("\t", 1)
        if key in entries or int(count) < 1:
            raise ValueError(f"Invalid architecture baseline entry: {line}")
        entries[key] = int(count)
    return entries


def main(base):
    current = read_baseline(Path(BASELINE).read_text(encoding="utf-8"))
    print(f"Architecture baseline: {sum(current.values())} occurrences across {len(current)} entries")
    if not base or not subprocess.check_output(["git", "ls-tree", base, "--", BASELINE]):
        return 0
    previous = read_baseline(subprocess.check_output(["git", "show", f"{base}:{BASELINE}"], text=True))
    increases = {key: count - previous.get(key, 0) for key, count in current.items()
                 if count > previous.get(key, 0)}
    for key, count in sorted(increases.items()):
        print(f"New baseline occurrences ({count}): {key}")
    return int(bool(increases))


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1]))
