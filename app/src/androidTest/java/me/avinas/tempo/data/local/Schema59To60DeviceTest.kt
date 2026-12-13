package me.avinas.tempo.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Schema59To60DeviceTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun historicalUpgradeValidatesEverySchemaBoundary() {
        val name = "migration-55-60"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(name)
        try {
            helper.createDatabase(name, 55).use { db ->
                db.execSQL("INSERT INTO artists(id,name,normalized_name,genres) VALUES (1,'Artist','artist','[]')")
                db.execSQL("INSERT INTO albums(id,title,artist_id,release_year,release_type) VALUES (1,'Record',1,1999,'EP')")
                db.execSQL("INSERT INTO tracks(id,title,artist) VALUES (1,'Song','Artist')")
                db.execSQL("INSERT INTO listening_events(id,track_id,timestamp,playDuration,completionPercentage,source) VALUES (1,1,1700000000000,60001,80,'com.spotify.music')")
            }
            helper.runMigrationsAndValidate(name, 58, true, AppDatabase.MIGRATION_55_58).close()
            helper.runMigrationsAndValidate(name, 59, true, AppDatabase.MIGRATION_58_59).use { db ->
                // Simulate the runtime index on an upgraded installation.
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_title_lower ON tracks(title COLLATE NOCASE, artist COLLATE NOCASE)")
            }
            helper.runMigrationsAndValidate(name, 60, true, AppDatabase.MIGRATION_59_60).use { db ->
                db.query("SELECT release_year,release_type,release_year_manually_set,release_type_manually_set FROM albums WHERE id=1").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(1999, it.getInt(0))
                    assertEquals("EP", it.getString(1))
                    assertEquals(0, it.getInt(2))
                    assertEquals(0, it.getInt(3))
                }
                db.query("SELECT playDuration FROM listening_events WHERE id=1").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(60001L, it.getLong(0))
                }
                db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            }
        } finally { context.deleteDatabase(name) }
    }
}
