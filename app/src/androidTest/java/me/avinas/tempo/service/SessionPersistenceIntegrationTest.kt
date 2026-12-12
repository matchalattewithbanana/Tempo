package me.avinas.tempo.service

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionPersistenceIntegrationTest {
    @Test fun malformedJournalIsPreservedAndDoesNotBlockNewCheckpoints() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "session-test-" + UUID.randomUUID()
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(nameIgnored: String, mode: Int): SharedPreferences =
                context.getSharedPreferences(name, mode)
        }
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val storage = SessionPersistence(isolated)
            for (raw in listOf("{broken", "null", "[null]", "[{}]")) {
                assertTrue(prefs.edit().putString("active_sessions", raw).commit())
                assertTrue(storage.loadSessions().isEmpty())
                assertFalse(prefs.contains("active_sessions"))
                assertTrue(prefs.all.any { (key, value) ->
                    key.startsWith("quarantined_sessions_") && value == raw
                })
            }
            val now = System.currentTimeMillis()
            val live = SessionState("live", "player", 1L, "Song", "Artist", null,
                now, now, 60_000L, false, 0, null)
            storage.saveSessions(mapOf(live.sessionId to live))
            assertEquals(listOf(live), storage.loadSessions())
            storage.clearSessions()
            assertTrue(storage.loadSessions().isEmpty())
            assertEquals(4, prefs.all.keys.count { it.startsWith("quarantined_sessions_") })
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
