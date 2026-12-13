# Tempo Performance Audit — Findings & Fix Tracker

Audit of the Tempo Android app (Kotlin/Compose/Room), ~159K LOC across 463 source files.

## Search compatibility and release optimization — follow-up

Track, artist and album merge dialogs now debounce eligible queries for
200 ms, cancel obsolete requests and cancel dialog-only lookup work on
disposal. Cancellation is not a merge failure. Confirmed merge operations
remain separate. Three ViewModel regression tests are committed but not run.

### Grouped archive history in the main History screen

Grouped archive cards now show the count and latest timestamp of
readable plays within the selected date range, not lifetime totals.
Overlapping archive rows with no actual matching plays are omitted.
The main History screen has independent 50-group pagination, retry
and loading state in both unified and separated modes; live history
no longer waits for archive decoding. A stable initial range start
and maximum row ID are retained between page requests. The header
distinguishes loaded matching tracks from the library-wide archive size.

The grouped selector scans keyset pages of 128 candidates ordered
by stored last-scrobble timestamp and ID, retaining the best 51
groups for a 50-result page. It stops early when remaining canonical
rows cannot beat the lowest retained timestamp. A standalone Kotlin
harness using the committed selector and minimal DAO/entity stubs
passed four fixed checks, 200 independent full-window comparisons
and 4,194 page assertions. SQLite keyset pagination matched a
full-query reference in 48 scenarios over 3,000 synthetic rows.
Repository JVM and Room integration tests are committed, not executed.

Limitations: early stopping and candidate filtering rely on accurate
stored first/last bounds; unreadable rows are omitted, not repaired.
Later pages rescan newer candidates, so deep-page costs can grow.
The high-water ID is not a transactional snapshot of row edits.
Pull-to-refresh resets the archive page window. Existing archive
availability still depends on Last.fm import detection, and archive
records lack the content classifications of live listening rows.
Android compilation, UI and runtime performance are unverified.

### Per-play archive history correctness

The Last.fm per-play timeline no longer selects an arbitrary number
of archive rows by lifetime play count before expanding timestamps.
It scans overlapping candidates by primary-key pages of 128 and
retains only the requested newest plays in a bounded heap. Equal
timestamps use descending archive ID as a deterministic tie-breaker.
History search matches title, artist or album using the existing
SQLite LIKE semantics; artist-specific history matches the exact
raw artist name with SQLite NOCASE, not a substring. Existing
compressed rows are not rewritten. Cancellation is checked between
pages and rows, and decoding runs on IO.

Standalone Kotlin selection tests using minimal entity/service stubs
matched full expansion and sorting in 1,000 randomized cases.
A synthetic 3,000-row SQLite fixture matched the candidate query
reference in 72 paginated searches, date ranges and artist filters.
The Android build and repository JUnit tests have not run. The
scan uses a starting maximum row ID rather than an isolated snapshot.
It may still scan the entire matching archive and materializes one
decoded timestamp list per row. Stored date bounds must be accurate
to select the correct candidate rows. The main History screen uses
a separate grouped-record query and is unchanged.

### Archive promotion and bounded play counting

Archive timestamp encoding retains the legacy big-endian wire format,
but allocates the output buffer once and rejects descending or
unrepresentable deltas. Decoding rejects nonpositive counts and
arithmetic overflow without inventing plays. Legacy trailing bytes
remain accepted. Standalone Kotlin checks passed 2,000 randomized
wire-compatibility comparisons, 2,000 decoding comparisons and
12 edge cases.

Promotion now refuses unreadable timestamps and transfers events and
removes the unchanged archive row in one Room transaction. Merge
rejects unreadable incoming or existing timestamp data rather than
overwriting it with a subset. Track resolution still precedes the
transfer transaction. Corrupt rows remain available for recovery;
there is no automatic repair, and raw backup SKIP inserts have not
been changed.

Archive play counting no longer stops after 10,000 tracks. It reads
only IDs and timestamp blobs in primary-key pages of 256, with a
starting high-water ID, checked addition and cancellation checks.
The scan is not transactionally isolated from concurrent edits.
Unreadable blobs still contribute zero and stored date bounds are
used to select candidates. Archive history lists retain their
existing candidate limits; this change is only for play counts.
The Room regression suite has not been executed.

### Album statistics and archive value consistency

Explicit nonblank album membership now takes precedence over the
provider's single-release classification in filtered ranking pages,
ranked searches, filtered album counts, overview totals and the legacy
unfiltered top-album query. The two-distinct-played-track requirement
and podcast/audiobook filters are unchanged. A standalone SQLite
fixture compared ranking aggregates and overview totals to an
independent event-level reference: 128 assertions over 64 combinations
of manual flags, content filters and date ranges passed. Room and JDBC
regressions are updated but not executed.

ScrobbleArchive equality and hashing now include all persisted fields
while retaining byte-content equality for compressed timestamps.
Metadata-only changes can no longer compare equal solely because the
track hash and timestamps are unchanged. No stored archive data is
rewritten. The archive has no stable Track foreign key, and its
artist/title hash can represent more than one recording; blindly
propagating manual album edits by that hash could corrupt history.
An explicit recording-identity mapping is needed before historical
membership can safely follow these edits. The regression tests are
committed but have not run.

### Persistent manual album membership

The pending, not-yet-exported schema 59 now includes
`tracks.album_manually_set INTEGER NOT NULL DEFAULT 0`. Its 58-to-59
migration checks for the column before adding it. Existing membership is
unchanged and older rows default to automatic management; past intentional
removals cannot be inferred. Do not install this schema over an earlier
unreleased schema-59 build: it would need a new versioned migration. The
release gate still requires the compiler-generated 59.json.

Manual assignment/removal and explicit album rename/merge lock the membership.
TrackResolver gap-fill, MusicBrainz recording writes, and general TrackDao
full-row updates respect the current locked value, including null. The
full-row guard rereads the current track in a transaction, adding a read to
that path. Duplicate-track merge prefers the surviving target's manual
decision, otherwise transfers the source's decision. Backup restoration
preserves existing local choices and transfers an incoming manual decision
when no local decision exists. The additive Boolean is included in Track
serialization; missing fields default to false. Older upstream versions
may ignore the protection flag; compatibility has not been device-tested.

Song details exposes a confirmed reset for locked tracks. Reset unlocks
the current value without changing it or triggering a network request;
future automatic gap-fill can populate an absent album. It is not an
immediate provider metadata lookup.

Fifteen standalone SQLite assertions on a synthetic schema passed
(column migration/re-entry, artist-scoped removal/assignment, MusicBrainz
guard, rename, reset, unrelated rows and integrity). Added Room integration
and backup-codec regression coverage; these tests are unexecuted. This
change protects live track membership, not every enriched display field
or compressed historical archive record. Audit remaining writers and
archive/display semantics before claiming comprehensive manual metadata
protection. No Android compilation, workflow or release was initiated.

### Transactional track metadata backfill

TrackResolver now passes a gap-fill patch to TrackRepository rather than
updating a stale full Track row. The DAO rereads the current row inside
one transaction, checks provider identity compatibility and writes only
provider IDs, album and duration when the current values need filling.
The database uniqueness constraints reject IDs owned by another track;
the transaction fails rather than silently associating the recording
with a conflicting row. The result is based on the current persisted
row, and artwork still uses the guarded artwork writer.

Valid incoming IDs repair legacy null, empty or whitespace-only IDs
on matched rows. No global cleanup or schema bump is required. Existing
nonblank IDs are not changed. Album/duration candidates are omitted if
the initial lookup already had those fields, so concurrent removal is
not undone by that patch. An album explicitly removed before the initial
lookup is indistinguishable from a never-populated null album; a durable
manual-removal override would require a separate design. Other automatic
metadata writers have not been audited by this change.

Standalone Kotlin tests using the patch implementation and a minimal
Track fixture passed 46,656 provider combinations and two gap-fill
assertions. The targeted SQL update and two uniqueness rollback checks
passed in local SQLite. These are not Android/Room tests. Added resolver
regressions and an in-memory Room integration test for manual field
preservation, legacy blank IDs, idempotence and provider conflicts.
The Android tests are committed but not run.

### Import identity and on-demand diagnostics

TrackResolver now normalizes blank Spotify, MusicBrainz and YouTube IDs
to null before any lookup, insert, retry or metadata backfill. It does
not trim or change nonblank identifiers or rewrite existing database
rows. The normalization function passed 1,000 standalone Kotlin
combinations, including Unicode whitespace and mixed valid/missing IDs.
Three repository regression tests are committed but not run.

Opening Data & diagnostics now checks recovery availability without
building the full library report. Expanding the report triggers collection.
Worker state lookups use cancellable WorkManager flows, run concurrently,
and time out individually after three seconds instead of blocking on
seven sequential Future.get calls. Cancellation is checked before
publishing a report. Android compilation, runtime timings and UI behavior
remain to be validated. Legacy blank IDs and concurrent full-row metadata
backfill require separate review.

### Cross-instance tracking persistence and corrupt journal handling

The service now acquires a process-local persistence handoff ticket when
initializing tracking components. A replacement service's journal and
offline queue restoration await the prior ticket on IO. Teardown releases
the ticket after cancelled service callbacks and tracking manager work have
finished, including on timeout or failure. An abandoned intermediate ticket
cannot bypass its predecessor. The main lifecycle thread does not await the
handoff. The standalone Kotlin coroutine test passed initial acquisition,
successor waiting, an abandoned intermediate run, and 100 repeated handoffs.

Unreadable session JSON (including null journals or null elements) is saved
verbatim under a quarantine preference key and removed from the active slot
in the same checked commit. Preference read and quarantine write failures
propagate rather than being interpreted as empty history. The quarantine
is not an automatic recovery mechanism; no raw payload is logged. Android
integration coverage is committed but has not run.

Limitations: the handoff is process-local and assumes the normal
NotificationListenerService destruction lifecycle; it is not a cross-process
lock. A blocked predecessor IO operation can delay successor persistence,
and a process kill during the handoff can still lose uncheckpointed progress.
Malformed journal retention is now explicitly user-controlled through
Settings > Data & diagnostics. The diagnostic report exposes only a count.
A separate, confirmed document-picker export writes a versioned JSON
envelope containing the original payloads as escaped strings, including
invalid JSON. It may contain private listening history; no automatic
sharing or upload is performed. Explicit confirmed discard removes only
quarantine keys, not active sessions, saved history or pending offline plays.
The quarantine is not a backup-import format and has no automatic expiry
or repair. Tests cover raw payload round-trip and preservation of the
active journal and service marker during export/discard, but have not run.
No Android compile, emulator or real-device tests ran.

### Playback recovery reliability follow-up

Startup recovery and live checkpoints previously used the same persisted
session slot without a shared initialization/retirement boundary. A live
checkpoint could replace previous-run records before recovery loaded them;
recovery completion could also erase current-run records. The journal now
initializes under its checkpoint mutex, retains pending recovery alongside
the latest live snapshot, and retires pending recovery only after the
replacement checkpoint succeeds. Recovered events use immediate persistence
rather than treating queue acceptance as a durable acknowledgement. Failed
service marker commits propagate instead of silently reporting success.

A shutdown that flushes live events but has unfinished recovery leaves the
old recovery records and active marker intact. Four JVM regression cases
are committed. A standalone Kotlin harness using the journal implementation
with in-memory storage, a minimal playback-state fixture and Android
Context/Log stubs passed four scenarios. It is not a Room or SharedPreferences
integration test. Actual Android process-death recovery, overlapping service
instances during rapid restart, storage failures and malformed persisted
session JSON still require validation. No change to the duration accounting
algorithm was made.

### Release readiness and artwork sizing follow-up

Manual validation now retains Room compiler exports as artifacts; publication
requires the current generated schema to be byte-identical to HEAD and the
schema directory to be unchanged. Seven Python guard tests passed in temporary
Git repositories. The manual CI platform matrix now includes API 26 and 35;
neither emulator job has been run. On the next authorized validation, retrieve
and review the actual 59.json, commit it, and rerun migration checks before
publication. An artifact can contain only older schemas if compilation failed
before the new export was produced.

