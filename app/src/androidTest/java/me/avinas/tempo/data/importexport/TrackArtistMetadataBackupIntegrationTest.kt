package me.avinas.tempo.data.importexport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.squareup.moshi.JsonReader
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.profile.ProfileIdentity
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackArtistMetadataBackupIntegrationTest {
    @Test fun bothRestoreModesRespectLocalLocksAndTransferIncomingChoices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val root = File(context.cacheDir, "track-artist-backup-${UUID.randomUUID()}").apply {
            mkdirs()
        }
        try {
            val artist = Artist(
                name = "Artist",
                imageUrl = null,
                genres = emptyList(),
                country = "IN",
                artistType = null,
                genresManuallySet = true,
                countryManuallySet = true,
                artistTypeManuallySet = true
            )
            val artistId = source.artistDao().insert(artist)
            val track = Track(
                title = "Song", artist = "Artist", album = null,
                duration = null, durationManuallySet = true, albumArtUrl = null,
                spotifyId = "recording", musicbrainzId = null, primaryArtistId = artistId
            )
            source.trackDao().insert(track)
            val codec = TempoExportJsonCodec(buildImportExportMoshi())
            val snapshot = File(root, "snapshot.json")
            BackupSnapshotWriter(source, codec).write(snapshot, ProfileIdentity()) { it }
            val data = snapshot.source().buffer().use {
                codec.read(JsonReader.of(it), TempoExportJsonCodec.StreamHandlers())
            }
            assertEquals(14, data.version)
            suspend fun restore(payload: TempoExportData, strategy: ImportConflictStrategy) {
                val staging = RestoreStagingStore(File(root, "rows-${UUID.randomUUID()}.db"))
                val artwork = RestoreArtworkStaging(root, File(root, "artwork"))
                try {
                    BackupDatabaseRestorer(target) {
                    }.restore(payload, emptyMap(), staging, strategy, artwork)
                } finally {
                    staging.closeAndDelete()
                    artwork.close()
                }
            }
            for (strategy in listOf(ImportConflictStrategy.SKIP, ImportConflictStrategy.REPLACE)) {
                target.clearAllTables()
                val localArtistId = target.artistDao().insert(
                    artist.copy(
                        genres = listOf("Automatic"),
                        genresManuallySet = false,
                        country = null,
                        countryManuallySet = true,
                        artistType = "Group",
                        artistTypeManuallySet = false
                    )
                )
                val localTrackId = target.trackDao().insert(
                    track.copy(
                        primaryArtistId = localArtistId,
                        duration = 120000,
                        durationManuallySet = false
                    )
                )
                restore(data, strategy)
                val savedArtist = requireNotNull(target.artistDao().getArtistById(localArtistId))
                val savedTrack = requireNotNull(target.trackDao().getTrackById(localTrackId))
                assertTrue(savedArtist.genres.isEmpty())
                assertTrue(savedArtist.genresManuallySet)
                assertNull(savedArtist.country)
                assertTrue(savedArtist.countryManuallySet)
                assertNull(savedArtist.artistType)
                assertTrue(savedArtist.artistTypeManuallySet)
                assertNull(savedTrack.duration)
                assertTrue(savedTrack.durationManuallySet)
                val legacy = data.copy(
                    version = 13,
                    artists = data.artists.map {
                        it.copy(
                            genres = listOf("Old"),
                            country = "US",
                            artistType = "Person",
                            genresManuallySet = false,
                            countryManuallySet = false,
                            artistTypeManuallySet = false
                        )
                    },
                    tracks = data.tracks.map {
                        it.copy(duration = 300000, durationManuallySet = false)
                    }
                )
                restore(legacy, ImportConflictStrategy.REPLACE)
                assertEquals(savedArtist, target.artistDao().getArtistById(localArtistId))
                assertEquals(savedTrack, target.trackDao().getTrackById(localTrackId))
                restore(data, strategy)
                assertEquals(1, target.artistDao().getAllArtistsSync().size)
                assertEquals(1, target.trackDao().getAllSync().size)
            }
        } finally {
            source.close()
            target.close()
            root.deleteRecursively()
        }
    }
}
