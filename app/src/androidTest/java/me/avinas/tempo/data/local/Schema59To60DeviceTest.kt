package me.avinas.tempo.data.local

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Seed each historical database from genuine Room compiler assets, then open it
 * with the production Room implementation and migrations. This avoids the
 * room-testing serializer ABI mismatch without bypassing Room's schema validator.
 */
@RunWith(AndroidJUnit4::class)
class Schema59To60DeviceTest {
    @Test fun historicalUpgradeValidatesEverySchemaBoundary() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        for (version in listOf(55, 58, 59, 60, 61, 62, 63)) {
            val name = "migration-$version-${AppDatabase.VERSION}"
            context.deleteDatabase(name)
            try {
                val schema = instrumentation.context.assets
                    .open("me.avinas.tempo.data.local.AppDatabase/$version.json")
                    .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
                assertEquals(version, schema.getInt("version"))
                val callback = object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val entities = schema.getJSONArray("entities")
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            val table = entity.getString("tableName")
                            db.execSQL(
                                entity.getString("createSql").replace("\${TABLE_NAME}", table)
                            )
                            // Room omits the indices property for tables without secondary indices.
                            val indices = if (entity.has(
                                    "indices"
                                )
                            ) {
                                entity.getJSONArray("indices")
                            } else {
                                org.json.JSONArray()
                            }
                            for (j in 0 until indices.length()) {
                                db.execSQL(
                                    indices.getJSONObject(
                                        j
                                    ).getString("createSql").replace("\${TABLE_NAME}", table)
                                )
                            }
                        }
                        val queries = schema.getJSONArray("setupQueries")
                        for (i in 0 until queries.length()) db.execSQL(queries.getString(i))
                        db.execSQL(
                            "INSERT INTO artists(id,name,normalized_name,genres) VALUES (1,'Artist','artist','[]')"
                        )
                        db.execSQL(
                            "INSERT INTO albums(id,title,artist_id,release_year,release_type) VALUES (1,'Record',1,1999,'EP')"
                        )
                        db.execSQL("INSERT INTO tracks(id,title,artist) VALUES (1,'Song','Artist')")
                        db.execSQL(
                            "INSERT INTO listening_events(id,track_id,timestamp,playDuration,completionPercentage,source) VALUES (1,1,1700000000000,60001,80,'com.spotify.music')"
                        )
                        if (version in 58..62) {
                            db.execSQL(
                                "CREATE INDEX IF NOT EXISTS index_tracks_title_lower ON tracks(title COLLATE NOCASE, artist COLLATE NOCASE)"
                            )
                        }
                        if (version >=
                            59
                        ) {
                            db.execSQL("UPDATE tracks SET album_manually_set=1 WHERE id=1")
                        }
                        if (version >=
                            60
                        ) {
                            db.execSQL(
                                "UPDATE albums SET release_year_manually_set=1 WHERE id=1"
                            )
                        }
                    }
                    override fun onUpgrade(
                        db: SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) {
                        error("Fixture must be created at the requested historical version")
                    }
                }
                FrameworkSQLiteOpenHelperFactory().create(
                    SupportSQLiteOpenHelper.Configuration.builder(
                        context
                    ).name(name).callback(callback).build()
                ).use { helper ->
                    assertEquals(version, helper.writableDatabase.version)
                }
                val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(*AppDatabase.ALL_MIGRATIONS).build()
                try {
                    // Reading via actual DAO forces the migration and generated Room schema validation.
                    val album = requireNotNull(room.albumDao().getAlbumById(1L))
                    assertEquals(1999, album.releaseYear)
                    assertEquals("EP", album.releaseType)
                    assertEquals(version >= 60, album.releaseYearManuallySet)
                    assertFalse(album.releaseTypeManuallySet)
                    val event = room.listeningEventDao().getEventsForTrack(1L).single()
                    assertEquals(60001L, event.playDuration)
                    assertNull(event.importBatchId)
                    assertNull(event.timestampBasis)
                    assertNull(event.durationBasis)
                    assertNull(event.skipBasis)
                    assertNull(event.importFlags)
                    assertEquals(
                        version >= 59,
                        room.trackDao().getTrackById(1L)?.albumManuallySet
                    )
                    val db = room.openHelper.readableDatabase
                    assertEquals(AppDatabase.VERSION, db.version)
                    assertTrue(
                        room.listeningEventDao().getObservationsForEvents(listOf(1L)).isEmpty()
                    )
                    assertTrue(room.albumDao().getAlbumAliases().isEmpty())
                    assertFalse(
                        requireNotNull(room.trackDao().getTrackById(1L)).durationManuallySet
                    )
                    val artist = requireNotNull(room.artistDao().getArtistById(1L))
                    assertFalse(artist.genresManuallySet)
                    assertFalse(artist.countryManuallySet)
                    assertFalse(artist.artistTypeManuallySet)
                    db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                    db.query(
                        "SELECT name FROM sqlite_master WHERE type='index' AND name='index_tracks_title_lower'"
                    ).use {
                        assertFalse(it.moveToFirst())
                    }
                } finally {
                    room.close()
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }
}
