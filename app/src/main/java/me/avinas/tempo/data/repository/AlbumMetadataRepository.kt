package me.avinas.tempo.data.repository

import me.avinas.tempo.data.enrichment.MusicBrainzEnrichmentService
import me.avinas.tempo.data.local.DatabaseTransactionRunner
import me.avinas.tempo.data.local.dao.AlbumDao
import me.avinas.tempo.data.local.dao.ArtistDao
import me.avinas.tempo.data.local.dao.ScrobbleArchiveDao
import me.avinas.tempo.data.local.dao.TrackDao
import javax.inject.Inject

class AlbumMetadataRepository @Inject constructor(
    private val albums: AlbumDao,
    private val artists: ArtistDao,
    private val tracks: TrackDao,
    private val archive: ScrobbleArchiveDao,
    private val transactions: DatabaseTransactionRunner,
    private val stats: StatsRepository,
    private val musicBrainz: MusicBrainzEnrichmentService,
) {
    suspend fun suggest(albumId: Long, title: String): MusicBrainzEnrichmentService.AlbumSuggestion? {
        val album = albums.getAlbumById(albumId) ?: return null
        val artist = artists.getArtistById(album.artistId) ?: return null
        return musicBrainz.findAlbumMetadata(title.trim(), artist.name, album.musicbrainzId)
    }

    /** Track membership is keyed by album title and artist. Rename all local references together. */
    suspend fun save(albumId: Long, title: String, year: Int?, type: String?): Boolean {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty())
        require(year == null || year in 1..9999)
        val changed = transactions.run {
            val album = albums.getAlbumById(albumId) ?: error("Album no longer exists")
            val edited = album.copy(
                title = trimmedTitle,
                releaseYear = year,
                releaseType = type?.trim()?.takeIf(String::isNotEmpty),
            )
            if (edited.title != album.title) {
                if (albums.hasConflictingTitle(album.id, album.artistId, edited.title) ||
                    albums.hasConflictingTitle(album.id, album.artistId, album.title)
                ) return@run false
                val artist = artists.getArtistById(album.artistId) ?: error("Album artist no longer exists")
                tracks.reassignAlbumTracks(album.title, edited.title, album.artistId, artist.name)
                archive.updateAlbumName(album.title, edited.title, artist.name.lowercase().trim())
            }
            albums.update(edited)
            true
        }
        if (changed) {
            stats.invalidateCache()
            stats.notifyMetadataUpdate()
        }
        return changed
    }
}
