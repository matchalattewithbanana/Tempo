package me.avinas.tempo.data.local

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import me.avinas.tempo.data.local.dao.PLAYED_TRACK_TOTALS
import me.avinas.tempo.data.local.dao.RANKED_ALBUM_COUNT
import me.avinas.tempo.data.local.dao.RANKED_ALBUM_GROUPS
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Compare the actual DAO annotation SQL with an independent event-level reference.
 * No Android device is required for the JDBC test.
 */
class RankingPreaggregationTest {
    @Test
    fun albumRankingsAndArtistTotalsMatchEventLevelReference() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            seed(db)
            for ((start, end) in listOf(0 to 100, 10 to 10, 20 to 40, 101 to 200)) {
                for (podcasts in 0..1) {
                    for (audiobooks in 0..1) {
                        val args = mapOf<String, Any>(
                            "startTime" to start,
                            "endTime" to end,
                            "filterPodcasts" to podcasts,
                            "filterAudiobooks" to audiobooks,
                            "limit" to 100,
                            "offset" to 0,
                            "maxArtists" to -1
                        )
                        val modes = listOf(
                            Triple("ByPlayCount", "play_count DESC, total_time_ms DESC", false),
                            Triple("ByTime", "total_time_ms DESC, play_count DESC", false),
                            Triple(
                                "ByCombinedScore",
                                "combined_score DESC, play_count DESC, total_time_ms DESC",
                                true
                            )
                        )
                        for ((suffix, ordering, combined) in modes) {
                            val reference = albumReference(ordering, combined)
                            val expected = rows(db, reference, args)
                            assertEquals(
                                expected,
                                rows(
                                    db,
                                    daoSql(
                                        "StatsFilteredQueries.kt",
                                        "getTopAlbums${suffix}Filtered"
                                    ),
                                    args
                                )
                            )
                            assertEquals(
                                listOf(listOf(expected.size.toString())),
                                rows(db, RANKED_ALBUM_COUNT, args)
                            )
                            for (query in listOf("Same", "Air", "%", "_", "missing")) {
                                // Rank the event-level result BEFORE filtering. SQL LIKE retains
                                // the existing wildcard semantics and ASCII case behavior.
                                val matching = rows(db, reference, args).mapIndexedNotNull {
                                        index,
                                        row
                                    ->
                                    val match =
                                        rows(
                                            db,
                                            "SELECT :album LIKE '%' || :query || '%' OR :" +
                                                "artist LIKE '%' || " +
                                                ":query || '%'",
                                            mapOf(
                                                "album" to row[0]!!,
                                                "artist" to row[1]!!,
                                                "query" to query
                                            )
                                        )
                                    if (match.single().single() ==
                                        "1"
                                    ) {
                                        row + (index + 1).toString()
                                    } else {
                                        null
                                    }
                                }
                                assertEquals(
                                    matching.take(2),
                                    rows(
                                        db,
                                        daoSql("StatsSearchQueries.kt", "searchTopAlbums$suffix"),
                                        args + mapOf("query" to query, "limit" to 2)
                                    )
                                )
                            }
                            assertEquals(
                                expected.drop(1).take(2),
                                rows(
                                    db,
                                    daoSql(
                                        "StatsFilteredQueries.kt",
                                        "getTopAlbums${suffix}Filtered"
                                    ),
                                    args + mapOf("limit" to 2, "offset" to 1)
                                )
                            )
                        }
                        val raw = """
                        SELECT t.artist, COUNT(le.id), SUM(le.playDuration), COUNT(DISTINCT t.id),
                            MIN(le.timestamp), MAX(le.timestamp)
                        FROM listening_events le JOIN tracks t ON t.id = le.track_id
                        WHERE le.timestamp BETWEEN :startTime AND :endTime AND $FILTERS
                        GROUP BY t.artist ORDER BY COUNT(le.id) DESC, t.artist ASC LIMIT :maxArtists
                        """.trimIndent()
                        assertEquals(
                            rows(db, raw, args),
                            rows(
                                db,
                                daoSql("StatsFilteredQueries.kt", "getAllArtistStatsRawFiltered"),
                                args
                            )
                        )
                    }
                }
            }
        }
    }

    private fun albumReference(order: String, combined: Boolean): String {
        val grouped = """
            SELECT t.album, t.artist,
                COALESCE(MAX(NULLIF(em.album_art_url, '')), MAX(NULLIF(t.album_art_url, ''))) AS album_art_url,
                COUNT(le.id) AS play_count, SUM(le.playDuration) AS total_time_ms,
                COUNT(DISTINCT t.id) AS unique_tracks
            FROM listening_events le JOIN tracks t ON t.id = le.track_id
            LEFT JOIN enriched_metadata em ON em.track_id = t.id
            WHERE le.timestamp BETWEEN :startTime AND :endTime AND $FILTERS
                AND t.album IS NOT NULL AND TRIM(t.album) != ''
                AND (t.album_manually_set = 1 OR em.release_type IS NULL OR LOWER(em.release_type) != 'single')
            GROUP BY t.album, t.artist HAVING COUNT(DISTINCT t.id) > 1
        """.trimIndent()
        val scoring = if (combined) {
            """
            , scored AS (
                SELECT stats.*,
                    CASE WHEN (SELECT MAX(play_count) FROM stats) > 0 AND (SELECT MAX(total_time_ms) FROM stats) > 0
                    THEN 0.5 * CAST(play_count AS REAL) / (SELECT MAX(play_count) FROM stats)
                       + 0.5 * CAST(total_time_ms AS REAL) / (SELECT MAX(total_time_ms) FROM stats)
                    ELSE 0.0 END AS combined_score
                FROM stats
            )
        """
        } else {
            ""
        }
        val table = if (combined) "scored" else "stats"
        return "WITH stats AS ($grouped)$scoring SELECT album, artist, album_art_" +
            "url, play_count, total_time_ms, unique_tracks FROM $table ORDER " +
            "BY $order, album ASC, artist ASC"
    }

    private fun daoSql(file: String, method: String): String {
        val dir = listOf(
            File("src/main/java/me/avinas/tempo/data/local/dao"),
            File("app/src/main/java/me/avinas/tempo/data/local/dao")
        ).first(File::isDirectory)
        val text = File(dir, file).readText()
        val end = text.indexOf("suspend fun $method(")
        check(end >= 0) { "DAO method not found: $method" }
        val annotation = text.substring(0, end).substringAfterLast("@Query(")
        return annotation.substringAfter("\"\"\"").substringBefore("\"\"\"")
            .replace("\$PLAYED_TRACK_TOTALS", PLAYED_TRACK_TOTALS)
            .replace("\$RANKED_ALBUM_GROUPS", RANKED_ALBUM_GROUPS)
            .replace("\$RANKED_ALBUM_COUNT", RANKED_ALBUM_COUNT)
    }

    private fun rows(db: Connection, sql: String, args: Map<String, Any>): List<List<String?>> {
        val names = mutableListOf<String>()
        val prepared = Regex(":([A-Za-z][A-Za-z0-9]*)").replace(sql) {
            names.add(it.groupValues[1])
            "?"
        }
        return db.prepareStatement(prepared).use { statement ->
            names.forEachIndexed { i, name -> statement.setObject(i + 1, args.getValue(name)) }
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) {
                        add(
                            (1..result.metaData.columnCount).map(result::getString)
                        )
                    }
                }
            }
        }
    }

    private fun seed(db: Connection) {
        db.createStatement().use { s ->
            s.execute(
                "CREATE TABLE tracks(id INTEGER PRIMARY KEY, album TEXT, artist " +
                    "TEXT NOT NULL, content_type TEXT, album_art_url TEXT)"
            )
            s.execute(
                "CREATE TABLE enriched_metadata(track_id INTEGER UNIQUE, " +
                    "release_type TEXT, album_art_url TEXT)"
            )
            s.execute(
                "CREATE TABLE listening_events(id INTEGER PRIMARY KEY, track_id " +
                    "INTEGER, timestamp INTEGER, playDuration INTEGER)"
            )
            s.execute(
                """
                INSERT INTO tracks VALUES
                (1,'Same','Air','MUSIC','local'),(2,'Same','Air','MUSIC',NULL),
                (3,'Same','Air Supply','MUSIC',NULL),(4,'Same','Air Supply','PODCAST',NULL),
                (5,'Single only','Air','MUSIC',NULL),(6,'Single only','Air','MUSIC',NULL),
                (7,'  ','Air','MUSIC',NULL),(8,'  ','Air','MUSIC',NULL),
                (9,'Other','Other','AUDIOBOOK',NULL),(10,'Other','Other',NULL,NULL),
                (11,'Unplayed','Air','MUSIC',NULL),(12,'Unplayed','Air','MUSIC',NULL),
                (13,'Zero','Z','MUSIC',NULL),(14,'Zero','Z','MUSIC',NULL)
                """.trimIndent()
            )
            s.execute("ALTER TABLE tracks ADD COLUMN album_manually_set INTEGER NOT NULL DEFAULT 0")
            s.execute("UPDATE tracks SET album_manually_set = 1 WHERE id = 5")
            s.execute("INSERT INTO enriched_metadata VALUES (2,'album','remote'),(5,'SINGLE',NULL)")
            s.execute(
                """
                INSERT INTO listening_events VALUES
                (1,1,10,1000),(2,1,10,3000),(3,2,10,2000),(4,2,40,500),
                (5,3,10,3000),(6,4,10,3000),(7,5,10,9000),(8,6,10,9000),
                (9,7,10,100),(10,8,10,100),(11,9,10,1000),(12,10,10,1000),
                (13,11,10,1000),(14,13,10,0),(15,14,10,0)
                """.trimIndent()
            )
        }
    }

    private companion object {
        const val FILTERS = """
            (:filterPodcasts = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
            AND (:filterAudiobooks = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')
        """
    }
}
