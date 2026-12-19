package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackAlias
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackRenameIdentityIntegrationTest {
    @Test fun rejectsStaleAndConflictingIdentitiesWithoutChangingOtherFields() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.trackDao()
            fun row(title: String) = Track(
                title = title,
                artist = "Artist",
                album = "Album",
                duration = 60000L,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null
            )
            val id = dao.insert(row("Original"))
            val other = dao.insert(row("Other"))
            db.trackAliasDao().insertAlias(
                TrackAlias(
                    targetTrackId = other,
                    originalTitle = "Former",
                    originalArtist = "artist"
                )
            )
            assertEquals(0, dao.renameUnambiguousTrack(id, "Stale", "Artist", "New"))
            assertEquals(0, dao.renameUnambiguousTrack(id, "Original", "Artist", "other"))
            assertEquals(0, dao.renameUnambiguousTrack(id, "Original", "Artist", "FORMER"))
            assertEquals(1, dao.renameUnambiguousTrack(id, "Original", "Artist", "New"))
            assertEquals(0, dao.renameUnambiguousTrack(id, "Original", "Artist", "Lost"))
            assertEquals(row("New").copy(id = id), dao.getTrackById(id))
        } finally {
            db.close()
        }
    }
}
