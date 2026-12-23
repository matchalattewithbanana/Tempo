package me.avinas.tempo.service

import kotlinx.coroutines.CancellationException

/** Keep a transient polling failure from permanently ending the tracking poller. */
internal inline fun trackingPollInterval(
    retryIntervalMs: Long,
    poll: () -> Long,
    onFailure: (Exception) -> Unit
): Long = try {
    poll()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    onFailure(failure)
    retryIntervalMs
}
