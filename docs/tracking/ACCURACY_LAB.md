# Tracking Accuracy Lab

The lab runs the production playback session with separate controllable wall
and elapsed clocks. The inputs are synthetic and contain no account data or
recording metadata. It replays 64 seeded position and pause traces twice and
compares listening time, pause time, coverage, and saved wall-clock coordinates.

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
capture window.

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
separately when evaluating outages.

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
