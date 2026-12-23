package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonClass

/**
 * Portable source evidence. A track reference is relative to the backup, never
 * a local database ID or a persisted observation hash after restore.
 */
@JsonClass(generateAdapter = true)
data class BackupListeningObservation(
    val trackId: Long,
    val source: String,
    val timestamp: Long,
    val duration: Long,
    val endTimestamp: Long?,
    val sessionId: String?
)
