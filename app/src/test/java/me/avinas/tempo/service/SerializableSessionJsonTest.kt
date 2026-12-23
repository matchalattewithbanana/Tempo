package me.avinas.tempo.service

import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SerializableSessionJsonTest {
    private val adapter = Moshi.Builder().build().adapter(SerializableSession::class.java)

    @Test
    fun legacySessionWithNullFieldsRoundTrips() {
        val json = """{"sessionId":"legacy","packageName":"player","trackId":null,""" +
            """"trackTitle":"Song","trackArtist":"Artist","trackAlbum":null,""" +
            """"startTimestamp":1000,"lastResumeTimestamp":2000,"totalPlayedMs":3000,""" +
            """"isPlaying":true,"pauseCount":1,"estimatedDurationMs":null}"""
        val session = requireNotNull(adapter.fromJson(json))
        assertEquals("legacy", session.sessionId)
        assertEquals(3_000L, session.totalPlayedMs)
        assertNull(session.trackId)
        assertNull(session.estimatedDurationMs)
        assertEquals(session, adapter.fromJson(adapter.toJson(session)))
    }

    @Test
    fun legacySessionWithoutNullableKeysStillLoads() {
        val json = """{"sessionId":"legacy","packageName":"player","trackTitle":"Song",""" +
            """"trackArtist":"Artist","startTimestamp":1000,"lastResumeTimestamp":2000,""" +
            """"totalPlayedMs":3000,"isPlaying":true,"pauseCount":1}"""
        val session = requireNotNull(adapter.fromJson(json))
        assertNull(session.trackId)
        assertNull(session.trackAlbum)
        assertNull(session.estimatedDurationMs)
    }
}
