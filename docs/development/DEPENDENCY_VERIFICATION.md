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

## Resolve validation task dependencies

Pull requests that change dependency verification run task-resolution checks
automatically. For a manual run, enable **Include dependencies resolved while
validation tasks run** to collect the second inventory. It executes the quality
checks, JVM tests, Roborazzi verification, debug lint, and the instrumentation
and benchmark harness builds. The inventory includes dependencies resolved
while the JVM tests run.

The review artifact includes `verification-metadata.task-review.xml`,
`task-checksums.tsv`, and `checksum-delta.tsv` alongside the dry-run inventory
and source provenance. The delta lists artifacts unique to either inventory.
Checksum disagreements for shared artifact identities fail the workflow.
Publisher authentication and strict-mode validation, including release-only
configurations, remain required before activation.

## Candidate inventory

The review job rejects empty or duplicate identities, absent or malformed SHA-256
hashes, alternate checksums, and broad trust exceptions in the bootstrap format.
It emits a deterministic `checksums.tsv` for artifact-by-artifact review alongside
the original XML and provenance. Compare this inventory with trusted publisher
records; structural validation is not publisher authentication. Run the checker
on the downloaded candidate with:

```sh
python3 .github/scripts/check_verification_candidate.py verification-metadata.dryrun.xml --inventory checksums.tsv
```

Do not enable strict verification until the trust review and task-time coverage
checks described above are complete. The checker intentionally accepts only the
single-SHA-256 bootstrap format, not arbitrary reviewed Gradle metadata.
