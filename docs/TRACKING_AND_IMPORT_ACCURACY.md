# Tracking and import accuracy — Tempo fork

This document describes **observed plays**, **estimated metadata**, and how Spotify
sources are reconciled. The application is not an official Spotify client.

## Cooperative sources — no exclusivity

- **Android MediaSession / notification tracking** (default): near-real-time
  local playback, subject to Notification Access and Android battery restrictions.
- **Spotify Device Broadcast Status** (Tempo Settings and Spotify Settings →
  Playback): opt-in local broadcasts for metadata, play/pause and position.
  Tempo displays a local Now Playing card; this is not Discord Rich Presence.
  MediaSession remains available as a fallback. Different event types may arrive
  out of order, so they are evaluated separately and fresh broadcasts temporarily
  take priority over MediaSession snapshots.
- **Spotify API history sync**: uses Spotify OAuth + PKCE and automatically
  imports the recently-played feed roughly every 20 minutes via WorkManager,
  beginning immediately after a successful sign-in. It runs **alongside** local
  broadcasts and MediaSession, not instead of them. A manual **Sync Spotify
  history now** action is also available; WorkManager may be delayed by Android.
- **Spotify Connect API snapshot**: an on-demand endpoint remains available for
  optional diagnostics, but Tempo no longer polls it every 45 seconds while the
  app is open. Continuous local playback tracking never depends on Spotify's
  playback-state API. Already-granted OAuth scopes are not silently changed.

Spotify may require your account to be approved for your Spotify Developer app.
The OAuth redirect URI used by this fork is `tempo://spotify-callback`.

## Accuracy policy

1. The **Spotify extended JSON export** includes the exact number of
   milliseconds played and an end timestamp. Import these as reported listening
   time. It **does not** necessarily provide the catalog track duration, so import completion
   is *unknown*; the legacy non-null completion column stores 0 to avoid
   inaccurately reporting every imported play as 80% complete.
2. The **Spotify Web API recently-played feed** provides a played timestamp
   and the catalog duration, but **not observed listening duration or completion**.
   Tempo records an observed play with 0 unknown listening milliseconds, not a
   guessed 80%-length listen. Local tracking remains preferable for minutes and
   exact playback details.
3. **Liked tracks, top-track rankings, and yearly playlists** do not establish
   when or how many times a track was played. They can enrich the library,
   but generated listening events from those hints are now off by default.
   Use a timestamped export or scrobbles for verifiable history.
4. **Track identity**: authoritative Spotify, MusicBrainz and YouTube IDs
   that disagree must never be silently merged just because titles match.
   The shared track resolver applies this safeguard to automatic imports.
5. **Cross-source duplicates**: the Spotify API importer uses the shared
   authority-ranked ListeningEventDao. Reconciliation compares Spotify
   `played_at` (the end of a play) against the observed local session end,
   rather than comparing the API end to a local session start. A higher-fidelity
   locally observed play wins over an API history import, irrespective of insert order.

6. **YouTube Music Takeout** contributes listening time only when the export
   includes a recorded watch time. Timestamp-only entries count as plays with
   unknown duration and completion. Reimporting a timestamp-only entry can
   recognize its earlier copy by the original Takeout timestamp.
7. **Smart reconciliation** selects the closest compatible event for the same
   track and applies source authority to that match. Measured plays with
   disjoint playback intervals remain separate. Imported durations are bounded
   by their explicit start and end times when those bounds are available.

**Unknown completion must not count as a skip.** New statistics queries exclude
unknown, non-skipped import rows from completion averages and skip counts. This
corrects how existing rows are *interpreted* without rewriting them.

**Recently played limit:** Spotify limits each API response to 50 tracks, and
very long offline gaps can exceed the accessible history window. An automatic
sync cannot reconstruct every historical play; for comprehensive older data,
prefer the extended streaming-history export.

## Apple Music history

