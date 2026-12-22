package me.avinas.tempo.data.local

import me.avinas.tempo.data.local.entities.ListeningEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningEventReconciliationTest {
    private fun play(
        source: String,
        timestamp: Long = 1_700_000_000_000L,
        duration: Long = 120_000L
    ) = ListeningImportPolicy.Play(
        timestamp = timestamp,
        endTimestamp = timestamp + duration,
        duration = duration,
        source = source,
        sessionId = null
    )

    @Test
    fun measuredExportWinsOverInferredTrackingInEitherOrder() {
        val live = ListeningEvent(
            track_id = 1L,
            timestamp = 1_700_000_000_000L,
            endTimestamp = 1_700_000_120_000L,
            playDuration = 120_000L,
            completionPercentage = 80,
            source = "com.spotify.music",
            trackingConfidence = "inferred"
        )
        val exported = live.copy(
            source = "com.spotify.music.import.json",
            trackingConfidence = null,
            durationBasis = "measured"
        )
        fun resolve(first: ListeningEvent, next: ListeningEvent): ListeningEvent {
            val old = ListeningEventReconciliation.Slot(
                ListeningImportPolicy.Play(first),
                existingId = 4L,
                trackId = 1L,
                trackingConfidence = first.trackingConfidence,
                durationBasis = first.durationBasis
            )
            val plan = ListeningEventReconciliation.plan(
                listOf(next),
                listOf(old),
                emptyMap(),
                false
            )
            if (plan.toDelete.isEmpty()) {
                assertTrue(plan.toInsert.isEmpty())
                return first
            }
            assertEquals(setOf(4L), plan.toDelete)
            assertTrue(plan.insertedObservations.single().any { it.play == old.play })
            return plan.toInsert.single()
        }
        for (confidence in listOf("estimated", "inferred", "player_reported", null)) {
            val event = live.copy(trackingConfidence = confidence)
            val winner = if (confidence == "estimated" ||
                confidence == "inferred"
            ) {
                exported
            } else {
                event
            }
            assertEquals(winner, resolve(event, exported))
            assertEquals(winner, resolve(exported, event))
            for (batch in listOf(listOf(event, exported), listOf(exported, event))) {
                val result = ListeningEventReconciliation.plan(
                    batch,
                    emptyList(),
                    emptyMap(),
                    false
                )
                assertEquals(listOf(winner), result.toInsert)
            }
        }
        assertEquals(live, resolve(live, exported.copy(durationBasis = null)))
    }

    @Test fun closestCandidateRespectsDirectTrackCompatibility() {
        val candidates = ListeningEventReconciliation.Candidates(
            equivalentByTrackId = mapOf(10L to listOf(10L))
        )
        candidates.add(
            ListeningEventReconciliation.Slot(
                play = play("com.spotify.music.import.json"),
                existingId = 7L,
                trackId = 20L
            )
        )

        assertNull(candidates.closest(10L, play("com.spotify.music")))
    }

    @Test fun higherAuthorityIncomingPlayCanReplaceImport() {
        val old = ListeningEventReconciliation.Slot(
            play = play("com.spotify.music.import.json"),
            existingId = 11L,
            trackId = 10L
        )

        assertTrue(
            ListeningEventReconciliation.shouldReplace(
                conflict = old,
                incoming = play("com.spotify.music"),
                replaceExistingOnMatch = false
            )
        )
    }

    @Test fun sameAuthorityReplacementRequiresExplicitReplaceAndSameSource() {
        val old = ListeningEventReconciliation.Slot(
            play = play("com.spotify.music.import.json"),
            existingId = 11L,
            trackId = 10L
        )
        val same = play("com.spotify.music.import.json")
        assertFalse(
            ListeningEventReconciliation.shouldReplace(
                conflict = old,
                incoming = same,
                replaceExistingOnMatch = false
            )
        )
        assertTrue(
            ListeningEventReconciliation.shouldReplace(
                conflict = old,
                incoming = same,
                replaceExistingOnMatch = true
            )
        )
    }

    @Test fun sharedCandidatePartitionsDoNotDependOnMinimumAliasId() {
        fun event(track: Long) = ListeningEvent(
            track_id = track,
            timestamp = 1000L,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val aliases = mapOf(
            1L to listOf(1L, 3L),
            2L to listOf(2L, 3L),
            4L to listOf(4L, 5L),
            6L to emptyList()
        )
        val events = listOf(event(2), event(1), event(4), event(6))
        val groups = ListeningEventReconciliation.partition(events, aliases)
        assertEquals(
            setOf(setOf(1L, 2L), setOf(4L), setOf(6L)),
            groups.map { group -> group.map { it.track_id }.toSet() }.toSet()
        )
        assertEquals(4, groups.sumOf { it.size })
        // Sharing a partition must not make incompatible anchors equivalent.
        val plan = ListeningEventReconciliation.plan(groups.first(), emptyList(), aliases, false)
        assertEquals(2, plan.toInsert.size)
        assertEquals(0, plan.skipped)
    }

    @Test fun sparseEventsProduceSeparateDatabaseWindows() {
        val first = ListeningEvent(
            track_id = 1L,
            timestamp = 1_700_000_000_000L,
            playDuration = 120_000L,
            completionPercentage = 100,
            source = "com.spotify.music.import.json"
        )
        val second = first.copy(timestamp = first.timestamp + 86_400_000L)

        assertEquals(2, ListeningEventReconciliation.windows(listOf(first, second)).size)
    }

    @Test fun planReplacesLowerAuthorityExistingPlay() {
        val incoming =
            ListeningEvent(
                track_id = 10L,
                timestamp = 1_700_000_000_000L,
                playDuration = 120_000L,
                completionPercentage = 100,
                source = "com.spotify.music"
            )
        val existing =
            ListeningEventReconciliation.Slot(
                play = play("com.spotify.music.import.json"),
                existingId = 11L,
                trackId = 10L
            )

        val plan =
            ListeningEventReconciliation.plan(
                incomingEvents = listOf(incoming),
                existingSlots = listOf(existing),
                equivalentByTrackId = mapOf(10L to listOf(10L)),
                replaceExistingOnMatch = false
            )

        assertEquals(listOf(incoming), plan.toInsert)
        assertEquals(setOf(11L), plan.toDelete)
        assertEquals(0, plan.skipped)
    }

    @Test fun planKeepsHigherAuthorityExistingPlay() {
        val incoming =
            ListeningEvent(
                track_id = 10L,
                timestamp = 1_700_000_000_000L,
                playDuration = 120_000L,
                completionPercentage = 100,
                source = "com.spotify.music.import.json"
            )
        val existing =
            ListeningEventReconciliation.Slot(
                play = play("com.spotify.music"),
                existingId = 11L,
                trackId = 10L
            )

        val plan =
            ListeningEventReconciliation.plan(
                incomingEvents = listOf(incoming),
                existingSlots = listOf(existing),
                equivalentByTrackId = mapOf(10L to listOf(10L)),
                replaceExistingOnMatch = true
            )

        assertTrue(plan.toInsert.isEmpty())
        assertTrue(plan.toDelete.isEmpty())
        assertEquals(1, plan.skipped)
    }

    @Test fun measuredNonSpotifyLiveSearchFindsEarlierOverlappingExport() {
        val start = 1_700_000_000_000L
        val old = ListeningEventReconciliation.Slot(
            play("com.apple.android.music.import.csv", start, 180000L),
            1L,
            10L
        )
        val live = ListeningEvent(
            track_id = 10L,
            timestamp = start + 80000L,
            endTimestamp = start + 260000L,
            playDuration = 180000L,
            completionPercentage = 100,
            source = "com.apple.android.music"
        )
        assertTrue(start in ListeningEventReconciliation.windows(listOf(live)).single())
        val plan = ListeningEventReconciliation.plan(listOf(live), listOf(old), emptyMap(), false)
        assertEquals(setOf(1L), plan.toDelete)
        assertEquals(listOf(live), plan.toInsert)
    }

    @Test fun oneMeasuredPlayCannotSuppressTwoDistinctScrobblesInOneBatch() {
        val start = 1_700_000_000_000L
        val existing = ListeningEventReconciliation.Slot(play("com.spotify.music", start), 1L, 10L)
        val first = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val second = first.copy(timestamp = start + 2000L)
        val plan = ListeningEventReconciliation.plan(
            listOf(first, second),
            listOf(existing),
            emptyMap(),
            false
        )
        assertEquals(listOf(second), plan.toInsert)
        assertEquals(1, plan.skipped)
        assertTrue(plan.toDelete.isEmpty())
    }

    @Test fun equallyCloseDistinctCandidatesAreNotArbitrarilyDeleted() {
        val start = 1_700_000_000_000L
        val oldA = ListeningEventReconciliation.Slot(play("fm.last.import", start - 2000L), 1L, 10L)
        val oldB = ListeningEventReconciliation.Slot(play("fm.last.import", start + 2000L), 2L, 10L)
        val live = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 120000L,
            completionPercentage = 100,
            source = "com.spotify.music"
        )
        val plan = ListeningEventReconciliation.plan(
            listOf(live),
            listOf(oldA, oldB),
            emptyMap(),
            false
        )
        assertEquals(listOf(live), plan.toInsert)
        assertEquals(0, plan.skipped)
        assertTrue(plan.toDelete.isEmpty())
    }

    @Test fun differentSourceStreamsMayMatchOneMeasuredPlay() {
        val start = 1_700_000_000_000L
        val existing = ListeningEventReconciliation.Slot(play("com.spotify.music", start), 1L, 10L)
        val lastFm = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val spotify = lastFm.copy(source = "com.spotify.music.import", timestamp = start + 120000L)
        val plan = ListeningEventReconciliation.plan(
            listOf(lastFm, spotify),
            listOf(existing),
            emptyMap(),
            false
        )
        assertEquals(2, plan.skipped)
        assertTrue(plan.toInsert.isEmpty())
    }

    @Test fun planCollapsesEquivalentIncomingDuplicatesWithinBatch() {
        val first =
            ListeningEvent(
                track_id = 10L,
                timestamp = 1_700_000_000_000L,
                playDuration = 120_000L,
                completionPercentage = 100,
                source = "com.spotify.music.import.json"
            )
        val duplicate = first.copy(id = 99L)

        val plan =
            ListeningEventReconciliation.plan(
                incomingEvents = listOf(first, duplicate),
                existingSlots = emptyList(),
                equivalentByTrackId = mapOf(10L to listOf(10L)),
                replaceExistingOnMatch = false
            )

        assertEquals(1, plan.toInsert.size)
        assertTrue(plan.toDelete.isEmpty())
        assertEquals(1, plan.skipped)
    }

    @Test fun recordedClaimsSurviveSeparatePlanningCalls() {
        val start = 1_700_000_000_000L
        val live = ListeningEventReconciliation.Slot(play("com.spotify.music", start), 1L, 10L)
        val first = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val second = first.copy(timestamp = start + 2_000L)
        val initial = ListeningEventReconciliation.plan(
            listOf(first),
            listOf(live),
            emptyMap(),
            false
        )
        assertEquals(1, initial.skipped)
        val repeat = ListeningEventReconciliation.plan(
            listOf(first),
            listOf(live),
            emptyMap(),
            false,
            initial.retainedObservations
        )
        assertEquals(1, repeat.skipped)
        val next = ListeningEventReconciliation.plan(
            listOf(second),
            listOf(live),
            emptyMap(),
            false,
            repeat.retainedObservations
        )
        assertEquals(listOf(second), next.toInsert)
        assertEquals(0, next.skipped)
        assertEquals(initial.retainedObservations, next.retainedObservations)
    }

    @Test fun replacementCarriesOriginalAndPreviouslyCorroboratingEvidence() {
        val start = 1_700_000_000_000L
        val old = ListeningEventReconciliation.Slot(
            play("com.spotify.music.import.json", start),
            1L,
            10L
        )
        val first = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val initial = ListeningEventReconciliation.plan(
            listOf(first),
            listOf(old),
            emptyMap(),
            false
        )
        val live = first.copy(
            source = "com.spotify.music",
            playDuration = 120_000L,
            endTimestamp = start + 120_000L,
            sessionId = "live"
        )
        val replacement = ListeningEventReconciliation.plan(
            listOf(live),
            listOf(old),
            emptyMap(),
            false,
            initial.retainedObservations
        )
        assertEquals(setOf(1L), replacement.toDelete)
        assertEquals(listOf(live), replacement.toInsert)
        assertTrue(replacement.retainedObservations.isEmpty())
        val evidence = replacement.insertedObservations.single()
        assertTrue(ListeningEventReconciliation.observationKey(10L, old.play) in evidence)
        assertTrue(
            ListeningEventReconciliation.observationKey(10L, ListeningImportPolicy.Play(first)) in
                evidence
        )
        val survivor = ListeningEventReconciliation.Slot(ListeningImportPolicy.Play(live), 2L, 10L)
        val next = first.copy(timestamp = start + 2_000L)
        val replay = ListeningEventReconciliation.plan(
            listOf(first, next),
            listOf(survivor),
            emptyMap(),
            false,
            mapOf(2L to evidence)
        )
        assertEquals(listOf(next), replay.toInsert)
        assertEquals(1, replay.skipped)
    }

    @Test fun exactRecordedObservationOutranksCloserTemporalCandidate() {
        val start = 1_700_000_000_000L
        val first = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val owner = ListeningEventReconciliation.Slot(
            play("com.spotify.music", start + 20_000L),
            1L,
            10L
        )
        val nearer = ListeningEventReconciliation.Slot(play("com.spotify.music", start), 2L, 10L)
        val evidence = ListeningEventReconciliation.observationKey(
            10L,
            ListeningImportPolicy.Play(first)
        )
        val plan = ListeningEventReconciliation.plan(
            listOf(first),
            listOf(owner, nearer),
            emptyMap(),
            false,
            mapOf(1L to setOf(evidence))
        )
        assertEquals(1, plan.skipped)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(mapOf(1L to setOf(evidence)), plan.retainedObservations)
    }

    @Test fun conflictingRecordedOwnersRetainIncomingObservation() {
        val start = 1_700_000_000_000L
        val event = ListeningEvent(
            track_id = 10L,
            timestamp = start,
            playDuration = 0L,
            completionPercentage = 0,
            source = "fm.last.import"
        )
        val a = ListeningEventReconciliation.Slot(play("com.spotify.music", start), 1L, 10L)
        val b = a.copy(existingId = 2L)
        val evidence = ListeningEventReconciliation.observationKey(
            10L,
            ListeningImportPolicy.Play(event)
        )
        val plan = ListeningEventReconciliation.plan(
            listOf(event),
            listOf(a, b),
            emptyMap(),
            false,
            mapOf(1L to setOf(evidence), 2L to setOf(evidence))
        )
        assertEquals(listOf(event), plan.toInsert)
        assertEquals(0, plan.skipped)
        assertTrue(plan.toDelete.isEmpty())
    }

    @Test
    fun unknownAndKnownSourcesNeverReplaceEachOther() {
        val known = play("com.spotify.music")
        val unknown = play("com.example.customplayer")
        for ((existing, incoming) in listOf(known to unknown, unknown to known)) {
            val slot = ListeningEventReconciliation.Slot(existing, existingId = 42L, trackId = 7L)
            val candidates = ListeningEventReconciliation.Candidates(emptyMap()).apply { add(slot) }
            assertNull(candidates.closest(7L, incoming))
            assertFalse(ListeningEventReconciliation.shouldReplace(slot, incoming, false))
            assertFalse(ListeningEventReconciliation.shouldReplace(slot, incoming, true))
        }
    }
}
