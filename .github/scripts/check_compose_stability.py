import argparse
import csv
import json
from pathlib import Path

# Debug compiler report from CI run 49133377474.
MAX_NON_SKIPPABLE_RESTARTABLE = 1753


def read_restartable_declarations(report: Path) -> tuple[int, list[str]]:
    with report.open(encoding="utf-8", newline="") as stream:
        reader = csv.DictReader(stream)
        required = {"package", "name", "composable", "restartable", "skippable", "isLambda"}
        if not required.issubset(reader.fieldnames or ()):
            raise SystemExit(f"Unexpected Compose declarations schema in {report}.")
        restartable = [
            row for row in reader
            if row["composable"] == "true" and row["restartable"] == "true" and row["isLambda"] == "false"
        ]
    if not restartable:
        raise SystemExit(f"Expected restartable Compose declarations in {report}.")
    return len(restartable), [
        f'{row["package"]}.{row["name"]}' for row in restartable if row["skippable"] != "true"
    ]


def main() -> None:
    parser = argparse.ArgumentParser(description="Check the Compose stability budget.")
    parser.add_argument("metrics", type=Path)
    parser.add_argument(
        "--declarations",
        type=Path,
        help="Apply the budget to the named declarations in this compiler CSV.",
    )
    parser.add_argument(
        "--budget",
        type=int,
        default=MAX_NON_SKIPPABLE_RESTARTABLE,
        help="Maximum number of non-skippable restartable composables",
    )
    args = parser.parse_args()
    metrics = json.loads(args.metrics.read_text(encoding="utf-8"))
    restartable = metrics["restartableComposables"]
    skippable = metrics["skippableComposables"]
    if not 0 <= skippable <= restartable or restartable == 0:
        raise SystemExit(f"Expected nonempty Compose metrics in {args.metrics}.")

    non_skippable = restartable - skippable
    print(f"Aggregate skippable restartable composables: {skippable}/{restartable}")
    if args.declarations is not None:
        declaration_count, offenders = read_restartable_declarations(args.declarations)
        non_skippable = len(offenders)
        print(f"Skippable restartable declarations: {declaration_count - non_skippable}/{declaration_count}")
        for offender in sorted(offenders):
            print(f"Non-skippable declaration: {offender}")
    print(f"Non-skippable restartable budget: {non_skippable}/{args.budget}")
    if non_skippable > args.budget:
        raise SystemExit("The number of non-skippable restartable composables exceeds the budget.")


if __name__ == "__main__":
    main()
