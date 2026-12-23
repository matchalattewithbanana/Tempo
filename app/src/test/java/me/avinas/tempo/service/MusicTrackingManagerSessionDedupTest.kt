package me.avinas.tempo.service

import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.repository.ListeningRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests database-boundary deduplication for [MusicTrackingManager], ensuring events sharing
 * (session_id, track_id, timestamp) are saved at most once and retain the initial duration.
 */
class MusicTrackingManagerSessionDedupTest {

    private val insertedRows = mutableListOf<ListeningEvent>()
    private var failWrites = false
    private var rejectSingleWrite = false
    private var failSessionLookup = false

    @Suppress("UNCHECKED_CAST")
    private fun fakeRepository(): ListeningRepository = Proxy.newProxyInstance(
        ListeningRepository::class.java.classLoader,
        arrayOf(ListeningRepository::class.java)
    ) { _, method, args ->
        when (method.name) {
            "insertAll" -> {
                if (failWrites) error("fixture write failure")
                val events = args[0] as List<ListeningEvent>
                insertedRows.addAll(events)
                events.map { insertedRows.size.toLong() }
            }

            "insert" -> {
                if (failWrites) error("fixture write failure")
                if (rejectSingleWrite) return@newProxyInstance -1L
                insertedRows.add(args[0] as ListeningEvent)
                insertedRows.size.toLong()
            }

            "getEventsBySessionId" -> {
                if (failSessionLookup) error("fixture lookup failure")
                insertedRows.filter { it.sessionId == args[0] }
            }

            "shouldPersist" -> true
            "deleteById" -> 1
            "toString" -> "FakeListeningRepository"
            "hashCode" -> 42
            "equals" -> false
            else -> error("Unexpected repository call: ${method.name}")
        }
    } as ListeningRepository

    private fun event(
        sessionId: String? = "sess-1",
        trackId: Long = 42L,
        timestamp: Long = 1_700_000_000_000L,
        playDuration: Long = 180_000L
    ) = ListeningEvent(
        track_id = trackId,
        timestamp = timestamp,
        playDuration = playDuration,
        completionPercentage = 90,
        source = "com.spotify.music",
        wasSkipped = false,
        isReplay = false,
        sessionId = sessionId
    )

    private fun pending(event: ListeningEvent) = PendingEvent(
        event = event,
        sessionId = event.sessionId.orEmpty(),
        queuedAt = 0L,
        retryCount = 0
    )

    @Test
    fun `filterSessionDuplicates drops events already persisted for the session`() = runTest {
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
        // Simulate a row already persisted before process restart.
        insertedRows.add(event(sessionId = "sess-1"))

        val survivors = manager.filterSessionDuplicates(
            listOf(pending(event(sessionId = "sess-1")))
        )

        assertTrue("a session that already wrote a row must not write another", survivors.isEmpty())
    }

    @Test
    fun `filterSessionDuplicates collapses repeats within one batch keeping the first write`() =
        runTest {
            val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
            val originalSave = event(sessionId = "sess-1", playDuration = 180_000)
            val inflatedResave = event(sessionId = "sess-1", playDuration = 300_000)

            val survivors =
                manager.filterSessionDuplicates(
                    listOf(pending(originalSave), pending(inflatedResave))
                )

            assertEquals(1, survivors.size)
            assertEquals(
                "the first write is the accurate one; the leaked re-save kept accumulating time",
                180_000L,
                survivors.single().event.playDuration
            )
        }

    @Test
    fun `filterSessionDuplicates keeps distinct plays`() = runTest {
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
        val base = event(sessionId = "sess-1")
        val differentSession = event(sessionId = "sess-2")
        // Same session ID with different timestamps represents distinct plays and should be retained.
        val sameSessionIdDifferentPlay = event(sessionId = "sess-1", timestamp = 1_700_000_060_000L)
        val noSession = event(sessionId = null, timestamp = 1_700_000_120_000L)

        val survivors =
            manager.filterSessionDuplicates(
                listOf(
                    pending(base),
                    pending(differentSession),
                    pending(sameSessionIdDifferentPlay),
                    pending(noSession)
                )
            )

        assertEquals(4, survivors.size)
    }

