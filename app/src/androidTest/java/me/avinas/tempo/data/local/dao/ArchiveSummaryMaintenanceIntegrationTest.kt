package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.RoomDatabaseTransactionRunner
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.repository.repairSummaries
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchiveSummaryMaintenanceIntegrationTest {
    private fun row(
        index: Int,
        blob: ByteArray = ArchiveTimestampCodec.compress(listOf(1000L, 2000L, 2000L))
    ) = ScrobbleArchive(
        trackHash = "repair-$index", trackTitle = "Track $index", artistName = "Artist",
        artistNameNormalized = "artist", timestampsBlob = blob, playCount = 99,
        firstScrobble = 8000L, lastScrobble = 9000L, importId = 1L
    )

    @Test fun repairsMultiplePagesWithoutChangingBlobsAndIsIdempotent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            val rows = List(130) { row(it) } + row(130, byteArrayOf(1))
            val ids = dao.insertAllBatched(rows)
            val runner = RoomDatabaseTransactionRunner(db)
            val result = dao.repairSummaries(runner)
            assertEquals(131, result.checked)
            assertEquals(130, result.repaired)
            assertEquals(1, result.unreadable)
            assertEquals(0, result.concurrentChanges)
            for ((i, id) in ids.withIndex()) {
                val actual = checkNotNull(dao.getById(id))
                assertArrayEquals(rows[i].timestampsBlob, actual.timestampsBlob)
                assertEquals(rows[i].trackTitle, actual.trackTitle)
                assertEquals(if (i == 130) 99 else 3, actual.playCount)
                assertEquals(if (i == 130) 8000L else 1000L, actual.firstScrobble)
                assertEquals(if (i == 130) 9000L else 2000L, actual.lastScrobble)
            }
            assertEquals(0, dao.repairSummaries(runner).repaired)
        } finally {
            db.close()
        }
    }

    @Test fun staleRepairCannotOverwriteConcurrentTimestampUpdate() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            val id = dao.insert(row(0))
            val stale = dao.getArchiveRepairPage(0, id, 64).single()
            val updated = row(0, ArchiveTimestampCodec.compress(listOf(3000L))).copy(
                id = id,
                playCount = 1,
                firstScrobble = 3000L,
                lastScrobble = 3000L
            )
            dao.update(updated)
            assertEquals(
                0,
                dao.repairArchiveSummary(
                    id,
                    stale.timestampsBlob,
                    stale.playCount,
                    stale.firstScrobble,
                    stale.lastScrobble,
                    3, 1000L, 2000L, 123L
                )
            )
            assertEquals(updated, dao.getById(id))
        } finally {
            db.close()
        }
    }
}
