# Import Lab baseline

The first fixtures characterize current parsing behavior. All names and plays
are synthetic. Real account exports, credentials, and device identifiers do
not belong in the repository.

| Provider | Current baseline | Fixture status |
| --- | --- | --- |
| Apple Music | Legacy and recent CSV activity and daily aggregate detection | CSV fixtures with reviewed expected rows |
| Spotify | Legacy, extended array and NDJSON staging and row counts | Synthetic exports with reviewed TSV goldens and a seeded timestamp test |
| Deezer | Workbook columns, date systems, and malformed row counts | English 1900 and French 1904 fixture workbooks |
| YouTube Music | Archive recognition and subtitle roles | Mixed Takeout JSON and expected rows |
| Last.fm | Archive selection, cursor behavior and recent-tracks responses | Synthetic HTTP response bodies for current plays, past-end pages, private profiles and rate limits |
| Musicolet | Backup member accounting, deterministic reconstruction | Generated fixture archives and databases |
| Extension | Streamed row limits and record validation | Mixed camelCase and snake_case JSON with a row-count golden |

The Apple Music fixtures live under
`app/src/test/resources/import-lab/apple-music`. The golden columns retain
timestamps, source durations, offset, and playback classification separately.
A blank means the input field is absent. A classified row is distinct from a
committed event. These tests characterize the CSV reader and cannot establish
import idempotency or count parity after database reconciliation.

The YouTube Music fixture is passed through the real Takeout ZIP parser.
It preserves both classic and newer subtitle layouts in one member.

Run `./gradlew :app:testDebugUnitTest --tests '*AppleMusicFixtureTest'` in CI.
Only update a golden after reviewing the before and after rows against the
provider's source data and documenting the reason. Provider-wide goldens and a
baseline measurement of row accounting are still open.

## Input and reconciliation safeguards

- Apple Music reads UTF-8 and BOM-marked UTF-16 in its staged CSV files. Invalid
  encoding reports an unreadable file. The activity and metadata scans run before
  the first write. The archive pass still shares a 512 MiB expanded-byte budget
  across staged files and skipped members.
- YouTube Takeout has a 2 GiB expanded-byte budget per ZIP, including drained
  members. Its HTML path retains the smaller 80 MiB limit even when detected in
  a file with a JSON name. An oversized archive can retain completed members
  and report that the remaining history should be imported separately.
- The typed reconciliation table recognizes current producers and historical
  aliases. Android app IDs from the built-in tracking catalog keep their
  observed profile. Other labels remain in History and can reconcile within
  their own stream. They cannot replace or be replaced by a different source
  based only on timing. Some cross-source duplicates for custom players may
  remain until event provenance is explicit. No sources are rewritten.

## Apple Music row accounting and issue export

A completed run reports rows read, new plays, duplicate rows, reconciled
existing plays, non-playback activity, below-minimum plays, missing artist,
and invalid rows. Progress may also include rows buffered for a future
transaction. A cancelled run displays the last reported counters, which may
lag the reader.

The user can export a TSV of up to 512 parser and eligibility issues. Coordinates
are 1-based staged activity-file and data-row numbers. Blank separator rows
are ignored. Each line names a stable reason code. A final count records
additional issues beyond the sample. The export excludes artist and track
names, local paths, timestamps, and identifiers. Duplicate and replacement
decisions appear as totals because the database result does not attribute each
decision to an input row.

## Apple Music preview

The preview stages and scans the selected files without modifying the library.
It reports the eligible play count, date range in UTC, and temporary storage
used. It checks up to 200 eligible rows for exact matches against saved Apple
Music plays. The sample does not include proposed aliases, fuzzy cross-source
matches, or duplicates within the new selection. Import reads the selected
files again after confirmation and applies the full reconciliation policy.

## Spotify private sessions

Spotify export files may mark individual plays with `incognito_mode`. Both
extended export readers skip these rows before writing the staging file unless
the listener opts in for that import. The result counts skipped private plays
separately. Legacy account exports without the flag retain their normal behavior.
Spotify ZIP downloads can be selected directly. The importer reads recognized
history members, skips unrelated account files, and shares a byte and row
ceiling across the archive. Audiobook rows are counted separately and kept
out of music history. Offline plays retain their offline flag and use the
documented stream-end timestamp. Spotify describes the offline-mode timestamp
as a separate value. See [Spotify's data export documentation](https://support.spotify.com/us/article/understanding-your-data/).

Spotify API history reconstruction is still disabled. The agreed opt-in
requires estimating provenance and excluding estimates from time-of-day,
streak and session metrics before it is re-enabled.

## Last.fm duration

New imports, sync, and archive promotions use a stored track length, an available
provider length, or a cached enrichment length, including one supplied by
MusicBrainz. A missing length leaves the scrobble in history with no duration
or end-time estimate. This change does not schedule one network lookup per
scrobble or revise already imported rows.

## Last.fm sync gaps

Incremental sync freezes the end of the requested time window. A rate limit,
missing page, unreadable row or page cap keeps the previous cursor. A manual
sync reports the possible gap and the available recovery actions. Already
committed scrobbles survive retries and are deduplicated.

## Browser-extension inputs

Extension and Spotify imports share a byte budget enforced during reads.
Extension parsing checks cancellation even while processing malformed rows.
An export with exactly the supported number of rows now completes without a
truncation warning when no rows remain.

## Remaining gates

These changes cover part of I0 through I2 and I5. The broader fixture corpus,
cross-source and crash/resume matrix, previews for other providers, and uniform
byte ceilings still need work. Room 64 stores the manifest and per-event
provenance. Apple Music updates its
manifest and writes eligible events in the same SQLite transaction. Backups
with new provenance use wire format 15 to preserve the manifest and event
fields. Other backups still use format 14. Exact undo and process-death resume
still need recovery integration tests and transactional checkpoint support. The shared provider pipeline,
sync-gap reporting, large-import budgets and final audit remain open.

The owner chose existing provider-specific minimums, enrichment before an
unknown Last.fm duration, and retaining staged data only when resume needs it.
The Musicolet ceiling stays at 500,000 events. Deezer keeps its existing
timestamp interpretation until redacted reference exports are available.
The owner allows verified higher-confidence evidence to replace a measured
live play. Until provenance distinguishes comparable measurements and undo
can restore both the play and its observations, current matching stays in force.
