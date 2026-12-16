# Repository architecture

Tempo is a local-first Android listening journal with an optional browser companion. The Android app owns the local library and statistics; external providers and browser observations are inputs, not the authoritative playback system. This describes the current source tree, not a proposed module split or a guarantee about a published release.

## Gradle modules

[`settings.gradle.kts`](../settings.gradle.kts) includes four Gradle projects:

| Project | Responsibility |
| --- | --- |
| [`:app`](../app/) | Android application, tracking, storage, providers and feature UI |
| [`:core:designsystem`](../core/designsystem/) | Shared design-system code used by the app |
| [`:baselineprofile`](../baselineprofile/) | Baseline profile capture and associated provenance |
| [`:lint-rules`](../lint-rules/) | Custom lint checks |

The [browser companion](../browser-extension/README.md) is a separate TypeScript/Node project, not a Gradle module. Android's data, domain and feature packages remain within `:app`; they are not independent Gradle modules.

## Top-level ownership

| Path | Responsibility |
| --- | --- |
| `app/src/main/java/me/avinas/tempo/` | Android production source |
| `app/src/main/res/` | Strings, icons, layouts and Android configuration resources |
| `app/src/test/` | Local JVM tests and fixtures |
| `app/src/androidTest/` | Android/Room/platform integration tests |
| `app/schemas/` | Room schema history; preserve for migration validation |
| `browser-extension/src/` | Content probes, tracking/sync background code and popup UI |
| `gradle/` | Wrapper, toolchain and dependency catalog |
| `.github/` | Manual build/validation workflows, templates and maintenance scripts |
| `docs/` | Current guides, references, audit records and release notes |

## Android package map

| Package | Boundary |
| --- | --- |
| `ui/` | Compose screens/components, appearance/theme and screen ViewModels |
| `data/local/` | Room entities, DAOs, migrations and local query helpers |
| `data/repository/` | Persistence orchestration, statistics/caches and refresh coordination |
| `data/remote/`, provider packages under `data/` | Provider auth/APIs, imports and enrichment |
| `data/reset/` | OS-owned local reset request and observable failure/retry state |
| `domain/` | Existing insight/domain logic |
| `service/`, `receiver/` | Playback observation, session recovery and platform entry points |
| `worker/` | Deferrable import/enrichment/backup/maintenance work |
| `desktop/` | Phone-side companion pairing/discovery/HTTP ingestion |
| `widget/` | Home-screen widget rendering/update work |
| `di/`, `utils/` | Dependency wiring and shared helpers |

The current tree is an incremental MVVM/repository architecture, not a completed strict module split. `TempoApplication` supplies Hilt/WorkManager integration; `di/` wires dependencies. Screen ViewModels typically consume repositories and expose state, while repositories coordinate Room DAOs and other data sources. Android services, receivers, workers and desktop ingestion are additional entry points, not children of the UI. Preferences and files also hold state outside Room. Keep provider logic out of Composables and blocking I/O out of lifecycle callbacks. Reuse current repositories before introducing parallel implementations.

## Key data flows

1. **Live Android tracking:** MediaSession, notifications and optional Spotify broadcasts feed `MusicTrackingService`. Policy and `PlaybackSession` distinguish playback observations from an eligible finalized event. `MusicTrackingManager` batches events through `ListeningRepository`; `RoomListeningRepository` uses the DAO's authority-ranked reconciliation transaction. Active-session checkpoints and the separate offline event store support recovery; staging failures are logged and are not a guarantee of durability. Successful writes trigger stats invalidation and refresh. Now Playing remains provisional rather than a committed history row. See [live tracking](REALTIME_TRACKING_PIPELINE.md) and [tracking and import accuracy](TRACKING_AND_IMPORT_ACCURACY.md).
2. **Imports and provider data:** Provider-specific code under `data/` and workers under `worker/` handle supported history imports, Spotify polling and enrichment. Imported and live records can overlap, so reconciliation and source authority matter; an imported estimate is not equivalent to observed listening time. Provider access and background work are optional and source-dependent. See [tracking and import accuracy](TRACKING_AND_IMPORT_ACCURACY.md).
3. **Browser sync:** Extension content probes send player observations to the background tracker, which maintains playback state and queues records in browser storage. Sync sends batches to the paired phone's `DesktopSatelliteServer`; `DesktopPlayIngestionService` validates and resolves tracks, reconciles plays and coordinates refresh/enrichment. Sync can be deferred or fail; the extension retains queued/failed records for retry. The LAN protocol uses authentication and supported encrypted payloads, but is not TLS; the [v4 security plan](desktop-sync-v4-security-plan.md) is a proposal, not an implemented guarantee. See the [companion source map](../browser-extension/README.md#source-map).
4. **Statistics and presentation:** Room history and metadata feed DAO query families and `StatsRepository`; caches and `RefreshCoordinator` help coordinate updates after changes. ViewModels and loaders turn repository results into screen state. Widgets and background statistics work are other consumers of the local data.
5. **Backup and restore:** `ImportExportManager` orchestrates a streamed export or staged restore. The Room restore is transactional, but preferences, artwork and cache work span separate stores and post-commit steps; a partial-restore warning is possible. The detailed ownership is below; optional Drive setup is documented [here](GOOGLE_DRIVE_SETUP.md).

## Change boundaries

