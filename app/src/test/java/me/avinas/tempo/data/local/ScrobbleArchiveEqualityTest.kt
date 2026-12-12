package me.avinas.tempo.data.local

import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScrobbleArchiveEqualityTest {
    private val original = ScrobbleArchive(
        id = 1, trackHash = "hash", trackTitle = "Song", artistName = "Artist",
        artistNameNormalized = "artist", albumName = "Album", musicbrainzId = "mbid",
        timestampsBlob = byteArrayOf(1, 2, 3), playCount = 2,
        firstScrobble = 1000L, lastScrobble = 2000L, albumArtUrl = "cover",
        wasLoved = false, importId = 1L, createdAt = 10L, updatedAt = 20L,
    )

    @Test fun copiedTimestampBytesHaveValueEquality() {
        val copy = original.copy(timestampsBlob = original.timestampsBlob.copyOf())
        assertEquals(original, copy)
        assertEquals(original.hashCode(), copy.hashCode())
    }

    @Test fun everyPersistedFieldParticipatesInEquality() {
        val changed = listOf(
            original.copy(id = 2),
            original.copy(trackHash = "other"),
            original.copy(trackTitle = "Other"),
            original.copy(artistName = "Other"),
            original.copy(artistNameNormalized = "other"),
            original.copy(albumName = null),
            original.copy(musicbrainzId = null),
            original.copy(timestampsBlob = byteArrayOf(1, 2, 4)),
            original.copy(playCount = 3),
            original.copy(firstScrobble = 900L),
            original.copy(lastScrobble = 3000L),
            original.copy(albumArtUrl = null),
            original.copy(wasLoved = true),
            original.copy(importId = 2L),
            original.copy(createdAt = 11L),
            original.copy(updatedAt = 21L),
        )
        changed.forEach { assertNotEquals(original, it) }
        assertEquals(17, (changed + original).toSet().size)
    }
}
