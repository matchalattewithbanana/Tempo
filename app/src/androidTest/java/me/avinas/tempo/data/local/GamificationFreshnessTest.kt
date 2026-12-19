package me.avinas.tempo.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GamificationFreshnessTest {
    @Test
    fun persistedStampSurvivesReopenAndRejectsAStaleRefresh() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "gamification-test-${UUID.randomUUID()}.db"
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    for (table in listOf(
                        "listening_events",
                        "track_artists",
                        "tracks",
                        "enriched_metadata",
                        "daily_challenges",
                        "user_level",
                        "badges"
                    )) {
                        db.execSQL("CREATE TABLE $table (id INTEGER PRIMARY KEY, value INTEGER)")
                    }
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int
                ) = Unit
            })
            .build()
        val factory = FrameworkSQLiteOpenHelperFactory()

        try {
            factory.create(config).use { helper ->
                val db = helper.writableDatabase
                GamificationFreshness.install(db)
                val initial = GamificationFreshness.read(db)
                GamificationFreshness.markFresh(db, initial.revision, "current-day")
            }
            factory.create(config).use { helper ->
                val db = helper.writableDatabase
                GamificationFreshness.install(db)
                val previous = GamificationFreshness.read(db)
                assertEquals("current-day", previous.refreshedFor)
                db.execSQL("INSERT INTO listening_events VALUES (1, 10)")
                GamificationFreshness.markFresh(db, previous.revision, "stale-computation")
                assertNull(GamificationFreshness.read(db).refreshedFor)

                val changed = GamificationFreshness.read(db)
                GamificationFreshness.markFresh(db, changed.revision, "current-day")
                db.execSQL("UPDATE listening_events SET value = 20 WHERE id = 1")
                assertNull(GamificationFreshness.read(db).refreshedFor)

                val trigger = "gamification_listening_events_INSERT"
                val originalVersion = GamificationFreshness.schemaVersion(db)
                GamificationFreshness.markFresh(
                    db,
                    GamificationFreshness.read(db).revision,
                    "missing-trigger"
                )
                db.execSQL("DROP TRIGGER $trigger")
                db.execSQL("INSERT INTO listening_events VALUES (2, 10)")
                assertEquals("missing-trigger", GamificationFreshness.read(db).refreshedFor)
                GamificationFreshness.install(db)
                assertNull(GamificationFreshness.read(db).refreshedFor)
                assertTrue(GamificationFreshness.schemaVersion(db) != originalVersion)

                GamificationFreshness.markFresh(
                    db,
                    GamificationFreshness.read(db).revision,
                    "altered-trigger"
                )
                db.execSQL("DROP TRIGGER $trigger")
                db.execSQL(
                    "CREATE TRIGGER $trigger AFTER INSERT ON listening_events BEGIN SELECT 1; END"
                )
                GamificationFreshness.install(db)
                assertNull(GamificationFreshness.read(db).refreshedFor)
                GamificationFreshness.markFresh(
                    db,
                    GamificationFreshness.read(db).revision,
                    "repaired-trigger"
                )
                db.execSQL("INSERT INTO listening_events VALUES (3, 10)")
                assertNull(GamificationFreshness.read(db).refreshedFor)

                GamificationFreshness.markFresh(
                    db,
                    GamificationFreshness.read(db).revision,
                    "missing-state"
                )
                db.execSQL("DELETE FROM gamification_refresh_state")
                GamificationFreshness.install(db)
                assertNull(GamificationFreshness.read(db).refreshedFor)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
