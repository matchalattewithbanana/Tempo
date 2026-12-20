"""Generate the repository scorecard and a per-locale missing-resource inventory."""
import argparse
import re
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"


def keys(directory):
    return {
        (node.tag, node.attrib["name"])
        for path in directory.glob("*.xml")
        if path.name != "font_certs.xml"  # Signing certificates are binary data.
        for node in ET.parse(path).getroot()
        if node.tag in {"string", "string-array", "plurals"}
        and node.get("translatable") != "false"
    }


def coverage(res):
    default = keys(res / "values")
    if not default:
        raise ValueError("No default resources found")
    for directory in sorted(res.glob("values-*")):
        locale = directory.name.removeprefix("values-")
        if re.fullmatch(r"[a-z]{2,3}(-r[A-Z]{2})?|b\+[\w+]+", locale) and locale != "car":
            yield locale, len(default), sorted(default - keys(directory))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--missing", type=Path, help="Write missing keys as TSV")
    args = parser.parse_args()
    lint = ET.parse(ROOT / "app/lint-baseline.xml").findall("issue")
    detekt = ET.parse(ROOT / "config/quality/detekt-baseline.xml").findall(".//CurrentIssues/ID")
    rows = list(coverage(RES))
    print("# Tempo quality scorecard\n")
    print("Regenerate from the repository root with the following command.\n")
    print("```sh\npython3 scripts/quality_scorecard.py --missing missing-keys.tsv > docs/QUALITY_SCORECARD.md\n```\n")
    print("## Static analysis\n")
    print(f"Tracked baseline entries include {len(lint)} Android Lint issues and {len(detekt)} current Detekt issues.")
    print("These counts measure existing allowances. See [quality checks](QUALITY_CHECKS.md) for CI validation.\n")
    print("## App translation coverage\n")
    print("Excluding font certificates, each translatable default string, string array or plural counts once. Coverage measures key presence")
    print("in each locale directory. It does not assess translation quality or individual plural forms.\n")
    print("| Locale | Present | Missing | Coverage |\n| --- | ---: | ---: | ---: |")
    for locale, total, missing in rows:
        present = total - len(missing)
        print(f"| {locale} | {present} | {len(missing)} | {present / total:.1%} |")
    if args.missing:
        with args.missing.open("w", encoding="utf-8") as out:
            print("locale\ttype\tkey", file=out)
            for locale, _, missing in rows:
                for kind, key in missing:
                    print(locale, kind, key, sep="\t", file=out)


if __name__ == "__main__":
    main()
