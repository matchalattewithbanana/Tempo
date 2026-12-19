package me.avinas.tempo.data.local

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.dao.RANKED_ALBUM_ELIGIBILITY
import me.avinas.tempo.data.stats.CombinedBasicStats

/**
 * Opt-in integration candidate for derived UTC-day/track totals.
 *
 * Not wired into production startup or statistics reads. Raw history remains
 * authoritative. Rebuilds use short Room transactions; reads use one SQLite
 * snapshot, mixing clean full days with raw dirty/edge days when economical.
 * Installation/reset is explicit, never performed on the first UI query.
 */
internal class ListeningTotalsRollup(private val database: AppDatabase) {
    companion object {
        const val DAY_MS = 86_400_000L
        private const val ROLLUP = "stats_track_day_v1"
        private const val DIRTY = "stats_dirty_day_v1"
        private const val MAX_MIXED_DIRTY_DAYS = 32

        private fun day(column: String) =
            "($column / $DAY_MS - CASE WHEN $column % $DAY_MS < 0 THEN 1 ELSE 0 END)"

        private val triggerNames = listOf(
            "stats_rollup_before_insert_v1",
            "stats_rollup_insert_v1",
            "stats_rollup_update_v1",
            "stats_rollup_delete_v1",
            "stats_rollup_before_update_v1"
        )

        // Leave extreme Long endpoints to the authoritative DAO; calculating
        // midnight boundaries there could overflow signed 64-bit arithmetic.
        internal fun fullDays(start: Long, end: Long): Pair<Long, Long>? {
            if (start > end || start < Long.MIN_VALUE + DAY_MS ||
                end > Long.MAX_VALUE - DAY_MS
            ) {
                return null
            }
            val first =
                Math.floorDiv(start, DAY_MS) + if (Math.floorMod(start, DAY_MS) == 0L) 0 else 1
            val last =
                Math.floorDiv(end, DAY_MS) + if (Math.floorMod(end, DAY_MS) == DAY_MS - 1) 1 else 0
            return if (first < last) first to last else null
        }
    }

    /** Explicit destructive reset of derived data ONLY. Run off the foreground path. */
    suspend fun resetAndSeed() = database.withTransaction {
        val db = database.openHelper.writableDatabase
        triggerNames.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
        db.execSQL("DROP TABLE IF EXISTS $ROLLUP")
        db.execSQL("DROP TABLE IF EXISTS $DIRTY")
        db.execSQL(
            "CREATE TABLE $ROLLUP(day INTEGER NOT NULL, track_id INTEGER NOT NULL, plays INTEGER NOT NULL, millis INTEGER NOT NULL, PRIMARY KEY(day, track_id)) WITHOUT ROWID"
        )
        db.execSQL("CREATE TABLE $DIRTY(day INTEGER PRIMARY KEY)")
        db.execSQL("INSERT INTO $DIRTY SELECT DISTINCT ${day("timestamp")} FROM listening_events")
        // BEFORE INSERT catches the old primary-key row even when recursive
        // triggers are disabled and REPLACE does not fire the delete trigger.
        db.execSQL(
            """
            CREATE TRIGGER ${triggerNames[0]} BEFORE INSERT ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY SELECT ${
                day(
                    "timestamp"
                )
            } FROM listening_events WHERE id = NEW.id;
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER ${triggerNames[1]} AFTER INSERT ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("NEW.timestamp")});
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER ${triggerNames[2]} AFTER UPDATE ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("OLD.timestamp")});
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("NEW.timestamp")});
            END
            """.trimIndent()
        )
        // REPLACE can also displace a different row when an UPDATE changes its id.
        db.execSQL(
            """
            CREATE TRIGGER ${triggerNames[4]} BEFORE UPDATE ON listening_events
            WHEN NEW.id != OLD.id BEGIN
                INSERT OR IGNORE INTO $DIRTY SELECT ${day("timestamp")}
                FROM listening_events WHERE id = NEW.id;
            END
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TRIGGER ${triggerNames[3]} AFTER DELETE ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("OLD.timestamp")});
            END
            """.trimIndent()
        )
    }

