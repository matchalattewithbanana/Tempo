package me.avinas.tempo.ui.home

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException

/** A section failure must not cancel independent dashboard publishers. */
internal class HomeSectionFailures {
    private val first = AtomicReference<Exception?>(null)

    suspend fun capture(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            first.compareAndSet(null, failure)
        }
    }

    fun throwIfFailed() {
        first.get()?.let { throw it }
    }
}
