package me.avinas.tempo.ui.history

import androidx.lifecycle.ViewModelStore
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import me.avinas.tempo.data.analytics.NoOpAnalyticsTracker
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.ArchiveSummary
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.data.local.dao.LastFmImportMetadataDao
import me.avinas.tempo.data.local.dao.ManualContentMarkDao
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.dao.UserPreferencesDao
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.UserPreferences
import me.avinas.tempo.data.repository.ListeningRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackRepository
import me.avinas.tempo.data.stats.PaginatedResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryArchiveRefreshTest {
    private data class Request(val query: String?, val maxId: Long, val after: Long?)
    private val requests = mutableListOf<Request>()
    private var rows = (1L..101L).map(::row)
    private var failAfter: Long? = null
    private var summaryGate: CompletableDeferred<ArchiveSummary>? = null

    private fun row(id: Long) = ScrobbleArchive(
        id = id, trackHash = "hash-$id", trackTitle = "Song $id", artistName = "Artist",
        artistNameNormalized = "artist",
        timestampsBlob = ArchiveTimestampCodec.compress(
            listOf(id * 1000)
        ),
        playCount = 1, firstScrobble = id * 1000, lastScrobble = id * 1000, importId = 1L
    )

    private inline fun <reified T> fake(crossinline call: (String, Array<out Any?>) -> Any?): T =
        T::class.java.cast(
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) {
                    _,
                    method,
                    args
                ->
                call(method.name, args ?: emptyArray())
            }
        )

    private fun model() = HistoryViewModel(
        fake<StatsRepository> { name, args ->
            when (name) {
                "observeListeningStatsChanges" -> MutableSharedFlow<Unit>()
                "getHistory" -> PaginatedResult(
                    emptyList<HistoryItem>(),
                    0,
                    args[7] as Int,
                    20,
                    false
                )
                else -> error(name)
            }
        },
        fake<ListeningRepository> { name, _ -> error(name) },
        fake<TrackRepository> { name, _ -> error(name) },
        fake<ManualContentMarkDao> { name, _ -> error(name) },
        fake<UserPreferencesDao> { name, _ ->
            if (name ==
                "getSync"
            ) {
                UserPreferences()
            } else {
                error(name)
            }
        },
        fake<LastFmImportMetadataDao> { name, _ ->
            if (name ==
                "getLatestCompleted"
            ) {
                null
            } else {
                error(name)
            }
        },
        fake<ScrobbleArchiveDao> { name, args ->
            when (name) {
                "getArchiveSummary" -> summaryGate?.let { gate ->
                    // Forward the suspend call without casting its erased continuation.
                    Deferred::class.java.getMethod(
                        "await",
                        Continuation::class.java
                    ).invoke(gate, args.last())
                } ?: ArchiveSummary(rows.size, rows.size.toLong())
                "getMaxArchiveId" -> rows.maxOfOrNull { it.id } ?: 0L
                "getGroupedHistoryCandidates" -> {
                    val maxId = args[2] as Long
                    val start = args[0] as Long
                    val end = args[1] as Long
                    val before = args[3] as Long?
                    val beforeId = args[4] as Long
                    val query = args[5] as String?
                    val after = args[7] as Long?
                    val afterId = args[8] as Long
                    requests.add(Request(query, maxId, after))
                    check(after == null || after != failAfter) { "Archive page failed" }
                    rows.asSequence()
                        .filter {
                            it.id <= maxId && it.firstScrobble <= end && it.lastScrobble >= start
                        }
                        .filter {
                            before == null || it.lastScrobble < before ||
                                (it.lastScrobble == before && it.id < beforeId)
                        }
                        .filter {
                            after == null || it.firstScrobble < after ||
                                (it.firstScrobble == after && it.id < afterId)
                        }
                        .filter {
                            query == null || it.trackTitle.contains(query, ignoreCase = true) ||
                                it.artistName.contains(query, ignoreCase = true) ||
                                it.albumName?.contains(query, ignoreCase = true) == true
                        }
                        .sortedWith(
                            compareByDescending<ScrobbleArchive> {
                                it.lastScrobble
                            }.thenByDescending { it.id }
                        )
                        .take(args[6] as Int).toList()
                }
                else -> error(name)
            }
        },
        NoOpAnalyticsTracker(),
        object : DatabaseTransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T = block()
        }
    )

    private fun checkHistory(block: suspend TestScope.(HistoryViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val store = ViewModelStore()
            try {
                val model = model().apply { groupedArchiveDispatcher = dispatcher }
                store.put("history", model)
                runCurrent()
                block(model)
            } finally {
                store.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun refreshRetainsRowsWhileLoadingAndReplacesLoadedWindow() = checkHistory { model ->
        model.loadMoreArchiveHistory()
        runCurrent()
        val old = model.uiState.value.archiveItems
        assertEquals(100, old.size)
        rows = (2L..102L).map(::row)
        requests.clear()
        val gate = CompletableDeferred<ArchiveSummary>()
        summaryGate = gate
        val refresh = launch { model.refresh() }
        runCurrent()
        assertTrue(model.uiState.value.isLoadingArchive)
        assertEquals(old, model.uiState.value.archiveItems)
        assertTrue(model.uiState.value.hasMoreArchive)
        summaryGate = null
        gate.complete(ArchiveSummary(rows.size, rows.size.toLong()))
        runCurrent()
        refresh.join()
        assertEquals(listOf(null, 53_000L), requests.map { it.after })
        assertEquals(listOf(102L, 102L), requests.map { it.maxId })
        assertEquals(
            (102L downTo 3L).toList(),
            model.uiState.value.archiveItems.map {
                it.archiveId
            }
        )
        assertFalse(model.uiState.value.archiveLoadFailed)
    }

    @Test fun failedReplacementRetriesEntireWindowFromFirstPage() = checkHistory { model ->
        model.loadMoreArchiveHistory()
        runCurrent()
        val old = model.uiState.value.archiveItems
        rows = (2L..102L).map(::row)
        failAfter = 53_000L
        requests.clear()
        model.refresh()
        runCurrent()
        assertTrue(model.uiState.value.archiveLoadFailed)
        assertEquals(old, model.uiState.value.archiveItems)
        assertEquals(listOf(null, 53_000L), requests.map { it.after })
        failAfter = null
        requests.clear()
        model.loadMoreArchiveHistory()
        runCurrent()
        assertEquals(listOf(null, 53_000L), requests.map { it.after })
        assertEquals(
            (102L downTo 3L).toList(),
            model.uiState.value.archiveItems.map {
                it.archiveId
            }
        )
        assertFalse(model.uiState.value.archiveLoadFailed)
    }

    @Test fun failedAppendRetriesSameCursorAndKeepsSnapshot() = checkHistory { model ->
        val old = model.uiState.value.archiveItems
        assertEquals(50, old.size)
        failAfter = 52_000L
        requests.clear()
        model.loadMoreArchiveHistory()
        runCurrent()
        assertTrue(model.uiState.value.archiveLoadFailed)
        assertEquals(old, model.uiState.value.archiveItems)
        rows = (1L..102L).map(::row)
        failAfter = null
        model.loadMoreArchiveHistory()
        runCurrent()
        assertEquals(listOf(52_000L, 52_000L), requests.map { it.after })
        assertEquals(listOf(101L, 101L), requests.map { it.maxId })
        assertEquals(
            (101L downTo 2L).toList(),
            model.uiState.value.archiveItems.map {
                it.archiveId
            }
        )
        assertFalse(model.uiState.value.archiveLoadFailed)
    }

    @Test fun searchCancelsInFlightReplacementWithoutRestoringStaleRows() = checkHistory { model ->
        val gate = CompletableDeferred<ArchiveSummary>()
        summaryGate = gate
        val refresh = launch { model.refresh() }
        runCurrent()
        assertTrue(model.uiState.value.isLoadingArchive)
        summaryGate = null
        model.onSearchQueryChanged("Song 101")
        advanceTimeBy(500)
        runCurrent()
        assertEquals(listOf(101L), model.uiState.value.archiveItems.map { it.archiveId })
        gate.complete(ArchiveSummary(101, 101L))
        runCurrent()
        refresh.join()
        assertEquals("Song 101", model.uiState.value.searchQuery)
        assertEquals(listOf(101L), model.uiState.value.archiveItems.map { it.archiveId })
        assertFalse(model.uiState.value.isLoadingArchive)
    }

    @Test fun searchStartsANewArchiveWindow() = checkHistory { model ->
        model.loadMoreArchiveHistory()
        runCurrent()
        requests.clear()
        model.onSearchQueryChanged("Song 101")
        advanceTimeBy(500)
        runCurrent()
        assertEquals(listOf(Request("Song 101", 101L, null)), requests)
        assertEquals(listOf(101L), model.uiState.value.archiveItems.map { it.archiveId })
        assertFalse(model.uiState.value.hasMoreArchive)
    }
}
