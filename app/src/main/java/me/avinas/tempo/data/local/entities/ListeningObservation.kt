package me.avinas.tempo.data.local.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.security.MessageDigest
import me.avinas.tempo.data.local.ListeningEventReconciliation
import me.avinas.tempo.data.local.ListeningImportPolicy

/**
 * Actual source evidence associated with one counted event. Multiple owners of
 * an identical observation remain representable: ambiguity is not proof that
 * either counted event should be removed. No inferred historical claims.
 */
@Entity(
    tableName = "listening_observations",
    primaryKeys = ["event_id", "observation_key"],
    foreignKeys = [
        ForeignKey(
            entity = ListeningEvent::class,
            parentColumns = ["id"],
            childColumns = ["event_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Track::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["observation_key"]), Index(value = ["track_id"])]
)
data class ListeningObservation(
    @ColumnInfo(name = "event_id") val eventId: Long,
    @ColumnInfo(name = "observation_key") val observationKey: String,
    @ColumnInfo(name = "track_id") val trackId: Long,
    val source: String,
    val timestamp: Long,
    val duration: Long,
    @ColumnInfo(name = "end_timestamp") val endTimestamp: Long?,
    @ColumnInfo(name = "session_id") val sessionId: String?
) {
    internal fun toObservation() = ListeningEventReconciliation.observationKey(
        trackId,
        ListeningImportPolicy.Play(timestamp, endTimestamp, duration, source, sessionId)
    )

    internal companion object {
        fun from(
            eventId: Long,
            observation: ListeningEventReconciliation.Observation
        ): ListeningObservation {
            val play = observation.play
            return ListeningObservation(
                eventId,
                key(observation),
                observation.trackId,
                play.source,
                play.timestamp,
                play.duration,
                play.endTimestamp,
                play.sessionId
            )
        }

        /** Local key, recomputed after track remapping; null and empty are distinct. */
        fun key(observation: ListeningEventReconciliation.Observation): String {
            val play = observation.play
            val fields =
                listOf(
                    observation.trackId.toString(),
                    play.source,
                    play.timestamp.toString(),
                    play.duration.toString(),
                    play.endTimestamp?.toString(),
                    play.sessionId
                )
            val framed = fields.joinToString("") { value ->
                if (value == null) "-1:" else "${value.length}:$value"
            }
            val bytes = MessageDigest.getInstance(
                "SHA-256"
            ).digest(framed.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}
