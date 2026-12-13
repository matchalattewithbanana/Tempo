# Supply-chain checks

PRs run secret detection and dependency/license inventory separately from
Android compilation. Gitleaks fails on detected credentials; automated comments,
finding artifacts and summaries are disabled to avoid unnecessary disclosure.
Review any findings privately and rotate real secrets rather than merely
removing them from the latest revision.

The CycloneDX Gradle init script resolves the Android app release runtime
configuration without assembling or publishing an APK. The npm inventory uses
the complete browser-extension lockfile, including development tooling.
These are dependency inventories, not attestations of the exact contents of a
signed APK or extension archive. Declared license expressions and names are
retained as-is; absent metadata is marked UNKNOWN for human review. No license
allowlist or legal-compliance conclusion is implied.

Local commands:

```sh
bash ./gradlew :app:cyclonedxDirectBom --init-script config/quality/sbom.init.gradle --no-configuration-cache
(cd browser-extension && npm sbom --package-lock-only --sbom-format=cyclonedx)
python3 .github/scripts/test_report_sbom_licenses.py
```

Gradle dependency checksum verification is a separate step: generate candidate
metadata from a trusted dependency resolution, independently review the
checksums and signature provenance, then enable strict verification. Do not
blindly trust a generated checksum file or disable verification to pass CI.

References: [CycloneDX Gradle plugin](https://github.com/CycloneDX/cyclonedx-gradle-plugin),
[npm SBOM](https://docs.npmjs.com/cli/commands/npm-sbom/),
[Gitleaks Action](https://github.com/gitleaks/gitleaks-action).
