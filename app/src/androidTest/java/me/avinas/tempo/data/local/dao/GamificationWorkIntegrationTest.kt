package me.avinas.tempo.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.local.entities.UserPreferences
import me.avinas.tempo.data.repository.GamificationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GamificationWorkIntegrationTest {
    @Test fun pruningBanksXpEvenWithoutExistingLevelRow() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.gamificationDao()
            fun challenge(id: String, date: String, xp: Int, completed: Boolean) =
                DailyChallenge(
                    challengeId = id, date = date, title = id, description = id,
                    xpReward = xp, targetValue = 1, currentProgress = if (completed) 1 else 0,
                    isCompleted = completed, category = "VOLUME", difficulty = "EASY",
                )
            dao.upsertChallenges(listOf(
                challenge("old_completed", "2025-01-01", 50, true),
                challenge("old_incomplete", "2025-01-01", 100, false),
                challenge("new_completed", "2025-02-01", 30, true),
            ))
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

    @Test fun smartNotificationWritePreservesUnrelatedPreferences() = runBlocking {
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
            assertEquals(changed.copy(smartChallengeNotifHour = 18, smartChallengeNotifCalcTime = 789L), dao.getSync())
        } finally {
            db.close()
        }
    }
}
