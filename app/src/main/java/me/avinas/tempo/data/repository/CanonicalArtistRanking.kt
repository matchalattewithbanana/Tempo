package me.avinas.tempo.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.dao.ArtistAliasDao
import me.avinas.tempo.data.local.dao.ArtistDao
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.stats.RawArtistStats
import me.avinas.tempo.data.stats.TopArtist
import me.avinas.tempo.utils.ArtistParser

/** Canonical artist identity resolution, aggregation and deterministic ranking. */
internal class CanonicalArtistRanking(
    private val artistDao: ArtistDao,
    private val artistAliasDao: ArtistAliasDao
) {
    /**
     * Canonical artist resolution result.
     */
    private data class ResolvedArtistInfo(
        val canonicalKey: String,
        val canonicalName: String,
        val artistId: Long?,
        val country: String?
    )

    /**
     * Aggregates raw artist stats by individual artist, resolving aliases and canonical artist identities
     * from the database so that name variations (e.g. case differences like "System of A Down" vs "System of a Down")
     * and aliases are merged into a single canonical entry with aggregated play count and duration.
     */
    suspend fun aggregate(rawStats: List<RawArtistStats>): List<TopArtist> {
        if (rawStats.isEmpty()) return emptyList()

        // 1. Parse all individual artists from raw strings
        val parsedRows = rawStats.map { raw ->
            val artists = ArtistParser.getAllArtists(raw.artist)
                .map { it.trim() }
                .filter { it.isNotBlank() }
            raw to artists
        }

        // 2. Collect all distinct normalized names
        val allNormalizedNames = parsedRows.flatMap { (_, artists) ->
            artists.map { Artist.normalizeName(it) }
        }.filter { it.isNotBlank() }.distinct()

        // 3. Load aliases and pre-fetch matching artist entities in batch
        val aliases = allNormalizedNames.chunked(400).flatMap { names ->
            currentCoroutineContext().ensureActive()
            artistAliasDao.findAliasesByNormalizedNames(names)
        }
        val aliasMap = aliases.associateBy({ it.originalNameNormalized }, { it.targetArtistId })

        val aliasTargetIds = allNormalizedNames.mapNotNull { aliasMap[it] }.distinct()
        val unaliasedNames = allNormalizedNames.filter { it !in aliasMap }

        // Batch query artists from database
        val dbArtistsByNormalized = if (unaliasedNames.isNotEmpty()) {
            unaliasedNames.chunked(400).flatMap {
                artistDao.getArtistsByNormalizedNames(it)
            }.associateBy { it.normalizedName }
        } else {
            emptyMap()
        }

        // Also fetch any target artists for aliases
        val dbArtistsById = if (aliasTargetIds.isNotEmpty()) {
            aliasTargetIds.chunked(400).flatMap {
                artistDao.getArtistsByIds(it)
            }.associateBy { it.id }
        } else {
            emptyMap()
        }

        val prefetchedArtistsById = dbArtistsByNormalized.values.associateBy { it.id }
        val resolutionCache = mutableMapOf<String, ResolvedArtistInfo>()
        suspend fun resolveArtist(trimmedName: String): ResolvedArtistInfo {
            val normalizedName = Artist.normalizeName(trimmedName)
            resolutionCache[normalizedName]?.let { return it }

            val targetArtistId = aliasMap[normalizedName]
            val artistEntity = if (targetArtistId != null) {
                dbArtistsById[targetArtistId]
                    ?: prefetchedArtistsById[targetArtistId]
                    ?: artistDao.getArtistById(targetArtistId)
            } else {
                dbArtistsByNormalized[normalizedName]
                    ?: artistDao.getArtistByNormalizedName(normalizedName)
                    ?: artistDao.getArtistByName(trimmedName)
            }

            val resolved = if (artistEntity != null) {
                ResolvedArtistInfo(
                    canonicalKey = "id:${artistEntity.id}",
                    canonicalName = artistEntity.name,
                    artistId = artistEntity.id,
                    country = artistEntity.country
                )
            } else {
                ResolvedArtistInfo(
                    canonicalKey = "norm:$normalizedName",
                    canonicalName = trimmedName,
                    artistId = null,
                    country = null
                )
            }
            resolutionCache[normalizedName] = resolved
            return resolved
        }

        // 4. Aggregate stats by canonical key
        val artistStatsMap = mutableMapOf<String, ArtistAggregator>()

        for ((raw, individualArtists) in parsedRows) {
            currentCoroutineContext().ensureActive()
            val seenKeysInTrack = mutableSetOf<String>()

            for (artistName in individualArtists) {
                val resolved = resolveArtist(artistName)
                if (seenKeysInTrack.add(resolved.canonicalKey)) {
                    val aggregator = artistStatsMap.getOrPut(resolved.canonicalKey) {
                        ArtistAggregator(
                            name = resolved.canonicalName,
                            artistId = resolved.artistId,
                            country = resolved.country
                        )
                    }
                    aggregator.addStats(raw, artistName)
                }
            }
        }

        return artistStatsMap.values.map { it.toTopArtist() }
    }

    fun sort(artists: List<TopArtist>, sortBy: SortBy): List<TopArtist> {
        val maxPlays = (artists.maxOfOrNull { it.playCount } ?: 1).coerceAtLeast(1)
        val maxTime = (artists.maxOfOrNull { it.totalTimeMs } ?: 1L).coerceAtLeast(1L)
        val primary = when (sortBy) {
            SortBy.PLAY_COUNT -> compareByDescending<TopArtist> {
                it.playCount
            }.thenByDescending { it.totalTimeMs }
            SortBy.TOTAL_TIME -> compareByDescending<TopArtist> {
                it.totalTimeMs
            }.thenByDescending { it.playCount }
            SortBy.COMBINED_SCORE -> compareByDescending<TopArtist> {
                0.5 * it.playCount.toDouble() / maxPlays + 0.5 * it.totalTimeMs.toDouble() / maxTime
            }.thenByDescending { it.playCount }.thenByDescending { it.totalTimeMs }
        }
        // Normalize each name once, not on every comparator invocation in tied groups.
        return artists.map { it to Artist.normalizeName(it.artist) }
            .sortedWith { left, right ->
                primary.compare(left.first, right.first).takeIf { it != 0 }
                    ?: left.second.compareTo(right.second).takeIf { it != 0 }
                    ?: (left.first.artistId ?: Long.MAX_VALUE)
                        .compareTo(right.first.artistId ?: Long.MAX_VALUE).takeIf { it != 0 }
                    ?: left.first.artist.compareTo(right.first.artist)
            }
            .mapIndexed { index, entry -> entry.first.copy(rank = index + 1) }
    }

    /** Aggregator for per-artist listening metrics. */
    private class ArtistAggregator(
        var name: String,
        val artistId: Long? = null,
        val country: String? = null
    ) {
        var playCount: Int = 0
        var totalTimeMs: Long = 0
        var uniqueTracks: Int = 0
        var firstPlayed: Long = Long.MAX_VALUE
        var lastPlayed: Long = 0

        fun addStats(raw: RawArtistStats, sourceArtistName: String) {
            playCount += raw.playCount
            totalTimeMs += raw.totalTimeMs
            uniqueTracks += raw.uniqueTracks
            if (raw.firstPlayed > 0 && raw.firstPlayed < firstPlayed) firstPlayed = raw.firstPlayed
            if (raw.lastPlayed > lastPlayed) lastPlayed = raw.lastPlayed

            // If we don't have a verified canonical artist ID from the DB, prefer a name casing with uppercase letters
            if (artistId == null && name.all { !it.isLetter() || it.isLowerCase() } &&
                sourceArtistName.any { it.isUpperCase() }
            ) {
                name = sourceArtistName
            }
        }

        fun toTopArtist(): TopArtist = TopArtist(
            artistId = artistId,
            artist = name,
            playCount = playCount,
            totalTimeMs = totalTimeMs,
            uniqueTracks = uniqueTracks,
            firstPlayed = if (firstPlayed == Long.MAX_VALUE) 0L else firstPlayed,
            lastPlayed = lastPlayed,
            country = country
        )
    }
}

/**
 * One canonical aggregation and its derived rankings share a single cache
 * lifetime. Sort only the modes requested, and reserve their worst-case
 * retention cost up front so lazy materialization cannot bypass the budget.
 */
internal class ArtistRankingSnapshot(
    canonical: List<TopArtist>,
    sort: (List<TopArtist>, SortBy) -> List<TopArtist>
) {
    private val rankings = SortBy.values().associateWith { mode ->
        lazy { sort(canonical, mode) }
    }

    val retainedWeight: Int =
        (canonical.size.toLong() * (1L + rankings.size)).coerceIn(
            1L,
            Int.MAX_VALUE.toLong()
        ).toInt()

    fun ranked(mode: SortBy): List<TopArtist> = rankings.getValue(mode).value
}
