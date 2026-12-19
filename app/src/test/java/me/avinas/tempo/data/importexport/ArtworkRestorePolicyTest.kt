package me.avinas.tempo.data.importexport

import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkRestorePolicyTest {
    private fun art(source: AlbumArtSource, url: String?, year: Int = 2000) = EnrichedMetadata(
        trackId = 1,
        albumArtSource = source,
        albumArtUrl = url,
        releaseYear = year
    )

    @Test fun localSelectedAndResetWinInBothRestoreModes() {
        for (mode in ImportConflictStrategy.entries) {
            val incoming = art(AlbumArtSource.USER_SELECTED, "incoming", 2020)
            val selected =
                mergeRestoredArtwork(
                    art(AlbumArtSource.USER_SELECTED, "local"),
                    incoming,
                    null,
                    null,
                    mode
                )
            assertEquals("local", selected.albumArtUrl)
            assertEquals(AlbumArtSource.USER_SELECTED, selected.albumArtSource)
            assertEquals(
                if (mode ==
                    ImportConflictStrategy.REPLACE
                ) {
                    2020
                } else {
                    2000
                },
                selected.releaseYear
            )
            val reset =
                mergeRestoredArtwork(
                    art(AlbumArtSource.USER_RESET, "stale"),
                    incoming,
                    "stale",
                    null,
                    mode
                )
            assertNull(reset.albumArtUrl)
            assertNull(reset.albumArtUrlSmall)
            assertNull(reset.albumArtUrlLarge)
            assertEquals(AlbumArtSource.USER_RESET, reset.albumArtSource)
        }
    }

    @Test fun backupChoiceAndMissingBundledImageAreDistinguished() {
        val automatic = art(AlbumArtSource.SPOTIFY, "automatic")
        val incoming = art(AlbumArtSource.USER_SELECTED, null)
        for (mode in ImportConflictStrategy.entries) {
            val missing = mergeRestoredArtwork(automatic, incoming, "automatic", null, mode)
            assertEquals(AlbumArtSource.SPOTIFY, missing.albumArtSource)
            assertEquals("automatic", missing.albumArtUrl)
            val available = mergeRestoredArtwork(automatic, incoming, null, "bundled", mode)
            assertEquals(AlbumArtSource.USER_SELECTED, available.albumArtSource)
            assertEquals("bundled", available.albumArtUrl)
            val fresh = mergeRestoredArtwork(null, incoming, null, null, mode)
            assertEquals(AlbumArtSource.NONE, fresh.albumArtSource)
            assertNull(fresh.albumArtUrl)
        }
    }

    @Test fun initialTrackWritePreservesManualMirrorAndReset() {
        assertEquals(
            "local",
            chooseRestoredTrackMirror("local", "incoming", AlbumArtSource.USER_SELECTED)
        )
        assertNull(chooseRestoredTrackMirror("local", "incoming", AlbumArtSource.USER_RESET))
        assertEquals("local", chooseRestoredTrackMirror("local", null, AlbumArtSource.SPOTIFY))
    }

    @Test
    fun userResetAlwaysClearsRestoredTrackMirror() {
        assertNull(
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.USER_RESET,
                metadataArtUrl = null,
                trackArtUrl = "https://backup.example/stale.jpg"
            )
        )
    }

    @Test
    fun userSelectedMetadataWinsOverStaleTrackMirror() {
        assertEquals(
            "https://manual.example/current.jpg",
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.USER_SELECTED,
                metadataArtUrl = "https://manual.example/current.jpg",
                trackArtUrl = "https://backup.example/stale.jpg"
            )
        )
    }

    @Test
    fun canonicalAutomaticMetadataBeatsStaleRemoteTrackMirror() {
        assertEquals(
            "https://automatic.example/current.jpg",
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.SPOTIFY,
                metadataArtUrl = "https://automatic.example/current.jpg",
                trackArtUrl = "https://automatic.example/stale.jpg"
            )
        )
    }

    @Test
    fun localTrackBackupIsPreservedBesideCanonicalRemoteMetadata() {
        assertEquals(
            "file:///data/user/0/me.avinas.tempo/files/album_art/backup.jpg",
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.MUSICBRAINZ,
                metadataArtUrl = "https://automatic.example/current.jpg",
                trackArtUrl = "file:///data/user/0/me.avinas.tempo/files/album_art/backup.jpg"
            )
        )
    }

    @Test
    fun missingBundledLocalImageIsDroppedInsteadOfKeepingForeignDevicePath() {
        assertNull(
            remapRestoredImageUrl(
                exportedUrl = "file:///data/user/0/old.device/files/album_art/missing.jpg",
                pathMapping = emptyMap()
            )
        )
    }

    @Test
    fun bundledLocalImageIsRemappedAndRemoteUrlIsPreserved() {
        val oldPath = "file:///data/user/0/old.device/files/album_art/cover.jpg"
        val newPath = "file:///data/user/0/me.avinas.tempo/files/album_art/cover.jpg"
        assertEquals(
            newPath,
            remapRestoredImageUrl(oldPath, mapOf(oldPath to newPath))
        )
        assertEquals(
            "https://example.test/cover.jpg",
            remapRestoredImageUrl("https://example.test/cover.jpg", emptyMap())
        )
        assertNull(
            remapRestoredImageUrl(
                "content://media/external/audio/albumart/42",
                emptyMap()
            )
        )
    }

    @Test
    fun currentDeviceContentBackupCanStillBePreservedDuringReconciliation() {
        assertEquals(
            "content://media/external/audio/albumart/42",
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.ITUNES,
                metadataArtUrl = "https://automatic.example/current.jpg",
                trackArtUrl = "content://media/external/audio/albumart/42"
            )
        )
    }

    @Test
    fun automaticArtworkBackfillsTrackMirrorWhenMissing() {
        assertEquals(
            "https://automatic.example/cover.jpg",
            resolveRestoredTrackArtwork(
                albumArtSource = AlbumArtSource.MUSICBRAINZ,
                metadataArtUrl = "https://automatic.example/cover.jpg",
                trackArtUrl = null
            )
        )
    }
}
