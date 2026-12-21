package me.avinas.tempo.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoCard

internal val LocalSetupPosition = staticCompositionLocalOf<Int?> { null }

@Composable
internal fun SetupProgress(position: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.setup_progress, position, 5),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun SetupChecklist(
    trackingReady: Boolean,
    batteryReady: Boolean,
    onStart: () -> Unit,
    onSkipIntro: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tasks = listOf(
        R.string.setup_task_intro to false,
        R.string.setup_task_privacy to false,
        R.string.permission_notification_title to trackingReady,
        R.string.setup_task_battery to batteryReady,
        R.string.settings_backup_restore to false
    )
    Column(
        modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.setup_checklist_title),
            style = MaterialTheme.typography.headlineLarge
        )
        tasks.forEachIndexed { index, (title, complete) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(title),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(
                        when {
                            complete -> R.string.setup_complete_status
                            index >= 3 -> R.string.setup_optional_status
                            else -> R.string.setup_pending_status
                        }
                    ),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Button(onClick = onStart) { Text(stringResource(R.string.common_continue)) }
        TextButton(onClick = onSkipIntro) { Text(stringResource(R.string.setup_skip_intro)) }
    }
}

@Composable
internal fun FinishSetupCard(onResume: () -> Unit, modifier: Modifier = Modifier) {
    TempoCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.setup_finish_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                stringResource(R.string.setup_finish_description),
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onResume) { Text(stringResource(R.string.setup_finish_title)) }
        }
    }
}
