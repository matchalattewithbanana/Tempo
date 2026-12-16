"""Compare candidate inventories; hashes are unverified, not publisher authentication."""

import argparse
import csv
from pathlib import Path
import re
import sys


HEADER = ("group", "module", "version", "artifact", "sha256")
REPORT_HEADER = (*HEADER[:4], "status", "dry_run_sha256", "task_sha256")
SHA256 = re.compile(r"[0-9a-fA-F]{64}")


def read_inventory(path):
    entries = {}
    with path.open(encoding="utf-8", newline="") as stream:
        reader = csv.reader(stream, delimiter="\t", strict=True)
        if tuple(next(reader, ())) != HEADER:
            raise ValueError(f"{path}: expected TSV header {HEADER}")
        for row in reader:
            if len(row) != len(HEADER):
                raise ValueError(f"{path}:{reader.line_num}: expected five columns")
            *identity, checksum = row
            if any(not value or value.strip() != value or any(c in value for c in "\t\r\n")
                   for value in identity):
                raise ValueError(f"{path}:{reader.line_num}: empty or malformed identity")
            if not SHA256.fullmatch(checksum):
                raise ValueError(f"{path}:{reader.line_num}: invalid SHA-256")
            key = tuple(identity)
            if key in entries:
                raise ValueError(f"{path}:{reader.line_num}: duplicate artifact {key}")
            entries[key] = checksum.lower()
    if not entries:
        raise ValueError(f"{path}: empty inventory")
    return entries


def compare(dry_run, task):
    for key in sorted(dry_run.keys() | task.keys()):
        dry_hash = dry_run.get(key, "")
        task_hash = task.get(key, "")
        if not task_hash:
            status = "dry-run-only"
        elif not dry_hash:
            status = "task-only"
        elif dry_hash != task_hash:
            status = "hash-mismatch"
        else:
            continue
        yield (*key, status, dry_hash, task_hash)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dry_run", type=Path, help="dry-run checksums.tsv")
    parser.add_argument("task", type=Path, help="task-checksums.tsv")
    args = parser.parse_args()
    try:
        dry_run = read_inventory(args.dry_run)
        task = read_inventory(args.task)
        rows = list(compare(dry_run, task))
    except (OSError, UnicodeError, csv.Error, ValueError) as exc:
        parser.exit(1, f"Inventory rejected: {exc}\n")
    print("Hashes are unverified; this report does not authenticate artifacts.", file=sys.stderr)
    writer = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    writer.writerow(REPORT_HEADER)
    writer.writerows(rows)


if __name__ == "__main__":
    main()
