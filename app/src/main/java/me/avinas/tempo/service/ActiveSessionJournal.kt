package me.avinas.tempo.service

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Durable lifecycle boundary for active playback sessions.
 *
 * The tracking service owns live PlaybackSession objects; this journal owns every persistence
 * invariant around them: previous-run detection before marking the new run active, serialized
 * checkpoints, immediate + periodic autosave, and clearing recovery state only after recovery
 * or a successful clean-shutdown flush.
 */
internal class ActiveSessionJournal(
    private val persistence: SessionJournalStorage,
    private val scope: CoroutineScope,
    private val awaitPreviousRun: suspend () -> Unit = {}
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        awaitPreviousRun: suspend () -> Unit = {}
    ) :
        this(SessionPersistence(context.applicationContext), scope, awaitPreviousRun)
    private val checkpointMutex = Mutex()
    private var autoSaveJob: Job? = null
    private var activeCadence = false

    // Accessed only under checkpointMutex; null means no acknowledged snapshot.
    private var lastCheckpoint: Map<String, SessionState>? = null

    // All three snapshots are guarded by checkpointMutex. In particular, a
    // playback callback may arrive before the recovery coroutine starts.
    private var pendingRecovery: Map<String, SessionState>? = null
    private var latestLiveSnapshot: Map<String, SessionState> = emptyMap()

    suspend fun beginRun(): List<SessionState> = checkpointMutex.withLock {
        initializeLocked().values.toList()
    }

    private suspend fun initializeLocked(): Map<String, SessionState> {
        pendingRecovery?.let { return it }
        awaitPreviousRun()
        val recovered = if (persistence.wasUncleanShutdown()) {
            persistence.loadSessions().associateBy { it.sessionId }
        } else {
            persistence.clearSessions()
            emptyMap()
        }
        persistence.markServiceActive()
        pendingRecovery = recovered
        return recovered
    }

    suspend fun recoveryHandled() {
        checkpointMutex.withLock {
            val pending = initializeLocked()
            if (pending.isEmpty()) return@withLock
            // Never clear the current run's checkpoint when retiring old sessions.
            // Keep pendingRecovery until the replacement is acknowledged.
            persistSnapshot(latestLiveSnapshot, force = true)
            pendingRecovery = emptyMap()
        }
    }

    @Synchronized
    fun ensureAutoSave(sessions: () -> Collection<PlaybackSession>) {
        val playing = sessions().any { it.isPlaying }
        if (autoSaveJob?.isActive == true && activeCadence == playing) return
        autoSaveJob?.cancel()
        activeCadence = playing
        autoSaveJob =
            scope.launch {
                // First checkpoint is immediate; the interval is only for ongoing progress.
                checkpointCurrent(sessions)
                while (isActive) {
                    delay(if (playing) PLAYING_INTERVAL_MS else PAUSED_INTERVAL_MS)
                    val snapshot = sessions()
                    if (snapshot.isEmpty()) break
                    checkpointCurrent(sessions)
                }
            }
    }

    @Synchronized
    fun stopAutoSaveAndCheckpoint(sessions: () -> Collection<PlaybackSession>) {
        // Null means this idle state was already finalized. Avoid a SharedPreferences commit on
        // every notification/lifecycle update while nothing is playing.
        val job = autoSaveJob ?: return
        job.cancel()
        autoSaveJob = null
        scope.launch { checkpointCurrent(sessions) }
    }

    @Synchronized
    fun cancelAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = null
    }

    suspend fun checkpoint(sessions: Collection<PlaybackSession>): Boolean =
        checkpointCurrent { sessions }

    /** Sample live state only after acquiring the journal lock. */
    suspend fun checkpointCurrent(sessions: () -> Collection<PlaybackSession>): Boolean =
        checkpointMutex.withLock {
            try {
                val snapshot =
                    sessions().associate { session ->
                        session.sessionId to session.recoverySnapshot()
                    }
                checkpointLiveLocked(snapshot)
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Failed to checkpoint active sessions", failure)
                false
            }
        }

    /**
     * Persists an already-frozen snapshot, used by teardown after PlaybackSession clocks stop.
     */
    suspend fun checkpointSnapshot(snapshot: Map<String, SessionState>) {
        checkpointMutex.withLock {
            checkpointLiveLocked(snapshot, force = true)
        }
    }

    /**
     * Call only after final listening events and the manager's pending queue are durable.
     */
    suspend fun completeCleanShutdown(): Boolean = checkpointMutex.withLock {
        val pending = initializeLocked()
        if (pending.isNotEmpty()) {
            // Live events have been flushed, but startup recovery may have failed
            // or been cancelled. Leave the older sessions and active marker intact.
            persistSnapshot(pending, force = true)
            latestLiveSnapshot = emptyMap()
            false
        } else {
            persistSnapshot(emptyMap(), force = true)
            persistence.markServiceInactive()
            latestLiveSnapshot = emptyMap()
            true
        }
    }

    private suspend fun checkpointLiveLocked(
        snapshot: Map<String, SessionState>,
        force: Boolean = false
    ) {
        val pending = initializeLocked()
        latestLiveSnapshot = snapshot.toMap()
        persistSnapshot(pending + latestLiveSnapshot, force)
    }

    private suspend fun persistSnapshot(
        snapshot: Map<String, SessionState>,
        force: Boolean = false
    ) {
        if (!force && lastCheckpoint == snapshot) return
        // A failed commit can have modified in-memory SharedPreferences. Do not
        // regard any previous snapshot as durable after an unsuccessful write.
        lastCheckpoint = null
        if (snapshot.isEmpty()) {
            persistence.clearSessions()
        } else {
            persistence.saveSessions(snapshot)
        }
        lastCheckpoint = snapshot
    }

    private companion object {
        const val TAG = "ActiveSessionJournal"
        const val PLAYING_INTERVAL_MS = 10_000L
        const val PAUSED_INTERVAL_MS = 30_000L
    }
}
