package me.avinas.tempo.data.local

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses compiler-exported schema 59, never a hand-written approximation. */
class Migration59To60Test {
    @Test fun preservesAlbumRowsAndIndependentOverrides() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { connection ->
            ShippedSchemas.load(59).createIn(connection)
            connection.createStatement().use { sql ->
                sql.execute("PRAGMA foreign_keys = ON")
                sql.execute(
                    "INSERT INTO artists(id,name,normalized_name,genres) VALUES (1,'Artist','artist','[]')"
                )
                sql.execute(
                    "INSERT INTO albums(id,title,artist_id,release_year,release_type) VALUES (1,'Record',1,1999,'EP'),(2,'Unknown',1,NULL,NULL)"
                )
                sql.execute(
                    "CREATE INDEX index_tracks_title_lower ON tracks(title COLLATE NOCASE, artist COLLATE NOCASE)"
                )
                val db = Proxy.newProxyInstance(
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
                                    m,
                                    a
                                ->
                                when (m.name) {
                                    "moveToNext" -> rs.next()
                                    "getColumnIndex" -> rs.findColumn(a!![0] as String) - 1
                                    "getString" -> rs.getString((a!![0] as Int) + 1)
                                    "close" -> {
                                        rs.close()
                                        statement.close()
                                        null
                                    }
                                    else -> error(m.name)
                                }
                            } as Cursor
                        }
                        else -> error(method.name)
                    }
                } as SupportSQLiteDatabase
                fun rows() = sql.executeQuery(
                    "SELECT id,title,artist_id,release_year,release_type,release_year_manually_set,release_type_manually_set FROM albums ORDER BY id"
                ).use { rs ->
                    buildList {
                        while (rs.next()) add((1..7).map { rs.getObject(it)?.toString() })
                    }
                }
                AppDatabase.MIGRATION_59_60.migrate(db)
                assertEquals(
                    listOf(
                        listOf("1", "Record", "1", "1999", "EP", "0", "0"),
                        listOf("2", "Unknown", "1", null, null, "0", "0")
                    ),
                    rows()
                )
                sql.execute(
                    "UPDATE albums SET release_year=NULL,release_year_manually_set=1 WHERE id=1"
                )
                sql.execute("UPDATE albums SET release_type_manually_set=1 WHERE id=2")
                val locked = rows()
                AppDatabase.MIGRATION_59_60.migrate(db)
                assertEquals(locked, rows())
                sql.execute("PRAGMA user_version = 60")
                // The migration itself does not write Room's identity hash; Room owns that step.
                val diff = LiveDatabase(connection).diffAgainst(ShippedSchemas.load(60))
                assertTrue(diff.joinToString("\n"), diff.isEmpty())
                sql.executeQuery("PRAGMA foreign_key_check").use { assertFalse(it.next()) }
            }
        }
    }
}
