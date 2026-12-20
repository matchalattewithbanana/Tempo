# 0001. Tie Compose state collection to the screen lifecycle

Accepted in [#247](https://github.com/matchalattewithbanana/Tempo/pull/247).

## Context

A composable can stay in composition while its activity or navigation entry is
stopped. Listening to progress, artwork or preview updates during that time can
keep UI subscriptions active even though the screen cannot display them.

## Decision

Read observable Android screen state with `collectAsStateWithLifecycle()` using
the local lifecycle owner and the default `STARTED` threshold. Prefer a
`StateFlow` when the screen needs the latest value as soon as collection resumes.
For other flows, provide an explicit initial value that represents the actual
loading state.

Keep recording and import work independent of UI subscriptions.
[MusicTrackingService](../../app/src/main/java/me/avinas/tempo/service/MusicTrackingService.kt)
owns tracking. For example, a Spotify import runs in
[SpotifyJsonImportWorker](../../app/src/main/java/me/avinas/tempo/worker/SpotifyJsonImportWorker.kt)
while the [screen](../../app/src/main/java/me/avinas/tempo/ui/spotify/SpotifyJsonImportScreen.kt)
observes its state.

## Consequences

Collection stops below `STARTED`. The producer may continue running. On return,
the screen can skip intermediate values and render the latest state. A one-time
event sent while stopped can be lost if its stream has no replay. Represent
outcomes that require acknowledgement as pending state and clear them after
handling. Avoid starting durable work from a collector that restarts on resume.

When reviewing a new flow, background the screen during work and return after
completion. Check that the result is visible, that returning twice does not
start a second job, and that navigating back restores the intended selection.
The collection counter in `scripts/debt_report.py` only scans the UI package.
Review activity subscriptions separately.
