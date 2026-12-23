package me.avinas.tempo.data.importexport

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.dao.isLocalBackupArtwork
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.profile.ProfileIdentityManager

/**
 * Import and export of Tempo's backup ZIP: `data.json` with every entity, plus an optional
 * `images/` folder of local album art (file:// URLs only). Import remaps IDs and restores
 * those images; hotlinked ones are pre-cached afterwards.
 */
@Singleton
class ImportExportManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val profileIdentityManager: ProfileIdentityManager,
    private val appearanceRepository: me.avinas.tempo.ui.appearance.AppearancePreferencesRepository,
    private val postRestoreCoordinator: PostRestoreCoordinator
) {
    companion object {
        private const val TAG = "ImportExportManager"
        private const val ALBUM_ART_DIR = "album_art"

        // Chunk size for feeding streamed import rows into the dedup pipeline.
    }

    private val moshi = buildImportExportMoshi()
    private val codec = TempoExportJsonCodec(moshi)

    // ImportExportManager is a singleton and both export and import mutate shared
    // state (progress flow) while hammering the DB. A manual backup and a scheduled
    // worker backup must never interleave, so only one operation runs at a time.
    private val operationGate = ImportExportOperationGate()

    private val _progress = MutableStateFlow<ImportExportProgress?>(null)
    val progress: StateFlow<ImportExportProgress?> = _progress.asStateFlow()

    /**
     * Export all data to a ZIP at the external document selected by the user.
     *
     * The archive is fully written and validated into a private cache file FIRST,
     * and only then copied to [uri], so a failed or interrupted export can never
     * truncate an existing backup file the user picked as the overwrite target.
     */
    suspend fun exportData(
        uri: Uri,
        includeLocalImages: Boolean = true,
        format: BackupExportFormat = BackupExportFormat.FULL
    ): ImportExportResult = withContext(Dispatchers.IO) {
        if (!BackupDestination.isExternalDocument(context, uri)) {
            return@withContext ImportExportResult.Error(
                "Choose a valid document to save the backup"
            )
        }

        val operationLease = operationGate.tryAcquire()
        if (operationLease == null) {
            return@withContext ImportExportResult.Error(
                "Another backup/restore is already in progress. Please wait for it to finish."
            )
        }

        val stagingFile =
            File(context.cacheDir, "export_staging_${System.currentTimeMillis()}.tempo")
        try {
            val result = writeBackupArchive(stagingFile, includeLocalImages, format)
            if (result is ImportExportResult.Error) return@withContext result

            try {
                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    stagingFile.inputStream().use { it.copyTo(outputStream) }
                } ?: return@withContext ImportExportResult.Error("Could not open file for writing")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy staged backup to destination", e)
                return@withContext ImportExportResult.Error(
                    "Could not write backup file: ${e.message}",
                    e
                )
            }

            result
        } finally {
            stagingFile.delete()
            _progress.value = null
            // Clear shared progress before releasing the gate. Otherwise a new
            // operation can start and have its progress erased by this one.
            operationLease.release()
        }
    }

    /**
     * Export directly into a caller-owned local file (Google Drive upload path).
     * The target must be a fresh/throwaway cache file — unlike [exportData]
     * there is no pre-existing user content to protect, so no staging copy.
     */
    suspend fun exportToFile(target: File, includeLocalImages: Boolean = true): ImportExportResult =
        withContext(Dispatchers.IO) {
            val operationLease = operationGate.tryAcquire()
            if (operationLease == null) {
                return@withContext ImportExportResult.Error(
                    "Another backup/restore is already in progress. Please wait for it to finish."
                )
            }
            try {
                writeBackupArchive(target, includeLocalImages)
            } finally {
                _progress.value = null
                operationLease.release()
            }
        }

    /** Stages consistent database JSON first; image copying and ZIP compression hold no DB lock. */
    private suspend fun writeBackupArchive(
        target: File,
        includeLocalImages: Boolean,
        format: BackupExportFormat = BackupExportFormat.FULL
    ): ImportExportResult = withContext(Dispatchers.IO) {
        val snapshotFile =
            File(context.cacheDir, "export_snapshot_${java.util.UUID.randomUUID()}.json")
        try {
            _progress.value = ImportExportProgress("Collecting data...", 0, 100, true)
            // DataStore is a separate persistence system; capture identity once, outside Room.
            val profile = profileIdentityManager.getProfileIdentity()
            val appearance = if (format ==
                BackupExportFormat.FULL
            ) {
                appearanceRepository.exportBackup()
            } else {
                null
            }
            val imageSources = linkedMapOf<String, File>()
            val result = BackupSnapshotWriter(
                database,
                codec
            ).write(snapshotFile, profile) { shell ->
                val (localPaths, hotlinks) = collectImageUrls(
                    shell.tracks,
                    shell.artists,
                    shell.albums,
                    shell.enrichedMetadata
                )
                val paths = buildSet {
                    if (includeLocalImages) {
                        addAll(localPaths)
                        // Only URLs, not compressed archive rows; read inside the same snapshot.
                        addAll(database.scrobbleArchiveDao().getLocalArtworkUrls())
                    }
                    profile.profileImagePath?.takeIf { it.startsWith("file://") }?.let(::add)
                }
                val manifest = linkedMapOf<String, String>()
                paths.forEachIndexed { index, path ->
                    val file = resolveExportableLocalImage(path) ?: return@forEachIndexed
                    // Keep archive names within the restore format's length/safety limits.
                    val name = "img_${index}_${file.name}".take(128)
                    if (BackupArchivePolicy.sanitizeBundledImageName(name) != null) {
                        imageSources[name] = file
                        manifest[name] = path
                    }
                }
                check(manifest.size <= BackupArchivePolicy.MAX_IMAGE_ENTRIES) {
                    "Backup contains too many image entries"
                }
                format.prepare(
                    shell.copy(
                        localImageManifest = manifest,
                        hotlinkedUrls = hotlinks,
                        appearance = appearance
                    )
                )
            }

            check(snapshotFile.length() <= BackupArchivePolicy.MAX_DATA_JSON_BYTES) {
                "Backup data exceeds the supported restore size limit"
            }
            _progress.value = ImportExportProgress("Creating backup...", 60, 100)
            val coroutineContext = currentCoroutineContext()
            target.outputStream().use { output ->
                ZipOutputStream(BufferedOutputStream(output)).use { zip ->
                    var totalImageBytes = 0L
                    for ((name, file) in imageSources) {
                        currentCoroutineContext().ensureActive()
                        zip.putNextEntry(ZipEntry("${BackupArchivePolicy.IMAGES_DIR}$name"))
                        // A disappearing image aborts the backup, rather than publishing a
                        // manifest that claims a missing/partially copied image was included.
                        val bytes = file.inputStream().use { input ->
                            BackupArchivePolicy.copyArtwork(
                                input,
                                zip,
                                BackupArchivePolicy.MAX_TOTAL_IMAGE_BYTES - totalImageBytes
                            ) { coroutineContext.ensureActive() }
                        }
                        totalImageBytes += bytes
                        zip.closeEntry()
                    }
                    currentCoroutineContext().ensureActive()
                    zip.putNextEntry(ZipEntry(TempoExportData.DATA_FILENAME))
                    snapshotFile.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            currentCoroutineContext().ensureActive()
            _progress.value = ImportExportProgress("Validating archive...", 95, 100)
            validateBackupArchive(target)?.let { message ->
                target.delete()
                return@withContext ImportExportResult.Error(message)
            }
            _progress.value = ImportExportProgress("Export complete!", 100, 100)
            if (appearance !=
                null
            ) {
                result.copy(appearanceStatus = BackupAppearanceStatus.INCLUDED)
            } else {
                result
            }
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: Exception) {
            target.delete()
            Log.e(TAG, "Export failed", e)
            ImportExportResult.Error("Export failed: ${e::class.java.simpleName}: ${e.message}", e)
        } finally {
            snapshotFile.delete()
        }
    }

    suspend fun importData(uri: Uri, conflictStrategy: ImportConflictStrategy): ImportExportResult =
        withContext(Dispatchers.IO) {
            val operationLease = operationGate.tryAcquire()
            if (operationLease == null) {
                return@withContext ImportExportResult.Error(
                    "Another backup/restore is already in progress. Please wait for it to finish."
                )
            }

            val stagingDbFile =
                File(context.cacheDir, "import_restore_${java.util.UUID.randomUUID()}.db")
            var stagingStore: RestoreStagingStore? = null
            var artworkStaging: RestoreArtworkStaging? = null

            try {
                val rows = RestoreStagingStore(stagingDbFile)
                stagingStore = rows
                val artwork =
                    RestoreArtworkStaging(context.cacheDir, File(context.filesDir, ALBUM_ART_DIR))
                artworkStaging = artwork

                _progress.value = ImportExportProgress("Reading backup file...", 0, 100, true)
                val archive = when (
                    val result = BackupArchiveReader(
                        context = context,
                        codec = codec
                    ).read(
                        uri = uri,
                        stagingStore = rows,
                        artworkStaging = artwork
                    )
                ) {
                    is BackupArchiveReader.Result.Error ->
                        return@withContext ImportExportResult.Error(result.message)
                    is BackupArchiveReader.Result.Success -> result
                }
                val data = archive.data
                val extractedImages = archive.extractedImages
                val pathMapping = archive.pathMapping
                Log.i(
                    TAG,
                    "Extracted ${extractedImages.size} images, staged " +
                        "${archive.stagedEventCount} events and " +
                        "${archive.stagedArchiveCount} archive rows"
                )

                val databaseRestore = postRestoreCoordinator.restoreLibrary {
                    BackupDatabaseRestorer(
                        database = database,
                        onProgress = { _progress.value = it }
                    ).restore(
                        data = data,
                        pathMapping = pathMapping,
                        stagingStore = rows,
                        conflictStrategy = conflictStrategy,
                        artworkStaging = artwork
                    )
                }

                val postRestore =
                    postRestoreCoordinator.complete(
                        data = data,
                        pathMapping = pathMapping,
                        conflictStrategy = conflictStrategy,
                        onProgress = { _progress.value = it }
                    )

                _progress.value = ImportExportProgress("Import complete!", 100, 100)

                ImportExportResult.Success(
                    tracksCount = databaseRestore.tracksAdded,
                    artistsCount = databaseRestore.artistsAdded,
                    albumsCount = databaseRestore.albumsAdded,
                    eventsCount = databaseRestore.events.newlyAdded,
                    eventsReplaced = databaseRestore.events.replaced,
                    eventsSkipped = databaseRestore.events.skipped,
                    imagesCount = extractedImages.size,
                    appearanceStatus = postRestore.appearanceStatus,
                    warnings = postRestore.warnings
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                ImportExportResult.Error("Import failed: ${e.message}", e)
            } finally {
                runCatching { stagingStore?.closeAndDelete() }
                    .onFailure { Log.w(TAG, "Unable to clean restore row staging", it) }
                runCatching { artworkStaging?.close() }
                    .onFailure { Log.w(TAG, "Unable to clean restore artwork staging", it) }
                _progress.value = null
                operationLease.release()
            }
        }

    private fun collectImageUrls(
        tracks: List<Track>,
        artists: List<Artist>,
        albums: List<Album>,
        enrichedMetadata: List<EnrichedMetadata>
    ): Pair<List<String>, List<String>> {
        val localPaths = mutableSetOf<String>()
        val hotlinkUrls = mutableSetOf<String>()

        fun classify(url: String?) {
            url?.let {
                when {
                    it.startsWith("file://") -> localPaths.add(it)
                    it.startsWith("http://") || it.startsWith("https://") -> hotlinkUrls.add(it)
                }
            }
        }

        tracks.forEach { classify(it.albumArtUrl) }
        artists.forEach { classify(it.imageUrl) }
        albums.forEach { classify(it.artworkUrl) }

        enrichedMetadata.forEach { meta ->
            classify(meta.albumArtUrl)
            classify(meta.albumArtUrlSmall)
            classify(meta.albumArtUrlLarge)
            classify(meta.spotifyArtistImageUrl)
            classify(meta.iTunesArtistImageUrl)
            classify(meta.deezerArtistImageUrl)
            classify(meta.lastFmArtistImageUrl)
        }

        return localPaths.toList() to hotlinkUrls.toList()
    }

    private fun resolveExportableLocalImage(fileUri: String): File? {
        if (!fileUri.startsWith("file://")) return null

        val file = File(fileUri.removePrefix("file://"))
        if (!file.exists() || !file.isFile) return null

        val canonicalFile = file.canonicalFile
        val allowedRoots = listOf(context.filesDir, context.cacheDir).map { it.canonicalFile }
        val isAllowed = allowedRoots.any { root ->
            canonicalFile.path == root.path ||
                canonicalFile.path.startsWith(root.path + File.separator)
        }
        if (!isAllowed) return null
        if (canonicalFile.length() > BackupArchivePolicy.MAX_BUNDLED_IMAGE_BYTES) {
            throw IOException(
                "A bundled image exceeds the backup size limit. Turn off Include local images or reduce the image size."
            )
        }
        return canonicalFile
    }

    /**
     * Post-write integrity check: the archive must be a readable ZIP that
     * actually contains data.json. Returns null when valid, otherwise a
     * human-readable failure reason.
     */
    private fun validateBackupArchive(file: File): String? = try {
        java.util.zip.ZipFile(file).use { zip ->
            if (zip.getEntry(TempoExportData.DATA_FILENAME) == null) {
                "Backup archive is missing its data payload"
            } else {
                null
            }
        }
    } catch (e: Exception) {
        "Backup archive failed validation: ${e.message}"
    }
}

/**
 * Single-owner gate for the singleton import/export manager.
 *
 * A lease can release the gate only once. Keeping the lease in the public
 * operation prevents a nested helper from accidentally clearing the shared
 * gate while its caller is still copying a staged archive to the destination.
 */
internal class ImportExportOperationGate {
    private val active = AtomicBoolean(false)

    fun tryAcquire(): Lease? = if (active.compareAndSet(false, true)) Lease(this) else null

    private fun release() {
        active.set(false)
    }

    class Lease internal constructor(private val owner: ImportExportOperationGate) {
        private val released = AtomicBoolean(false)

        fun release() {
            if (released.compareAndSet(false, true)) owner.release()
        }
    }
}

internal fun remapRestoredImageUrl(
    exportedUrl: String?,
    pathMapping: Map<String, String>
): String? {
    if (exportedUrl.isNullOrBlank()) return exportedUrl
    if (exportedUrl.startsWith("content://")) {
        // Content-provider grants are device/session specific and are not
        // transferable through a Tempo backup.
        return null
    }
    if (!exportedUrl.startsWith("file://")) return exportedUrl

    // file:// paths are device-private. They are usable after restore only when
    // the corresponding image was actually bundled and extracted successfully.
    return pathMapping[exportedUrl]
}

internal fun resolveRestoredTrackArtwork(
    albumArtSource: AlbumArtSource?,
    metadataArtUrl: String?,
    trackArtUrl: String?
): String? = when (albumArtSource) {
    AlbumArtSource.USER_RESET -> null
    AlbumArtSource.USER_SELECTED ->
        metadataArtUrl?.takeIf { it.isNotBlank() }
            ?: trackArtUrl?.takeIf { it.isNotBlank() }
    else ->
        when {
            isLocalBackupArtwork(trackArtUrl) -> trackArtUrl
            !metadataArtUrl.isNullOrBlank() -> metadataArtUrl
            else -> trackArtUrl?.takeIf { it.isNotBlank() }
        }
}

internal fun resolveRestoredProfileImagePath(
    exportedProfileImagePath: String?,
    pathMapping: Map<String, String>
): String? {
    if (exportedProfileImagePath.isNullOrBlank()) return null
    // A legitimate exported profile image is always a file:// URI inside the
    // app's private storage (ProfileIdentityManager.updateProfileImage only ever
    // saves that form, and the export bundles + remaps it via the image
    // manifest). A backup file is untrusted input, so any other value — an
    // http(s) URL, a content:// URI, or an arbitrary device path — is discarded
    // instead of being persisted as-is.
    if (!exportedProfileImagePath.startsWith("file://")) return null
    return pathMapping[exportedProfileImagePath]
}
