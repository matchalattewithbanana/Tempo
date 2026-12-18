package me.avinas.tempo.data.local

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
            init {
                require(first <= last)
            }

            fun intersects(start: Long?, end: Long?): Boolean =
                (start == null || last >= start) && (end == null || first <= end)
        }
    }

    private val mutex = Mutex()
    private data class Installation(val token: String, val schemaVersion: Long)
    private var installation: Installation? = null

    companion object {
        private const val TABLE = "stats_history_changes_v1"
        private const val TABLE_SQL =
            "CREATE TABLE $TABLE(id INTEGER PRIMARY KEY, first_ms INTEGER, " +
                "last_ms INTEGER, unknown INTEGER NOT NULL, generation TEXT NOT NULL)"

        // Both columns are updated from the previous row values. NULL is the
        // empty sentinel, so even Long.MIN_VALUE/MAX_VALUE are valid timestamps.
        private fun record(value: String) = """
            UPDATE $TABLE SET
                first_ms = CASE WHEN first_ms IS NULL THEN $value ELSE MIN(first_ms, $value) END,
                last_ms = CASE WHEN last_ms IS NULL THEN $value ELSE MAX(last_ms, $value) END
            WHERE id = 1;
        """.trimIndent()

        // Use the same definitions for installation and integrity verification.
        // A same-name trigger is not necessarily the trigger we installed.
        private val triggerSql = linkedMapOf(
            "stats_history_before_insert_v1" to """
                CREATE TRIGGER stats_history_before_insert_v1 BEFORE INSERT ON listening_events
                WHEN EXISTS (SELECT 1 FROM listening_events WHERE id = NEW.id) BEGIN
                    ${record("(SELECT timestamp FROM listening_events WHERE id = NEW.id)")}
                END
            """.trimIndent(),
            "stats_history_before_update_v1" to """
                CREATE TRIGGER stats_history_before_update_v1 BEFORE UPDATE ON listening_events
                WHEN NEW.id != OLD.id AND EXISTS (SELECT 1 FROM listening_events WHERE id = NEW.id) BEGIN
                    ${record("(SELECT timestamp FROM listening_events WHERE id = NEW.id)")}
                END
            """.trimIndent(),
            "stats_history_insert_v1" to
                "CREATE TRIGGER stats_history_insert_v1 AFTER INSERT ON listening_events BEGIN " +
                "${record("NEW.timestamp")} END",
            "stats_history_update_v1" to
                "CREATE TRIGGER stats_history_update_v1 AFTER UPDATE ON listening_events BEGIN " +
                "${record("OLD.timestamp")} ${record("NEW.timestamp")} END",
            "stats_history_delete_v1" to
                "CREATE TRIGGER stats_history_delete_v1 AFTER DELETE ON listening_events BEGIN " +
                "${record("OLD.timestamp")} END"
        )
    }

    /**
     * Install a new generation. The owner must clear the entire cache first,
     * and must do so again before reopening after a database restore.
     */
    suspend fun reset() = mutex.withLock {
        installation = null
        val token = UUID.randomUUID().toString()
        val installed = database.withTransaction {
            val db = database.openHelper.writableDatabase
            triggerSql.keys.forEach { db.execSQL("DROP TRIGGER IF EXISTS $it") }
            db.execSQL("DROP TABLE IF EXISTS $TABLE")
            db.execSQL(TABLE_SQL)
            db.execSQL(
                "INSERT INTO $TABLE(id, unknown, generation) VALUES (1, 1, ?)",
                arrayOf<Any>(token)
            )
            triggerSql.values.forEach { db.execSQL(it.trim()) }
            Installation(token, schemaVersion(db))
        }
        installation = installed
    }

    /**
     * Apply invalidation before acknowledging the envelope in the same writer
     * transaction. The callback must be short, non-suspending, and must not
     * access the database. A failure rolls back acknowledgment; repeated
     * invalidation is harmless. Cancellation cannot lose an acknowledged
     * envelope between a successful commit and returning to the caller.
     */
    suspend fun consume(invalidate: (Change) -> Unit): Change = mutex.withLock {
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            val expected = installation
            if (expected == null || !available(db, expected)) {
                // Once integrity is lost, never resume selective invalidation
                // merely because a later schema check appears healthy.
                installation = null
                invalidate(Change.Unknown)
                return@withTransaction Change.Unknown
            }
            val change = db.query(
                "SELECT first_ms, last_ms, unknown, generation FROM $TABLE WHERE id = 1"
            ).use { cursor ->
                when {
                    !cursor.moveToFirst() || cursor.getString(3) != expected.token -> {
                        installation = null
                        Change.Unknown
                    }
                    cursor.getInt(2) != 0 -> Change.Unknown
                    cursor.isNull(0) && cursor.isNull(1) -> Change.None
                    cursor.isNull(0) || cursor.isNull(1) -> Change.Unknown
                    cursor.getLong(0) > cursor.getLong(1) -> Change.Unknown
                    else -> Change.Range(cursor.getLong(0), cursor.getLong(1))
                }
            }
            invalidate(change)
            if (installation != null) {
                db.execSQL(
                    "UPDATE $TABLE SET first_ms = NULL, last_ms = NULL, unknown = 0 WHERE id = 1"
                )
            }
            change
        }
    }

    private fun schemaVersion(db: SupportSQLiteDatabase): Long =
        db.query("PRAGMA schema_version").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    private fun available(db: SupportSQLiteDatabase, expected: Installation): Boolean {
        // Detect even a drop/recreate between observations. Unrelated DDL also
        // disables the optimization until reset, which is deliberately conservative.
        if (schemaVersion(db) != expected.schemaVersion) return false
        val definitions = mutableMapOf<String, String>()
        db.query(
            "SELECT name, sql FROM sqlite_master WHERE (type = 'table' AND name = ?) OR " +
                "(type = 'trigger' AND tbl_name = 'listening_events' AND name IN (?, ?, ?, ?, ?))",
            arrayOf<Any>(TABLE, *triggerSql.keys.toTypedArray())
        ).use { cursor ->
            while (cursor.moveToNext()) definitions[cursor.getString(0)] = cursor.getString(1)
        }
        return definitions[TABLE] == TABLE_SQL &&
            triggerSql.all { (name, sql) -> definitions[name] == sql.trim() }
    }
}
