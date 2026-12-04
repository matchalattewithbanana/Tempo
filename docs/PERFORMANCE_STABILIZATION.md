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
