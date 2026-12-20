# Tempo quality scorecard

Regenerate from the repository root with the following command.

```sh
python3 scripts/quality_scorecard.py --missing missing-keys.tsv > docs/QUALITY_SCORECARD.md
```

## Static analysis

Tracked baseline entries include 0 Android Lint issues and 120 current Detekt issues.
These counts measure existing allowances. See [quality checks](QUALITY_CHECKS.md) for CI validation.

## App translation coverage

Excluding font certificates, each translatable default string, string array or plural counts once. Coverage measures key presence
in each locale directory. It does not assess translation quality or individual plural forms.

| Locale | Present | Missing | Coverage |
| --- | ---: | ---: | ---: |
| de | 1204 | 880 | 57.8% |
| fr | 1204 | 880 | 57.8% |
| hu | 884 | 1200 | 42.4% |
| pt | 1296 | 788 | 62.2% |
| ru | 1401 | 683 | 67.2% |