The current GitHub release workflows still assemble and publish debug APKs.
Those builds disable R8; the optional Compose keep-rule experiment applies to
the minified release build type only. Do not infer published APK size savings
or ART profile improvements from that experiment. Moving distribution to a
minified variant requires explicit signing compatibility and device testing.

Both metadata artwork downsampling and local artwork persistence now share
integer dimension calculations, with a 512-pixel cap, no upscaling and a
minimum of one pixel per side. Eight fixed cases and 10,000 randomized sizing
checks passed in a standalone Kotlin run. Actual Android bitmap allocation,
scaling and compression still require device tests.

### Search correctness and index lifecycle follow-up

Ranking search now uses the exact trimmed query as its cache identity.
SQLite LIKE does not apply Kotlin's Unicode case folding, so folding the
key previously conflated distinct SQL results such as É and é.

The initial trigram trial also missed matches after an embedded NUL in
stored text (even for a NUL-free ASCII query). A separate lifecycle
experiment, `python3 scripts/audit_hybrid_search_lifecycle.py`, places
affected rows in a small auxiliary candidate table and applies the
original predicate to both indexed and overflow candidates. The
single-connection fixture on SQLite 3.46.1 passed 480 result comparisons
across initialization, inserts, title/artist updates, ID changes, deletion,
provider-unique REPLACE, an uncommitted update and rollback. Each stage
also compares the complete sets of indexed and overflow row IDs. The
fixture includes more than 50 matches to exercise ordering and limits.

REPLACE depends on recursive_triggers being enabled on the writer
connection. This is not established for all Android Room writers.
Production deployment still requires transaction and connection-lifecycle
verification, feature detection, selective routing and safe rebuilds.
No virtual table or trigger is installed in the application.

### Combined library search and hybrid FTS trial

The repository now requests both 50-result candidate groups in a single Room
query, preserving title-first order and fetching each deduplicated track once.
A 100,000-row synthetic SQLite fixture matched all 22 old/new result comparisons.
Median SQL times were roughly unchanged (the benefit is one fewer DAO call and
one result materialization); an initial NOT IN variant repeated the title scan
and was rejected. Android integration coverage is committed but unexecuted.

An independent disposable FTS5 prototype indexes SQLite LOWER(title/artist)
using the case-sensitive trigram tokenizer, accepts only ASCII queries with
at least three characters and no embedded NUL, post-filters candidates using
the original INSTR predicate, and falls back for unsupported queries or engines.
Run `python3 scripts/audit_hybrid_search.py`. On SQLite 3.46.1, a 100,000-track
fixture passed 104 comparisons (52 hybrid/eligible or fallback and 52 forced
fallback). Index build took 337.51 ms. Seven-run median title lookup times:

| Query | Scan (ms) | Hybrid (ms) |
| --- | ---: | ---: |
| Radio | 11.017 | 5.340 |
| head | 11.326 | 5.264 |
| missing | 22.393 | 0.056 |
| a_b | 15.146 | 4.481 |
| 100%_Real | 0.062 | 8.651 |
| Beyonce | 3.806 | 9.274 |

The hybrid is not universally faster: the sorted scan can stop as soon as
50 early matches are found, while the candidate path sorts all matches.
This prototype is deliberately not connected to the app or a user database.
Before adopting it, design selective routing and transactionally consistent
index maintenance (including imports, track edits, deletion, restore and
migration), verify older SQLite fallback and benchmark disk/battery costs.
Do not deploy a persistent virtual table before those checks.

### Full-text search compatibility

The current track search uses literal, ASCII-case-insensitive substring
matching with INSTR(LOWER(...), LOWER(...)). Token matching cannot replace
it transparently. A SQLite 3.46.1 fixture with 11 titles and 12 queries
showed that FTS4 unicode61 misses interior fragments (head in Radiohead),
matches a_b against a b, and matches accent variants that the current
query keeps distinct. FTS5 trigram matched longer fragments but missed
one- and two-character inputs. Reproduce with
`python3 scripts/audit_search_compatibility.py`.

Keep the existing SQL as the correctness baseline. A future optional
trigram accelerator requires runtime SQLite feature detection, safe
candidate generation, post-filtering with the original predicate,
short-query fallback, and a reliable rebuild/update lifecycle.
No virtual table or schema change is included in this follow-up.

### R8 release gate

The current app rules keep whole Compose, Hilt, Room, service, worker,
widget, networking and serialization packages. Broad keep rules can
block shrinking and optimization, but removing them without a minified
runtime test risks release-only crashes. Use the next authorized build
to record APK/DEX sizes, mapping, configuration, seeds and usage reports.
Narrow one keep-rule family at a time and compare against the same build
variant. Smoke-test cold launch, tracking/recovery, imports, backup/restore,
Google authentication, QR pairing, widgets and background workers.
Preserve serialization and reflective entry points until their narrower
rules are verified. The default release configuration still retains every existing keep directive.
The five broad Compose package keeps have been separated into
`app/proguard-compose-compat.pro`, with an explicit local Gradle experiment
`-Ptempo.r8NarrowComposeKeep=true` that omits only those five rules.
The default is false. Annotation, ViewModel and reflective entry-point rules
remain in both modes. This is not a recommended release flag until the
experiment passes minified device smoke tests.

When a local build is authorized, archive the baseline APK and
`app/build/outputs/mapping/release/` before building the candidate with
the property above. Compare the exact same version/signing configuration,
then test all major navigation and appearance paths on a real device.
Do not publish an experimental APK or overwrite the baseline mapping.
Neither configuration has been built during this phase.

## Schema 59 consolidation — implementation status

Commit `7c92a20` adds the forward-only 58 → 59 migration, removes three
non-unique listening-event index declarations and temporarily drops the
runtime-only NOCASE title index before Room validates the migrated schema.
The existing onOpen callback reinstates the optional title index.

The four DROP INDEX statements were exercised locally with schema-58
tracks/listening_events definitions, 10,000 fixture plays, both optional-index
states and repeated execution. All rows, foreign keys, integrity checks,
track-delete cascades and restored title lookup checks passed. The Kotlin
migration test and full historical schema upgrade suite have not been run.

**Release gate:** Generate and commit Room's actual 59.json during the next
authorized Android compilation; run the full migration suite and device
upgrade checks. Do not hand-edit the exported identity hash or claim that
SQLite-only verification establishes Room compiler compatibility. Database
version 59 is implemented in source, not applied to any user database.

## Index consolidation and maintenance follow-up — 12 December 2026

Schema 58 declares ten listening-event indexes. Three nonunique indexes are
strict column prefixes of other declared indexes:

| Candidate for removal | Existing covering prefix |
| --- | --- |
| `index_listening_events_track_id` | `index_listening_events_track_id_timestamp` |
| `index_listening_events_source` | `index_listening_events_source_timestamp` |
| `index_listening_events_timestamp_track_id` | `index_listening_events_stats` |

The shorter indexes may still be cheaper to scan, so prefix coverage alone
is not sufficient justification for removal. A deterministic synthetic fixture
of 100,000 events and 5,000 possible track IDs, using SQLite 3.46.1, compared
all ten index definitions with a seven-index variant. Eight representative
queries returned identical results. Track history and source/time lookups
retained their existing index access paths; simple track/source counts and
chronological pages used the longer alternatives. Chronological pages still
needed a partial sort for the ID tiebreaker. One insertion run measured
1,128.28 ms versus 827.78 ms, and allocated pages fell from 5,395 to 4,180
(about 27% less insertion time and 23% fewer pages). These are in-memory,
simplified-schema results, not Android measurements.

Reproduce with `python3 scripts/audit_listening_indexes.py` (standard library
only; timings vary). No index has been dropped. Before a schema change,
compare the complete DAO workload, especially rare skip/replay predicates,
history paging, and all-time counts. Keep session and fingerprint lookups.
Run migration validation against exported schema 58 and a freshly created
database, and measure read/write latency and WAL traffic on Android. Avoid
runtime DROP INDEX on Room-declared indexes. The existing manually created
NOCASE title index also needs explicit migration compatibility checks;
do not multiply undeclared collation indexes as an interim workaround.

Database size diagnostics now read physical WAL allocation without executing
a checkpoint. Physical bytes include reusable frames and are not equivalent
to the pending checkpoint backlog. Automatic SQLite checkpointing and
explicit maintenance remain enabled; routine optimization no longer requests
a checkpoint just because retained WAL capacity is large. Explicit checkpoint
pragmas are consumed through query cursors. No listening records are removed
by these changes. Android integration validation remains pending.

## Source reliability follow-up — 22 November 2026

The following changes were committed with `[skip ci]` and are **source-reviewed but not yet
Android-compiled or device-validated**. They must not be treated as release verification.

