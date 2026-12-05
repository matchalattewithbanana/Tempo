package me.avinas.tempo.data.local.dao

import androidx.room.*
import me.avinas.tempo.data.local.entities.UserPreferences
import kotlinx.coroutines.flow.Flow

@Dao
interface UserPreferencesDao {
    @Query("SELECT * FROM user_preferences WHERE id = 0 LIMIT 1")
    fun preferences(): Flow<UserPreferences?>
    
    @Query("SELECT * FROM user_preferences WHERE id = 0 LIMIT 1")
    suspend fun getSync(): UserPreferences?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(prefs: UserPreferences)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(prefs: UserPreferences)

    @Query("UPDATE user_preferences SET smartChallengeNotifHour = :hour, smartChallengeNotifCalcTime = :calculatedAt WHERE id = 0")
    suspend fun updateSmartChallengeNotification(hour: Int, calculatedAt: Long): Int

    @Transaction
    suspend fun saveSmartChallengeNotification(hour: Int, calculatedAt: Long) {
        if (updateSmartChallengeNotification(hour, calculatedAt) == 0) {
            insertIfMissing(UserPreferences(smartChallengeNotifHour = hour, smartChallengeNotifCalcTime = calculatedAt))
        }
    }
}