    @Test
    fun `saveEventImmediate writes once and skips the same session afterwards`() = runTest {
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
        val e = event(sessionId = "sess-1")

        val first = manager.saveEventImmediate(e)
        val second = manager.saveEventImmediate(e.copy())

        assertTrue("first save must be persisted", first.getOrThrow() > 0L)
        assertEquals("second save of the same session must be skipped", 0L, second.getOrThrow())
        assertEquals(1, insertedRows.size)
    }

    @Test
    fun `queued event is written exactly once through the batch pipeline`() = runTest {
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)

        assertTrue(manager.queueEvent(event(sessionId = "sess-1"), "sess-1"))
        manager.flushAll()

        assertEquals(1, insertedRows.size)
        assertEquals("sess-1", insertedRows.single().sessionId)
    }

    @Test
    fun `two sessions with identical track and timestamp are both queued`() = runTest {
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
        val first = event(sessionId = "sess-a", timestamp = 1_700_000_000_000L)
        val second = event(sessionId = "sess-b", timestamp = 1_700_000_000_000L)

        assertTrue(manager.queueEvent(first, "sess-a"))
        assertTrue(manager.queueEvent(second, "sess-b"))
        manager.flushAll()

        assertEquals(2, insertedRows.size)
    }

    @Test
    fun `shutdown without durable storage fails when pending events cannot be saved`() = runTest {
        failWrites = true
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope)
        assertTrue(manager.queueEvent(event(), "sess-1"))
        val result = runCatching { manager.flushAll() }
        assertTrue(result.isFailure)
        assertEquals(0, insertedRows.size)
    }

    @Test
    fun `failed startup restore retries at shutdown without losing the durable event`() = runTest {
        val restored = pending(event(sessionId = "restored"))
        val attempts = AtomicInteger()
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = Unit
            override fun save(events: Collection<PendingEvent>) = Unit
            override fun load(): List<PendingEvent> {
                if (attempts.incrementAndGet() == 1) error("temporary read failure")
                return listOf(restored)
            }
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        manager.flushAll()

        assertTrue(attempts.get() >= 2)
        assertEquals(listOf(restored.event), insertedRows)
    }

    @Test
    fun `shutdown cannot acknowledge a queue that was never successfully restored`() = runTest {
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = Unit
            override fun save(events: Collection<PendingEvent>) = Unit
            override fun load(): List<PendingEvent> = error("storage unavailable")
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        assertTrue(runCatching { manager.flushAll() }.isFailure)
    }

    @Test
    fun `negative offline insert result remains durable for retry`() = runTest {
        rejectSingleWrite = true
        val restored = pending(event(sessionId = "restored"))
        var durable = listOf(restored)
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = Unit
            override fun save(events: Collection<PendingEvent>) {
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        manager.flushAll()

        assertTrue(insertedRows.isEmpty())
        assertEquals(restored.event, durable.single().event)
        assertTrue(durable.single().retryCount > 0)
        assertEquals(0, manager.metrics.value.duplicatesSkipped)
    }

    @Test
    fun `restored pending play is not overwritten by a repeated queue request`() = runTest {
        val restored = pending(event(sessionId = "restored")).copy(nextAttemptAt = Long.MAX_VALUE)
        var durable = listOf(restored)
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) {
                error("Existing durable play must not be replaced")
            }

            override fun save(events: Collection<PendingEvent>) {
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        assertEquals(
            false,
            manager.queueEvent(restored.event.copy(playDuration = 300_000L), "restored")
        )
        assertEquals(listOf(restored), durable)
        assertTrue(manager.saveEventImmediate(restored.event).getOrThrow() > 0L)
        manager.flushAll()

        assertEquals(listOf(restored.event), insertedRows)
        assertTrue(durable.isEmpty())
    }

    @Test
    fun `repeated queue request after restored play is persisted does not stage again`() = runTest {
        val restored = pending(event(sessionId = "restored")).copy(nextAttemptAt = Long.MAX_VALUE)
        var durable = listOf(restored)
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = error("persisted play must not be restaged")
            override fun save(events: Collection<PendingEvent>) {
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        assertTrue(manager.saveEventImmediate(restored.event).getOrThrow() > 0L)
        assertEquals(
            false,
            manager.queueEvent(restored.event.copy(playDuration = 300_000L), "restored")
        )
        assertEquals(listOf(restored.event), insertedRows)
        manager.flushAll()
    }

    @Test
    fun `failed checkpoint prevents staging over acknowledged durable row`() = runTest {
        val restored = pending(event(sessionId = "restored")).copy(nextAttemptAt = Long.MAX_VALUE)
        var durable = listOf(restored)
        var failCheckpoint = true
        var stages = 0
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) {
                stages++
                durable = listOf(event)
            }

            override fun save(events: Collection<PendingEvent>) {
                if (failCheckpoint) error("checkpoint unavailable")
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        assertTrue(manager.saveEventImmediate(restored.event).getOrThrow() > 0L)
        failSessionLookup = true
        assertTrue(
            runCatching {
                manager.queueEvent(restored.event.copy(playDuration = 300_000L), "restored")
            }.isFailure
        )
        assertEquals(0, stages)
        assertEquals(listOf(restored), durable)
        failSessionLookup = false
        failCheckpoint = false
        assertEquals(false, manager.queueEvent(restored.event, "restored"))
        manager.flushAll()
        assertEquals(listOf(restored.event), insertedRows)
        assertTrue(durable.isEmpty())
    }

    @Test
    fun `failed durable stage does not acknowledge or block subsequent queue attempt`() = runTest {
        var stages = 0
        var durable = emptyList<PendingEvent>()
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) {
                if (++stages == 1) error("fixture storage unavailable")
                durable = listOf(event)
            }

            override fun save(events: Collection<PendingEvent>) {
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        val play = event(sessionId = "retry")
        assertTrue(runCatching { manager.queueEvent(play, "retry") }.isFailure)
        assertEquals(0, manager.metrics.value.eventsQueued)
        assertTrue(manager.queueEvent(play, "retry"))
        manager.flushAll()
        assertEquals(2, stages)
        assertEquals(listOf(play), insertedRows)
        assertTrue(durable.isEmpty())
    }

    @Test
    fun `queue rejects stale duplicate until durable restore succeeds`() = runTest {
        val original = pending(event(sessionId = "restored"))
            .copy(nextAttemptAt = Long.MAX_VALUE)
        val unavailable = AtomicBoolean(true)
        var durable = listOf(original)
        var stages = 0
        var saves = 0
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) {
                stages++
                durable = listOf(event)
            }

            override fun save(events: Collection<PendingEvent>) {
                saves++
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> {
                if (unavailable.get()) error("read unavailable")
                return durable
            }
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        val stale = original.event.copy(playDuration = 60_000L)

        assertTrue(runCatching { manager.queueEvent(stale, "restored") }.isFailure)
        assertEquals(0, stages)
        assertEquals(0, saves)
        assertEquals(listOf(original), durable)
        assertTrue(insertedRows.isEmpty())

        unavailable.set(false)
        assertEquals(false, manager.queueEvent(stale, "restored"))
        assertTrue(manager.saveEventImmediate(stale).getOrThrow() > 0L)
        assertEquals(listOf(original.event), insertedRows)
        manager.flushAll()
    }

    @Test
    fun `immediate save does not write stale snapshot while restore fails`() = runTest {
        val original = pending(event(sessionId = "restored"))
            .copy(nextAttemptAt = Long.MAX_VALUE)
        val unavailable = AtomicBoolean(true)
        var durable = listOf(original)
        var saves = 0
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = error("unexpected stage")
            override fun save(events: Collection<PendingEvent>) {
                saves++
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> {
                if (unavailable.get()) error("read unavailable")
                return durable
            }
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        val stale = original.event.copy(playDuration = 60_000L)

        assertTrue(manager.saveEventImmediate(stale).isFailure)
        assertTrue(insertedRows.isEmpty())
        assertEquals(0, saves)
        assertEquals(listOf(original), durable)
        assertTrue(runCatching { manager.flushAll() }.isFailure)
        assertEquals(0, saves)
        assertEquals(listOf(original), durable)

        unavailable.set(false)
        assertTrue(manager.saveEventImmediate(stale).getOrThrow() > 0L)
        assertEquals(listOf(original.event), insertedRows)
        manager.flushAll()
    }

    @Test
    fun `cancelling a waiter does not bypass or cancel startup restore`() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val original = pending(event(sessionId = "restored"))
            .copy(nextAttemptAt = Long.MAX_VALUE)
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) = error("unexpected stage")
            override fun save(events: Collection<PendingEvent>) = Unit
            override fun load(): List<PendingEvent> = listOf(original)
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store, {
            started.complete(Unit)
            release.await()
        })
        started.await()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) {
            manager.saveEventImmediate(original.event)
        }
        waiter.cancelAndJoin()
        assertTrue(insertedRows.isEmpty())
        release.complete(Unit)
        assertTrue(manager.saveEventImmediate(original.event).getOrThrow() > 0L)
        assertEquals(listOf(original.event), insertedRows)
        manager.flushAll()
    }

    @Test
    fun `immediate recovery prefers original staged event over stale journal snapshot`() = runTest {
        val original = event(sessionId = "restored", playDuration = 180_000L)
        var durable = listOf(pending(original))
        val store = object : PendingEventStorage {
            override fun stage(event: PendingEvent) {
                error("Recovery must not restage the old snapshot")
            }

            override fun save(events: Collection<PendingEvent>) {
                durable = events.toList()
            }

            override fun load(): List<PendingEvent> = durable
        }
        val manager = MusicTrackingManager(fakeRepository(), backgroundScope, store)
        val recovered = original.copy(playDuration = 60_000L)
        assertTrue(manager.saveEventImmediate(recovered).getOrThrow() >= 0L)
        manager.flushAll()
        assertEquals(listOf(original), insertedRows)
        assertTrue(durable.isEmpty())
    }

    @Test
    fun `restored backlog beyond soft limit remains durable when another play arrives`() = runTest {
        val durable = (0..1000).associate { index ->
            val item = pending(event(sessionId = "backlog-$index"))
                .copy(nextAttemptAt = Long.MAX_VALUE)
            item.key() to item
        }.toMutableMap()
        val store = object : PendingEventStorage {
            override fun load(): List<PendingEvent> = durable.values.toList()
            override fun stage(event: PendingEvent) {
                durable[event.key()] = event
            }
            override fun save(events: Collection<PendingEvent>) {
                durable.clear()
                events.forEach { durable[it.key()] = it }
            }
        }
        val processorScope = CoroutineScope(
            SupervisorJob(backgroundScope.coroutineContext[Job]) +
                StandardTestDispatcher(TestCoroutineScheduler())
        )
        val manager = MusicTrackingManager(fakeRepository(), processorScope, store)
        assertTrue(manager.queueEvent(event(sessionId = "new-play"), "new-play"))
        assertEquals(1002, durable.size)
        assertTrue(
            (0..1000).all { index ->
                durable.values.any { it.sessionId == "backlog-$index" }
            }
        )
        manager.shutdown()
    }

    @Test
    fun `normal enqueue stages rows without checkpointing restored backlog`() = runTest {
        val restored = pending(event(sessionId = "backlog"))
            .copy(nextAttemptAt = Long.MAX_VALUE)
        val durable = linkedMapOf(restored.key() to restored)
        val saves = AtomicInteger()
        val stages = AtomicInteger()
        val store = object : PendingEventStorage {
            override fun load(): List<PendingEvent> = durable.values.toList()
            override fun stage(event: PendingEvent) {
                stages.incrementAndGet()
                durable[event.key()] = event
            }
            override fun save(events: Collection<PendingEvent>) {
                saves.incrementAndGet()
                durable.clear()
                events.forEach { durable[it.key()] = it }
            }
        }
        // Restore runs on IO; batch and retry jobs stay paused on their own scheduler.
        val processorScope = CoroutineScope(
            SupervisorJob(backgroundScope.coroutineContext[Job]) +
                StandardTestDispatcher(TestCoroutineScheduler())
        )
        val manager = MusicTrackingManager(fakeRepository(), processorScope, store)

        repeat(3) { index ->
            val session = "new-$index"
            assertTrue(manager.queueEvent(event(sessionId = session), session))
        }
        assertEquals(3, stages.get())
        assertEquals(0, saves.get())
        assertEquals(4, durable.size)
        assertEquals(restored, durable[restored.key()])
        manager.shutdown()
    }

    @Test
    fun `failed checkpoint is retried before staging and successful retry clears requirement`() =
        runTest {
            val restored = pending(event(sessionId = "backlog"))
                .copy(nextAttemptAt = Long.MAX_VALUE)
            val durable = linkedMapOf(restored.key() to restored)
            val saves = AtomicInteger()
            val stages = AtomicInteger()
            val failCheckpoint = AtomicBoolean(true)
            val store = object : PendingEventStorage {
                override fun load(): List<PendingEvent> = durable.values.toList()
                override fun stage(event: PendingEvent) {
                    stages.incrementAndGet()
                    durable[event.key()] = event
                }
                override fun save(events: Collection<PendingEvent>) {
                    saves.incrementAndGet()
                    if (failCheckpoint.get()) error("checkpoint unavailable")
                    durable.clear()
                    events.forEach { durable[it.key()] = it }
                }
            }
            // Restore runs on IO; batch and retry jobs stay paused on their own scheduler.
            val processorScope = CoroutineScope(
                SupervisorJob(backgroundScope.coroutineContext[Job]) +
                    StandardTestDispatcher(TestCoroutineScheduler())
            )
            val manager = MusicTrackingManager(fakeRepository(), processorScope, store)
            assertTrue(manager.saveEventImmediate(restored.event).getOrThrow() > 0L)
            assertEquals(1, saves.get())
            assertEquals(restored, durable[restored.key()])

            val first = event(sessionId = "new-1")
            assertTrue(runCatching { manager.queueEvent(first, "new-1") }.isFailure)
            assertEquals(2, saves.get())
            assertEquals(0, stages.get())
            assertEquals(restored, durable[restored.key()])

            failCheckpoint.set(false)
            assertTrue(manager.queueEvent(first, "new-1"))
            assertEquals(3, saves.get())
            assertEquals(1, stages.get())
            assertEquals(null, durable[restored.key()])
            assertTrue(manager.queueEvent(event(sessionId = "new-2"), "new-2"))
            assertEquals(3, saves.get())
            assertEquals(2, stages.get())
            manager.shutdown()
        }

    @Test
    fun `cancelled checkpoint propagates and must be retried before staging`() = runTest {
        val restored = pending(event(sessionId = "backlog"))
            .copy(nextAttemptAt = Long.MAX_VALUE)
        val durable = linkedMapOf(restored.key() to restored)
        val saves = AtomicInteger()
        val stages = AtomicInteger()
        val cancelCheckpoint = AtomicBoolean(true)
        val store = object : PendingEventStorage {
            override fun load(): List<PendingEvent> = durable.values.toList()
            override fun stage(event: PendingEvent) {
                stages.incrementAndGet()
                durable[event.key()] = event
            }
            override fun save(events: Collection<PendingEvent>) {
                saves.incrementAndGet()
                if (cancelCheckpoint.get()) throw CancellationException("checkpoint cancelled")
                durable.clear()
                events.forEach { durable[it.key()] = it }
            }
        }
        val processorScope = CoroutineScope(
            SupervisorJob(backgroundScope.coroutineContext[Job]) +
                StandardTestDispatcher(TestCoroutineScheduler())
        )
        val manager = MusicTrackingManager(fakeRepository(), processorScope, store)
        val failure = runCatching { manager.saveEventImmediate(restored.event) }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertEquals(1, saves.get())
        assertEquals(restored, durable[restored.key()])

        val next = event(sessionId = "new")
        val retryFailure = runCatching { manager.queueEvent(next, "new") }.exceptionOrNull()
        assertTrue(retryFailure is CancellationException)
        assertEquals(2, saves.get())
        assertEquals(0, stages.get())
        assertEquals(restored, durable[restored.key()])

        cancelCheckpoint.set(false)
        assertTrue(manager.queueEvent(next, "new"))
        assertEquals(3, saves.get())
        assertEquals(1, stages.get())
        assertEquals(null, durable[restored.key()])
        assertEquals(next, durable.values.single().event)
        manager.shutdown()
    }
}
