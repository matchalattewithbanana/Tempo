package me.avinas.tempo.data.spotify

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.EnrichedMetadataDao
import me.avinas.tempo.data.local.dao.ListeningEventDao
import me.avinas.tempo.data.local.dao.UserPreferencesDao
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.EnrichmentStatus
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.SpotifyEnrichmentStatus
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.remote.spotify.PlayHistoryObject
import me.avinas.tempo.data.remote.spotify.SPOTIFY_THROTTLED_HEADER
import me.avinas.tempo.data.remote.spotify.SpotifyApi
import me.avinas.tempo.data.remote.spotify.SpotifyAuthManager
import me.avinas.tempo.data.remote.spotify.SpotifyAuthManager.ImportSession
import me.avinas.tempo.data.remote.spotify.SpotifyTrack
import me.avinas.tempo.data.repository.ArtistLinkingService
import me.avinas.tempo.data.repository.ListeningRepository
import me.avinas.tempo.data.repository.RefreshCoordinator
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackRepository
import me.avinas.tempo.data.repository.TrackResolver

/**
 * Service for importing recently played tracks from Spotify Web API.
 */
@Singleton
class SpotifyImportService @Inject constructor(
    private val spotifyApi: SpotifyApi,
    private val authManager: SpotifyAuthManager,
    private val trackRepository: TrackRepository,
    private val listeningRepository: ListeningRepository,
    private val userPreferencesDao: UserPreferencesDao,
    private val artistLinkingService: ArtistLinkingService,
    private val enrichedMetadataDao: EnrichedMetadataDao,
    private val trackResolver: TrackResolver,
    private val listeningEventDao: ListeningEventDao,
    private val statsRepository: StatsRepository,
    private val refreshCoordinator: RefreshCoordinator,
    private val transactions: DatabaseTransactionRunner
) {
    // One manual sync and one periodic job can arrive together. Serialize the
    // full import (including track creation and cursor movement), not just the
    // insert transaction, so both calls cannot independently create tracks.
    private val importMutex = Mutex()

    companion object {
        private const val TAG = "SpotifyImportService"

        // Rate limit protection
        private const val CURSOR_OVERLAP_MS = 30 * 60 * 1000L
        private const val MAX_PAGES_PER_SYNC = SpotifyRecentHistoryPagingPolicy.MAX_PAGES
        private const val PAGE_SIZE = SpotifyRecentHistoryPagingPolicy.PAGE_LIMIT
        private const val WRITE_BATCH_SIZE = 100

        // Source identifier for imported events
        const val IMPORT_SOURCE = "com.spotify.music.import"

        // Default assumed duration percentage for imported plays
        // We can't know actual play duration from recently-played API
    }

    /**
     * Result of an import operation.
     */
    data class ImportResult(
        val tracksImported: Int,
        val eventsCreated: Int,
        val duplicatesSkipped: Int,
        val errors: List<String>,
        val newCursor: String? = null, // For incremental polling
        val quotaDeferred: Boolean = false
    ) {
        val isSuccess: Boolean get() = errors.isEmpty()
        val totalProcessed: Int get() = eventsCreated + duplicatesSkipped

        companion object {
            fun error(message: String) = ImportResult(
                tracksImported = 0,
                eventsCreated = 0,
                duplicatesSkipped = 0,
                errors = listOf(message)
            )
        }
    }

    /**
     * Import recently played tracks. With no [afterCursor] this fetches the last [limit] plays
     * (the API caps it at 50); with one, only plays newer than that Unix timestamp.
     */
    suspend fun importRecentlyPlayed(
        limit: Int = 50,
        afterCursor: Long? = null,
        onProgress: ((imported: Int, total: Int) -> Unit)? = null
    ): ImportResult = authManager.withImportSession { session ->
        importMutex.withLock {
            val cursor = userPreferencesDao.getSync()?.spotifyImportCursor
            importRecentlyPlayedLocked(session, limit, afterCursor, cursor, onProgress)
        }
    } ?: ImportResult.error("Spotify not connected or the import session changed")

    /** Manual and scheduled imports share one lock and read the cursor only after acquiring it. */
    suspend fun pollRecentlyPlayed(): ImportResult = authManager.withImportSession { session ->
        importMutex.withLock {
            val prefs = userPreferencesDao.getSync()
            if (prefs?.spotifyApiOnlyMode !=
                true
            ) {
                return@withLock ImportResult(0, 0, 0, emptyList())
            }
            val cursor = prefs.spotifyImportCursor
            val after = SpotifyImportCursor.read(cursor, session.cursorOwner)
            importRecentlyPlayedLocked(session, 50, after, cursor, null)
        }
    } ?: ImportResult(0, 0, 0, emptyList())

    private suspend fun importRecentlyPlayedLocked(
        session: ImportSession,
        limit: Int,
        afterCursor: Long?,
        expectedCursor: String?,
        onProgress: ((imported: Int, total: Int) -> Unit)?
    ): ImportResult {
        authManager.ensureImportSession(session)
        val accessToken = authManager.getValidAccessToken(session)
        if (accessToken == null) {
            Log.e(TAG, "Failed to get valid access token")
            return ImportResult.error("Failed to authenticate with Spotify")
        }

        val authHeader = "Bearer $accessToken"
        var eventsCreated = 0
        var eventsReconciled = 0

        return try {
            Log.i(TAG, "Starting Spotify import (limit=$limit, afterCursor=$afterCursor)")

            // Spotify returns at most 50 items per request. Walk backward using
            // the before cursor until reaching the previous successful cursor.
            // Never supply before and after in the same request (Spotify rejects it).
            val lowerBound = afterCursor?.let { (it - CURSOR_OVERLAP_MS).coerceAtLeast(0L) }
            var before: Long? = null
            var latestSeen: Long? = null
            var pageCount = 0
            var reachedBoundary = false
            var incomplete = false
            var quotaDeferred = false
            val allItems = ArrayList<Pair<Long, PlayHistoryObject>>()
            val seenPlays = HashSet<String>()

            while (pageCount < MAX_PAGES_PER_SYNC) {
                authManager.ensureImportSession(session)
                val response = spotifyApi.getRecentlyPlayed(
                    authorization = authHeader,
                    limit = PAGE_SIZE,
                    after = if (before == null) lowerBound else null,
                    before = before
                )
                authManager.ensureImportSession(session)
                if (!response.isSuccessful) {
                    // Do not advance cursor after partially successful pages.
                    val code = response.code()
                    if (response.headers()[SPOTIFY_THROTTLED_HEADER] == "true") {
                        quotaDeferred = true
                        incomplete = true
                        break
                    }
                    Log.w(
                        TAG,
                        "Spotify recently-played API returned HTTP $code (page ${pageCount + 1})"
                    )
                    return when (code) {
                        401 -> ImportResult.error("Spotify session expired. Please reconnect.")
                        403 -> ImportResult.error(
                            "Spotify API error: 403 (scope or developer access unavailable)"
                        )
                        429 -> ImportResult.error("Rate limited by Spotify. Try again later.")
                        else -> ImportResult.error("Spotify API error: $code")
                    }
                }
                val page = response.body()
                    ?: return ImportResult.error(
                        "Spotify recently-played returned an empty response"
                    )
                pageCount++
                val records = page.items
                if (records.isEmpty()) {
                    reachedBoundary = true
                    break
                }
                val valid = records.mapNotNull { entry ->
                    entry.playedAtMillis.takeIf { it > 0L }?.let { it to entry }
                }
                // A malformed entry must not be silently skipped when advancing
                // the cursor, even when the other entries in its page are valid.
                if (valid.size != records.size) incomplete = true
                if (valid.isEmpty()) break

                val oldest = valid.minOf { it.first }
                latestSeen = maxOf(latestSeen ?: 0L, valid.maxOf { it.first })
                valid.forEach { (timestamp, entry) ->
                    // Repeated cursor edges can return the same item. Dedup here
                    // too so progress/UI totals are not inflated within a sync.
                    if ((lowerBound == null || timestamp > lowerBound) &&
                        seenPlays.add("${entry.track.id}|${entry.playedAt}")
                    ) {
                        allItems.add(timestamp to entry)
                    }
                }
                val decision = SpotifyRecentHistoryPagingPolicy.afterPage(
                    count = records.size,
                    oldestValidPlayedAt = oldest,
                    requestedBefore = before,
                    lowerBound = lowerBound,
                    pagesFetched = pageCount
                )
                if (decision.complete) {
                    reachedBoundary = true
                    break
                }
                if (decision.incomplete) {
                    incomplete = true
                    break
                }
                before = decision.nextBefore
            }
            if (!reachedBoundary && pageCount >= MAX_PAGES_PER_SYNC) incomplete = true
            if (incomplete) {
                Log.w(
                    TAG,
                    "Spotify history pagination incomplete. Importing accessible " +
                        "items but NOT advancing cursor."
                )
            }
            // Keep the validated epoch timestamp instead of reparsing ISO text in sorting and event creation.
            val items = allItems.sortedBy { it.first }
            Log.i(TAG, "Fetched ${items.size} unique recent tracks in $pageCount Spotify page(s)")
            if (items.isEmpty()) {
                if (quotaDeferred) {
                    return ImportResult.error(
                        "Tempo allows one Spotify Web API request every 120 minutes."
                    )
                        .copy(quotaDeferred = true)
                }
                if (incomplete) {
                    return ImportResult.error(
                        "Spotify recently-played pages were malformed or inaccessible"
                    )
                }
                return ImportResult(0, 0, 0, emptyList())
            }

            // Process each play history item
            var tracksImported = 0
            var duplicatesSkipped = 0
            val errors = mutableListOf<String>()
            if (quotaDeferred) {
                errors.add(
                    "Spotify history window is incomplete. Saved this page without " +
                        "advancing the cursor. Use Spotify's extended-history export for " +
                        "a full import."
                )
            } else if (incomplete) {
                errors.add(
                    "Spotify's history window is incomplete; imported available items only. " +
                        "Use the extended-history export to recover older plays."
                )
            }

            val resolvedTracks = mutableMapOf<String, Long>()
            val pending = ArrayList<ListeningEvent>(WRITE_BATCH_SIZE)
            suspend fun flush() {
                if (pending.isEmpty()) return
                try {
                    val result = writeForSession(session) {
                        listeningEventDao.insertAllBatchedWithDedup(pending)
                    }
                    eventsCreated += result.newlyAdded
                    eventsReconciled += result.replaced
                    duplicatesSkipped += result.skipped
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Could not save a batch of Spotify plays", e)
                    errors.add("Failed to save a batch of Spotify plays. Retry to recover it.")
                } finally {
                    pending.clear()
                }
            }
            items.forEachIndexed { index, (timestamp, playHistory) ->
                authManager.ensureImportSession(session)
                try {
                    val track = playHistory.track
                    val spotifyId = track.id.takeIf { it.isNotBlank() }
                    val cachedId = spotifyId?.let(resolvedTracks::get)
                    val trackId = cachedId ?: writeForSession(session) {
                        resolveTrack(session, track)
                    }.let { resolution ->
                        if (resolution.isNewTrack) tracksImported++
                        if (spotifyId != null) resolvedTracks[spotifyId] = resolution.trackId
                        resolution.trackId
                    }
                    pending.add(createListeningEvent(playHistory, trackId, timestamp))
                    if (pending.size == WRITE_BATCH_SIZE) flush()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error processing Spotify play", e)
                    errors.add("Failed to import a Spotify play")
                }
                authManager.ensureImportSession(session)
                val processed = index + 1
                // Coalesce progress events; always publish the last count after the final flush.
                if (processed == 1 || (processed % 16 == 0 && processed < items.size)) {
                    if (processed < items.size) onProgress?.invoke(processed, items.size)
                }
            }
            flush()
            authManager.ensureImportSession(session)
            onProgress?.invoke(items.size, items.size)

            // Save cursor for future polling
            val candidate = latestSeen?.let { latest ->
                maxOf(
                    latest,
                    afterCursor ?: 0L,
                    SpotifyImportCursor.read(expectedCursor, session.cursorOwner) ?: 0L
                )
            }
            var newCursor: String? = null
            if (candidate != null && errors.isEmpty() && !incomplete) {
                if (saveCursor(session, expectedCursor, candidate)) {
                    newCursor = candidate.toString()
                } else {
                    errors.add(
                        "Spotify import cursor changed or could not be saved. Retry to " +
                            "verify imported plays."
                    )
                }
            }

            Log.i(
                TAG,
                "Import complete: $tracksImported new tracks, $eventsCreated new plays, $eventsReconciled upgraded plays, $duplicatesSkipped duplicates"
            )

            ImportResult(
                tracksImported = tracksImported,
                eventsCreated = eventsCreated,
                duplicatesSkipped = duplicatesSkipped,
                errors = errors,
                newCursor = newCursor,
                quotaDeferred = quotaDeferred
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            ImportResult.error("Import failed: ${e.message}")
        } finally {
            // Earlier batches may already be committed when the session ends.
            if (eventsCreated > 0 || eventsReconciled > 0) {
                statsRepository.invalidateCache()
                refreshCoordinator.notifyNewTrackRecorded()
            }
        }
    }

    /**
     * Result of processing a single play history item.
     */
    private suspend fun resolveTrack(
        session: ImportSession,
        spotifyTrack: SpotifyTrack
    ): TrackResolver.Resolution {
        // Resolve against local MediaSession/Last.fm/Spotify tracks as well as API
        // tracks. A Spotify ID is stronger identity than a fuzzy title match.
        val resolution = trackResolver.resolve(
            TrackResolver.Query(
                title = spotifyTrack.name,
                artist = spotifyTrack.allArtistNames,
                album = spotifyTrack.album.name,
                albumArtUrl = spotifyTrack.album.mediumImageUrl ?: spotifyTrack.album.largeImageUrl,
                duration = spotifyTrack.durationMs.takeIf { it > 0L },
                spotifyId = spotifyTrack.id
            )
        )
        authManager.ensureImportSession(session)
        if (resolution.track.primaryArtistId == null) {
            try {
                artistLinkingService.linkArtistsForTrack(resolution.track)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to link imported Spotify artists", e)
            }
        }
        authManager.ensureImportSession(session)
        if (resolution.isNewTrack) createEnrichedMetadata(resolution.trackId, spotifyTrack)

        return resolution
    }

    private fun createListeningEvent(
        playHistory: PlayHistoryObject,
        trackId: Long,
        timestamp: Long
    ): ListeningEvent {
        // /recently-played supplies an exact played_at timestamp and catalog duration
        // but NO observed listening duration or completion percentage. Do not
        // invent an 80% play or add fictional listening minutes.
        return ListeningEvent(
            track_id = trackId,
            timestamp = timestamp,
            playDuration = 0L,
            completionPercentage = 0,
            source = IMPORT_SOURCE,
            wasSkipped = false,
            isReplay = false,
            estimatedDurationMs = playHistory.track.durationMs.takeIf { it > 0L },
            pauseCount = 0,
            sessionId = null,
            endTimestamp = null
        )
    }

    /**
     * Store Spotify ids, album art with its source, and artist ids. `spotifyEnrichmentStatus` is
     * ENRICHED so this data is never fetched again, while `enrichmentStatus` stays PENDING for the
     * genres and tags other providers supply.
     */
    private suspend fun createEnrichedMetadata(trackId: Long, spotifyTrack: SpotifyTrack) {
        try {
            val primaryArtistId = spotifyTrack.artists.firstOrNull()?.id
            val allArtistIds = spotifyTrack.artists.map { it.id }.joinToString(",")
            val primaryArtistName = spotifyTrack.artists.firstOrNull()?.name

            val metadata = EnrichedMetadata(
                trackId = trackId,
                // Spotify IDs
                spotifyId = spotifyTrack.id,
                spotifyArtistId = primaryArtistId,
                spotifyArtistIds = allArtistIds,
                spotifyVerifiedArtist = primaryArtistName,
                spotifyTrackUrl = spotifyTrack.externalUrls.spotify,
                spotifyPreviewUrl = spotifyTrack.previewUrl,
                // Album info
                albumTitle = spotifyTrack.album.name,
                releaseDate = spotifyTrack.album.releaseDate,
                releaseYear = spotifyTrack.album.releaseDate.take(4).toIntOrNull(),
                releaseType = spotifyTrack.album.albumType,
                // Album art with source tracking
                albumArtUrl = spotifyTrack.album.mediumImageUrl,
                albumArtUrlSmall = spotifyTrack.album.smallImageUrl,
                albumArtUrlLarge = spotifyTrack.album.largeImageUrl,
                albumArtSource = if (spotifyTrack.album.mediumImageUrl !=
                    null
                ) {
                    AlbumArtSource.SPOTIFY
                } else {
                    AlbumArtSource.NONE
                },
                // Track info
                trackDurationMs = spotifyTrack.durationMs,
                isrc = spotifyTrack.externalIds?.isrc,
                previewUrl = spotifyTrack.previewUrl,
                // Artist info (from simplified artist object - images fetched separately)
                artistName = primaryArtistName,
                // Enrichment status - mark as having Spotify data but needing additional enrichment
                // Still needs genre/tags from Last.fm etc.
                enrichmentStatus = EnrichmentStatus.PENDING,
                spotifyEnrichmentStatus = SpotifyEnrichmentStatus.ENRICHED,
                spotifyLastAttempt = System.currentTimeMillis(),
                // Timestamp
                cacheTimestamp = System.currentTimeMillis()
            )

            enrichedMetadataDao.upsertFromAutomaticEnrichment(metadata)
            Log.d(TAG, "Created enriched metadata for track $trackId (spotify: ${spotifyTrack.id})")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create enriched metadata for track $trackId", e)
            // Non-fatal - track is still imported, metadata can be enriched later
        }
    }

    private suspend fun <T> writeForSession(session: ImportSession, write: suspend () -> T): T =
        transactions.run {
            authManager.ensureImportSession(session)
            write().also { authManager.ensureImportSession(session) }
        }

    /**
     * Save cursor for future incremental polling.
     */
    private suspend fun saveCursor(
        session: ImportSession,
        expected: String?,
        timestamp: Long
    ): Boolean = try {
        writeForSession(session) {
            userPreferencesDao.saveSpotifyImportCursor(
                expected,
                session.cursorOwner,
                timestamp,
                System.currentTimeMillis()
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Failed to save import cursor", e)
        false
    }

    /**
     * Get saved cursor for incremental polling.
     * Returns the cursor as a Long timestamp for the Spotify API's 'after' parameter.
     */
    suspend fun getSavedCursor(): Long? = try {
        authManager.withImportSession { session ->
            SpotifyImportCursor.read(
                userPreferencesDao.getSync()?.spotifyImportCursor,
                session.cursorOwner
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Failed to get saved cursor", e)
        null
    }

    /**
     * Check if import is available (Spotify connected and has valid token).
     */
    fun isAvailable(): Boolean {
        // DISABLED: Spotify API requires allowlisted users (max 5) in development mode.
        // Use SpotifyJsonImportService for JSON data export imports instead.
        return authManager.isConnected()
    }
}
