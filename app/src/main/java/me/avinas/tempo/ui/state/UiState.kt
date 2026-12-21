package me.avinas.tempo.ui.state

import androidx.annotation.StringRes
import me.avinas.tempo.R

internal enum class LoadIssue(@get:StringRes val message: Int) {
    HOME(R.string.home_load_failed),
    HOME_SECTIONS(R.string.home_partial_load_failed),
    HISTORY(R.string.history_load_failed),
    DETAILS(R.string.phase3_details_load_failed),
    PROFILE(R.string.phase3_profile_load_failed),
    SPOTLIGHT(R.string.phase3_spotlight_load_failed),
    STATS(R.string.stats_load_failed),
    REFRESH(R.string.listen_refresh_failed)
}

internal sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Content<T>(val data: T) : UiState<T>
    data class Error(val issue: LoadIssue) : UiState<Nothing>
    data object Offline : UiState<Nothing>
    data class PermissionNeeded(
        @get:StringRes val explanation: Int,
        @get:StringRes val action: Int,
        val request: () -> Unit
    ) : UiState<Nothing>

    data class Partial<T>(val data: T, val issue: LoadIssue) : UiState<T>
}

/** A retry hides stale errors, never a snapshot the user can still read. */
internal fun <T : Any> resolveUiState(
    snapshot: T?,
    loading: Boolean,
    failed: Boolean,
    failure: LoadIssue,
    partial: LoadIssue = LoadIssue.REFRESH
): UiState<T> = when {
    snapshot != null && failed && !loading -> UiState.Partial(snapshot, partial)
    snapshot != null -> UiState.Content(snapshot)
    loading -> UiState.Loading
    failed -> UiState.Error(failure)
    else -> UiState.Empty
}
