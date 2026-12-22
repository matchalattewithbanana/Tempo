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

The device oracle, audio activity cross-check, playback arbitration,
metadata corpus, and app and OEM validation remain open.
