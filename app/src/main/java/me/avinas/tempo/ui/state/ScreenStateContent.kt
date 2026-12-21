package me.avinas.tempo.ui.state

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.ui.components.LoadErrorNotice

@Composable
internal fun <T> ScreenStateContent(
    state: UiState<T>,
    retry: () -> Unit,
    loading: @Composable () -> Unit,
    empty: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    Box(modifier.fillMaxSize()) {
        when (state) {
            UiState.Loading -> loading()
            UiState.Empty -> empty()
            is UiState.Content -> content(state.data)
            is UiState.Error -> ScreenStateNotice(
                state.issue.message,
                retry,
                Modifier.align(Alignment.Center)
            )
            is UiState.Partial -> Column {
                LoadErrorNotice(stringResource(state.issue.message), retry)
                Box(Modifier.weight(1f)) { content(state.data) }
            }
            UiState.Offline -> ScreenStateNotice(
                R.string.ui_offline,
                retry,
                Modifier.align(Alignment.Center)
            )
            is UiState.PermissionNeeded -> Box(Modifier.align(Alignment.Center)) {
                LoadErrorNotice(
                    stringResource(state.explanation),
                    state.request,
                    stringResource(state.action)
                )
            }
        }
    }
}

@Composable
internal fun ScreenStateNotice(
    @StringRes message: Int,
    retry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier) { LoadErrorNotice(stringResource(message), retry) }
}

@Composable
internal fun ScreenStateEmpty(@StringRes message: Int, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(24.dp)
        )
    }
}
