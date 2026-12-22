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
