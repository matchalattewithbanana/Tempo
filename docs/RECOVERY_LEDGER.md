# Tempo recovery ledger

Statuses record evidence, not release acceptance: **IMPLEMENTED**, **STATICALLY REVIEWED**, **COMPILED**, **TESTED**, **DEVICE VERIFIED**, **MERGED**, **SUPERSEDED**, **BLOCKED**, **PENDING**. Missing, skipped, cancelled and failed checks are not passes.

## Current checkpoint — 2026-12-19

| Work | Disposition and evidence |
| --- | --- |
| Performance integration [#224](https://github.com/matchalattewithbanana/Tempo/pull/224) | **MERGED** at `73221644`. [Post-merge CI](https://github.com/matchalattewithbanana/Tempo/actions/runs/50447884882) passed after a targeted API 26 retry; the initial API 26 job stopped before instrumentation (`adb` exit 137). The retry reported 186 tests, no failures or errors, and three skipped. API 35 and the CI gate passed. This is emulator evidence, not physical-device validation. |
| CI gate hardening [#225](https://github.com/matchalattewithbanana/Tempo/pull/225) | **MERGED** at `089dfa31`. The Profile modal quarantine [#159](https://github.com/matchalattewithbanana/Tempo/issues/159) remains separate. |
| History archive refresh [#223](https://github.com/matchalattewithbanana/Tempo/pull/223) | **SUPERSEDED**, closed without merging. The History refresh and retry behavior and regression coverage landed via #224. The divergent branch was retained. |
| Architecture baseline maintenance [#226](https://github.com/matchalattewithbanana/Tempo/pull/226), [#227](https://github.com/matchalattewithbanana/Tempo/pull/227) | **MERGED** at `b23bd634` and `156e2e22` after green PR CI. The review-patch workflow was [verified live](https://github.com/matchalattewithbanana/Tempo/actions/runs/50450658417). Compaction removed 161 allowances (718 → 557), with no additions or increases. |
| Remote branch cleanup | Automatic deletion of merged PR heads is enabled. The 14 refs listed under **Consolidated branch ancestry** below were removed only after verifying their live tips matched the fetched tips, were reachable from `main` at `73221644`, and were not used by any open PR. [Cleanup record](https://github.com/matchalattewithbanana/Tempo/pull/224#issuecomment-7862514678). Local branches and commit history were preserved; broader cleanup is still pending. |

The checkpoints below are historical snapshots, not current PR status.

## Initial checkpoint — 2026-12-18

Fetched main `748688fa7e1043d78beabfc1919a876d6a94649c` and integration `b43c7b5c5f70561c7d290c6afa9b9fe9f8efe7db`. Integration was 96 commits ahead, zero behind, and changed 55 files with no workflow or exported Room schema changes. Its tip had no recorded checks before opening [draft #224](https://github.com/matchalattewithbanana/Tempo/pull/224). The active CI workflow targets PRs to main, main pushes and merge-group checks; the live main ruleset requires the Actions `CI gate`. Actual merge-queue operation has not been verified.

Initial API inventories, retained locally under `build/recovery-*.tsv` in the primary checkout: 155 remote branches plus symbolic `origin/HEAD`, 109 PR records, 38 open issues, 282 failed workflow runs and 1,953 artifact records visible at capture. These are raw inventories, not adjudications. No artifact contents or credentials are included.

| Work | Status and evidence | Next action |
| --- | --- | --- |
| Performance integration [#224](https://github.com/matchalattewithbanana/Tempo/pull/224) | **IMPLEMENTED**, **BLOCKED** on formatting and validation. At `b43c7b5c`, local `qualityCheck` failed Spotless in at least 31 files; isolated `spotlessApply` formatted a subset and reported 18 findings needing manual fixes. Focused JVM tests timed out compiling production Kotlin. No test pass or device evidence. | Resolve lint findings without exemptions; require CI on the exact revised head. Review durability, restore, concurrency, cache freshness and UI behavior before merge. |
| Consolidated branch ancestry | **STATICALLY REVIEWED**: `fix/bounded-crash-recovery`, `fix/history-archive-refresh-window`, `fix/home-period-state-isolation`, `fix/desktop-battery-policy`, `fix/migration-snapshot-publication`, `fix/offline-recovery-retry`, `fix/shutdown-pending-sessions`, `perf/artist-ranking-reuse`, `perf/mood-payload-memo`, `perf/profile-badge-metrics`, `perf/reactive-artist-artwork`, `perf/rollup-mixed-dirty-days`, `perf/stats-cache-memory-pressure`, and `perf/stats-history-change-range` are ancestors of integration. | Do not cherry-pick them again; validate the combined behavior. |
| History archive refresh [#223](https://github.com/matchalattewithbanana/Tempo/pull/223), #107 | **STATICALLY REVIEWED**, **BLOCKED**. At `50b099c3`, [CI 50022530290](https://github.com/matchalattewithbanana/Tempo/actions/runs/50022530290) failed formatting; Android tests skipped. The PR overlaps integration and conflicts in `HistoryViewModel`; integration preserves deeper windows but lacks equivalent refresh/retry regression tests. | Port scenarios without duplicating retry state; validate cancellation, summary publication and scroll behavior before disposition. |
| CI reliability | **PENDING**: repository throttling and retry classification, configuration cache, formatter, baseline compaction permissions, telemetry calibration, CI gate missing/skipped/cancelled handling, and Profile modal quarantine [#159](https://github.com/matchalattewithbanana/Tempo/issues/159). | Reproduce failures and fix root causes without weakening quality gates or trust review. |
| ART profiles | **PENDING**: `ci/import-verified-profiles-17103120329`, run `50021292045`, artifact `17103120329`, capture head `0813475373fd33d8991c353a9901b5502712cb04`. | Verify hashes, provenance, compatibility and performance; do not import the temporary workflow. |
| Remaining independent branches and quarantined PRs | **PENDING** patch and behavioral review. | Recover only genuinely missing behavior after validation and consolidation work; preserve branch history. |

For subsequent batches, record the exact head and base, CI run IDs, passed/failed/skipped jobs, fresh versus cached test results, API/device coverage and known limitations. No release, version change or Room schema bump was performed for this checkpoint.

### Batch 1: validation started

- [PR CI 50263522390](https://github.com/matchalattewithbanana/Tempo/actions/runs/50263522390) was observed running on exact head `b43c7b5c5f70561c7d290c6afa9b9fe9f8efe7db`. Formatting had already failed; browser extension validation, lint-baseline ratchet and path detection passed. The aggregate gate and downstream Android results were not yet available at inspection.
- In the detached worktree, applied formatter output and made narrow source corrections to SQL string wrapping, argument layout, a private property name and a parameter comment. Re-running `spotlessApply` reports 17 findings, including ten wildcard imports. The changes are local only and are not part of that CI run. No quality, compile or test pass is inferred.

### Batch 2: formatting recovery (local, uncommitted)

- CI 50263522390 completed **failure** on `b43c7b5c`: Build/Test/Lint and CI gate failed; Android platform tests, SBOM and dependency-candidate jobs were skipped. Browser checks, lint baseline and secret scanning passed. No Android test result is implied.
- Expanded wildcard imports and corrected several formatting findings in the detached worktree. `spotlessApply` remains **failed**: its latest run reports seven files with max-line-length findings. Each invocation reveals the next finding per file, not necessarily the total remaining; whole-file checks found additional violations. These changes are uncommitted, uncompiled, and have not been pushed or tested by CI.

### Batch 3: local formatting and quality

- On the detached worktree based on `b43c7b5c`, `spotlessApply spotlessCheck --offline -Ptempo.formatBase=748688fa7e1043d78beabfc1919a876d6a94649c` passed. Two composables gained caller-supplied root modifiers instead of adding Detekt baseline exceptions.
- Initial `:app:compileDebugKotlin` found missing imports and a broken return introduced during formatting; these were corrected. A subsequent combined offline `qualityCheck :app:compileDebugKotlin --max-workers=2` reported `:qualityCheck` complete and Detekt 0 unbaselined findings, but timed out after ten minutes during Kotlin compilation. Compilation and JVM tests remain unverified. The formatting changes have not been committed, pushed or tested in CI.

### Batch 4: local compilation and focused tests

- On the locally modified integration tree, `:app:compileDebugKotlin --offline --max-workers=2` passed (13m 7s; dependencies and prerequisite tasks mostly up to date). Kotlin emitted warnings; this is not a clean-build, CI or device result.
- Fixed `MoodAggregationTest` to assert nullable averages are present. Fixed a cache test's `Int`/`Long` inference mismatch by making the cache's result type explicit. The first focused run failed on that test; the subsequent run of `StatsResultCacheTest`, `PendingSessionFinalizationsTest`, and `MoodAggregationTest` passed 25 JVM tests. Prerequisite tasks were largely up to date; this is not full-suite validation.
- `spotlessApply spotlessCheck` and `git diff --check` passed on the modified tree. A fresh CI run, broader tests, schema check, Android instrumentation and physical-device evidence remain outstanding.

### Batch 5: tracking safety review

- Static review found that a failed durable-queue load could allow a stale recovered session to be inserted or replace a staged event before the queue was readable. Recovery now refuses those operations until the durable queue has loaded, with failure/cancellation regression cases. `stopAutoSaveAndCheckpoint` now samples sessions under the journal mutex; a race regression was added. **IMPLEMENTED**, not yet test- or device-verified.
- Additional review hypotheses remain **PENDING**: artist ranking and overview results can straddle cache invalidation; restored metadata may not notify active dashboards; migration snapshot publication may require directory durability barriers. Reproduce against current source and tests before deciding on changes.
- Local `spotlessApply spotlessCheck` and `git diff --check` passed after the tracking changes. The next PR CI must run on their exact committed head; prior results do not validate them.

### Batch 6: CI regression and queue ordering

- [PR CI 50305523772](https://github.com/matchalattewithbanana/Tempo/actions/runs/50305523772) on `4495bec19518c412827a3a99dc17f32b1ce91379` failed the unit suite: 1,454 tests completed, one failed (`restored pending play is not overwritten by a repeated queue request`). Platform tests were skipped; CI gate failed. The fixture allowed its restored play to be processed immediately, exposing the ordering between repeated requests, the worker and failed durable checkpoints.
- Queue staging now serializes with queue processing, checks already-persisted session events, and requires an outstanding durable checkpoint before staging. Regression coverage was extended and the pending-row fixture no longer becomes immediately due. These changes add a lookup/checkpoint to the staging path and need performance as well as correctness verification. **IMPLEMENTED**, not yet tested by CI or device.
- Local `spotlessApply spotlessCheck` and `git diff --check` passed; no new local tests were run for this revision.

### Batch 7: CI gate and follow-up fixes

- [PR CI 50307302266](https://github.com/matchalattewithbanana/Tempo/actions/runs/50307302266) on `cbf789d94174e74b706eacfd50bd3cada85283af` passed its CI gate, Build/Test/Lint and API 35 platform job; CodeQL passed separately. Profile capture, dependency candidate and SBOM were skipped by their path/dispatch policy. This does not verify API 26, physical devices or subsequent commits.
- `5c20ba18`: avoid scanning the offline queue on every enqueue; track failed checkpoints and propagate cancellation, with fake-store regressions. `b01e9ef7`: invalidate caches then notify dashboard metadata observers on restore exit, with ordered success/failure/cancellation tests. Both are **IMPLEMENTED**, awaiting CI on their new head; no Android or performance claims.
- Local Spotless and `git diff --check` passed for both follow-ups. Full-suite and instrumentation testing for these commits are deferred to the PR workflow.

### Batch 8: overview and snapshot publication

- [PR CI 50314400565](https://github.com/matchalattewithbanana/Tempo/actions/runs/50314400565) passed its CI gate, Build/Test/Lint and API 35 instrumentation on `895bdf10e1398fb2c0ca86a7739e90e215f0595d`; CodeQL passed. API 26 and physical-device validation remain outstanding. The profile, dependency-candidate and SBOM jobs were skipped under workflow policy.
- Migration snapshot publication now syncs the staging directory before rename and parent directory after rename, before the marker can be committed. Injected JVM ordering/failure tests and an Android default-path smoke test were added. **IMPLEMENTED**, pending CI and device/filesystem verification. Snapshotting remains best-effort: a sync failure does not prevent Room from opening, and filesystem power-loss guarantees are not proven.
- Local Spotless and `git diff --check` passed for the snapshot follow-up; no tests have yet run for it.

### Batch 9: History archive recovery

- `perf/history-archive-refresh` / #223 at `50b099c3` overlaps the newer integration implementation and conflicts in `HistoryViewModel`; it has not been merged or closed. Its last CI 50022530290 failed formatting before Android tests.
- Added ViewModel-level scenarios for retaining and replacing loaded pages, replacement and append retry, and search/cancellation behavior on the integration implementation. A test dispatcher seam defaults to the existing IO dispatcher. Local Spotless and `git diff --check` passed; tests are pending CI on the new head. Deep-window performance and device scroll behavior remain unverified.
- [CI 50319882966](https://github.com/matchalattewithbanana/Tempo/actions/runs/50319882966) passed on `a7f0d8e59a343a032feecae8d8906425454ad807`, including Build/Test/Lint and API 35 instrumentation; this does not validate the History follow-up.

### Batch 10: History validation

- [PR CI 50324478983](https://github.com/matchalattewithbanana/Tempo/actions/runs/50324478983) passed the CI gate, Build/Test/Lint and API 35 platform tests on `38e645d0e06e47115335ce37cc338cb879fba6d8`, including the recovered History JVM test suite. Profile capture, SBOM and dependency candidate were skipped per workflow policy. API 26, physical-device scroll and large-archive performance remain unverified.
- History fixture cleanup was subsequently hardened to reset the global Main dispatcher even when setup or ViewModelStore cleanup throws. Local Spotless and `git diff --check` passed; the cleanup change requires a fresh PR run.

### Batch 11: merge review blockers

- Review of `dbe1335061e569be9a6c991feb083abf1deab74a` found that journal recovery could stop for the service lifetime after a transient durable-queue load failure. `91f2ac16` introduces bounded-delay retry and tests. **IMPLEMENTED**, awaiting exact-head CI and process-death stress.
- Review found the opt-in mixed rollup missed the displaced day on a conflicting `UPDATE OR REPLACE`; `51bcdd1b` adds a trigger and an Android regression. Old rollup installations fall back to raw reads until explicitly reseeded. **IMPLEMENTED**, awaiting CI; this candidate remains disconnected from production reads.
- **BLOCKED:** desktop unpair can leave an authenticated receiver active when deactivation fails. Pairing, watchdog, request handling and asynchronous mDNS have separate lifecycle owners; a durable fail-closed fix and failure/restart/concurrency tests are needed. A server-only latch attempt was discarded because it could strand future pairing and could not guarantee safety after process restart. Do not merge the integration PR until this is resolved or safely separated.
- Artist-ranking invalidation semantics were disputed in independent reviews: one treats the cache lookup as the linearization point, another expects invalidation to fence sorting. **PENDING** explicit contract and deterministic reproduction; do not claim either conclusion as tested.
- Local Spotless and `git diff --check` passed for the above two fixes; no Gradle tests were run for these revisions locally.

### Batch 12: desktop disconnect mitigation

- A lifecycle coordinator now serializes pairing, disconnect and restoration; disconnect attempts network cleanup even if deactivation fails and blocks in-process restoration until retry or successful new pairing. Failed rollback exposes localized cleanup-required UI rather than claiming an unpaired state. Coordinator tests passed in standalone cached Kotlin/JUnit execution (10 tests); local Spotless and diff checks passed. Exact-head Gradle/Android CI is pending.
- **BLOCKED / limitation:** the restoration guard and cleanup-required state are process-local. If durable deactivation fails, an old session can survive process death and be restored after restart. Async mDNS registration and in-flight requests also require further lifecycle/device validation. No durable revocation is claimed on storage failure; do not merge until the residual risk is resolved or explicitly accepted with owner review.