    /**
     * Bound each call by days and release the writer between buckets.
     * Days whose midnight boundaries cannot fit in a Long remain dirty;
     * no supported aggregate range can include those full days.
     */
    suspend fun rebuildSome(maxDays: Int = 4): Int {
        require(maxDays in 1..32)
        var rebuilt = 0
        repeat(maxDays) {
            currentCoroutineContext().ensureActive()
            val processed = database.withTransaction {
                val db = database.openHelper.writableDatabase
                if (!available(db)) return@withTransaction false
                val day = db.query(
                    "SELECT day FROM $DIRTY WHERE day >= ? AND day <= ? ORDER BY day ASC LIMIT 1",
                    arrayOf<Any>(Long.MIN_VALUE / DAY_MS, Long.MAX_VALUE / DAY_MS - 1)
                ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }
                    ?: return@withTransaction false
                val start = Math.multiplyExact(day, DAY_MS)
                val end = Math.addExact(start, DAY_MS)
                db.execSQL("DELETE FROM $ROLLUP WHERE day = ?", arrayOf<Any>(day))
                db.execSQL(
                    """
                    INSERT INTO $ROLLUP
                    SELECT ?, track_id, COUNT(*), SUM(playDuration)
                    FROM listening_events WHERE timestamp >= ? AND timestamp < ?
                    GROUP BY track_id
                    """.trimIndent(),
                    arrayOf<Any>(day, start, end)
                )
                db.execSQL("DELETE FROM $DIRTY WHERE day = ?", arrayOf<Any>(day))
                true
            }
            if (!processed) return rebuilt
            rebuilt++
        }
        return rebuilt
    }

    /** usedRollup includes mixed reads; false means the entire range used raw history. */
    data class Read(val totals: CombinedBasicStats, val usedRollup: Boolean)

