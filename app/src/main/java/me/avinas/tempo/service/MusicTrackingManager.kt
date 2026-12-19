package me.avinas.tempo.service

import android.util.Log
import java.util.PriorityQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.repository.ListeningRepository

/**
 * Manages event batching, offline queueing with retries, deduplication,
 * and playback session persistence for music tracking.
 */
class MusicTrackingManager(
    private val listeningRepository: ListeningRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val offlineEventStore: PendingEventStorage? = null,
    private val awaitPreviousRun: suspend () -> Unit = {},
    // Called only after the database write has succeeded (not when merely queued).
    private val onPersisted: (List<ListeningEvent>) -> Unit = {}
) {
    companion object {
        private const val TAG = "MusicTrackingManager"

        // Batching configuration
        private const val BATCH_SIZE = 10
        private const val BATCH_TIMEOUT_MS = 750L // Ended plays should appear in history within ~1s

        // Retry configuration
        private const val MAX_RETRIES = 5
        private const val INITIAL_RETRY_DELAY_MS = 1000L
        private const val MAX_RETRY_DELAY_MS = 60_000L

        // Deduplication window
        private const val DEDUP_WINDOW_MS = 5_000L // 5 seconds

        // Offline queue limits
        private const val MAX_OFFLINE_QUEUE_SIZE = 1000
        private const val OFFLINE_RETRY_BATCH_SIZE = 100
        private const val RESTORE_RETRY_MS = 30_000L
    }

    // Event channel for batching
    private val eventChannel = Channel<PendingEvent>(Channel.BUFFERED)

    // Offline queue for events that couldn't be saved
    private val offlineQueue = ConcurrentHashMap<String, PendingEvent>()
    private val offlineStorageLock = Any()

    // Guarded by offlineStorageLock; a failed checkpoint must precede later staging.
    private var checkpointPending = false
    private val offlineWakeup = Channel<Unit>(Channel.CONFLATED)

    // Deduplication: recent event hashes
    private val recentEventHashes = ConcurrentHashMap<String, Long>()

    // Active sessions for recovery
    private val activeSessions = ConcurrentHashMap<String, SessionState>()

    // Metrics
    private val _metrics = MutableStateFlow(TrackingMetrics())
    val metrics: StateFlow<TrackingMetrics> = _metrics.asStateFlow()

    // Processing state
    private val isProcessing = MutableStateFlow(false)
    private val processingMutex = Mutex()
    private var batchJob: Job? = null
    private var offlineJob: Job? = null

    @Volatile
    private var restorePending = offlineEventStore != null

    private val restoreJob = scope.launch(Dispatchers.IO) {
        awaitPreviousRun()
        restoreOfflineEvents()
    }

    private val restoreRetryJob = scope.launch {
        restoreJob.join()
        if (restoreJob.isCancelled) return@launch
        while (isActive && restorePending) {
            delay(RESTORE_RETRY_MS)
            withContext(Dispatchers.IO) { restoreOfflineEvents() }
        }
    }

    /** Merge newly readable durable rows without replacing newer in-memory retry state. */
    private suspend fun restoreOfflineEvents(): Unit = processingMutex.withLock {
        val store = offlineEventStore ?: return@withLock
        synchronized<Unit>(offlineStorageLock) {
            if (!restorePending) return@withLock
            try {
                val restored = store.load()
                restored.forEach { pending -> offlineQueue.putIfAbsent(pending.key(), pending) }
                restorePending = false
                if (restored.isNotEmpty()) {
                    Log.i(TAG, "Restored ${restored.size} offline events from durable storage")
                    offlineWakeup.trySend(Unit)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Offline recovery temporarily unavailable; will retry", failure)
            }
        }
        Unit
    }

    private suspend fun requireRestoredQueue() {
        restoreJob.join()
        check(!restoreJob.isCancelled) { "Offline queue startup recovery was cancelled or failed" }
        if (restorePending) withContext(Dispatchers.IO) { restoreOfflineEvents() }
        check(!restorePending) { "Offline queue recovery is still incomplete" }
    }

    init {
        startBatchProcessor()
        startOfflineQueueProcessor()
    }

    /**
     * Queues a listening event for batched saving.
     * Returns true if accepted, false if deduplicated or rejected. With a durable store,
     * acceptance requires successful staging; storage failures propagate.
     */
    suspend fun queueEvent(event: ListeningEvent, sessionId: String): Boolean {
        // Fast rejection at queue time. The same rule is checked again at the actual
        // persistence boundary because a manual classification can change while queued.
        if (!shouldPersistEvent(event)) {
            Log.d(TAG, "Event rejected by current persistence rules: trackId=${event.track_id}")
            return false
        }

        requireRestoredQueue()

        val eventHash = generateEventHash(event, sessionId)
        val pendingEvent = processingMutex.withLock {
            val key = PendingEvent(event, sessionId, 0L, 0).key()
            if (offlineQueue.containsKey(key) || isSessionEventAlreadyPersisted(event, sessionId)) {
                return@withLock null
            }
            withContext(Dispatchers.IO) {
                synchronized(offlineStorageLock) {
                    // Claim and stage in the same non-suspending critical section. A
                    // cancellation before entering IO must not leave a phantom dedup claim.
                    val now = System.currentTimeMillis()
                    val lastSeen = recentEventHashes[eventHash]
                    if (lastSeen != null &&
                        now - lastSeen < DEDUP_WINDOW_MS
                    ) {
                        return@synchronized null
                    }

                    cleanupOldDeduplicationEntries(now)
                    val pending = PendingEvent(
                        event = event,
                        sessionId = sessionId,
                        queuedAt = now,
                        retryCount = 0
                    )
                    if (offlineQueue.containsKey(pending.key())) return@synchronized null

                    // A previous acknowledgement may have failed to checkpoint. Do not
                    // replace its durable row until that checkpoint has succeeded.
                    if (checkpointPending) persistOfflineQueue(requireDurable = true)
                    // With durable storage configured, acceptance means staging
                    // succeeded. A failed write must not create a dedup claim or
                    // allow the service to retire its recovery journal.
                    offlineEventStore?.stage(pending)
                    offlineQueue[pending.key()] = pending
                    recentEventHashes[eventHash] = now
                    // Wake even if cancellation prevents the normal channel send.
                    offlineWakeup.trySend(Unit)
                    pending
                }
            }
        }
        if (pendingEvent == null) {
            Log.d(
                TAG,
                "Duplicate event detected (atomic), skipping: trackId=${event.track_id} for session $sessionId"
            )
            updateMetrics { it.copy(duplicatesSkipped = it.duplicatesSkipped + 1) }
            return false
        }
        eventChannel.send(pendingEvent)
        updateMetrics { it.copy(eventsQueued = it.eventsQueued + 1) }

        return true
    }

    /**
     * Saves an event immediately with retry logic.
     * Use this for critical events that need immediate persistence.
     */
    suspend fun saveEventImmediate(event: ListeningEvent): Result<Long> {
        try {
            requireRestoredQueue()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return Result.failure(failure)
        }
        return withRetry(MAX_RETRIES, INITIAL_RETRY_DELAY_MS) {
            processingMutex.withLock {
                // A recovery snapshot can be older than the durably staged
                // event. Prefer that original record when both are available.
                val key = PendingEvent(event, event.sessionId.orEmpty(), 0L, 0).key()
                val pending = offlineQueue[key]
                val candidate = pending?.event ?: event
                val sessionId = pending?.sessionId ?: event.sessionId.orEmpty()

                val allowed = shouldPersistEvent(candidate)
                var id = when {
                    !allowed -> 0L
                    isSessionEventAlreadyPersisted(candidate, sessionId) -> 0L
                    else -> listeningRepository.insert(candidate).also {
                        check(it >= 0L) { "Immediate listening event insert failed" }
                    }
                }
                if (id > 0L && !shouldPersistEvent(candidate)) {
                    listeningRepository.deleteById(id)
                    id = 0L
                } else if (id > 0L) {
                    updateMetrics { it.copy(eventsSaved = it.eventsSaved + 1) }
                    notifyPersisted(listOf(candidate))
                } else if (allowed) {
                    updateMetrics { it.copy(duplicatesSkipped = it.duplicatesSkipped + 1) }
                }

                // A successful Room write or intentional rejection owns
                // acknowledgment. A failed write leaves the pending row intact.
                if (pending != null) {
                    offlineQueue.remove(key, pending)
                    persistOfflineQueue()
                }
                id
            }
        }
    }

    /**
     * Register an active playback session for recovery.
     */
    fun registerSession(sessionId: String, state: SessionState) {
        activeSessions[sessionId] = state
        Log.d(TAG, "Session registered: $sessionId, track=${state.trackTitle}")
    }

    /**
     * Update session state (e.g., on pause/resume).
     */
    fun updateSession(sessionId: String, updater: (SessionState) -> SessionState) {
        activeSessions.computeIfPresent(sessionId) { _, old -> updater(old) }
    }

    /**
     * End and unregister a session.
     */
    fun endSession(sessionId: String): SessionState? = activeSessions.remove(sessionId)

    /**
     * Get all active sessions (for recovery on service restart).
     */
    fun getActiveSessions(): Map<String, SessionState> = activeSessions.toMap()

    /**
     * Recover sessions from persistent storage.
     */
    suspend fun recoverSessions(sessions: List<SessionState>) {
        sessions.forEach { state ->
            activeSessions[state.sessionId] = state
            Log.i(TAG, "Recovered session: ${state.sessionId}, track=${state.trackTitle}")
        }
        updateMetrics { it.copy(sessionsRecovered = it.sessionsRecovered + sessions.size) }
    }

    /**
     * Force flush all pending events (call on service shutdown).
     */
    suspend fun flushAll() {
        Log.i(TAG, "Flushing all pending events...")
        requireRestoredQueue()

        // Close channel to stop accepting new events
        eventChannel.close()

        // Wait for batch processor to finish
        batchJob?.join()

        // Stop the background retry loop before its final checkpoint; it must
        // not change the queue after shutdown declares it durable.
        offlineJob?.cancelAndJoin()
        restoreRetryJob.cancelAndJoin()
        // Give a temporarily unavailable store one final chance to restore its
        // existing rows. Do not acknowledge clean shutdown if recovery is unknown.
        withContext(Dispatchers.IO) { restoreOfflineEvents() }
        processOfflineQueue()

        // Unlike routine checkpoints, failure here must propagate to the
        // session journal so it cannot mark an incomplete shutdown clean.
        persistOfflineQueue(requireDurable = true)
        check(!restorePending) { "Offline queue recovery is still incomplete" }

        Log.i(TAG, "Flush complete. Metrics: ${_metrics.value}")
    }

    /**
     * Get current tracking metrics.
     */
    fun getMetrics(): TrackingMetrics = _metrics.value

    /**
     * Reset metrics (for testing/debugging).
     */
    fun resetMetrics() {
        _metrics.value = TrackingMetrics()
    }

    private fun startBatchProcessor() {
        batchJob = scope.launch {
            val batch = mutableListOf<PendingEvent>()
            var batchStartedAt = 0L
            try {
                while (true) {
                    // Idle with no wakeups until there is actual work. The timer
                    // starts with the first event, not with a service-level tick.
                    val result = if (batch.isEmpty()) {
                        eventChannel.receiveCatching()
                    } else {
                        val remaining = BATCH_TIMEOUT_MS -
                            ((System.nanoTime() / 1_000_000L) - batchStartedAt)
                        if (remaining > 0L) {
                            withTimeoutOrNull(remaining) { eventChannel.receiveCatching() }
                        } else {
                            null
                        }
                    }
                    if (result == null) {
                        if (batch.isNotEmpty()) {
                            processBatch(batch.toList())
                            batch.clear()
                        }
                        continue
                    }
                    val event = result.getOrNull() ?: break
                    if (batch.isEmpty()) {
                        batchStartedAt = System.nanoTime() / 1_000_000L
                    }
                    batch.add(event)
                    if (batch.size >= BATCH_SIZE) {
                        processBatch(batch.toList())
                        batch.clear()
                    }
                }
                if (batch.isNotEmpty()) processBatch(batch.toList())
            } catch (e: CancellationException) {
                // A rapid service shutdown can race the normal flushAll().
                // Save the last batch outside the cancelled context rather than
                // dropping the most recently completed playback.
                withContext(NonCancellable) {
                    if (batch.isNotEmpty()) processBatch(batch.toList())
                }
                throw e
            }
        }
    }

    private suspend fun processBatch(batch: List<PendingEvent>) {
        if (batch.isEmpty()) return

        processingMutex.withLock {
            isProcessing.value = true
            try {
                // Events can spend up to BATCH_TIMEOUT_MS in memory. Re-read the current
                // Room rule before writing so a newly added NON_MUSIC mark takes effect.
                //
                // Deduplicate by (sessionId, trackId, timestamp) to prevent re-saves across restarts.
                // A retry may have already completed or rescheduled a queued play.
                // Only the current queue record owns the right to process it.
                val owned = batch.filter { offlineQueue[it.key()] === it }
                val candidates =
                    filterSessionDuplicates(owned.filter { shouldPersistEvent(it.event) })
                val candidateKeys = candidates.map { it.key() }.toSet()
                owned.filterNot {
                    it.key() in candidateKeys
                }.forEach { offlineQueue.remove(it.key(), it) }
                if (candidates.isEmpty()) {
                    updateMetrics { it.copy(batchesProcessed = it.batchesProcessed + 1) }
                    Log.d(TAG, "Batch contained no events allowed by current rules")
                    return@withLock
                }

                val ids = try {
                    listeningRepository.insertAll(candidates.map { it.event })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.e(TAG, "Batch save failed, moving valid events to offline queue", e)
                    for (pending in candidates) {
                        if (shouldPersistEvent(pending.event)) handleFailedEvent(pending)
                    }
                    updateMetrics { it.copy(batchErrors = it.batchErrors + 1) }
                    return@withLock
                }

                var successCount = 0
                val savedEvents = ArrayList<ListeningEvent>(candidates.size)
                candidates.forEachIndexed { index, pending ->
                    val id = ids.getOrNull(index) ?: -1L
                    if (id == 0L) {
                        offlineQueue.remove(pending.key(), pending)
                        // Room rejected this as a genuine cross-source duplicate.
                        // Retrying would only create a durable queue of duplicates.
                        updateMetrics { it.copy(duplicatesSkipped = it.duplicatesSkipped + 1) }
                    } else if (id < 0L) {
                        if (shouldPersistEvent(pending.event)) {
                            handleFailedEvent(pending)
                        } else {
                            offlineQueue.remove(pending.key(), pending)
                        }
                    } else if (shouldPersistEvent(pending.event)) {
                        offlineQueue.remove(pending.key(), pending)
                        successCount++
                        savedEvents.add(pending.event)
                    } else {
                        // Complements the pre-insert check. If NON_MUSIC was committed
                        // during insertAll(), remove the row that was just created.
                        listeningRepository.deleteById(id)
                        offlineQueue.remove(pending.key(), pending)
                        Log.d(
                            TAG,
                            "Removed event rejected after batch persistence: trackId=${pending.event.track_id}"
                        )
                    }
                }

                updateMetrics {
                    it.copy(
                        eventsSaved = it.eventsSaved + successCount,
                        batchesProcessed = it.batchesProcessed + 1
                    )
                }
                if (savedEvents.isNotEmpty()) notifyPersisted(savedEvents)
                Log.d(TAG, "Batch saved: $successCount/${candidates.size} valid events")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch processing error; retrying staged plays offline", e)
                batch.forEach { handleFailedEvent(it) }
                updateMetrics { it.copy(batchErrors = it.batchErrors + 1) }
            } finally {
                // The original staged rows remain durable until this batch checkpoint is written.
                persistOfflineQueue()
                isProcessing.value = false
            }
        }
    }

    /**
     * Returns the (sessionId, trackId, timestamp) tuple identifying this listening session.
     */
    private fun sessionIdentityOf(
        event: ListeningEvent,
        fallbackSessionId: String
    ): Triple<String, Long, Long>? {
        val sid = event.sessionId ?: fallbackSessionId.takeIf { it.isNotBlank() }
        return if (sid.isNullOrBlank()) null else Triple(sid, event.track_id, event.timestamp)
    }

    /**
     * Returns true if a row already exists for this (sessionId, trackId, timestamp) tuple.
     * Returns false on lookup failure to avoid dropping valid events.
     */
    private suspend fun isSessionEventAlreadyPersisted(
        event: ListeningEvent,
        sessionId: String
    ): Boolean {
        val identity = sessionIdentityOf(event, sessionId) ?: return false
        return try {
            listeningRepository.getEventsBySessionId(identity.first)
                .any { it.track_id == identity.second && it.timestamp == identity.third }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Session dedup lookup failed for ${identity.first}; letting event through",
                e
            )
            false
        }
    }

    /**
     * Filters out events whose session identity is already persisted or duplicated in this batch.
     */
    internal suspend fun filterSessionDuplicates(
        candidates: List<PendingEvent>
    ): List<PendingEvent> {
        if (candidates.isEmpty()) return candidates

        // Query existing records by session ID.
        val persistedKeys = HashSet<Triple<String, Long, Long>>()
        val sessionIds =
            candidates.mapNotNull { sessionIdentityOf(it.event, it.sessionId)?.first }.distinct()
        for (sid in sessionIds) {
            try {
                listeningRepository.getEventsBySessionId(sid).forEach { row ->
                    persistedKeys.add(Triple(sid, row.track_id, row.timestamp))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "Session dedup lookup failed for $sid; letting batch through", e)
                return candidates
            }
        }

        val seenInBatch = HashSet<Triple<String, Long, Long>>()
        val survivors = ArrayList<PendingEvent>(candidates.size)
        var dropped = 0
        for (pending in candidates) {
            val key = sessionIdentityOf(pending.event, pending.sessionId)
            if (key != null && (key in persistedKeys || !seenInBatch.add(key))) {
                dropped++
                Log.w(
                    TAG,
                    "Dropped duplicate write for session ${key.first} " +
                        "(track ${key.second}) — session already persisted"
                )
            } else {
                survivors.add(pending)
            }
        }
        if (dropped > 0) {
            updateMetrics { it.copy(duplicatesSkipped = it.duplicatesSkipped + dropped) }
        }
        return survivors
    }

    private fun handleFailedEvent(pending: PendingEvent) {
        // Bound retry *delay* instead of retry *count*; Room outages cannot erase plays.
        if (offlineQueue.size >= MAX_OFFLINE_QUEUE_SIZE) {
            Log.w(TAG, "Offline queue past soft capacity; preserving unsaved events")
        }
        val retry = pending.copy(
            retryCount = (pending.retryCount + 1).coerceAtMost(64),
            nextAttemptAt = System.currentTimeMillis() + calculateRetryDelay(pending.retryCount)
        )
        if (!offlineQueue.replace(pending.key(), pending, retry)) return
        updateMetrics { it.copy(eventsInOfflineQueue = offlineQueue.size) }
        offlineWakeup.trySend(Unit)
    }

    /** Routine checkpoints are best effort; shutdown requires durable acknowledgement. */
    private fun persistOfflineQueue(requireDurable: Boolean = false) {
        try {
            synchronized(offlineStorageLock) {
                val store = offlineEventStore
                if (store != null) {
                    checkpointPending = true
                    check(!restorePending) { "Offline queue recovery is still incomplete" }
                    store.save(offlineQueue.values)
                    checkpointPending = false
                } else if (requireDurable && offlineQueue.isNotEmpty()) {
                    error("No durable store for pending listening events")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist offline queue", e)
            if (requireDurable) throw e
        }
    }

    private fun startOfflineQueueProcessor() {
        offlineJob = scope.launch {
            restoreJob.join()
            while (isActive) {
                val nextAttemptAt = offlineQueue.values.minOfOrNull { it.nextAttemptAt }
                val waitMs = OfflineRetrySchedule.waitMillis(
                    nextAttemptAt,
                    System.currentTimeMillis()
                )
                when {
                    // All producers signal after staging or rescheduling.
                    waitMs == null -> offlineWakeup.receive()
                    // Give the ordinary 750ms batch writer its existing head start.
                    // Wakeup signals must not postpone already-due work.
                    waitMs == OfflineRetrySchedule.MIN_WAIT_MS -> {
                        delay(waitMs)
                        processOfflineQueue()
                    }

                    else -> {
                        val signaled = withTimeoutOrNull(waitMs) {
                            offlineWakeup.receive()
                            true
                        } ?: false
                        // Recalculate if a newly staged event has an earlier deadline.
                        if (!signaled) processOfflineQueue()
                    }
                }
            }
        }
    }

    private suspend fun processOfflineQueue() {
        restoreJob.join()
        processingMutex.withLock {
            if (offlineQueue.isEmpty()) return@withLock

            val now = System.currentTimeMillis()
            val due =
                PriorityQueue<PendingEvent>(
                    OFFLINE_RETRY_BATCH_SIZE,
                    compareByDescending {
                        it.nextAttemptAt
                    }
                )
            for (pending in offlineQueue.values) {
                if (pending.nextAttemptAt > now) continue
                if (due.size < OFFLINE_RETRY_BATCH_SIZE) {
                    due.add(pending)
                } else {
                    val latest = due.peek() ?: continue
                    if (pending.nextAttemptAt < latest.nextAttemptAt) {
                        due.poll()
                        due.add(pending)
                    }
                }
            }

            try {
                for (pending in due.sortedBy { it.nextAttemptAt }) {
                    currentCoroutineContext().ensureActive()
                    if (offlineQueue[pending.key()] !== pending) continue
                    try {
                        if (!shouldPersistEvent(pending.event)) {
                            offlineQueue.remove(pending.key(), pending)
                            continue
                        }
                        val id = if (isSessionEventAlreadyPersisted(
                                pending.event,
                                pending.sessionId
                            )
                        ) {
                            0L
                        } else {
                            listeningRepository.insert(pending.event)
                        }
                        when {
                            id == 0L -> {
                                offlineQueue.remove(pending.key(), pending)
                                updateMetrics {
                                    it.copy(duplicatesSkipped = it.duplicatesSkipped + 1)
                                }
                            }

                            id < 0L -> handleFailedEvent(pending)
                            else -> {
                                if (!shouldPersistEvent(pending.event)) {
                                    listeningRepository.deleteById(id)
                                } else {
                                    updateMetrics { it.copy(eventsSaved = it.eventsSaved + 1) }
                                    notifyPersisted(listOf(pending.event))
                                }
                                offlineQueue.remove(pending.key(), pending)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.w(TAG, "Offline queue retry failed", failure)
                        if (!shouldPersistEvent(pending.event)) {
                            offlineQueue.remove(pending.key(), pending)
                        } else {
                            handleFailedEvent(pending)
                        }
                    }
                }
            } finally {
                // Recovery cannot reload acknowledged rows between removal and
                // checkpoint; both paths use the same processing mutex.
                updateMetrics { it.copy(eventsInOfflineQueue = offlineQueue.size) }
                persistOfflineQueue()
            }
        }
    }

    /**
     * Ask the repository for the current persistence rule. Validation deliberately fails
     * open on infrastructure errors so a transient Room failure cannot silently lose music.
     */
    private suspend fun shouldPersistEvent(event: ListeningEvent): Boolean = try {
        listeningRepository.shouldPersist(event)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w(TAG, "Persistence rule lookup failed; keeping event", e)
        true
    }

    private suspend fun <T> withRetry(
        maxRetries: Int,
        initialDelay: Long,
        block: suspend () -> T
    ): Result<T> {
        var currentDelay = initialDelay
        var lastException: Exception? = null

        repeat(maxRetries) { attempt ->
            try {
                return Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                Log.w(TAG, "Attempt ${attempt + 1}/$maxRetries failed", e)

                if (attempt < maxRetries - 1) {
                    delay(currentDelay)
                    currentDelay = (currentDelay * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
                }
            }
        }

        return Result.failure(lastException ?: RuntimeException("Unknown error"))
    }

    private fun calculateRetryDelay(retryCount: Int): Long =
        (INITIAL_RETRY_DELAY_MS * (1 shl retryCount.coerceAtMost(6)))
            .coerceAtMost(MAX_RETRY_DELAY_MS)

    private fun generateEventHash(event: ListeningEvent, fallbackSessionId: String): String {
        val sid =
            event.sessionId?.takeIf { it.isNotBlank() }
                ?: fallbackSessionId.takeIf { it.isNotBlank() }
        return if (sid != null) {
            "${sid}_${event.track_id}_${event.timestamp}"
        } else {
            "${event.track_id}_${event.timestamp}_${event.source}"
        }
    }

    private fun cleanupOldDeduplicationEntries(now: Long) {
        val threshold = now - (DEDUP_WINDOW_MS * 2)
        recentEventHashes.entries.removeAll { it.value < threshold }
    }

    private fun notifyPersisted(events: List<ListeningEvent>) {
        try {
            onPersisted(events)
        } catch (e: Exception) {
            // The write has already succeeded. A UI cache-notification failure
            // must never roll back the event or stop the batch processor.
            Log.w(TAG, "Saved play but failed to signal UI refresh", e)
        }
    }

    private fun updateMetrics(updater: (TrackingMetrics) -> TrackingMetrics) {
        _metrics.value = updater(_metrics.value)
    }

    fun shutdown() {
        scope.cancel()
    }
}

/**
 * Pending event wrapper with retry metadata.
 */
data class PendingEvent(
    val event: ListeningEvent,
    val sessionId: String,
    val queuedAt: Long,
    val retryCount: Int,
    val nextAttemptAt: Long = 0L
) {
    /** Stable identity for the offline queue map and durable storage. */
    fun key(): String = "${sessionId}_${event.track_id}_${event.timestamp}"
}

/**
 * Session state for recovery.
 */
data class SessionState(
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
)

/**
 * Tracking metrics for monitoring and debugging.
 */
data class TrackingMetrics(
    val eventsQueued: Int = 0,
    val eventsSaved: Int = 0,
    val eventsDropped: Int = 0,
    val eventsInOfflineQueue: Int = 0,
    val duplicatesSkipped: Int = 0,
    val batchesProcessed: Int = 0,
    val batchErrors: Int = 0,
    val sessionsRecovered: Int = 0,
    val lastUpdated: Long = System.currentTimeMillis()
) {
    override fun toString(): String =
        "TrackingMetrics(queued=$eventsQueued, saved=$eventsSaved, dropped=$eventsDropped, " +
            "offline=$eventsInOfflineQueue, duplicates=$duplicatesSkipped, " +
            "batches=$batchesProcessed, " +
            "errors=$batchErrors, recovered=$sessionsRecovered)"
}
