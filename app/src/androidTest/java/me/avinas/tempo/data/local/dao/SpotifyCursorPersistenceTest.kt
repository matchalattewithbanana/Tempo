package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.UserPreferences
import me.avinas.tempo.data.spotify.SpotifyImportCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
            assertTrue(dao.saveSpotifyImportCursor(null, "owner", 100L, 1L))
            val prefs = dao.getSync()!!.copy(filterPodcasts = false, smartChallengeNotifHour = 9)
            dao.upsert(prefs)
            assertTrue(dao.saveSpotifyImportCursor("owner:100", "owner", 200L, 2L))
            assertEquals(
                prefs.copy(spotifyImportCursor = "owner:200", lastSpotifyImportTimestamp = 2L),
                dao.getSync()
            )
            assertFalse(dao.saveSpotifyImportCursor("owner:100", "owner", 300L, 3L))
            dao.saveSpotifyApiOnlyMode(true)
            assertEquals("owner:200", dao.getSync()!!.spotifyImportCursor)
            assertTrue(dao.getSync()!!.spotifyApiOnlyMode)
            val reset = dao.getSync()!!.copy(spotifyImportCursor = null)
            dao.upsert(reset)
            assertFalse(dao.saveSpotifyImportCursor("owner:200", "owner", 300L, 3L))
            assertEquals(reset, dao.getSync())
            assertTrue(dao.saveSpotifyImportCursor(null, "owner", 400L, 4L))
        } finally {
            db.close()
        }
    }

    @Test fun reconnectReplacesUnownedOrForeignCursorWithoutInheritingItsTimestamp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.userPreferencesDao()
            val legacy = "900"
            dao.upsert(UserPreferences(spotifyImportCursor = legacy))
            assertNull(SpotifyImportCursor.read(legacy, "first"))
            assertTrue(dao.saveSpotifyImportCursor(legacy, "first", 800L, 1L))
            val previous = dao.getSync()!!.spotifyImportCursor
            assertEquals(800L, SpotifyImportCursor.read(previous, "first"))
            assertNull(SpotifyImportCursor.read(previous, "second"))
            assertTrue(dao.saveSpotifyImportCursor(previous, "second", 100L, 2L))
            assertFalse(dao.saveSpotifyImportCursor(previous, "first", 950L, 3L))
            assertEquals("second:100", dao.getSync()!!.spotifyImportCursor)
        } finally {
            db.close()
        }
    }

    @Test fun preferenceEditsPreserveLatestCursorAndRespectAnExplicitReset() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.userPreferencesDao()
            assertTrue(dao.saveSpotifyImportCursor(null, "owner", 100L, 1L))
            dao.saveSpotifyApiOnlyMode(true)
            val initial = dao.getSync()!!
            assertTrue(dao.saveSpotifyImportCursor(initial.spotifyImportCursor, "owner", 200L, 2L))

            dao.edit { it.copy(filterPodcasts = false) }
            assertEquals(
                initial.copy(
                    filterPodcasts = false,
                    spotifyImportCursor = "owner:200",
                    lastSpotifyImportTimestamp = 2L
                ),
                dao.getSync()
            )

            val reset = dao.getSync()!!.copy(
                spotifyImportCursor = null,
                lastSpotifyImportTimestamp = null
            )
            dao.upsert(reset)
            dao.edit { it.copy(hasSeenHistoryCoachMark = true) }
            assertEquals(reset.copy(hasSeenHistoryCoachMark = true), dao.getSync())
        } finally {
            db.close()
        }
    }
}
