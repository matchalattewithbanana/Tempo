import argparse
import json
from pathlib import Path

# Debug compiler report from CI run 49133377474.
MAX_NON_SKIPPABLE_RESTARTABLE = 1753


def main() -> None:
    parser = argparse.ArgumentParser(description="Check the Compose stability budget.")
    parser.add_argument("metrics", type=Path)
    metrics_path = parser.parse_args().metrics
    metrics = json.loads(metrics_path.read_text(encoding="utf-8"))
    restartable = metrics["restartableComposables"]
    skippable = metrics["skippableComposables"]
    if not 0 <= skippable <= restartable or restartable == 0:
        raise SystemExit("Expected nonempty Compose metrics for the app debug variant.")

    non_skippable = restartable - skippable
    print(f"Skippable restartable composables: {skippable}/{restartable}")
    print(f"Non-skippable restartable composables: {non_skippable}/{MAX_NON_SKIPPABLE_RESTARTABLE}")
    if non_skippable > MAX_NON_SKIPPABLE_RESTARTABLE:
        raise SystemExit("The number of non-skippable restartable composables exceeds the budget.")


if __name__ == "__main__":
    main()
