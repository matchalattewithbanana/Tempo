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

    // Null-safe compare-and-set prevents an in-flight import from overwriting
    // a cursor that was changed or reset while its network request was running.
    @Query("UPDATE user_preferences SET spotifyImportCursor = :cursor, lastSpotifyImportTimestamp = :importedAt WHERE id = 0 AND spotifyImportCursor IS :expected")
    suspend fun updateSpotifyImportCursor(expected: String?, cursor: String, importedAt: Long): Int

    @Transaction
    suspend fun saveSpotifyImportCursor(expected: String?, cursor: String, importedAt: Long): Boolean {
        require(cursor.toLongOrNull()?.let { it > 0L && it >= (expected?.toLongOrNull() ?: 0L) } == true)
        if (expected == null) insertIfMissing(UserPreferences())
        return updateSpotifyImportCursor(expected, cursor, importedAt) == 1
    }

    @Transaction
    suspend fun saveSmartChallengeNotification(hour: Int, calculatedAt: Long) {
        if (updateSmartChallengeNotification(hour, calculatedAt) == 0) {
            insertIfMissing(UserPreferences(smartChallengeNotifHour = hour, smartChallengeNotifCalcTime = calculatedAt))
        }
    }
}
