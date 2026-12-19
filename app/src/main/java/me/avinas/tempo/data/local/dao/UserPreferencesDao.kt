package me.avinas.tempo.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.UserPreferences
import me.avinas.tempo.data.spotify.SpotifyImportCursor

@Dao
interface UserPreferencesDao {
    @Query("SELECT * FROM user_preferences WHERE id = 0 LIMIT 1")
    fun preferences(): Flow<UserPreferences?>

    @Query("SELECT * FROM user_preferences WHERE id = 0 LIMIT 1")
    suspend fun getSync(): UserPreferences?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(prefs: UserPreferences)

    /** Use for edits based on current preferences. Restore can replace the whole row. */
    @Transaction
    suspend fun edit(transform: (UserPreferences) -> UserPreferences): UserPreferences {
        val current = getSync()
        val updated = transform(current ?: UserPreferences())
        if (updated != current) upsert(updated)
        return updated
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(prefs: UserPreferences)

    @Query(
        "UPDATE user_preferences SET smartChallengeNotifHour = :hour, smartChallengeNotifCalcTime = :calculatedAt WHERE id = 0"
    )
    suspend fun updateSmartChallengeNotification(hour: Int, calculatedAt: Long): Int

    // Null-safe compare-and-set prevents an in-flight import from overwriting
    // a cursor that was changed or reset while its network request was running.
    @Query(
        "UPDATE user_preferences SET spotifyImportCursor = :cursor, lastSpotifyImportTimestamp = :importedAt WHERE id = 0 AND spotifyImportCursor IS :expected"
    )
    suspend fun updateSpotifyImportCursor(expected: String?, cursor: String, importedAt: Long): Int

    @Transaction
    suspend fun saveSpotifyImportCursor(
        expected: String?,
        owner: String,
        timestamp: Long,
        importedAt: Long
    ): Boolean {
        require(owner.isNotBlank() && ':' !in owner)
        require(timestamp > 0L && timestamp >= (SpotifyImportCursor.read(expected, owner) ?: 0L))
        if (expected == null) insertIfMissing(UserPreferences())
        val cursor = SpotifyImportCursor.encode(owner, timestamp)
        return updateSpotifyImportCursor(expected, cursor, importedAt) == 1
    }

    @Query("UPDATE user_preferences SET spotifyApiOnlyMode = :enabled WHERE id = 0")
    suspend fun updateSpotifyApiOnlyMode(enabled: Boolean): Int

    @Transaction
    suspend fun saveSpotifyApiOnlyMode(enabled: Boolean) {
        if (updateSpotifyApiOnlyMode(enabled) == 0) {
            insertIfMissing(UserPreferences(spotifyApiOnlyMode = enabled))
        }
    }

    @Transaction
    suspend fun saveSmartChallengeNotification(hour: Int, calculatedAt: Long) {
        if (updateSmartChallengeNotification(hour, calculatedAt) == 0) {
            insertIfMissing(
                UserPreferences(
                    smartChallengeNotifHour = hour,
                    smartChallengeNotifCalcTime = calculatedAt
                )
            )
        }
    }
}
