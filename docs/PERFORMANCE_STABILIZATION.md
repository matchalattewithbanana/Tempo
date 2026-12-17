# Performance stabilization (December 2026)

Baseline: `c8b36e8`. Tracking issues: #85, #100–#110, #75, #76, #82, #95, #98 and #16. No build, CI, or release runs are authorized by this work.

## Repeatable measurement protocol

Use the same physical Android device, build type, refresh rate, thermal state, battery charge range, network, artwork cache and fixture seed for baseline and candidate. Record exact commit, Android version, SoC, RAM and run count. Use a profileable release-like APK for performance, not debugger-attached timings. Capture cold/warm startup, first useful Home totals, Home/Stats/History/Profile scroll and navigation, query counts and durations, allocation/GC, managed/native/graphics heap, WorkManager activity and battery/wakeups. Record p50/p95 and frame deadline misses rather than a single best sample. Capture data locally; no new telemetry.

Fixtures: 1k, 25k, 100k, 500k and 1M listening events, mixed sources, timestamp ties, aliases, collaborations, podcast/audiobook filters, imports overlapping live history, and 1k/10k pending events. Compare authoritative event counts and exact milliseconds before/after every optimization. Include 24-hour tracking and 30-minute idle, paused and screen-off scenarios; battery measurements require physical hardware and repeated comparable runs.

## Implementation sequencing

