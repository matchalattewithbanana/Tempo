package me.avinas.tempo.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class Migration64To65Test {
    @Test
    fun preservesLegacyAndImportEvidenceWithUnknownTrackingProvenance() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            ShippedSchemas.load(64).createIn(connection)
            connection.createStatement().use { sql ->
                sql.execute("PRAGMA foreign_keys = ON")
                sql.execute("INSERT INTO tracks(id,title,artist) VALUES (1,'Song','Artist')")
                sql.execute(
                    """
                    INSERT INTO import_batches(id,provider,parser_version,started_at,status)
                    VALUES ('batch','apple_music',1,60001,'complete')
                    """.trimIndent()
                )
                sql.execute(
                    """
                    INSERT INTO listening_events(
                        id,track_id,timestamp,playDuration,completionPercentage,source,
                        import_batch_id,duration_basis,tz_offset_minutes
                    ) VALUES (1,1,60000,61000,55,'apple_music','batch','measured',-240)
                    """.trimIndent()
                )
                fun row(): List<Any?> = sql.executeQuery(
                    "SELECT * FROM listening_events WHERE id = 1"
                ).use { cursor ->
                    check(cursor.next())
                    (1..cursor.metaData.columnCount).map(cursor::getObject)
                }
                val existing = row()
                val db = Proxy.newProxyInstance(
                    SupportSQLiteDatabase::class.java.classLoader,
                    arrayOf(SupportSQLiteDatabase::class.java)
                ) { _, method, args ->
                    check(method.name == "execSQL") { method.name }
                    sql.execute(args!![0] as String)
                    null
                } as SupportSQLiteDatabase

                AppDatabase.MIGRATION_64_65.migrate(db)

                assertEquals(existing + listOf(null, null, null), row())
                sql.execute(
                    """
                    UPDATE listening_events SET tracking_capture_path = 'media_session',
                      tracking_duration_method = 'elapsed_playback',
                      tracking_confidence = 'player_reported' WHERE id = 1
                    """.trimIndent()
                )
                assertEquals(
                    existing + listOf("media_session", "elapsed_playback", "player_reported"),
                    row()
                )
                sql.executeQuery("PRAGMA foreign_key_check").use { assertFalse(it.next()) }
            }
        }
    }
}
