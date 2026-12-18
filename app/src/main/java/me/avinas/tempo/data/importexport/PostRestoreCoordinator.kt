package me.avinas.tempo.data.importexport

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import me.avinas.tempo.data.profile.ProfileIdentityManager
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.ui.appearance.AppearancePreferencesRepository
import me.avinas.tempo.worker.PostRestoreCacheWorker
import me.avinas.tempo.worker.RestoreCachePlan

/**
 * Owns the non-Room phase after a backup transaction commits.
 *
 * Profile identity and Appearance Studio use separate persistence systems, so they cannot be
 * atomically committed with Room. This coordinator makes that boundary explicit: the library
 * restore is already durable, post-commit failures are reported as warnings, and cache work is
 * derived only from allow-listed URLs.
 */
@Singleton
class PostRestoreCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val profileIdentityManager: ProfileIdentityManager,
    private val appearanceRepository: AppearancePreferencesRepository,
    private val statsRepository: StatsRepository
) {
    data class Outcome(
        val appearanceStatus: BackupAppearanceStatus,
        val warnings: List<BackupRestoreWarning>
    )

    /**
     * Invalidate and notify on every exit from the Room restore attempt, including
     * cancellation after commit. This is intentionally non-suspending cleanup: the caller
     * may already be cancelled when Room returns. Metadata-only restores also need it.
     */
    internal suspend fun <T> restoreLibrary(restore: suspend () -> T): T =
        restoreWithStatsInvalidation(
            statsRepository::invalidateCache,
            statsRepository::notifyMetadataUpdate,
            restore
        )

    suspend fun complete(
        data: TempoExportData,
        pathMapping: Map<String, String>,
        conflictStrategy: ImportConflictStrategy,
        onProgress: (ImportExportProgress) -> Unit
    ): Outcome {
        val warnings = mutableListOf<BackupRestoreWarning>()

        if (conflictStrategy == ImportConflictStrategy.REPLACE) {
            try {
                val restoredName = data.userName?.takeIf { it.isNotBlank() }
                if (restoredName != null) {
                    profileIdentityManager.updateUserName(restoredName)
                }
                // Older backups didn't carry an avatar field at all. A nonblank
                // but unavailable image is not an explicit request to clear it.
                if (data.version >= 9) {
                    val incoming = data.userProfileImagePath
                    val restored = resolveRestoredProfileImagePath(incoming, pathMapping)
                    if (!incoming.isNullOrBlank() && restored == null) {
                        warnings += BackupRestoreWarning.PROFILE_IDENTITY
                    } else {
                        profileIdentityManager.restoreProfileImagePath(restored)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Library restored but profile identity could not be restored", failure)
                warnings += BackupRestoreWarning.PROFILE_IDENTITY
            }
        }

        val appearanceRestored =
            try {
                data.appearance?.let {
                    appearanceRepository.restoreBackup(
                        it,
                        replace = conflictStrategy == ImportConflictStrategy.REPLACE
                    )
                } ?: false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Library restored but appearance settings could not be written", failure)
                warnings += BackupRestoreWarning.APPEARANCE
                false
            }

        val cacheableHotlinks = RestoreCachePlan.eligible(data.hotlinkedUrls)
        val droppedHotlinks = data.hotlinkedUrls.size - cacheableHotlinks.size
        if (droppedHotlinks > 0) {
            Log.w(
                TAG,
                "Dropped $droppedHotlinks ineligible, duplicate or excess hotlinked URLs from restored backup"
            )
        }
        if (cacheableHotlinks.isNotEmpty()) {
            try {
                onProgress(ImportExportProgress("Scheduling image cache...", 95, 100))
                PostRestoreCacheWorker.schedule(context, cacheableHotlinks)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Library restored but image pre-cache could not be scheduled", failure)
                warnings += BackupRestoreWarning.IMAGE_CACHE
            }
        }

        return Outcome(
            appearanceStatus =
            if (appearanceRestored) {
                BackupAppearanceStatus.RESTORED
            } else {
                BackupAppearanceStatus.UNCHANGED
            },
            warnings = warnings.toList()
        )
    }

    private companion object {
        const val TAG = "PostRestoreCoordinator"
    }
}

/** Keep the cache boundary independent of optional post-commit side effects. */
internal suspend fun <T> restoreWithStatsInvalidation(
    invalidate: () -> Unit,
    notifyMetadataUpdate: () -> Unit,
    restore: suspend () -> T
): T = try {
    restore()
} finally {
    invalidate()
    notifyMetadataUpdate()
}
