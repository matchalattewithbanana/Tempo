# CI failure triage

The CI Kotlin formatting check runs before static analysis and Android compilation.
If it fails, the runner attempts to generate an actual Spotless patch and uploads
it for review, rather than guessing formatter output. The check stays failed.
Schema generation and compilation no longer run after a failed quality gate.

The Gradle CI wrapper makes at most one additional attempt for dependency/plugin
resolution errors or transient transport failures. It refreshes dependency metadata
on that attempt. Formatting, compilation, test, lint and checksum verification
failures are not retried; a failed retry remains a failed job. This addresses
intermittent repository errors without changing versions, bypassing verification,
or repeatedly rerunning the entire workflow.

The Profile modal test waits for Android window focus before sending system Back.
The first dismissal timed out on three separate API 35 runs, so this is a targeted
synchronization change, not a confirmed production fix. Keep both dismissal assertions.
