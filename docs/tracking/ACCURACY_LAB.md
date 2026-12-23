# Tracking Accuracy Lab

The lab runs the production playback session with separate controllable wall
and elapsed clocks. The inputs are synthetic and contain no account data or
recording metadata. It replays 64 seeded position and pause traces twice and
compares listening time, pause time, coverage, and saved wall-clock coordinates.
A separate 48-case matrix covers six play lengths, four pause lengths and
forward or backward wall-clock corrections. It checks measured play and pause
time, completion bounds, and event window ordering. These combinations do
not establish device behavior or cover the full real-player scenario list.
A session-edge test also exports and replays pause and resume records through
the production session with a virtual clock and a backward wall-clock jump.
It does not reconstruct unrecorded player identity or position history.

Elapsed time determines listening, paused time, playback progress sanity, and
the recent-play window. Live events retain the timezone offset at session
start, including DST at that instant. The captured start remains part of the deduplication
key. A forward clock jump caps the saved end at the projected elapsed end.
A backward correction can temporarily leave the original timestamp ahead
of the corrected wall clock. Preserving that start prevents crash recovery
from duplicating a play under a different identity.

Settings presents the most recent observed listener disconnection or reconnect
window from existing local lifecycle timestamps. It does not infer missing plays
from quiet callbacks or collect additional player metadata.

## Local trace capture

In Settings, open Data & diagnostics and enable **Record a tracking trace**.
Tempo retains the latest 1,024 signals in process memory. Turning the switch
off or restarting the app clears that recording. **Save tracking trace** opens
the system document picker to save a JSON Lines snapshot. Tempo never uploads
the trace automatically.

The first line contains `version` and `dropped`. Each later line includes
`elapsed_ms`, `wall_delta_ms`, and `event`. Playback state callbacks can
also carry `state`, `position_ms`, and `speed`. The clocks are relative
to the start of recording. The trace covers music notifications, media
callbacks, battery policy transitions, and listener and service lifecycle.
It omits song metadata, package and device identifiers, and absolute clock
values. The synthetic replay suite remains the source of deterministic
session fixtures.

An observed listener disconnect triggers rebind requests at 0, 15, and 60
seconds while notification access remains enabled. A successful reconnect
cancels pending attempts. The virtual-time tests cover that request schedule.
Actual recovery depends on Android rebinding the listener.

While recording, Tempo also samples Android's aggregate music activity.
A trace marks when music activity overlaps a listener disconnect, and when
that overlap ends. The signal can include activity from an untracked app.
Tempo uses these markers for diagnostics without writing listening events.
Activity before service creation or after service teardown is outside the
capture window. While tracing, a separate marker identifies periods when music
is active, the listener is connected, and no Tempo session is playing. This
is an observation rather than proof of a missed play. Other apps, unsupported
players, remote playback, and timing between callbacks can all produce it.
The report shows completed observed intervals and whether one remains open.

Trace capture also previews a primary player when local sessions overlap.
The most recently resumed session is the candidate. Ties keep the prior
candidate when possible, and the trace records only the number of active
sessions when the decision or count changes. This evaluates the rule
without changing how Tempo counts plays.

For supported YouTube players, a trace also marks when the proposed
metadata cleaner would produce a different title or artist. The candidate
preserves version qualifiers and needs album or recording evidence before
changing how Tempo links a play to a track. The trace contains only the
marker.

Run `python3 scripts/summarize_tracking_trace.py tempo-tracking-trace.jsonl`
to measure the observed disconnect windows and their overlap with Android's
music activity. The report separates incomplete windows and reports dropped
records explicitly.

The device oracle, real-title corpus, app and OEM validation, and rollout
of playback arbitration remain open.

## Capture and reconciliation checks

History shows inferred notification plays and estimated recovery plays by
default. The playback filter can hide those rows. Legacy rows with unknown
provenance stay visible. Filtering runs before pagination.

The reconciliation suite exercises both arrival orders and both batch orders.
A matched first-party export with a positive measured duration takes precedence
over an inferred or recovered Android play. Player-reported Android plays and
legacy rows keep their existing precedence. Source observations survive a
replacement. The match window and the identity of each source observation
stay independent of this decision.

The journal requests a checkpoint every ten seconds during playback and every
thirty seconds while paused. It skips writes for identical snapshots. The
virtual-time test measures the scheduled checkpoint. Real process loss also
depends on storage latency and Android scheduling.

## Device evidence still needed

Use the same playback sequence with trace recording disabled and enabled.
Record Android version, device, player version, charging state, elapsed time,
energy usage and the known play boundaries alongside each redacted export.
Compare captured plays against that reference for recall, extra plays, and
median and 95th percentile duration error. Measure the delay to History and
the last durable checkpoint separately. A trace only covers the interval
when the service was running. Count dropped records and incomplete intervals
separately when evaluating outages. The JSON report marks a ring with evicted
records as `trace_truncated`. A false value only means the ring did not evict
records, it does not prove capture covered the entire device run.

