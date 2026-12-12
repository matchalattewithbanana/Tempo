package me.avinas.tempo.service

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

internal interface SessionJournalStorage {
    suspend fun saveSessions(sessions: Map<String, SessionState>)
    suspend fun loadSessions(): List<SessionState>
    suspend fun clearSessions()
    suspend fun markServiceActive()
    suspend fun markServiceInactive()
    suspend fun wasUncleanShutdown(): Boolean
}

/**
 * SharedPreferences + JSON backing for active playback sessions, so they survive service
 * restarts, crashes, and reboots that never got to close them.
 */
internal class SessionPersistence(private val context: Context) : SessionJournalStorage {
    
    companion object {
        private const val TAG = "SessionPersistence"
        private const val PREFS_NAME = "tempo_session_persistence"
        private const val KEY_ACTIVE_SESSIONS = "active_sessions"
        private const val QUARANTINED_SESSION_PREFIX = "quarantined_sessions_"
        private const val KEY_LAST_SAVE_TIMESTAMP = "last_save_timestamp"
        private const val KEY_SERVICE_LAST_ACTIVE = "service_last_active"
        
        private const val SESSION_STALE_THRESHOLD_MS = 24 * 60 * 60 * 1000L // 24 hours
        
    }
    
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        
    private val sessionListType = Types.newParameterizedType(List::class.java, SerializableSession::class.java)
    private val jsonAdapter = moshi.adapter<List<SerializableSession?>>(sessionListType)
    
    override suspend fun saveSessions(sessions: Map<String, SessionState>): Unit = withContext(Dispatchers.IO) {
        try {
            if (sessions.isEmpty()) {
                prefs.edit()
                    .remove(KEY_ACTIVE_SESSIONS)
                    .putLong(KEY_LAST_SAVE_TIMESTAMP, System.currentTimeMillis())
                    .commit().also { check(it) { "Could not commit session persistence" } }
                return@withContext
            }
            
            val sessionsList = sessions.values.map { it.toSerializable() }
            val json = jsonAdapter.toJson(sessionsList)
            
            prefs.edit()
                .putString(KEY_ACTIVE_SESSIONS, json)
                .putLong(KEY_LAST_SAVE_TIMESTAMP, System.currentTimeMillis())
                .commit().also { check(it) { "Could not commit session persistence" } }
            
            Log.d(TAG, "Saved ${sessions.size} sessions to persistent storage")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save sessions", e)
            throw e
        }
    }
    
    /** Loads persisted sessions, dropping any older than [SESSION_STALE_THRESHOLD_MS]. */
    override suspend fun loadSessions(): List<SessionState> = withContext(Dispatchers.IO) {
        // Do not confuse an unavailable preference store with an empty journal.
        val json = prefs.getString(KEY_ACTIVE_SESSIONS, null) ?: return@withContext emptyList()
        val serialized = try {
            val decoded = jsonAdapter.fromJson(json)
                ?: throw JsonDataException("Session journal is null")
            if (decoded.any { it == null }) throw JsonDataException("Null session entry")
            decoded.filterNotNull()
        } catch (failure: JsonDataException) {
            quarantineUnreadableSessions(json, failure)
            return@withContext emptyList()
        } catch (failure: IOException) {
            quarantineUnreadableSessions(json, failure)
            return@withContext emptyList()
        }

        val now = System.currentTimeMillis()
        val validSessions = serialized
            .filter { now - it.startTimestamp < SESSION_STALE_THRESHOLD_MS }
            .map { it.toSessionState() }
        val discardedCount = serialized.size - validSessions.size
        if (discardedCount > 0) {
            Log.i(TAG, "Discarded $discardedCount stale sessions")
        }
        Log.d(TAG, "Loaded ${validSessions.size} sessions from persistent storage")
        validSessions
    }

    private fun quarantineUnreadableSessions(raw: String, failure: Exception) {
        // One atomic preference edit preserves the exact payload and frees the
        // active slot. If this fails, propagate the error: recovery cannot
        // acknowledge an unreadable journal as an empty one.
        val key = QUARANTINED_SESSION_PREFIX + UUID.randomUUID()
        check(prefs.edit().putString(key, raw).remove(KEY_ACTIVE_SESSIONS).commit()) {
            "Unable to preserve unreadable session journal"
        }
        // Do not log raw listening history or exception messages containing JSON values.
        Log.w(TAG, "Preserved unreadable session journal (${failure.javaClass.simpleName})")
    }

    override suspend fun clearSessions(): Unit = withContext(Dispatchers.IO) {
        prefs.edit()
            .remove(KEY_ACTIVE_SESSIONS)
            .putLong(KEY_LAST_SAVE_TIMESTAMP, System.currentTimeMillis())
            .commit().also { check(it) { "Could not commit session persistence" } }
        Log.d(TAG, "Cleared all persisted sessions")
    }
    
    /** Records the service as active so [wasUncleanShutdown] can spot a crash or kill. */
    override suspend fun markServiceActive(): Unit = withContext(Dispatchers.IO) {
        check(prefs.edit().putLong(KEY_SERVICE_LAST_ACTIVE, System.currentTimeMillis()).commit()) {
            "Unable to persist active-service marker"
        }
    }
    
    override suspend fun markServiceInactive(): Unit = withContext(Dispatchers.IO) {
        check(prefs.edit().putLong(KEY_SERVICE_LAST_ACTIVE, 0).commit()) {
            "Unable to persist inactive-service marker"
        }
    }
    
    override suspend fun wasUncleanShutdown(): Boolean = withContext(Dispatchers.IO) {
        prefs.getLong(KEY_SERVICE_LAST_ACTIVE, 0) > 0
    }
    
}

data class SerializableSession(
    val sessionId: String,
    val packageName: String,
    val trackId: Long?,
    val trackTitle: String,
    val trackArtist: String,
    val trackAlbum: String?,
    val startTimestamp: Long,
    val lastResumeTimestamp: Long,
    val totalPlayedMs: Long,
    val isPlaying: Boolean,
    val pauseCount: Int,
    val estimatedDurationMs: Long?
) {
    fun toSessionState(): SessionState = SessionState(
        sessionId = sessionId,
        packageName = packageName,
        trackId = trackId,
        trackTitle = trackTitle,
        trackArtist = trackArtist,
        trackAlbum = trackAlbum,
        startTimestamp = startTimestamp,
        lastResumeTimestamp = lastResumeTimestamp,
        totalPlayedMs = totalPlayedMs,
        isPlaying = isPlaying,
        pauseCount = pauseCount,
        estimatedDurationMs = estimatedDurationMs
    )
}

fun SessionState.toSerializable(): SerializableSession = SerializableSession(
    sessionId = sessionId,
    packageName = packageName,
    trackId = trackId,
    trackTitle = trackTitle,
    trackArtist = trackArtist,
    trackAlbum = trackAlbum,
    startTimestamp = startTimestamp,
    lastResumeTimestamp = lastResumeTimestamp,
    totalPlayedMs = totalPlayedMs,
    isPlaying = isPlaying,
    pauseCount = pauseCount,
    estimatedDurationMs = estimatedDurationMs
)
