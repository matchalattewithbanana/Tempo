package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonClass
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.AlbumAlias
import me.avinas.tempo.data.local.entities.AppPreference
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ArtistAlias
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.ImportBatch
import me.avinas.tempo.data.local.entities.LastFmImportMetadata
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ManualContentMark
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackAlias
import me.avinas.tempo.data.local.entities.TrackArtist
import me.avinas.tempo.data.local.entities.UserKnownArtist
import me.avinas.tempo.data.local.entities.UserLevel
import me.avinas.tempo.data.local.entities.UserPreferences

/**
 * Complete export data model for Tempo backup.
 *
 * Includes all entity types and metadata for a complete backup/restore.
 *
 * Version history:
 * - v1: Initial format
 * - v2: Added image bundling (deprecated)
 * - v3: Removed image bundling for lightweight exports
 * - v4: Smart image bundling (local only) + hotlink pre-caching
 * - v5: Added missing entities (track aliases, content marks, app prefs, scrobble archive, lastfm metadata)
 * - v6: Added user level (XP, level, streaks) for gamification
 * - v7: Added userName (display name) from DataStore
 * - v8: Added userKnownArtists and dailyChallenges tables
 * - v9: Added userProfileImagePath from DataStore-backed profile identity
 * - v10: Added Appearance Studio settings and saved looks
 * - v11: Supports lossless versioned archive timestamps
 * - v12: Preserves source observations attached to listening events
 * - v13: Preserves explicit album title aliases
 * - v14: Preserves independent track duration and artist metadata choices
 * - v15: Preserves import batch manifests and listening-event provenance when present
 */
@JsonClass(generateAdapter = true)
data class TempoExportData(
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String,
    val schemaVersion: Int,

    // v7+: User profile identity (from DataStore)
    val userName: String? = null,
    val userProfileImagePath: String? = null,
    val appearance: String? = null,

    // Core data
    val tracks: List<Track> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val trackArtists: List<TrackArtist> = emptyList(),
    val listeningEvents: List<ListeningEvent> = emptyList(),
    val enrichedMetadata: List<EnrichedMetadata> = emptyList(),
    val userPreferences: UserPreferences? = null,

    // v6: Gamification data (level, XP, streaks)
    val userLevel: UserLevel? = null,

    // v6: Badges (earned and locked)
    val badges: List<Badge> = emptyList(),

    // v8: User-defined known artist names (anti-split rename entries)
    val userKnownArtists: List<UserKnownArtist> = emptyList(),

    // v8: Daily challenge history (completed challenges feed XP into UserLevel)
    val dailyChallenges: List<DailyChallenge> = emptyList(),

    // Artist merge aliases (v5)
    val artistAliases: List<ArtistAlias> = emptyList(),
    val albumAliases: List<AlbumAlias> = emptyList(),

    // v5: Track merge aliases
    val trackAliases: List<TrackAlias> = emptyList(),

    // v5: Manual content marks (podcast/audiobook filtering)
    val manualContentMarks: List<ManualContentMark> = emptyList(),

    // v5: App tracking preferences
    val appPreferences: List<AppPreference> = emptyList(),

    // v5: Compressed scrobble archive (Last.fm history)
    val scrobbleArchive: List<ScrobbleArchive> = emptyList(),

    // v5: Last.fm import session metadata
    val lastFmImportMetadata: List<LastFmImportMetadata> = emptyList(),

    // v4: Local images bundled in ZIP (bundledFilename -> originalFilePath)
    val localImageManifest: Map<String, String> = emptyMap(),

    // v4: Hotlinked URLs to pre-cache after restore
    val hotlinkedUrls: List<String> = emptyList(),

    // Deprecated: kept for backward compatibility with v2 exports
    @Deprecated("Replaced by localImageManifest in v4")
    val imageManifest: Map<String, String> = emptyMap(),
    val importBatches: List<ImportBatch> = emptyList()
) {
    companion object {
        // Files without provenance remain readable by v14 implementations.
        const val CURRENT_VERSION = 14
        const val IMPORT_PROVENANCE_VERSION = 15
        const val DATA_FILENAME = "data.json"
    }
}

/**
 * Conflict resolution strategy for imports.
 */
enum class ImportConflictStrategy {
    SKIP, // Preserve local listening rows and skip equivalent incoming records
    REPLACE // Refresh matching same-source plays; never downgrade a more reliable observation
}

/**
 * Result of an import/export operation.
 */
sealed class ImportExportResult {
    data class Success(
        val tracksCount: Int = 0,
        val artistsCount: Int = 0,
        val albumsCount: Int = 0,
        val eventsCount: Int = 0,
        val eventsSkipped: Int = 0,
        val eventsReplaced: Int = 0,
        val imagesCount: Int = 0,
        val appearanceStatus: BackupAppearanceStatus? = null,
        val warnings: List<BackupRestoreWarning> = emptyList()
    ) : ImportExportResult() {
        val totalRecords: Int get() = tracksCount + artistsCount + albumsCount + eventsCount
    }

    data class Error(val message: String, val cause: Throwable? = null) : ImportExportResult()
}

enum class BackupExportFormat {
    FULL,
    UPSTREAM_V9;

    internal fun prepare(data: TempoExportData): TempoExportData = when (this) {
        FULL -> data
        UPSTREAM_V9 -> data.copy(version = 9, appearance = null)
    }
}

enum class BackupAppearanceStatus { INCLUDED, RESTORED, UNCHANGED }

enum class BackupRestoreWarning {
    PROFILE_IDENTITY,
    APPEARANCE,
    IMAGE_CACHE
}

/**
 * Progress update during import/export operations.
 */
data class ImportExportProgress(
    val phase: String,
    val current: Int,
    val total: Int,
    val isIndeterminate: Boolean = false
) {
    val percentage: Float get() = if (total > 0) current.toFloat() / total else 0f
}
