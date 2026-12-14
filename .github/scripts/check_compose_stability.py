import argparse
import json
from pathlib import Path

# Debug compiler report from CI run 49133377474.
MAX_NON_SKIPPABLE_RESTARTABLE = 1753


def main() -> None:
    parser = argparse.ArgumentParser(description="Check the Compose stability budget.")
    parser.add_argument("metrics", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument(
        "--budget",
        type=int,
        default=MAX_NON_SKIPPABLE_RESTARTABLE,
        help="Maximum number of non-skippable restartable composables",
    )
    mode.add_argument(
        "--report-only",
        action="store_true",
        help="Measure an initial budget for a newly tracked module",
    )
    args = parser.parse_args()
    metrics = json.loads(args.metrics.read_text(encoding="utf-8"))
    restartable = metrics["restartableComposables"]
    skippable = metrics["skippableComposables"]
    if not 0 <= skippable <= restartable or restartable == 0:
        raise SystemExit(f"Expected nonempty Compose metrics in {args.metrics}.")

    non_skippable = restartable - skippable
    print(f"Skippable restartable composables: {skippable}/{restartable}")
    if args.report_only:
        print(f"Non-skippable restartable composables: {non_skippable}")
        return

    print(f"Non-skippable restartable composables: {non_skippable}/{args.budget}")
    if non_skippable > args.budget:
        raise SystemExit("The number of non-skippable restartable composables exceeds the budget.")


if __name__ == "__main__":
    main()
