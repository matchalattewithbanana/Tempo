package me.avinas.tempo.data.importexport

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestoreStagingStoreInstrumentedTest {
    private lateinit var file: File
    private lateinit var store: RestoreStagingStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "restore-stage-test-${UUID.randomUUID()}.db")
        store = RestoreStagingStore(file)
    }

    @After
    fun tearDown() {
        runCatching { store.closeAndDelete() }
        file.delete()
    }

    @Test
    fun roundTripsListeningAndArchiveRowsWithoutJsonReparse() = runBlocking {
        val event =
            ListeningEvent(
                track_id = 42L,
                timestamp = 1_700_000_000_123L,
                playDuration = 183_456L,
                completionPercentage = 87,
                source = "com.spotify.music",
                wasSkipped = false,
                isReplay = true,
                estimatedDurationMs = 210_000L,
                pauseCount = 2,
                sessionId = "session-1",
                endTimestamp = 1_700_000_183_579L,
                totalPauseDurationMs = 2_100L,
                seekCount = 1,
                positionUpdatesCount = 17,
                wasInterrupted = true,
                volumeLevel = 7,
                contentFingerprint = "ignored-on-restore",
                tzOffsetMinutes = 330
            )
        val blob = byteArrayOf(1, 2, 3, 4, 5)
        val archive =
            ScrobbleArchive(
                trackHash = "hash",
                trackTitle = "Track",
                artistName = "Artist",
                artistNameNormalized = "artist",
                albumName = null,
                musicbrainzId = "mbid",
                timestampsBlob = blob,
                playCount = 3,
                firstScrobble = 1_600_000_000_000L,
                lastScrobble = 1_700_000_000_000L,
                albumArtUrl = "https://example.invalid/art.jpg",
                wasLoved = true,
                importId = 8L,
                createdAt = 11L,
                updatedAt = 12L
            )

        store.writeBatch {
            store.stage(event)
            store.stage(archive)
        }

        val events = mutableListOf<ListeningEvent>()
        store.forEachEvent { events.add(it) }
        assertEquals(1, events.size)
        assertEquals(event.copy(id = 0, contentFingerprint = null), events.single())

        val archives = mutableListOf<ScrobbleArchive>()
        store.forEachArchiveRow { archives.add(it) }
        assertEquals(1, archives.size)
        val restored = archives.single()
        assertEquals(0L, restored.id)
        assertEquals(archive.trackHash, restored.trackHash)
        assertEquals(archive.trackTitle, restored.trackTitle)
        assertEquals(archive.artistName, restored.artistName)
        assertEquals(archive.artistNameNormalized, restored.artistNameNormalized)
        assertNull(restored.albumName)
        assertEquals(archive.musicbrainzId, restored.musicbrainzId)
        assertEquals(archive.playCount, restored.playCount)
        assertEquals(archive.firstScrobble, restored.firstScrobble)
        assertEquals(archive.lastScrobble, restored.lastScrobble)
        assertEquals(archive.albumArtUrl, restored.albumArtUrl)
        assertEquals(archive.wasLoved, restored.wasLoved)
        assertEquals(archive.importId, restored.importId)
        assertEquals(archive.createdAt, restored.createdAt)
        assertEquals(archive.updatedAt, restored.updatedAt)
        assertArrayEquals(blob, restored.timestampsBlob)
    }

    @Test
    fun preservesCrossTrackEvidenceAndSeparatesOwners() = runBlocking {
        val first = ListeningEvent(
            track_id = 1,
            timestamp = 1000,
            playDuration = 500,
            completionPercentage = 50,
            source = "test"
        )
        val second = first.copy(timestamp = 2000)
        val evidence = BackupListeningObservation(2, "provider", 1200, 500, null, "")
        store.writeBatch {
            store.stage(first, listOf(evidence))
            store.stage(second)
        }
        val rows = mutableListOf<Pair<ListeningEvent, List<BackupListeningObservation>>>()
        store.forEachEventWithEvidence { event, observations -> rows.add(event to observations) }
        assertEquals(listOf(first to listOf(evidence), second to emptyList()), rows)
        assertEquals(true, store.claimOwner(42))
        assertEquals(false, store.claimOwner(42))
        assertEquals(true, store.isOwnerClaimed(42))
    }

    @Test
    fun preservesTrackingProvenanceInStagedRestore() = runBlocking {
        val legacy = ListeningEvent(
            track_id = 1,
            timestamp = 1000,
            playDuration = 95_000,
            completionPercentage = 50,
            source = "com.spotify.music"
        )
        val tracked = legacy.copy(
            timestamp = 200_000,
            trackingCapturePath = "media_session",
            trackingDurationMethod = "elapsed_playback",
            trackingConfidence = "player_reported"
        )
        store.writeBatch {
            store.stage(legacy)
            store.stage(tracked)
        }
        val restored = mutableListOf<ListeningEvent>()
        store.forEachEventWithEvidence { event, _ -> restored.add(event) }

        assertEquals(listOf(legacy, tracked), restored)
    }

    @Test
    fun repairsReadableArchiveSummariesWithoutChangingBlob() = runBlocking {
        val blob = java.nio.ByteBuffer.allocate(
            20
        ).putLong(1000L).putInt(3).putInt(1).putInt(1).array()
        val archive = ScrobbleArchive(
            trackHash = "repair", trackTitle = "Track", artistName = "Artist",
            artistNameNormalized = "artist", timestampsBlob = blob, playCount = 99,
            firstScrobble = 9000L, lastScrobble = 10000L, importId = 8L
        )
        store.writeBatch { store.stage(archive) }
        val rows = mutableListOf<ScrobbleArchive>()
        store.forEachArchiveRow { rows.add(it) }
        val restored = rows.single()
        assertEquals(3, restored.playCount)
        assertEquals(1000L, restored.firstScrobble)
        assertEquals(3000L, restored.lastScrobble)
        assertArrayEquals(blob, restored.timestampsBlob)
    }

    @Test
    fun bulkWriteRemainsReadableAcrossInternalCommitRotation() = runBlocking {
        store.writeBatch {
            repeat(5_001) { index ->
                store.stage(
                    ListeningEvent(
                        track_id = 1L,
                        timestamp = 1_700_000_000_000L + index,
                        playDuration = 60_000L,
                        completionPercentage = 50,
                        source = "test"
                    )
                )
            }
        }

        var count = 0
        var lastTimestamp = 0L
        store.forEachEvent {
            count++
            lastTimestamp = it.timestamp
        }

        assertEquals(5_001, count)
        assertEquals(1_700_000_005_000L, lastTimestamp)
    }
}
