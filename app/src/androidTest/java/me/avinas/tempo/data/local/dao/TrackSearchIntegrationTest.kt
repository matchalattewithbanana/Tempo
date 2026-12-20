package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Track
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackSearchIntegrationTest {
    @Test fun combinedSearchPreservesIndependentCapsAndTitlePriority() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.trackDao()
            val words =
                listOf(
                    "Radiohead",
                    "Beyoncé",
                    "Beyonce",
                    "空の音",
                    "100%_Real",
                    "a_b",
                    "a b",
                    "O'Brien"
                )
            dao.insertAll(
                (1..240).map { i ->
                    Track(
                        title = words[i % words.size] + " " + (i % 9),
                        artist = words[(i / 2) % words.size],
                        album = null,
                        duration = null,
                        albumArtUrl = if (i % 3 == 0) "https://example.test/$i.jpg" else null,
                        spotifyId = null,
                        musicbrainzId = null
                    )
                }
            )
            val queries = listOf(
                "", "head", "Radio", "空", "の音", "%", "_", "a_b", "Beyonce", "Beyoncé",
                "O'Brien", "missing", " "
            )
            for (query in queries) {
                val expected = (dao.searchByTitle(query) + dao.searchByArtist(query)).distinctBy {
                    it.id
                }
                assertEquals("query: $query", expected, dao.searchByTitleOrArtist(query))
            }
        } finally {
            db.close()
        }
    }
}
