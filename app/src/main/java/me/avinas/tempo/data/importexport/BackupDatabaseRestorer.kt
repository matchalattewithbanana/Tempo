package me.avinas.tempo.data.importexport

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.EventFingerprint
import me.avinas.tempo.data.local.ListeningEventReconciliation
import me.avinas.tempo.data.local.ListeningImportPolicy
import me.avinas.tempo.data.local.ReconciliationTrackScope
import me.avinas.tempo.data.local.dao.ListeningEventDao
import me.avinas.tempo.data.local.dao.mirrorManualAlbumsForArchives
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ListeningObservation
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track

/**
 * Owns Room restore policy for a parsed Tempo backup.
 *
 * The caller handles archive parsing and post-commit side effects. All related
 * database writes remain under one transaction so a failed restore cannot expose
 * partially remapped entities.
 */
internal class BackupDatabaseRestorer(
    private val database: AppDatabase,
    private val onProgress: (ImportExportProgress) -> Unit
) {
    data class Result(
        val artistsAdded: Int,
        val albumsAdded: Int,
        val tracksAdded: Int,
        val events: ListeningEventDao.InsertResult
    )

    private data class EntityIds(val ids: MutableMap<Long, Long>, val added: Int)

    suspend fun restore(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        stagingStore: RestoreStagingStore,
        conflictStrategy: ImportConflictStrategy,
        artworkStaging: RestoreArtworkStaging
    ): Result = database.withTransaction {
        onProgress(ImportExportProgress("Importing artists...", 15, 100))
        val artists = restoreArtists(data, pathMapping, conflictStrategy)

        onProgress(ImportExportProgress("Importing albums...", 30, 100))
        val albums = restoreAlbums(
            data = data,
            pathMapping = pathMapping,
            artistIds = artists.ids,
            conflictStrategy = conflictStrategy
        )

        restoreAlbumAliases(data, artists.ids, albums.ids)

        onProgress(ImportExportProgress("Importing tracks...", 45, 100))
        val tracks = restoreTracks(
            data = data,
            pathMapping = pathMapping,
            artistIds = artists.ids,
            conflictStrategy = conflictStrategy
        )

        onProgress(ImportExportProgress("Importing track-artist links...", 55, 100))
        restoreTrackArtists(data, tracks.ids, artists.ids)

        restoreImportBatches(data)
        onProgress(ImportExportProgress("Importing listening history...", 65, 100))
        val events = replayStagedEvents(
            stagingStore = stagingStore,
            trackIdMap = tracks.ids,
            conflictStrategy = conflictStrategy,
            preserveSnapshotRows = data.version >= 12
        )
        Log.i(
            TAG,
            "Restored listening events: ${events.newlyAdded} new, " +
                "${events.replaced} replaced, ${events.skipped} skipped"
        )

        onProgress(ImportExportProgress("Importing metadata...", 80, 100))
        restoreMetadata(data, pathMapping, tracks.ids, conflictStrategy)

        onProgress(ImportExportProgress("Importing preferences...", 90, 100))
        restorePreferencesAndGamification(data, conflictStrategy)
        restoreAliasesAndContentMarks(data, artists.ids, tracks.ids, conflictStrategy)

        val archiveStats = replayStagedArchive(stagingStore, conflictStrategy, pathMapping)
        Log.i(
            TAG,
            "Imported scrobble archive: ${archiveStats.first} new, " +
                "${archiveStats.second} merged/skipped"
        )
        restoreLastFmImportMetadata(data, conflictStrategy)

        // Keep files before commit can expose their paths. If Room's return is
        // cancelled after commit, cleanup must not remove artwork now referenced
        // by committed database rows.
        artworkStaging.retainForCommit()

        Result(
            artistsAdded = artists.added,
            albumsAdded = albums.added,
            tracksAdded = tracks.added,
            events = events
        )
    }

    private suspend fun restoreArtists(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        conflictStrategy: ImportConflictStrategy
    ): EntityIds {
        val ids = mutableMapOf<Long, Long>()
        var added = 0
        for (artist in data.artists) {
            val remapped = remapImagePath(artist, pathMapping)
            val existing = database.artistDao().getArtistByNormalizedName(remapped.normalizedName)
            if (existing != null) {
                if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                    val safe = remapped.copy(
                        musicbrainzId = remapped.musicbrainzId?.let { mbid ->
                            val holder = database.artistDao().getArtistByMusicBrainzId(mbid)
                            if (holder == null || holder.id == existing.id) mbid else null
                        }
                    )
                    database.artistDao().updateWithExplicitMetadata(
                        mergeRestoredArtistMetadata(existing, safe.copy(id = existing.id))
                    )
                } else {
                    val merged = mergeRestoredArtistMetadata(
                        existing,
                        existing.copy(
                            genres = if (remapped.genresManuallySet) {
                                remapped.genres
                            } else {
                                existing.genres
                            },
                            country = if (remapped.countryManuallySet) {
                                remapped.country
                            } else {
                                existing.country
                            },
                            artistType = if (remapped.artistTypeManuallySet) {
                                remapped.artistType
                            } else {
                                existing.artistType
                            },
                            genresManuallySet =
                            existing.genresManuallySet || remapped.genresManuallySet,
                            countryManuallySet =
                            existing.countryManuallySet || remapped.countryManuallySet,
                            artistTypeManuallySet =
                            existing.artistTypeManuallySet || remapped.artistTypeManuallySet
                        )
                    )
                    if (merged != existing) database.artistDao().updateWithExplicitMetadata(merged)
                }
                ids[artist.id] = existing.id
                continue
            }

            val newId = database.artistDao().insert(remapped.copy(id = 0))
            if (newId > 0) {
                ids[artist.id] = newId
                added++
            } else {
                database.artistDao().getArtistByNormalizedName(remapped.normalizedName)
                    ?.let { ids[artist.id] = it.id }
            }
        }
        return EntityIds(ids, added)
    }

    private suspend fun restoreAlbums(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        artistIds: Map<Long, Long>,
        conflictStrategy: ImportConflictStrategy
    ): EntityIds {
        val ids = mutableMapOf<Long, Long>()
        var added = 0
        val artistNameById = LinkedHashMap<Long, String>(data.artists.size)
        data.artists.forEach { artistNameById.putIfAbsent(it.id, it.name) }

        for (album in data.albums) {
            val newArtistId = artistIds[album.artistId] ?: continue
            val artistName = artistNameById[album.artistId]
            if (artistName == null) {
                Log.w(
                    TAG,
                    "Skipping album '${album.title}': artist ID ${album.artistId} not found in export"
                )
                continue
            }

            val remapped = remapImagePath(album, pathMapping).copy(artistId = newArtistId)
            val existing = database.albumDao().resolveAlbumIdentity(
                newArtistId,
                album.title,
                album.musicbrainzId
            )
            // An explicit local alias is an identity correction, not a request to
            // replace the canonical album title or its release metadata.
            if (existing != null &&
                (existing.title != album.title || existing.artistId != newArtistId)
            ) {
                ids[album.id] = existing.id
                continue
            }
            if (existing != null) {
                if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                    val safe = remapped.copy(
                        musicbrainzId = remapped.musicbrainzId?.let { mbid ->
                            val holder = database.albumDao().getAlbumByMusicBrainzId(mbid)
                            if (holder == null || holder.id == existing.id) mbid else null
                        }
                    )
                    database.albumDao().updateWithExplicitMetadata(
                        mergeRestoredAlbumMetadata(existing, safe.copy(id = existing.id))
                    )
                } else if ((!existing.releaseYearManuallySet && remapped.releaseYearManuallySet) ||
                    (!existing.releaseTypeManuallySet && remapped.releaseTypeManuallySet)
                ) {
                    database.albumDao().updateWithExplicitMetadata(
                        mergeRestoredAlbumMetadata(
                            existing,
                            existing.copy(
                                releaseYear = if (remapped.releaseYearManuallySet) {
                                    remapped.releaseYear
                                } else {
                                    existing.releaseYear
                                },
                                releaseType = if (remapped.releaseTypeManuallySet) {
                                    remapped.releaseType
                                } else {
                                    existing.releaseType
                                },
                                releaseYearManuallySet = remapped.releaseYearManuallySet,
                                releaseTypeManuallySet = remapped.releaseTypeManuallySet
                            )
                        )
                    )
                }
                ids[album.id] = existing.id
                continue
            }

            val newId = database.albumDao().insert(remapped.copy(id = 0))
            if (newId > 0) {
                ids[album.id] = newId
                added++
            } else {
                database.albumDao().resolveAlbumIdentity(
                    newArtistId,
                    album.title,
                    album.musicbrainzId
                )
                    ?.let { ids[album.id] = it.id }
            }
        }
        return EntityIds(ids, added)
    }

    /** Remap both foreign keys and retain an existing local correction. A
     * conflicting alias aborts instead of silently overwriting either identity. */
    private suspend fun restoreAlbumAliases(
        data: TempoExportData,
        artistIds: Map<Long, Long>,
        albumIds: Map<Long, Long>
    ) {
        val dao = database.albumDao()
        for (alias in data.albumAliases) {
            val artistId = checkNotNull(artistIds[alias.artistId]) { "Unmapped album alias artist" }
            val albumId =
                checkNotNull(albumIds[alias.targetAlbumId]) { "Unmapped album alias target" }
            require(alias.originalTitle.isNotBlank()) { "Invalid album alias title" }
            check(
                dao.getCanonicalAlbumCandidates(artistId, alias.originalTitle).all {
                    it.id ==
                        albumId
                }
            ) {
                "Album alias conflicts with a local canonical album"
            }
            val existing = dao.findAlbumAlias(artistId, alias.originalTitle)
            check(
                existing == null || (
                    existing.targetAlbumId == albumId &&
                        (
                            existing.originalReleaseId == null || alias.originalReleaseId == null ||
                                existing.originalReleaseId == alias.originalReleaseId
                            )
                    )
            ) {
                "Album alias conflicts with an existing local correction"
            }
            if (existing ==
                null
            ) {
                dao.insertAlbumAlias(alias.copy(artistId = artistId, targetAlbumId = albumId))
            }
        }
    }

    private suspend fun restoreTracks(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        artistIds: Map<Long, Long>,
        conflictStrategy: ImportConflictStrategy
    ): EntityIds {
        val ids = mutableMapOf<Long, Long>()
        var added = 0
        for (track in data.tracks) {
            val remapped = remapImagePath(track, pathMapping).copy(
                primaryArtistId = track.primaryArtistId?.let(artistIds::get)
            )
            val existing = track.spotifyId?.takeIf(String::isNotBlank)
                ?.let { database.trackDao().findBySpotifyId(it) }
                ?: track.musicbrainzId?.takeIf(String::isNotBlank)
                    ?.let { database.trackDao().findByMusicBrainzId(it) }
                ?: database.trackDao().findByTitleAndArtist(track.title, track.artist)

            if (existing != null) {
                val localArtSource = database.enrichedMetadataDao().getArtworkSourceForRestore(
                    existing.id
                )
                val restoredMirror =
                    chooseRestoredTrackMirror(
                        existing.albumArtUrl,
                        remapped.albumArtUrl,
                        localArtSource
                    )
                if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                    val safe = remapped.copy(
                        albumArtUrl = restoredMirror,
                        spotifyId = remapped.spotifyId?.let { sid ->
                            val holder = database.trackDao().findBySpotifyId(sid)
                            if (holder == null || holder.id == existing.id) sid else null
                        },
                        youtubeId = remapped.youtubeId?.let { yid ->
                            val holder = database.trackDao().findByYoutubeId(yid)
                            if (holder == null || holder.id == existing.id) yid else null
                        }
                    )
                    database.trackDao().update(safe.copy(id = existing.id))
                } else {
                    val backfilled = existing.copy(
                        spotifyId = existing.spotifyId ?: remapped.spotifyId?.let { sid ->
                            if (database.trackDao().findBySpotifyId(sid) == null) sid else null
                        },
                        musicbrainzId = existing.musicbrainzId ?: remapped.musicbrainzId,
                        youtubeId = existing.youtubeId ?: remapped.youtubeId?.let { yid ->
                            if (database.trackDao().findByYoutubeId(yid) == null) yid else null
                        },
                        album = existing.album ?: remapped.album,
                        albumArtUrl = if (localArtSource == AlbumArtSource.USER_RESET) {
                            null
                        } else {
                            existing.albumArtUrl?.takeIf { it.isNotBlank() } ?: restoredMirror
                        },
                        duration = existing.duration ?: remapped.duration
                    )
                    if (backfilled != existing) database.trackDao().update(backfilled)
                }
                // Local manual choices win; restore incoming explicit choices only into
                // a target that has no local override (regardless of conflict strategy).
                if (!existing.albumManuallySet && remapped.albumManuallySet) {
                    database.trackDao().setTrackAlbum(existing.id, remapped.album)
                }
                if (!existing.durationManuallySet && remapped.durationManuallySet) {
                    check(
                        database.trackDao().setDurationOverride(
                            existing.id,
                            remapped.duration,
                            true
                        ) ==
                            1
                    )
                }
                ids[track.id] = existing.id
                continue
            }

            val newId = database.trackDao().insert(remapped.copy(id = 0))
            if (newId > 0) {
                ids[track.id] = newId
                added++
            } else {
                val recovered = remapped.spotifyId?.takeIf(String::isNotBlank)
                    ?.let { database.trackDao().findBySpotifyId(it) }
                    ?: remapped.youtubeId?.takeIf(String::isNotBlank)
                        ?.let { database.trackDao().findByYoutubeId(it) }
                    ?: database.trackDao().findByTitleAndArtist(remapped.title, remapped.artist)
                recovered?.let { ids[track.id] = it.id }
            }
        }
        return EntityIds(ids, added)
    }

    private suspend fun restoreTrackArtists(
        data: TempoExportData,
        trackIds: Map<Long, Long>,
        artistIds: Map<Long, Long>
    ) {
        val remapped = data.trackArtists.mapNotNull { link ->
            val trackId = trackIds[link.trackId] ?: return@mapNotNull null
            val artistId = artistIds[link.artistId] ?: return@mapNotNull null
            link.copy(trackId = trackId, artistId = artistId)
        }
        database.trackArtistDao().insertAllBatched(remapped)
    }

    private suspend fun restoreMetadata(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        trackIds: Map<Long, Long>,
        conflictStrategy: ImportConflictStrategy
    ) {
        val incomingTracks = data.tracks.associateBy { it.id }
        for (meta in data.enrichedMetadata) {
            val trackId = trackIds[meta.trackId] ?: continue
            val remapped = remapImagePath(meta, pathMapping).copy(trackId = trackId)
            val existing = database.enrichedMetadataDao().forTrackSync(trackId)
            // A selected cover may be carried by the Track mirror in older backups.
            // Never use a different device's current automatic cover as that fallback.
            val incomingMirror =
                remapRestoredImageUrl(incomingTracks[meta.trackId]?.albumArtUrl, pathMapping)
            val localMirror = if (existing?.albumArtSource == AlbumArtSource.USER_SELECTED) {
                database.trackDao().getTrackById(trackId)?.albumArtUrl
            } else {
                null
            }
            val resolved =
                mergeRestoredArtwork(
                    existing,
                    remapped,
                    localMirror,
                    incomingMirror,
                    conflictStrategy
                )
            if (existing == null) {
                database.enrichedMetadataDao().upsert(resolved.copy(id = 0))
            } else if (resolved != existing) {
                database.enrichedMetadataDao().update(resolved.copy(id = existing.id))
            }
        }

        // Track.albumArtUrl mirrors the final metadata state used by the UI.
        // Read the final track and metadata snapshots in bounded batches inside
        // the same restore transaction. Only changed artwork needs a write.
        for (ids in trackIds.values.toSet().chunked(400)) {
            val tracks = database.trackDao().getTracksByIds(ids)
            val metadataByTrack = database.enrichedMetadataDao().forTracksSync(ids)
                .associateBy { it.trackId }
            for (track in tracks) {
                val metadata = metadataByTrack[track.id]
                val artwork = resolveRestoredTrackArtwork(
                    albumArtSource = metadata?.albumArtSource,
                    metadataArtUrl = metadata?.albumArtUrl,
                    trackArtUrl = track.albumArtUrl
                )
                if (artwork != track.albumArtUrl) {
                    database.trackDao().updateAlbumArtUrl(track.id, artwork)
                }
            }
        }
    }

    private suspend fun restorePreferencesAndGamification(
        data: TempoExportData,
        conflictStrategy: ImportConflictStrategy
    ) {
        if (conflictStrategy == ImportConflictStrategy.REPLACE) {
            data.userPreferences?.let { prefs ->
                database.userPreferencesDao().upsert(
                    prefs.copy(
                        spotifyLinked = false,
                        spotifyApiOnlyMode = false,
                        spotifyImportCursor = null,
                        lastSpotifyImportTimestamp = null
                    )
                )
            }
        }

        data.userLevel?.let { level ->
            if (
                conflictStrategy == ImportConflictStrategy.REPLACE ||
                database.gamificationDao().getUserLevel() == null
            ) {
                database.gamificationDao().upsertUserLevel(level)
                Log.i(TAG, "Restored backup level: ${level.currentLevel} (${level.totalXp} XP)")
            }
        }

        if (data.badges.isNotEmpty()) {
            val incoming = if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                data.badges
            } else {
                data.badges.filter { database.gamificationDao().getBadgeById(it.badgeId) == null }
            }
            if (incoming.isNotEmpty()) database.gamificationDao().upsertBadges(incoming)
            Log.i(TAG, "Restored ${incoming.size} new/replaced badges")
        }

        data.userKnownArtists.forEach { known ->
            database.userKnownArtistDao().insert(known.copy(id = 0))
        }
        if (data.userKnownArtists.isNotEmpty()) {
            Log.i(TAG, "Imported ${data.userKnownArtists.size} user-known artists")
        }

        if (data.dailyChallenges.isNotEmpty()) {
            val existingKeys = database.gamificationDao().getAllCompletedChallenges()
                .map { it.date to it.challengeId }
                .toSet()
            val incoming = data.dailyChallenges.filter {
                it.date to it.challengeId !in existingKeys
            }
            if (incoming.isNotEmpty()) {
                database.gamificationDao().upsertChallenges(incoming.map { it.copy(id = 0) })
            }
            val completed = incoming.count { it.isCompleted }
            Log.i(
                TAG,
                "Imported ${incoming.size} daily challenges ($completed completed, " +
                    "${data.dailyChallenges.size - incoming.size} skipped as duplicates)"
            )
        }
    }

    private suspend fun restoreAliasesAndContentMarks(
        data: TempoExportData,
        artistIds: Map<Long, Long>,
        trackIds: Map<Long, Long>,
        conflictStrategy: ImportConflictStrategy
    ) {
        var artistAliasesAdded = 0
        for (alias in data.artistAliases) {
            val targetId = artistIds[alias.targetArtistId] ?: continue
            if (database.artistAliasDao().findAlias(alias.originalNameNormalized) == null) {
                database.artistAliasDao().insertAlias(alias.copy(id = 0, targetArtistId = targetId))
                artistAliasesAdded++
            }
        }
        Log.i(TAG, "Imported $artistAliasesAdded artist aliases")

        var trackAliasesAdded = 0
        for (alias in data.trackAliases) {
            val targetId = trackIds[alias.targetTrackId] ?: continue
            if (database.trackAliasDao().findAlias(alias.originalTitle, alias.originalArtist) ==
                null
            ) {
                database.trackAliasDao().insertAlias(alias.copy(id = 0, targetTrackId = targetId))
                trackAliasesAdded++
            }
        }
        Log.i(TAG, "Imported $trackAliasesAdded track aliases")

        var marksAdded = 0
        for (mark in data.manualContentMarks) {
            val trackId = trackIds[mark.targetTrackId] ?: continue
            val remapped = mark.copy(id = 0, targetTrackId = trackId)
            val existing = database.manualContentMarkDao().findMatchingMark(
                remapped.originalTitle,
                remapped.originalArtist
            )
            if (existing == null) {
                database.manualContentMarkDao().insertMark(remapped)
                marksAdded++
            }
        }
        Log.i(TAG, "Imported $marksAdded manual content marks")

        if (data.appPreferences.isNotEmpty()) {
            if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                data.appPreferences.forEach { database.appPreferenceDao().upsert(it) }
            } else {
                database.appPreferenceDao().insertAll(data.appPreferences)
            }
            Log.i(
                TAG,
                "Imported ${data.appPreferences.size} app preferences using $conflictStrategy"
            )
        }
    }

    private suspend fun restoreLastFmImportMetadata(
        data: TempoExportData,
        conflictStrategy: ImportConflictStrategy
    ) {
        for (metadata in data.lastFmImportMetadata) {
            val incoming = metadata.copy(id = 0)
            val existing = database.lastFmImportMetadataDao()
                .getLatestForUsername(incoming.lastfmUsername)
            if (existing == null) {
                database.lastFmImportMetadataDao().insert(incoming)
            } else if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                database.lastFmImportMetadataDao().update(incoming.copy(id = existing.id))
            }
        }
        if (data.lastFmImportMetadata.isNotEmpty()) {
            Log.i(
                TAG,
                "Imported ${data.lastFmImportMetadata.size} Last.fm import metadata records"
            )
        }
    }

    private suspend fun restoreImportBatches(data: TempoExportData) {
        val dao = database.importBatchDao()
        for (batch in data.importBatches) {
            currentCoroutineContext().ensureActive()
            val existing = dao.get(batch.id)
            if (existing == null) {
                dao.insert(batch)
            } else {
                check(
                    existing.provider == batch.provider &&
                        existing.parserVersion == batch.parserVersion &&
                        existing.startedAt == batch.startedAt
                ) { "Backup import batch conflicts with the local batch ID" }
            }
        }
    }

    private fun ListeningEvent.withProvenanceFrom(
        preferred: ListeningEvent,
        fallback: ListeningEvent
    ): ListeningEvent {
        val imported = if (
            preferred.importBatchId != null ||
            preferred.timestampBasis != null ||
            preferred.durationBasis != null ||
            preferred.skipBasis != null ||
            preferred.importFlags != null
        ) {
            preferred
        } else {
            fallback
        }
        val tracking = if (
            preferred.trackingCapturePath != null ||
            preferred.trackingDurationMethod != null ||
            preferred.trackingConfidence != null
        ) {
            preferred
        } else {
            fallback
        }
        return copy(
            importBatchId = imported.importBatchId,
            timestampBasis = imported.timestampBasis,
            durationBasis = imported.durationBasis,
            skipBasis = imported.skipBasis,
            importFlags = imported.importFlags,
            trackingCapturePath = tracking.trackingCapturePath,
            trackingDurationMethod = tracking.trackingDurationMethod,
            trackingConfidence = tracking.trackingConfidence
        )
    }

    private suspend fun replayStagedEvents(
        stagingStore: RestoreStagingStore,
        trackIdMap: Map<Long, Long>,
        conflictStrategy: ImportConflictStrategy,
        preserveSnapshotRows: Boolean
    ): ListeningEventDao.InsertResult {
        var inserted = 0
        var skipped = 0
        var replaced = 0
        var updated = 0
        var chunk = ArrayList<ListeningEvent>(EVENT_IMPORT_CHUNK)
        val dao = database.listeningEventDao()
        val preexistingMaxId = dao.getMaxEventId()

        suspend fun flush() {
            if (chunk.isEmpty()) return
            val result = database.listeningEventDao().insertAllBatchedWithDedup(
                chunk,
                replaceExistingOnMatch = conflictStrategy == ImportConflictStrategy.REPLACE,
                trackScope = ReconciliationTrackScope.COMPATIBLE_ALIASES
            )
            inserted += result.inserted
            skipped += result.skipped
            replaced += result.replaced
            updated += result.updated
            chunk = ArrayList(EVENT_IMPORT_CHUNK)
        }

        stagingStore.forEachEventWithEvidence { event, evidence ->
            val trackId = trackIdMap[event.track_id]
            if (trackId == null) {
                check(!preserveSnapshotRows && evidence.isEmpty()) { "Unmapped backup owner track" }
                return@forEachEventWithEvidence
            }
            val remapped = event.copy(id = 0, track_id = trackId, contentFingerprint = null)
            if (!preserveSnapshotRows && evidence.isEmpty()) {
                chunk.add(remapped)
                if (chunk.size >= EVENT_IMPORT_CHUNK) flush()
            } else {
                flush()
                val claims = evidence.map { row ->
                    val observationTrack = checkNotNull(trackIdMap[row.trackId]) {
                        "Unmapped observation track"
                    }
                    ListeningEventReconciliation.observationKey(
                        observationTrack,
                        ListeningImportPolicy.Play(
                            row.timestamp,
                            row.endTimestamp,
                            row.duration,
                            row.source,
                            row.sessionId
                        )
                    )
                }.toSet()
                val canonical = remapped.copy(
                    contentFingerprint = EventFingerprint.compute(remapped)
                )
                // A full snapshot represents counted rows, not raw observations.
                // Never fuzzy-merge them, including rows without source claims.
                // One local owner per incoming row; newly inserted rows cannot
                // consume another row from the same snapshot.
                val candidates = dao.getExactRestoreCandidates(
                    trackId,
                    canonical.timestamp,
                    canonical.source,
                    preexistingMaxId
                ).filter {
                    !stagingStore.isOwnerClaimed(it.id) &&
                        ListeningImportPolicy.Play(it) == ListeningImportPolicy.Play(canonical)
                }
                val localEvidence = candidates.map { candidate ->
                    candidate to dao.getObservationsForEvents(listOf(candidate.id))
                        .map { it.toObservation() }.toSet()
                }
                val identical = localEvidence.filter { (_, local) -> local == claims }
                val match = identical.firstOrNull()?.first ?: localEvidence
                    .singleOrNull()?.takeIf { (_, local) -> local.isEmpty() }?.first
                val owner = if (match == null) {
                    val id = dao.insert(canonical)
                    check(id > 0) { "Unable to restore evidence owner" }
                    inserted++
                    id
                } else {
                    check(stagingStore.claimOwner(match.id))
                    val restored = if (conflictStrategy == ImportConflictStrategy.REPLACE) {
                        canonical.copy(id = match.id).withProvenanceFrom(match, canonical)
                    } else {
                        match.withProvenanceFrom(match, canonical)
                    }
                    if (match != restored) {
                        check(dao.updateExistingForRestore(listOf(restored)) == 1)
                        replaced++
                        updated++
                    } else {
                        skipped++
                    }
                    match.id
                }
                dao.insertObservations(claims.map { ListeningObservation.from(owner, it) })
            }
        }
        flush()
        return ListeningEventDao.InsertResult(inserted, skipped, replaced, updated)
    }

    private suspend fun replayStagedArchive(
        stagingStore: RestoreStagingStore,
        conflictStrategy: ImportConflictStrategy,
        pathMapping: Map<String, String>
    ): Pair<Int, Int> {
        var newRows = 0
        var mergedOrSkipped = 0
        var chunk = ArrayList<ScrobbleArchive>(ARCHIVE_IMPORT_CHUNK)

        suspend fun flush() {
            if (chunk.isEmpty()) return
            when (conflictStrategy) {
                ImportConflictStrategy.SKIP -> {
                    val results = database.scrobbleArchiveDao()
                        .insertAllIgnore(chunk.map { it.copy(id = 0) })
                    val inserted = results.count { it > 0 }
                    newRows += inserted
                    mergedOrSkipped += chunk.size - inserted
                }
                ImportConflictStrategy.REPLACE -> {
                    for (row in chunk) {
                        val (id, _) = database.scrobbleArchiveDao().upsertWithMerge(
                            row.copy(id = 0),
                            ArchiveTimestampCodec::decompress,
                            ArchiveTimestampCodec::compress
                        )
                        if (id > 0) newRows++ else mergedOrSkipped++
                        row.albumArtUrl?.takeIf { it.isNotBlank() }?.let { url ->
                            database.scrobbleArchiveDao().fillMissingArtwork(
                                row.trackHash,
                                url,
                                System.currentTimeMillis()
                            )
                        }
                    }
                }
            }
            // Restore's enclosing Room transaction already includes tracks and aliases.
            // Incoming archive metadata must respect the final local manual choice.
            database.trackDao().mirrorManualAlbumsForArchives(chunk)
            chunk = ArrayList(ARCHIVE_IMPORT_CHUNK)
        }

        stagingStore.forEachArchiveRow { row ->
            chunk.add(row.copy(albumArtUrl = remapRestoredImageUrl(row.albumArtUrl, pathMapping)))
            if (chunk.size >= ARCHIVE_IMPORT_CHUNK) flush()
        }
        flush()
        return newRows to mergedOrSkipped
    }

    private fun remapImagePath(track: Track, pathMapping: Map<String, String>): Track =
        track.copy(albumArtUrl = remapRestoredImageUrl(track.albumArtUrl, pathMapping))

    private fun remapImagePath(artist: Artist, pathMapping: Map<String, String>): Artist =
        artist.copy(imageUrl = remapRestoredImageUrl(artist.imageUrl, pathMapping))

    private fun remapImagePath(album: Album, pathMapping: Map<String, String>): Album =
        album.copy(artworkUrl = remapRestoredImageUrl(album.artworkUrl, pathMapping))

    private fun remapImagePath(
        metadata: EnrichedMetadata,
        pathMapping: Map<String, String>
    ): EnrichedMetadata = metadata.copy(
        albumArtUrl = remapRestoredImageUrl(metadata.albumArtUrl, pathMapping),
        albumArtUrlSmall = remapRestoredImageUrl(metadata.albumArtUrlSmall, pathMapping),
        albumArtUrlLarge = remapRestoredImageUrl(metadata.albumArtUrlLarge, pathMapping),
        spotifyArtistImageUrl = remapRestoredImageUrl(
            metadata.spotifyArtistImageUrl,
            pathMapping
        ),
        iTunesArtistImageUrl = remapRestoredImageUrl(
            metadata.iTunesArtistImageUrl,
            pathMapping
        ),
        deezerArtistImageUrl = remapRestoredImageUrl(
            metadata.deezerArtistImageUrl,
            pathMapping
        ),
        lastFmArtistImageUrl = remapRestoredImageUrl(
            metadata.lastFmArtistImageUrl,
            pathMapping
        )
    )

    private companion object {
        const val TAG = "BackupDatabaseRestore"
        const val EVENT_IMPORT_CHUNK = 5000
        const val ARCHIVE_IMPORT_CHUNK = 500
    }
}

