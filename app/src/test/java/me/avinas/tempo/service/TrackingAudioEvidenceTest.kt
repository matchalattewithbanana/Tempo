package me.avinas.tempo.service

import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_ACTIVE
import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_DURING_DISCONNECT
import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_DURING_DISCONNECT_ENDED
import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_INACTIVE
import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_WITHOUT_SESSION
import me.avinas.tempo.service.TrackingTrace.Event.MUSIC_WITHOUT_SESSION_ENDED
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingAudioEvidenceTest {
    private val events = mutableListOf<TrackingTrace.Event>()
    private val evidence = TrackingAudioEvidence { events.add(it) }

    @Test
    fun `disconnect during music opens one marker and reconnect closes it`() {
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = true)
        evidence.sample(musicActive = true, listenerConnected = false)
        evidence.sample(musicActive = true, listenerConnected = false)
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = true)

        assertEquals(
            listOf(MUSIC_ACTIVE, MUSIC_DURING_DISCONNECT, MUSIC_DURING_DISCONNECT_ENDED),
            events
        )
    }

    @Test
    fun `music can begin and end before the listener returns`() {
        evidence.sample(musicActive = false, listenerConnected = false)
        events.clear()
        evidence.sample(musicActive = true, listenerConnected = false)
        evidence.sample(musicActive = false, listenerConnected = false)

        assertEquals(
            listOf(
                MUSIC_ACTIVE,
                MUSIC_DURING_DISCONNECT,
                MUSIC_INACTIVE,
                MUSIC_DURING_DISCONNECT_ENDED
            ),
            events
        )
    }

    @Test
    fun `reconnect without a tracked session closes disconnect and opens session observation`() {
        evidence.sample(musicActive = true, listenerConnected = false, hasPlayingSession = false)
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = false)
        evidence.sample(musicActive = false, listenerConnected = true, hasPlayingSession = false)
        assertEquals(
            listOf(
                MUSIC_ACTIVE,
                MUSIC_DURING_DISCONNECT,
                MUSIC_DURING_DISCONNECT_ENDED,
                MUSIC_WITHOUT_SESSION,
                MUSIC_INACTIVE,
                MUSIC_WITHOUT_SESSION_ENDED
            ),
            events
        )
    }

    @Test
    fun `music with connected listener but no session is diagnostic evidence only`() {
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = false)
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = false)
        evidence.sample(musicActive = true, listenerConnected = true, hasPlayingSession = true)
        assertEquals(
            listOf(MUSIC_ACTIVE, MUSIC_WITHOUT_SESSION, MUSIC_WITHOUT_SESSION_ENDED),
            events
        )
    }
}
