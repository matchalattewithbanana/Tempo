# CI triage and stabilization

Feature work is frozen until the owner’s CI exit criteria hold. Main baseline:
`170f3bffef050be4b69538d76681101dd3d0f561`. Validation only; do not invoke
release, beta, stable or build-apk workflows during stabilization.

## Known failure signatures

| Evidence (CI run / step) | Failure signature and cause | Fix / workaround |
| --- | --- | --- |
| [49224340718](https://github.com/matchalattewithbanana/Tempo/actions/runs/49224340718/job/151433098668), Check Kotlin formatting | HTTP 429 for ktlint-cli 1.7.1, including the forced refresh. No formatting check ran. | #156's retry-only approach was insufficient; supersede it with bounded backoff plus jitter without forced refresh and artifact-only platform tests. |
| [49215730062](https://github.com/matchalattewithbanana/Tempo/actions/runs/49215730062/job/151412417297), Run Android platform tests (API 26) | Could not resolve LeakCanary 2.14 POM; Maven throttling before instrumentation. | Build both APKs once in the build job; download, verify hashes, install and instrument them on the emulator. No Gradle in the emulator test job. |
| [49215730306](https://github.com/matchalattewithbanana/Tempo/actions/runs/49215730306/job/151411571753) and [49212960818](https://github.com/matchalattewithbanana/Tempo/actions/runs/49212960818/job/151411536594), Run Android platform tests (API 35) | ProfileModalTest.backDismissesOnlyTheTopModal failed at initial window focus; reports show attached=true, shown=true, focused=false. Root cause is not proven. | #155 failed again; quarantine exactly the system-back method (issue #159) and retain host dialog-callback assertions and an emulator smoke test. |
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

### Follow-up evidence (December 14, 2026)

- [49224904688 / 151442481115](https://github.com/matchalattewithbanana/Tempo/actions/runs/49224904688/job/151442481115):
  API 26 failed resolving LeakCanary 2.14; the forced refresh then failed to
  resolve KSP 2.3.6. API 35 and build/lint passed. #156 was closed without merging.
- [49224374369 / 151438763577](https://github.com/matchalattewithbanana/Tempo/actions/runs/49224374369/job/151438763577):
  artifact 16723173904, ProfileModalTest timed out at the initial window focus
  precondition; logcat: `attached=true, shown=true, focused=false, owner=unknown, locked=false`.
  #155 was closed. [Issue #159](https://github.com/matchalattewithbanana/Tempo/issues/159)
  tracks quarantine. The host test exercises actual dialog callbacks, not native
  OS focus ownership; the quarantined device test retains the system Back check.
- Retry policy: all classified dependency-resolution failures use 60 and 120
  second delays plus jitter, at most two retries, without forced refresh.
  Genuine test, formatting, compiler, lint and verification failures are not retried.

Both APKs and SHA-256 checksums are retained for three days. The platform test
job validates checksums, waits for boot, wakes the device, dismisses keyguard,
disables animations and installs both APKs. It calls AndroidJUnitRunner via adb
rather than Gradle. The raw instrumentation protocol is parsed into JUnit XML;
missing results, incomplete runs, runner failures, adb failures and assertions
fail the job. The blocking suite excludes only the linked flaky method and explicitly requires the replacement smoke test. The exact quarantined method runs separately, with independent nonblocking diagnostics. Reports and failure diagnostics have a seven-day retention.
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

## Default-branch cache warming

PR #160 merged after CI 49229899903 passed; API 35 job 151458541935
verified both APK hashes and reported 177 blocking tests (174 passed, 3
skipped) and one passing quarantined test. Issue #159 remains open.

Main pushes and nightly runs now execute validation, not release workflows.
The ordinary build job restores/saves the Gradle cache on main through
`gradle/actions/setup-gradle`; PR jobs restore only. This intentionally uses
work already required for main validation instead of an additional cold
resolution job. Nightly and main use the existing API 26/35 matrix; PRs
retain API 35 only. Performance capture runs after the build when its paths
change, and nightly as nonblocking evidence. No changes to the artifact-only
platform job. First post-merge main run is required to verify cache population
and API 26; a green PR alone cannot establish either.

## Stable CI gate

Run [49224340718](https://github.com/matchalattewithbanana/Tempo/actions/runs/49224340718/job/151433098668)
failed at Check Kotlin formatting with `Received status code 429 from server: Too Many Requests`.
The platform matrix was skipped under a literal matrix-expression name. Separately,
[49225839118](https://github.com/matchalattewithbanana/Tempo/actions/runs/49225839118/job/151437915750)
failed at Resolve Android release dependencies for CycloneDX. Separate workflow
statuses cannot be aggregated with a job's `needs` expression. CI now calls the
lint baseline and supply-chain workflows, preserving the secret scan; the
candidate workflow remains PR-path-selected by the caller and manually runnable.
Supply-chain resolution starts after the build job instead of concurrently.
The stable `CI gate` requires success from all unconditional blocking jobs and
from path-relevant PR performance/candidate checks; skipped required jobs fail.
Full SBOM and performance capture on main/nightly are advisory; PRs that touch
their paths still require success. Main and nightly are driven by CI's schedule.
No release workflows are included. An administrator must require only `CI gate`
after it appears in a successful run; the integration cannot administer branch
protection. Do not remove existing required checks before the replacement gate
has been validated and configured.

### Verified after gate merge

- PR #165: main run [49255371277](https://github.com/matchalattewithbanana/Tempo/actions/runs/49255371277)
  saved API 26 and 35 snapshots; PR #166 job 151540037275 restored the API 35 cache.
  Both platform suites passed (174 passed, 3 skipped); quarantined test passed separately.
- PR #166: [49255988617](https://github.com/matchalattewithbanana/Tempo/actions/runs/49255988617/job/151548773566)
  passed all blocking jobs, including the path-selected candidate, SBOM and stable gate.
  Merged as `5d3413e`; owner must still configure the required check.
- Latest 20 completed PR CI runs at that point: 8 passed, 11 failed, 1 cancelled (40%);
  median 783.5 seconds, median successful duration 1146.5 seconds. Six consecutive
  green PRs, no observed 429 in their inspected build/platform logs (not proof of zero requests).

## Opt-in repository request telemetry

The historical 429 in run 49224340718, job 151433098668, and the lack of
HTTP request markers in successful build job 151528567764 motivate a safe
measurement mode (issue #162). Historical request counts cannot be recovered.
Dispatch the normal **CI** workflow on main with `repository-telemetry: true`
(not a release workflow). The same wrapped Gradle steps execute once as usual;
only the logging mode changes and cache writes are disabled. The supply-chain
job uses the same opt-in. Routine PRs, pushes and schedules retain normal logging.

The wrapper consumes debug output in process and prints only fixed-category JSON
records prefixed `REPOSITORY_TELEMETRY`, one per actual invocation/attempt.
It never echoes debug lines, headers, arbitrary hostnames, request paths or URLs.
No debug log artifact or public build scan is generated by this collector.
Sum the `requests.central` and `requests.central_mirror` values across records
for the measured Central request attempts; separate categories cover Google,
plugin portal, JitPack and other hosts. Sum `responses_429` for observed replies.
The parser pairs outgoing HTTP GET/HEAD request lines with their Host headers
per connection; redirects and transport retries emitted as new header events
are counted. CONNECT tunnels and wire-log duplicates are excluded.

These are observed HTTP attempts, not confirmed server receipts. A missing Host
or unmatched 429 is explicitly partial; no request events means unverified,
not a proven zero. The first live measurement must confirm the pinned Gradle
logger format. Wrapper distribution downloads, unwrapped Gradle commands,
non-Gradle traffic, and requests not emitted by the supported HTTP logger are
outside scope. On failure the exit status remains real, but raw diagnostics are
suppressed; use the ordinary run's evidence for diagnosis, not debug artifacts.
No extra runs solely to raise the PR pass rate; a manual measurement does not
count as a PR CI result. Compare like-for-like cache state and task scope only.

## Manual full-history secret scan false positive

Manual CI [49268981008](https://github.com/matchalattewithbanana/Tempo/actions/runs/49268981008/job/151584888354)
failed at Scan for committed credentials. Gitleaks 8.24.3 scanned 1735 commits
and reported `generic-api-key` at historical commit `498d3450`,
`app/src/test/java/me/avinas/tempo/data/analytics/PostHogPayloadTest.kt:168`.
Inspection of that exact revision confirms `INSERT_KEY` is a fixed UUID
fixture used to test event identity and byte-identical retry payloads, not an
API credential. The actual test API-key argument is a separate dummy string.
The exception in `.gitleaksignore` is restricted to this exact commit, file,
rule and line fingerprint. No rule, directory, current file or future finding
is excluded. Keep Gitleaks blocking and retain its full-history manual scan.
Verify the exception via a manual full-history run after the PR is merged;
ordinary PR differential scanning alone cannot validate the historical exception.

The same manual run's build (151582113887) passed and emitted seven telemetry
records, all `no_request_events`. This is inconclusive, not a proven zero.
The SBOM job was skipped due to the secret scan failure. A controlled positive
HTTP request is needed to distinguish a fully warm cache from unsupported
logger format; address that separately after the secret scan fix is validated.
The final CI gate failed as intended. Manual runs do not count toward the rolling
PR pass-rate exit criterion.

## Product adoption resumed — December 14, 2026

Owner direction supersedes the earlier feature freeze: continue real product
work, with at most two open PRs and no additional P0 guardrails until adoption
counters fall by 25%. Existing gates stay active. PR #163 was already merged;
main validation 49271932657 and manual CI 49278328702 passed. Telemetry
calibration #169 was closed unmerged after run 49283691083/job 151632825520
proved two server GETs versus zero collector attempts. Exact Maven counts
remain unavailable; track in #162 rather than block product work.

Snapshot at main `54dce6c` (latest 20 completed runs named CI, run start to
updated timestamp, cancelled runs included, newest first):

| Scope | Passed | Failed | Cancelled | Pass rate | Median elapsed | Successful median |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All CI triggers | 16 | 4 | 0 | 80% | 478.5 s | 492.5 s |
| PR only | 10 | 9 | 1 | 50% | 783.5 s | 783.5 s |

All-trigger IDs: 49283691083, 49278328702, 49271932657, 49270504989,
49268981008, 49263547980, 49262151353, 49261423457, 49255988617,
49255371277, 49253283777, 49251665578, 49245468672, 49242972770,
49241549227, 49238914873, 49234260643, 49229899903, 49225907249, 49225839154.
PR-only IDs: 49283691083, 49270504989, 49262151353, 49255988617,
49253283777, 49245468672, 49241549227, 49234260643, 49229899903,
49225907249, 49225839154, 49224904688, 49224374369, 49224357704,
49224340718, 49224269488, 49220056767, 49218312124, 49215730306, 49215730062.

The existing always-running `CI gate` also handles merge queue checks. The
`merge_group` event uses its base SHA for ratchets, performance/dependency
selection and SBOM path filtering; API 35 matches PR validation. Gitleaks
Action v3's supported event list excludes merge_group (upstream src/index.js),
so only that event uses the same version 8.24.3 CLI container to scan the
combined range, redacted, with network disabled during scanning. Gate requires
all applicable blocking outcomes including relevant candidate/performance jobs.
Actual merge queue validation and owner branch-protection configuration remain
necessary; the integration cannot administer branch protection. No release
workflow is involved.
