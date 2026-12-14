"""Validate a Gradle SHA-256 bootstrap candidate; this is not publisher authentication."""

import argparse
import csv
from pathlib import Path
import re
import xml.etree.ElementTree as ET

NS = "{https://schema.gradle.org/dependency-verification}"
SHA256 = re.compile(r"[0-9a-fA-F]{64}")


def children(node, allowed):
    if any(child.tag not in {NS + name for name in allowed} for child in node):
        raise ValueError(f"Unexpected entry in {node.tag}")
    return list(node)


def identity(node, attributes):
    if set(node.attrib) != set(attributes):
        raise ValueError(f"Unexpected attributes on {node.tag}")
    result = tuple(node.get(key) for key in attributes)
    if not all(value and value.strip() == value for value in result):
        raise ValueError(f"Empty or malformed identity on {node.tag}")
    return result


def read_candidate(source):
    root = ET.fromstring(source)
    if root.tag != NS + "verification-metadata":
        raise ValueError("Expected Gradle verification metadata")
    children(root, {"configuration", "components"})
    if len(root) != 2:
        raise ValueError("Expected exactly one configuration and components section")
    config = root.find(NS + "configuration")
    components = root.find(NS + "components")
    if config is None or components is None:
        raise ValueError("Missing configuration or components")
    children(config, {"verify-metadata", "verify-signatures"})
    if (
        len(config) != 2
        or config.findtext(NS + "verify-metadata") != "true"
        or config.findtext(NS + "verify-signatures") != "false"
    ):
        raise ValueError("Unexpected bootstrap verification configuration")

    seen = set()
    hashes = {}
    for component in children(components, {"component"}):
        key = identity(component, ("group", "name", "version"))
        if key in seen:
            raise ValueError(f"Duplicate component: {key}")
        seen.add(key)
        artifacts = children(component, {"artifact"})
        if not artifacts:
            raise ValueError(f"Empty component: {key}")
        for artifact in artifacts:
            artifact_key = key + identity(artifact, ("name",))
            if artifact_key in hashes:
                raise ValueError(f"Duplicate artifact: {artifact_key}")
            checksums = children(artifact, {"sha256"})
            if len(checksums) != 1:
                raise ValueError(f"Expected one SHA-256 for {artifact_key}")
            checksum = checksums[0]
            value = checksum.get("value", "")
            if len(checksum) or set(checksum.attrib) - {"value", "origin"}:
                raise ValueError(f"Unexpected checksum exception for {artifact_key}")
            if not SHA256.fullmatch(value):
                raise ValueError(f"Invalid SHA-256 for {artifact_key}")
            hashes[artifact_key] = value.lower()
    if not hashes:
        raise ValueError("No artifact checksums")
    return hashes


def write_inventory(hashes, output):
    with output.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
        writer.writerow(("group", "module", "version", "artifact", "sha256"))
        for key, value in sorted(hashes.items()):
            writer.writerow((*key, value))


def write_review_delta(dry_run, task_run, output):
    changed = sorted(key for key in dry_run.keys() & task_run.keys() if dry_run[key] != task_run[key])
    if changed:
        details = ", ".join(":".join(key) for key in changed)
        raise ValueError(f"Checksums disagree between dry-run and task inventories: {details}")

    with output.open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
        writer.writerow(("inventory", "group", "module", "version", "artifact", "sha256"))
        for key in sorted(dry_run.keys() ^ task_run.keys()):
            if key in dry_run:
                writer.writerow(("dry-run-only", *key, dry_run[key]))
            else:
                writer.writerow(("task-only", *key, task_run[key]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--inventory", type=Path, required=True)
    parser.add_argument(
        "--compare-dry-run",
        type=Path,
        nargs=2,
        metavar=("DRY_RUN_XML", "DELTA_TSV"),
        help="Reject checksum disagreements and list artifacts seen in only one inventory.",
    )
    args = parser.parse_args()
    try:
        hashes = read_candidate(args.candidate.read_bytes())
        if args.compare_dry_run:
            dry_run_path, delta = args.compare_dry_run
            write_review_delta(read_candidate(dry_run_path.read_bytes()), hashes, delta)
        write_inventory(hashes, args.inventory)
    except (ET.ParseError, ValueError, OSError) as exc:
        parser.exit(1, f"Candidate rejected: {exc}\n")
    print(f"Candidate: {len({key[:3] for key in hashes})} components, {len(hashes)} artifacts")
    print("Structure validated; publisher authenticity and task-time coverage are NOT verified.")


if __name__ == "__main__":
    main()
