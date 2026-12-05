package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpotifyCursorPersistenceTest {
    @Test fun cursorWritePreservesSettingsAndRejectsStaleOrResetCursor() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.userPreferencesDao()
            assertTrue(dao.saveSpotifyImportCursor(null, "100", 1L))
            val prefs = dao.getSync()!!.copy(filterPodcasts = false, smartChallengeNotifHour = 9)
            dao.upsert(prefs)
            assertTrue(dao.saveSpotifyImportCursor("100", "200", 2L))
            assertEquals(prefs.copy(spotifyImportCursor = "200", lastSpotifyImportTimestamp = 2L), dao.getSync())
            assertFalse(dao.saveSpotifyImportCursor("100", "300", 3L))
            val reset = dao.getSync()!!.copy(spotifyImportCursor = null)
            dao.upsert(reset)
            assertFalse(dao.saveSpotifyImportCursor("200", "300", 3L))
            assertEquals(reset, dao.getSync())
            assertTrue(dao.saveSpotifyImportCursor(null, "400", 4L))
        } finally {
            db.close()
        }
    }
}
