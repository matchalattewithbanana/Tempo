package me.avinas.tempo.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.remote.spotify.SpotifyAuthManager
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.TempoStatus
import me.avinas.tempo.designsystem.TempoStatusChip
import me.avinas.tempo.designsystem.TempoTextField
import me.avinas.tempo.worker.SpotifyPollingWorker

private val clientIdPattern = Regex("[0-9a-fA-F]{32}")

internal fun validSpotifyClientId(input: String, fallback: String): Boolean =
    clientIdPattern.matches(input.ifEmpty { fallback })

@Composable
internal fun SpotifyConnectScreen(
    runtime: SettingsRuntimeStatus,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf(false) }
    fun perform(action: suspend () -> Int?) {
        if (busy) return
        busy = true
        feedback = null
        scope.launch {
            try {
                feedback = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ActivityNotFoundException) {
                feedback = R.string.settings_spotify_no_browser
            } catch (_: java.io.IOException) {
                feedback = R.string.settings_spotify_test_failed
            } catch (_: Exception) {
                feedback = R.string.spotify_secure_storage_unavailable
            } finally {
                busy = false
            }
        }
    }
    if (confirm) {
        TempoConfirmationDialog(
            title = stringResource(R.string.settings_disconnect_spotify_title),
            message = stringResource(R.string.settings_spotify_disconnect_message),
            confirmLabel = stringResource(R.string.spotify_disconnect_spotify),
            cancelLabel = stringResource(R.string.common_cancel),
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                perform {
                    viewModel.disconnectSpotify()
                    R.string.settings_spotify_reconnect_done
                }
            }
        )
    }
    SettingsSectionList(
        state = rememberLazyListState(),
        section = SettingsSection.CONNECTIONS,
        modifier = modifier.imePadding(),
        showHeader = false
    ) {
        item(key = "spotify-account") {
            Column(verticalArrangement = Arrangement.spacedBy(TempoSpacing.medium)) {
                TempoSettingsHeading(
                    stringResource(R.string.settings_spotify_service_title),
                    first = true
                )
                if (!runtime.spotifyAccountLoaded) {
                    Text(stringResource(R.string.ui_loading))
                } else if (runtime.spotifyConnected) {
                    TempoStatusChip(
                        TempoStatus.OK,
                        stringResource(R.string.settings_spotify_active)
                    )
                    TempoSettingsGroup {
                        TempoSettingsToggle(
                            title = stringResource(R.string.settings_spotify_history_verification),
                            subtitle = stringResource(
                                R.string.settings_spotify_history_verification_desc
                            ),
                            checked = uiState.spotifyApiOnlyMode,
                            onCheckedChange = viewModel::toggleSpotifyApiOnlyMode
                        )
                    }
                    if (uiState.spotifyApiOnlyMode) {
                        TempoActionButton(stringResource(R.string.settings_spotify_verify_now), {
                            SpotifyPollingWorker.syncNow(context)
                            feedback = R.string.settings_spotify_sync_requested
                        }, enabled = !busy)
                    }
                    TempoActionButton(stringResource(R.string.settings_spotify_test), {
                        perform {
                            if (viewModel.testSpotifyConnection()) {
                                R.string.settings_spotify_test_ok
                            } else {
                                R.string.settings_spotify_test_failed
                            }
                        }
                    }, busy = busy)
                    TempoActionButton(
                        stringResource(R.string.settings_spotify_reconnect),
                        {
                            confirm = true
                        },
                        priority = TempoActionPriority.TERTIARY,
                        enabled = !busy
                    )
                } else {
                    SpotifyClientForm(
                        saved = runtime.spotifyClientId,
                        busy = busy,
                        onEdit = { feedback = null },
                        onSave = { id ->
                            perform {
                                viewModel.saveSpotifyClientId(id)
                                R.string.settings_spotify_saved
                            }
                        },
                        onTest = {
                            perform {
                                val intent = viewModel.startSpotifyAuthorization()
                                if (intent != null) {
                                    context.startActivity(intent)
                                    null
                                } else {
                                    R.string.settings_spotify_client_id_required
                                }
                            }
                        }
                    )
                }
                feedback?.let {
                    Text(
                        stringResource(it),
                        Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyClientForm(
    saved: String,
    busy: Boolean,
    onEdit: () -> Unit,
    onSave: (String) -> Unit,
    onTest: () -> Unit
) {
    val context = LocalContext.current
    val fallback = SpotifyAuthManager.CLIENT_ID
    var input by remember(saved) { mutableStateOf(saved) }
    val valid = validSpotifyClientId(input, fallback)
    val edit: (String) -> Unit = {
        input = it.trim()
        onEdit()
    }
    TempoTextField(
        value = input,
        onValueChange = edit,
        label = stringResource(R.string.settings_spotify_client_id_label),
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy,
        errorMessage = if (valid ||
            input.isEmpty()
        ) {
            null
        } else {
            stringResource(R.string.settings_spotify_client_id_required)
        }
    )
    Text(
        stringResource(R.string.settings_spotify_client_id_help),
        style = MaterialTheme.typography.bodyMedium
    )
    if (validSpotifyClientId("", fallback)) {
        Text(
            stringResource(R.string.settings_spotify_default),
            style = MaterialTheme.typography.bodyMedium
        )
    }
    TempoActionButton(
        label = stringResource(R.string.settings_spotify_paste),
        onClick = {
            context.getSystemService(ClipboardManager::class.java)?.primaryClip
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.let { edit(it.toString()) }
        },
        priority = TempoActionPriority.TERTIARY,
        enabled = !busy
    )
    TempoActionButton(
        stringResource(R.string.settings_save),
        { onSave(input) },
        enabled = valid && input != saved && !busy
    )
    TempoActionButton(
        stringResource(R.string.settings_spotify_test),
        onTest,
        priority = TempoActionPriority.SECONDARY,
        enabled = valid && input == saved && !busy
    )
}
