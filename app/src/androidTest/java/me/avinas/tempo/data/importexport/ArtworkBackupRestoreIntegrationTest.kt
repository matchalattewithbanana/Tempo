package me.avinas.tempo.data.importexport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtworkBackupRestoreIntegrationTest {
    @Test fun explicitArtworkChoicesSurviveBothConflictStrategies() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (strategy in ImportConflictStrategy.entries) {
            val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
            val root = File(context.cacheDir, "art-restore-test-${UUID.randomUUID()}").apply {
                mkdirs()
            }
            val staging = RestoreStagingStore(File(root, "rows.db"))
            val artwork = RestoreArtworkStaging(root, File(root, "artwork"))
            try {
                val trackDao = db.trackDao()
                val metadataDao = db.enrichedMetadataDao()
                fun track(title: String, url: String?) = Track(
                    title = title,
                    artist = "Artist",
                    album = null,
                    duration = null,
                    albumArtUrl = url,
                    spotifyId = null,
                    musicbrainzId = null
                )
                val localTitles = listOf("Selected", "Reset", "Incoming", "Missing")
                val localIds = localTitles.map {
                    trackDao.insert(track(it, "https://local.example/$it"))
                }
                val sources = listOf(
                    AlbumArtSource.USER_SELECTED,
                    AlbumArtSource.USER_RESET,
                    AlbumArtSource.SPOTIFY,
                    AlbumArtSource.SPOTIFY
                )
                for ((index, id) in localIds.withIndex()) {
                    metadataDao.upsert(
                        EnrichedMetadata(
                            trackId = id,
                            releaseYear = 1990,
                            albumArtSource = sources[index],
                            // Simulate a legacy manual cover carried by the track mirror only.
                            albumArtUrl = if (index ==
                                0
                            ) {
                                null
                            } else {
                                "https://local.example/${localTitles[index]}"
                            }
                        )
                    )
                }
                val incomingTracks = localTitles.mapIndexed { index, title ->
                    track(
                        title,
                        when (index) {
                            2 -> "file:///old/selected.jpg"
                            3 -> "file:///old/missing.jpg"
                            else -> "https://incoming.example/$title"
                        }
                    ).copy(id = 100L + index)
                }
                artwork.stage("selected.jpg", "fixture".byteInputStream(), 100)
                val promoted = artwork.promote()
                val path = promoted.getValue("selected.jpg")
                val data = TempoExportData(
                    appVersion = "test",
                    schemaVersion = AppDatabase.VERSION,
                    tracks = incomingTracks,
                    enrichedMetadata = incomingTracks.map { incoming ->
                        EnrichedMetadata(
                            trackId = incoming.id,
                            releaseYear = 2020,
                            albumArtSource = AlbumArtSource.USER_SELECTED,
                            albumArtUrl = incoming.albumArtUrl
                        )
                    }
                )
                BackupDatabaseRestorer(db) {
                }.restore(
                    data,
                    mapOf("file:///old/selected.jpg" to path),
                    staging,
                    strategy,
                    artwork
                )
                val expected =
                    listOf(
                        "https://local.example/Selected",
                        null,
                        path,
                        "https://local.example/Missing"
                    )
                for ((index, id) in localIds.withIndex()) {
                    val metadata = requireNotNull(metadataDao.forTrackSync(id))
                    assertEquals(expected[index], metadata.albumArtUrl)
                    assertEquals(expected[index], trackDao.getTrackById(id)?.albumArtUrl)
                    assertEquals(
                        if (strategy ==
                            ImportConflictStrategy.REPLACE
                        ) {
                            2020
                        } else {
                            1990
                        },
                        metadata.releaseYear
                    )
                }
                assertEquals(
                    AlbumArtSource.USER_RESET,
                    metadataDao.forTrackSync(localIds[1])?.albumArtSource
                )
                assertEquals(
                    AlbumArtSource.USER_SELECTED,
                    metadataDao.forTrackSync(localIds[2])?.albumArtSource
                )
                assertEquals(
                    AlbumArtSource.SPOTIFY,
                    metadataDao.forTrackSync(localIds[3])?.albumArtSource
                )
            } finally {
                staging.closeAndDelete()
                artwork.close()
                db.close()
                root.deleteRecursively()
            }
        }
    }
}
