package me.avinas.tempo.data.repository

import me.avinas.tempo.data.local.dao.ListeningEventDao
import javax.inject.Inject

/** Owns the history repair queries and the refresh required after each repair. */
class ListeningHistoryMaintenance @Inject constructor(
    private val events: ListeningEventDao,
    private val stats: StatsRepository,
    private val refresh: RefreshCoordinator,
) {
    data class Counts(
        val apiEstimated: Int,
        val reconstructed: Int,
        val exactDuplicates: Int,
    )

    data class RepairResult(val counts: Counts, val affectedRows: Int)

    suspend fun scan(): Counts = readCounts()

    /** Call after the user confirms a backup and requests this correction. */
    suspend fun clearSpotifyEstimates(): RepairResult {
        val affected = events.clearUnverifiableSpotifyApiEstimates()
        notifyHistoryChanged()
        return RepairResult(readCounts(apiEstimated = 0), affected)
    }

    /** Call after the user confirms a backup and requests exact duplicate removal. */
    suspend fun removeExactDuplicates(): RepairResult {
        val affected = events.deleteExactFingerprintDuplicates()
        notifyHistoryChanged()
        return RepairResult(readCounts(exactDuplicates = 0), affected)
    }

    private suspend fun readCounts(
        apiEstimated: Int? = null,
        exactDuplicates: Int? = null,
    ): Counts = Counts(
        apiEstimated = apiEstimated ?: events.countUnverifiableSpotifyApiPlays(),
        reconstructed = events.countReconstructedHistoryPlays(),
        exactDuplicates = exactDuplicates ?: events.countExactFingerprintDuplicates(),
    )

    private fun notifyHistoryChanged() {
        stats.invalidateCache()
        refresh.notifyNewTrackRecorded()
    }
}
