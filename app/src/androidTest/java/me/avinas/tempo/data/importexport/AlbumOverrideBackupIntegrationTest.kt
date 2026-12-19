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
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.profile.ProfileIdentity
import okio.Buffer
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlbumOverrideBackupIntegrationTest {
    @Test fun aliasBackupRemapsBothIdentitiesAndProtectsLocalCorrections() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val root = File(context.cacheDir, "album-alias-backup-${UUID.randomUUID()}").apply {
            mkdirs()
        }
        try {
            val artist = source.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            val old = Album(
                title = "Old",
                artistId = artist,
                releaseYear = 1999,
                artworkUrl = null,
                musicbrainzId = "old-release"
            )
            val oldId = source.albumDao().insert(old)
            val corrected = old.copy(title = "Corrected", musicbrainzId = "canonical-release")
            val canonical = source.albumDao().insert(corrected)
            source.albumDao().redirectAlbumAliases(old.copy(id = oldId), canonical)
            source.albumDao().deleteById(oldId)
            val filler = target.artistDao().insert(Artist(name = "Unrelated", imageUrl = null))
            repeat(2) {
                target.albumDao().insert(
                    Album(
                        title = "Filler $it",
                        artistId = filler,
                        releaseYear = null,
                        artworkUrl = null
                    )
                )
            }
            val codec = TempoExportJsonCodec(buildImportExportMoshi())
            val snapshot = File(root, "snapshot.json")
            BackupSnapshotWriter(source, codec).write(snapshot, ProfileIdentity()) { it }
            val data = snapshot.source().buffer().use {
                codec.read(JsonReader.of(it), TempoExportJsonCodec.StreamHandlers())
            }
            assertEquals(TempoExportData.CURRENT_VERSION, data.version)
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
            restore(data, ImportConflictStrategy.SKIP)
            val localArtist = requireNotNull(target.artistDao().getArtistByName("Artist")).id
            val localAlbum =
                requireNotNull(
                    target.albumDao().resolveAlbumIdentity(localArtist, "Old", "old-release")
                )
            assertNotEquals(artist, localArtist)
            assertNotEquals(canonical, localAlbum.id)
            assertEquals("Corrected", localAlbum.title)
            restore(data, ImportConflictStrategy.REPLACE)
            val legacy = data.copy(
                version = 12,
                albumAliases = emptyList(),
                albums = listOf(old.copy(id = oldId))
            )
            restore(legacy, ImportConflictStrategy.REPLACE)
            assertEquals(localAlbum, target.albumDao().getAlbumById(localAlbum.id))
            assertEquals(1, target.albumDao().getAlbumsForArtistSync(localArtist).size)
            val conflict = data.copy(
                albums =
                data.albums + corrected.copy(
                    id = 500,
                    title = "Conflicting",
                    musicbrainzId = "different-release"
                ),
                albumAliases = data.albumAliases.map {
                    it.copy(targetAlbumId = 500)
                }
            )
            assertTrue(runCatching { restore(conflict, ImportConflictStrategy.REPLACE) }.isFailure)
            assertEquals(1, target.albumDao().getAlbumsForArtistSync(localArtist).size)
            assertEquals(
                localAlbum.id,
                target.albumDao().findAlbumAlias(localArtist, "Old")?.targetAlbumId
            )
        } finally {
            source.close()
            target.close()
            root.deleteRecursively()
        }
    }

    @Test fun currentSnapshotAndLegacyBackupPreserveOverrideSemantics() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val root = File(context.cacheDir, "album-override-backup-${UUID.randomUUID()}").apply {
            mkdirs()
        }
        try {
            val artist = source.artistDao().insert(Artist(name = "Artist", imageUrl = null))
            source.albumDao().insert(
                Album(
                    title = "Record",
                    artistId = artist,
                    releaseYear = null,
                    artworkUrl = null,
                    releaseType = "EP",
                    releaseYearManuallySet = true,
                    releaseTypeManuallySet = true
                )
            )
            val codec = TempoExportJsonCodec(buildImportExportMoshi())
            val snapshot = File(root, "snapshot.json")
            BackupSnapshotWriter(source, codec).write(snapshot, ProfileIdentity()) { it }
            val data = snapshot.source().buffer().use {
                codec.read(JsonReader.of(it), TempoExportJsonCodec.StreamHandlers())
            }
            assertEquals(AppDatabase.VERSION, data.schemaVersion)
            suspend fun restore(data: TempoExportData, strategy: ImportConflictStrategy) {
                val staging = RestoreStagingStore(File(root, "rows-${UUID.randomUUID()}.db"))
                val artwork = RestoreArtworkStaging(root, File(root, "artwork"))
                try {
                    BackupDatabaseRestorer(target) {
                    }.restore(data, emptyMap(), staging, strategy, artwork)
                } finally {
                    staging.closeAndDelete()
                    artwork.close()
                }
            }
            restore(data, ImportConflictStrategy.REPLACE)
            val restored = target.albumDao().getAllSync().single()
            assertNull(restored.releaseYear)
            assertEquals("EP", restored.releaseType)
            assertTrue(restored.releaseYearManuallySet)
            assertTrue(restored.releaseTypeManuallySet)
            target.albumDao().fillMissingReleaseMetadata(
                restored.id,
                restored.title,
                restored.artistId,
                2005,
                "Album",
                null,
                "release"
            )
            assertNull(target.albumDao().getAlbumById(restored.id)?.releaseYear)
            val legacy = codec.read(
                JsonReader.of(
                    Buffer().writeUtf8(
                        """
                {"version":9,"schemaVersion":55,"artists":[{"id":1,"name":"Artist","imageUrl":null}],
                 "albums":[{"id":1,"title":"Record","artistId":1,"releaseYear":1999,"artworkUrl":null,"releaseType":"Album"},
                           {"id":2,"title":"Older","artistId":1,"releaseYear":2000,"artworkUrl":null}]}
                        """.trimIndent()
                    )
                ),
                TempoExportJsonCodec.StreamHandlers()
            )
            assertTrue(
                legacy.albums.none {
                    it.releaseYearManuallySet || it.releaseTypeManuallySet
                }
            )
            restore(legacy, ImportConflictStrategy.REPLACE)
            val albums = target.albumDao().getAllSync().associateBy { it.title }
            assertNull(albums.getValue("Record").releaseYear)
            assertEquals("EP", albums.getValue("Record").releaseType)
            assertTrue(albums.getValue("Record").releaseYearManuallySet)
            assertEquals(2000, albums.getValue("Older").releaseYear)
            assertFalse(albums.getValue("Older").releaseYearManuallySet)
            assertFalse(albums.getValue("Older").releaseTypeManuallySet)
            restore(data, ImportConflictStrategy.SKIP)
            assertEquals(2, target.albumDao().getAllSync().size)
        } finally {
            source.close()
            target.close()
            root.deleteRecursively()
        }
    }
}