    suspend fun read(
        start: Long,
        end: Long,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean
    ): Read = withContext(Dispatchers.IO) {
        suspend fun raw() = Read(
            database.statsDao().getCombinedBasicStatsFiltered(
                start,
                end,
                filterPodcasts,
                filterAudiobooks
            ),
            false
        )

        val days = fullDays(start, end) ?: return@withContext raw()
        val (first, last) = days
        val db = database.openHelper.readableDatabase
        if (!available(db)) return@withContext raw()
        val args = arrayOf<Any>(
            first,
            last,
            start,
            end,
            first * DAY_MS,
            last * DAY_MS,
            if (filterPodcasts) 1 else 0,
            if (filterAudiobooks) 1 else 0
        )
        try {
            // The eligibility check and both branches share one statement snapshot.
            // No write transaction is needed to keep a concurrent insert from
            // slipping between a cleanliness check and the aggregate read.
            db.query(
                """
                    WITH bounds AS (
                        SELECT ? AS first_day, ? AS last_day, ? AS start_ms, ? AS end_ms,
                               ? AS first_ms, ? AS last_ms, ? AS pod, ? AS audio
                    ), dirty_days AS (
                        SELECT d.day FROM $DIRTY d, bounds b
                        WHERE d.day >= b.first_day AND d.day < b.last_day
                    ), gate AS (
                        SELECT CASE WHEN (
                            NOT EXISTS (SELECT 1 FROM dirty_days)
                            OR (
                                (SELECT COUNT(*) FROM dirty_days) <= $MAX_MIXED_DIRTY_DAYS
                                AND EXISTS (
                                    SELECT 1 FROM $ROLLUP r, bounds b
                                    WHERE r.day >= b.first_day AND r.day < b.last_day
                                      AND NOT EXISTS (SELECT 1 FROM $DIRTY d WHERE d.day = r.day)
                                )
                            )
                        ) AND (SELECT COUNT(*) FROM sqlite_master
                            WHERE type = 'trigger' AND tbl_name = 'listening_events'
                              AND name IN ('stats_rollup_before_insert_v1', 'stats_rollup_insert_v1',
                                           'stats_rollup_update_v1', 'stats_rollup_delete_v1',
                                           'stats_rollup_before_update_v1')) = 5
                        THEN 1 ELSE 0 END AS clean
                    ), pieces AS (
                        SELECT r.track_id, r.plays, r.millis FROM $ROLLUP r, bounds b, gate g
                        WHERE g.clean = 1 AND r.day >= b.first_day AND r.day < b.last_day
                          AND NOT EXISTS (SELECT 1 FROM $DIRTY d WHERE d.day = r.day)
                        UNION ALL
                        SELECT le.track_id, COUNT(*), SUM(le.playDuration)
                        FROM gate g CROSS JOIN dirty_days d CROSS JOIN listening_events le
                        WHERE g.clean = 1
                          AND le.timestamp >= d.day * $DAY_MS
                          AND le.timestamp < (d.day + 1) * $DAY_MS
                        GROUP BY le.track_id
                        UNION ALL
                        SELECT le.track_id, COUNT(*), SUM(le.playDuration)
                        FROM listening_events le, bounds b, gate g
                        WHERE g.clean = 1 AND le.timestamp >= b.start_ms AND le.timestamp < b.first_ms
                        GROUP BY le.track_id
                        UNION ALL
                        SELECT le.track_id, COUNT(*), SUM(le.playDuration)
                        FROM listening_events le, bounds b, gate g
                        WHERE g.clean = 1 AND le.timestamp >= b.last_ms AND le.timestamp <= b.end_ms
                        GROUP BY le.track_id
                        UNION ALL
                        SELECT le.track_id, COUNT(*), SUM(le.playDuration)
                        FROM listening_events le, bounds b, gate g
                        WHERE g.clean = 0 AND le.timestamp >= b.start_ms AND le.timestamp <= b.end_ms
                        GROUP BY le.track_id
                    ), played AS (
                        SELECT track_id, SUM(plays) AS plays, SUM(millis) AS millis
                        FROM pieces GROUP BY track_id
                    ), eligible AS (
                        SELECT p.track_id, p.plays, p.millis, t.artist, t.album, t.album_manually_set
                        FROM played p JOIN tracks t ON p.track_id = t.id CROSS JOIN bounds b
                        WHERE (b.pod = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
                          AND (b.audio = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
                    )
                    SELECT COALESCE(SUM(millis), 0), COALESCE(SUM(plays), 0), COUNT(*), COUNT(DISTINCT artist),
                        (SELECT COUNT(*) FROM (
                            SELECT 1 FROM eligible t LEFT JOIN enriched_metadata em ON t.track_id = em.track_id
                            WHERE $RANKED_ALBUM_ELIGIBILITY
                            GROUP BY t.album, t.artist HAVING COUNT(DISTINCT t.track_id) > 1
                        )), (SELECT clean FROM gate)
                    FROM eligible
                """.trimIndent(),
                args
            ).use { cursor ->
                check(cursor.moveToFirst())
                Read(
                    CombinedBasicStats(
                        cursor.getLong(0),
                        cursor.getInt(1),
                        cursor.getInt(2),
                        cursor.getInt(3),
                        cursor.getInt(4)
                    ),
                    cursor.getInt(5) == 1
                )
            }
        } catch (_: SQLiteException) {
            // Derived tables may have been removed by a recovery operation.
            // Do not swallow cancellation or fail the authoritative read.
            raw()
        }
    }

    // Detect absent tables/triggers before selecting derived rows. This is
    // not a complete recovery/integrity check; reset after any external DB swap.
    private fun available(db: SupportSQLiteDatabase): Boolean = db.query(
        "SELECT COUNT(*) FROM sqlite_master WHERE (type = 'table' AND name IN (?, ?)) OR (type = 'trigger' AND name IN (?, ?, ?, ?, ?))",
        arrayOf<Any>(ROLLUP, DIRTY, *triggerNames.toTypedArray())
    )
        .use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 7 }
}