Request **Apple Media Services information** at [Apple Data and Privacy](https://privacy.apple.com/).
In Tempo, open **Settings → Import Apple Music** and select the downloaded ZIP files or the extracted
**Apple Music Play Activity** CSV. Select the companion history CSVs alongside an extracted activity
file to help recover missing artist credits.

Tempo imports timestamped playback rows using Apple's reported listening duration and UTC offset,
when available. The daily and recent history files provide track metadata only. Plays below your
minimum duration, duplicate events and rows with unresolved artists appear in the import summary.
A track split across multiple playback rows can count as multiple plays.

## Import deduplication, Drive conflict modes and existing history

Spotify's *ReadMeFirst_ExtendedStreamingHistory* describes the `ts` field as
the **UTC end time of the stream** and `ms_played` as the measured milliseconds
played. These are not equivalent to the song's catalog length. The importer
derives a nominal start time from end minus listened milliseconds; it never
invents completion or uses offline upload time as a replacement timestamp.
Older `StreamingHistory` exports have minute-level end times, so merging their
data with second-precision `endsong` requires corroborating duration and
playback-interval overlap, not end timestamps alone.

**Every active structured import** (Spotify, Apple, Deezer, Last.fm, YouTube,
browser extension and local/Drive ZIP restore) passes playback events through
the database's transactional reconciliation layer. YouTube's per-event failure
fallback now uses the same layer instead of raw inserts.

Each batch uses three protections:

1. Recompute a deterministic source/track/play fingerprint **after** mapping
   backup IDs to local tracks and normalizing inconsistent timing; check saved
   fingerprints in the live database, as well as repeats within that batch.
2. Resolve conservative, metadata-compatible track aliases in indexed batches.
   Do not merge differing known Spotify, YouTube or MusicBrainz identities,
   or explicitly incompatible albums. Compare equivalent-track events *together*
   inside the current batch and against existing database rows.
3. For measured streams, reconcile even if recorded starts are more than a
   minute apart when at least half the shorter playback interval genuinely
   overlaps. Disjoint / barely overlapping intervals, distinct live sessions,
   and independent phone/desktop playback remain separate. Unknown-duration
   scrobbles are not treated as sufficient evidence for broad temporal matches.

**Backup restore behavior:**

- **Skip Duplicates:** insert missing plays and entities; keep existing
  equivalent listening records and local profile/settings/gamification entries.
- **Replace Existing:** insert missing plays, refresh exact matched events,
  replace same-source temporal duplicates and apply backup preferences,
  profile and gamification values. Higher-authority measured live events are
  still protected from lower-authority imports; unrelated listening history
  is not erased.
- The result distinguishes genuinely **new plays**, **existing plays
  replaced**, and **incoming duplicates skipped**. The event reconciliation
  always queries the active database; it is not just a file-level check.
- Large ZIP restores decode listening events and Last.fm archive rows once into a private,
  disposable SQLite staging database. The main Room restore transaction streams those typed rows
  through the same reconciliation path; it does not reparse an unbounded JSON history while
  holding the Room write transaction.
- Room-backed library state commits atomically. Profile identity, Appearance Studio and cache
  scheduling use separate persistence systems and therefore run as an explicit post-commit phase.
  If one of those secondary stores fails after the library commits, Tempo reports a successful
  library restore with a warning instead of falsely reporting that the committed import failed.

**Existing databases:** Re-importing a file prevents new duplicate accumulation,
but cannot prove that every older, differently sourced event was redundant.
Tempo intentionally avoids a destructive automatic global cleanup. In Settings
→ Data → **Check listening-history accuracy**, a read-only scan now counts
**exact repeated non-null content fingerprints**. After exporting a backup,
the user can explicitly delete those proven duplicates while retaining the
oldest event ID. Legacy NULL fingerprints, ambiguous temporal overlaps and
separate source-representations are **not** removed by that action. The existing
Spotify API-estimate repair remains a separate, explicit operation.

**Verification:** Unit policy tests cover measured overlaps, disjoint replays,
Spotify UTC end matching and independently observed sessions. Instrumented Room
tests cover alias IDs within and across batches, literal backup fingerprints,
conflict strategies, precise minute/second formats and the exact-duplicate
repair. These tests must pass on Android before claiming shipping readiness.

## Troubleshooting

- In Tempo, enable the **Music Tracking** service and give notification access.
- Disable restrictive background/battery suspension for Tempo when tracking
  continuously; Android OEM restrictions can still interrupt delivery.
- To use Spotify broadcasts, enable Device Broadcast Status **in both apps**.
- Spotify API requires an authorized account and active network; if your
  developer application is restricted, a 403 error will prevent import.
- For exact history, prefer extended Spotify JSON or timestamped Last.fm
  exports, not playlists or popularity rankings.
- A currently playing track can appear before its completed listening event
  is saved; current presence and completed history are different concepts.

## Google Drive backups

The original authentication and Drive backup code is unchanged. To avoid
“Google Sign-In not configured” in fork-built APKs, follow
[Google Drive setup](GOOGLE_DRIVE_SETUP.md), including your Web OAuth Client ID
and Android signing SHA-1. We cannot embed upstream signing keys.

## Remaining limitations

On-device playback accuracy still requires testing with actual Spotify releases,
Android versions, and OEM battery behavior. There is no Discord Rich Presence
publisher in this fork. Not all import sources contain enough fields to calculate
completion, listening minutes or true replay counts without estimates.

### Archived timestamp and backup compatibility (format v11)

New archive writes retain exact millisecond timestamps. Whole-second deltas that fit the old format retain the original compact encoding; other sorted timestamps use a versioned representation. Old archive blobs remain readable without a database migration, but milliseconds lost in older versions cannot be reconstructed.

Use **Full backup (v11)** for this version of Tempo. Original Tempo v9 export is available only when all archived timestamp blobs use the legacy encoding; if any require the lossless format, export fails explicitly rather than creating an incompatible backup. Do not downgrade to an older APK using the same database after lossless archive rows have been created.

### Backup artwork and caching

With local images enabled, backup export includes local covers referenced only by the compressed listening archive as well as active library artwork. A restored archived cover uses the bundled copy, not the source device's private file path. An unbundled local path cannot be restored on another device.

All backup formats use the same artwork budgets as restore: 10 MiB per file, 50 MiB total and at most 20,000 image entries. If the artwork exceeds those limits, turn off Include local images or reduce artwork sizes before exporting. Remote artwork is still retained as a URL. The post-restore cache is optional, bounded to 200 distinct eligible URLs and runs when network and battery conditions permit; remaining artwork loads on demand.

### Explicit artwork choices during restore

Both restore modes retain a local manual cover or explicit artwork reset. When local artwork is automatic, a usable manual choice in the backup can be restored. A missing bundled cover does not create a new manual lock on an unrelated image. A missing incoming avatar preserves the existing profile image and produces a restore warning. Changing an avatar never deletes files in the shared restored artwork directory.

### Import event identity and short replays

New listening events always receive a local database ID. An exact backup match may refresh an existing event in place, but foreign backup IDs are never used to replace unrelated rows. Candidate groups that share a possible match are reconciled together without treating conflicting track identities as equivalent. Distinct Spotify recently-played and Last.fm timestamps remain separate within their respective provider families; regular and promoted Last.fm copies at the same timestamp can still match. Disjoint measured playback intervals and distinct desktop session IDs are preserved. Ambiguous cross-provider point-only matches remain subject to the documented temporal heuristic.

### Ambiguous playback observations

When two distinct existing records are equally plausible matches, Tempo retains the incoming observation rather than guessing. Within one reconciliation batch, a surviving play cannot account for multiple distinct incoming observations from the same source stream, although separate providers can still corroborate that play. Regular and promoted Last.fm copies share the same timestamp identity. Measured live events search the existing bounded 15-minute import window in both import orders. These are conservative heuristics, not a guarantee of globally unique physical plays across independently imported batches.

### Schema 59–60 validation gate

Manual album release-year/type flags must survive both current backups and restore of older backups without those flags. The Phase 38 validation PR adds a Room-backed snapshot/restore regression for this contract, including an explicitly blank locked field and a legacy backup with no override flags. The JVM and device migration fixtures check the actual historical and compiler-generated schemas. PR #113 merged after CI run 49075821886 passed 1,313 JVM tests and 132 device tests per API 26/35 (two separate reset probes skipped per API). Actual Room migration from each of schemas 55, 58 and 59 to 60, current/legacy override backup round trips, lint, debug assembly and extension checks passed. See the Phase 38 entry in [PERFORMANCE_AUDIT.md](PERFORMANCE_AUDIT.md) and PR #113.

### Persistent observation reconciliation — Phase 39 (merged PR #114)

Issue [#95](https://github.com/matchalattewithbanana/Tempo/issues/95) records a reproduced cross-batch source-claim defect: two distinct Last.fm anchors can both be suppressed by the same measured event when imported in separate batches. The same combined batch preserves one additional play. The previous planner did not persist evidence of previously matched source observations. Preserve ambiguous history and never infer lost historical provenance. The durable observation ledger and streaming backup envelope now have migration, compiler export, lifecycle and restore coverage. Schema 61 and backup format 12 are merged, not published. The ledger stores actual source claims, not inferred historical evidence. Manual track merges re-key claims; full backups carry per-event evidence and restore remaps both canonical and observation track identities. Exact fingerprint maintenance excludes whole groups containing evidence, even when only one owner has evidence; explicit history deletion still cascades through foreign keys. CI run 49080481193 passed build, JVM and lint plus browser extension checks; both API 26 and 35 ran 142 device tests each (138 passed, 2 failed, 2 skipped). The two failures were snapshot fixture evidence seeding and accidental equal source/destination track IDs. Fixtures corrected and revalidated in the final CI run below.


Full v12 backups are snapshots of already-counted history, not raw provider imports: restore matches canonical rows one-to-one with preexisting local owners, never fuzzy-merges rows inside the snapshot, and preserves independent rows even when no observation was recorded. Legacy backups retain their existing reconciliation policy. Conflicting claim sets remain separate. Evidence in a pre-v12 envelope is rejected. Repeat-restore regression passed on both CI emulators.

Lifecycle audit: raw event inserts now abort on primary-key collisions (SQLite REPLACE would cascade-delete evidence); explicit same-source updates only target a unique exact fingerprint owner. Explicit full track deletion is transactional, including non-FK manual content marks, and intentionally cascades related history and evidence. Artist identity changes do not change track IDs. Archive pruning/promotion still require exact active Last.fm rows with matching timestamp multiplicity; evidence alone does not authorize archive deletion. Collision/deletion regression passed on both CI emulators. No additional schema change.


Final validation: [PR #114](https://github.com/matchalattewithbanana/Tempo/pull/114) merged at `cc670cd` after [CI run 49082168850](https://github.com/matchalattewithbanana/Tempo/actions/runs/49082168850) passed all four jobs on `76fc168`; merged tree matches the tested tree. Independently inspected reports: 1,333 JVM tests passed in 191 suites; 142 instrumented tests passed on each API 26 and 35, zero failures, two separate reset-boundary probes skipped on each. Genuine historical schemas 55, 58, 59 and 60 opened under production Room migrations to 61. Schema publication guard, compiler export parity, lint, debug assembly and instrumentation compilation passed. Issue #95 remains open for physical-device provider replay, mixed real-world exports and review of ambiguous legacy history. No release or publication.


### Phase 40 — persistent album title aliases (design; separate branch)

Album merge currently reassigns track membership and compressed archive titles, then deletes the source album. Album metadata rename updates local track/archive references, but no persistent album-title alias survives for future imports. Album lookup currently matches title and artist name. Consequently an import or enrichment using an old title can reintroduce a corrected album identity.

Design alternatives:
- Track-only manual album locks preserve an existing track's membership but cannot resolve a new track or archive row that arrives under a corrected title.
- A persistent artist-scoped alias mapping to the surviving album is preferred. Store historical identity separately from display metadata. Resolve through a single album identity boundary rather than replicate alias rules in every importer. Do not introduce a generic entity-alias framework for this one feature.
- Prefer explicit user-created aliases and exact scoped matching; preserve different artist identities and known conflicting provider release identifiers. Avoid fuzzy title matching or implicit alias chains. A conflicting mapping is reported, not silently overwritten.
- Renames and merges should record/repoint aliases in the same transaction as track and archive membership changes. Artist merges must preserve scope and reject or retain ambiguous collisions. Explicit deletion must not leave dangling alias targets.
- Backup format and database migration must remain backward-compatible. Export portable references, remap to local album and artist identities, preserve explicit local corrections, and prevent old backups from inventing aliases. A new schema increment requires genuine compiler export, migration tests and isolated PR validation before merge.

Acceptance: repeat import after rename and merge; alias redirection through successive merges; collisions across distinct artists and releases; artist identity changes; backup round trip with different local IDs; old backup restore; transaction rollback; deletion behavior; no listening-time or count regressions. Verify actual album creation/enrichment, import and archive call sites before choosing the final interface. No implementation or schema increment claimed yet.

Phase 40 implementation: schema 62 compiler export recovered from PR CI 49084983617 artifact 16663024823, verified blob `1a594619ad4e36a69e54b3ad96743bb015e8adcc` (identity `9e9ffc7c5b37b151884548c5cdb70de1`). Scoped aliases record explicit album corrections; same-artist automatic track inserts, batch inserts, full updates and backfills resolve historical titles while locked membership wins. MusicBrainz album association uses release-aware resolution. Artist merge transfers scoped aliases transactionally and rejects conflicting identities. Full backup format 13 serializes alias rows, remaps both foreign keys, retains local canonical corrections and aborts conflicts; older formats reject evidence-losing exports. Added codec and Room regressions for portable alias round trip, repeat restore, old backups, conflicts, track insertion and artist reparenting. Initial CI generated schema and intentionally failed the missing-export guard; subsequent source and integration tests remain unvalidated. Archive-only imports and direct recording update paths require further audit. No release or publication.

Phase 40 follow-up: CI 49085492398 passed compiler schema parity and browser checks, but the JVM migration suite detected a legacy optional title index left behind by schema 61→62 (1,347/1,348 tests passed). Migration now drops that index defensively. Last.fm archive flush and backup archive restore share album correction/mirroring: scoped alias lookup is cached per distinct artist/title within the page; explicit track decisions take priority; timestamps, hashes, and counts are not changed. Direct MusicBrainz recording writes use release-aware correction and archive promotion returns its actual persisted track. New regressions verify alias-only archive rows, manual null membership, unrelated artists, conflicting releases and unchanged timestamps. Pending fresh CI and performance validation.

Phase 40 final consistency review: CI 49087302833 at a5f7187 passed schema publication guard and all 1,348 JVM tests (191 suites, zero failures/errors/skips), including the indexed alias lookup. The new-track resolver previously returned the pre-insert Track, even when the DAO had applied an album correction; it now reads the persisted row by primary key before returning. Added a focused JVM regression and a production Room repository/resolver integration test. This costs one primary-key read for newly inserted tracks; existing-track resolution is unchanged. Fresh CI is required after this source change; no merge or release until verified.


Phase 40 final acceptance: PR #115 merged at `5c83911c8e9b9785fa5c40183ded0aedfd30453a`, identical tree `964c00d479d8721fcb5034e1fd7f50aebba0c95c` to tested head `8ecb89d`. CI 49087847729 SUCCESS: 1,349 JVM tests (191 suites), API 26 and 35 each 148 passed / 150 discovered (two separate AppResetBoundaryProbe cases skipped per API), zero failures or errors. All five AlbumAliasIntegrationTest cases, both AlbumOverrideBackupIntegrationTest cases, production historical migration 55/58/59/60/61 to 62 and observation backup tests passed on each emulator; schema parity, lint, debug assembly and browser checks passed. Main now has schema 62 and full backup format 13, not released. Physical-device timings, real provider replay and separate reset probes remain open; do not imply release acceptance.


### Phase 41 — expanded track and artist metadata overrides (isolated preparation)

Prepared on feature/manual-track-artist-metadata from the exact unmerged Phase 40 head 8ecb89d, without modifying PR #115. Proposed initial scope: track duration and artist genres/country/type, each independently locked, including null or empty values. Existing alias-backed title/name corrections, album membership and manual cover workflows remain the owners of those decisions. Provider IDs are identity evidence, not editable display fields. Migration 62→63 defaults all four new flags to false; no historical intent is inferred, no listening rows are rewritten. Ordinary full-row writes preserve current locks; artist country/genres narrow writers and track duration backfill honor the same rule. Use existing transactional edit/merge and restore boundaries, not a generic override framework. Explicit edits must merge only changed fields against the current row; target manual choices win on restore/merge, source explicit choices may transfer only into automatic fields. Unlocked fields retain their existing automatic behavior. Next: audit raw DAO/projection paths, integrate manual duration and artist metadata edit UI, source-lock propagation, and full backup v14 (legacy versions default automatic, reject incompatible exports), compiler-export schema 63 and run migration/round-trip/Android validation in a separate PR after #115 merges. Branch is incomplete and must not be published or merged.

Phase 41 implementation checkpoint: independent duration and artist genre/country/type locks now transfer during merges only into unlocked target fields, including null/empty values. Both restore modes retain local explicit choices and accept incoming explicit choices into automatic fields. Full backup format 14 carries flags on track/artist entities; pre-v14 export/read rejects non-default new locks rather than silently discarding them. Known artist/track search projections include the new columns. Regression fixtures cover codec round trips and local precedence; full projection audit, UI, genuine compiler schema 63 and CI validation are still pending. No publication.

Added a Room snapshot/restore test exercising both conflict modes, explicit empty fields, incoming lock transfer, legacy restore and repeated restoration. All new code and tests await compiler/CI validation.

Phase 41 UI checkpoint: genuine compiler schema 63 from CI 49089742716 artifact 16666346348, verified Git blob 3ebd8fa8cf98d091ba257692b4d4b7020bc615dd; initial CI stopped at the expected missing-export guard. Track duration and artist genre/country/type editors use existing detail overflow actions, album-editor dialog layout, independent lock controls, localized default strings, validation and explicit save/cancel. Transactional saves compare current/original/draft field values, preserve untouched concurrent changes, and notify stats after commit. The value/lock pair is one edit decision; explicit unlock retains current value when untouched. No listening rows rewritten. Full UI/locale/Android validation remains pending.

Phase 41 display consistency: canonical artist details and ranking metadata honor explicit null country instead of reintroducing a provider-derived country; both legacy artist ranking SQL paths respect the lock. Current canonical rows outrank cached country hints. Artist type is visible in the existing detail metadata line, successful editor saves refresh visible genres/country, and partial synthetic artist rows cannot open an editor for id 0. Added JVM country precedence regression. No change to track-level genre attribution or recorded listening events. Fresh CI and visual verification remain necessary.

Phase 41 CI 49090531630: actual XML artifact 16666188995 contains 1,368 tests in 192 suites, 1,350 passed and 18 failed (zero errors/skips). All failures are the shipped-schema upgrade fixture's explicit new-column default expectations: four non-null override flags correctly migrate to 0, but the test expected null because its expectation map omitted them. Added the four intended false defaults without changing the migration or weakening assertions. Schema parity and browser checks passed; assembly, lint and instrumentation were skipped after unit failure. Fresh CI required.


Phase 41 final acceptance: PR #117 merged at 3a31829c4ca5721b24fc9d391f4d7840872b9151; exact tested tree 83ab8573ae491cb7eef823eac4e92af79d58dc55. CI 49092329458 passed (1,368 JVM tests, 150 executed tests per API26/35, two skipped reset probes each; prior API35 modal timeout passed on retry). Schema 63 / backup v14 on main. No release.


### Phase 42 — power-aware tracking (isolated functional fix)

The handoff battery defect is reproduced in source: level-only critical checks and receiver recovery above 20% can pause tracking/desktop sync even on external power. Keep the existing inclusive 20% default rather than invent a new threshold; desktop retains its existing configurable threshold. A shared cached level/power snapshot uses monotonic time and the sticky battery intent, with plug/unplug broadcasts updating the cache immediately. Tracking receives actual critical-state transitions, finalizes active sessions on entering the unplugged critical state, and rescans both notifications and existing controllers when leaving it. No new foreground-service start is needed for the running receiver. Settings reports power-aware status and desktop sync shares the policy. Desktop watchdog remains a fallback when its receiver is not registered. New copy uses default string resources; existing translations need review. Phase 42 is an isolated source branch based on validated main, pending CI and physical plug/unplug acceptance; Phase 41 validation remains independent.

Standalone Kotlin validation: compiled BatteryPowerState.kt and BatteryCriticalTransitions directly with kotlinc; tested file Git blob 5a7d789e6049c11a3e302f2c19d46138e4610144 matches commit a65d53d. All 29,296 assertions passed (thresholds 5–50, levels 0–100, both power states; invalid/scaled readings and plugged precedence; 20,000 deterministic randomized transitions). This does not validate Android receiver dispatch, actual playback finalization, desktop server lifecycle, or screen rendering. Those need PR CI and physical-device acceptance.

Phase 42 daily overview: use absolute listening-time changes when yesterday's nonzero baseline is below one minute; a zero baseline with current activity is explicitly reported as no listening yesterday, never a fabricated percentage or unchanged label. A meaningful baseline retains percentage comparison. The share bar uses the actual unclamped ratio including 0/100% endpoints with overflow-safe arithmetic. A measured fixed top bar occupies its own layout space instead of overlaying scrolling content; trend text can wrap independently of the masthead label. New English default strings, including control accessibility labels, require translation review. This is display-only; no history or aggregation changes. Unit regression fixtures added; Android build/visual checks pending.

Phase 42 follow-up: custom palette tone previews now use the same resource mapping as the appearance tone picker, without changing persisted enum keys. MusicBrainz normal and relaxed recording search require exact normalized credited names (including combined credits and canonical/credited spelling) rather than substring/Jaccard artist similarity. A matching featured guest by itself is insufficient; unknown artist input is not proof of identity. Title scoring is unchanged; cover picker retains its existing safety matching. Added targeted negative/positive fixtures; missing/ambiguous provider credits may now remain unenriched rather than risk wrong identity. No historical metadata rewritten. Translation and broader provider replay remain open. Phase 41 CI 49092329458 independently verified 1368/1368 JVM tests (192 suites), zero failures/errors/skips; actual artifact 16667152810, including 252 schema upgrade and 4 metadata edit tests. Phase 42 not compiled yet.

Phase 42 independent CI 49093154478 passed on d0aa585: 1,357 JVM tests in 193 suites, API26/35 each 148 passed / 150 discovered with 2 reset probes skipped; actual XML artifacts 16667726792, 16667269621, 16668455228. Build, lint, instrumentation compile, schema parity, browser checks passed. Now integrated Phase 41; combined tree requires fresh CI before merge. Physical power transitions and visual acceptance remain outstanding.

Phase 42 final acceptance: PR #118 merged at 0e7aa63dcf742b0e25f4427b54060576e56c3c8c; exact tested tree ed0dfe71b033bb6ae402f7af79e31302fabf609d. CI 49097192088 passed (1,376 JVM tests, 150 executed tests per API26/35, two reset probes skipped each). Verified artifacts 16669142294, 16669701545, 16669438382. No release.


### Phase 43 — resource labels and locale packaging (isolated preparation)

Handoff's exact enum-label sites were still present on validated main. Constellation labels now map every InsightType to a string resource, including spoken labels and active selection, and allow two lines. Last.fm tier card headings, recommendation, descriptions and selection copy use resources while keeping stable tier identifiers. TempoCopyEngine hero subtitle no longer constructs copy from range.name; explicit Context resolves whole resource strings and period labels, with a separate all-time message. No call sites were found in HomeScreen/HomeViewModel or code search; compile still must verify the signature. CoachMark and Spotify close labels now use resources. Added ru to localeFilters, matching locales_config.xml. No auto-translation or changes to persisted enum values. Baseline key inventory on main 0f9384d: 1,935 default named <string> keys; de 763 missing (39.4%), fr 763 (39.4%), hu 1,078 (55.7%), pt 671 (34.7%), ru 566 (29.3%). Counts are unique named string keys, excluding plurals/arrays and not testing translation correctness. This patch adds 32 default keys; untranslated locales intentionally fall back to English. More localization, formatter consolidation and visual/large-font acceptance remain open. No release.

Phase 43 follow-up: Supported Apps rows use resource-backed action names including app identity, unrecognized-app policy, detected/never-tracked copy, locale-aware detection counts, and existing installed label. Last.fm connection screen reuses five translated resource keys, plus explicit username/hint and connect resources; restore top bar reuses translated Back/Skip. English settings import titles consistently use sentence case and Import from <provider> while file-format requirements remain in descriptions. No machine translation; existing localized keys retained. This is a focused follow-up, not complete removal of every hardcoded string. Independent CI 49094333986 passed at 205f63b before this follow-up; final combined acceptance and duration formatting remain pending.

Phase 43 integrated validated Phase 42 main; new combined CI required.
