package me.avinas.tempo.data.repository

import javax.inject.Inject
import me.avinas.tempo.data.enrichment.MusicBrainzEnrichmentService
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.AlbumDao
import me.avinas.tempo.data.local.dao.ArtistDao
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.dao.TrackDao

data class AlbumMetadataFields(
    val title: String,
    val year: Int?,
    val type: String?,
    val yearLocked: Boolean = false,
    val typeLocked: Boolean = false
) {
    internal fun normalized() = copy(
        title = title.trim(),
        type = type?.trim()?.takeIf(String::isNotEmpty)
    )
}

internal fun mergeEditedAlbumMetadata(
    current: AlbumMetadataFields,
    original: AlbumMetadataFields,
    draft: AlbumMetadataFields
): AlbumMetadataFields {
    val baseline = original.normalized()
    val edited = draft.normalized()
    return AlbumMetadataFields(
        title = if (edited.title != baseline.title) edited.title else current.title,
        year = if (edited.year != baseline.year ||
            (edited.yearLocked && !baseline.yearLocked)
        ) {
            edited.year
        } else {
            current.year
        },
        type = if (edited.type != baseline.type ||
            (edited.typeLocked && !baseline.typeLocked)
        ) {
            edited.type
        } else {
            current.type
        },
        yearLocked = if (edited.yearLocked != baseline.yearLocked ||
            edited.year != baseline.year
        ) {
            edited.yearLocked
        } else {
            current.yearLocked
        },
        typeLocked = if (edited.typeLocked != baseline.typeLocked ||
            edited.type != baseline.type
        ) {
            edited.typeLocked
        } else {
            current.typeLocked
        }
    )
}

class AlbumMetadataRepository @Inject constructor(
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val tracks: TrackDao,
    private val archive: ScrobbleArchiveDao,
    private val transactions: DatabaseTransactionRunner,
    private val stats: StatsRepository,
    private val musicBrainz: MusicBrainzEnrichmentService
) {
    suspend fun suggest(
        albumId: Long,
        title: String
    ): MusicBrainzEnrichmentService.AlbumSuggestion? {
        val album = albums.getAlbumById(albumId) ?: return null
        val artist = artists.getArtistById(album.artistId) ?: return null
        return musicBrainz.findAlbumMetadata(title.trim(), artist.name, album.musicbrainzId)
    }

    /** Track membership is keyed by album title and artist. Rename all local references together. */
    suspend fun save(
        albumId: Long,
        original: AlbumMetadataFields,
        draft: AlbumMetadataFields
    ): Boolean {
        require(draft.title.isNotBlank())
        require(draft.year == null || draft.year in 1..9999)
        val changed = transactions.run {
            val album = albums.getAlbumById(albumId) ?: error("Album no longer exists")
            val fields = mergeEditedAlbumMetadata(
                current = AlbumMetadataFields(
                    album.title,
                    album.releaseYear,
                    album.releaseType,
                    album.releaseYearManuallySet,
                    album.releaseTypeManuallySet
                ),
                original = original,
                draft = draft
            )
            val edited = album.copy(
                title = fields.title,
                releaseYear = fields.year,
                releaseType = fields.type,
                releaseYearManuallySet = fields.yearLocked,
                releaseTypeManuallySet = fields.typeLocked
            )
            if (edited.title != album.title) {
                if (albums.hasConflictingTitle(album.id, album.artistId, edited.title) ||
                    albums.hasConflictingTitle(album.id, album.artistId, album.title)
                ) {
                    return@run false
                }
                val reserved = albums.findAlbumAlias(album.artistId, edited.title)
                if (reserved != null && reserved.targetAlbumId != album.id) return@run false
                albums.redirectAlbumAliases(album, album.id)
                val artist =
                    artists.getArtistById(album.artistId) ?: error("Album artist no longer exists")
                tracks.reassignAlbumTracks(album.title, edited.title, album.artistId, artist.name)
                archive.updateAlbumName(album.title, edited.title, artist.name.lowercase().trim())
            }
            albums.updateWithExplicitMetadata(edited)
            true
        }
        if (changed) {
            stats.invalidateCache()
            stats.notifyMetadataUpdate()
        }
        return changed
    }
}
