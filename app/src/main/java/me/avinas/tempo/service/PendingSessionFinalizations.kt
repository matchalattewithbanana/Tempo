package me.avinas.tempo.service

import java.util.concurrent.ConcurrentHashMap

/**
 * Owns ended sessions until their finalization is accepted by the tracking manager
 * or rejected by tracking policy. Cancellation or failure leaves them recoverable.
 */
internal class PendingSessionFinalizations {
    private val sessions = ConcurrentHashMap<String, PlaybackSession>()

    fun register(session: PlaybackSession): Boolean =
        sessions.putIfAbsent(session.sessionId, session) == null

    fun complete(session: PlaybackSession) {
        sessions.remove(session.sessionId, session)
    }

    fun including(active: Collection<PlaybackSession>): List<PlaybackSession> =
        (sessions.values.toList() + active).distinctBy { it.sessionId }
}
