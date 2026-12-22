package me.avinas.tempo.service

import java.io.Writer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-local, explicitly enabled telemetry. No strings from media apps enter the trace. */
internal class TrackingTrace(private val clock: PlaybackClock, private val capacity: Int = 1_024) {
    init {
        require(capacity > 0)
    }

    enum class Event {
        SERVICE_STARTED,
        SERVICE_STOPPED,
        LISTENER_CONNECTED,
        LISTENER_DISCONNECTED,
        LISTENER_REBIND,
        NOTIFICATION_POSTED,
        NOTIFICATION_REMOVED,
        PLAYER_STATE,
        PLAYER_METADATA_CHANGED,
        PLAYER_DESTROYED,
        LOW_BATTERY_PAUSE,
        CAPTURE_AVAILABLE,
        MUSIC_ACTIVE,
        MUSIC_INACTIVE,
        MUSIC_DURING_DISCONNECT,
        MUSIC_DURING_DISCONNECT_ENDED,
        PLAYER_OVERLAP,
        YOUTUBE_METADATA_CANDIDATE
    }

    private data class Record(
        val elapsedMs: Long,
        val wallDeltaMs: Long,
        val event: Event,
        val state: Int?,
        val positionMs: Long?,
        val speed: Float?
    )

    private val records = ArrayDeque<Record>()
    private val recording = MutableStateFlow(false)
    val enabled = recording.asStateFlow()
    private var startElapsedMs = 0L
    private var startWallMs = 0L
    private var dropped = 0L

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        if (enabled == recording.value) return
        records.clear()
        dropped = 0L
        startElapsedMs = clock.elapsedTimeMillis()
        startWallMs = clock.wallTimeMillis()
        recording.value = enabled
    }

    fun record(event: Event, state: Int? = null, positionMs: Long? = null, speed: Float? = null) {
        if (!recording.value) return
        synchronized(this) {
            if (!recording.value) return
            if (records.size == capacity) {
                records.removeFirst()
                dropped++
            }
            records.addLast(
                Record(
                    elapsedMs = (clock.elapsedTimeMillis() - startElapsedMs).coerceAtLeast(0L),
                    wallDeltaMs = clock.wallTimeMillis() - startWallMs,
                    event = event,
                    state = state,
                    positionMs = positionMs?.takeIf { it >= 0L },
                    speed = speed?.takeIf { it.isFinite() }
                )
            )
        }
    }

    fun writeTo(writer: Writer) {
        val (count, snapshot) = synchronized(this) { dropped to records.toList() }
        writer.appendLine("""{"version":1,"dropped":$count}""")
        for (record in snapshot) {
            writer.append(
                """{"elapsed_ms":${record.elapsedMs},"wall_delta_ms":${record.wallDeltaMs}"""
            )
            writer.append(""","event":"${record.event.name}"""")
            record.state?.let { writer.append(""","state":$it""") }
            record.positionMs?.let { writer.append(""","position_ms":$it""") }
            record.speed?.let { writer.append(""","speed":$it""") }
            writer.appendLine("}")
        }
    }

    companion object {
        val local = TrackingTrace(SystemPlaybackClock)
    }
}
