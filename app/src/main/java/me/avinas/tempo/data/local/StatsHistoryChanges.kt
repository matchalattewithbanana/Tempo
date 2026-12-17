package me.avinas.tempo.data.local

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Opt-in candidate for a bounded, transactional history change feed.
 * Not installed by production startup. One consumer owns consume() and must
 * invalidate its entire cache on Unknown, archive writes or observer failure.
 * A range is an inclusive envelope, not a list of every modified timestamp.
 */
internal class StatsHistoryChanges(private val database: AppDatabase) {
    sealed interface Change {
        data object Unknown : Change
        data object None : Change
        data class Range(val first: Long, val last: Long) : Change {
            init { require(first <= last) }

            fun intersects(start: Long?, end: Long?): Boolean =
                (start == null || last >= start) && (end == null || first <= end)
        }
    }

    companion object {
        private const val TABLE = "stats_history_changes_v1"
        private val triggers = listOf(
            "stats_history_before_insert_v1",
            "stats_history_before_update_v1",
            "stats_history_insert_v1",
            "stats_history_update_v1",
            "stats_history_delete_v1",
        )

        // Both columns are updated from the previous row values. NULL is the
        // empty sentinel, so even Long.MIN_VALUE/MAX_VALUE are valid timestamps.
        private fun record(value: String) = """
            UPDATE $TABLE SET
                first_ms = CASE WHEN first_ms IS NULL THEN $value ELSE MIN(first_ms, $value) END,
                last_ms = CASE WHEN last_ms IS NULL THEN $value ELSE MAX(last_ms, $value) END
            WHERE id = 1;
        """.trimIndent()
    }

    /** Install/reset only with an empty or invalidated consumer cache. */
    suspend fun reset() = database.withTransaction {
        val db = database.openHelper.writableDatabase
        triggers.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        db.execSQL("CREATE TABLE $TABLE(id INTEGER PRIMARY KEY, first_ms INTEGER, last_ms INTEGER, unknown INTEGER NOT NULL)")
        db.execSQL("INSERT INTO $TABLE(id, unknown) VALUES (1, 1)")
        // REPLACE may silently delete a conflicting primary key with recursive
        // triggers disabled. Capture that old timestamp before the write.
        db.execSQL("""
            CREATE TRIGGER ${triggers[0]} BEFORE INSERT ON listening_events
            WHEN EXISTS (SELECT 1 FROM listening_events WHERE id = NEW.id) BEGIN
                ${record("(SELECT timestamp FROM listening_events WHERE id = NEW.id)")}
            END
        """.trimIndent())
        // UPDATE OR REPLACE can also overwrite a different primary-key row.
        db.execSQL("""
            CREATE TRIGGER ${triggers[1]} BEFORE UPDATE ON listening_events
            WHEN NEW.id != OLD.id AND EXISTS (SELECT 1 FROM listening_events WHERE id = NEW.id) BEGIN
                ${record("(SELECT timestamp FROM listening_events WHERE id = NEW.id)")}
            END
        """.trimIndent())
        db.execSQL("CREATE TRIGGER ${triggers[2]} AFTER INSERT ON listening_events BEGIN ${record("NEW.timestamp")} END")
        db.execSQL("CREATE TRIGGER ${triggers[3]} AFTER UPDATE ON listening_events BEGIN ${record("OLD.timestamp")} ${record("NEW.timestamp")} END")
        db.execSQL("CREATE TRIGGER ${triggers[4]} AFTER DELETE ON listening_events BEGIN ${record("OLD.timestamp")} END")
    }

    /**
     * Apply invalidation before acknowledging the envelope in the same writer
     * transaction. The callback must be short, non-suspending, and must not
     * access the database. A failure rolls back acknowledgment; repeated
     * invalidation is harmless. Cancellation cannot lose an acknowledged
     * envelope between a successful commit and returning to the caller.
     */
    suspend fun consume(invalidate: (Change) -> Unit): Change = database.withTransaction {
        val db = database.openHelper.writableDatabase
        if (!available(db)) {
            invalidate(Change.Unknown)
            return@withTransaction Change.Unknown
        }
        val change = db.query("SELECT first_ms, last_ms, unknown FROM $TABLE WHERE id = 1").use { cursor ->
            when {
                !cursor.moveToFirst() -> Change.Unknown
                cursor.getInt(2) != 0 -> Change.Unknown
                cursor.isNull(0) && cursor.isNull(1) -> Change.None
                cursor.isNull(0) || cursor.isNull(1) -> Change.Unknown
                cursor.getLong(0) > cursor.getLong(1) -> Change.Unknown
                else -> Change.Range(cursor.getLong(0), cursor.getLong(1))
            }
        }
        invalidate(change)
        db.execSQL("UPDATE $TABLE SET first_ms = NULL, last_ms = NULL, unknown = 0 WHERE id = 1")
        change
    }

    private fun available(db: SupportSQLiteDatabase): Boolean =
        db.query(
            "SELECT COUNT(*) FROM sqlite_master WHERE (type = 'table' AND name = ?) OR " +
                "(type = 'trigger' AND tbl_name = 'listening_events' AND name IN (?, ?, ?, ?, ?))",
            arrayOf<Any>(TABLE, *triggers.toTypedArray()),
        ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == triggers.size + 1 }
}