1. Manual-only Macrobenchmark/Baseline Profile infrastructure and reproducible fixture setup (#85). Do not generate profiles or execute tests before explicit authorization.
2. Cache revisions and exact incremental aggregates (#100/#101), with rebuild/rollback and parity against raw events; no destructive history migration.
3. Separate metadata updates, progressive Home, canonical pagination, bounded insights (#102–#105).
4. Profile, browsing state, widgets, startup and desktop/browser sync (#106–#110); coordinate heavy workers and imports (#85/#95).
5. Verify existing migration, shutdown and offline recovery fixes (#75/#76/#82), then record physical device results before closing issues.

## First source slice

- #105: bounded 512-row mood keyset scan and cancellation checkpoints. The source still uses independently read pages (like existing session aggregation); concurrent writes and enrichment need regression coverage. Remaining insight queries also require profiling.
- #109: defer pending crash-signature reporting to the application IO scope; serialize pending-file access with fatal recording so new signatures remain for the next process.

Android compilation, Room query verification, runtime benchmarks, CI and release are deliberately pending.

## Host-only query regression

Run `python3 tools/performance/mood_query_parity.py --events 100000` from a checkout. Repeat with 1k, 25k, 500k and 1M events as appropriate. This opt-in script extracts the original and paged SQL directly from the current DAO and compares payload multisets, timestamp tie handling, empty/boundary ranges and the 512-row page bound. Timings are host-only observations, not Android/Room benchmark results. Kotlin reducer, concurrent mutation and crash recovery still need Android regression tests.

## Incremental statistics foundation (#101)

The production filtered totals query now groups event counts and exact milliseconds by track before joining current track identities. Album eligibility is shared with the existing album ranking query. The existing history schema remains unchanged.

Run `python3 tools/performance/rollup_parity.py --events 100000` to compare the previous raw SQL, the equivalent grouped SQL, and a **host-only** dirty UTC-day/track rollup prototype. The fixture uses a simplified schema with a unique enriched-metadata row per track and a listening-event primary key. It is not a production migration or a substitute for Room integration testing.

The prototype stores derived counts and milliseconds keyed by UTC day and track ID, then reads current metadata and filters at query time. Fully covered days use the rollup; partial boundary days use raw events. Distinct artists, tracks and qualifying albums are counted only after combining the ranges, never summed across days. Dirty-day triggers mark old and new buckets on edits, deletes and inserts. A before-insert marker catches old primary-key buckets during SQLite REPLACE even when recursive triggers are off. Ignored conflicting inserts may cause a harmless extra rebuild. Rebuild and read occur transactionally.

The 100k fixture produced 360 matching comparisons across nine time ranges, four filter combinations, two implementations and five mutation stages. A single duration edit rebuilt one bucket. The initial broad-range median of five host reads was approximately 103 ms raw, 35 ms grouped, 27 ms clean rollup. These timings exclude rollup construction and are not Android speedup or battery claims.

Before activation on Android: audit actual unique constraints, restore and import paths, schema installation and recovery, database/WAL replacement, overflow and time-boundary arithmetic, trigger health, and every event mutation; bound dirty rebuild transactions and implement raw-query fallback during invalid/rebuilding state. Verify disk overhead and write amplification on 500k/1M events, sustained live tracking and import; run actual Room parity and concurrent-read/restart tests. Keep derived data disposable and do not remove raw history. Do not enable the rollup until that gate is satisfied.

A second run at 500,000 events also passed all 360 comparisons, with one dirty bucket rebuilt after a single edit. Broad-range host medians: approximately 523 ms raw, 174 ms grouped, 40 ms clean rollup. The rollup script's Git blob (`aac83b71d999e36222b486f771d95ba4a3d5609d`) was verified against the executed local file. Both runs used an in-memory SQLite fixture, not a production device or database.

## December 5: artwork, import and synchronization source pass

- Artwork: subscribe directly to Coil's state flow, process bitmap copies/palettes on Dispatchers.Default, reject callbacks for different image data, use semantic theme colors for shared placeholders/loading, and compute hero-rank contrast against its actual surface. No rendered contrast, allocation or frame measurements yet.
- Spotify recent history: retain parsed epoch timestamps, sort by numeric timestamp rather than repeatedly parsing ISO text, coalesce intermediate progress callbacks to one per 16 items (plus first/final), and publish final progress after flushing. Cursor and authority-ranked reconciliation policy remain unchanged. Existing API records still do not invent listening duration.
- Restore: final artwork reconciliation uses track/metadata reads in bounded 400-ID groups within the existing atomic restore transaction, writing only changed artwork. Entity matching, backup validation, rollback and event replay are unchanged. For 10k mapped track IDs the final pass has at most 50 batch read calls rather than up to 20k single-row read calls, excluding changed artwork writes. This is a source-derived query-count estimate, not a measured speedup.
- Desktop ingestion: bounded request-local 256-entry exact title/artist memo avoids repeat resolution/enrichment preparation; per-play reconciliation, verified duration, token rotation and partial-failure acknowledgement remain. Concurrent renames/deletes and mixed-provider identity races still require integration tests.
- Browser: five request paths clear timeout handles in finally; request deadline covers consumption of response bodies as well as receipt of headers. Existing retry, permissions and auth policy remain; dist bundles were not rebuilt.

Profiling and verification still required: repeat imports with overlapping sources, large restore archives with mixed metadata/manual artwork, foreground tracking during restore/enrichment/sync, browser timeout/replay and token rotation, managed/native bitmap heap and stale-art callback tests. No Android or browser build, CI, publication or version changes.

## December 5: gamification and worker coordination

- Gamification: full-refresh callers now defer the separate challenge-triggered XP recomputation to the immediately following full pass. Standalone daily challenge refresh still recomputes on change. Completed challenge XP is summed in SQL, and XP read/compute/write is transactional to protect against concurrent banking. Pruning initializes a missing level row before banking completed rewards. Badge evaluation and deterministic XP formulas are unchanged; the existing revision guard may still require a subsequent pass after changed badge output. Transaction duration and write contention require device measurements.
- Challenge scheduling: three cancellation paths rethrow cancellation; cached scheduling timestamps from the future are rejected. The worker persists only its two scheduling fields instead of replacing a stale whole preferences row.
- Enrichment: a process-local gate shared by EnrichmentWorker instances serializes same-track requests with 64 bounded lock stripes and limits active per-track enrichment chains to two. Waiters for a track do not occupy network permits. Explicit retries still re-read metadata and execute; they are not silently discarded. Other worker classes and cross-process execution are not covered. Stripe collisions may serialize unrelated tracks; the limits are conservative, not calibrated.
- Verification: two coroutine gate tests and two Room integration tests were added. No Android build, CI, extension build or tests were run. Pending: physical battery/thermal profiling, gate fairness and queue latency, simultaneous imports/restore/live writes, XP/badge convergence, and durable statistics rollup integration.

## December 5: Room rollup integration candidate and comparison query

The actual schema-58 listening event entity has a primary-key REPLACE path, non-unique fingerprint index, indexed timestamps and track cascade deletion. Enriched metadata has a unique track association. `ListeningTotalsRollup` is an opt-in Android-side candidate, **not connected to production DI, startup, stats reads or workers**. Its explicitly invoked reset seeds dirty UTC-day buckets and installs old/new-day triggers, including a BEFORE INSERT marker for replaced primary keys. Each rebuild handles at most four days by default (maximum 32); the whole day is processed transactionally. Reads combine clean full days and raw edge events, use the current track/album/content classification, and fall back to the authoritative DAO for missing infrastructure, dirty interior days or unsupported/extreme ranges. No schema-version change or automatic creation.

The Room integration fixture exercises initial fallback, bounded rebuild, exact milliseconds, negative/boundary timestamps, REPLACE across days, current metadata filters, clearing history and missing-trigger fallback. It has not been executed. Existing host prototype parity results are not Android certification. Before enabling: measure initialization/one-day transaction cost, bound or reject pathological timestamps, verify trigger definitions and recovery/reset after external database replacement, account for all mutation and migration paths, measure write amplification/space, test restore and concurrent writes, and verify Room compilation and parity on device. The candidate currently uses write transactions even for read consistency; read contention must be resolved before UI integration. Dirty backlogs use the entire raw query rather than mix dirty buckets into clean rollups.

Production period comparison now computes play count and exact milliseconds together for each of two indexed ranges within a single DAO statement, replacing four independent reads. A host SQLite check of the same SQL with 100,000 synthetic events passed 104/104 comparisons against the previous four independent aggregates; the query plan used two covering-index range searches. This is host query parity, not an Android benchmark. Room integration assertions were added but not run. No builds, CI or releases.

## December 5: recovery and rollup contention follow-up

- Rollup candidate now releases the Room writer between individual day rebuilds, skips unrepresentable extreme timestamp buckets, and selects clean rollups or authoritative raw rows inside one SQL snapshot rather than holding a write transaction for reads. Missing tables/triggers use the raw DAO. Same-name trigger corruption or external database swaps still require reset/validation; a busy day can still be expensive. Candidate remains opt-in and disconnected from production.
- Shutdown: final queue checkpoint now propagates failures, stops the background retry loop before final reconciliation, and rejects a nonempty pending queue without durable storage. Final session track-resolution failures propagate rather than clearing the recovery journal; cancellation is preserved in dedup and fallback paths. Offline quarantine deletes only the exact corrupt payload observed, not a concurrently replaced valid row. The asynchronous shutdown still cannot guarantee survival of a kill before the final checkpoint; existing startup recovery and per-session journal ownership need device stress tests.
- Migration snapshot: target version now follows AppDatabase.VERSION instead of the old 55 marker. A checkpointed current-version header skips an unnecessary copy; nonempty WAL/journal is treated conservatively. Verify file inventory (size/mtime) before and after copying and serialize attempts in-process. Raw file copies are not guaranteed atomic against external writers; the existing first-open boundary remains required. No database schema change.
- Tests: expanded Room rollup fixture for extreme timestamps and added migration header/sidecar tests and shutdown missing-durable-store test. These Android/JVM tests have not been run. No build, CI, release or version bump.

Host follow-up: executed equivalent snapshot-gated SQL on SQLite 3.46.1 with 100,000 synthetic initial events, seven ranges, four filter combinations and five mutation/check stages. All 140/140 results matched the grouped raw query (76 raw-branch and 64 rollup-branch comparisons). Included cross-day REPLACE, timestamp/duration edits, cascade deletion, content-type changes and a removed trigger. This is standalone SQL parity, not Room execution, concurrent-device validation or a measured speedup.

## December 5: repeatable period-query benchmark

`python3 tools/performance/period_benchmark.py` extracts the production getPeriodTotals statement and verifies it against the previous four count/sum reads on deterministic synthetic listening events. JSONL output includes SQLite version, fixture seed, per-size parity checks, median query latency and query plan. No Gradle or device required. Host run against the source SQL excerpt, SQLite 3.46.1, five alternating repetitions, full-year plus quarter ranges:

| Events | Old median ms | New median ms | Parity |
|---:|---:|---:|---:|
| 1,000 | 0.123 | 0.304 | 30/30 |
| 25,000 | 3.024 | 2.470 | 30/30 |
| 100,000 | 12.606 | 9.577 | 30/30 |
| 500,000 | 60.938 | 45.569 | 30/30 |
| 1,000,000 | 122.217 | 92.795 | 30/30 |

150/150 comparisons passed. Two covering-index range searches at every fixture size. Tiny-library timing was worse, by 0.181 ms on this run; 1M fixture median was approximately 24% lower. In-memory host SQLite, simplified fixture schema, no Android IPC/Room, storage, cold start, frame timing or battery measurements. These numbers are a reproducible baseline, not release acceptance thresholds or a device speed claim.

Cache flight invalidation now wakes retired waiters and retries producers whose computation was invalidated before publication. Publication is linearized under the monitor; no query or coroutine completion runs inside it. Two coroutine tests added and the old producer expectation updated; tests not executed. Continuous mutation can cause repeated computations; measure this under imports and consider generation-specific retry policy before broadening refresh frequency.

Content-filter changes now retire the preference memo immediately and invalidate only the conservative metadata-dependent family set, leaving audited raw temporal families intact. The memo uses the generation-safe single-flight cache and monotonic TTL instead of separately published volatile value/timestamp fields. History writes still use the 120ms debounce and full results invalidation: a table-level Room observation cannot establish safe old/new date bounds. Observer errors invalidate both caches. No claim of date-specific mutation invalidation; a durable change feed or equivalent authoritative mutation coverage is still required. A policy regression test was added, not executed.

## December 5: artist artwork separation and nested cache retention

Canonical artist rankings no longer retain image URLs. Requested pages and search results batch-load current artist entities in groups of 400 and retain the verified DB-only artwork fallback; fallback concurrency is capped at four per page. Confirmed image-only invalidation preserves canonical rankings. General metadata invalidation still retires the rankings because identity, aliases and country can change. Existing artist ordering, totals and page size semantics remain. Regression coverage extends the 130-artist fixture to change artwork without repeating the raw ranking query. Other screen results still embed artwork; Home and Stats metadata observers may still reload broader sections. No claim of complete independent artwork rendering.

Cache retention estimates now include nested artist genre/mood/song/album lists and album track lists, using saturating Long arithmetic. The budget remains row-equivalent, not byte-accurate, and does not account for all string lengths or shared object graphs. Added a weight regression test. All new Android/JVM tests are unexecuted. Page metadata reads add a batch lookup even on numerical-cache hits; profile the net effect on large rankings and repeated scrolling. No build, CI, release or version change.

## Follow-up: reproducible paired benchmark analysis

The period benchmark now retains each old/new repetition in JSONL, in addition to medians and query plans. Optional R report summarizes median latency, percentage change, paired median difference and IQR, and number of improved repetitions. Run from repository root:

```sh
python3 tools/performance/period_benchmark.py --repeats 20 > period.jsonl
Rscript tools/performance/report_period.R period.jsonl period.csv
```

Install jsonlite in an existing R environment first. Older JSONL reports have only medians and cannot support paired analysis; the script rejects missing samples. These repeated host measurements are descriptive, not independent device samples or confidence intervals for Android performance. R runtime unavailable in the editing environment; report script unexecuted. No Gradle or Android dependency added.

## Spotify cursor ownership follow-up

Recent-history polling now reads cursor and enablement inside the same service mutex as manual import. Cursor updates are narrow Room writes with a null-safe expected-cursor comparison, rather than whole-row preference replacement. An observed newer cursor is never regressed; a changed/reset cursor rejects the old import acknowledgement. Mixed malformed pages retain valid items without advancing, partial write failures are not hidden by incomplete-window handling, and newCursor is only returned after a successful persisted update. A failed cursor save preserves imported event counts and surfaces a retryable error. No changes to Spotify's overlap, reconciliation, API request limits or actual duration inference. Account-generation fencing across a disconnect/reconnect with an unchanged cursor and other full-row preference writers remain open risks. New Room persistence fixture unexecuted; no Android build, CI or release.

## Follow-up: mixed clean/dirty-day aggregate reads

The opt-in ListeningTotalsRollup candidate now combines clean full-day rollup rows, indexed raw-event scans for dirty full days, and raw boundary fragments in one SQL snapshot. Dirty rollup rows are excluded rather than double-counted. More than 32 dirty interior days, no usable clean rows during a dirty read, or missing triggers select the authoritative full-range branch. The 32-day threshold is conservative and uncalibrated. The candidate remains disconnected from production.

A reconstructed host SQL fixture (SQLite 3.46.1, 100,000 initial synthetic events) passed 144/144 grouped-raw parity comparisons over six ranges, four filter combinations and six stages: initially dirty, partly rebuilt, fully rebuilt, cross-day update/REPLACE/delete, changed content classification, and missing trigger. 48 reads selected the full raw branch and 96 selected the rollup route (including mixed reads). The query plan showed indexed timestamp range searches. No elapsed-time benchmark, production schema execution or Android validation was performed. The Room fixture now also covers the large dirty-backlog fallback. Its tests remain unrun. Existing activation gates remain in force.
