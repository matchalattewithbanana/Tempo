package me.avinas.tempo.data.local

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Migration58To59Test {
    @Test
    fun removesOnlyExpectedIndexesAndPreservesHistory() {
        for (hasRuntimeIndex in listOf(false, true)) {
            DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
                val schema = ShippedSchemas.load(58)
                schema.createIn(connection)
                connection.createStatement().use { sql ->
                    sql.execute("PRAGMA foreign_keys = ON")
                    if (hasRuntimeIndex) {
                        sql.execute(
                            "CREATE INDEX index_tracks_title_lower ON tracks(title COLLATE NOCASE)"
                        )
                    }
                    sql.execute("INSERT INTO tracks(id,title,artist) VALUES (1,'Song','Artist')")
                    // Unknown and non-local historical offsets are legitimate schema-58 data.
                    sql.execute(
                        "INSERT INTO listening_events(id,track_id,timestamp,playDuration,completionPercentage,source,session_id,content_fingerprint,tz_offset_minutes) VALUES (1,1,1000,59999,50,'player','session','fingerprint',330),(2,1,300000,60001,50,'import',NULL,NULL,NULL),(3,1,600000,123,0,'player','another-session','another-fingerprint',-240)"
                    )
                    fun eventRows(): List<List<Any?>> =
                        sql.executeQuery("SELECT * FROM listening_events ORDER BY id").use { rs ->
                            buildList {
                                while (rs.next()) {
                                    add(
                                        (1..rs.metaData.columnCount).map(rs::getObject)
                                    )
                                }
                            }
                        }
                    fun indexes(table: String): Set<String> =
                        sql.executeQuery("PRAGMA index_list($table)").use { rs ->
                            buildSet { while (rs.next()) add(rs.getString("name")) }
                        }
                    val before = eventRows()
                    val expected =
                        schema.table("listening_events").indices.map { it.name }.toSet() -
                            setOf(
                                "index_listening_events_track_id",
                                "index_listening_events_source",
                                "index_listening_events_timestamp_track_id"
                            )
                    val proxy = Proxy.newProxyInstance(
                        SupportSQLiteDatabase::class.java.classLoader,
                        arrayOf(SupportSQLiteDatabase::class.java)
                    ) { _, method, args ->
                        when (method.name) {
                            "execSQL" -> {
                                sql.execute(args!![0] as String)
                                null
                            }
                            "query" -> {
                                val statement = connection.createStatement()
                                val rs = statement.executeQuery(args!![0] as String)
                                Proxy.newProxyInstance(
                                    Cursor::class.java.classLoader,
                                    arrayOf(Cursor::class.java)
                                ) {
                                        _,
                                        cursorMethod,
                                        cursorArgs
                                    ->
                                    when (cursorMethod.name) {
                                        "moveToNext" -> rs.next()
                                        "getColumnIndex" -> rs.findColumn(
                                            cursorArgs!![0] as String
                                        ) -
                                            1
                                        "getString" -> rs.getString((cursorArgs!![0] as Int) + 1)
                                        "close" -> {
                                            rs.close()
                                            statement.close()
                                            null
                                        }
                                        else -> error(cursorMethod.name)
                                    }
                                } as Cursor
                            }
                            else -> error(method.name)
                        }
                    } as SupportSQLiteDatabase

                    repeat(2) {
                        AppDatabase.MIGRATION_58_59.migrate(proxy)
                        assertEquals(before, eventRows())
                        sql.executeQuery(
                            "SELECT album_manually_set FROM tracks WHERE id = 1"
                        ).use { rs ->
                            assertTrue(rs.next())
                            assertEquals(0, rs.getInt(1))
                        }
                        assertEquals(expected, indexes("listening_events"))
                        assertEquals(
                            schema.table("tracks").indices.map {
                                it.name
                            }.toSet(),
                            indexes("tracks")
                        )
                        sql.executeQuery("PRAGMA integrity_check").use { rs ->
                            assertTrue(rs.next())
                            assertEquals("ok", rs.getString(1))
                        }
                        sql.executeQuery("PRAGMA foreign_key_check").use { rs ->
                            assertTrue(!rs.next())
                        }
                    }

                    sql.execute(
                        "INSERT INTO artists(id,name,normalized_name,genres) VALUES (1,'Fixture','fixture','[]')"
                    )
                    sql.execute(
                        "INSERT INTO albums(id,title,artist_id,release_year,release_type) VALUES (1,'Record',1,1999,'EP')"
                    )
                    repeat(2) {
                        AppDatabase.MIGRATION_59_60.migrate(proxy)
                        sql.executeQuery(
                            "SELECT release_year,release_type,release_year_manually_set,release_type_manually_set FROM albums WHERE id=1"
                        ).use { rs ->
                            assertTrue(rs.next())
                            assertEquals(1999, rs.getInt(1))
                            assertEquals("EP", rs.getString(2))
                            assertEquals(0, rs.getInt(3))
                            assertEquals(0, rs.getInt(4))
                        }
                        assertEquals(before, eventRows())
                        sql.executeQuery("PRAGMA foreign_key_check").use { rs ->
                            assertTrue(!rs.next())
                        }
                    }

                    // Mirrors the optional onOpen repair; the index is not part of Room's
                    // declared schema and must be absent during migration validation.
                    sql.execute(
                        "CREATE INDEX IF NOT EXISTS index_tracks_title_lower ON tracks(title COLLATE NOCASE, artist COLLATE NOCASE)"
                    )
                    sql.executeQuery(
                        "SELECT id FROM tracks WHERE title = 'SONG' COLLATE NOCASE AND artist = 'artist' COLLATE NOCASE"
                    ).use { rs ->
                        assertTrue(rs.next())
                        assertEquals(1, rs.getInt(1))
                    }
                }
            }
        }
    }
}
