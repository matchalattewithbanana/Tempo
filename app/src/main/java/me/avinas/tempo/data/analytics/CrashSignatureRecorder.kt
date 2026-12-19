package me.avinas.tempo.data.analytics

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import me.avinas.tempo.BuildConfig

/**
 * Records fatal crashes as reduced signatures, for the cases Play Console cannot see:
 * sideloaded builds, and crashes between Play's sampled, lagged reports.
 *
 * Only [CrashSignature] output is written — an obfuscated class plus one frame. The exception
 * message is never read, let alone stored, because messages routinely embed the notification
 * text Tempo parsed.
 *
 * The signature is written to a file at crash time (the process is dying, so no network call
 * or coroutine could complete) and reported on the next launch.
 */
@Singleton
class CrashSignatureRecorder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tracker: AnalyticsTracker
) {

    private val pendingLock = Any()
    private var recordedThisProcess = false

    private val pendingFile by lazy { AtomicFile(File(context.filesDir, FILE_NAME)) }

    /**
     * Installs the handler. Call this as early as possible in `Application.onCreate`.
     *
     * Does nothing in builds that cannot report, so a source or debug build runs no crash
     * handler of ours at all.
     */
    fun install() {
        if (!AnalyticsGate.isBuildConfigured(
                BuildConfig.ANALYTICS_ENDPOINT,
                BuildConfig.DEBUG,
                BuildConfig.ANALYTICS_DEBUG_PREVIEW
            )
        ) {
            return
        }

        // Refuse to install without something to delegate to. A handler that fails to
        // terminate the process would swallow crashes instead of reporting them, which is
        // far worse than having no handler at all.
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { persist(error) }
            previous.uncaughtException(thread, error)
        }
    }

    /** Reports a crash recorded by a previous run, if any. Safe to call on every start. */
    fun reportPending() {
        val event = synchronized(pendingLock) {
            // A new crash belongs to the next process, not this startup task.
            if (recordedThisProcess) return
            val file = pendingFile
            // AtomicFile may still have a recoverable backup after interrupted writes.
            val previous = try {
                file.openRead().use { readPendingCrash(it, BuildConfig.VERSION_NAME) }
            } catch (_: IOException) {
                // A temporary read failure is not proof that the record is invalid.
                // Leave it available for a future startup.
                return
            }
            file.delete()
            previous
        } ?: return

        // The tracker retains ownership of consent and event acceptance.
        runCatching { tracker.track(event) }
    }

    private fun persist(error: Throwable) {
        val (className, frame) = CrashSignature.of(error)
        synchronized(pendingLock) {
            recordedThisProcess = true
            val file = pendingFile
            val output = file.startWrite()
            try {
                output.write("$className\n$frame\n".toByteArray(Charsets.UTF_8))
                file.finishWrite(output)
            } catch (failure: Throwable) {
                file.failWrite(output)
                throw failure
            }
        }
    }

    private companion object {
        const val FILE_NAME = "pending_crash_signature"
    }
}
