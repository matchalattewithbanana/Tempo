package me.avinas.tempo.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.DriverManager
import java.sql.SQLException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class Migration63To64Test {
    @Test
    fun keepsLegacyRowsAndDeletingABatchRetainsItsPlays() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            ShippedSchemas.load(63).createIn(connection)
            connection.createStatement().use { sql ->
                sql.execute("PRAGMA foreign_keys = ON")
                sql.execute(
                    "CREATE INDEX index_tracks_title_lower " +
                        "ON tracks(title COLLATE NOCASE, artist COLLATE NOCASE)"
                )
                sql.execute("INSERT INTO tracks(id,title,artist) VALUES (1,'Song','Artist')")
                sql.execute(
                    """
                    INSERT INTO listening_events(
                        id,track_id,timestamp,playDuration,completionPercentage,source,tz_offset_minutes
                    ) VALUES (1,1,60000,61000,55,'fm.last.import',-240)
                    """.trimIndent()
                )
                fun rows(select: String): List<List<Any?>> =
                    sql.executeQuery(select).use { cursor ->
                        buildList {
                            while (cursor.next()) {
                                add((1..cursor.metaData.columnCount).map(cursor::getObject))
                            }
                        }
                    }
                val legacy = rows("SELECT * FROM listening_events ORDER BY id").single()
                val database = Proxy.newProxyInstance(
                    SupportSQLiteDatabase::class.java.classLoader,
                    arrayOf(SupportSQLiteDatabase::class.java)
                ) { _, method, args ->
                    check(method.name == "execSQL") { method.name }
                    sql.execute(args!![0] as String)
                    null
                } as SupportSQLiteDatabase
                AppDatabase.MIGRATION_63_64.migrate(database)

                assertEquals(
                    listOf(legacy + listOf(null, null, null, null, null)),
                    rows("SELECT * FROM listening_events ORDER BY id")
                )
                assertEquals(emptyList<List<Any?>>(), rows("SELECT id FROM import_batches"))
                assertFalse(
                    rows("PRAGMA index_list(tracks)").any { "index_tracks_title_lower" in it }
                )
                assertThrows(SQLException::class.java) {
                    sql.execute("UPDATE listening_events SET import_batch_id = 'missing'")
                }
                sql.execute(
                    """
                    INSERT INTO import_batches(id,provider,parser_version,started_at,status)
                    VALUES ('batch-id','apple_music',1,60001,'complete')
                    """.trimIndent()
                )
                sql.execute(
                    """
                    UPDATE listening_events SET
                        import_batch_id = 'batch-id', timestamp_basis = 'end',
                        duration_basis = 'measured', skip_basis = 'provided', import_flags = 0
                    WHERE id = 1
                    """.trimIndent()
                )
                assertEquals(
                    listOf(listOf("batch-id", "end", "measured", "provided", 0)),
                    rows(
                        """
                        SELECT import_batch_id,timestamp_basis,duration_basis,skip_basis,import_flags
                        FROM listening_events
                        """.trimIndent()
                    )
                )
                sql.execute("DELETE FROM import_batches WHERE id = 'batch-id'")
                assertEquals(
                    listOf(legacy + listOf(null, "end", "measured", "provided", 0)),
                    rows("SELECT * FROM listening_events ORDER BY id")
                )
                sql.executeQuery("PRAGMA foreign_key_check").use { assertFalse(it.next()) }
            }
        }
    }
}
