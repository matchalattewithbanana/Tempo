package me.avinas.tempo.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatsHistoryChangesIntegrationTest {
    @Test
    fun capturesOldAndNewTimestampsAcrossReplacementRollbackAndCascade() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val track = db.trackDao().insert(
                Track(
                    title = "Fixture",
                    artist = "Artist",
                    album = "Album",
                    duration = 180_000,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val sql = db.openHelper.writableDatabase
            sql.execSQL("PRAGMA recursive_triggers = OFF")
            fun insert(id: Long, timestamp: Long) {
                sql.execSQL(
                    "INSERT OR REPLACE INTO listening_events(id, track_id, timestamp, playDuration, completionPercentage, source) VALUES (?, ?, ?, 60001, 50, 'fixture')",
                    arrayOf<Any>(id, track, timestamp)
                )
            }
            val changes = StatsHistoryChanges(db)
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            changes.reset()
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})

            insert(1, 100)
            insert(2, 200)
            val callbackFailure = IllegalStateException("invalidation failed")
            val failed = runCatching { changes.consume { throw callbackFailure } }
            assertSame(callbackFailure, failed.exceptionOrNull())
            var observed: StatsHistoryChanges.Change? = null
            assertEquals(
                StatsHistoryChanges.Change.Range(100, 200),
                changes.consume {
                    observed = it
                }
            )
            assertEquals(StatsHistoryChanges.Change.Range(100, 200), observed)
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})

            insert(1, 900)
            assertEquals(StatsHistoryChanges.Change.Range(100, 900), changes.consume {})
            sql.execSQL(
                "UPDATE OR REPLACE listening_events SET id = 1, timestamp = 500 WHERE id = 2"
            )
            assertEquals(StatsHistoryChanges.Change.Range(200, 900), changes.consume {})

            runCatching {
                db.withTransaction {
                    insert(3, 9999)
                    error("fixture rollback")
                }
            }
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})
            sql.execSQL("UPDATE listening_events SET playDuration = 1 WHERE id = 1")
            assertEquals(StatsHistoryChanges.Change.Range(500, 500), changes.consume {})

            sql.execSQL("DELETE FROM tracks WHERE id = ?", arrayOf<Any>(track))
            assertEquals(StatsHistoryChanges.Change.Range(500, 500), changes.consume {})
            sql.execSQL("DROP TRIGGER stats_history_update_v1")
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
        } finally {
            db.close()
        }
    }

    @Test
    fun alteredTriggerAndRecreatedSchemaRequireExplicitReset() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val changes = StatsHistoryChanges(db)
            changes.reset()
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})
            val sql = db.openHelper.writableDatabase
            val original = sql.query(
                "SELECT sql FROM sqlite_master WHERE name = 'stats_history_update_v1'"
            ).use {
                check(it.moveToFirst())
                it.getString(0)
            }
            sql.execSQL("DROP TRIGGER stats_history_update_v1")
            sql.execSQL(
                "CREATE TRIGGER stats_history_update_v1 AFTER UPDATE ON listening_events BEGIN SELECT 1; END"
            )
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            sql.execSQL("DROP TRIGGER stats_history_update_v1")
            sql.execSQL(original)
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            changes.reset()
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})

            // Restoring the exact trigger before consumption is still detected
            // by the SQLite schema cookie.
            sql.execSQL("DROP TRIGGER stats_history_update_v1")
            sql.execSQL(original)
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
        } finally {
            db.close()
        }
    }

    @Test
    fun changedGenerationFailsClosedUntilReset() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val changes = StatsHistoryChanges(db)
            changes.reset()
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})
            val sql = db.openHelper.writableDatabase
            val original = sql.query(
                "SELECT generation FROM stats_history_changes_v1 WHERE id = 1"
            ).use {
                check(it.moveToFirst())
                it.getString(0)
            }
            sql.execSQL(
                "UPDATE stats_history_changes_v1 SET generation = 'restored-generation' WHERE id = 1"
            )
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            sql.execSQL(
                "UPDATE stats_history_changes_v1 SET generation = ? WHERE id = 1",
                arrayOf<Any>(original)
            )
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            changes.reset()
            assertEquals(StatsHistoryChanges.Change.Unknown, changes.consume {})
            assertEquals(StatsHistoryChanges.Change.None, changes.consume {})
        } finally {
            db.close()
        }
    }

    @Test
    fun inclusiveRangeIntersectionDoesNotOverflowAtExtremeEndpoints() {
        val change = StatsHistoryChanges.Change.Range(Long.MIN_VALUE, -1)
        assertTrue(change.intersects(null, Long.MIN_VALUE))
        assertTrue(change.intersects(-1, -1))
        assertFalse(change.intersects(0, Long.MAX_VALUE))
        assertTrue(
            StatsHistoryChanges.Change.Range(Long.MAX_VALUE, Long.MAX_VALUE)
                .intersects(Long.MAX_VALUE, null)
        )
    }
}
