# CI failure triage

The CI Kotlin formatting check runs before static analysis and Android compilation.
If it fails, the runner attempts to generate an actual Spotless patch and uploads
it for review, rather than guessing formatter output. The check stays failed.
Schema generation and compilation no longer run after a failed quality gate.

The Gradle CI wrapper retries explicit HTTP 429/502/503/504 and network timeout
failures up to twice, after 60 and 120 seconds plus 0–15 seconds of jitter. It
preserves the dependency cache instead of forcing a refresh during throttling.
Other dependency/plugin resolution failures retain one retry after 15 seconds
with refreshed metadata. Formatting, compilation, test, lint and checksum
verification failures are not retried; exhausted retries remain failed jobs.
This bounds extra work without bypassing verification or changing versions.

CI run 49224340718 failed before formatting: Maven Central returned HTTP 429
for ktlint-cli 1.7.1 on both attempts, including the forced refresh. A formatting
step failure is therefore not necessarily a formatting violation.

The Profile modal test waits for Android window focus before sending system Back.
The first dismissal timed out on three separate API 35 runs, so this is a targeted
synchronization change, not a confirmed production fix. Keep both dismissal assertions.

## JDK provisioning

All validation workflows install JDK 21 before invoking Gradle, and the lint
module requires JDK 21. Android modules still target Java 17 bytecode. Remove the
unnecessary Foojay auto-provisioning plugin from settings to avoid a network
lookup before any build or formatter task can execute. Local contributors must
install JDK 21 and select it as their Gradle JDK, as documented in the README.
This does not change the runtime API requirements or dependency versions.
The SBOM resolution job uses the same bounded retry wrapper as normal CI.
