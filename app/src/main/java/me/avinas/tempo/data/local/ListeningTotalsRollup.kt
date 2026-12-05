package me.avinas.tempo.data.local

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import me.avinas.tempo.data.local.dao.RANKED_ALBUM_ELIGIBILITY
import me.avinas.tempo.data.stats.CombinedBasicStats

/**
 * Opt-in integration candidate for derived UTC-day/track totals.
 *
 * Not wired into production startup or statistics reads. Raw history remains
 * authoritative. Every operation uses a Room transaction; dirty ranges fall
 * back to the existing DAO rather than returning incomplete aggregates.
 * Installation/reset is explicit, never performed on the first UI query.
 */
internal class ListeningTotalsRollup(private val database: AppDatabase) {
    companion object {
        const val DAY_MS = 86_400_000L
        private const val ROLLUP = "stats_track_day_v1"
        private const val DIRTY = "stats_dirty_day_v1"

        private fun day(column: String) =
            "($column / $DAY_MS - CASE WHEN $column % $DAY_MS < 0 THEN 1 ELSE 0 END)"

        private val triggerNames = listOf(
            "stats_rollup_before_insert_v1",
            "stats_rollup_insert_v1",
            "stats_rollup_update_v1",
            "stats_rollup_delete_v1",
        )

        // Leave extreme Long endpoints to the authoritative DAO; calculating
        // midnight boundaries there could overflow signed 64-bit arithmetic.
        internal fun fullDays(start: Long, end: Long): Pair<Long, Long>? {
            if (start > end || start < Long.MIN_VALUE + DAY_MS || end > Long.MAX_VALUE - DAY_MS) return null
            val first = Math.floorDiv(start, DAY_MS) + if (Math.floorMod(start, DAY_MS) == 0L) 0 else 1
            val last = Math.floorDiv(end, DAY_MS) + if (Math.floorMod(end, DAY_MS) == DAY_MS - 1) 1 else 0
            return if (first < last) first to last else null
        }
    }

    /** Explicit destructive reset of derived data ONLY. Run off the foreground path. */
    suspend fun resetAndSeed() = database.withTransaction {
        val db = database.openHelper.writableDatabase
        triggerNames.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
        db.execSQL("DROP TABLE IF EXISTS $ROLLUP")
        db.execSQL("DROP TABLE IF EXISTS $DIRTY")
        db.execSQL("CREATE TABLE $ROLLUP(day INTEGER NOT NULL, track_id INTEGER NOT NULL, plays INTEGER NOT NULL, millis INTEGER NOT NULL, PRIMARY KEY(day, track_id)) WITHOUT ROWID")
        db.execSQL("CREATE TABLE $DIRTY(day INTEGER PRIMARY KEY)")
        db.execSQL("INSERT INTO $DIRTY SELECT DISTINCT ${day("timestamp")} FROM listening_events")
        // BEFORE INSERT catches the old primary-key row even when recursive
        // triggers are disabled and REPLACE does not fire the delete trigger.
        db.execSQL("""
            CREATE TRIGGER ${triggerNames[0]} BEFORE INSERT ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY SELECT ${day("timestamp")} FROM listening_events WHERE id = NEW.id;
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER ${triggerNames[1]} AFTER INSERT ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("NEW.timestamp")});
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER ${triggerNames[2]} AFTER UPDATE ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("OLD.timestamp")});
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("NEW.timestamp")});
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER ${triggerNames[3]} AFTER DELETE ON listening_events BEGIN
                INSERT OR IGNORE INTO $DIRTY VALUES (${day("OLD.timestamp")});
            END
        """.trimIndent())
    }

