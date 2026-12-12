package me.avinas.tempo.service

import kotlinx.coroutines.CompletableDeferred

/**
 * Serializes persistence ownership across overlapping service lifetimes in one process.
 * Acquiring a ticket is nonblocking; only the IO workers await its predecessor.
 */
internal class TrackingPersistenceHandoff {
    private var tail = CompletableDeferred(Unit)

    @Synchronized
    fun acquire(): Ticket {
        val completion = CompletableDeferred<Unit>()
        val ticket = Ticket(tail, completion)
        tail = completion
        return ticket
    }

    internal class Ticket(
        private val predecessor: CompletableDeferred<Unit>,
        private val completion: CompletableDeferred<Unit>,
    ) {
        suspend fun awaitPreviousRun() = predecessor.await()

        /** Even an abandoned intermediate run cannot release a successor early. */
        fun finish() {
            predecessor.invokeOnCompletion { completion.complete(Unit) }
        }
    }
}
