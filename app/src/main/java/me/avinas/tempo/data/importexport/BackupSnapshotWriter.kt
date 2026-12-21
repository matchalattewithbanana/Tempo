package me.avinas.tempo.data.importexport

import androidx.room.withTransaction
import com.squareup.moshi.JsonWriter
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.BuildConfig
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.profile.ProfileIdentity
import okio.buffer
import okio.sink

/** Stages all database-backed JSON under one Room transaction; ZIP/image copies run later. */
internal class BackupSnapshotWriter(
    private val database: AppDatabase,
    private val codec: TempoExportJsonCodec
) {
    suspend fun write(
        target: File,
        profile: ProfileIdentity,
        prepareImages: suspend (TempoExportData) -> TempoExportData
    ): ImportExportResult.Success = database.withTransaction {
        // ID ceilings bound paging; the transaction also freezes updates, merges and deletes.
        val maxEventId = database.listeningEventDao().getMaxEventId()
        val maxArchiveId = database.scrobbleArchiveDao().getMaxArchiveId()
        val batches = database.importBatchDao().manifest(BackupArchivePolicy.MAX_IMPORT_BATCHES + 1)
        check(batches.size <= BackupArchivePolicy.MAX_IMPORT_BATCHES) {
            "Backup exceeds supported import batch count"
        }
        val version = if (batches.isNotEmpty() ||
            database.listeningEventDao().hasImportProvenance()
        ) {
            TempoExportData.IMPORT_PROVENANCE_VERSION
        } else {
            TempoExportData.CURRENT_VERSION
        }
        val shell = prepareImages(
            TempoExportData(
                version = version,
                appVersion = BuildConfig.VERSION_NAME,
                importBatches = batches,
                schemaVersion = AppDatabase.VERSION,
                userName = profile.userName,
                userProfileImagePath = profile.profileImagePath,
                tracks = database.trackDao().getAllSync(),
                artists = database.artistDao().getAllArtistsSync(),
                albums = database.albumDao().getAllSync(),
                trackArtists = database.trackArtistDao().getAllSync(),
                enrichedMetadata = database.enrichedMetadataDao().getAllSync(),
                userPreferences = database.userPreferencesDao().getSync(),
                artistAliases = database.artistAliasDao().getAllSync(),
                albumAliases = database.albumDao().getAlbumAliases(),
                trackAliases = database.trackAliasDao().getAllSync(),
                manualContentMarks = database.manualContentMarkDao().getAllSync(),
                appPreferences = database.appPreferenceDao().getAllSync(),
                lastFmImportMetadata = database.lastFmImportMetadataDao().getAll(),
                userLevel = database.gamificationDao().getUserLevel(),
                badges = database.gamificationDao().getAllBadges(),
                userKnownArtists = database.userKnownArtistDao().getAll(),
                dailyChallenges = database.gamificationDao().getAllCompletedChallenges()
            )
        )
        // Validate actual schema foreign keys while still inside the same snapshot. A damaged
        // library must fail export explicitly rather than produce an apparently complete backup.
        database.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            check(!cursor.moveToFirst()) {
                "Library has invalid foreign-key references; backup aborted"
            }
        }
        val trackIds = shell.tracks.mapTo(HashSet()) { it.id }
        var lastEventId = 0L
        var lastArchiveId = 0L
        var eventsWritten = 0
        var archivesWritten = 0
        target.sink().buffer().use { sink ->
            codec.write(
                writer = JsonWriter.of(sink),
                shell = shell,
                eventPages = {
                    currentCoroutineContext().ensureActive()
                    database.listeningEventDao().getEventsPage(lastEventId, maxEventId, PAGE_SIZE)
                        .also { page ->
                            check(
                                page.all {
                                    it.track_id in trackIds
                                }
                            ) { "Backup contains an unmapped track" }
                            if (page.isNotEmpty()) lastEventId = page.last().id
                            check(
                                page.size <= BackupArchivePolicy.MAX_IMPORTED_EVENTS - eventsWritten
                            ) {
                                "Backup exceeds supported listening-event count"
                            }
                            eventsWritten += page.size
                        }
                },
                observationPage = { ids ->
                    currentCoroutineContext().ensureActive()
                    ids.chunked(80).flatMap {
                        database.listeningEventDao().getObservationsForEvents(it)
                    }
                        .groupBy({ row ->
                            check(row.trackId in trackIds) {
                                "Backup contains an unmapped observation track"
                            }
                            row.eventId
                        }, { row ->
                            BackupListeningObservation(
                                row.trackId,
                                row.source,
                                row.timestamp,
                                row.duration,
                                row.endTimestamp,
                                row.sessionId
                            )
                        })
                },
                archivePages = {
                    currentCoroutineContext().ensureActive()
                    database.scrobbleArchiveDao().getArchivePage(
                        lastArchiveId,
                        maxArchiveId,
                        PAGE_SIZE
                    )
                        .also { page ->
                            if (page.isNotEmpty()) lastArchiveId = page.last().id
                            check(
                                page.size <=
                                    BackupArchivePolicy.MAX_IMPORTED_ARCHIVE_ROWS - archivesWritten
                            ) {
                                "Backup exceeds supported archive-row count"
                            }
                            archivesWritten += page.size
                        }
                }
            )
        }
        ImportExportResult.Success(
            tracksCount = shell.tracks.size,
            artistsCount = shell.artists.size,
            albumsCount = shell.albums.size,
            eventsCount = eventsWritten,
            imagesCount = shell.localImageManifest.size
        )
    }

    private companion object {
        const val PAGE_SIZE = 2000
    }
}
