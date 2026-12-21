package me.avinas.tempo.ui.state

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.R
import me.avinas.tempo.ui.components.LoadErrorNotice

/** Status rows leave the screen's keyed content and independent paging controls intact. */
internal fun LazyListScope.screenStateItems(
    state: UiState<*>,
    loadingKey: String,
    errorKey: String,
    emptyKey: String,
    retry: () -> Unit,
    skeleton: @Composable () -> Unit,
    empty: @Composable () -> Unit
) {
    when (state) {
        UiState.Loading -> item(key = loadingKey) { skeleton() }
        UiState.Empty -> item(key = emptyKey) { empty() }
        is UiState.Content<*> -> Unit
        is UiState.Partial<*> -> item(key = errorKey) {
            LoadErrorNotice(stringResource(state.issue.message), retry)
        }
        is UiState.Error -> item(key = errorKey) {
            LoadErrorNotice(stringResource(state.issue.message), retry)
        }
        UiState.Offline -> item(key = errorKey) {
            LoadErrorNotice(stringResource(R.string.ui_offline), retry)
        }
        is UiState.PermissionNeeded -> item(key = errorKey) {
            LoadErrorNotice(
                message = stringResource(state.explanation),
                onRetry = state.request,
                actionLabel = stringResource(state.action)
            )
        }
    }
}
