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

The device oracle, opt-in runtime traces, capture resilience, playback
arbitration, metadata corpus, and app/OEM validation remain open.
