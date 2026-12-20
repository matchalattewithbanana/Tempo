# 0002. Preserve the evidence behind each play

Accepted. This records the existing [import policy](../../app/src/main/java/me/avinas/tempo/data/local/ListeningImportPolicy.kt).

## Context

A track can appear in a live Android session, a Spotify recent-history response
and an extended export. The recent-history timestamp establishes that a play
occurred. The catalog length cannot tell us how much of it the listener heard.
For example, a listener can skip a five-minute song after twenty seconds.

## Decision

Keep source identity, timestamps, duration and session identity available to
reconciliation. Preserve the distinction between a point observation and a
measured interval. Count listening time only when the source supports it.
When adding a provider, document what its timestamp means and where its
duration comes from before assigning it a source authority.

Use a bounded indexed search for possible matches. The search window selects
candidates. Matching still requires the policy's identity and timing checks.
The same measured interval can overlap an earlier import even when the start
times differ by more than a minute.

## Consequences

Play counts can rise while total listening time stays the same. The
[history quality report](../HISTORY_DATA_QUALITY.md) explains the distinction
and the separate repair operation for legacy records.

When reviewing a new import path, verify both import orders against a live
observation, repeated imports of the same file, and two consecutive plays of
the same track. Check surviving timestamps, durations and sources as well as
the row count. A correct row count alone can hide lost listening time.
