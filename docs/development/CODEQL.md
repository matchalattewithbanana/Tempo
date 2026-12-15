# CodeQL advanced setup

This repository uses the checked-in advanced CodeQL workflow, separate from the existing required CI gate. It scans pull requests against main, every push to main, weekly (Monday 03:37 UTC), and on manual dispatch. It never publishes APKs or invokes release workflows.

## Coverage and build

- Java/Kotlin: manual traced debug compilation of the app and design-system module with JDK 21. Cached compiler outputs and incremental compilation are disabled; no signing or API secrets are injected.
- JavaScript/TypeScript: source extraction, including the browser extension.
- GitHub Actions: workflow security analysis.
- Python: source analysis of repository and CI utilities.
- All four language configurations use the security-extended suite, with stable per-language analysis categories. Independent matrix jobs do not cancel one another on failure.

## Activation and verification

The owner has switched the repository from default to advanced setup. Initial run 49600703688 began while default setup was enabled; JavaScript and Actions analysis reached SARIF upload but GitHub rejected the upload due to the default/advanced conflict. Revalidate with a new run. Do not switch back to default setup, since it blocks advanced uploads.

Main scan 49603323313 completed successfully: 9/9 Actions files, 13/13 TypeScript, 4/4 JavaScript, 1/1 HTML, 628/901 Kotlin and 1/2 Java files. The Kotlin count matches the 617 app main, 2 app debug and 9 design-system main source files. Tests and auxiliary modules account for the remaining files; aggregate counts do not prove individual file coverage. Python coverage is pending the new analysis job. Check the Security / Code scanning tool status for individual files and extraction diagnostics. Debug compilation does not guarantee release-only or test coverage. Successful uploads do not imply absence of vulnerabilities.

## Triage

Review new alerts by severity, reachability and data exposure. Fix confirmed findings in small PRs. Document false positives with evidence rather than suppressing entire rules. Keep CodeQL independent of the required CI gate until runtime and coverage are verified and the owner explicitly approves any gate change.

References:
- https://docs.github.com/en/code-security/how-tos/find-and-fix-code-vulnerabilities/configure-code-scanning/configuring-advanced-setup-for-code-scanning
- https://docs.github.com/en/code-security/reference/code-scanning/codeql/build-options-for-compiled-languages
- https://docs.github.com/en/code-security/reference/code-scanning/workflow-configuration-options
