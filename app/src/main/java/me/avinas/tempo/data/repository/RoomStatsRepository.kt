package me.avinas.tempo.data.repository

import android.util.Log
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.DeviceTimeZone
import me.avinas.tempo.data.local.dao.AlbumDao
import me.avinas.tempo.data.local.dao.ArtistAliasDao
import me.avinas.tempo.data.local.dao.ArtistDao
import me.avinas.tempo.data.local.dao.BingeDetectionEvent
import me.avinas.tempo.data.local.dao.EnrichedMetadataDao
import me.avinas.tempo.data.local.dao.HistoryItem
import me.avinas.tempo.data.local.dao.ListeningEventDao
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.dao.StatsDao
import me.avinas.tempo.data.local.dao.TrackDao
import me.avinas.tempo.data.local.dao.UserPreferencesDao
import me.avinas.tempo.data.local.dao.isLocalBackupArtwork
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.UserPreferences
import me.avinas.tempo.data.stats.AlbumDetails
import me.avinas.tempo.data.stats.ArtistDetails
import me.avinas.tempo.data.stats.ArtistLoyalty
import me.avinas.tempo.data.stats.AudioFeaturesStats
import me.avinas.tempo.data.stats.CombinedBasicStats
import me.avinas.tempo.data.stats.DailyListening
import me.avinas.tempo.data.stats.DayOfWeekDistribution
import me.avinas.tempo.data.stats.DiscoveryStats
import me.avinas.tempo.data.stats.EngagementOverview
import me.avinas.tempo.data.stats.EngagementStats
import me.avinas.tempo.data.stats.FirstListen
import me.avinas.tempo.data.stats.HourlyDistribution
import me.avinas.tempo.data.stats.HourlyEngagement
import me.avinas.tempo.data.stats.InsightCardData
import me.avinas.tempo.data.stats.ListeningOverview
import me.avinas.tempo.data.stats.ListeningSessionAggregator
import me.avinas.tempo.data.stats.ListeningStreak
import me.avinas.tempo.data.stats.MonthlyListening
import me.avinas.tempo.data.stats.MoodTrend
import me.avinas.tempo.data.stats.PaginatedResult
import me.avinas.tempo.data.stats.PeriodComparison
import me.avinas.tempo.data.stats.TagBasedMoodAnalyzer
import me.avinas.tempo.data.stats.TempoBucket
import me.avinas.tempo.data.stats.TimeRange
import me.avinas.tempo.data.stats.TopAlbum
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.data.stats.TopGenre
import me.avinas.tempo.data.stats.TopTrack
import me.avinas.tempo.data.stats.TrackCompletion
import me.avinas.tempo.data.stats.TrackDetails
import me.avinas.tempo.data.stats.TrackEngagement
import me.avinas.tempo.data.stats.TrackWithStats
import me.avinas.tempo.data.stats.YearOverYearComparison
import me.avinas.tempo.domain.insights.InsightGenerator

/**
 * Room-backed implementation of [StatsRepository] with in-memory LRU caching.
 * Serves listening statistics computed from local database tables.
 */
