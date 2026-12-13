# Lint baseline ratchet

Android Lint remains enabled in the main CI workflow. The separate lint baseline
check reports existing suppressions by rule and rejects new entries compared
with the PR base. Repeated entries are counted; changing a rule, message or file
cannot hide new suppressions behind an unchanged total. Line/column movement is
ignored.

Run locally from the repository root:

```sh
python3 .github/scripts/test_check_lint_baseline.py
python3 .github/scripts/check_lint_baseline.py "$(git merge-base HEAD origin/main)"
```

Use an empty base argument for a report-only run. Resolve existing findings
and remove their entries; do not regenerate a larger baseline. A file rename
with existing debt must also resolve those suppressions, or be handled by a
separately reviewed guard policy change. The ratchet complements Android Lint;
it does not replace it, enforce a particular debt reduction per PR, or verify
that every remaining suppression still reproduces.
