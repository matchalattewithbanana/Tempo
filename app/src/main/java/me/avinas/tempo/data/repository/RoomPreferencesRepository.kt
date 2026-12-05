package me.avinas.tempo.data.repository

import me.avinas.tempo.data.local.dao.UserPreferencesDao
import me.avinas.tempo.data.local.entities.UserPreferences
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomPreferencesRepository @Inject constructor(private val dao: UserPreferencesDao) : PreferencesRepository {
    override fun preferences(): Flow<UserPreferences?> = dao.preferences()
    override suspend fun upsert(prefs: UserPreferences) = dao.upsert(prefs)
    
    override suspend fun updateLastWeeklyReminderShown(date: String) {
        dao.edit { it.copy(lastWeeklyReminderShown = date) }
    }
    
    override suspend fun updateLastMonthlyReminderShown(date: String) {
        dao.edit { it.copy(lastMonthlyReminderShown = date) }
    }
    
    override suspend fun updateLastYearlyReminderShown(date: String) {
        dao.edit { it.copy(lastYearlyReminderShown = date) }
    }
    
    override suspend fun updateLastAllTimeReminderShown(date: String) {
        dao.edit { it.copy(lastAllTimeReminderShown = date) }
    }

    override suspend fun updateLastSpotlightStoryViewed(periodKey: String) {
        dao.edit { it.copy(lastSpotlightStoryViewed = periodKey) }
    }
}
