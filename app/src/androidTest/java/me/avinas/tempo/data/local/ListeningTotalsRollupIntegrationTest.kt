package me.avinas.tempo.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListeningTotalsRollupIntegrationTest {
    @Test
    fun updateOrReplaceDirtiesDisplacedDayWithoutRecursiveTriggers() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val trackId = db.trackDao().insert(
                Track(
                    title = "Track",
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
            sql.query("PRAGMA recursive_triggers").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            val day = ListeningTotalsRollup.DAY_MS
            for (id in 1L..2L) {
                sql.execSQL(
                    "INSERT INTO listening_events(id, track_id, timestamp, playDuration, completionPercentage, source) VALUES (?, ?, ?, ?, 50, 'fixture')",
                    arrayOf<Any>(id, trackId, (id - 1) * day, id * 1000)
                )
            }
            val rollup = ListeningTotalsRollup(db)
            rollup.resetAndSeed()
            assertEquals(2, rollup.rebuildSome())
            sql.execSQL(
                "UPDATE OR REPLACE listening_events SET id = 2, timestamp = ? WHERE id = 1",
                arrayOf<Any>(2 * day)
            )
            val dirty = mutableListOf<Long>()
            sql.query("SELECT day FROM stats_dirty_day_v1 ORDER BY day").use { cursor ->
                while (cursor.moveToNext()) dirty.add(cursor.getLong(0))
            }
            assertEquals(listOf(0L, 1L, 2L), dirty)
            suspend fun checkTotals() {
                for (offset in 0L..2L) {
                    val start = offset * day
                    val end = start + day - 1
                    assertEquals(
                        db.statsDao().getCombinedBasicStatsFiltered(start, end, false, false),
                        rollup.read(start, end, false, false).totals
                    )
                }
                assertEquals(
                    db.statsDao().getCombinedBasicStatsFiltered(0, 3 * day - 1, false, false),
                    rollup.read(0, 3 * day - 1, false, false).totals
                )
            }
            checkTotals()
            assertEquals(3, rollup.rebuildSome())
            checkTotals()
            assertTrue(rollup.read(0, 3 * day - 1, false, false).usedRollup)
            sql.execSQL("DROP TRIGGER stats_rollup_before_update_v1")
            assertEquals(false, rollup.read(0, 3 * day - 1, false, false).usedRollup)
        } finally {
            db.close()
        }
    }

    @Test
    fun dirtyFallbackAndCleanTotalsMatchRoomAfterReplacement() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val day = ListeningTotalsRollup.DAY_MS
            suspend fun track(title: String) = db.trackDao().insert(
                Track(
                    title = title,
                    artist = "Artist",
                    album = "Album",
                    duration = 180_000,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )

            val a = track("A")
            val b = track("B")
            val sql = db.openHelper.writableDatabase
            sql.execSQL("PRAGMA recursive_triggers = OFF")
            fun write(id: Long, trackId: Long, at: Long, duration: Long) {
                sql.execSQL(
                    "INSERT OR REPLACE INTO listening_events(id, track_id, timestamp, playDuration, completionPercentage, source) VALUES (?, ?, ?, ?, 50, 'fixture')",
                    arrayOf<Any>(id, trackId, at, duration)
                )
            }
            write(1, a, -1, 59_999)
            write(2, b, day, 60_001)
            write(3, a, 2 * day, 123)
            val rollup = ListeningTotalsRollup(db)
            suspend fun check(start: Long, end: Long, expectedRollup: Boolean) {
                for (pod in listOf(false, true)) {
                    for (audio in listOf(false, true)) {
                        val expected = db.statsDao().getCombinedBasicStatsFiltered(
                            start,
                            end,
                            pod,
                            audio
                        )
                        val actual = rollup.read(start, end, pod, audio)
                        assertEquals(expected, actual.totals)
                        assertEquals(expectedRollup, actual.usedRollup)
                    }
                }
            }
            check(-day, 3 * day - 1, false)
            rollup.resetAndSeed()
            assertEquals(1, rollup.rebuildSome(1))
            check(-day, 3 * day - 1, true)
            assertEquals(2, rollup.rebuildSome())
            check(-day, 3 * day - 1, true)
            check(-1, day, true)
            check(-1, 0, false)
            check(0, Long.MAX_VALUE, false)
            val periods = db.statsDao().getPeriodTotals(day, 3 * day - 1, -day, day - 1)
            assertEquals(2, periods.currentPlayCount)
            assertEquals(1, periods.previousPlayCount)
            assertEquals(60_124L, periods.currentTimeMs)
            assertEquals(59_999L, periods.previousTimeMs)
            write(1, b, 2 * day + 1, 3_600_000)
            check(-day, 3 * day - 1, true)
            assertEquals(2, rollup.rebuildSome())
            check(-day, 3 * day - 1, true)
            sql.execSQL("UPDATE tracks SET content_type = 'PODCAST' WHERE id = ?", arrayOf<Any>(b))
            check(-day, 3 * day - 1, true)
            sql.execSQL("DELETE FROM listening_events")
            check(-day, 3 * day - 1, false)
            assertTrue(rollup.rebuildSome() > 0)
            check(-day, 3 * day - 1, true)
            write(4, a, Long.MIN_VALUE, 1)
            write(5, b, Long.MAX_VALUE, 2)
            write(6, a, day, 60_000)
            assertEquals(1, rollup.rebuildSome())
            assertEquals(0, rollup.rebuildSome())
            check(-day, 3 * day - 1, true)
            check(Long.MIN_VALUE, Long.MAX_VALUE, false)
            // A large dirty backlog falls back to the single raw range rather
            // than issuing an unbounded number of individual day scans.
            for (offset in 3L..35L) write(100 + offset, a, offset * day, 60_001)
            check(-day, 36 * day - 1, false)
            assertEquals(32, rollup.rebuildSome(32))
            check(-day, 36 * day - 1, true)
            sql.execSQL("DROP TRIGGER stats_rollup_update_v1")
            check(-day, 3 * day - 1, false)
        } finally {
            db.close()
        }
    }
}
