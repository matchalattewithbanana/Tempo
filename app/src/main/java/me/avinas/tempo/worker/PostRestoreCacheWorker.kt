package me.avinas.tempo.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.*
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.size.Size
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import me.avinas.tempo.R
import me.avinas.tempo.utils.ForegroundNotificationGuard

/**
 * Worker to pre-cache hotlinked images after backup restore.
 *
 * Cache up to 200 distinct, eligible backup URLs in bounded sequential work items.
 * Additional images are cached on demand when the user navigates deeper.
 */
@HiltWorker
class PostRestoreCacheWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val imageLoader: ImageLoader,
    ) : CoroutineWorker(context, params) {
        companion object {
            private const val TAG = "PostRestoreCacheWorker"
            private const val KEY_URLS = "urls" // Kept for backward compatibility
            private const val KEY_FILE_PATH = "urls_file_path"
            private const val PARALLELISM = 4
            private const val NOTIFICATION_CHANNEL_ID = "restore_cache_worker"
            private const val NOTIFICATION_ID = 3003

            /** New restores use immutable, size-bounded WorkManager Data, not a shared file. */
            suspend fun schedule(context: Context, urls: List<String>) {
                val batches = RestoreCachePlan.batches(urls)
                if (batches.isEmpty()) return
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val requests = batches.map { batch ->
                    OneTimeWorkRequestBuilder<PostRestoreCacheWorker>()
                        .setInputData(Data.Builder().putStringArray(KEY_URLS, batch.toTypedArray()).build())
                        .setConstraints(constraints)
                        .addTag("post_restore_cache")
                        .build()
                }
                // A newer restore replaces the entire earlier chain. Sequential work
                // items keep global network parallelism at four without shared files.
                var chain = WorkManager.getInstance(context).beginUniqueWork(
                    "post_restore_cache", ExistingWorkPolicy.REPLACE, requests.first()
                )
                for (request in requests.drop(1)) chain = chain.then(request)
                chain.enqueue().await()
                Log.i(TAG, "Scheduled caching of ${batches.sumOf { it.size }} images")
            }
        }

        override suspend fun doWork(): Result =
            withContext(Dispatchers.IO) {
                val supplied = inputData.getStringArray(KEY_URLS)?.toList()
                    ?: readLegacyRestoreCacheUrls(applicationContext.cacheDir, inputData.getString(KEY_FILE_PATH))
                // Validate at execution too, including work persisted by older APKs.
                val urls = RestoreCachePlan.eligible(supplied)

                if (urls.isEmpty()) {
                    Log.i(TAG, "No URLs to cache")
                    return@withContext Result.success()
                }

                Log.i(TAG, "Starting pre-cache of ${urls.size} images")
                val successCount =
                    java.util.concurrent.atomic
                        .AtomicInteger(0)
                val failCount =
                    java.util.concurrent.atomic
                        .AtomicInteger(0)

                // Process in batches to avoid overwhelming the network
                urls.chunked(PARALLELISM).forEach { batch ->
                    batch
                        .map { url ->
                            async {
                                try {
                                    val request =
                                        ImageRequest
                                            .Builder(applicationContext)
                                            .data(url)
                                            .size(Size(1024, 1024))
                                            .precision(Precision.EXACT)
                                            .memoryCachePolicy(CachePolicy.DISABLED) // Only disk cache
                                            .diskCachePolicy(CachePolicy.ENABLED)
                                            .build()

                                    if (imageLoader.execute(request) is SuccessResult) {
                                        successCount.incrementAndGet()
                                    } else {
                                        failCount.incrementAndGet()
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (e: Exception) {
                                    Log.w(TAG, "Image pre-cache request failed", e)
                                    failCount.incrementAndGet()
                                }
                            }
                        }.awaitAll()

                    // Update progress
                    setProgress(
                        Data
                            .Builder()
                            .putInt("cached", successCount.get() + failCount.get())
                            .putInt("total", urls.size)
                            .build(),
                    )
                }

                Log.i(TAG, "Pre-cache complete: ${successCount.get()} success, ${failCount.get()} failed")

                Result.success(
                    Data
                        .Builder()
                        .putInt("success", successCount.get())
                        .putInt("failed", failCount.get())
                        .build(),
                )
            }

        /**
         * Required for expedited work on Android 10 (SDK 29).
         * Returns ForegroundInfo with notification when work runs as foreground service.
         */
        override suspend fun getForegroundInfo(): ForegroundInfo {
            val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val channel =
                NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Image Caching",
                    NotificationManager.IMPORTANCE_LOW,
                )
            notificationManager.createNotificationChannel(channel)

            val notification =
                NotificationCompat
                    .Builder(applicationContext, NOTIFICATION_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("Caching images")
                    .setContentText("Downloading album artwork...")
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setOngoing(true)
                    .build()

            return ForegroundNotificationGuard.postableForegroundInfo(
                context = applicationContext,
                notificationId = NOTIFICATION_ID,
                requestedChannelId = NOTIFICATION_CHANNEL_ID,
                notification = notification,
                logTag = TAG,
            )
        }
    }