/** Local manual choices win even under REPLACE; incoming locks survive when local is automatic. */
internal fun mergeRestoredAlbumMetadata(local: Album, incoming: Album): Album = incoming.copy(
    releaseYear = if (local.releaseYearManuallySet) local.releaseYear else incoming.releaseYear,
    releaseType = if (local.releaseTypeManuallySet) local.releaseType else incoming.releaseType,
    releaseYearManuallySet = local.releaseYearManuallySet || incoming.releaseYearManuallySet,
    releaseTypeManuallySet = local.releaseTypeManuallySet || incoming.releaseTypeManuallySet
)

/** Local explicit artist choices win; an incoming lock transfers only to an automatic field. */
internal fun mergeRestoredArtistMetadata(local: Artist, incoming: Artist): Artist = incoming.copy(
    genres = if (local.genresManuallySet) local.genres else incoming.genres,
    country = if (local.countryManuallySet) local.country else incoming.country,
    artistType = if (local.artistTypeManuallySet) local.artistType else incoming.artistType,
    genresManuallySet = local.genresManuallySet || incoming.genresManuallySet,
    countryManuallySet = local.countryManuallySet || incoming.countryManuallySet,
    artistTypeManuallySet = local.artistTypeManuallySet || incoming.artistTypeManuallySet
)