- **Service teardown (#76):** `MusicTrackingService.onDestroy()` no longer uses
  `runBlocking`. Active sessions use `ActiveSessionJournal` for immediate/periodic durable
  checkpoints and unclean-run markers; the final bounded drain runs on a teardown IO scope.
- **Startup I/O (#75):** Room's migration safety snapshot remains lazy and executes on the thread
  that first opens Room. Current application/service first-use paths are IO-owned, and session
  marker reads/commits were removed from synchronous service initialization. Large-upgrade
  StrictMode/startup tracing is still required.
- **Offline recovery (#82):** the pending-event queue is row-oriented SQLite with incremental
  writes and corruption quarantine rather than whole-queue JSON rewrites. Large 1k/10k recovery
  benchmarks remain outstanding.
- **Home:** database fan-out/concurrency pacing moved to `HomeDashboardLoader`; pure calendar
  shaping moved to `HomeChartProcessor`. `HomeViewModel` no longer owns the Room semaphore or
  the query graph.
- **Restore:** unbounded backup rows are decoded once into a disposable SQLite
  `RestoreStagingStore`; the main Room transaction replays typed staged rows rather than parsing
  JSONL while holding the write transaction. The staging DB commits every 5,000 rows to bound its
  own rollback-journal growth.
- **Settings:** runtime permission/heartbeat/battery/OEM/Spotify polling moved below Compose into
  `SettingsViewModel`.

New unit/instrumented tests were added for chart shaping, Settings section ownership, typed restore
staging and pure listening-event reconciliation plans. They are intentionally unexecuted until the
next authorized validation run.

## Later performance work — 18 November 2026

The verification statement immediately below describes the earlier audit entries.
The following later changes were committed separately and still require device
validation. Android debug compilation, assembly, lint and the unit suite passed
on 18 November 2026 with the local XP query and test-fixture fixes in this change.

| Issues | Commit | Change and remaining work |
| --- | --- | --- |
| #77, #78 | `04aaaab` | Session aggregation reads 512-point pages; screen refresh producers follow destination visibility. Verify session results and navigation/background behavior on Android. |
| #79, #80 | `9fe8cc5` | Home and Spotlight use a debounced data-change signal; periodic stats warming is retired. Verify invalidation, query counts and cancellation of previously scheduled work. |
| #81, #82 | `9fe8cc5`, `d44e113`, `5d173cd` | Gamification refreshes use durable freshness tracking. Offline plays use incremental staging and checkpoints; startup still loads pending rows into memory. |
| #83 | `3706768` | Browser sync drains bounded pages with page-level acknowledgement. A 100,000-row Chromium IndexedDB fixture resumed after closing the page, capped pages at 50 records and retained a late arrival. Extension service-worker lifecycle and memory profiling remain open. |
| #84 | `89256bd` | Single-track enrichment avoids global artist repair; background repair has bounded passes. Verify latency, import contention and restart on Android. |

New offline plays now stage one row in a separate SQLite queue (#82). A
transaction imports the legacy queue and records the migration, so an
interrupted preference cleanup cannot replay already acknowledged rows.
Checkpoints write only changed or removed rows, and retry selection retains at
most 100 candidates. Service startup still loads the pending rows into memory.

Data & diagnostics shows when unreadable offline records are quarantined
(#87). The share preview contains only a recovery status. Discard requires
confirmation and leaves queued and saved plays available.

Full gamification refreshes use a durable SQLite revision and a date, zone
and app version key (#81). The revision changes with listening history,
artist links, enrichment, challenges, levels and badges. A refresh only
records freshness if those inputs stay stable throughout the calculation.

The closed implementation tickets retain their manual verification notes.

These closed UI issues still have manual verification pending.

| Issues | Commit | Remaining verification |
| --- | --- | --- |
| #61 | `a1e69e8` | Exercise shared dialogs with an IME, large text, long translations and TalkBack. |
| #62 | `2bb3567` | Review scanner and error states across themes and large text. |
| #64, #65 | `1ed2f43` | Verify Android trend controls with accessibility services and the extension popup with keyboard and a screen reader. |
| #66 | `f78af56` | Verify Spotlight interruption, sharing and audio focus on a device. |
| #69 | `1cddbd7` | Review rendered Profile contrast and share previews across appearance presets. |
| #70, #71 | `7336103` | Verify modal focus and Back behavior and injected Profile failure recovery on Android. |
| #72 | `35dac21` | Verify countdown updates and resume behavior on a device. |

The broader plans in #5, #16, #28, #68, #74, #85 and #90 still include
unfinished implementation or validation. #7 still needs its phone-side
WebSocket counterpart. Issues #75, #76, #87 and #89 remain open.

Room's first database open now runs the pre-migration file snapshot before
SQLite touches the database (#75). Constructing the database and DAOs during
dependency injection no longer copies the files. A large upgrade on a device
is still needed to measure startup and verify recovery ordering.

The manual extension validation workflow now builds both browser packages
before running smoke checks (#16). Screenshot comparisons and rendered review
remain outstanding. GitHub builds now direct issue reports to this fork and
reserve Play review actions for builds explicitly configured for Play (#88).
Device verification of the feedback actions remains outstanding.
Library backup format v10 includes Appearance Studio settings and saved looks
(#86). Older archives preserve the current appearance. A replace restore
applies the saved appearance snapshot. A keep-existing restore retains configured
settings and adds unfamiliar looks to unused slots.

> **Verification status.** Every fix recorded below was compiled with
> `./gradlew :app:compileDebugKotlin` (BUILD SUCCESSFUL) and the full unit suite
> `./gradlew :app:testDebugUnitTest` passes. Two regressions were caught by compiling rather than
> by reasoning, and are documented in the per-fix log — which is the reason each entry below was
> verified against the real build rather than trusted from an edit confirmation.
>
> **Recommended next action before shipping:** run on a device. This audit had no device or
> emulator, so the Compose severities come from mechanism and invocation frequency, not measured
> frame times, and `MAX_CAPTURE_LONG_EDGE_PX = 1440` is a judgement call rather than a measured
> optimum. The database findings *were* measured (SQLite `EXPLAIN QUERY PLAN` + timings against
> the exported schema).

**Method.** Schema/index analysis against the exported Room schema (`app/schemas/…/55.json`), DAO
query review, hot-path tracing down to call sites, three parallel deep-dives (tracking service,
Compose UI, import/network), and empirical SQLite measurement (`EXPLAIN QUERY PLAN` + timing)
for the database findings. Every citation was read at the stated line.

**Line numbers drift.** Several files are being edited concurrently. Line references below were
accurate when verified; re-read before editing. Each fix entry records the file hash at fix time.

---

## Status legend

| Status | Meaning |
| :--- | :--- |
| `TODO` | Verified, not started |
| `WIP` | Being fixed now |
| `DONE` | Fixed and verified |
| `SKIP` | Deliberately not fixing — rationale recorded |
| `STALE` | Already fixed by someone else / no longer reproduces |

---

## Findings

Grouped by severity, then by effort within a severity. The "Fix order" column is the intended
sequence, chosen so that high-impact / low-risk changes land first.

| # | Sev | Effort | Finding | Primary location | Status |
| :-- | :--- | :--- | :--- | :--- | :--- |
| 1 | P0 | S | Track lookup performance depended on install path: a NOCASE title index existed on upgraded devices but **not** on fresh installs (undeclared in the entity, so `createAllTables` omits it) — fresh installs fell back to a full scan | `DatabaseModule.kt` (`onOpen`), `TrackDao.kt` | **DONE** — fixed in the `onOpen` callback, deliberately *not* as a migration (see log) |
| 2 | P0 | S | Three infinite animations read in composition — ~900 full-page recompositions per story page | `SpotlightStoryPages.kt:3131, 3332, 1189` | **DONE** |
| 3 | P0 | S | Album art decoded + downscaled on the main thread per media callback, before the cache check | `MusicTrackingService.kt:4009` | **DONE** |
| 4 | P0 | S | Full-resolution bitmap capture allocated + rendered on the main thread (OOM risk) | `CaptureWrapper.kt:44-62` | **DONE** (capped surface; off-thread move rejected on evidence — see log) |
| 5 | P0 | S | Album track list is a non-lazy `forEachIndexed` inside a single LazyColumn item — virtualization bypassed | `AlbumDetailsScreen.kt:811` | **DONE** |
| 6 | P1 | XS | `shouldFilterContent` re-reads the whole `manual_content_marks` table while the data sits in a live cache | `MusicTrackingService.kt:940` | **DONE** |
| 7 | P1 | XS | Underived `scrollState.value` re-executes the entire full-screen sheet body on every scrolled pixel | `TodaysOverviewSheet.kt:162` | **DONE** |
| 8 | P1 | XS | Health worker wakes the process 96×/day with no battery or network constraint | `ServiceHealthWorker.kt:53-74` | **DONE** |
| 9 | P1 | XS | `StatsPrecomputeWorker` + `StatsCacheInvalidationWorker` are entirely dead code | `StatsWorker.kt` | **DONE** (precompute scheduled; invalidation worker is redundant-by-design — see log) |
| 10 | P1 | XS | Widget immediate refresh was a non-unique enqueue; worker updated all 7 widget types regardless of placement | `WidgetUtils.kt`, `WidgetWorker.kt` | **DONE** |
| 11 | P1 | XS | 6 of 7 widget receivers never cancel periodic work — orphaned worker runs forever | `Tempo*Widget.kt` receivers | **DONE** (plus a shared-work bug found while fixing it) |
| 12 | P1 | S | 21 concurrent queries into Room's 4-thread pool; `getCached` has no single-flight (cache stampede) | `HomeViewModel.kt:162-215`, `RoomStatsRepository.kt:142` | **DONE** |
| 13 | P1 | S | Notification album art unparcelled from the Parcel on the main thread | `MusicTrackingService.kt:2504` | **DONE** |
| 14 | P1 | XS | Access-ordered `LinkedHashMap` mutated from main while IO coroutines call `.clear()` | `MusicTrackingService.kt:1049` | **DONE** |
| 15 | P2 | XS | `TopTrack`/`TopArtist`/`TopAlbum` are `@Immutable` over `var rank` — stale rank can persist (correctness) | `StatsModels.kt:149, 179, 198` | **DONE** |
| 16 | P2 | S | Detail models not `@Immutable` → unstable params | `StatsModels.kt`, `Artist.kt`, `TagBasedMoodAnalyzer.kt` | **DONE** — and 2 of the 4 were *already* stable; the audit was wrong about them (see log) |
| 17 | P2 | S | Search ranking: correlated `COUNT(*)` evaluated per matching row → O(matches × n) | `StatsDao.kt` (7 queries) | **DONE** — proven result-identical, **31–190× faster** |
| 18 | P2 | M | Import/enrichment: per-track progress DB writes, flat per-track sleep, per-row metadata upserts, `O(albums×artists)` restore scan | `EnrichmentWorker.kt`, `YouTubeMusicImportService.kt`, `SpotifyJsonImportService.kt`, `ImportExportManager.kt` | **DONE** (the flat per-track sleep is deliberately unchanged — see log) |
| 19 | P2 | S | `countArchive` dead; `OFFSET` pagination on archive; no baseline profile; Coil strips ETag; `RateLimitInterceptor` sleeps a dispatcher thread; `EVENT_BATCH_SIZE = 80` | multiple | **DONE except baseline profile** — `OFFSET` deliberately **not** changed, with measurements (see log) |

---

## The two retracted claims

Recorded so they are not re-opened:

- **"20+ Lazy lists missing `key =`" — FALSE.** The grep was not multi-line aware and matched a
  *comment* at `HistoryScreen.kt:869`; the other hits were `.items()` collection calls in a
  ViewModel, not lazy scopes. A paren-matching scan found **zero** keyless lazy scopes. Lazy-list
  hygiene is good: `HistoryScreen` and `StatsScreen` carry both `key` and `contentType`.
- **"Index coverage has gaps" — FALSE.** A JSON extraction bug dropped a closing array. The
  schema is well-indexed, including composites.

---

## Verified healthy — do not re-litigate

Room schema and index set; WAL + PRAGMAs (`DatabaseModule.kt:149-161`);
`insertAllBatchedWithDedup` with 900-ID chunks; Last.fm/YouTube archive inserts and the bounded
top-K priority-queue merge; Coil's low-RAM-adaptive three-tier cache; `ArtistParser` regexes
(hoisted to object-level `val`s); notification package filtering *before* heavy work;
`synchronized(sessionOperationLock)` (verified no I/O inside); streaming JSON/zip export; the
ASCII/fluted-glass share backdrops (`buildAsciiArtGrid` wraps pixel loops in
`Dispatchers.Default` with an `LruCache`); the deferred-read pattern already used in
`HomeComponents`, `ProfileScreen`, `ArtistDetailsScreen`, `SongDetailsScreen`; `derivedStateOf`
where used; and **zero** `runBlocking`, `Thread.sleep`, `allowMainThreadQueries`, or
in-composition sorting anywhere in `ui/`.

---

## Per-fix log

Filled in as each fix lands. Each entry records: what changed, why that approach, what was
verified, and any deliberate deviation from the audit's suggestion.

### #1 — Track lookup index (REVISED, then FIXED without a migration)

**The audit's original claim was wrong, and investigating it properly found a different bug.**

Original claim: "`COLLATE NOCASE` defeats `index_tracks_title_artist`, so every track lookup is a
full scan." That is false in the way it was stated. `AppDatabase.kt:260` already creates:

```sql
CREATE INDEX IF NOT EXISTS index_tracks_title_lower ON tracks(title COLLATE NOCASE)
```

in `MIGRATION_8_9`, and `EXPLAIN QUERY PLAN` confirms all three lookup queries use it via the
`title=?` prefix:

```
findByTitleAndArtist      -> SEARCH tracks USING INDEX index_tracks_title_lower (title=?)
findCandidatesByTitle     -> SEARCH tracks USING INDEX index_tracks_title_lower (title=?)
findByTitleAndArtistFuzzy -> SEARCH tracks USING INDEX index_tracks_title_lower (title=?)
```

The audit's own "600×" benchmark was invalid because the test database was built from the
*declared* entity indices only, which do not include that index.

**The real defect — a fresh-install / upgrade divergence.** The index is created only by a raw
migration statement; it is **not declared** on the `Track` entity. Verified from Room 2.8.4's own
source (`RoomOpenHelper.android.kt:64-82`):

```kotlin
override fun onCreate(db) {          // fresh database
    delegate.createAllTables(db)     // declared indices ONLY — no migrations run
    ...
}
override fun onUpgrade(db, old, new) {
    migrations.forEach { it.migrate(...) }   // migration-created indices appear here
    val result = delegate.onValidateSchema(db)
    if (!result.isValid) throw IllegalStateException("Migration didn't properly handle: ...")
}
```

And the generated `AppDatabase_Impl.createAllTables` creates exactly the eight declared `tracks`
indices — `index_tracks_title_lower` is not among them. So:

| Install path | `index_tracks_title_lower` | Plan | Lookup cost (50k tracks, measured) |
| :--- | :--- | :--- | :--- |
| Upgraded from ≤ v8 | present (migration 8→9) | index seek | 0.001–0.002 ms |
| Fresh install at current version | absent | **SCAN tracks** | 0.937–1.633 ms |

Same app, same version, ~1000× difference in track-lookup cost depending on install history. This
is also a latent schema-drift trap: if migrations are ever squashed, every device silently reverts
to a full scan.

**The fix that shipped — and why it is not a migration.** The index is now guaranteed by the
existing `RoomDatabase.Callback.onOpen` in `DatabaseModule.kt`
(`ensureTrackLookupIndex`), using `CREATE INDEX IF NOT EXISTS index_tracks_title_lower
ON tracks(title COLLATE NOCASE)`.

A migration was the obvious route and was deliberately rejected for three reasons:

1. **It cannot be declared, only created.** Room's `@Index` has no collation parameter, so there is
   no annotation that expresses `(title COLLATE NOCASE)` — the index can never be part of the
   declared entity schema, which is precisely why `createAllTables` omits it. So "declare it on the
   entity" (the audit's original suggestion) is not actually available.
2. **`onCreate` would not repair existing users.** It only fires for a database being created right
   now, so it would fix future installs while leaving everyone who already fresh-installed schema 55
   permanently scanning. `onOpen` runs after *both* `onCreate` and `onUpgrade`, so it repairs those
   installs too.
3. **A migration would collide with the in-flight squash.** `migration/squash-55-58` squashes the
   unreleased 56/57/58 steps into one `55 -> 58` and asserts, in
   `AppDatabaseMigrationCoverageTest`, that **schema 55 has exactly one way forward**. A `55 -> 56`
   step added here would break that test the moment the branches met. The callback route is
   version-agnostic: it is correct whether an install sits on 55 or 58.

Cost and safety, both checked rather than assumed:
- One `CREATE INDEX IF NOT EXISTS` per process start — a schema lookup and a no-op where the index
  already exists.
- Where it *does* build, the table is empty by construction (a fresh install has no tracks yet):
  **measured at 0.022 ms**.
- It cannot interfere with validation: Room's `checkIdentity` runs *before* `onOpen` callbacks are
  invoked (verified in `RoomOpenHelper.android.kt`), and an undeclared extra index is not part of
  the declared schema being compared.
- Verified the statement is idempotent (ran twice) and that the plan flips from `SCAN tracks` to
  `SEARCH tracks USING INDEX index_tracks_title_lower (title=?)`.
- Wrapped in try/catch: a missing *optimisation* index must never stop the database from opening.

A `58 -> 59` migration remains the tidier long-term home once the squash lands; the callback is
kept because it is correct regardless of which schema an install is on.

**Also done (zero-risk):** corrected the misleading KDoc in `TrackDao.kt` that asserted
`COLLATE NOCASE` "allows SQLite to utilize existing title/artist indexes" — that sentence is what
made this look settled, and it points future readers at the wrong index.

### #2 — Compose recomposition storms (DONE)

Three composition-phase reads of infinite animations, plus one underived scroll read.

| Site | Before | After |
| :--- | :--- | :--- |
| `SpotlightStoryPages.kt:3131` BadgesEarnedPage | `.alpha(shimmer * 0.35f)` | `.graphicsLayer { alpha = shimmer * 0.35f }` |
| `SpotlightStoryPages.kt:1189` PersonalityPage | `.rotate(rotationAngle)` | `.graphicsLayer { rotationZ = rotationAngle }` |
| `SpotlightStoryPages.kt:3319` LevelUpPage | `.background(Brush.verticalGradient(listOf(Transparent, amber.copy(alpha = pulseAlpha), Transparent)))` | `remember`ed opaque-amber brush + `.graphicsLayer { alpha = pulseAlpha }` |
| `TodaysOverviewSheet.kt:165` | `val showCollapsedTitle = scrollState.value > 120` | `by remember { derivedStateOf { scrollState.value > 120 } }` |

**Why the LevelUpPage change is appearance-preserving (verified, not assumed).** Source-over
compositing of `amber.copy(alpha = p)` — premultiplied `(0.2p, 0.192p, 0.125p, p)` on a fully
transparent backdrop — yields exactly `(0.2p, 0.192p, 0.125p, p)`. Drawing *opaque* amber and then
applying a layer alpha of `p` yields the same premultiplied tuple. The transparent end stops stay
transparent under any layer alpha, so there is no visible rectangle edge. This is why a remembered
brush was chosen over `Modifier.drawBehind` — identical output, no per-frame allocation.

**Modifier ordering checked by review:** in both `graphicsLayer` sites the layer modifier precedes
`.background(...)`, so the background is drawn *inside* the layer and is correctly affected by the
alpha. Reversing that order would have silently changed the visual.

Cleanup: removed the now-unused `import androidx.compose.ui.draw.rotate`.

**Concurrency incident (23:01:37).** A parallel agent overwrote `SpotlightStoryPages.kt` and
`StatsModels.kt` mid-flight, silently reverting a first pass of both. All three animation fixes
were re-applied and re-verified from `git diff`; the final state is confirmed present. This is why
every entry here is re-verified by grep/diff rather than trusted from an edit confirmation.

### #4 — Capture-to-bitmap freeze (DONE, with a deliberate deviation)

The audit proposed moving the capture off the main thread. **That was rejected on evidence**, and
the reasoning is worth recording because it corrects the audit's own suggestion.

Background `view.draw()` is not safe here. From the exact Compose source in the Gradle cache
(`ui-android:1.10.0`), `AndroidComposeView.dispatchDraw()` is not a passive draw: it calls
`measureAndLayout()` (an unsynchronised layout pass), mutates the unsynchronised `isDrawingContent`,
`dirtyLayers` and `postponedDirtyLayers` fields plus the shared `canvasHolder`, calls
`Snapshot.notifyObjectsInitialized()`, and its layer path reaches
`GraphicsLayerV29.record()` → `RenderNode.beginRecording()/endRecording()` on a `RenderNode` the UI
thread is concurrently rendering. There is no `checkThread` assertion, so such a race corrupts
silently rather than failing fast. The race window is live: all four call sites keep the view
attached (the story screen even does `withFrameNanos {}` twice because layout is still settling),
and Coil delivering album art can trigger relayout in that same window.

**Shipped instead:** a capped capture surface — `MAX_CAPTURE_LONG_EDGE_PX = 1440` with
`canvas.scale(scale, scale)`, so the story path renders 810x1440 instead of 1080x1920. Roughly 44%
less rasterisation and 8.3 MB -> 4.66 MB. Compose replays its draw commands against the scaled
canvas, so text/vectors are re-rasterised crisply and only album-art bitmaps are resampled.
`ShareUtils.shareBitmap` makes no dimension assumptions, so consumers are unaffected.

**Honest residual:** the freeze is reduced, not removed (~1.8x). Genuinely removing it needs an
off-tree never-attached composition or a `PixelCopy` re-architecture across the four call sites.
Also, the audit's "10-30 MB" was an overestimate: measured from the call sites it is 7-11 MB.
Tune by changing the single constant (1920 restores full story resolution and forgoes most of the
win).

### #5 — Album track list virtualization (DONE)

The track list was one `LazyColumn` `item` containing a `Column { tracks.forEachIndexed { ... } }`,
so every row composed and measured eagerly and stayed composed off-screen.

Restructured to a leading header `item` plus real lazy rows:

```kotlin
item(key = "track_sheet_header") { AlbumTrackSheetHeader(...) }
itemsIndexed(
    items = albumDetails.tracks,
    key = { _, item -> "track_${item.track.id}" },
    contentType = { _, _ -> "album_track_row" },
) { index, track -> AlbumTrackRow(...) }
```

`AlbumTrackSheet` -> `AlbumTrackSheetHeader`, `AlbumTrackList` -> `AlbumTrackRow` (grep confirmed
no external call sites). Per-row chrome reuses the original tokens: `QuietGlass`, `accentColor =
tint`, 20dp corners on the first/last row so the rows tile into the same sheet silhouette, and the
0.8dp hairline moved inside the card. Item-derived keys follow the `HistoryScreen`/`StatsScreen`
discipline that exists specifically because index-based keys previously caused a subcompose crash.

A same-axis nested `LazyColumn` was rejected: with an infinite max-height constraint it cannot be
lazily measured, and an inner scroll region mid-page is a scroll trap.

**Visual changes (disclosed):** the card surface/border is now per-row, so a faint (~4% alpha)
gradient step and 0.5dp interior hairlines can appear at row seams, and the divider now sits inside
each row rather than between rows. Header, empty state, spacing, row content, click behaviour and
`contentDescription`s are unchanged.

### #15 — `@Immutable` over `var rank` (DONE)

`TopTrack`, `TopArtist` and `TopAlbum` were annotated `@Immutable` while declaring `var rank`,
which is a false promise: the Compose compiler relies on `@Immutable` to skip recomposition, and a
parameter that compares equal to itself is never treated as changed — so mutating `rank` in place
could change a displayed rank without ever invalidating the reader.

`rank` is now a `val` constructor property on all three, and the two in-place writers were
converted to construction-time assignment:

- `RoomStatsRepository.kt` search path: `.onEachIndexed { i, a -> a.rank = i + 1 }` ->
  `.mapIndexed { i, a -> a.copy(rank = i + 1) }`
- `RoomStatsRepository.kt` enrichment path: `artist.copy(...).apply { rank = artist.rank }` ->
  `artist.copy(..., rank = artist.rank)`

Rank is still assigned from the *global* sorted position before `.filter`/`.take`, so global-rank
semantics are unchanged. `@Immutable` is now honest, so it was kept rather than removed.
An exhaustive `grep -rnE "\.rank[[:space:]]*=[^=]"` across main source returns nothing, so no
mutation site was missed.

### #10 / #11 — Widget refresh fan-out and orphaned periodic work (DONE)

Fixing these surfaced a **worse bug than the one reported**, which is worth recording.

**The shared-work bug.** All seven widget providers share a single periodic work name
(`TempoWidgetPeriodicWork`), but `TempoWidgetReceiver.onDisabled` cancelled it unconditionally.
So removing *one* widget type while another was still placed silently stopped the 3-hourly refresh
for the widgets the user still had. Meanwhile the other six receivers had no `onDisabled` at all,
so removing those left the worker running forever with nothing to render. Both directions were
wrong for the same reason: cancellation was provider-local while the work is app-global.

**Fix — make the decision app-global, in one place** (`widget/utils/WidgetUtils.kt`):

- Added `ALL_WIDGET_PROVIDERS` (all seven providers) and a private `hasAnyWidgetPlaced(context)`
  that asks `AppWidgetManager.getAppWidgetIds` for each. A non-empty result for any provider means
  refresh work is still wanted.
- `cancelPeriodicWidgetUpdate` -> **`cancelPeriodicWidgetUpdateIfUnused`**, which returns early
  while any widget remains. The rename is deliberate: the old name invited exactly the
  unconditional call that caused the bug.
- All six receivers that lacked `onDisabled` now override it, and `TempoWidgetReceiver` was updated
  to the new name. Applied via a script that asserted each file's exact expected shape, required a
  balanced `{`/`}` delta of exactly +1, and skipped any file whose shape did not match — so a
  concurrent edit could not be silently clobbered.

**Immediate-path coalescing.** `scheduleImmediateWidgetUpdate` used a bare
`WorkManager.enqueue`, and every receiver calls it from `onUpdate`. Android delivers
`APPWIDGET_UPDATE` to all placed widgets at once (boot, config change, launcher refresh), so a user
with several widgets started that many independent workers — each running the same stats queries
and then calling `updateAll` on **all seven** widget types. Now a single unique name with
`ExistingWorkPolicy.KEEP`, so a burst collapses into one run that still renders every widget.
`KEEP` was chosen over `REPLACE` because a queued refresh already covers the request (the worker
rebuilds from current data) whereas `REPLACE` would restart and delay it on every receiver
callback.

**Not done (still open, #10 part 2):** `WidgetWorker.kt` still calls `updateAll` on all seven
widget types regardless of which are placed. The clean fix is to filter that list with the same
`ALL_WIDGET_PROVIDERS`/`hasAnyWidgetPlaced` logic, but `WidgetWorker.kt` is owned by a parallel
agent and is currently modified, so editing it would risk clobbering their work.

**Unrelated pre-existing oddity, left alone:** `getPixelSize` in the same file is declared at top
level but indented as if it were a member of an object; it compiles (indentation is irrelevant to
Kotlin parsing) and its callers use the fully-qualified `utils.getPixelSize(...)`, so it works.
It is cosmetic only and was that way at HEAD — not touched, to keep the diff honest.

### #12 — Cache stampede and query fan-out (DONE)

**Single-flight.** `getCached` computed outside any lock, so N concurrent callers for one key all
ran the expensive aggregate and N-1 results were discarded. Added a
`ConcurrentHashMap<String, CompletableDeferred<Any?>>` leader/joiner protocol: the first caller
computes, the rest await the same `Deferred`. Details that mattered:

- `eventTimestamp` is captured **before** `compute()` and that capture is what gets stored. The old
  code stamped the post-compute watermark onto pre-event data, so a value computed before a new
  listening event could be recorded as fresh after it. This is a correctness fix as much as a perf
  one.
- Failure cleanup removes the in-flight entry (value-conditional `remove(key, mine)`, so a newer
  leader's entry can't be deleted) — a failed computation cannot poison the key.
- A joiner whose leader was cancelled no longer inherits that cancellation
  (`currentCoroutineContext().ensureActive()` distinguishes joiner-cancellation from
  leader-cancellation). This matters because `HomeViewModel` cancels `loadJob` on every reload.
- `invalidateCache()` now also clears in-flight entries.
- `cacheMutex` still guards only the `put` and is never held across a suspension.

**Fan-out pacing.** A `Semaphore(4)` field (matching Room's default 4-thread query executor) now
gates the 20 Room-touching `async` bodies. A **field**, not a per-load local: `refresh()` can run
concurrently with a debounced reactive load, and cancellation releases permits asynchronously, so a
per-load semaphore would permit 8 in flight.

**Dead call removed.** The `getListeningOverview(ALL_TIME)` fetch was dead (`allTimeOverview` was
never read; the "rating prompt" comment was stale — `shouldShowRateApp()` uses the event DAO).
This also removed a latent whole-load failure mode: an un-awaited failing `async` cancels the
enclosing `coroutineScope`, so that dead fetch could have failed the entire home load.

**Flagged as follow-up (not changed):** `RoomStatsRepository.observeListeningOverview` bypasses
`getCached` entirely and recomputes the full aggregate on every event emission — real remaining
duplication, but routing it through the cache would change that flow's change-observation
semantics. Also, when the selected range *is* `TODAY`, the TODAY and selected-range overviews have
different cache keys (`leeway=true` vs `false`) but identical values, because `TimeRange.TODAY`
bounds ignore leeway; collapsing that needs a `TimeRange` invariant to be made explicit first.

### #8 — Health-worker cadence (DONE)

`ServiceHealthWorker` polled every 15 minutes with `setRequiresBatteryNotLow(false)`.

The interval was **2x more frequent than the app's own staleness threshold**:
`TrackingServiceHeartbeat.HEARTBEAT_STALE_MS` is 30 minutes, so a heartbeat can only be considered
stale once it is that old. Checking every 15 minutes meant waking the whole process — Hilt graph
and all — twice as often as the check could possibly have anything to report. Aligned the interval
to 30 minutes and switched the constraint to `setRequiresBatteryNotLow(true)`: restarting a dead
listener is a repair, not time-critical, and should not be starting a process on a low battery.

Also switched `ExistingPeriodicWorkPolicy.KEEP` -> `UPDATE`. With `KEEP` the new cadence would only
ever reach fresh installs, since an existing registration is kept as-is — the same reason
`AnalyticsFlushWorker` and `ListeningActivityWorker` already use `UPDATE`.

### #9 — Dead stats precompute worker (DONE)

`StatsPrecomputeWorker` and `StatsCacheInvalidationWorker` had **zero references** anywhere in
`app/src`. The cache they exist to warm is in-memory only and is wiped for every time range by
`onNewListeningEvent` on each recorded event, so the first visit to Stats or Home after any
listening paid the full cold aggregates with nothing scheduled to prevent it.

- **`StatsPrecomputeWorker` is now scheduled** from `TempoApplication.scheduleBackgroundWork()`. It
  precomputes ~25 queries across `TODAY / THIS_WEEK / THIS_MONTH / THIS_YEAR`, which is real work
  the app already intended to do.
- **`StatsCacheInvalidationWorker` was left unscheduled, deliberately.** Its only job is to call
  `statsRepository.onNewListeningEvent(...)`, and the live path already calls that method directly
  from `MusicTrackingService`. Wiring the worker up would have been pure duplication, so its
  deadness is not a defect — the audit's "dead code" label was right about the fact and wrong about
  the remedy for this half.

**Collateral fix required by the change.** Activating the precompute worker would have *created* a
user-visible bug: it used foreground notification id `3006`, which `NotificationWorker`'s daily
challenge notification already owns, and two ongoing notifications sharing an id overwrite each
other. Renumbered to `3009` (the next free id).

**Related collisions found but NOT fixed** (out of scope — no behaviour change from this work, and
renumbering unrelated workers would widen the diff): `PostRestoreCacheWorker` and
`TokenRefreshWorker` both use `3003`; `StatsCacheInvalidationWorker` uses `3007`, which
`ServiceHealthWorker` also uses. Since the latter two are the workers left unscheduled, those
collisions are latent rather than live. Worth a follow-up pass.

### #3 / #6 / #13 — Tracking-service main-thread work (DONE)

Three fixes in `MusicTrackingService.kt`, in increasing order of subtlety.

**#6 — one-line cache win.** `shouldFilterContent` called `manualContentMarkDao.findMatchingMark`,
whose implementation is `ManualContentRuleResolver.resolve(getAllSync(), …)` — a full
`SELECT * FROM manual_content_marks` on every call, from the synchronous
MediaSession/notification path and from every save attempt. The service *already* holds that exact
list in `@Volatile cachedManualContentMarks`, kept live by `watchManualContentMarks`, and its own
KDoc says these paths should "never need a database read". Swapped it for the existing
`findManualContentMark(title, artist)`, which calls the same resolver with the cached list — same
inputs, same resolver, so identical results with no DAO round-trip.

**#13 — notification art.** `extractAlbumArtFromNotification` was called before the
`UPDATE`/`NEW` branch even though the bitmap is used only in `NEW`. So the
`extras.getParcelable(EXTRA_LARGE_ICON)` unparcel — the largest allocation in that path — happened
on the main thread for *every* notification, including ones for tracks already being tracked,
where the result was discarded. Moved the call into the `"NEW"` branch's `serviceScope.launch`,
next to the existing `saveAlbumArtToStorage` that was already off-main. `Notification` is a plain
`Parcelable` and safe to read off the main thread. This is a slightly larger win than the audit
described, which had not noticed the discarded-on-UPDATE half.

**#3 — album art on every playback callback.** In the `"UPDATE"` branch (the same-track case that
every playback-state callback hits — 10-40 per track), `LocalMediaMetadata.fromMediaMetadata(...)`
ran on the main thread *before* the `hasNewData` test that exists to skip the work, and its result
was used only inside the coroutine below it. Moved the call inside that coroutine and kept the
`trackId != null` guard around it (checking `trackId` rather than re-reading `currentSession`).

*Structural note:* that guard now also encloses the "delayed metadata retry" block. That block
already dereferenced `trackId` and was previously unreachable without one, so the nesting is
equivalent — and it is now skipped outright when there is no track, which is correct. The artist
update immediately after remains a sibling of the guard, unchanged. Verified by reading the
resulting indentation and confirming brace counts balance (766/766).

**Verification:** `:app:compileDebugKotlin` -> BUILD SUCCESSFUL after these changes.

### #10 (part 2) / #18 (partial) — Worker refinements (DONE)

**Widget refresh, part 2.** `WidgetWorker` called `updateAll()` on all seven widget types every
run. Each widget reads its data back through `currentState<Preferences>()` inside `provideGlance`,
so an unplaced widget has nothing to show and nobody to show it to — its `updateAll` walked an
empty id list for no effect (re-querying `AppWidgetManager` per type). Now each type is refreshed
only if `getAppWidgetIds(...)` is non-empty. The prefs-writing work above is untouched, so this
cannot change what a *placed* widget displays.

**Enrichment progress writes.** `enrichAll()`'s inner loop called `countByStatus` **and**
`setProgress` after every single track. `setProgress` persists to WorkManager's own database, so a
25-track batch cost roughly 50 extra database writes purely to advance a progress bar. Progress is
now tracked with a local counter (valid because `enrichSpecificTrack` guarantees a processed track
leaves `PENDING`) and reported every 5 tracks; the authoritative final count still comes from a
single `countByStatus` after the loop.

**Correction to the audit for #18 — two of its four items were wrong.**

- The "work list is re-fetched every 25 tracks with a full `listening_events` aggregation" claim
  pointed at `EnrichmentWorker.kt:930`. That line is in `enrichAll()`, which is the *fallback*
  sweep and simply fetches the next batch each iteration — which is correct, not a defect. The
  actual `enrichBatch()` path (line ~769) runs **once per worker invocation**, not in a loop, so
  there was no repeated aggregation to hoist. **No fix was warranted.**
- The "flat per-track `delay(interTrackDelay)`" item was **not** changed. The delay is deliberately
  conservative and the providers have different rate limits (only MusicBrainz is 1 req/s); making
  it provider-aware or adding bounded concurrency would require knowing which provider will serve
  a track before calling into the enrichment strategy, and getting that wrong risks tripping the
  rate limit the delay exists to respect. That is design work with a real failure mode, not a
  safe mechanical change — flagged rather than guessed at.

**Remaining items deliberately left open:** the per-row `enriched_metadata` upserts in
`YouTubeMusicImportService`/`SpotifyJsonImportService` (a batched DAO method already exists and is
unused — a clean, self-contained follow-up) and the `O(albums x artists)` restore scan in
`ImportExportManager.kt:508` (hoist a single `associate` map out of the loop). Both are worth doing
but neither was reached in this pass.

### #14 — Unsynchronised dedup maps (DONE)

`loggedArtistExtractionFailures` and `loggedAdvertisementSkips` were access-ordered
`LinkedHashMap`s, read from the main thread (notification/media callbacks) and `.clear()`ed from
`serviceScope` coroutines on Dispatchers.IO. In access-order mode even `get` relinks entries, so
that is concurrent structural mutation of a non-thread-safe map — corruption, lost entries, or a
spin inside `getNode`.

Replaced both with `android.util.LruCache` (100 and 50 entries), matching `durationEstimateCache`
and `localMetadataCache` already in the same file. LruCache is internally synchronised and bounded,
and `put` returns the previous value — so the "log only the first time" test collapses into one
atomic call:

```kotlin
if (logKey != null && loggedArtistExtractionFailures.put(logKey, true) == null) { ... }
```

`.clear()` became `.evictAll()` at both sites. This removes a latent correctness bug rather than
speeding anything up.

### #16 — Compose stability (DONE, and the audit was half wrong)

**Verified by generating the Compose compiler's real stability report** rather than reasoning about
it: enabled `composeCompiler { reportsDestination = ... }` temporarily, compiled, read
`app-classes.txt`, annotated, recompiled, and confirmed the flips. The config was then removed.

The report contradicted the audit on two of the four models:

| type | before | after |
| :--- | :--- | :--- |
| `TrackDetails` | **already stable** | unchanged — no annotation needed |
| `TrackWithStats` | **already stable** | unchanged — no annotation needed |
| `ArtistDetails` | unstable | **stable** |
| `AlbumDetails` | unstable | **stable** |
| `Artist` (Room entity) | unstable | **stable** (root cause) |
| `TagBasedMoodAnalyzer.MoodSummary` | unstable | **stable** (root cause) |

The audit's list was therefore two-thirds wrong: annotating `TrackDetails`/`TrackWithStats` would
have been a no-op.

**Every instability traced to a single cause — `List<T>` fields.** The compiler cannot know a
`List` implementation is immutable, so it marks the *containing* class unstable: `Artist.genres`,
`MoodSummary.moodTags`, `AlbumDetails.tracks`, and `ArtistDetails`'s four lists. `ArtistDetails` was
unstable mainly *because `Artist` was*, so annotating only the outer class would have been a promise
about an unverified nested type — the exact false-promise problem just fixed in #15. Hence fixing
the two root-cause types as well.

**Why `@Immutable` is honest here (checked, not assumed):** a project-wide grep for in-place
mutation of those list fields (`genres.add`/`remove`/`clear`/`set`, and the same for `moodTags`,
`topSongs`, `topAlbums`, `topGenres`, `tracks`) returns **nothing**; every update goes through
`copy(...)`, and the lists are built by `split`/`filter`/`emptyList`. Each annotation carries a
comment naming the list that caused the instability so a future reader can re-check the promise.

**Measured result:** unstable classes in the module went **486 → 482**, and all four detail models
plus both root-cause types now report `<runtime stability> = Stable`.

### #17 — Quadratic search ranking (DONE, 31–190× faster, proven identical)

`global_rank` is defined as `1 + (number of rows sorting before this row)` under the tie-break
order, so `ORDER BY global_rank` returns rows in **exactly the same order** as `ORDER BY
<tie-break keys>`. That means the match filter can be applied, the rows ordered by the tie-break
keys and `LIMIT`ed — yielding precisely the rows the old query returned — and only then can the
correlated `COUNT(*)` run, for `limit` rows instead of for every matching row. `matches × n`
becomes `limit × n`.

Applied to all 7 ranking queries in `StatsDao.kt`; `ranked` CTE → `top_matches` CTE, outer column
list and `ORDER BY global_rank LIMIT :limit` unchanged.

**Verified by differential testing, not by inspection.** Two SQLite databases were built from the
real exported schema (`55.json`, with every declared index): a tie-heavy one (1166 tracks — 465
sharing `play_count=2`, 117 sharing an identical `(play_count, total_time_ms)` pair) and a large one
(4649 tracks / 40872 events). Old and new query text were run against identical data across a matrix
of query strings × limits × filter combinations, covering every shape that matters: more matches
than the limit, fewer, exactly one, and zero.

**728 tuple-for-tuple comparisons, zero mismatches** — same rows, same order, same `global_rank`.
`cursor.description` confirmed identical column names *and order* for all 7.

`EXPLAIN QUERY PLAN` confirms the mechanism: old was `SCAN stats → CORRELATED SCALAR SUBQUERY →
SCAN s2` per matching row; new drives the subquery from `SCAN top_matches` (≤ `:limit` rows).

Measured on the large DB, `query='a'`, `limit=10`:

| query | before | after | speedup |
| :--- | ---: | ---: | ---: |
| tracks by play count | 1583 ms | 51 ms | 31× |
| tracks by time | 1576 ms | 52 ms | 30× |
| **tracks by combined score** | **11491 ms** | **69 ms** | **167×** |
| albums by play count | 145 ms | 48 ms | 3.0× |
| albums by combined score | 770 ms | 54 ms | 14× |

Combined score is the **default sort in the Stats screen**, and the new times are dominated by
materialising the CTE — i.e. the floor, not the rank counting.

Room's KSP re-validated all 7 against their projections (`StatsDao_Impl.kt` regenerated after the
edit, containing the new SQL) — the build would have failed on any column mismatch.

*Audit note:* the subagent also confirmed the old header comment's claim of "matches × n, not n²"
was technically true but misleading — for a broad query `matches ≈ n`, which is what made this the
worst query in the file. Comment updated.

### #18 — Import/enrichment batching (DONE)

**Per-row metadata upserts → batched.** `YouTubeMusicImportService` and `SpotifyJsonImportService`
each called a single-row `upsertFromAutomaticEnrichment` once per imported track — one
`@Transaction` (a `forTrackSync` SELECT plus INSERT/REPLACE) per track, when the DAO already
provided the unused `upsertAllFromAutomaticEnrichment`, which pre-reads existing rows once per
batch via `forTracksSync`.

Both now build pure `buildEnrichedMetadata(...)` values (the single-row writer was replaced by a
builder, since it no longer writes) and flush them through the batched method, chunked at 500 —
the size the DAO's own documentation calls safe, since that pre-read binds one variable per track
id. YouTube additionally bounds the buffer: it previously accumulated one entry per new track for
the *whole* export and drained it once at the end, which was both unbounded memory and
uncancellable; it now flushes alongside `pendingEvents` at `METADATA_UPSERT_BATCH` and at
end-of-file.

**`O(albums × artists)` restore scan → map lookup.** `ImportExportManager` resolved each album's
artist with `data.artists.find { it.id == album.artistId }` *inside* the albums loop — a linear scan
of every exported artist per album (~4×10⁸ comparisons for a 20k/20k library), all while holding the
single restore transaction's write lock. Now a `LinkedHashMap` built once before the loop.
`putIfAbsent` was used deliberately to keep **first-match-wins** semantics, which is what the `find`
it replaced did, so a malformed export with duplicate artist ids behaves exactly as before.

**Deliberately NOT changed: the flat per-track `delay(interTrackDelay)`.** The audit listed it, but
only MusicBrainz is actually rate-limited (1 req/s); making the sleep provider-aware or adding
bounded concurrency would require knowing which provider will serve a track *before* calling into
the enrichment strategy, and getting that wrong trips the very rate limit the delay exists to
respect. That is design work with a real failure mode, not a mechanical change — documented rather
than guessed at.

### #19 — Remaining items

**`EVENT_BATCH_SIZE` 80 → 500 (DONE).** The threshold fired *twice* per 200-row page, so each page
cost three `insertAllBatchedWithDedup` transactions instead of one. A 100k-scrobble import goes from
~1500 commits to ~500. The cancellation-exposure bound is unchanged because it was never set by this
constant — it is set by the unconditional end-of-page flush, which still runs.

**Dead `countArchive` removed (DONE).** Zero callers project-wide, and it was an unbounded
`SELECT COUNT(*)` over three leading-wildcard `LIKE`s. Removed rather than left as a footgun.

**Archive `OFFSET` pagination — measured, and deliberately NOT changed.** This is the one finding I
investigated and concluded should stay as-is. Built `scrobbles_archive` from the real schema with
60k rows and timed the actual paginated query:

| offset | no search | with search |
| ---: | ---: | ---: |
| 0 | 0.18 ms | 25.8 ms |
| 1,000 | 0.20 ms | 24.8 ms |
| 10,000 | 0.62 ms | 25.4 ms |
| 59,000 | 2.57 ms | 28.8 ms |

SQLite drives the `ORDER BY last_scrobble DESC` from `index_scrobbles_archive_last_scrobble`, so
skipping is an index walk and deep offsets cost ~2.6 ms at the very end. With a search active the
cost is flat across offsets and entirely dominated by the leading-wildcard `LIKE` scan. Meanwhile
the DAO's existing keyset helper (`getArchivePage`) orders by `id ASC` for export snapshots, so it
cannot serve this ordering — a real keyset fix would mean reworking `HistoryViewModel`'s paging
state machine with live events interleaved, risking duplicate or missing rows. **Not worth it.**

**Baseline profile — still open, and honestly so.** `profileinstaller` is already a dependency, but
generating a profile requires running a macrobenchmark on a device or emulator, which this
environment does not have. Shipping unverifiable build config (a `baselineprofile` module that has
never executed) would be worse than a documented gap. The setup is: add the
`androidx.baselineprofile` plugin, add a `:baselineprofile` module with a macrobenchmark test, and
run `./gradlew :baselineprofile:pixel6Api34BenchmarkAndroidTest`. Expect roughly 15-30% off cold
start for a Compose app with this much start-up work.

**Coil ETag / redundant MusicBrainz throttle / fingerprint digest — DONE** (see the earlier
entries).

### Notification-ID collisions (DONE — found while fixing #10/#11)

Four worker notification IDs collided; two pairs were live. Two ongoing foreground notifications
sharing an id overwrite each other in the shade:

- `TokenRefreshWorker` used **3003**, already owned by `PostRestoreCacheWorker` → moved to **3005**.
- `StatsCacheInvalidationWorker` used **3007**, already owned by `ServiceHealthWorker` → moved to
  **3010**. (Latent rather than live, since that worker is not scheduled — but a duplicate id left
  in the tree invites a real one later.)
- `StatsPrecomputeWorker`'s 3006 → **3009** was fixed earlier, when scheduling it would have made
  that collision live.

All 17 IDs in the project are now unique. A central registry would prevent recurrence, but that
touches ~15 files for no behavioural gain, so each site instead carries a comment naming the id it
had to avoid.

### Phase 27 — Restored archive availability and grouped pagination

- Main History loads archived groups independently of Last.fm import metadata and live-history query success. Archive table invalidation participates in the existing visible-screen refresh policy; manual refresh remains available after deeper pagination.
- First-page lifetime totals use one aggregate query, and empty archives skip candidate loading. A failed archive query exposes its existing independent retry state.
- Subsequent grouped pages discard rows whose first timestamp and ID prove they cannot fall below the decoded-result cursor. Equal upper-bound timestamps also permit early termination when the candidate loses the ID tie. The stored last timestamp is only an upper bound, not necessarily the exact decoded timestamp (legacy encoding truncates sub-second deltas).
- Restore staging corrects readable archive counts and date bounds from decoded timestamps, without changing the blob, deduplicating plays, or touching unreadable records. Existing inconsistent database rows and SKIP conflicts are not retroactively repaired.
- Standalone randomized SQLite and heap simulation: 3,686 page/full-result comparisons across 200 datasets, including lossy timestamps and filtered windows. Added Room and restore staging integration regressions; Android compilation and instrumentation are pending.
- Limitations: pruning reduces candidate materialization and decoding, not necessarily SQLite index visits. Long overlapping histories and selective search can still require rescans. Lifetime totals still reflect stored summaries for pre-existing/unreadable rows. No schema change, CI run, or APK build was requested.

### Phase 28 — Explicit archive integrity maintenance

- Data & diagnostics includes a collapsed, user-initiated Archive integrity action. No startup repair scan is performed.
- Scan archive primary keys in 64-row pages up to the starting maximum ID, independently of stored date bounds. Decode readable timestamps and repair only inconsistent counts and first/last bounds, without replacing blobs or track metadata.
- Writes are grouped in short transactions. Compare-and-set predicates match the original blob and summary before updating, so intervening imports cannot be overwritten. Unreadable rows are retained and reported; duplicate timestamps are not removed. Interrupted maintenance can be rerun; already committed pages remain repaired.
- Archive writes now join listening-event writes in the shared statistics invalidation flow. History uses the shared observer instead of maintaining its own archive observer. Maintenance explicitly invalidates the cache even if a later page fails.
- Standalone Python/SQLite verification of the repair queries and legacy codec model: 100 randomized fixtures, 54,924 assertions covering repair, stale-write protection, unchanged blobs and idempotence. Added two Android Room integration cases (not executed).
- Limitations: a scan is not a transactionally isolated snapshot; concurrent changes may require another run. Existing unreadable timestamps cannot be recovered. Memory is bounded by the page plus the largest decoded blob, not by row count alone. Full Android build, UI validation and device benchmarks remain pending (local clone blocked by DNS). No schema change.

### Phase 29 — Manual metadata and album membership safeguards

- Existing add/remove/move functionality and manual album locks remain in place. Album membership writes now reject ambiguous same-artist, case-insensitive duplicate album names; the underlying schema stores album membership as text, not an album ID.
- A track rename requires the original title and artist to still match, and rejects another track or alias owning either the old or new identity. Explicit merges remain the appropriate operation for duplicate identities. Archive re-keying and aliases remain transactional; same-hash case-only changes now update archived display metadata without rewriting the blob.
- Album membership dialogs prevent overlapping add/remove writes, reject stale search selections, and show progress while saving. Candidate search has stable ID tie-breaking. Successful renames notify metadata observers.
- Standalone SQLite verification: 1,500 assertions across 100 isolated fixtures of the guarded rename, assignment and removal SQL. Added Room regressions for duplicate album identities and stale/conflicting rename requests. Android tests not executed.
- Limits: existing ambiguous albums need a deliberate merge or other identity repair before membership edits. Album membership remains restricted to the matching artist, per the current schema. This phase does not introduce persistent per-field overrides for album release year/type, nor synchronize archived-only track membership on individual add/remove operations. No schema change or release.

### Phase 30 — Loss-preventing archive pruning and manual album mirroring

- Retired the previous 50%-of-play-count heuristic in Last.fm archive pruning. Unrelated active plays cannot prove that an archive is redundant. Every decoded timestamp must be covered by an exact, non-skipped Last.fm import or promoted event on an unambiguous active track, with sufficient multiplicity for repeated timestamps.
- Pruning checks conflicting aliases and known conflicting MusicBrainz recording IDs, and rechecks the original archive snapshot in the same Room transaction as coverage verification and deletion. Unreadable records remain intact. Timestamp queries use chunks of 256; archive enumeration uses 64-row keyset pages with a starting high-water ID.
- Album add/remove/move now transactionally mirror the active track's manual album decision to its matching canonical archive hash. Explicit null album membership is respected. Ambiguous identities, conflicting aliases and conflicting recording IDs are skipped. The archive timestamp blob, counts and date bounds are never changed by this operation.
- Backup restore review confirmed existing local manual track album decisions already take precedence when replacing matching active tracks; incoming explicit choices can be restored where no local manual decision exists. This phase did not alter backup conflict handling.
- Standalone Python/SQLite checks: 500 randomized coverage fixtures (111,506 assertions) and 1,000 randomized archive membership fixtures (5,000 assertions), covering exact matches, multiplicity, unrelated sources, identity conflicts, null albums, metadata-only writes and repeat execution. Added Room integration tests; they require Android execution.
- Limits: conservative pruning may retain cross-provider or near-time overlaps and the full paginated scan may cost more than the old 500-row heuristic. Explicit archive promotion uses a separate reconciliation path and needs its own safety audit. Mirroring currently applies to existing exact-match archives from album membership actions, not every future import or restore, and does not change the schema. No device performance claim or APK build.

### Phase 31 — Verified archive promotion and multiplicity-preserving merges

- Explicit Last.fm archive promotion no longer relies on fuzzy track resolution or deletes the archive just because the general reconciliation call completed. Exact title/artist, explicit aliases and MusicBrainz recording-ID matches must agree. A new track is created inside the same transaction if no exact identity exists.
- Already covered timestamp occurrences are consumed one-to-one; remaining plays use the existing source-aware reconciliation pipeline. Both pruning and promotion share the exact Last.fm coverage postcondition. If any occurrence lacks coverage, the transaction rolls back, including new events, deleted events and any newly created track. Archive snapshot checks protect concurrent changes. New-track artist linking runs after a successful commit.
- Archive merge now uses a linear sorted multiset union (maximum multiplicity, rather than sum or distinct set). An idempotent reimport neither erases repeated stored timestamps nor re-encodes unchanged blobs. New rows and incorrect existing summaries are canonicalized from decoded data. A merged blob that cannot round-trip through the legacy seconds-delta codec is rejected before writing.
- Validation executed locally: 500 randomized SQLite transaction-model fixtures, 2,500 assertions, with simulated reconciliation suppression and commit/rollback verification; the standalone Kotlin multiset implementation compiled with kotlinc and passed 40,000 assertions across 10,000 randomized fixtures. Added four Android promotion integration cases and one merge case, adjusted the existing summary-repair test to expect no re-encoding. Android tests were not run: git ls-remote failed to resolve github.com and no complete Android build environment was used.
- Tradeoffs: promotion may refuse genuine cross-provider overlaps or repeated timestamps that the ordinary reconciliation pipeline cannot represent exactly. Existing archives remain intact in that case. Maximum multiplicity assumes overlapping imports may describe the same play; it cannot establish whether distinct same-second plays across disjoint imports are additive. Incompatible millisecond residues require a future versioned timestamp codec. Manual album synchronization on future archive imports remains pending; this phase prioritized the discovered data-loss paths. No schema migration or release.

### Phase 32 — Lossless archive timestamps and persistent album mirroring

- Introduced a backwards-reading timestamp codec. Whole-second deltas within the legacy Int range keep byte-identical encoding; sub-second or extreme gaps use a negative marker, explicit count and absolute Long timestamps. V2 payloads must have exact lengths and nondecreasing timestamps. Previously written legacy blobs still decode as before; precision already truncated by old writers is not recoverable.
- Archive merge keeps the previous round-trip guard but can now preserve mixed millisecond residues. No Room schema or bulk migration is needed; unchanged archive blobs remain untouched.
- Full backup wire version advances to 11 so older versions that enforce the version guard reject unsupported backups. The streaming v9/v10 writer refuses V2 blobs instead of silently exporting unreadable archives. Updated the backup UI description and version label. Existing import staging preserves both encodings. Older APKs must not be used to open a database containing V2 blobs.
- Last.fm archive batch writes and backup restore now reapply manual active-track album decisions, including explicit null, within their existing transactions. Title candidate queries are chunked at 256; guarded writes use canonical hashes and reject ambiguous track/alias or recording-ID evidence. This does not fuzzy-match or re-key alias-only archive identities.
- Executed standalone Kotlin codec validation with kotlinc: 40,010 assertions over 10,000 randomized lists plus fixed legacy, extreme-gap and malformed-payload cases. Verified that the tested source file has Git blob SHA 1f5b0dbebbf5f90f2c4b7d3a55e545c5889a9bd4, identical to the committed codec. Executed 6,000 SQLite assertions over 1,000 randomized manual-mirroring fixtures. Updated legacy fixtures and added Room/backup codec tests; Android and full Moshi test execution remain pending.
- Tradeoffs: V2 uses eight bytes per subsequent timestamp instead of four, only when the compact representation would be lossy. Candidate title matching uses SQLite NOCASE and may scan tracks for each chunk; device profiling is still required. Legacy noncanonical hashes and alias-only identities are not automatically rewritten. Backup v9 compatibility is deliberately refused for lossless archives. No APK build or release.

### Phase 33 — Persistent independent album release metadata overrides

- Added schema 60 with two non-null Boolean columns for manual release year and type. Migration 59→60 adds columns with default false, preserves existing values and removes the runtime-only tracks index before Room validation. Earlier data has no reliable override provenance and is not automatically locked.
- The album metadata editor exposes separate keep-my-value checkboxes. Typing locks the corresponding field; a blank locked field remains blank. Fetch suggestions do not replace locked draft fields. Unlocking enables future missing-value enrichment without erasing the saved value. Editing one field does not overwrite concurrent changes to unrelated fields.
- Automatic MusicBrainz fill and ordinary full-row album updates preserve locked fields. Restore retains local overrides and accepts incoming explicit overrides where the local field is automatic. Album merge reads current source/target metadata inside the transaction and transfers source locks only when the target has no lock. Merge cancellation propagates and metadata observers are notified.
- Full backup v11 preserves the new optional album flags; upstream v9 export refuses manual release overrides instead of silently losing them. Legacy backups without flags default to automatic.
- Executed standalone Python/SQLite validation against the guarded fill SQL and modeled 59→60 ALTER statements: 8,008 assertions over 2,000 randomized fill cases and repeat migration checks. Added/updated Room, migration-chain, editor and backup tests; none were run in the Android/JVM Gradle environment. Corrected migration fixture to match required artist columns in the actual committed schema 58 JSON.
- Release blocker: Room-generated schema 59 was already missing from the repo; schema 60 JSON must be generated and validated with the Android build, not fabricated manually. Full Room migration/open and Moshi integration validation remain pending. No APK build, CI or release. Scope is album release year/type, not persistent title aliases or all track/artist metadata.

### Phase 34 — Backup artwork and post-restore cache reliability

- Replaced the shared restore-image URL file for new jobs with immutable WorkManager Data batches. Up to 200 distinct eligible URLs are selected in order, each batch uses a conservative 7,000-byte estimated budget, and sequential work items maintain four-request parallelism. Work is non-expedited and waits for network and non-low battery. A new eligible restore replaces the previous chain. Enqueue completion is awaited so scheduling errors reach the existing restore warning handler.
- Cache worker validates URLs at execution, including older queued work. Rejects malformed URLs, credentials, non-default ports, control characters, oversized URLs and non-allowlisted hosts. Legacy jobs may read only the original bounded cache-file path. Coil SuccessResult determines actual success; errors and cancellation are no longer counted as successes.
- Export includes local artwork references from compressed archives without loading their timestamp blobs. This query is inside the Room snapshot. Restore remaps archived artwork paths and fills missing archive artwork under REPLACE without overwriting an existing nonblank archive cover. Foreign file/content paths that were not bundled are not retained on incoming archive rows.
- Full and compatibility backup exports enforce the existing restore budgets: 10 MiB per artwork file, 50 MiB total, 1 GiB JSON, five million event rows and two million archive rows. Both sides now cap image entries at 20,000. Artwork copying checks the remaining budget during streaming and supports cancellation. ZIP entries absent from the artwork manifest are discarded before promotion.
- Executed standalone Kotlin validation (kotlinc 1.9.0): 5,740 assertions over 500 randomized URL plans, 1,000 randomized copy budgets, 40 staging filesystem scenarios and fixed edge cases. Verified local source Git blob hashes match the committed RestoreCachePlan, ImageUrlHostAllowlist, BackupArchivePolicy and RestoreArtworkStaging files. Added unit and Room tests; full Gradle/WorkManager/Coil/Room execution remains pending. Local git ls-remote still cannot resolve github.com.
- Limits: the work batch budget is a conservative calculation, not measured Android Data serialization. Shared Coil redirect handling was not verified. Manifest-referenced files unused after SKIP/REPLACE may still be retained; no broad artwork deletion was attempted. Full backups over the previous importer limits now fail explicitly rather than silently omit oversized files or produce unrestorable archives. Existing active-track manual artwork precedence in REPLACE restores and stable cache-key prioritization require further review. No APK, CI, release or schema change.

### Phase 35 — Manual artwork restore and avatar file ownership

- Restore protects a local manually selected cover and reset tombstone in both conflict modes, including old selected covers stored only in the Track mirror. Restore accepts a usable incoming explicit artwork choice when the local metadata is automatic. Missing bundled selected artwork is not treated as permission to pin a different local cover; the resolver keeps local artwork or downgrades the unusable incoming lock to NONE. Non-art metadata still follows SKIP/REPLACE. Missing incoming artwork cannot erase a valid local cover.
- The initial Track write reads only the existing artwork-source column and preserves the manual mirror before the final metadata reconciliation. Imported manual fallback is taken only from the corresponding incoming Track, after path remapping, never from an unrelated current automatic cover.
- Profile image writes use unique filenames, serialized avatar operations and a DataStore-first cleanup order. Clearing or changing an avatar deletes only canonical, generated filenames in the owned profile directory, not shared files in the restored album-art directory. Uncertain commit outcomes favor retaining the file. Replacement restores preserve the existing profile picture when a nonblank incoming image cannot be resolved, and report a profile warning; pre-v9 backups do not clear the avatar.
- Executed standalone Kotlin compilation with lightweight entity/strategy stubs: 5,184 exhaustive artwork policy combinations and 100 filesystem ownership scenarios, 30,121 assertions passed. The tested policy files have matching committed Git blob hashes (97355fa2ae2450ff14969e6278b2e31caabf5e41 and f38c4649dedd94e5f6b423ef8ed20368752f740f). Added unit tests and a Room backup-restore regression covering both conflict strategies; full Android tests not run.
- Limits: the policy validates availability through remapping/nonblank URLs, not actual image decode or remote reachability. The profile ownership policy intentionally retains shared or uncertain paths, and cannot prove that every legacy mirror represents the intended cover. Broad orphan cleanup and cache prioritization remain pending. No schema change, build or release. Schema 59–60 generated Room validation remains a release blocker.

### Phase 36 — Cross-provider reconciliation isolation and rapid replay protection

- The shared reconciliation DAO clears caller-provided event primary keys before inserting a new listening event. Only the exact fingerprint update path may assign a verified local primary key. This prevents INSERT OR REPLACE from overwriting unrelated local history when an incoming record carries a foreign database ID.
- Reconciliation partitions incoming track IDs by intersecting candidate sets (union-find), replacing the previous minimum-alias-ID grouping. Overlapping candidate sets share a single mutation plan, so the same existing event cannot be selected for replacement in two independent groups. The partition is a scheduling boundary, not identity evidence: direct compatibility still governs every match, preserving conflicting provider recordings. Self-match remains available even if the supplied alias list is empty.
- Recently played Spotify and regular/promoted Last.fm records now require identical timestamps within their respective provider families rather than collapsing nearby distinct anchors. Same-source measured plays with disjoint intervals are preserved, even within the former five-second tolerance. The existing Spotify minute-anchor and YouTube legacy timestamp rules remain. Explicit differing desktop session IDs take precedence over timestamp jitter, and desktop timestamp distance is overflow-safe.
- Validation performed locally: compiled extracted Kotlin partition and desktop-distance functions with a minimal event stub and checked against independent graph-component and arbitrary-precision distance oracles (3,000 randomized partitions, 10,000 randomized distance pairs and 121 extreme pairs; 22,121 assertions). A standalone SQLite model exercised 1,000 foreign-primary-key collision fixtures (3,000 assertions). Added pure policy tests and Room integration cases for foreign IDs, overlapping candidate groups and rapid replays; the actual Android suite and complete Kotlin policy were not run. Local git ls-remote remains blocked by DNS.
- Tradeoffs: point-only cross-provider matches outside the same provider families still use existing temporal heuristics. Distinct same-provider timestamps may retain historical jitter duplicates; this is preferable to silently deleting a different observed play. Partitioning prevents multiple independent mutation plans but does not establish a globally optimal one-to-one matching across separate import batches. Further matching, cross-provider ambiguity and performance profiling remain pending. No schema change, build or release.

### Phase 37 — Ambiguous playback matches and per-batch reservations

- Candidate selection prefers exact same-source play evidence over a temporal guess. Equal-distance distinct candidates are treated as ambiguous rather than selecting a record by authority or primary key. Exact identical same-track rows remain interchangeable for this decision. An anonymous recording equally compatible with two conflicting provider identities is retained instead of being silently assigned to one.
- Per-plan source-stream reservations prevent one surviving measured play from suppressing multiple distinct incoming observations from the same stream. Exact repeats may still match, and different source streams may independently corroborate a play. Reservations transfer to replacement slots. Regular and promoted Last.fm records share a source-stream key and canonical timestamp observation (duration and inferred end are not identity evidence). If the closest slot is already reserved for a different observation, the incoming play is retained instead of falling back to a weaker match.
- Measured observed plays now use at least the existing 15-minute import search radius, so earlier-started overlapping exports can be found when the live observation arrives second. Unmeasured non-Spotify live events retain their previous smaller search radius. The final match policy still requires its existing timing and direct track compatibility evidence. Empty timestamp buckets are removed from the in-memory candidate index.
- Validation: compiled the exact committed reconciliation planner (Git blob 58e22d073e03687225b45831ad53910f610e8edf) with a lightweight ListeningEvent stub and a copied timing-policy harness, not the complete Android entity/DAO implementation. The final harness passed 17,000 assertions across 2,000 randomized scenarios; an intermediate revision passed 11,000 assertions. Added JVM policy and Room regression cases; Gradle/Android tests not executed. Git clone remains blocked by DNS.
- Limits: reservations are scoped to a single reconciliation plan, not persisted across import batches; processing remains greedy by authority and timestamp, not globally optimal bipartite matching. Equally plausible matches and already-reserved candidates may retain duplicates rather than lose genuine plays. The measured-live search expansion increases candidate reads for dense histories and needs device profiling. No schema change, build or release. Schema 59–60 Room validation remains a release blocker.

### Phase 38 — Schema 59–60 validation (PR #113; merged)

- Validation branch: `validation/schema-59-60`, based on main `b987868`. No schema version increment, version bump or publication. PR CI is explicitly authorized by the December 13 handoff; ordinary pushes and release workflows remain disabled.
- Added a dedicated JVM migration regression based on compiler-exported schema 59, device validation by opening genuine exported 55, 58 and 59 databases using production Room and all registered migrations to 60, and an instrumented current/legacy album override backup/restore round trip. Fixed the missing streaming handler argument in the prior backup codec test. These Android/JVM Gradle regressions passed in the final validation run recorded below.
- Historical compiler input is pinned to `7371c7b86d07b9cf9a3a1e727c263251ed4f91ec` (schema 59), then current source generates 60. The root Gradle plugin declaration and identical required DAO projection repairs are copied to the detached historical checkout; no current entities or migrations are substituted. KSP runs without configuration/build cache. Generate current export independently if historical generation fails. Genuine exports must be reviewed and committed before merge; no schema files have been fabricated.
- Host SQLite 3.46.1: the committed expanded audit script (Git blob `13302c76676e41c7638d927ada15750211eea27b`) passed 11/11 result comparisons on 100,000 synthetic events. The actual schema-58 baseline declares ten listening-event indexes; dropping three gives seven. In this fixture insertion was 845.10→519.49 ms, pages 5423→4208. Candidate SQL uses the composite track/timestamp index for 1, 16 and 800 track IDs and a ±900,000 ms window. Median host times before/after (100 repetitions, sparse fixture): 3.15/3.15, 8.93/8.91, 265.52/271.46 µs. These are not Android timings; add a dense-history reconciliation benchmark to the existing performance harness before making latency claims.
- Additional standalone SQLite migration model using the actual schema 58 exported file: 1,000 album rows and 1,000 events, repeated 59→60 column additions, default flags, explicit null overrides, seven remaining indexes and integrity/foreign-key checks. All 11 aggregate assertions passed; this does not execute Kotlin migration objects or validate Room identity hashes.
- CI run 49068028848 failed before schema export because the baseline-profile module requested a versioned com.android.test plugin already on the classpath with unknown version. Declared Android test and baseline-profile plugins at the root with apply false. CI run 49068219767 then failed at settings plugin resolution (Foojay 1.0.0), before the repaired plugin setup could be tested. Both runs passed browser extension typecheck, packaging and smoke checks, and the schema publication-guard test; neither produced schemas 59/60. Local checkout is blocked by DNS; JDK 21 is available, but no Android SDK, Gradle or emulator is installed. Do not claim migration or release sign-off until actual compiler exports, JVM, lint, debug assembly and emulator tests pass.

#### Phase 38 follow-up — genuine Room exports recovered

- CI run 49068413598 reached Room KSP in both historical and current checkouts, but the album statistics projection omitted the non-null Track.albumManuallySet field. Fixed the query (commit 5c6e1cb), applying only the same DAO projection repair to the historical checkout. The next run 49068658836 successfully generated both schemas, verified their presence, and uploaded artifact 16656793936. The committed schema blobs are byte-for-byte identical to the artifact: 59 = 020c3cc2d72d2c5b26e8a5415031b5701c8bc300; 60 = 1c51826ba84ab3f35923c07fe564d06370487289. Room identity hashes are b5e1c5d97563209b1114494676d5fd71 and 554c97b022bdd02ba60806da95c30b58 respectively. No fabricated identity hashes or entity modifications were used to generate the exports.
- Host SQLite comparison using the actual compiler-generated 60 DDL: 62 checks across 19 tables (column definitions, foreign keys, index definitions, preservation of 1,000 albums and 1,000 listening events, default flags, database integrity). Migration SQL matches the generated target. This is not an Android open/migration test.
- As explicitly authorized on December 13, GitHub workflows are the fallback execution environment for unavailable local tools, including compile/test/schema generation and artifact capture. No publication without a release request. Schema export recovery and the complete PR validation gate are now complete.

#### Phase 38 final validation — 13 December 2026

- [PR #113](https://github.com/matchalattewithbanana/Tempo/pull/113) merged at `a0700a6` after [CI run 49075821886](https://github.com/matchalattewithbanana/Tempo/actions/runs/49075821886) passed all four jobs at `ad6ddfc`. The merged tree matches the tested tree `fb5a142476f7a56926b5c7450acbb206110a063a`.
- Independently parsed XML reports: 1,313 JVM tests passed (191 suites), 132 instrumented tests passed on API 26 and 132 on API 35, zero failures/errors. Two specialized app-reset probes skipped per device; reset-boundary acceptance is separate and outstanding. Production Room opened historical 55, 58 and 59 fixtures at schema 60 on both devices. Album-override backup/restore, case-insensitive rename, aggregate-rollup and profile-modal regression coverage passed. Debug and instrumentation assembly, lint, schema-export guard and browser validation passed. Lint warnings and physical-device performance acceptance remain open.
- Database version remains 60. No release workflow, signing change or publication. Phase B1 persistent source-observation reconciliation is next; see issue #95. The cross-batch defect is independently reproduced, not yet fixed.


### Phase 39 — observation-aware maintenance (merged PR #114)

Exact duplicate maintenance previously counted and removed canonical fingerprint groups regardless of independent source evidence. Both preview and deletion now exclude entire evidence-bearing groups via the indexed observation owner primary-key prefix. Ordinary fingerprint groups still retain the oldest row; legacy NULL hashes remain untouched. Maintenance now reads actual post-repair counts. No additional schema/index change. Added a Room regression for mixed protected, ordinary and legacy rows. Query latency on large libraries remains unmeasured. CI 49080481193 completed JVM/build/lint and extension jobs successfully; API 26/35 each reported 138 passed, 2 failed and 2 skipped (142 total). The next successful PR run validated both fixture corrections and the maintenance regression. No release or publishing workflow invoked.

#### Phase 39 final validation — 13 December 2026

- [CI 49082168850](https://github.com/matchalattewithbanana/Tempo/actions/runs/49082168850) succeeded on `76fc168`; PR #114 merged at `cc670cd` with identical tree `548ceaddadb0f59c5149c74b69185ef986c75ec2`. All four jobs passed. Reports confirm 1,333 JVM tests and 142 instrumented tests per API 26/35 (two reset probes skipped per API), no failures. Genuine Room schema 61 export matches compiler output. Actual historical migration fixtures, snapshot restore, observation ownership, merge, duplicate maintenance, and collision/deletion regressions passed. Android device performance, large-library restore latency and provider replay remain unmeasured. No release workflow or publication.


#### Phase 40 — indexed album alias resolution

Host SQLite in-memory benchmark using the genuine schema 62 compiler export, 1,000 artists, 50,000 albums and 10,000 scoped alias rows. The initial OR predicate scanned album_aliases even for a known artist ID. The equivalent scoped IN/UNION ALL predicate uses the existing composite primary-key index (artist_id, original_title), plus the artist name index when no ID is supplied. No additional index or schema change. Median of three 500-lookup batches: known artist ID 334.93 → 34.83 ms; exact artist name 335.29 → 29.57 ms. Both query forms passed 3,000 lookup assertions and 12 safety/integrity assertions; the indexed form also passed 100,000 lookups across five 10,000-row runs per scope. Synthetic host measurements, not Android latency or end-to-end import benchmarks. CI 49086264392 at 4e33cf2 passed schema parity, 1,348 JVM tests (191 suites; no failures/errors/skips), debug assembly and instrumentation compilation before this query-only change. Fresh CI required for the new head.


Phase 40 final acceptance: PR #115 merged at `5c83911c8e9b9785fa5c40183ded0aedfd30453a`, identical tree `964c00d479d8721fcb5034e1fd7f50aebba0c95c` to tested head `8ecb89d`. CI 49087847729 SUCCESS: 1,349 JVM tests (191 suites), API 26 and 35 each 148 passed / 150 discovered (two separate AppResetBoundaryProbe cases skipped per API), zero failures or errors. All five AlbumAliasIntegrationTest cases, both AlbumOverrideBackupIntegrationTest cases, production historical migration 55/58/59/60/61 to 62 and observation backup tests passed on each emulator; schema parity, lint, debug assembly and browser checks passed. Main now has schema 62 and full backup format 13, not released. Physical-device timings, real provider replay and separate reset probes remain open; do not imply release acceptance.

### Phase 47 — Album Poster search and artwork freshness

History rows already use stable keys, Profile badge summaries are cached, and Spotlight's floating artwork offsets already read animation state in layout. The Album Poster catalog picker still held an obsolete request until it finished, even after its query changed. The catalog scope now belongs to the active query and region, and result rows use the same album identity as the existing deduplication. Preview artwork state belongs to the current ordered album selection, so changing it cancels the old load and shows loading until the current covers are ready. The existing provider throttle and placeholder behavior still apply.

The regression fixtures use a suspended catalog request and synthetic bitmaps. They exercise query replacement, catalog cancellation, and keeping the preview in its loading state until the current artwork arrives.
