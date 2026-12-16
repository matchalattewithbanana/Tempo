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
checks, unit-test compilation, debug lint, and the instrumentation and benchmark
harness builds. It retains `verification-metadata.task-review.xml` and
`task-checksums.tsv` with the dry-run inventory and source provenance. Runtime
test resolution and release-only configurations still require strict validation
after the trust review.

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

Compare the two inventories offline to identify artifacts resolved in only one
pass or with conflicting hashes:

```sh
python3 .github/scripts/compare_verification_inventories.py checksums.tsv task-checksums.tsv > inventory-differences.tsv
```

The report is sorted by artifact identity, and its checksum columns are explicitly
labeled unverified. A successful exit means the input was parsed, not that the
inventories agree or that any artifact is authentic. Independently review all
checksums, including matching ones, against trusted publisher evidence.

Do not enable strict verification until the trust review and task-time coverage
checks described above are complete. The checker intentionally accepts only the
single-SHA-256 bootstrap format, not arbitrary reviewed Gradle metadata.