    /** Bound each call by days, not total library size. One busy day can still be large. */
    suspend fun rebuildSome(maxDays: Int = 4): Int = database.withTransaction {
        require(maxDays in 1..32)
        val db = database.openHelper.writableDatabase
        if (!available(db)) return@withTransaction 0
        val days = db.query("SELECT day FROM $DIRTY ORDER BY day DESC LIMIT ?", arrayOf<Any>(maxDays)).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
        for (day in days) {
            val start = Math.multiplyExact(day, DAY_MS)
            val end = Math.addExact(start, DAY_MS)
            db.execSQL("DELETE FROM $ROLLUP WHERE day = ?", arrayOf<Any>(day))
            db.execSQL("""
                INSERT INTO $ROLLUP
                SELECT ?, track_id, COUNT(*), SUM(playDuration)
                FROM listening_events WHERE timestamp >= ? AND timestamp < ?
                GROUP BY track_id
            """.trimIndent(), arrayOf<Any>(day, start, end))
            db.execSQL("DELETE FROM $DIRTY WHERE day = ?", arrayOf<Any>(day))
        }
        days.size
    }

    data class Read(val totals: CombinedBasicStats, val usedRollup: Boolean)

    suspend fun read(start: Long, end: Long, filterPodcasts: Boolean, filterAudiobooks: Boolean): Read =
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            val days = fullDays(start, end)
            if (days == null || !available(db) || hasDirtyDay(db, days)) {
                return@withTransaction Read(
                    database.statsDao().getCombinedBasicStatsFiltered(start, end, filterPodcasts, filterAudiobooks),
                    false,
                )
            }
            val (first, last) = days
            val args = arrayOf<Any>(
                first, last, start, first * DAY_MS, last * DAY_MS, end,
                if (filterPodcasts) 1 else 0, if (filterAudiobooks) 1 else 0,
            )
            val totals = db.query("""
                WITH pieces AS (
                    SELECT track_id, plays, millis FROM $ROLLUP WHERE day >= ? AND day < ?
                    UNION ALL
                    SELECT track_id, COUNT(*), SUM(playDuration) FROM listening_events
                    WHERE timestamp >= ? AND timestamp < ? GROUP BY track_id
                    UNION ALL
                    SELECT track_id, COUNT(*), SUM(playDuration) FROM listening_events
                    WHERE timestamp >= ? AND timestamp <= ? GROUP BY track_id
                ), played AS (
                    SELECT track_id, SUM(plays) AS plays, SUM(millis) AS millis
                    FROM pieces GROUP BY track_id
                ), eligible AS (
                    SELECT p.track_id, p.plays, p.millis, t.artist, t.album
                    FROM played p JOIN tracks t ON p.track_id = t.id
                    WHERE (? = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
                      AND (? = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
                )
                SELECT COALESCE(SUM(millis), 0), COALESCE(SUM(plays), 0), COUNT(*), COUNT(DISTINCT artist),
                    (SELECT COUNT(*) FROM (
                        SELECT 1 FROM eligible t LEFT JOIN enriched_metadata em ON t.track_id = em.track_id
                        WHERE $RANKED_ALBUM_ELIGIBILITY
                        GROUP BY t.album, t.artist HAVING COUNT(DISTINCT t.track_id) > 1
                    ))
                FROM eligible
            """.trimIndent(), args).use { cursor ->
                check(cursor.moveToFirst())
                CombinedBasicStats(cursor.getLong(0), cursor.getInt(1), cursor.getInt(2), cursor.getInt(3), cursor.getInt(4))
            }
            Read(totals, true)
        }

    private fun hasDirtyDay(db: SupportSQLiteDatabase, days: Pair<Long, Long>): Boolean =
        db.query("SELECT EXISTS(SELECT 1 FROM $DIRTY WHERE day >= ? AND day < ?)", arrayOf<Any>(days.first, days.second))
            .use { cursor -> cursor.moveToFirst() && cursor.getInt(0) != 0 }

    // Detect absent tables/triggers before selecting derived rows. This is
    // not a complete recovery/integrity check; reset after any external DB swap.
    private fun available(db: SupportSQLiteDatabase): Boolean =
        db.query("SELECT COUNT(*) FROM sqlite_master WHERE (type = 'table' AND name IN (?, ?)) OR (type = 'trigger' AND name IN (?, ?, ?, ?))",
            arrayOf<Any>(ROLLUP, DIRTY, *triggerNames.toTypedArray()))
            .use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 6 }
}
