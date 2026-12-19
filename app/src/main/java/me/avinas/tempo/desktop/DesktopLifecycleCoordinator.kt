package me.avinas.tempo.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Serializes receiver lifecycle changes and blocks restoration after an unpair attempt. */
internal class DesktopLifecycleCoordinator {
    private val mutex = Mutex()
    private var restorationAllowed = true
    private var cleanupRequired = false

    suspend fun needsCleanup(): Boolean = mutex.withLock { cleanupRequired }

    suspend fun reconcile(safety: suspend () -> Unit = {}, action: suspend () -> Unit) =
        mutex.withLock {
            safety()
            if (restorationAllowed) action()
        }

    suspend fun <T> pair(rollback: suspend () -> Unit = {}, action: suspend () -> T): T =
        mutex.withLock {
            restorationAllowed = false
            try {
                val result = action()
                cleanupRequired = false
                restorationAllowed = true
                result
            } catch (failure: Throwable) {
                // Rollback must complete before another pairing can acquire the lock.
                withContext(NonCancellable) {
                    try {
                        rollback()
                    } catch (cleanupFailure: Throwable) {
                        cleanupRequired = true
                        if (cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
                    }
                }
                throw failure
            }
        }

    suspend fun unpair(deactivate: suspend () -> Unit, unregister: () -> Unit, stop: () -> Unit) {
        // Once requested, finish local shutdown even if the caller is cancelled while waiting
        // for the lifecycle lock or while persistence is in progress.
        withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                restorationAllowed = false
                cleanupRequired = true
                shutdown(deactivate, unregister, stop)
                cleanupRequired = false
            }
        }
        currentCoroutineContext().ensureActive()
    }

    companion object {
        suspend fun shutdown(
            deactivate: suspend () -> Unit,
            unregister: () -> Unit,
            stop: () -> Unit
        ) {
            var failure: Throwable? = null
            suspend fun attempt(action: suspend () -> Unit) {
                try {
                    action()
                } catch (error: Throwable) {
                    if (failure == null) {
                        failure = error
                    } else if (failure !== error) {
                        failure?.addSuppressed(error)
                    }
                }
            }
            attempt { deactivate() }
            attempt { unregister() }
            attempt { stop() }
            failure?.let { throw it }
        }
    }
}