- Treat package/application ID, OAuth callbacks, Room file/schema, serialization keys and signing identity as compatibility contracts.
- Keep source observations separate from committed listening events and imported estimates.
- Make writes durable before acknowledging them; performance improvements must preserve pending events.
- Scope screen work to visibility and coordinate background ownership. See the [performance plan](https://github.com/matchalattewithbanana/Tempo/issues/85).
- Use theme roles and shared accessible controls. See the [UI audit](https://github.com/matchalattewithbanana/Tempo/issues/68) and [Profile proposal](https://github.com/matchalattewithbanana/Tempo/issues/74).

## Focused backup and account boundaries

`data/importexport/BackupSnapshotWriter.kt` owns the Room transaction and streamed JSON export snapshot.
Restore is deliberately split into deeper phases:

- `BackupArchiveReader` validates the untrusted ZIP and streams unbounded history rows into a disposable `RestoreStagingStore` SQLite database instead of materializing or reparsing JSON inside Room.
- `BackupDatabaseRestorer` owns the single atomic Room restore transaction and remapping/merge orchestration.
- `ListeningEventReconciliation` owns the pure candidate ordering and mutation-plan policy; `ListeningEventDao` owns bounded SQL reads and transactional commits.
- `RestoreArtworkStaging` owns only the current restore's artwork files.
- `PostRestoreCoordinator` owns the explicitly post-commit, non-Room phase: profile identity, Appearance Studio, allow-listed image-cache scheduling and stats invalidation. Failures there are reported as partial-restore warnings because those stores cannot participate in the Room transaction.
- `ImportExportManager` is the operation boundary: progress, operation serialization, temporary resource lifetime and high-level export/restore orchestration.

`data/remote/spotify/AccountSessionGate.kt` serializes short credential/state commits and invalidates obsolete token calls. The refresh mutex coalesces refreshes; it is not held by disconnect while waiting for network I/O.

## Home and Settings UI boundaries

`ui/home/HomeDashboardLoader.kt` owns Home's database fan-out, Room concurrency pacing and the
semantic dashboard snapshot. `HomeChartProcessor.kt` owns pure calendar/chart shaping.
`HomeViewModel` owns visibility, reactive reload cancellation and prompt/screen state; it should
not grow repository query orchestration back into the ViewModel.

Settings uses the typed `SettingsSection` catalog for category ownership. `SettingsScreen` is a
small navigation/dialog orchestration surface; notification-listener health, heartbeat, battery,
OEM and Spotify runtime observation live in `SettingsViewModel` and are exposed as one
`SettingsRuntimeStatus` flow.

## Tracking boundaries and organization backlog

`service/PlaybackSession.kt` owns per-play accounting, pause/seek state and recovery snapshots.
`service/TrackingRuntimePolicy.kt` owns package eligibility, manual content corrections,
podcast/audiobook filtering and duration policy from immutable Room/preference snapshots.
`service/PlaybackTransitionPolicy.kt` owns pure same-track/replay/new-session decisions.
`service/ActiveSessionJournal.kt` owns unclean-run markers, serialized recovery checkpoints,
immediate/periodic active-session autosave and the clean-shutdown acknowledgement boundary.
`service/OfflineEventStore.kt` owns the separate SQLite queue for listening events that have not
yet reached the main library.
`service/MediaSessionRegistry.kt` owns Android MediaSessionManager/listener/token/callback
lifecycle and exposes controller lookups/snapshots without leaking its maps. `MediaSessionContentClassifier`
owns the generic media-shape heuristics that run after package policy. `service/LocalMediaMetadata.kt`
is the normalization boundary for MediaSession and notification metadata.
`service/LocalAlbumArtStore.kt` owns notification/media artwork extraction, downsampling, local
file storage and the missing-track-art fallback; `PlaybackIdentityKey` is the single title+artist
cache-key implementation shared with duration caching.

`MusicTrackingService` remains the Android adapter/orchestrator: it owns notification and
MediaController callbacks, synchronization, active-session membership and foreground lifecycle.
It no longer blocks `onDestroy` waiting for Room or owns the SharedPreferences checkpoint
protocol; the bounded final drain runs on a teardown scope after a recoverable session snapshot is
available. New business branching should not be added directly to that service when it belongs to
one of the policy/session models above.

The statistics layer still has a broad repository contract, but Room query ownership is no longer
one ~3k-line file. `StatsDao` remains the single generated Room DAO exposed by
`AppDatabase.statsDao()` and inherits focused overview, ranking, temporal, history,
single-entity/artist, filtered and search query-family interfaces. The split preserves all SQL and
method signatures while keeping each query module below 1k lines. Projection models and the shared
ranked-album SQL fragments have their own package-level files.

`StatsRepository` still exposes more than sixty operations spanning overview, rankings, history,
details, image enrichment, editing and cache control. Split that contract only together with
DI/consumer migration; facade-only subinterfaces would move declarations without reducing
dependency breadth.

Large remaining files should be reduced by information-hiding boundaries and behavior tests, not
by arbitrary line-count splits. A file split is not considered an architectural improvement when
callers still need to understand the same mutable state or policy details.

Generated `build/`, `.gradle/`, `node_modules/` and browser extension `dist/` output are not tracked on this branch. Build the extension from its source as described in its [README](../browser-extension/README.md#build-from-source). Historical audits describe their original revision.

## Architecture checks in CI

The Konsist test in `:app:testDebugUnitTest` checks production Kotlin in `:app`
and `:core:designsystem` for DAO imports from UI, ViewModel `Context` fields,
`GlobalScope` and non-lifecycle state collection. The app also checks raw color,
shape and motion definitions, which belong in the design system. App baseline
findings must not exceed the checked-in baseline. See [`TempoArchitectureTest`](../app/src/test/java/me/avinas/tempo/architecture/TempoArchitectureTest.kt), [quality checks](QUALITY_CHECKS.md) and the [development guide](DEVELOPMENT.md) for verification guidance.
