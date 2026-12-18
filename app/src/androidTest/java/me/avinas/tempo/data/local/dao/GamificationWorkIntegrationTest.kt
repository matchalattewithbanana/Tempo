package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.GamificationFreshness
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.repository.GamificationRepository
import me.avinas.tempo.data.stats.GamificationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GamificationWorkIntegrationTest {
    @Test
    fun pruningBanksXpEvenWithoutExistingLevelRow() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.gamificationDao()
            fun challenge(id: String, date: String, xp: Int, completed: Boolean) = DailyChallenge(
                challengeId = id, date = date, title = id, description = id,
                xpReward = xp, targetValue = 1, currentProgress = if (completed) 1 else 0,
                isCompleted = completed, category = "VOLUME", difficulty = "EASY"
            )
            dao.upsertChallenges(
                listOf(
                    challenge("old_completed", "2025-01-01", 50, true),
                    challenge("old_incomplete", "2025-01-01", 100, false),
                    challenge("new_completed", "2025-02-01", 30, true)
                )
            )
            assertEquals(80L, dao.sumCompletedChallengeXp())
            val repository = GamificationRepository(dao, db)
            assertEquals(2, repository.pruneChallengesPreservingXp("2025-02-01"))
            val level = dao.getUserLevel()
            assertNotNull(level)
            assertEquals(50L, level!!.bankedChallengeXp)
            assertEquals(30L, dao.sumCompletedChallengeXp())
            assertEquals(80L, level.bankedChallengeXp + dao.sumCompletedChallengeXp())
            assertEquals(0, repository.pruneChallengesPreservingXp("2025-02-01"))
            assertEquals(50L, dao.getUserLevel()!!.bankedChallengeXp)
        } finally {
            db.close()
        }
    }

    @Test
    fun smartNotificationWritePreservesUnrelatedPreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.userPreferencesDao()
            dao.saveSmartChallengeNotification(9, 123L)
            val initial = dao.getSync()!!
            assertEquals(9, initial.smartChallengeNotifHour)
            val changed = initial.copy(filterPodcasts = false, spotifyImportCursor = "456")
            dao.upsert(changed)
            dao.saveSmartChallengeNotification(18, 789L)
            assertEquals(
                changed.copy(smartChallengeNotifHour = 18, smartChallengeNotifCalcTime = 789L),
                dao.getSync()
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun combinedBadgeTotalsMatchIndependentQueriesAfterHistoryMutations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.gamificationDao()
            val track = db.trackDao().insert(
                Track(
                    title = "Fixture",
                    artist = "Artist",
                    album = "Album",
                    duration = 180_000,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val sql = db.openHelper.writableDatabase
            suspend fun assertParity() {
                assertEquals(
                    BadgeListeningTotals(
                        dao.getTotalPlayCount(),
                        dao.getTotalListeningTimeMs(),
                        dao.getPlayCountBetweenHours(0, 5),
                        dao.getPlayCountBetweenHours(5, 8)
                    ),
                    dao.getBadgeListeningTotals()
                )
            }
            assertParity()
            val day = 1_735_689_600_000L
            for ((index, hour) in listOf(0, 4, 5, 7, 8, 23).withIndex()) {
                sql.execSQL(
                    "INSERT INTO listening_events(id, track_id, timestamp, playDuration, completionPercentage, source, tz_offset_minutes) VALUES (?, ?, ?, ?, 50, 'fixture', ?)",
                    arrayOf<Any>(index + 1, track, day + hour * 3_600_000L, 59_999L + index, 0)
                )
            }
            assertParity()
            assertEquals(BadgeListeningTotals(6, 360_009L, 2, 2), dao.getBadgeListeningTotals())
            sql.execSQL(
                "UPDATE listening_events SET tz_offset_minutes = 60, playDuration = 1 WHERE id = 2"
            )
            assertParity()
            sql.execSQL("UPDATE listening_events SET tz_offset_minutes = NULL WHERE id = 3")
            assertParity()
            sql.execSQL("DELETE FROM listening_events WHERE id = 1")
            assertParity()
            sql.execSQL("DELETE FROM listening_events")
            assertEquals(BadgeListeningTotals(0, 0L, 0, 0), dao.getBadgeListeningTotals())
        } finally {
            db.close()
        }
    }

    @Test
    fun fullRefreshPublishesBadgeXpAndLevelTogetherAndMarksCommittedRevisionFresh() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.gamificationDao()
            val repository = GamificationRepository(dao, db)
            val track = db.trackDao().insert(
                Track(
                    title = "Fixture",
                    artist = "Artist",
                    album = "Album",
                    duration = 180_000L,
                    albumArtUrl = null,
                    spotifyId = null,
                    musicbrainzId = null
                )
            )
            val sql = db.openHelper.writableDatabase
            sql.execSQL(
                "INSERT INTO listening_events(track_id, timestamp, playDuration, completionPercentage, source, tz_offset_minutes) VALUES (?, ?, 180000, 90, 'fixture', 0)",
                arrayOf<Any>(track, 1_735_689_600_000L)
            )
            suspend fun expectedXp(): Long {
                val (full, partial) = dao.getXpPlayCounts()
                return GamificationEngine.calculateXp(full, partial, dao.getUniqueArtistCount()) +
                    dao.sumCompletedChallengeXp() + (dao.getUserLevel()?.bankedChallengeXp ?: 0L) +
                    dao.getAllBadges().sumOf {
                        GamificationEngine.getBadgeXpContribution(it.badgeId, it.stars)
                    }
            }
            val first = repository.fullRefresh()
            assertTrue("First play earns a badge", first.newlyEarnedBadgeIds.contains("first_play"))
            val firstLevel = dao.getUserLevel()!!
            assertEquals(expectedXp(), firstLevel.totalXp)
            assertEquals(firstLevel.totalXp, first.levelUpResult.totalXp)
            assertEquals(
                GamificationEngine.computeLevel(firstLevel.totalXp),
                firstLevel.currentLevel
            )
            val fresh = GamificationFreshness.read(sql)
            assertNotNull(fresh.refreshedFor)

            val second = repository.fullRefresh()
            assertTrue(second.newlyEarnedBadgeIds.isEmpty())
            assertEquals(firstLevel, dao.getUserLevel())
            assertEquals(fresh, GamificationFreshness.read(sql))

            // The trigger can be identically recreated before refresh. Its
            // definition alone would then look healthy, but the schema cookie
            // must prevent reusing the stamp from before the missed deletion.
            val trigger = "gamification_listening_events_DELETE"
            val definition = sql.query(
                "SELECT sql FROM sqlite_master WHERE name = ?",
                arrayOf<Any>(trigger)
            ).use {
                check(it.moveToFirst())
                it.getString(0)
            }
            sql.execSQL("DROP TRIGGER $trigger")
            sql.execSQL("DELETE FROM listening_events")
            sql.execSQL(definition)
            assertEquals(fresh, GamificationFreshness.read(sql))
            val third = repository.fullRefresh()
            assertEquals(expectedXp(), third.levelUpResult.totalXp)
            assertTrue(third.levelUpResult.totalXp < firstLevel.totalXp)
            assertNotNull(GamificationFreshness.read(sql).refreshedFor)
        } finally {
            db.close()
        }
    }
}
