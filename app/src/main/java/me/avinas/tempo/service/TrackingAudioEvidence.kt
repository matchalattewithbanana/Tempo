package me.avinas.tempo.service

/**
 * Compares Android's aggregate music activity with listener connectivity. Activity alone
 * never identifies a track or proves that Tempo missed a listen.
 */
internal class TrackingAudioEvidence(private val record: (TrackingTrace.Event) -> Unit) {
    private var previous: Observation? = null

    @Synchronized
    fun sample(
        musicActive: Boolean,
        listenerConnected: Boolean,
        hasPlayingSession: Boolean = false
    ) {
        val current = Observation(musicActive, listenerConnected, hasPlayingSession)
        val last = previous
        previous = current

        if (last?.musicActive != musicActive) {
            record(
                if (musicActive) {
                    TrackingTrace.Event.MUSIC_ACTIVE
                } else {
                    TrackingTrace.Event.MUSIC_INACTIVE
                }
            )
        }

        val wasUncovered = last?.duringDisconnect == true
        if (wasUncovered != current.duringDisconnect) {
            record(
                if (current.duringDisconnect) {
                    TrackingTrace.Event.MUSIC_DURING_DISCONNECT
                } else {
                    TrackingTrace.Event.MUSIC_DURING_DISCONNECT_ENDED
                }
            )
        }

        val wasWithoutSession = last?.withoutSession == true
        if (wasWithoutSession != current.withoutSession) {
            record(
                if (current.withoutSession) {
                    TrackingTrace.Event.MUSIC_WITHOUT_SESSION
                } else {
                    TrackingTrace.Event.MUSIC_WITHOUT_SESSION_ENDED
                }
            )
        }
    }

    private data class Observation(
        val musicActive: Boolean,
        val listenerConnected: Boolean,
        val hasPlayingSession: Boolean
    ) {
        val duringDisconnect get() = musicActive && !listenerConnected
        val withoutSession get() = musicActive && listenerConnected && !hasPlayingSession
    }
}
