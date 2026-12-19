package me.avinas.tempo.data.repository

import javax.inject.Inject
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.ArtistDao
import me.avinas.tempo.data.local.dao.TrackDao
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Track

/** An empty value is independent of whether that value is protected. */
data class ManualField<T>(val value: T, val locked: Boolean)

data class ArtistManualFields(
    val genres: ManualField<List<String>>,
    val country: ManualField<String?>,
    val type: ManualField<String?>
) {
    companion object {
        fun from(artist: Artist) = ArtistManualFields(
            ManualField(artist.genres, artist.genresManuallySet),
            ManualField(artist.country, artist.countryManuallySet),
            ManualField(artist.artistType, artist.artistTypeManuallySet)
        )
    }
}

/** A field the user did not edit must not revert a concurrent metadata update. */
internal fun <T> mergeManualField(
    current: ManualField<T>,
    original: ManualField<T>,
    draft: ManualField<T>
): ManualField<T> {
    if (draft == original) return current
    return ManualField(
        if (draft.value != original.value ||
            (draft.locked && !original.locked)
        ) {
            draft.value
        } else {
            current.value
        },
        draft.locked
    )
}

class ManualMetadataRepository @Inject constructor(
    private val tracks: TrackDao,
    private val artists: ArtistDao,
    private val transactions: DatabaseTransactionRunner,
    private val stats: StatsRepository
) {
    suspend fun saveDuration(original: Track, draft: ManualField<Long?>): Track {
        require(draft.value == null || draft.value > 0L)
        val saved = transactions.run {
            val current =
                checkNotNull(tracks.getTrackById(original.id)) { "Track no longer exists" }
            val edited = mergeManualField(
                ManualField(current.duration, current.durationManuallySet),
                ManualField(original.duration, original.durationManuallySet),
                draft
            )
            if (edited != ManualField(current.duration, current.durationManuallySet)) {
                check(tracks.setDurationOverride(current.id, edited.value, edited.locked) == 1)
            }
            checkNotNull(tracks.getTrackById(current.id))
        }
        stats.invalidateCache()
        stats.notifyMetadataUpdate()
        return saved
    }

    suspend fun saveArtist(original: Artist, draft: ArtistManualFields): Artist {
        val saved = transactions.run {
            val current =
                checkNotNull(artists.getArtistById(original.id)) { "Artist no longer exists" }
            val latest = ArtistManualFields.from(current)
            val before = ArtistManualFields.from(original)
            val genres = mergeManualField(latest.genres, before.genres, draft.genres)
            val country = mergeManualField(latest.country, before.country, draft.country)
            val type = mergeManualField(latest.type, before.type, draft.type)
            val edited = current.copy(
                genres = genres.value,
                genresManuallySet = genres.locked,
                country = country.value,
                countryManuallySet = country.locked,
                artistType = type.value,
                artistTypeManuallySet = type.locked
            )
            if (edited != current) artists.updateWithExplicitMetadata(edited)
            checkNotNull(artists.getArtistById(current.id))
        }
        stats.invalidateCache()
        stats.notifyMetadataUpdate()
        return saved
    }
}

/** A locked null is an explicit choice; neither a stale ranking nor enrichment may fill it. */
internal suspend fun resolveArtistCountry(
    current: Artist?,
    cachedCountry: String?,
    fallback: suspend () -> String?
): String? {
    if (current?.countryManuallySet == true) return current.country
    return (if (current != null) current.country else cachedCountry)
        ?.takeIf(String::isNotBlank) ?: fallback()
}
