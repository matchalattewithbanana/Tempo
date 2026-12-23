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
        SESSION_STARTED,
        SESSION_PAUSED,
        SESSION_RESUMED,
        SESSION_FINALIZED,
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
        ON_BATTERY,
        EXTERNAL_POWER,
        LOW_BATTERY_PAUSE,
        CAPTURE_AVAILABLE,
        MUSIC_ACTIVE,
        MUSIC_INACTIVE,
        MUSIC_DURING_DISCONNECT,
        MUSIC_DURING_DISCONNECT_ENDED,
        MUSIC_WITHOUT_SESSION,
        MUSIC_WITHOUT_SESSION_ENDED,
        PLAYER_OVERLAP,
        YOUTUBE_METADATA_CANDIDATE
    }

    private data class Record(
        val elapsedMs: Long,
        val wallDeltaMs: Long,
        val event: Event,
        val state: Int?,
        val positionMs: Long?,
        val session: Long?,
        val durationMs: Long?,
        val remote: Boolean?,
        val muted: Boolean?,
        val speed: Float?
    )

    data class Summary(
        val disconnects: Long = 0,
        val musicGaps: Long = 0,
        val finalized: Long = 0,
        val dropped: Long = 0
    )

    class Handle(val generation: Long, val number: Long)

    private var generation = 0L
    private var sequence = 0L
    private val totals = MutableStateFlow(Summary())
    val summary = totals.asStateFlow()

    @Synchronized
    fun startSession(playing: Boolean, recoveredMs: Long): Handle? {
        if (!recording.value) return null
        val handle = Handle(generation, ++sequence)
        record(
            Event.SESSION_STARTED,
            state = if (playing) 1 else 0,
            handle = handle,
            durationMs = recoveredMs
        )
        return handle
    }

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
        generation++
        sequence = 0L
        totals.value = Summary()
        dropped = 0L
        startElapsedMs = clock.elapsedTimeMillis()
        startWallMs = clock.wallTimeMillis()
        recording.value = enabled
    }

    fun record(
        event: Event,
        state: Int? = null,
        positionMs: Long? = null,
        speed: Float? = null,
        handle: Handle? = null,
        durationMs: Long? = null,
        remote: Boolean? = null,
        muted: Boolean? = null
    ) {
        if (!recording.value) return
        synchronized(this) {
            if (!recording.value) return
            if (handle != null && handle.generation != generation) return
            if (records.size == capacity) {
                records.removeFirst()
                dropped++
            }
            val previous = totals.value
            totals.value = previous.copy(
                disconnects =
                previous.disconnects + if (event == Event.LISTENER_DISCONNECTED) 1 else 0,
                musicGaps =
                previous.musicGaps + if (event == Event.MUSIC_DURING_DISCONNECT) 1 else 0,
                finalized = previous.finalized + if (event == Event.SESSION_FINALIZED) 1 else 0,
                dropped = dropped
            )
            records.addLast(
                Record(
                    elapsedMs = (clock.elapsedTimeMillis() - startElapsedMs).coerceAtLeast(0L),
                    wallDeltaMs = clock.wallTimeMillis() - startWallMs,
                    event = event,
                    session = handle?.number,
                    durationMs = durationMs,
                    remote = remote,
                    muted = muted,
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
            record.session?.let { writer.append(""","session":$it""") }
            record.durationMs?.let { writer.append(""","duration_ms":$it""") }
            record.remote?.let { writer.append(""","remote":$it""") }
            record.muted?.let { writer.append(""","muted":$it""") }
            record.speed?.let { writer.append(""","speed":$it""") }
            writer.appendLine("}")
        }
    }

    companion object {
        val local = TrackingTrace(SystemPlaybackClock)
    }
}
