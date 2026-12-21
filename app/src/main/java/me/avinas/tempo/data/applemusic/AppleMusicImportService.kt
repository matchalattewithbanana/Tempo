package me.avinas.tempo.data.applemusic

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.DeviceTimeZone
import me.avinas.tempo.data.local.EventFingerprint
import me.avinas.tempo.data.local.ListeningImportPolicy
import me.avinas.tempo.data.local.SourceAuthority
import me.avinas.tempo.data.local.dao.ListeningEventDao
import me.avinas.tempo.data.local.entities.ImportBatch
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.preferences.TrackingRulesPreferences
import me.avinas.tempo.data.repository.ArtistLinkingService
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackResolver

class AppleMusicImportService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val trackResolver: TrackResolver,
    private val artistLinkingService: ArtistLinkingService,
    private val listeningEventDao: ListeningEventDao,
    private val statsRepository: StatsRepository
) {
    data class Summary(
        val imported: Int = 0,
        val duplicates: Int = 0,
        val shortPlays: Int = 0,
        val missingArtist: Int = 0,
        val invalid: Int = 0,
        val rowsRead: Int = 0,
        val nonPlayback: Int = 0,
        val reconciled: Int = 0,
        val issues: List<AppleMusicRowIssue> = emptyList()
    ) {
        val pendingRows: Int
            get() = rowsRead - imported - duplicates - shortPlays - missingArtist -
                invalid - nonPlayback - reconciled

        val omittedIssues: Int
            get() = nonPlayback + invalid + shortPlays + missingArtist - issues.size
    }

    data class Preview(
        val rowsRead: Int,
        val eligibleRows: Int,
        val firstPlay: Long?,
        val lastPlay: Long?,
        val duplicateSampleSize: Int,
        val exactMatches: Int,
        val stagedBytes: Long
    )

    enum class Problem { MISSING_ACTIVITY, UNSUPPORTED_COLUMNS, TOO_LARGE, UNREADABLE }
    class ImportException(val problem: Problem) : IOException()

    suspend fun exportIssueReport(uri: Uri, summary: Summary) = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            throw IOException("Unsupported report destination")
        }
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Could not open report destination")
        stream.bufferedWriter().use { writer ->
            AppleMusicIssueReport.write(writer, summary.issues, summary.omittedIssues)
        }
    }

    suspend fun preview(uris: List<Uri>): Preview = withContext(Dispatchers.IO) {
        withStagedFiles(uris) { files, artists, checkActive ->
            var rowsRead = 0
            var eligibleRows = 0
            var firstPlay: Long? = null
            var lastPlay: Long? = null
            val sample = mutableListOf<String>()
            var sampleSize = 0
            scanActivity(
                files = files,
                artists = artists,
                checkActive = checkActive,
                onRow = { rowsRead++ },
                onIssue = { _, _, _ -> }
            ) { play ->
                eligibleRows++
                firstPlay = minOf(firstPlay ?: play.start, play.start)
                lastPlay = maxOf(lastPlay ?: play.start, play.start)
                if (sampleSize < PREVIEW_SAMPLE_SIZE) {
                    sampleSize++
                    val track = database.trackDao()
                        .findByTitleAndArtist(play.track.title, play.track.artist)
                    if (track != null) {
                        val event = ListeningImportPolicy.normalizeTiming(play.toEvent(track.id))
                        sample.add(EventFingerprint.compute(event))
                    }
                }
            }
            val existing = if (sample.isEmpty()) {
                emptySet()
            } else {
                listeningEventDao.getExistingFingerprints(sample.distinct()).toSet()
            }
            Preview(
                rowsRead = rowsRead,
                eligibleRows = eligibleRows,
                firstPlay = firstPlay,
                lastPlay = lastPlay,
                duplicateSampleSize = sampleSize,
                exactMatches = sample.count { it in existing },
                stagedBytes = (files.activity + files.metadata).sumOf { it.length() }
            )
        }
    }

    suspend fun importHistory(uris: List<Uri>, onProgress: (Summary) -> Unit): Summary =
        withContext(Dispatchers.IO) {
            var summary = Summary()
            var rowsRead = 0
            val issues = mutableListOf<AppleMusicRowIssue>()
            var attemptedWrite = false
            val pending = ArrayList<Play>(BATCH_SIZE)
            val batches = database.importBatchDao()
            val started = ImportBatch(
                id = UUID.randomUUID().toString(),
                provider = "apple_music",
                parserVersion = 1,
                startedAt = System.currentTimeMillis(),
                status = "in_progress",
                firstPlayAt = null,
                lastPlayAt = null
            )

            fun progressSnapshot(): Summary =
                summary.copy(rowsRead = rowsRead, issues = issues.toList())

            suspend fun flush() {
                if (pending.isEmpty()) return
                attemptedWrite = true
                val result = database.withTransaction {
                    val manifest = batches.get(started.id) ?: started.also { batches.insert(it) }
                    val trackIds = mutableMapOf<TrackResolver.Query, Long>()
                    val events = pending.map { play ->
                        val trackId =
                            trackIds[play.track]
                                ?: trackResolver.resolve(play.track).let { resolved ->
                                    if (resolved.track.primaryArtistId == null) {
                                        artistLinkingService.linkUnlinkedTrack(resolved.trackId)
                                    }
                                    trackIds[play.track] = resolved.trackId
                                    resolved.trackId
                                }
                        play.toEvent(trackId, started.id)
                    }
                    val result = listeningEventDao.insertAllBatchedWithDedup(events)
                    val earliest = pending.minOf { it.start }
                    val latest = pending.maxOf { it.start }
                    check(
                        batches.update(
                            manifest.copy(
                                firstPlayAt = minOf(manifest.firstPlayAt ?: earliest, earliest),
                                lastPlayAt = maxOf(manifest.lastPlayAt ?: latest, latest),
                                rowsRead = rowsRead.toLong(),
                                rowsInserted = manifest.rowsInserted + result.newlyAdded,
                                rowsReconciled = manifest.rowsReconciled + result.replaced,
                                rowsSkipped = rowsRead.toLong() - manifest.rowsInserted -
                                    result.newlyAdded - manifest.rowsReconciled - result.replaced
                            )
                        ) == 1
                    )
                    result
                }
                summary = summary.copy(
                    imported = summary.imported + result.newlyAdded,
                    duplicates = summary.duplicates + result.skipped,
                    reconciled = summary.reconciled + result.replaced
                )
                pending.clear()
                onProgress(progressSnapshot())
            }

            try {
                withStagedFiles(uris) { files, artists, checkActive ->
                    scanActivity(
                        files = files,
                        artists = artists,
                        checkActive = checkActive,
                        onRow = {
                            if (++rowsRead % 1_000 == 0) onProgress(progressSnapshot())
                        },
                        onIssue = { file, row, reason ->
                            summary = when (reason) {
                                AppleMusicRowIssue.Reason.NON_PLAYBACK ->
                                    summary.copy(nonPlayback = summary.nonPlayback + 1)
                                AppleMusicRowIssue.Reason.INVALID_PLAY ->
                                    summary.copy(invalid = summary.invalid + 1)
                                AppleMusicRowIssue.Reason.BELOW_MINIMUM_DURATION ->
                                    summary.copy(shortPlays = summary.shortPlays + 1)
                                AppleMusicRowIssue.Reason.MISSING_ARTIST ->
                                    summary.copy(missingArtist = summary.missingArtist + 1)
                            }
                            if (issues.size < AppleMusicIssueReport.MAX_ISSUES) {
                                issues.add(AppleMusicRowIssue(file, row, reason))
                            }
                        }
                    ) { play ->
                        pending.add(play)
                        if (pending.size == BATCH_SIZE) flush()
                    }
                    flush()
                    database.withTransaction {
                        val manifest = batches.get(started.id)
                        if (manifest != null) {
                            check(
                                batches.update(
                                    manifest.copy(
                                        status = "complete",
                                        rowsRead = rowsRead.toLong(),
                                        rowsSkipped = rowsRead.toLong() - manifest.rowsInserted -
                                            manifest.rowsReconciled
                                    )
                                ) == 1
                            )
                        }
                    }
                }
                progressSnapshot()
            } catch (cancelled: CancellationException) {
                if (attemptedWrite) markInterrupted(started.id, "cancelled")
                throw cancelled
            } catch (failure: Exception) {
                if (attemptedWrite) markInterrupted(started.id, "failed")
                throw failure
            } finally {
                if (attemptedWrite) statsRepository.invalidateCache()
            }
        }

    private suspend fun markInterrupted(id: String, status: String) {
        withContext(NonCancellable) {
            // Reporting status must not mask the original import failure.
            runCatching { database.importBatchDao().markInterrupted(id, status) }
        }
    }

    private suspend fun <T> withStagedFiles(
        uris: List<Uri>,
        read: suspend (AppleMusicImportFiles, ArtistIndex, () -> Unit) -> T
    ): T {
        val directory = Files.createTempDirectory(
            context.cacheDir.toPath(),
            "apple-music-"
        ).toFile()
        val jobContext = currentCoroutineContext()
        val checkActive = { jobContext.ensureActive() }
        try {
            val files = AppleMusicImportFiles(directory, checkActive)
            uris.distinct().forEach { files.add(context.contentResolver, it) }
            if (files.activity.isEmpty()) throw ImportException(Problem.MISSING_ACTIVITY)

            val artists = ArtistIndex()
            // Scan every input before import writes or the preview reports readiness.
            (files.activity + files.metadata).forEachIndexed { index, file ->
                AppleMusicCsvEncoding.open(file.inputStream()).use { reader ->
                    AppleMusicCsv(reader).use { csv ->
                        if (index < files.activity.size && !csv.isPlayActivity()) {
                            throw ImportException(Problem.UNSUPPORTED_COLUMNS)
                        }
                        while (true) {
                            checkActive()
                            val row = csv.next() ?: break
                            artists.add(row)
                        }
                    }
                }
            }
            return read(files, artists, checkActive)
        } catch (_: AppleMusicImportFiles.TooLarge) {
            throw ImportException(Problem.TOO_LARGE)
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun scanActivity(
        files: AppleMusicImportFiles,
        artists: ArtistIndex,
        checkActive: () -> Unit,
        onRow: () -> Unit,
        onIssue: (Int, Int, AppleMusicRowIssue.Reason) -> Unit,
        onPlay: suspend (Play) -> Unit
    ) {
        val minimumPlay = TrackingRulesPreferences(context).minimumPlayDurationMs
        val now = System.currentTimeMillis()
        for ((fileIndex, file) in files.activity.withIndex()) {
            var rowNumber = 0
            AppleMusicCsvEncoding.open(file.inputStream()).use { reader ->
                AppleMusicCsv(reader).use { csv ->
                    while (true) {
                        checkActive()
                        val row = csv.next() ?: break
                        rowNumber++
                        onRow()
                        val result = classify(row, artists, minimumPlay, now)
                        when (result) {
                            is ActivityRow.Eligible -> onPlay(result.play)
                            is ActivityRow.Skipped -> onIssue(
                                fileIndex + 1,
                                rowNumber,
                                result.reason
                            )
                        }
                    }
                }
            }
        }
    }

    private fun classify(
        row: AppleMusicCsv.Row,
        artists: ArtistIndex,
        minimumPlay: Long,
        now: Long
    ): ActivityRow {
        if (!row.isPlayback()) return ActivityRow.Skipped(AppleMusicRowIssue.Reason.NON_PLAYBACK)

        val duration = row.playedMs()
        val start = duration?.let { row.startMs(it) }
        val title = row.title()
        if (duration == null || start == null || start !in EARLIEST_TIMESTAMP..now ||
            title.isBlank()
        ) {
            return ActivityRow.Skipped(AppleMusicRowIssue.Reason.INVALID_PLAY)
        }
        if (duration == 0L || duration < minimumPlay) {
            return ActivityRow.Skipped(AppleMusicRowIssue.Reason.BELOW_MINIMUM_DURATION)
        }
        val artist = artists.resolve(row)
        if (artist.isNullOrBlank()) {
            return ActivityRow.Skipped(AppleMusicRowIssue.Reason.MISSING_ARTIST)
        }
        return ActivityRow.Eligible(
            Play(
                track = TrackResolver.Query(
                    title = title,
                    artist = artist,
                    album = row.album().ifBlank { null },
                    duration = row.trackMs()
                ),
                start = start,
                timestampBasis = if (row.reportedStartMs() != null) "start" else "end",
                duration = duration,
                end = row.endMs()?.takeIf { it >= start },
                offsetMinutes = row.offsetMinutes(),
                endReason = row.get("End Reason Type")
            )
        )
    }

    private sealed interface ActivityRow {
        data class Eligible(val play: Play) : ActivityRow
        data class Skipped(val reason: AppleMusicRowIssue.Reason) : ActivityRow
    }

    private class ArtistIndex {
        private val byTitle = mutableMapOf<String, String>()
        private val byAlbumAndTitle = mutableMapOf<Pair<String, String>, String>()

        fun add(row: AppleMusicCsv.Row) {
            val artist = usableArtist(row.artist()) ?: return
            val title = row.title().lowercase()
            if (title.isBlank() || title.length > MAX_NAME_LENGTH ||
                artist.length > MAX_NAME_LENGTH
            ) {
                return
            }
            remember(byTitle, title, artist)
            val album = row.album().lowercase()
            if (album.isNotBlank() &&
                album.length <= MAX_NAME_LENGTH
            ) {
                remember(byAlbumAndTitle, album to title, artist)
            }
        }

        fun resolve(row: AppleMusicCsv.Row): String? {
            usableArtist(row.artist())?.let { return it }
            val title = row.title().lowercase()
            val albumArtist = byAlbumAndTitle[row.album().lowercase() to title]
            return (albumArtist ?: byTitle[title])?.takeIf { it.isNotBlank() }
        }

        private fun usableArtist(value: String): String? =
            value.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }

        private fun <K> remember(index: MutableMap<K, String>, key: K, artist: String) {
            val previous = index[key]
            if (previous != null && !previous.equals(artist, ignoreCase = true)) {
                index[key] = ""
            } else if (previous == null && index.size < MAX_ARTIST_KEYS) {
                index[key] = artist
            }
        }
    }

    private data class Play(
        val track: TrackResolver.Query,
        val start: Long,
        val timestampBasis: String,
        val duration: Long,
        val end: Long?,
        val offsetMinutes: Int?,
        val endReason: String
    ) {
        fun toEvent(trackId: Long, batchId: String? = null): ListeningEvent {
            val completion = when {
                track.duration != null -> (duration * 100 / track.duration).toInt().coerceIn(1, 100)
                endReason.equals("NATURAL_END_OF_TRACK", ignoreCase = true) -> 100
                else -> 0
            }
            return ListeningEvent(
                track_id = trackId,
                timestamp = start,
                playDuration = duration,
                completionPercentage = completion,
                source = SourceAuthority.APPLE_MUSIC_EXPORT,
                wasSkipped = endReason.startsWith("TRACK_SKIPPED", ignoreCase = true) ||
                    completion in 1..29,
                endTimestamp = end ?: (start + duration),
                tzOffsetMinutes = offsetMinutes ?: DeviceTimeZone.offsetMinutesAt(start),
                importBatchId = batchId,
                timestampBasis = timestampBasis,
                durationBasis = "measured",
                skipBasis = when {
                    endReason.startsWith("TRACK_SKIPPED", ignoreCase = true) ||
                        endReason.equals("NATURAL_END_OF_TRACK", ignoreCase = true) -> "provided"
                    track.duration != null -> "derived"
                    else -> null
                }
            )
        }
    }

    private companion object {
        const val BATCH_SIZE = 250
        const val PREVIEW_SAMPLE_SIZE = 200
        const val MAX_NAME_LENGTH = 512
        const val MAX_ARTIST_KEYS = 100_000
        const val EARLIEST_TIMESTAMP = 1_420_070_400_000L // 2015-01-01 UTC
    }
}
