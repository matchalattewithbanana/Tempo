package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArchiveMergeIntegrationTest {
    @Test fun repeatedArchiveImportAvoidsEncodingAndStillRepairsSummaries() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = database.scrobbleArchiveDao()
            val times = listOf(1_000L, 2_000L, 3_000L)
            val archive = ScrobbleArchive(
                trackHash = "fixture", trackTitle = "Song", artistName = "Artist",
                artistNameNormalized = "artist",
                timestampsBlob = ArchiveTimestampCodec.compress(
                    times
                ),
                playCount = times.size, firstScrobble = times.first(), lastScrobble = times.last(),
                importId = 1L, createdAt = 1L, updatedAt = 1L
            )
            val id = dao.insert(archive)
            var encodes = 0
            suspend fun merge(incoming: ScrobbleArchive): Pair<Long, Int> =
                dao.upsertWithMerge(incoming, ArchiveTimestampCodec::decompress) {
                    encodes++
                    ArchiveTimestampCodec.compress(it)
                }

            assertEquals(id to 0, merge(archive))
            assertEquals(0, encodes)
            assertEquals(1L, requireNotNull(dao.getById(id)).updatedAt)

            dao.update(archive.copy(id = id, playCount = 99))
            assertEquals(id to 0, merge(archive))
            assertEquals(0, encodes)
            assertEquals(3, requireNotNull(dao.getById(id)).playCount)

            val incoming = archive.copy(
                timestampsBlob = ArchiveTimestampCodec.compress(listOf(3_000L, 4_000L))
            )
            assertEquals(id to 1, merge(incoming))
            assertEquals(1, encodes)
            val merged = requireNotNull(dao.getById(id))
            assertEquals(times + 4_000L, ArchiveTimestampCodec.decompress(merged.timestampsBlob))
            assertEquals(4, merged.playCount)
            assertTrue(merged.updatedAt > 1L)
        } finally {
            database.close()
        }
    }

    @Test fun mergingKeepsMultiplicityAndUpgradesLosslessUnion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            fun row(times: List<Long>) = ScrobbleArchive(
                trackHash = "fixture", trackTitle = "Song", artistName = "Artist",
                artistNameNormalized = "artist",
                timestampsBlob = ArchiveTimestampCodec.compress(
                    times
                ),
                playCount =
                times.size,
                firstScrobble = times.first(), lastScrobble = times.last(), importId = 1L
            )
            suspend fun merge(times: List<Long>) = dao.upsertWithMerge(
                row(times),
                ArchiveTimestampCodec::decompress,
                ArchiveTimestampCodec::compress
            )
            val (id, _) = merge(listOf(1000L, 1000L, 2000L))
            assertEquals(id to 1, merge(listOf(1000L, 2000L, 2000L)))
            val merged = requireNotNull(dao.getById(id))
            assertEquals(
                listOf(1000L, 1000L, 2000L, 2000L),
                ArchiveTimestampCodec.decompress(merged.timestampsBlob)
            )
            assertEquals(4, merged.playCount)
            assertEquals(id to 0, merge(listOf(1000L, 2000L, 2000L)))
            assertEquals(merged, dao.getById(id))
            assertEquals(id to 2, merge(listOf(1500L, 2500L)))
            val upgraded = requireNotNull(dao.getById(id))
            assertTrue(ArchiveTimestampCodec.isVersion2(upgraded.timestampsBlob))
            assertEquals(
                listOf(1000L, 1000L, 1500L, 2000L, 2000L, 2500L),
                ArchiveTimestampCodec.decompress(upgraded.timestampsBlob)
            )
            assertEquals(6, upgraded.playCount)
        } finally {
            db.close()
        }
    }

    @Test fun unreadableArchivesAreNotSilentlyReplacedOrInserted() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            val valid = ScrobbleArchive(
                trackHash = "fixture", trackTitle = "Song", artistName = "Artist",
                artistNameNormalized = "artist",
                timestampsBlob = ArchiveTimestampCodec.compress(listOf(1000L)),
                playCount = 1, firstScrobble = 1000L, lastScrobble = 1000L, importId = 1L
            )
            val corrupt = valid.copy(timestampsBlob = byteArrayOf(1, 2, 3))
            val id = dao.insert(corrupt)
            suspend fun merge(row: ScrobbleArchive) = dao.upsertWithMerge(
                row,
                ArchiveTimestampCodec::decompress,
                ArchiveTimestampCodec::compress
            )
            assertTrue(runCatching { merge(valid) }.isFailure)
            assertEquals(corrupt.copy(id = id), dao.getById(id))
            assertTrue(runCatching { merge(corrupt.copy(trackHash = "new")) }.isFailure)
            assertEquals(null, dao.getByTrackHash("new"))
            dao.update(valid.copy(id = id))
            assertTrue(runCatching { merge(corrupt) }.isFailure)
            assertEquals(valid.copy(id = id), dao.getById(id))
        } finally {
            db.close()
        }
    }

    @Test fun archiveCountCrossesFormerTenThousandRowLimit() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).build()
        try {
            val dao = db.scrobbleArchiveDao()
            val rows = List(10_025) { i ->
                val times = listOf(1000L, 2000L, 4000L)
                ScrobbleArchive(
                    trackHash = "count-$i", trackTitle = "Song $i", artistName = "Artist",
                    artistNameNormalized = "artist",
                    timestampsBlob = ArchiveTimestampCodec.compress(
                        times
                    ),
                    playCount = times.size, firstScrobble = times.first(),
                    lastScrobble = times.last(), importId = 1L
                )
            }
            dao.insertAllBatched(rows)
            assertEquals(20_050, dao.countDecodedPlaysInRange(1000L, 2000L))
            assertEquals(10_025, dao.countDecodedPlaysInRange(4000L, 4000L))
            assertEquals(0, dao.countDecodedPlaysInRange(3000L, 3000L))
            assertEquals(0, dao.countDecodedPlaysInRange(2000L, 1000L))
        } finally {
            db.close()
        }
    }
}
