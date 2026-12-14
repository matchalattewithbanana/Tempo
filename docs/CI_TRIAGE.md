# CI triage and stabilization

Feature work is frozen until the owner’s CI exit criteria hold. Main baseline:
`170f3bffef050be4b69538d76681101dd3d0f561`. Validation only; do not invoke
release, beta, stable or build-apk workflows during stabilization.

## Known failure signatures

| Evidence (CI run / step) | Failure signature and cause | Fix / workaround |
| --- | --- | --- |
| [49224340718](https://github.com/matchalattewithbanana/Tempo/actions/runs/49224340718/job/151433098668), Check Kotlin formatting | HTTP 429 for ktlint-cli 1.7.1, including the forced refresh. No formatting check ran. | #156 introduces bounded transport backoff and jitter. Remove all forced refreshes from retries, warm main's cache and reduce concurrent resolution before rerunning. |
| [49215730062](https://github.com/matchalattewithbanana/Tempo/actions/runs/49215730062/job/151412417297), Run Android platform tests (API 26) | Could not resolve LeakCanary 2.14 POM; Maven throttling before instrumentation. | Build both APKs once in the build job; download, verify hashes, install and instrument them on the emulator. No Gradle in the emulator test job. |
| [49215730306](https://github.com/matchalattewithbanana/Tempo/actions/runs/49215730306/job/151411571753) and [49212960818](https://github.com/matchalattewithbanana/Tempo/actions/runs/49212960818/job/151411536594), Run Android platform tests (API 35) | ProfileModalTest.backDismissesOnlyTheTopModal failed at initial window focus; reports show attached=true, shown=true, focused=false. Root cause is not proven. | #155 prepares the device before activity launch. Collect logcat, window state, screenshot and test XML if it fails. If another verified attempt fails, quarantine with a linked issue and retain independent host-side assertions and emulator smoke coverage. |
| [49220056767](https://github.com/matchalattewithbanana/Tempo/actions/runs/49220056767/job/151419431298), Check Kotlin formatting | Actual Spotless violations in ProfileModalTest (import order and wrapping). | Apply the generated patch; fixed by `7f68a04` in #155. Do not bypass Spotless. |
| [49213322997](https://github.com/matchalattewithbanana/Tempo/actions/runs/49213322997), design-system Compose budget | Module aggregate counted anonymous restartable bodies as well as named declarations. | Keep the gate; review #153 after stabilization rather than disabling it. |

A red formatting or configuration-cache step can be a network failure. Inspect
the underlying exception before editing source. Never retry genuine compiler,
lint, test or checksum failures. No automatic retries after the bounded policy.

## Baseline measurement

Latest 20 completed PR CI workflow runs at the start of this stabilization
session (GitHub Actions API, latest attempt, ordered by run creation):

- Success: 4 / 20 (20%); failure: 15; cancelled: 1.
- Median elapsed duration: 4.11 min using run_started_at to updated_at.
  This includes early failures. Median successful-run duration: 21.5 min
  (approximate, using the same timestamps).
- Exact Maven HTTP request totals are not available in the existing logs.
  Do not substitute logged 429 lines for total requests. Collect comparable
  request-count telemetry before claiming an improvement.
- Sample run IDs: 49225839154, 49224340718, 49224269488, 49220056767,
  49218312124, 49215730306, 49215730062, 49215164327, 49215163078,
  49214406177, 49214324061, 49213322997, 49212960818, 49208616184,
  49208058163, 49207588208, 49207154156, 49206876581, 49206464522,
  49206424188.

## Artifact-only instrumentation

The build job creates a debug APK and its test APK with the same signing
configuration and packages committed Room schemas in the test APK. Schema 59
is already committed (blob `020c3cc2d72d2c5b26e8a5415031b5701c8bc300`);
do not rebuild an old worktree. The current schema export and guard remain.

Both APKs and SHA-256 checksums are retained for three days. The platform test
job validates checksums, waits for boot, wakes the device, dismisses keyguard,
disables animations and installs both APKs. It calls AndroidJUnitRunner via adb
rather than Gradle. The raw instrumentation protocol is parsed into JUnit XML;
missing results, incomplete runs, runner failures, adb failures and assertions
fail the job. Reports and failure diagnostics have a seven-day retention.
Diagnostics come from a synthetic CI emulator, not users' listening data;
review them before sharing.

The workflow change is not validated until API 35 succeeds and API 26 is
verified in a default-branch or nightly run. AVD caching, default-branch
warming, repository filtering, supply-chain path selection, stable required
gate and exact request telemetry remain subsequent stabilization work.

## Exit checks

- At least 18 successful runs among the last 20 completed PR CI runs.
- Median elapsed CI time <=15 minutes; report successful-run median too.
- No Maven 429 in 20 consecutive PR CI runs; capture request telemetry.
- Platform test jobs perform no Gradle dependency resolution.
- Every quarantined flaky test has a linked issue and replacement coverage.
- One stable required gate; main validated after merge.

Do not reopen frozen work until these checks pass. Keep at most two open PRs,
one concern per PR, and never stack changes to the same files.
