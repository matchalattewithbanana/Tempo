package me.avinas.tempo.data.remote.spotify

internal const val SPOTIFY_REQUEST_INTERVAL_MINUTES = 120L
private const val INTERVAL_MS = SPOTIFY_REQUEST_INTERVAL_MINUTES * 60_000L

internal data class SpotifyQuotaDeadline(val wall: Long, val elapsed: Long, val bootCount: Int)

internal class SpotifyRequestBudget(
    private val readDeadline: () -> SpotifyQuotaDeadline?,
    private val writeDeadline: (SpotifyQuotaDeadline) -> Boolean,
    private val nowMs: () -> Long,
    private val elapsedMs: () -> Long,
    private val bootCount: Int
) {
    private var localDeadline = 0L

    @Synchronized
    fun remaining(): Long {
        val elapsed = elapsedMs()
        return maxOf(0L, remainingPersisted(nowMs(), elapsed), localDeadline - elapsed)
    }

    @Synchronized
    fun reserve(): Long {
        val now = nowMs()
        val elapsed = elapsedMs()
        val wait = maxOf(remainingPersisted(now, elapsed), localDeadline - elapsed)
        if (wait > 0L) return wait

        // Persist before the request is sent so restarting or reconnecting does not reset quota.
        localDeadline = elapsed + INTERVAL_MS
        return if (writeDeadline(
                SpotifyQuotaDeadline(now + INTERVAL_MS, localDeadline, bootCount)
            )
        ) {
            0L
        } else {
            INTERVAL_MS
        }
    }

    @Synchronized
    fun extendForRetryAfter(seconds: Long) {
        if (seconds <= 0L) return
        val delay = seconds.coerceAtMost(Long.MAX_VALUE / 2_000L) * 1_000L
        val now = nowMs()
        val elapsed = elapsedMs()
        localDeadline = maxOf(localDeadline, elapsed + delay)
        if (delay > remainingPersisted(now, elapsed)) {
            writeDeadline(SpotifyQuotaDeadline(now + delay, elapsed + delay, bootCount))
        }
    }

    private fun remainingPersisted(now: Long, elapsed: Long): Long {
        val stored = readDeadline() ?: return 0L
        // Elapsed time is continuous across app restarts within the same Android boot.
        return if (bootCount >= 0 && stored.bootCount == bootCount) {
            stored.elapsed - elapsed
        } else {
            stored.wall - now
        }
    }
}
