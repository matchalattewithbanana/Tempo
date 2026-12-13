"""Produce a reviewable license inventory from CycloneDX JSON; never infer missing licenses."""

import csv
import json
from pathlib import Path
import sys


def component_rows(components):
    for component in components:
        name = component.get("purl") or ":".join(
            str(component.get(key, "")) for key in ("group", "name", "version")
        )
        choices = []
        for choice in component.get("licenses", []):
            license_info = choice.get("license", {})
            value = choice.get("expression") or license_info.get("id") or license_info.get("name")
            if value:
                choices.append(value)
        yield name, " | ".join(sorted(set(choices))) or "UNKNOWN"
        yield from component_rows(component.get("components", []))


def main(source, destination):
    document = json.loads(Path(source).read_text(encoding="utf-8"))
    if document.get("bomFormat") != "CycloneDX":
        raise ValueError("Expected CycloneDX JSON")
    rows = sorted(set(component_rows(document.get("components", []))))
    if not rows:
        raise ValueError("Empty component inventory")
    with Path(destination).open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream, delimiter="\t")
        writer.writerow(["component", "declared_licenses"])
        writer.writerows(rows)
    print(f"{Path(source).name}: {len(rows)} component/license rows; "
          f"{sum(license == 'UNKNOWN' for _, license in rows)} without license metadata")


if __name__ == "__main__":
    main(*sys.argv[1:])
