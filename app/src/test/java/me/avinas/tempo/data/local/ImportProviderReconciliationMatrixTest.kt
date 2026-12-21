package me.avinas.tempo.data.local

import me.avinas.tempo.data.local.entities.ListeningEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportProviderReconciliationMatrixTest {
    private val start = 1_700_000_000_000L
    private val sources = listOf(
        "com.spotify.music",
        "desktop:fixture",
        "com.spotify.music.import.json",
        "com.spotify.music.import",
        "com.deezer.music.import.xlsx",
        SourceAuthority.APPLE_MUSIC_EXPORT,
        "com.google.android.apps.youtube.music.import.json",
        "fm.last.import",
        "fm.last.import.promoted",
        "in.krosbits.musicolet.import.reconstructed",
        "com.spotify.music.import.reconstructed",
        "com.example.unknown-player"
    )

    @Test
    fun matchingPairsHaveTheSamePlayCountAndPreserveBothSourcesInEitherOrder() {
        for ((index, source) in sources.withIndex()) {
            for (other in sources.drop(index + 1)) {
                val first = event(source)
                val second = event(other)
                val firstPlay = ListeningImportPolicy.Play(first)
                val secondPlay = ListeningImportPolicy.Play(second)
                val forwardDistance = ListeningImportPolicy.matchDistance(firstPlay, secondPlay)
                val backwardDistance = ListeningImportPolicy.matchDistance(secondPlay, firstPlay)
                val pair = "$source / $other"
                assertEquals(pair, forwardDistance, backwardDistance)

                val results = listOf(apply(first, second), apply(second, first))
                for ((kept, sourcesSaved) in results) {
                    assertEquals(
                        pair,
                        setOf(observationKey(first), observationKey(second)),
                        sourcesSaved
                    )
                    if (forwardDistance == null) {
                        assertEquals(pair, setOf(first, second), kept.toSet())
                    } else {
                        assertEquals(pair, 1, kept.size)
                        assertEquals(
                            pair,
                            maxOf(firstPlay.authority, secondPlay.authority),
                            ListeningImportPolicy.Play(kept.single()).authority
                        )
                    }
                }
            }
        }
    }

    @Test
    fun noImportSourceReplacesMeasuredAndroidPlaybackWithoutMoreEvidence() {
        val live = event("com.spotify.music")
        for (source in sources.filter { SourceAuthority.profile(it).isImport }) {
            val (kept, _) = apply(live, event(source))
            assertTrue(source, live in kept)
            assertTrue(source, live in apply(event(source), live).first)
        }
    }

    private fun observationKey(event: ListeningEvent) = ListeningEventReconciliation.observationKey(
        event.track_id,
        ListeningImportPolicy.Play(event)
    )

    private fun apply(
        existing: ListeningEvent,
        incoming: ListeningEvent
    ): Pair<List<ListeningEvent>, Set<ListeningEventReconciliation.Observation>> {
        val localId = 7L
        val slot = ListeningEventReconciliation.Slot(
            ListeningImportPolicy.Play(existing),
            existingId = localId,
            trackId = existing.track_id
        )
        val plan = ListeningEventReconciliation.plan(
            incomingEvents = listOf(incoming),
            existingSlots = listOf(slot),
            equivalentByTrackId = mapOf(existing.track_id to listOf(existing.track_id)),
            replaceExistingOnMatch = false
        )
        val surviving = listOf(existing).filterNot { localId in plan.toDelete } + plan.toInsert
        val evidence = surviving.map(::observationKey).toSet() +
            plan.retainedObservations.values.flatten() + plan.insertedObservations.flatten()
        return surviving to evidence
    }

    private fun event(source: String): ListeningEvent {
        val recent = source == "com.spotify.music.import"
        return ListeningEvent(
            track_id = 1L,
            timestamp = if (recent) start + 60_000L else start,
            playDuration = if (recent) 0L else 60_000L,
            completionPercentage = 0,
            source = source,
            endTimestamp = if (recent) null else start + 60_000L
        )
    }
}
