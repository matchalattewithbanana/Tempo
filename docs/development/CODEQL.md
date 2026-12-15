# CodeQL security scanning (pilot)

CodeQL is separate from the existing required CI gate. No existing check is removed, no alert is automatically dismissed, and no release workflow is invoked. The pilot runs on a PR or main push changing its workflow, weekly on main (Monday 03:37 UTC), and on manual dispatch once merged. Ordinary UI PRs do not incur an additional analysis build during the pilot.

Coverage:
- Java/Kotlin: manual traced debug compilation of the Android app and design-system module. No signing credentials, Google or Spotify client IDs are supplied. Cached compiler outputs and incremental Kotlin compilation are disabled for extraction.
- JavaScript/TypeScript: source analysis, including the browser extension.
- GitHub Actions: workflow security analysis.

Results: inspect the separate CodeQL workflow and repository Security / Code scanning. Verify each language's source coverage and extraction diagnostics before treating a successful run as meaningful. A successful upload is not proof of zero vulnerabilities. Debug compilation does not guarantee coverage of release-only sources or tests.

Triage new alerts by reachability, data exposure and severity. Fix confirmed findings in small PRs; document false positives with evidence rather than suppressing entire rules. Do not add CodeQL as a required check until runtime, coverage and false-positive handling have been reviewed and the owner approves. If default setup is already enabled and conflicts with this workflow, report the configuration conflict instead of disabling it silently.

References:
- https://docs.github.com/en/code-security/reference/code-scanning/codeql/build-options-for-compiled-languages
- https://docs.github.com/en/code-security/reference/code-scanning/workflow-configuration-options