The trace and synthetic test results alone cannot establish the field targets.
The per-player matrix needs real recordings and the YouTube preview needs a
reviewed corpus of 1,000 titles before promotion.

## Comparing a scripted run

Use `python3 scripts/summarize_tracking_trace.py trace.jsonl --reference plays.jsonl`.
The optional reference file contains one JSON object per independently matched
play, in milliseconds. Match each observed play to at most one reference.
Keep observations in capture order. Use an empty list for missed plays and
a null expectation for unrelated extra plays.

```jsonl
{"expected_ms":60000,"observed_ms":[61000,61000]}
{"expected_ms":30000,"observed_ms":[]}
{"expected_ms":null,"observed_ms":[32000]}
```

Recall divides matched references by expected plays. Extra rate divides
duplicates and unmatched plays by observed plays. Duration error uses the
first matching observation and reports the median and nearest-rank p95.
An undefined metric is null. The trace report flags changes of at least one
second in wall time relative to elapsed time between consecutive samples.
All outage intervals use elapsed time.

## Session replay and field checks

Start recording before starting playback. Each new session gets a temporary
number scoped to that recording. Sessions that were already open have no
number and do not contribute to the finalization counter. A start carries the
initial playing state (1 for playing, 0 for paused) and any recovered duration.
The summary adds the elapsed intervals between resume and pause edges, then
compares this total with the duration finalized before persistence. A difference
can reflect duration capping or the time between measurement and recording.
Finalization does not establish that Room committed a play. A missing start
or missing finalization is reported separately. Short plays can end without
finalization. Ring eviction can leave only part of a session.

While enabled, Diagnostics displays counts since recording began. The export
covers only the retained ring. Player callbacks may indicate remote playback
and zero reported volume on adjustable routes. Neither signal establishes
audibility. Power events carry battery percentage at recording start and
policy changes. Shadow excess time sums the elapsed time for each simultaneous
player beyond the first between observed overlap edges. Open intervals have
no assumed end. These observations leave playback counting rules unchanged.

History shows the latest listener interruption with an expandable list of up
to 20 recent interruptions on this installation. Only start and reconnect
timestamps are retained. A listener interruption can occur during silence.
An abrupt process death without a disconnect callback can leave no marker.

For scheduled CI, the clock test adds 256 random seeds to the 64 fixed seeds.
To check reviewed YouTube metadata, set the test environment variable
`TEMPO_REVIEWED_TITLES` to a local UTF-8 TSV with no header. Each row contains
input title, input artist, expected title and expected artist. The test
requires at least 1,000 distinct input pairs and 99% exact pair accuracy.
Without that corpus the check is skipped. Keep the file outside the repository.

For an audit, add `--measurements device.jsonl` to the reference command.
Record independent observations from the same run. Use one or more fields per
row, omit unknown measurements and report zero only after checking.

| Field | Observation |
| --- | --- |
| `detection_ms` | Audible outage onset to first detection |
| `recovery_or_nudge_ms` | Outage onset to recovery or a visible prompt |
| `kill_loss_ms` | Known listening time lost after forced termination and recovery |
| `history_delay_ms` | Playback end to visible persisted play |
| `order_mismatches` | Different outcomes when reversing matched live and import order |
| `unexplained_gaps` | Known outages without a corresponding explanation |

The report evaluates worst observed values alongside the independent play
comparison and labels missing evidence unmeasured. Keep results separate by
player version, OEM, Android API and power state. Repeat each matrix cell
after player updates. Exclude truncated traces from field certification.
The report marks every target `invalid_trace` when records were evicted, even
if an individual measurement would otherwise meet its threshold. The value
remains visible for diagnosis; a fresh complete capture is needed to certify it.

To collect results across player and OEM combinations without publishing the
recordings, run `python3 scripts/tracking_coverage.py manifest.json`. The local
manifest has `version: 1` and a `runs` array. Each run names `player`,
`player_version`, `oem`, `android_version`, `power_state`, and the local
`trace`, `reference`, and `measurements` file paths. Paths are relative to the
manifest. Empty manifests and missing runs do not imply coverage; incomplete,
failed and truncated evidence cannot pass. A passing run only describes its
supplied samples; it does not certify the full player or OEM. Use independently observed ground
truth, not inferred plays, for the reference and measurements files.

## Metadata callback fallback

While a tracked session is playing, the existing position poll samples the
controller's current title at most once every ten seconds. If the same changed
title is observed twice at least ten seconds apart, Tempo rechecks the current
controller and session on the main thread before using the existing transition
logic. Missing, paused, changing, or reverted metadata does not trigger the
fallback. A fresh Spotify broadcast retains precedence. This adds a metadata
read while playback is active. Its battery impact and behavior on physical
players need measurement. It cannot recover a transition if the process or
polling coroutine is not running.

Unexpected exceptions from a polling iteration are logged and retried after
two seconds; cancellation still stops the coroutine. This does not recover a
poll that is blocked indefinitely or identify why the observed device stalled.
