package me.avinas.tempo.data.repository

import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.UserPreferences

interface PreferencesRepository {
    fun preferences(): Flow<UserPreferences?>
    suspend fun upsert(prefs: UserPreferences)

    // Helper methods for updating spotlight reminder tracking
    suspend fun updateLastWeeklyReminderShown(date: String)
    suspend fun updateLastMonthlyReminderShown(date: String)
    suspend fun updateLastYearlyReminderShown(date: String)
    suspend fun updateLastAllTimeReminderShown(date: String)
    suspend fun updateLastSpotlightStoryViewed(periodKey: String)
}
