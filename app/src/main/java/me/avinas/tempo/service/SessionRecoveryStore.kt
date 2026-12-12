package me.avinas.tempo.service

import android.content.Context
import android.util.JsonWriter
import java.io.Writer
import java.util.UUID

/** Only quarantined session payloads; active recovery and offline plays are out of scope. */
internal class SessionRecoveryStore(context: Context) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    fun count(): Int = prefs.all.keys.count { it.startsWith(PREFIX) }

    fun preserve(raw: String) {
        check(prefs.edit().putString(PREFIX + UUID.randomUUID(), raw).remove(ACTIVE_KEY).commit()) {
            "Unable to preserve unreadable session journal"
        }
    }

    /** Export a stable snapshot, preserving even malformed JSON as escaped strings. */
    fun exportTo(writer: Writer) {
        val snapshot = prefs.all.filterKeys { it.startsWith(PREFIX) }.toSortedMap()
        val json = JsonWriter(writer)
        json.beginObject()
        json.name("format").value("tempo-session-recovery-v1")
        json.name("payloads").beginArray()
        for (payload in snapshot.values) {
            check(payload is String) { "Unexpected recovery record type" }
            json.value(payload)
        }
        json.endArray()
        json.endObject()
        json.flush()
    }

    /** Remove only the quarantine entries observed at the start of this action. */
    fun discard() {
        val keys = prefs.all.keys.filter { it.startsWith(PREFIX) }
        if (keys.isEmpty()) return
        val edit = prefs.edit()
        keys.forEach { edit.remove(it) }
        check(edit.commit()) { "Unable to discard session recovery data" }
    }

    companion object {
        const val PREFS_NAME = "tempo_session_persistence"
        const val ACTIVE_KEY = "active_sessions"
        private const val PREFIX = "quarantined_sessions_"
    }
}