@Singleton
class RoomStatsRepository @Inject constructor(
    private val statsDao: StatsDao,
    private val listeningEventDao: ListeningEventDao,
    private val trackDao: TrackDao,
    private val artistDao: ArtistDao,
    private val insightGenerator: InsightGenerator,
    private val albumDao: AlbumDao,
    private val enrichedMetadataDao: EnrichedMetadataDao,
    private val spotifyEnrichmentService: me.avinas.tempo.data.enrichment.SpotifyEnrichmentService,
    private val iTunesEnrichmentService: me.avinas.tempo.data.enrichment.ITunesEnrichmentService,
    private val userPreferencesDao: UserPreferencesDao,
    private val artistAliasDao: ArtistAliasDao,
    private val applicationScope: CoroutineScope,
    private val scrobbleArchiveDao: ScrobbleArchiveDao,
    statsCacheStore: StatsCacheStore = StatsCacheStore()
) : StatsRepository {

    companion object {
        private const val TAG = "StatsRepository"
        private const val SESSION_PAGE_SIZE = 512
        private const val MAX_ARTIST_IMAGE_SEARCH_CACHE = 2_048
        private const val USER_PREFS_TTL_MS = 5_000L // memoize content-filter preference reads
    }

    private val cache = statsCacheStore.results
    private val artistRanking = CanonicalArtistRanking(artistDao, artistAliasDao)

    // Share one preference read among concurrent dashboard sections. Using the
    // same generation-safe cache prevents a slow old preference read from
    // repopulating the memo after a content-filter change.
    private val preferencesCache = StatsResultCache(maxEntries = 1, ttlMillis = USER_PREFS_TTL_MS)

    private suspend fun getCachedUserPrefs(): UserPreferences =
        preferencesCache.getOrCompute("content_filters") {
            userPreferencesDao.getSync() ?: UserPreferences()
        }

    // Session cache to prevent redundant API calls for artist images within the same session.
    // Keep this bounded so long sessions with many unique artists do not grow unbounded.
    private val artistImageSearchCache = linkedSetOf<String>()

    // Flow to notify UI of metadata updates (album art, etc.)
    private val metadataUpdateFlow =
        kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
            replay = 0,
            extraBufferCapacity = 1,
            onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
        )

    override fun observeMetadataUpdates(): kotlinx.coroutines.flow.Flow<Unit> =
        metadataUpdateFlow.asSharedFlow()

    /**
     * Call this when track metadata (album art, etc.) is updated by enrichment.
     * This will trigger UI refresh in components observing metadata updates.
     */
    override fun notifyMetadataUpdate() {
        metadataUpdateFlow.tryEmit(Unit)
        Log.d(TAG, "Metadata update emitted")
    }

    private suspend fun <T> getCached(
        key: String,
        history: StatsHistoryWindow = StatsHistoryWindow(),
        compute: suspend () -> T
    ): T {
        val zone = ZoneId.systemDefault()
        val calendarKey = "$key|calendar:${LocalDate.now(zone)}:${zone.id}"
        return withContext(Dispatchers.IO) { cache.getOrCompute(calendarKey, history, compute) }
    }

    override fun invalidateCache() {
        preferencesCache.invalidateAll()
        cache.invalidateAll()
    }

    override fun invalidateMetadataCache() {
        cache.invalidate { StatsCacheDependencies.affectedByMetadata(it, artworkOnly = false) }
    }

    private fun invalidateArtworkCache() {
        cache.invalidate { StatsCacheDependencies.affectedByMetadata(it, artworkOnly = true) }
    }

    override fun invalidateCache(timeRange: TimeRange) {
        cache.invalidate { key -> key.contains(timeRange.name) }
    }

    override fun clearArtistImageSearchCache() {
        synchronized(artistImageSearchCache) {
            artistImageSearchCache.clear()
        }
        Log.d(TAG, "Artist image search cache cleared")
    }

    override suspend fun clearArtistImagesForArtist(artistId: Long): Unit =
        withContext(Dispatchers.IO) {
            enrichedMetadataDao.clearArtistImagesForArtist(artistId)
            Log.d(TAG, "Cleared artist images from enriched metadata for artist ID: $artistId")
        }

    /**
     * Refresh artist image by directly searching for the specific artist via API.
     * This avoids the track-based enrichment problem where a featured artist would get
     * the track's primary artist's image instead of their own.
     */
    override suspend fun refreshArtistImageDirectly(artistId: Long): String? =
        withContext(Dispatchers.IO) {
            val artist = artistDao.getArtistById(artistId)
            if (artist == null) {
                Log.w(TAG, "refreshArtistImageDirectly: Artist not found for ID=$artistId")
                return@withContext null
            }
            val artistName = artist.name
            Log.d(
                TAG,
                "refreshArtistImageDirectly: Searching for image of '$artistName' (ID=$artistId)"
            )

            // Clear existing image and caches
            artistDao.updateImageUrl(artistId, null)
            synchronized(artistImageSearchCache) {
                artistImageSearchCache.remove(artistName.lowercase().trim())
            }

            // Try iTunes first (high quality, no auth required)
            // Use searchAndFetchSingleArtistImage: strict matching, no multi-artist splitting,
            // no track/album artwork fallback — only actual artist photos
            if (iTunesEnrichmentService.isAvailable()) {
                val fromITunes = iTunesEnrichmentService.searchAndFetchSingleArtistImage(artistName)
                if (!fromITunes.isNullOrBlank()) {
                    Log.d(
                        TAG,
                        "refreshArtistImageDirectly: Found image from iTunes for '$artistName'"
                    )
                    artistDao.updateImageUrl(artistId, fromITunes)
                    invalidateArtworkCache()
                    return@withContext fromITunes
                }
            }

            // Try Spotify
            if (spotifyEnrichmentService.isAvailable()) {
                val fromSpotify = spotifyEnrichmentService.searchAndFetchArtistImage(artistName)
                if (!fromSpotify.isNullOrBlank()) {
                    Log.d(
                        TAG,
                        "refreshArtistImageDirectly: Found image from Spotify for '$artistName'"
                    )
                    artistDao.updateImageUrl(artistId, fromSpotify)
                    invalidateArtworkCache()
                    return@withContext fromSpotify
                }
            }

            // Fallback: try enriched_metadata via track_artists junction (PRIMARY role only)
            val fromTrackArtists = statsDao.getArtistImageByArtistId(artistId)
            if (!fromTrackArtists.isNullOrBlank()) {
                Log.d(
                    TAG,
                    "refreshArtistImageDirectly: Found image from track_artists for '$artistName'"
                )
                artistDao.updateImageUrl(artistId, fromTrackArtists)
                invalidateArtworkCache()
                return@withContext fromTrackArtists
            }

            Log.w(
                TAG,
                "refreshArtistImageDirectly: No image found for '$artistName' (ID=$artistId)"
            )
            invalidateArtworkCache()
            null
        }

    /**
     * Call this when a new listening event is added to trigger smart invalidation.
     */
    fun onNewListeningEvent(timestamp: Long) {
        // Until typed dependency keys exist, a history mutation must also invalidate
        // unscoped details, comparisons and older imported events.
        invalidateCache()
        Log.d(TAG, "Cache invalidated for new event at $timestamp")
    }

    // Overview Stats

    override suspend fun getListeningTotals(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): CombinedBasicStats {
        val prefs = getCachedUserPrefs()
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        return listeningTotals(timeRange, startTime, endTime, withLeeway, prefs)
    }

    private suspend fun listeningTotals(
        timeRange: TimeRange,
        startTime: Long,
        endTime: Long,
        withLeeway: Boolean,
        prefs: UserPreferences
    ): CombinedBasicStats {
        val key =
            "totals_${timeRange.name}_$startTime" +
                "_pod${prefs.filterPodcasts}" +
                "_audio${prefs.filterAudiobooks}" +
                "_leeway$withLeeway"
        return getCached(key, StatsHistoryWindow(start = startTime)) {
            statsDao.getCombinedBasicStatsFiltered(
                startTime,
                endTime,
                prefs.filterPodcasts,
                prefs.filterAudiobooks
            )
        }
    }

    override suspend fun getListeningOverview(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): ListeningOverview = withOverviewFence(cache, timeRange.name) {
        val prefs = getCachedUserPrefs()
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key =
            "overview_${timeRange.name}_$startTime" +
                "_pod${prefs.filterPodcasts}" +
                "_audio${prefs.filterAudiobooks}" +
                "_leeway$withLeeway"
        // Cache the independent session summary, not a second copy of totals.
        // Composing the overview cannot extend the totals' own expiry.
        val sessions = getCached(key, StatsHistoryWindow(start = startTime)) {
            computeListeningSessions(startTime, endTime, prefs)
        }
        val totals = listeningTotals(timeRange, startTime, endTime, withLeeway, prefs)
        ListeningOverview(
            totalListeningTimeMs = totals.totalTimeMs,
            totalPlayCount = totals.playCount,
            uniqueTracksCount = totals.uniqueTracks,
            uniqueArtistsCount = totals.uniqueArtists,
            uniqueAlbumsCount = totals.uniqueAlbums,
            averageSessionDurationMs = sessions.averageListeningMs,
            longestSessionMs = sessions.longestListeningMs,
            timeRange = timeRange
        )
    }

    override suspend fun getInsights(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): List<InsightCardData> {
        val prefs = getCachedUserPrefs()
        val key =
            "insights_${timeRange.name}" +
                "_pod${if (prefs.filterPodcasts) 1 else 0}" +
                "_audio${if (prefs.filterAudiobooks) 1 else 0}" +
                "_leeway${if (withLeeway) 1 else 0}"
        return try {
            getCached(key) {
                val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
                val moodStats = calculateMoodAggregates(statsDao, startTime, endTime)

                val bingeSessions = statsDao.getBingeListeningSessions(startTime, endTime)
                val discoveryTrends = statsDao.getNewArtistDiscoveryTrend(startTime, endTime)
                val hourlyDistribution = statsDao.getHourlyDistribution(startTime, endTime)
                val dayOfWeekDistribution = statsDao.getDayOfWeekDistribution(startTime, endTime)

                // Feed metrics
                // The composite owns its freshness. Do not extend the TTL
                // of previously cached inputs, and use the same period bounds.
                val listeningStreak = computeListeningStreak()
                val topGenres = computeTopGenres(startTime, endTime, 1)
                val engagementStats = computeEngagementStats(startTime, endTime)

                insightGenerator.generateInsights(
                    moodStats = moodStats,
                    bingeSessions = bingeSessions,
                    discoveryTrends = discoveryTrends,
                    hourlyDistribution = hourlyDistribution,
                    dayOfWeekDistribution = dayOfWeekDistribution,
                    listeningStreak = listeningStreak,
                    topGenres = topGenres,
                    engagementStats = engagementStats,
                    timeRange = timeRange
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            // Return a recoverable empty UI result, but never retain it as a
            // successful cache entry.
            Log.w(TAG, "Unable to calculate listening insights", e)
            emptyList()
        }
    }

    @OptIn(FlowPreview::class)
    private val listeningStatsChanges by lazy {
        val historyChanges = merge(
            listeningEventDao.observeListeningEventWrites().map { Unit },
            scrobbleArchiveDao.observeArchiveWrites().map { Unit }
        )
            // Retire cache entries when the write is observed, even if a
            // sustained import keeps postponing the debounced UI notification.
            // Room exposes table invalidation, not the timestamps of old/new rows.
            .onEach { cache.invalidateAll() }
            .debounce(120)
        val filterChanges = userPreferencesDao.preferences()
            .map { (it?.filterPodcasts ?: true) to (it?.filterAudiobooks ?: true) }
            .distinctUntilChanged()
            .onEach {
                preferencesCache.invalidateAll()
                cache.invalidate(StatsCacheDependencies::affectedByContentFilter)
            }
            .map { Unit }

        merge(historyChanges, filterChanges)
            .retryWhen { failure, attempt ->
                if (failure !is Exception ||
                    failure is CancellationException
                ) {
                    return@retryWhen false
                }
                Log.w(TAG, "Could not observe listening stats changes", failure)
                invalidateCache()
                if (attempt == 0L) emit(Unit)
                delay(1_000L shl attempt.coerceAtMost(5).toInt())
                true
            }
            .shareIn(applicationScope, SharingStarted.Lazily, replay = 1)
    }

    override fun observeListeningStatsChanges(): Flow<Unit> = listeningStatsChanges

    private suspend fun computeListeningSessions(
        startTime: Long,
        endTime: Long,
        prefs: UserPreferences
    ): ListeningSessionAggregator.Summary {
        val filterPodcasts = prefs.filterPodcasts
        val filterAudiobooks = prefs.filterAudiobooks
        val accumulator = ListeningSessionAggregator.Accumulator()
        var afterTimestamp = startTime
        var afterId = Long.MIN_VALUE
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = listeningEventDao.getSessionPointPage(
                afterTimestamp,
                afterId,
                endTime,
                filterPodcasts,
                filterAudiobooks,
                SESSION_PAGE_SIZE
            )
            accumulator.addPage(page)
            if (page.size < SESSION_PAGE_SIZE) break
            afterTimestamp = page.last().timestamp
            afterId = page.last().id
        }
        return accumulator.summary()
    }

    // Top Charts

    override suspend fun getTopTracks(
        timeRange: TimeRange,
        sortBy: SortBy,
        page: Int,
        pageSize: Int,
        withLeeway: Boolean
    ): PaginatedResult<TopTrack> {
        // Get user content filtering preferences for cache key
        val prefs = getCachedUserPrefs()
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key =
            "top_tracks_${timeRange.name}_${startTime}_${sortBy.name}_${page}_$pageSize" +
                "_pod${if (prefs.filterPodcasts) 1 else 0}" +
                "_audio${if (prefs.filterAudiobooks) 1 else 0}" +
                "_leeway${if (withLeeway) 1 else 0}"
        return getCached(key, StatsHistoryWindow(start = startTime)) {
            computeTopTracks(
                startTime,
                endTime,
                sortBy,
                page,
                pageSize,
                prefs.filterPodcasts,
                prefs.filterAudiobooks
            )
        }
    }

    private suspend fun computeTopTracks(
        startTime: Long,
        endTime: Long,
        sortBy: SortBy,
        page: Int,
        pageSize: Int,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean
    ): PaginatedResult<TopTrack> {
        val offset = page * pageSize

        val items = when (sortBy) {
            SortBy.PLAY_COUNT -> statsDao.getTopTracksByPlayCountFiltered(
                startTime,
                endTime,
                filterPodcasts,
                filterAudiobooks,
                pageSize,
                offset
            )

            SortBy.TOTAL_TIME -> statsDao.getTopTracksByTimeFiltered(
                startTime,
                endTime,
                filterPodcasts,
                filterAudiobooks,
                pageSize,
                offset
            )

            SortBy.COMBINED_SCORE -> statsDao.getTopTracksByCombinedScoreFiltered(
                startTime,
                endTime,
                filterPodcasts,
                filterAudiobooks,
                pageSize,
                offset
            )
        }

        val totalCount = statsDao.getUniqueTracksPlayedCountFiltered(
            startTime,
            endTime,
            filterPodcasts,
            filterAudiobooks
        )

        return PaginatedResult(
            items = items,
            totalCount = totalCount,
            page = page,
            pageSize = pageSize,
            hasMore = (page + 1) * pageSize < totalCount
        )
    }

    override suspend fun getTopArtists(
        timeRange: TimeRange,
        sortBy: SortBy,
        page: Int,
        pageSize: Int,
        withLeeway: Boolean
    ): PaginatedResult<TopArtist> {
        require(page >= 0 && pageSize > 0)
        val ranked = rankedArtists(timeRange, sortBy, withLeeway)
        val offset = (page.toLong() * pageSize).coerceAtMost(ranked.size.toLong()).toInt()
        val end = (offset.toLong() + pageSize).coerceAtMost(ranked.size.toLong()).toInt()
        val items = withContext(Dispatchers.IO) {
            enrichTopArtistsWithMetadata(ranked.subList(offset, end))
        }
        return PaginatedResult(
            items = items,
            totalCount = ranked.size,
            page = page,
            pageSize = pageSize,
            hasMore = offset.toLong() + items.size < ranked.size
        )
    }

    /** Share one complete canonical ranking across pagination and search. */
    private suspend fun rankedArtists(
        timeRange: TimeRange,
        sortBy: SortBy,
        withLeeway: Boolean
    ): List<TopArtist> {
        val prefs = getCachedUserPrefs()
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        // The live end bound is the current instant, so including it would defeat cache reuse.
        // History invalidation and TTL control freshness, just like the other ranking queries.
        val key =
            "artist_ranking_${timeRange.name}_$startTime" +
                "_pod${prefs.filterPodcasts}" +
                "_audio${prefs.filterAudiobooks}" +
                "_leeway$withLeeway"
        val snapshot = getCached(key, StatsHistoryWindow(start = startTime)) {
            // SQLite LIMIT -1 means no row cap. These are grouped artist strings,
            // not individual listening events. Derived orders share this TTL.
            val raw = statsDao.getAllArtistStatsRawFiltered(
                startTime,
                endTime,
                prefs.filterPodcasts,
                prefs.filterAudiobooks,
                -1
            )
            ArtistRankingSnapshot(artistRanking.aggregate(raw), artistRanking::sort)
        }
        return withContext(Dispatchers.IO) { snapshot.ranked(sortBy) }
    }

    private suspend fun enrichTopArtistsWithMetadata(artists: List<TopArtist>): List<TopArtist> =
        coroutineScope {
            // Fetch only the visible page's current artist entities. The complete
            // cached ranking deliberately contains no artwork, so image-only writes
            // can leave the expensive numerical ranking intact.
            val currentArtists = artists.mapNotNull { it.artistId }.distinct()
                .chunked(400).flatMap { artistDao.getArtistsByIds(it) }.associateBy { it.id }
            val permits = kotlinx.coroutines.sync.Semaphore(4)
            artists.map { artist ->
                async {
                    permits.acquire()
                    try {
                        val imageUrl =
                            artist.artistId?.let {
                                currentArtists[it]?.imageUrl
                            }?.takeIf { it.isNotBlank() }
                                ?: getArtistImageUrlWithFallback(artist.artist, dbOnly = true)
                        val artistId = artist.artistId ?: run {
                            val normalizedName =
                                me.avinas.tempo.data.local.entities.Artist.normalizeName(
                                    artist.artist
                                )
                            val alias = artistAliasDao.findAlias(normalizedName)
                            if (alias != null) {
                                artistDao.getArtistById(alias.targetArtistId)?.id
                            } else {
                                artistDao.getArtistByNormalizedName(normalizedName)?.id
                                    ?: artistDao.getArtistByName(artist.artist)?.id
                            }
                        }
                        val currentArtist = artistId?.let {
                            currentArtists[it]
                                ?: artistDao.getArtistById(it)
                        }
                        val country = resolveArtistCountry(currentArtist, artist.country) {
                            statsDao.getArtistCountry(artist.artist)
                        }
                        artist.copy(
                            artistId = artistId,
                            imageUrl = imageUrl,
                            country = country,
                            // Carried through construction: rank is
                            // a val, so it cannot be written after
                            // the fact (see StatsModels.TopTrack.rank for why).
                            rank = artist.rank
                        )
                    } finally {
                        permits.release()
                    }
                }
            }.awaitAll()
        }

    /**
     * Get artist image URL with fallback.
     *
     * For multi-artist tracks, enriched_metadata stores the TRACK's Spotify-matched primary
     * artist's image, which may differ from the artist we're looking for: a KARMA track on
     * Spotify might have KR$NA as the first artist, so enriched_metadata stores KR$NA's image
     * even though locally KARMA is marked as PRIMARY. An enriched image is therefore only used
     * when the Spotify artist ID matches this artist (priority 1); otherwise the image comes
     * from the APIs searched by this artist's own name.
     *
     * Priority order:
     * 0. Artists table image_url (directly assigned to this specific artist - most reliable)
     * 1. Verified enriched_metadata (Spotify artist ID must match this artist's Spotify ID)
     * 2. iTunes API search (high quality, no auth required, searches by this artist's name)
     * 3. Spotify API search (searches by this artist's name, saves to DB)
     */
    private suspend fun getArtistImageUrlWithFallback(
        artistName: String,
        dbOnly: Boolean = false
    ): String? {
        // Resolve alias first if it exists
        val normalizedName = me.avinas.tempo.data.local.entities.Artist.normalizeName(artistName)
        val alias = artistAliasDao.findAlias(normalizedName)
        val artistEntity = if (alias != null) {
            artistDao.getArtistById(alias.targetArtistId)
        } else {
            artistDao.getArtistByNormalizedName(normalizedName)
                ?: artistDao.getArtistByName(artistName)
        }

        if (artistEntity != null) {
            // 0a. Check artist entity's own image_url first (most reliable)
            if (!artistEntity.imageUrl.isNullOrBlank()) {
                Log.d(TAG, "Found artist image from artist entity: ${artistEntity.name}")
                return artistEntity.imageUrl
            }

            // 0b. Try verified enriched_metadata (checks Spotify artist ID matches)
            // This prevents returning another artist's image from a collab track
            val fromVerifiedEnriched = statsDao.getArtistImageByArtistId(artistEntity.id)
            if (!fromVerifiedEnriched.isNullOrBlank()) {
                Log.d(
                    TAG,
                    "Found verified artist image via track_artists junction: ${artistEntity.name}"
                )
                persistImageToArtistTable(artistEntity.name, fromVerifiedEnriched)
                return fromVerifiedEnriched
            }
        }

        val resolvedArtistName = artistEntity?.name ?: artistName

        // DB-only mode: skip network API calls entirely (used on Spotlight critical path)
        if (dbOnly) {
            Log.d(TAG, "DB-only mode: no image in DB for '$resolvedArtistName', skipping API calls")
            return null
        }

        // Check session cache - if we already searched for this artist in this session,
        // skip API calls
        val cacheKey = resolvedArtistName.lowercase().trim()
        synchronized(artistImageSearchCache) {
            if (cacheKey in artistImageSearchCache) {
                Log.d(
                    TAG,
                    "Already searched for '$resolvedArtistName' this session, skipping API calls"
                )
                return null
            }
            if (artistImageSearchCache.size >= MAX_ARTIST_IMAGE_SEARCH_CACHE) {
                val iterator = artistImageSearchCache.iterator()
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
            artistImageSearchCache.add(cacheKey)
        }

        val fromFallbackApis = coroutineScope {
            val iTunesDeferred = if (iTunesEnrichmentService.isAvailable()) {
                async {
                    Log.d(TAG, "Fetching artist image from iTunes for: $resolvedArtistName")
                    iTunesEnrichmentService.searchAndFetchArtistImage(resolvedArtistName)
                }
            } else {
                null
            }

            val spotifyDeferred = if (spotifyEnrichmentService.isAvailable()) {
                async {
                    Log.d(
                        TAG,
                        "Fetching artist image from Spotify API for: $resolvedArtistName " +
                            "(will save to DB)"
                    )
                    spotifyEnrichmentService.searchAndFetchArtistImage(resolvedArtistName)
                }
            } else {
                null
            }

            val fromITunes = iTunesDeferred?.await()
            val fromSpotify = spotifyDeferred?.await()
            fromITunes.takeUnless { it.isNullOrBlank() }
                ?: fromSpotify.takeUnless { it.isNullOrBlank() }
        }

        if (!fromFallbackApis.isNullOrBlank()) {
            Log.d(TAG, "Found and cached artist image from fallback API: $resolvedArtistName")
            persistImageToArtistTable(resolvedArtistName, fromFallbackApis)
            return fromFallbackApis
        }

        Log.d(TAG, "No artist image found for: $artistName")
        return null
    }

    /** Caches resolved artist image URL to the artists table. */
    private suspend fun persistImageToArtistTable(artistName: String, imageUrl: String) {
        try {
            val normalizedName = Artist.normalizeName(artistName)
            val alias = artistAliasDao.findAlias(normalizedName)
            val existingArtist = if (alias != null) {
                artistDao.getArtistById(alias.targetArtistId)
            } else {
                artistDao.getArtistByName(artistName)
                    ?: artistDao.getArtistByNormalizedName(normalizedName)
            }
            if (existingArtist != null && existingArtist.imageUrl.isNullOrBlank()) {
                artistDao.updateImageUrl(existingArtist.id, imageUrl)
                Log.d(
                    TAG,
                    "Persisted image to artists table for: ${existingArtist.name} " +
                        "(resolved from $artistName)"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist artist image to DB for: $artistName", e)
        }
    }

    override suspend fun getTopAlbums(
        timeRange: TimeRange,
        sortBy: SortBy,
        page: Int,
        pageSize: Int,
        withLeeway: Boolean
    ): PaginatedResult<TopAlbum> {
        // Get user content filtering preferences
        val prefs = getCachedUserPrefs()
        val filterPodcasts = prefs.filterPodcasts
        val filterAudiobooks = prefs.filterAudiobooks
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key =
            "top_albums_${timeRange.name}_${startTime}_${sortBy.name}_${page}_$pageSize" +
                "_pod${if (filterPodcasts) 1 else 0}" +
                "_audio${if (filterAudiobooks) 1 else 0}" +
                "_leeway${if (withLeeway) 1 else 0}"
        return getCached(key, StatsHistoryWindow(start = startTime)) {
            val offset = page * pageSize

            val items = when (sortBy) {
                SortBy.PLAY_COUNT -> statsDao.getTopAlbumsByPlayCountFiltered(
                    startTime,
                    endTime,
                    filterPodcasts,
                    filterAudiobooks,
                    pageSize,
                    offset
                )

                SortBy.TOTAL_TIME -> statsDao.getTopAlbumsByTimeFiltered(
                    startTime,
                    endTime,
                    filterPodcasts,
                    filterAudiobooks,
                    pageSize,
                    offset
                )

                SortBy.COMBINED_SCORE -> statsDao.getTopAlbumsByCombinedScoreFiltered(
                    startTime,
                    endTime,
                    filterPodcasts,
                    filterAudiobooks,
                    pageSize,
                    offset
                )
            }
            val totalCount = statsDao.getUniqueAlbumsCountFiltered(
                startTime,
                endTime,
                filterPodcasts,
                filterAudiobooks
            )

            PaginatedResult(
                items = items,
                totalCount = totalCount,
                page = page,
                pageSize = pageSize,
                hasMore = (page + 1) * pageSize < totalCount
            )
        }
    }

    override suspend fun getTopGenres(
        timeRange: TimeRange,
        limit: Int,
        withLeeway: Boolean
    ): List<TopGenre> {
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key = "top_genres_${timeRange.name}_${startTime}_${limit}_leeway$withLeeway"
        return getCached(key, StatsHistoryWindow(start = startTime)) {
            computeTopGenres(startTime, endTime, limit)
        }
    }

    private suspend fun computeTopGenres(
        startTime: Long,
        endTime: Long,
        limit: Int
    ): List<TopGenre> {
        // Get raw genre data (from both genres and tags fields in enriched_metadata)
        val rawGenres = statsDao.getTopGenresRaw(startTime, endTime, limit * 3)

        Log.d(TAG, "Raw genres query returned ${rawGenres.size} entries for $startTime..$endTime")

        // Parse and aggregate genres (both genres and tags are stored as |||-delimited strings)
        val genreMap = mutableMapOf<String, GenreAccumulator>()

        for (raw in rawGenres) {
            // Parse the genre string - format is "pop|||rock|||indie" (|||-delimited)
            val genres = raw.genre.split("|||").filter { it.isNotBlank() }
            if (genres.isEmpty()) {
                Log.d(TAG, "Skipping empty genre entry: '${raw.genre}'")
                continue
            }

            for (genre in genres) {
                val normalized = genre.trim().lowercase().replaceFirstChar { it.uppercase() }
                val acc = genreMap.getOrPut(normalized) { GenreAccumulator() }
                acc.playCount += raw.playCount
                acc.totalTimeMs += raw.totalTimeMs
                acc.uniqueArtists.add(raw.genre) // Using original as proxy for artist
            }
        }

        val result = genreMap.entries
            .map { (genre, acc) ->
                TopGenre(genre, acc.playCount, acc.totalTimeMs, acc.uniqueArtists.size)
            }
            .sortedByDescending { it.playCount }
            .take(limit)

        Log.d(
            TAG,
            "Processed genres: ${result.size} unique genres, top: ${
                result.take(3).map {
                    it.genre
                }
            }"
        )

        return result
    }

    private class GenreAccumulator {
        var playCount: Int = 0
        var totalTimeMs: Long = 0
        val uniqueArtists: MutableSet<String> = mutableSetOf()
    }

    // Ranking Search

    /**
     * Search the track ranking. The DAO computes the full ranking once (CTE) and
     * returns only matching rows with their global rank, so at most [limit] rows
     * cross into Kotlin. Results are cached like other top-chart queries.
     */
    override suspend fun searchTopTracks(
        timeRange: TimeRange,
        sortBy: SortBy,
        query: String,
        limit: Int,
        withLeeway: Boolean
    ): List<TopTrack> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val prefs = getCachedUserPrefs()
        val key =
            "search_tracks_${timeRange.name}_${sortBy.name}_${
                StatsCacheKeyParts.rankingSearch(
                    trimmed
                )
            }_$limit" +
                "_pod${if (prefs.filterPodcasts) 1 else 0}" +
                "_audio${if (prefs.filterAudiobooks) 1 else 0}" +
                "_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            val startTime = timeRange.getStartTimestamp(withLeeway = withLeeway)
            val endTime = timeRange.getEndTimestamp(withLeeway = withLeeway)
            val rows = when (sortBy) {
                SortBy.PLAY_COUNT -> statsDao.searchTopTracksByPlayCount(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )

                SortBy.TOTAL_TIME -> statsDao.searchTopTracksByTime(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )

                SortBy.COMBINED_SCORE -> statsDao.searchTopTracksByCombinedScore(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )
            }
            // Rows arrive ordered by global rank; carry the SQL-computed rank onto the item
            // Rank is carried through copy(), not mutated in place: the item is @Immutable, so an
            // in-place `rank =` write could never invalidate a reader already holding it.
            rows.map { it.item.copy(rank = it.globalRank) }
        }
    }

    /** Search the same complete canonical ranking used for pagination. */
    override suspend fun searchTopArtists(
        timeRange: TimeRange,
        sortBy: SortBy,
        query: String,
        limit: Int,
        withLeeway: Boolean
    ): List<TopArtist> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || limit <= 0) return emptyList()
        val matches = rankedArtists(timeRange, sortBy, withLeeway)
            .asSequence()
            .filter { it.artist.contains(trimmed, ignoreCase = true) }
            .take(limit)
            .toList()
        return withContext(Dispatchers.IO) { enrichTopArtistsWithMetadata(matches) }
    }

    /**
     * Search the album ranking. The DAO computes the full ranking once (CTE) and
     * returns only matching rows with their global rank.
     */
    override suspend fun searchTopAlbums(
        timeRange: TimeRange,
        sortBy: SortBy,
        query: String,
        limit: Int,
        withLeeway: Boolean
    ): List<TopAlbum> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val prefs = getCachedUserPrefs()
        val key =
            "search_albums_${timeRange.name}_${sortBy.name}_${
                StatsCacheKeyParts.rankingSearch(
                    trimmed
                )
            }_$limit" +
                "_pod${if (prefs.filterPodcasts) 1 else 0}" +
                "_audio${if (prefs.filterAudiobooks) 1 else 0}" +
                "_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            val startTime = timeRange.getStartTimestamp(withLeeway = withLeeway)
            val endTime = timeRange.getEndTimestamp(withLeeway = withLeeway)
            val rows = when (sortBy) {
                SortBy.PLAY_COUNT -> statsDao.searchTopAlbumsByPlayCount(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )

                SortBy.TOTAL_TIME -> statsDao.searchTopAlbumsByTime(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )

                SortBy.COMBINED_SCORE -> statsDao.searchTopAlbumsByCombinedScore(
                    startTime,
                    endTime,
                    prefs.filterPodcasts,
                    prefs.filterAudiobooks,
                    trimmed,
                    limit
                )
            }
            // Rows arrive ordered by global rank; carry the SQL-computed rank onto the item
            // Rank is carried through copy(), not mutated in place: the item is @Immutable, so an
            // in-place `rank =` write could never invalidate a reader already holding it.
            rows.map { it.item.copy(rank = it.globalRank) }
        }
    }

    // Temporal Analysis

    override suspend fun getHourlyDistribution(timeRange: TimeRange): List<HourlyDistribution> {
        val key = "hourly_dist_${timeRange.name}"
        return getCached(key) {
            val startTime = timeRange.getStartTimestamp()
            val endTime = timeRange.getEndTimestamp()

            val result = statsDao.getHourlyDistribution(startTime, endTime)

            // Fill in missing hours with zero values
            val hourMap = result.associateBy { it.hour }
            (0..23).map { hour ->
                hourMap[hour] ?: HourlyDistribution(hour, 0, 0)
            }
        }
    }

    override suspend fun getDayOfWeekDistribution(
        timeRange: TimeRange
    ): List<DayOfWeekDistribution> {
        val key = "dow_dist_${timeRange.name}"
        return getCached(key) {
            val startTime = timeRange.getStartTimestamp()
            val endTime = timeRange.getEndTimestamp()

            val result = statsDao.getDayOfWeekDistribution(startTime, endTime)

            // Fill in missing days with zero values
            val dayMap = result.associateBy { it.dayOfWeek }
            (1..7).map { day ->
                dayMap[day] ?: DayOfWeekDistribution(day, 0, 0)
            }
        }
    }

    override suspend fun getDailyListening(
        timeRange: TimeRange,
        limit: Int,
        withLeeway: Boolean
    ): List<DailyListening> {
        val preferences = getCachedUserPrefs()
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key =
            "daily_${timeRange.name}_${startTime}_$limit" +
                "_pod${preferences.filterPodcasts}" +
                "_audio${preferences.filterAudiobooks}" +
                "_leeway$withLeeway"
        return getCached(key, StatsHistoryWindow(start = startTime)) {
            statsDao.getDailyListening(
                startTime,
                endTime,
                limit,
                preferences.filterPodcasts,
                preferences.filterAudiobooks
            )
        }
    }

    override suspend fun getActiveDaysCount(timeRange: TimeRange, withLeeway: Boolean): Int {
        val key = "active_days_${timeRange.name}_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            statsDao.getActiveDaysCount(
                timeRange.getStartTimestamp(withLeeway = withLeeway),
                timeRange.getEndTimestamp(withLeeway = withLeeway)
            )
        }
    }

    override suspend fun getPeakDayListeningMs(timeRange: TimeRange, withLeeway: Boolean): Long {
        val key = "peak_day_${timeRange.name}_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            statsDao.getPeakDayListeningMs(
                timeRange.getStartTimestamp(withLeeway = withLeeway),
                timeRange.getEndTimestamp(withLeeway = withLeeway)
            ) ?: 0L
        }
    }

    override suspend fun getMonthlyListening(timeRange: TimeRange): List<MonthlyListening> {
        val key = "monthly_${timeRange.name}"
        return getCached(key) {
            statsDao.getMonthlyListening(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp()
            )
        }
    }

    override suspend fun getListeningStreak(): ListeningStreak {
        val key = "streak"
        return getCached(key) {
            computeListeningStreak()
        }
    }

    private suspend fun computeListeningStreak(): ListeningStreak {
        val dates = statsDao.getAllListeningDates()

        if (dates.isEmpty()) {
            return ListeningStreak(0, 0, null, null, null, 0)
        }

        val formatter = DateTimeFormatter.ISO_LOCAL_DATE
        val parsedDates = dates.mapNotNull {
            try {
                LocalDate.parse(it, formatter)
            } catch (e: Exception) {
                null
            }
        }.sorted()

        if (parsedDates.isEmpty()) {
            return ListeningStreak(0, 0, null, null, null, 0)
        }

        // Calculate current streak. Days come back bucketed in the zone each play was recorded in,
        // so the streak is counted from "today" in the most recent play's zone rather than the
        // phone's date -- see GamificationEngine.calculateStreak for why that matters in transit.
        val today = DeviceTimeZone.todayIn(statsDao.getLatestListeningOffsetMinutes())
        var currentStreak = 0
        var currentStreakStart: LocalDate? = null
        var checkDate = today

        for (i in parsedDates.indices.reversed()) {
            val date = parsedDates[i]
            val daysDiff = ChronoUnit.DAYS.between(date, checkDate)

            if (daysDiff == 0L || daysDiff == 1L) {
                currentStreak++
                currentStreakStart = date
                checkDate = date
            } else if (daysDiff > 1) {
                break
            }
        }

        // Calculate longest streak
        var longestStreak = 0
        var longestStreakStart: LocalDate? = null
        var longestStreakEnd: LocalDate? = null
        var tempStreak = 1
        var tempStart = parsedDates.first()

        for (i in 1 until parsedDates.size) {
            val daysDiff = ChronoUnit.DAYS.between(parsedDates[i - 1], parsedDates[i])

            if (daysDiff == 1L) {
                tempStreak++
            } else {
                if (tempStreak > longestStreak) {
                    longestStreak = tempStreak
                    longestStreakStart = tempStart
                    longestStreakEnd = parsedDates[i - 1]
                }
                tempStreak = 1
                tempStart = parsedDates[i]
            }
        }

        // Check final streak
        if (tempStreak > longestStreak) {
            longestStreak = tempStreak
            longestStreakStart = tempStart
            longestStreakEnd = parsedDates.last()
        }

        return ListeningStreak(
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            currentStreakStartDate = currentStreakStart?.toString(),
            longestStreakStartDate = longestStreakStart?.toString(),
            longestStreakEndDate = longestStreakEnd?.toString(),
            totalActiveDays = parsedDates.size
        )
    }

    override suspend fun getMostActiveHour(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): HourlyDistribution? {
        val key = "most_active_hour_${timeRange.name}_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            statsDao.getMostActiveHour(
                timeRange.getStartTimestamp(withLeeway = withLeeway),
                timeRange.getEndTimestamp(withLeeway = withLeeway)
            )
        }
    }

    override suspend fun getMostActiveDay(timeRange: TimeRange): DayOfWeekDistribution? {
        val key = "most_active_day_${timeRange.name}"
        return getCached(key) {
            statsDao.getMostActiveDay(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp()
            )
        }
    }

    // Discovery Metrics

    override suspend fun getDiscoveryStats(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): DiscoveryStats {
        val (startTime, endTime) = getTimeRangeBounds(timeRange, withLeeway)
        val key = "discovery_${timeRange.name}_${startTime}_leeway$withLeeway"
        return getCached(key) {
            computeDiscoveryStats(startTime, endTime)
        }
    }

    private suspend fun computeDiscoveryStats(startTime: Long, endTime: Long): DiscoveryStats {
        val newArtists = statsDao.getNewArtistsCount(startTime, endTime)
        val newTracks = statsDao.getNewTracksCount(startTime, endTime)
        val repeatTracks = statsDao.getRepeatTracksCount(startTime, endTime)
        val totalPlays = statsDao.getTotalPlayCount(startTime, endTime)

        val newVsRepeatRatio = if (totalPlays > 0) {
            newTracks.toDouble() / totalPlays
        } else {
            0.0
        }

        val varietyScore = computeVarietyScore(startTime, endTime)

        // Get top new artist
        val topArtists = statsDao.getTopArtistsByPlayCount(startTime, endTime, 1, 0)

        return DiscoveryStats(
            newArtistsCount = newArtists,
            newTracksCount = newTracks,
            repeatListensCount = repeatTracks,
            newVsRepeatRatio = newVsRepeatRatio,
            varietyScore = varietyScore,
            topNewArtist = topArtists.firstOrNull()?.artist,
            topNewTrack = null // Would need additional query
        )
    }

    override suspend fun getArtistLoyalty(
        timeRange: TimeRange,
        minPlays: Int,
        limit: Int
    ): List<ArtistLoyalty> {
        val key = "loyalty_${timeRange.name}_${minPlays}_$limit"
        return getCached(key) {
            statsDao.getArtistLoyalty(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp(),
                minPlays,
                limit
            )
        }
    }

    override suspend fun getArtistFirstListens(): List<FirstListen> {
        val key = "first_listens"
        return getCached(key) {
            statsDao.getArtistFirstListens()
        }
    }

    override suspend fun getVarietyScore(timeRange: TimeRange): Double {
        val key = "variety_${timeRange.name}"
        return getCached(key) {
            computeVarietyScore(timeRange.getStartTimestamp(), timeRange.getEndTimestamp())
        }
    }

    /**
     * Calculate Shannon entropy as a measure of genre diversity.
     * Higher values indicate more diverse listening habits.
     */
    private suspend fun computeVarietyScore(startTime: Long, endTime: Long): Double {
        val topArtists = statsDao.getTopArtistsByPlayCount(
            startTime,
            endTime,
            100,
            0
        )

        if (topArtists.isEmpty()) return 0.0

        val totalPlays = topArtists.sumOf { it.playCount }
        if (totalPlays == 0) return 0.0

        // Calculate Shannon entropy
        var entropy = 0.0
        for (artist in topArtists) {
            val probability = artist.playCount.toDouble() / totalPlays
            if (probability > 0) {
                entropy -= probability * ln(probability)
            }
        }

        // Normalize to 0-100 scale (max entropy = ln(n))
        val maxEntropy = ln(topArtists.size.toDouble())
        return if (maxEntropy > 0) (entropy / maxEntropy) * 100 else 0.0
    }

    // Engagement Metrics

    override suspend fun getEngagementStats(timeRange: TimeRange): EngagementStats {
        val key = "engagement_${timeRange.name}"
        return getCached(key) {
            computeEngagementStats(timeRange.getStartTimestamp(), timeRange.getEndTimestamp())
        }
    }

    private suspend fun computeEngagementStats(startTime: Long, endTime: Long): EngagementStats {
        val avgCompletion = statsDao.getAverageCompletionRate(startTime, endTime) ?: 0.0
        val fullListens = statsDao.getFullListensCount(startTime, endTime)
        val skips = statsDao.getSkipsCount(startTime, endTime)
        val totalPlays = statsDao.getTotalPlayCount(startTime, endTime)

        val partialListens = totalPlays - fullListens - skips
        val skipRate = if (totalPlays > 0) skips.toDouble() / totalPlays else 0.0

        // Detect binge sessions
        val events = statsDao.getEventsForBingeDetection(startTime, endTime)
        val bingeResult = detectBingeSessions(events)

        return EngagementStats(
            averageCompletionRate = avgCompletion,
            fullListensCount = fullListens,
            partialListensCount = partialListens,
            skipsCount = skips,
            skipRate = skipRate,
            bingeSessions = bingeResult.bingeCount,
            longestBingeArtist = bingeResult.longestBingeArtist,
            longestBingeCount = bingeResult.longestBingeLength
        )
    }

    private data class BingeResult(
        val bingeCount: Int,
        val longestBingeArtist: String?,
        val longestBingeLength: Int
    )

    /**
     * Detect binge sessions (same artist 3+ times consecutively).
     */
    private fun detectBingeSessions(events: List<BingeDetectionEvent>): BingeResult {
        if (events.size < 3) return BingeResult(0, null, 0)

        var bingeCount = 0
        var currentArtist = ""
        var currentStreak = 0
        var longestBingeArtist: String? = null
        var longestBingeLength = 0

        for (event in events) {
            if (event.artist == currentArtist) {
                currentStreak++
            } else {
                if (currentStreak >= 3) {
                    bingeCount++
                    if (currentStreak > longestBingeLength) {
                        longestBingeLength = currentStreak
                        longestBingeArtist = currentArtist
                    }
                }
                currentArtist = event.artist
                currentStreak = 1
            }
        }

        // Check final streak
        if (currentStreak >= 3) {
            bingeCount++
            if (currentStreak > longestBingeLength) {
                longestBingeLength = currentStreak
                longestBingeArtist = currentArtist
            }
        }

        return BingeResult(bingeCount, longestBingeArtist, longestBingeLength)
    }

    override suspend fun getTrackCompletionStats(
        timeRange: TimeRange,
        minPlays: Int,
        limit: Int
    ): List<TrackCompletion> {
        val key = "completion_${timeRange.name}_${minPlays}_$limit"
        return getCached(key) {
            statsDao.getTrackCompletionStats(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp(),
                minPlays,
                limit
            )
        }
    }

    override suspend fun getMostSkippedTracks(
        timeRange: TimeRange,
        limit: Int
    ): List<TrackCompletion> {
        val key = "skipped_${timeRange.name}_$limit"
        return getCached(key) {
            statsDao.getMostSkippedTracks(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp(),
                limit
            )
        }
    }

    /**
     * Get track engagement using optimized single query.
     * Uses indexed columns (was_skipped, is_replay, pause_count) for efficiency.
     * This avoids loading all events into memory and computing metrics manually.
     */
    override suspend fun getTrackEngagement(trackId: Long): TrackEngagement? {
        return try {
            // Use optimized single query instead of loading all events
            val stats = statsDao.getTrackEngagementStats(trackId) ?: return null
            if (stats.playCount == 0) return null

            val track = trackDao.getTrackById(trackId) ?: return null

            TrackEngagement(
                trackId = trackId,
                title = track.title,
                artist = track.artist,
                playCount = stats.playCount,
                totalListeningTimeMs = stats.totalListeningTimeMs,
                averageCompletionPercent = stats.averageCompletionPercent?.toFloat() ?: 0f,
                fullPlaysCount = stats.fullPlaysCount,
                partialPlaysCount = stats.partialPlaysCount,
                skipsCount = stats.skipsCount,
                replayCount = stats.replayCount,
                lastPlayedTimestamp = stats.lastPlayedTimestamp ?: 0L,
                // Use new fields from optimized query
                firstPlayedTimestamp = stats.firstPlayedTimestamp ?: 0L,
                averagePauseCount = stats.averagePauseCount ?: 0f,
                totalPauseCount = stats.totalPauseCount,
                uniqueSessionsCount = stats.uniqueSessionsCount
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error computing track engagement for $trackId", e)
            null
        }
    }

    override suspend fun getEngagementOverview(timeRange: TimeRange): EngagementOverview {
        val key = "engagement_overview_${timeRange.name}"
        return getCached(key) {
            computeEngagementOverview(timeRange)
        }
    }

    /**
     * Compute engagement overview using optimized database queries.
     * Uses indexed columns (was_skipped, is_replay, pause_count) for efficiency.
     */
    private suspend fun computeEngagementOverview(timeRange: TimeRange): EngagementOverview {
        val startTime = timeRange.getStartTimestamp()
        val endTime = timeRange.getEndTimestamp()

        val totalPlays = statsDao.getTotalPlayCount(startTime, endTime)
        val totalTime = statsDao.getTotalListeningTime(startTime, endTime)
        val avgCompletion = (statsDao.getAverageCompletionRate(startTime, endTime) ?: 0.0).toFloat()
        val fullPlays = statsDao.getFullListensCount(startTime, endTime)
        val skips = statsDao.getSkipsCount(startTime, endTime)

        // Use optimized query with is_replay column instead of loading all events
        val totalReplays = statsDao.getReplayCount(startTime, endTime)

        // Get partial plays count using optimized query
        val partialPlays = statsDao.getPartialPlaysCount(startTime, endTime)

        // Get average pause count and unique sessions
        val avgPauseCount = statsDao.getAveragePauseCount(startTime, endTime) ?: 0f
        val uniqueSessions = statsDao.getUniqueSessionsCount(startTime, endTime)

        val skipRate = if (totalPlays > 0) skips.toFloat() / totalPlays else 0f
        val completionRate = if (totalPlays > 0) fullPlays.toFloat() / totalPlays else 0f

        // Find most engaged hour and most skipped hour
        val hourlyEngagement = computeHourlyEngagement(timeRange)
        val mostEngagedHour = hourlyEngagement.maxByOrNull { it.engagementScore }?.hour
        val mostSkippedHour = hourlyEngagement.maxByOrNull { it.skipCount }?.hour

        // Count binge sessions - still needs event data for sequential analysis
        val allEvents = statsDao.getEventsForBingeDetection(startTime, endTime)
        val bingeResult = detectBingeSessions(allEvents)

        return EngagementOverview(
            timeRange = timeRange,
            totalPlays = totalPlays,
            totalListeningTimeMs = totalTime,
            averageCompletionPercent = avgCompletion,
            totalFullPlays = fullPlays,
            totalSkips = skips,
            totalReplays = totalReplays,
            skipRate = skipRate,
            completionRate = completionRate,
            mostEngagedHour = mostEngagedHour,
            mostSkippedHour = mostSkippedHour,
            bingeSessionsCount = bingeResult.bingeCount,
            // Add new fields
            totalPartialPlays = partialPlays,
            averagePauseCount = avgPauseCount,
            uniqueSessionsCount = uniqueSessions
        )
    }

    override suspend fun getHourlyEngagement(timeRange: TimeRange): List<HourlyEngagement> {
        val key = "hourly_engagement_${timeRange.name}"
        return getCached(key) {
            computeHourlyEngagement(timeRange)
        }
    }

    private suspend fun computeHourlyEngagement(timeRange: TimeRange): List<HourlyEngagement> {
        val startTime = timeRange.getStartTimestamp()
        val endTime = timeRange.getEndTimestamp()

        // Get hourly distribution and completion data
        val hourlyDist = statsDao.getHourlyDistribution(startTime, endTime)
        val hourlyCompletion = statsDao.getHourlyCompletionStats(startTime, endTime)

        val completionMap = hourlyCompletion.associateBy { it.hour }

        return (0..23).map { hour ->
            val dist = hourlyDist.find { it.hour == hour }
            val completion = completionMap[hour]

            HourlyEngagement(
                hour = hour,
                playCount = dist?.playCount ?: 0,
                avgCompletion = completion?.avgCompletion ?: 0f,
                skipCount = completion?.skipCount ?: 0
            )
        }
    }

    // Spotify Audio Features (Deprecated - Nov 2024)

    /**
     * @deprecated Spotify's audio-features API was deprecated in November 2024.
     * Use TagBasedMoodAnalyzer with MusicBrainz tags and getTrackEngagement()
     * for mood/energy insights based on user behavior patterns.
     */
    override suspend fun getAudioFeaturesStats(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): AudioFeaturesStats? = null

    override suspend fun getMoodTrends(timeRange: TimeRange): List<MoodTrend> {
        val key = "mood_trends_${timeRange.name}"
        return getCached(key) {
            statsDao.getMoodTrends(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp()
            )
        }
    }

    override suspend fun getTempoDistribution(timeRange: TimeRange): List<TempoBucket> {
        val key = "tempo_dist_${timeRange.name}"
        return getCached(key) {
            val raw = statsDao.getTempoDistributionRaw(
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp()
            )

            raw.map { r ->
                val (min, max) = parseTempoRange(r.bucket_label)
                TempoBucket(
                    bucketLabel = r.bucket_label,
                    minTempo = min,
                    maxTempo = max,
                    trackCount = r.track_count,
                    totalPlays = r.total_plays
                )
            }
        }
    }

    private fun parseTempoRange(label: String): Pair<Int, Int> = when {
        label.contains("<80") -> 0 to 80
        label.contains("80-100") -> 80 to 100
        label.contains("100-120") -> 100 to 120
        label.contains("120-140") -> 120 to 140
        label.contains("140+") -> 140 to 999
        else -> 0 to 999
    }

    // Comparisons

    override suspend fun getYearOverYearComparison(currentYear: Int): YearOverYearComparison {
        val key = "yoy_$currentYear"
        return getCached(key) {
            val current = statsDao.getYearStats(currentYear.toString())
            val previous = statsDao.getYearStats((currentYear - 1).toString())

            YearOverYearComparison(
                currentYear = currentYear,
                previousYear = currentYear - 1,
                currentYearPlayCount = current.play_count,
                previousYearPlayCount = previous.play_count,
                currentYearTimeMs = current.total_time_ms,
                previousYearTimeMs = previous.total_time_ms,
                currentYearUniqueArtists = current.unique_artists,
                previousYearUniqueArtists = previous.unique_artists
            )
        }
    }

    override suspend fun getPeriodComparison(
        timeRange: TimeRange,
        withLeeway: Boolean
    ): PeriodComparison {
        val key = "period_comp_${timeRange.name}_leeway${if (withLeeway) 1 else 0}"
        return getCached(key) {
            val (currentStart, currentEnd) = getTimeRangeBounds(timeRange, withLeeway)
            val duration = currentEnd - currentStart

            val previousEnd = currentStart - 1
            val previousStart = previousEnd - duration

            val totals = statsDao.getPeriodTotals(
                currentStart,
                currentEnd,
                previousStart,
                previousEnd
            )
            val currentPlayCount = totals.currentPlayCount
            val previousPlayCount = totals.previousPlayCount
            val currentTime = totals.currentTimeMs
            val previousTime = totals.previousTimeMs

            val playCountChange = if (previousPlayCount > 0) {
                ((currentPlayCount - previousPlayCount).toDouble() / previousPlayCount) * 100
            } else {
                0.0
            }

            val timeChange = if (previousTime > 0) {
                ((currentTime - previousTime).toDouble() / previousTime) * 100
            } else {
                0.0
            }

            val trending = when {
                playCountChange > 5 -> "up"
                playCountChange < -5 -> "down"
                else -> "stable"
            }

            PeriodComparison(
                currentPeriodPlayCount = currentPlayCount,
                previousPeriodPlayCount = previousPlayCount,
                currentPeriodTimeMs = currentTime,
                previousPeriodTimeMs = previousTime,
                playCountChangePercent = playCountChange,
                timeChangePercent = timeChange,
                trending = trending
            )
        }
    }

    // Detail Screens

    override suspend fun getTrackDetails(trackId: Long): TrackDetails {
        val key = "track_details_$trackId"
        return getCached(key) {
            var track =
                trackDao.getTrackById(trackId) ?: throw NoSuchElementException("Track not found")
            val enrichedMetadata = enrichedMetadataDao.forTrackSync(trackId)

            // Smart fallback strategy:
            // - EnrichedMetadata has hotlink URL (from API)
            // - Track table has local backup URL (from MediaSession bitmap)
            // - UI tries hotlink first, falls back to local if it fails
            // - If hotlink works, local file gets deleted to save storage

            // Get enriched hotlink URL (remote)
            val enrichedArtUrl = enrichedMetadata?.albumArtUrl
                ?: enrichedMetadata?.albumArtUrlSmall
                ?: enrichedMetadata?.albumArtUrlLarge

            // Fix HTTP to HTTPS for enriched URL
            val fixedEnrichedUrl =
                me.avinas.tempo.data.enrichment.MusicBrainzEnrichmentService.fixHttpUrl(
                    enrichedArtUrl
                )

            // Fix HTTP to HTTPS for track URL (may be local backup)
            val fixedTrackUrl =
                me.avinas.tempo.data.enrichment.MusicBrainzEnrichmentService.fixHttpUrl(
                    track.albumArtUrl
                )

            // Determine which is hotlink and which is local backup
            val isEnrichedRemote = fixedEnrichedUrl?.startsWith("http") == true
            val isTrackLocal = isLocalBackupArtwork(fixedTrackUrl)

            // Strategy:
            // - If we have enriched hotlink: use it in track.albumArtUrl, keep local
            // in localBackupArtUrl
            // - If no enriched: use local in track.albumArtUrl, no backup needed
            val (primaryUrl, backupUrl) = when {
                isEnrichedRemote && isTrackLocal -> fixedEnrichedUrl to fixedTrackUrl
                isEnrichedRemote && !isTrackLocal -> fixedEnrichedUrl to null
                !isEnrichedRemote && isTrackLocal -> fixedTrackUrl to null
                else -> (fixedEnrichedUrl ?: fixedTrackUrl) to null
            }

            // Update track with primary URL
            if (primaryUrl != null && primaryUrl != track.albumArtUrl) {
                track = track.copy(albumArtUrl = primaryUrl)
            }

            val listening = statsDao.getTrackListeningSummary(trackId)
            val playCount = listening.playCount
            val totalTime = listening.totalTimeMs
            val firstPlayed = listening.firstPlayed
            val lastPlayed = listening.lastPlayed

            // Peak Position (All Time Rank) based on play count
            val peakRank = if (playCount > 0) {
                statsDao.getTrackRankAllTime(playCount)
            } else {
                null
            }

            // Favorite logic: played more than 20 times
            val isFavorite = playCount > 20

            TrackDetails(
                track = track,
                playCount = playCount,
                totalTimeMs = totalTime,
                peakRank = peakRank,
                firstPlayed = firstPlayed,
                lastPlayed = lastPlayed,
                isFavorite = isFavorite,
                appleMusicUrl = enrichedMetadata?.appleMusicUrl?.takeIf { it.isNotBlank() },
                spotifyUrl = enrichedMetadata?.spotifyTrackUrl?.takeIf { it.isNotBlank() },
                localBackupArtUrl = backupUrl // Local backup for fallback
            )
        }
    }

    override suspend fun getArtistDetails(artistId: Long): ArtistDetails {
        val key = "artist_details_$artistId"
        return getCached(key) {
            val artist =
                artistDao.getArtistById(artistId)
                    ?: throw NoSuchElementException("Artist not found")
            buildStoredArtistDetails(artist)
        }
    }

    /**
     * Builds the canonical detail model for an artist row.
     *
     * Image precedence, persistence, relational stats and mood derivation used to be repeated
     * independently by ID and name lookups. Keeping them here makes those entry points differ
     * only in identity resolution.
     */
    private suspend fun buildStoredArtistDetails(artist: Artist): ArtistDetails {
        val imageUrl = getArtistImageUrlWithFallback(artist.name)
        val artistWithImage =
            if (imageUrl != artist.imageUrl) artist.copy(imageUrl = imageUrl) else artist

        val playCount = statsDao.getArtistPlayCountById(artist.id)
        val totalTime = statsDao.getArtistTotalTimeById(artist.id)
        val topSongs = statsDao.getTopTracksForArtistById(artist.id, 10)
        val firstDiscovery = statsDao.getArtistFirstListenById(artist.id)
        val uniqueAlbums = statsDao.getArtistUniqueAlbumsPlayedById(artist.id)
        val uniqueTracks = statsDao.getArtistUniqueTracksPlayedById(artist.id)
        val listeningDates = statsDao.getArtistListeningDatesById(artist.id)
        val peakHour = statsDao.getArtistPeakListeningHourById(artist.id)
        val topAlbums = statsDao.getTopAlbumsForArtistById(artist.id, 5)
        val country = resolveArtistCountry(artistWithImage, null) {
            statsDao.getArtistCountry(artistWithImage.name)
        }
        val topGenres = artistWithImage.genres.take(5)
        val moodSummary =
            TagBasedMoodAnalyzer.getMoodSummary(
                tags = artistWithImage.genres,
                genres = topGenres
            )

        return ArtistDetails(
            artist = artistWithImage,
            listenersCount = null,
            personalPlayCount = playCount,
            personalTotalTimeMs = totalTime,
            firstDiscovery = firstDiscovery,
            topSongs = topSongs,
            country = country,
            uniqueAlbumsPlayed = uniqueAlbums,
            uniqueTracksPlayed = uniqueTracks,
            moodSummary = moodSummary,
            topGenres = topGenres,
            firstListenedDate = listeningDates?.first_listened,
            lastListenedDate = listeningDates?.last_listened,
            peakListeningHour = peakHour,
            topAlbums = topAlbums
        )
    }

    override suspend fun getArtistDetailsByName(artistName: String): ArtistDetails? {
        val key = "artist_details_name_$artistName"
        return getCached(key) {
            val normalizedName = Artist.normalizeName(artistName)
            val alias = artistAliasDao.findAlias(normalizedName)
            val targetArtist =
                if (alias != null) {
                    artistDao.getArtistById(alias.targetArtistId)
                } else {
                    artistDao.getArtistByNormalizedName(normalizedName)
                        ?: artistDao.getArtistByName(artistName)
                }

            if (targetArtist != null) {
                buildStoredArtistDetails(targetArtist)
            } else {
                buildPartialArtistDetails(artistName)
            }
        }
    }

    /**
     * Builds details for an artist name that appears in listening history but has no canonical
     * artists-table row yet. Partial-match queries are intentionally isolated here; once identity
     * resolves to an [Artist], callers use [buildStoredArtistDetails] instead.
     */
    private suspend fun buildPartialArtistDetails(artistName: String): ArtistDetails? {
        val playCount = statsDao.getArtistPlayCountByPartialMatch(artistName)
        if (playCount == 0) return null

        val totalTime = statsDao.getArtistTotalTimeByPartialMatch(artistName)
        val topSongs = statsDao.getTopTracksForArtistPartialMatch(artistName, 10)
        val firstDiscovery = statsDao.getArtistFirstListenPartialMatch(artistName)
        val uniqueAlbums = statsDao.getArtistUniqueAlbumsPlayedPartialMatch(artistName)
        val uniqueTracks = statsDao.getArtistUniqueTracksPlayedPartialMatch(artistName)
        val listeningDates = statsDao.getArtistListeningDatesPartialMatch(artistName)
        val peakHour = statsDao.getArtistPeakListeningHourPartialMatch(artistName)
        val country = statsDao.getArtistCountry(artistName)
        val topAlbums = statsDao.getTopAlbumsForArtistPartialMatch(artistName, 5)
        val imageUrl = getArtistImageUrlWithFallback(artistName)

        return ArtistDetails(
            artist =
            Artist(
                id = 0,
                name = artistName,
                imageUrl = imageUrl
            ),
            listenersCount = null,
            personalPlayCount = playCount,
            personalTotalTimeMs = totalTime,
            firstDiscovery = firstDiscovery,
            topSongs = topSongs,
            country = country,
            uniqueAlbumsPlayed = uniqueAlbums,
            uniqueTracksPlayed = uniqueTracks,
            moodSummary = null,
            topGenres = emptyList(),
            firstListenedDate = listeningDates?.first_listened,
            lastListenedDate = listeningDates?.last_listened,
            peakListeningHour = peakHour,
            topAlbums = topAlbums
        )
    }

    override suspend fun getAlbumDetails(albumId: Long): AlbumDetails {
        val key = "album_details_$albumId"
        return getCached(key) {
            val album =
                albumDao.getAlbumById(albumId) ?: throw NoSuchElementException("Album not found")
            val artist =
                artistDao.getArtistById(album.artistId)
                    ?: throw NoSuchElementException("Artist not found")

            val playCount = statsDao.getAlbumPlayCount(album.title, artist.name, artist.id)
            val totalTime = statsDao.getAlbumTotalTime(album.title, artist.name, artist.id)

            val rawTracks = statsDao.getTracksForAlbumWithStats(album.title, artist.name, artist.id)
            val tracks = rawTracks.map {
                TrackWithStats(it.track, it.play_count, it.total_time_ms)
            }

            // albums.artwork_url is only filled by album-level enrichment/imports, so an
            // album can have no artwork while its tracks do. Fall back to a track's art
            // (remote preferred over a local file backup), matching the stats queries.
            val albumWithArt =
                if (album.artworkUrl.isNullOrBlank()) {
                    val trackArt = tracks.mapNotNull {
                        it.track.albumArtUrl?.takeIf(String::isNotBlank)
                    }
                    val fallback =
                        trackArt.firstOrNull { it.startsWith("http") } ?: trackArt.firstOrNull()
                    if (fallback != null) album.copy(artworkUrl = fallback) else album
                } else {
                    album
                }

            val completionRate = if (tracks.isNotEmpty()) {
                val playedTracks = tracks.count { it.playCount > 0 }
                (playedTracks.toDouble() / tracks.size) * 100
            } else {
                0.0
            }

            AlbumDetails(
                album = albumWithArt,
                artistName = artist.name,
                totalPlayCount = playCount,
                totalTimeMs = totalTime,
                completionRate = completionRate,
                tracks = tracks
            )
        }
    }

    override suspend fun addTrackToAlbum(albumId: Long, trackId: Long) {
        check(trackDao.changeAlbumMembership(trackId, albumId, remove = false) == 1)
        invalidateCache()
        notifyMetadataUpdate()
    }

    override suspend fun removeTrackFromAlbum(albumId: Long, trackId: Long) {
        check(trackDao.changeAlbumMembership(trackId, albumId, remove = true) == 1)
        invalidateCache()
        notifyMetadataUpdate()
    }

    override suspend fun getCandidateTracksForAlbum(albumId: Long, query: String): List<Track> {
        val album = albumDao.getAlbumById(albumId) ?: return emptyList()
        val artist = artistDao.getArtistById(album.artistId) ?: return emptyList()
        return trackDao.getCandidateTracksForAlbum(
            artist.name,
            album.title,
            query.trim(),
            artist.id
        )
    }

    override suspend fun getTrackListeningHistory(
        trackId: Long,
        timeRange: TimeRange
    ): List<DailyListening> {
        val key = "track_history_${trackId}_${timeRange.name}"
        return getCached(key) {
            statsDao.getTrackListeningHistory(
                trackId,
                timeRange.getStartTimestamp(),
                timeRange.getEndTimestamp()
            )
        }
    }

    // History

    override suspend fun getHistory(
        timeRange: TimeRange?,
        searchQuery: String?,
        startTime: Long?,
        endTime: Long?,
        includeSkips: Boolean,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        page: Int,
        pageSize: Int,
        includeInferredTracking: Boolean
    ): PaginatedResult<HistoryItem> {
        // Construct separate cache key for each filter combination
        val rangeKey = "${timeRange?.name}_${startTime}_$endTime"
        val queryKey = StatsCacheKeyParts.text(searchQuery)
        val skipKey = if (includeSkips) "with_skips" else "no_skips"
        val filterKey = "pod${if (filterPodcasts) 1 else 0}_audio${if (filterAudiobooks) 1 else 0}"
        val key = "history_${rangeKey}_${queryKey}_${skipKey}_${filterKey}_" +
            "${page}_${pageSize}_$includeInferredTracking"

        return getCached(key, StatsHistoryWindow(startTime, endTime)) {
            val finalStartTime = startTime ?: timeRange?.getStartTimestamp()
            val finalEndTime = endTime ?: timeRange?.getEndTimestamp()
            val offset = page * pageSize

            val items = statsDao.getHistory(
                searchQuery = searchQuery,
                startTime = finalStartTime,
                endTime = finalEndTime,
                includeSkips = includeSkips,
                filterPodcasts = filterPodcasts,
                filterAudiobooks = filterAudiobooks,
                limit = pageSize,
                offset = offset,
                includeInferredTracking = includeInferredTracking
            )

            // Infer hasMore from page saturation to avoid running filtered count
            // query on large tables
            val hasMore = items.size == pageSize

            PaginatedResult(
                items = items,
                totalCount = -1, // Unknown total count
                page = page,
                pageSize = pageSize,
                hasMore = hasMore
            )
        }
    }

    override suspend fun getHistoryExcludingLastFm(
        searchQuery: String?,
        startTime: Long?,
        endTime: Long?,
        includeSkips: Boolean,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        page: Int,
        pageSize: Int,
        includeInferredTracking: Boolean
    ): PaginatedResult<HistoryItem> {
        val queryKey = StatsCacheKeyParts.text(searchQuery)
        val skipKey = if (includeSkips) "with_skips" else "no_skips"
        val filterKey = "pod${if (filterPodcasts) 1 else 0}_audio${if (filterAudiobooks) 1 else 0}"
        val key =
            "history_live_${queryKey}_${startTime}_${endTime}_" +
                "${skipKey}_${filterKey}_${page}_${pageSize}_$includeInferredTracking"

        return getCached(key, StatsHistoryWindow(startTime, endTime)) {
            val offset = page * pageSize

            val items = statsDao.getHistoryExcludingLastFm(
                searchQuery = searchQuery,
                startTime = startTime,
                endTime = endTime,
                includeSkips = includeSkips,
                filterPodcasts = filterPodcasts,
                filterAudiobooks = filterAudiobooks,
                limit = pageSize,
                offset = offset,
                includeInferredTracking = includeInferredTracking
            )

            val hasMore = items.size == pageSize

            PaginatedResult(
                items = items,
                totalCount = -1,
                page = page,
                pageSize = pageSize,
                hasMore = hasMore
            )
        }
    }

    override suspend fun getHistoryLastFmOnly(
        searchQuery: String?,
        startTime: Long?,
        endTime: Long?,
        includeSkips: Boolean,
        filterPodcasts: Boolean,
        filterAudiobooks: Boolean,
        page: Int,
        pageSize: Int,
        includeInferredTracking: Boolean
    ): PaginatedResult<HistoryItem> {
        val queryKey = StatsCacheKeyParts.text(searchQuery)
        val skipKey = if (includeSkips) "with_skips" else "no_skips"
        val filterKey = "pod${if (filterPodcasts) 1 else 0}_audio${if (filterAudiobooks) 1 else 0}"
        val key =
            "history_lastfm_${queryKey}_${startTime}_${endTime}_" +
                "${skipKey}_${filterKey}_${page}_${pageSize}_$includeInferredTracking"

        return getCached(key, StatsHistoryWindow(startTime, endTime)) {
            val offset = page * pageSize

            val items = statsDao.getHistoryLastFmOnly(
                searchQuery = searchQuery,
                startTime = startTime,
                endTime = endTime,
                includeSkips = includeSkips,
                filterPodcasts = filterPodcasts,
                filterAudiobooks = filterAudiobooks,
                limit = pageSize,
                offset = offset,
                includeInferredTracking = includeInferredTracking
            )

            val hasMore = items.size == pageSize

            PaginatedResult(
                items = items,
                totalCount = -1,
                page = page,
                pageSize = pageSize,
                hasMore = hasMore
            )
        }
    }

    // Lookup Methods

    override suspend fun getArtistIdByName(artistName: String): Long? =
        artistDao.getArtistByName(artistName)?.id

    override suspend fun getAlbumIdByTitleAndArtist(albumTitle: String, artistName: String): Long? {
        val existing = albumDao.getAlbumByTitleAndArtist(albumTitle, artistName)
        if (existing != null) return existing.id
        val artist = artistDao.getArtistByName(artistName)
        if (artist != null) {
            val newAlbum = me.avinas.tempo.data.local.entities.Album(
                title = albumTitle,
                artistId = artist.id,
                releaseYear = null,
                artworkUrl = null
            )
            val id = albumDao.insert(newAlbum)
            if (id > 0) return id
            return albumDao.getAlbumByTitleAndArtist(albumTitle, artistName)?.id
        }
        return null
    }

    override suspend fun getArtistImageUrl(artistName: String): String? =
        artistDao.getArtistByName(artistName)?.imageUrl

    // Track Audio Features

    override suspend fun getTrackAudioFeatures(trackId: Long): TrackAudioFeatures? {
        val key = "track_audio_features_$trackId"
        return getCached(key) {
            computeTrackAudioFeatures(trackId)
        }
    }

    private suspend fun computeTrackAudioFeatures(trackId: Long): TrackAudioFeatures? {
        val metadata = enrichedMetadataDao.forTrackSync(trackId) ?: return null
        val json = metadata.audioFeaturesJson ?: return null

        return try {
            val raw = statsDao.getTrackAudioFeaturesRaw(trackId) ?: return null

            TrackAudioFeatures(
                energy = raw.energy ?: return null,
                danceability = raw.danceability ?: return null,
                valence = raw.valence ?: return null,
                tempo = raw.tempo ?: return null,
                acousticness = raw.acousticness ?: return null,
                instrumentalness = raw.instrumentalness ?: return null,
                speechiness = raw.speechiness ?: return null,
                liveness = raw.liveness ?: return null,
                loudness = raw.loudness ?: return null,
                key = raw.key ?: -1,
                mode = raw.mode ?: 0,
                timeSignature = raw.timeSignature ?: 4
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse audio features for track $trackId", e)
            null
        }
    }

    private fun getTimeRangeBounds(
        timeRange: TimeRange,
        withLeeway: Boolean = true
    ): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        return timeRange.getStartTimestamp(now, zone, withLeeway) to
            timeRange.getEndTimestamp(now, zone, withLeeway)
    }

    override suspend fun getArtistRankPercentile(playCount: Int, timeRange: TimeRange): Double {
        val key = "artist_rank_percentile_${playCount}_${timeRange.name}"
        return getCached(key) {
            // Count how many artists have > playCount plays
            val startTime = timeRange.getStartTimestamp()
            val endTime = timeRange.getEndTimestamp()

            // Get total unique artists played in this period
            val totalArtists = statsDao.getUniqueArtistsPlayedCount(startTime, endTime)

            if (totalArtists == 0) return@getCached 0.0 // No data

            // Get count of artists with MORE plays than this one
            val artistsWithMorePlays = statsDao.countArtistsWithPlayCountMoreThan(
                playCount,
                startTime,
                endTime
            )

            // Calculate percentile: (artistsWithMorePlays / totalArtists) * 100
            // Example: 50 artists total. This artist has 100 plays.
            // 2 artists have > 100 plays.
            // Percentile = (2 / 50) * 100 = 4.0 (Top 4%)

            // We add 1 to denominator to avoid division by zero (though check above handles it)
            // and to be conservative (can't be Top 0%)
            val percentile = (artistsWithMorePlays.toDouble() / totalArtists.toDouble()) * 100.0

            // formatting: 0.1% precision
            Math.round(percentile * 10.0) / 10.0
        }
    }

    override suspend fun getArtistDiscoveryDate(artistId: Long): Long? {
        val key = "artist_discovery_$artistId"
        return getCached(key) {
            statsDao.getArtistDiscoveryDate(artistId)
        }
    }

    // Batch Operations (Spotlight Performance)

    override suspend fun getArtistPlayCountsBatch(artistNames: List<String>): Map<String, Int> {
        if (artistNames.isEmpty()) return emptyMap()

        val key = "artist_playcounts_batch_${StatsCacheKeyParts.names(artistNames)}"
        return getCached(key) {
            // Batch approach: resolve all names to artist IDs with ~3 queries,
            // then fetch all play counts in 1 query.
            val normalizedNames = artistNames.associateWith { name ->
                me.avinas.tempo.data.local.entities.Artist.normalizeName(name)
            }
            val uniqueNormalized = normalizedNames.values.distinct()

            // 1. Batch fetch aliases for all normalized names
            val aliases = uniqueNormalized.chunked(400).flatMap {
                artistAliasDao.findAliasesByNormalizedNames(it)
            }
            val aliasMap = aliases.associateBy { it.originalNameNormalized }

            // 2. For names without aliases, batch fetch artists by normalized name
            val namesNeedingArtistLookup = uniqueNormalized.filter { it !in aliasMap }
            val artistsByNormalizedName = if (namesNeedingArtistLookup.isNotEmpty()) {
                namesNeedingArtistLookup.chunked(400)
                    .flatMap {
                        artistDao.getArtistsByNormalizedNames(it)
                    }.associateBy { it.normalizedName }
            } else {
                emptyMap()
            }

            // 3. For names without alias or normalized match, batch fetch by exact name
            val unresolvedNames = normalizedNames.filter { (name, norm) ->
                norm !in aliasMap && norm !in artistsByNormalizedName
            }.keys
            val artistsByExactName = if (unresolvedNames.isNotEmpty()) {
                unresolvedNames.mapNotNull { name ->
                    artistDao.getArtistByName(name)
                }.associateBy { it.name }
            } else {
                emptyMap()
            }

            // 4. Resolve all artist IDs
            val nameToArtistId = mutableMapOf<String, Long>()
            artistNames.forEach { name ->
                val norm = normalizedNames[name]!!
                val alias = aliasMap[norm]
                val artist = if (alias != null) {
                    null // will resolve via batch ID lookup below
                } else {
                    artistsByNormalizedName[norm] ?: artistsByExactName[name]
                }
                if (alias != null) {
                    nameToArtistId[name] = alias.targetArtistId
                } else if (artist != null) {
                    nameToArtistId[name] = artist.id
                }
            }

            // 5. Batch fetch play counts for all resolved artist IDs
            val artistIds = nameToArtistId.values.distinct()
            val playCountMap = if (artistIds.isNotEmpty()) {
                artistIds.chunked(400).flatMap { statsDao.getArtistPlayCountsByIds(it) }
                    .associate { it.artistId to it.playCount }
            } else {
                emptyMap()
            }

            // 6. Build result, falling back to partial match for unresolved names
            val result = mutableMapOf<String, Int>()
            artistNames.forEach { name ->
                val artistId = nameToArtistId[name]
                result[name] = if (artistId != null) {
                    playCountMap[artistId] ?: 0
                } else {
                    // Fallback to partial match for parsed artists not in DB
                    try {
                        statsDao.getArtistPlayCountByPartialMatch(name)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        0
                    }
                }
            }
            result
        }
    }

    override suspend fun getArtistImageUrlsBatch(artistNames: List<String>): Map<String, String?> {
        // DB-only fast path: returns cached images instantly without network calls.
        // Network enrichment is handled separately by enrichMissingArtistImagesInBackground().
        return coroutineScope {
            artistNames.associateWith { name ->
                async { getArtistImageUrlWithFallback(name, dbOnly = true) }
            }.mapValues { it.value.await() }
        }
    }

    /**
     * Background enrichment: fetches missing artist images via network APIs
     * and persists them to the database for future fast-path lookups.
     * Fire-and-forget — call after cards are displayed so images are ready on next load.
     */
    override suspend fun enrichMissingArtistImagesInBackground(artistNames: List<String>) {
        val missing = artistNames.distinct().filter { name ->
            getArtistImageUrlWithFallback(name, dbOnly = true).isNullOrBlank()
        }
        if (missing.isEmpty()) return
        Log.d(TAG, "Background enriching ${missing.size} missing artist images")
        coroutineScope {
            missing.map { name ->
                async { getArtistImageUrlWithFallback(name, dbOnly = false) }
            }.awaitAll()
        }
    }

    override suspend fun getEarliestDataTimestamp(): Long? {
        // Cache this as it rarely changes (only on import or deletion)
        val key = "earliest_data_timestamp"
        return getCached(key) {
            listeningEventDao.getEarliestEventTimestamp()
        }
    }
}

// A unique, short-lived flight lets the existing cache retire an in-progress
// composition for every invalidation that can affect overview inputs. The
// unbounded history window is intentional: the bounds are read inside the flight.
internal suspend fun <T> withOverviewFence(
    cache: StatsResultCache,
    timeRange: String,
    compute: suspend () -> T
): T {
    val key = "overview_${timeRange}_fence_${UUID.randomUUID()}"
    return cache.withInvalidationFence(key, StatsHistoryWindow(), compute)
}
