# Gradle dependency verification

This workflow generates a **candidate** SHA-256 metadata file from a clean
Gradle user home, records its source revision and checksum, and retains it for
review. It neither assembles a release nor commits the generated trust list.

## Bootstrap

Use JDK 21 and the repository Gradle wrapper:

```sh
bash ./gradlew --write-verification-metadata sha256 help --dry-run --no-configuration-cache
```

Inspect `gradle/verification-metadata.dryrun.xml`. Compare artifact checksums
with independently trusted publisher checksums or signatures wherever available;
document provenance and review unexpected artifacts, alternate checksums and
trust exceptions. A checksum computed from a download is not itself proof that
the artifact is authentic. Do not blindly promote the file.

Dry-run resolution may miss detached or task-time configurations. After reviewing
the candidate, retain it at `gradle/verification-metadata.xml` in a dedicated PR,
then validate the Gradle quality tasks, debug build, unit tests, Android tests,
lint, profile harness and dependency-inventory workflow with strict verification.
Additional task-time artifacts must be independently reviewed before adding
their checksums. Validate release-only paths separately without publishing.

Once strict verification is established, dependency upgrades must include
reviewed metadata changes in the same PR. Never use verification-off or lenient
mode to obtain green CI. Avoid broad trusted-artifact patterns.

Reference: https://docs.gradle.org/current/userguide/dependency_verification.html
