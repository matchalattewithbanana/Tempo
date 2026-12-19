package me.avinas.tempo.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Durable revision for the inputs and outputs of a full XP/badge pass.
 * Install and inspect inside the same writer transaction as the refresh.
 */
internal object GamificationFreshness {
    private const val TABLE = "gamification_refresh_state"
    private val sources = listOf(
        "listening_events",
        "track_artists",
        "tracks",
        "enriched_metadata",
        "daily_challenges",
        "user_level",
        "badges"
    )
    private val definitions = sources.flatMap { table ->
        listOf("INSERT", "UPDATE", "DELETE").map { operation ->
            val name = "gamification_${table}_$operation"
            name to "CREATE TRIGGER $name AFTER $operation ON $table BEGIN " +
                "UPDATE $TABLE SET revision = revision + 1, refreshed_for = NULL WHERE id = 1; END"
        }
    }.toMap()

    /** Repair missing or altered triggers and discard any now-untrustworthy stamp. */
    fun install(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE " +
                "(id INTEGER PRIMARY KEY, revision INTEGER NOT NULL, refreshed_for TEXT)"
        )
        db.execSQL("INSERT OR IGNORE INTO $TABLE (id, revision) VALUES (1, 0)")
        val actual = mutableMapOf<String, String?>()
        db.query(
            "SELECT name, sql FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'gamification_%'"
        ).use { cursor ->
            while (cursor.moveToNext()) actual[cursor.getString(0)] = cursor.getString(1)
        }
        val repairs = definitions.filter { (name, sql) -> actual[name] != sql }
        if (repairs.isEmpty()) return

        db.execSQL("UPDATE $TABLE SET revision = revision + 1, refreshed_for = NULL WHERE id = 1")
        for ((name, sql) in repairs) {
            db.execSQL("DROP TRIGGER IF EXISTS $name")
            db.execSQL(sql)
        }
    }

    /** Invalidate stamps even if a trigger was removed and identically recreated. */
    fun schemaVersion(db: SupportSQLiteDatabase): Long =
        db.query("PRAGMA schema_version").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }

    fun read(db: SupportSQLiteDatabase): State =
        db.query("SELECT revision, refreshed_for FROM $TABLE WHERE id = 1").use { cursor ->
            check(cursor.moveToFirst()) { "Gamification refresh state is missing" }
            State(cursor.getLong(0), cursor.getString(1))
        }

    fun markFresh(db: SupportSQLiteDatabase, revision: Long, key: String) {
        db.execSQL(
            "UPDATE $TABLE SET refreshed_for = ? WHERE id = 1 AND revision = ?",
            arrayOf<Any>(key, revision)
        )
    }

    data class State(val revision: Long, val refreshedFor: String?)
}
