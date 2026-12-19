package me.avinas.tempo.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.google.common.util.concurrent.ListenableFuture
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import me.avinas.tempo.data.remote.spotify.SPOTIFY_REQUEST_INTERVAL_MINUTES
import me.avinas.tempo.data.spotify.SpotifyImportService

/**
 * SpotifyPollingWorker periodically fetches recently played tracks from Spotify
 * when Spotify history sync is enabled.
 *
 * This worker requests a 120-minute cadence (WorkManager minimum is 15 minutes) and uses a bounded, cursor-based recent-playback request. Spotify's
 * 50-item response window may omit plays after long offline gaps.
 */
@HiltWorker
class SpotifyPollingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val spotifyImportService: SpotifyImportService
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "SpotifyPollingWorker"
        private const val WORK_NAME = "spotify_polling"
        private const val SYNC_NOW_NAME = "spotify_sync_now"

        /**
         * Schedule periodic polling when Spotify history sync is enabled.
         * Requests a 120-minute interval; Android may defer execution.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED) // Need network for API calls
                .setRequiresBatteryNotLow(true) // Be nice to battery
                .build()

            val workRequest = PeriodicWorkRequestBuilder<SpotifyPollingWorker>(
                SPOTIFY_REQUEST_INTERVAL_MINUTES,
                TimeUnit.MINUTES,
                5,
                TimeUnit.MINUTES // Flex interval
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE, // Replace if already scheduled
                workRequest
            )

            Log.i(TAG, "Spotify polling scheduled (120-minute intervals)")
        }

        /**
         * Queue an immediate sync after a user enables Spotify history sync.
         * Periodic WorkManager tasks can otherwise wait roughly 20 minutes or longer.
         */
        fun syncNow(context: Context, replaceExisting: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SpotifyPollingWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            val policy = if (replaceExisting) {
                ExistingWorkPolicy.REPLACE
            } else {
                ExistingWorkPolicy.KEEP
            }
            WorkManager.getInstance(context).enqueueUniqueWork(
                SYNC_NOW_NAME,
                policy,
                request
            )
        }

        /**
         * Cancel the periodic polling when mode is disabled.
         */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            WorkManager.getInstance(context).cancelUniqueWork(SYNC_NOW_NAME)
            Log.i(TAG, "Spotify polling cancelled")
        }

        /**
         * Check if polling is currently scheduled.
         */
        suspend fun isScheduled(context: Context): Boolean {
            val workInfos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WORK_NAME)
                .awaitResult()
            return workInfos.any {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
            }
        }
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Running Spotify polling")

        return try {
            // The settings path owns scheduling. A stale worker must never
            // cancel the unique name, which may now belong to a newer request.
            val result = spotifyImportService.pollRecentlyPlayed()

            if (result.quotaDeferred) {
                Log.i(TAG, "Spotify polling deferred to the next scheduled sync")
                Result.success()
            } else if (result.isSuccess) {
                Log.i(
                    TAG,
                    "Polling complete: ${result.eventsCreated} new events, ${result.duplicatesSkipped} duplicates"
                )
                Result.success()
            } else {
                val error = result.errors.firstOrNull() ?: "Unknown error"
                Log.e(TAG, "Polling failed: $error")

                // Retry on transient errors, fail on auth errors
                if (result.errors.isNotEmpty() && result.errors.all {
                        it.contains("history window is incomplete", ignoreCase = true)
                    }
                ) {
                    // Partial recent history was already imported. Retrying
                    // immediately cannot extend Spotify's accessible window;
                    // let the next 120-minute sync try normally.
                    Result.success()
                } else if (error.contains("session expired", ignoreCase = true) ||
                    error.contains("not connected", ignoreCase = true) ||
                    error.contains("authenticate", ignoreCase = true) ||
                    error.contains("API error: 401", ignoreCase = true) ||
                    error.contains("API error: 403", ignoreCase = true)
                ) {
                    Result.failure() // Don't retry auth issues
                } else {
                    Result.retry() // Retry network issues, etc.
                }
            }
        } catch (e: CancellationException) {
            // Cancellation is intentional on disconnect/disable or worker stop.
            // Do not turn it into a retrying background request.
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Polling failed with exception", e)
            Result.retry()
        }
    }
}

private suspend fun <T> ListenableFuture<T>.awaitResult(): T =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resume(get())
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            },
            java.util.concurrent.Executor { command -> command.run() }
        )
        continuation.invokeOnCancellation { cancel(true) }
    }
