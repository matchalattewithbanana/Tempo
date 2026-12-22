package me.avinas.tempo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoIcons
import me.avinas.tempo.designsystem.TempoSettingsCookie
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsHeader
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsSectionHeader
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.TempoStatus
import me.avinas.tempo.designsystem.TempoStatusChip
import me.avinas.tempo.ui.components.tempoTileSwatch
import me.avinas.tempo.utils.OemBackgroundHelper

/**
 * Background Protection Settings Screen.
 *
 * Guides Xiaomi/MIUI/HyperOS users through required settings
 * to prevent the app from being killed in the background.
 *
 * Based on https://dontkillmyapp.com/xiaomi recommendations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundProtectionScreen(onNavigateBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Device info (static - doesn't change)
    val isXiaomi = remember { OemBackgroundHelper.isXiaomiDevice() }
    val osName = remember { OemBackgroundHelper.getOsDisplayName() ?: "Unknown" }

    // Autostart state - recompute when returning from settings
    var autostartState by remember {
        mutableStateOf(OemBackgroundHelper.getAutostartState(context))
    }

    // Refresh autostart state when screen resumes (user may have changed settings)
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                autostartState = OemBackgroundHelper.getAutostartState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.settings_background_protection),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { padding ->
        // AppNavigation supplies the Appearance backdrop; avoid duplicate overdraw.
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = padding.calculateBottomPadding() + TempoSpacing.section)
                    .padding(16.dp)
            ) {
                val category = SettingsSection.TRACKING
                val swatch = tempoTileSwatch(category.tone)
                TempoSettingsHeader(
                    title = stringResource(R.string.settings_background_protection),
                    subtitle = osName,
                    icon = category.icon,
                    container = swatch.iconContainer,
                    foreground = swatch.foreground
                ) {
                    val (state, text) = when (autostartState) {
                        OemBackgroundHelper.AutostartState.ENABLED ->
                            TempoStatus.OK to
                                R.string.settings_autostart_on
                        OemBackgroundHelper.AutostartState.DISABLED ->
                            TempoStatus.WARNING to
                                R.string.settings_autostart_off
                        OemBackgroundHelper.AutostartState.UNKNOWN ->
                            TempoStatus.UNKNOWN to
                                R.string.settings_autostart_unknown
                    }
                    TempoStatusChip(state, stringResource(text))
                }
                if (autostartState == OemBackgroundHelper.AutostartState.DISABLED) {
                    TempoSettingsGroup {
                        TempoSettingsOption(
                            title = stringResource(R.string.bg_protection_enable_autostart),
                            subtitle = stringResource(R.string.bg_protection_autostart_disabled),
                            onClick = { OemBackgroundHelper.openAutostartSettings(context) },
                            trailingIcon = TempoIcons.externalLink
                        )
                    }
                }
                TempoSettingsSectionHeader(
                    stringResource(R.string.bg_protection_title),
                    swatch.iconContainer
                )
                Text(
                    stringResource(R.string.bg_protection_xiaomi_desc),
                    modifier = Modifier.padding(bottom = TempoSpacing.small),
                    style = MaterialTheme.typography.bodyMedium
                )
                TempoSettingsGroup {
                    // Step 1: Autostart
                    SettingsStep(
                        stepNumber = 1,
                        title = stringResource(R.string.bg_protection_enable_autostart),
                        description = stringResource(R.string.settings_protection_step_1),
                        icon = Icons.Default.PlayArrow,
                        isCompleted =
                        autostartState == OemBackgroundHelper.AutostartState.ENABLED,
                        onClick = { OemBackgroundHelper.openAutostartSettings(context) }
                    )

                    // Step 2: Battery Saver
                    SettingsStep(
                        stepNumber = 2,
                        title = stringResource(R.string.bg_protection_battery_saver),
                        description = stringResource(R.string.settings_protection_step_2),
                        icon = Icons.Default.BatteryFull,
                        onClick = { OemBackgroundHelper.openBatterySaverSettings(context) }
                    )

                    // Step 3: Lock in Recent Apps
                    SettingsStep(
                        stepNumber = 3,
                        title = stringResource(R.string.bg_protection_lock_app),
                        description = stringResource(R.string.settings_protection_step_3),
                        icon = Icons.Default.Lock,
                        showOpenButton = false
                    )

                    // Step 4: Boost Speed Lock
                    SettingsStep(
                        stepNumber = 4,
                        title = stringResource(R.string.bg_protection_lock_boost),
                        description = stringResource(R.string.settings_protection_step_4),
                        icon = Icons.Default.Speed,
                        onClick = { OemBackgroundHelper.openAppLockSettings(context) }
                    )

                    // Step 5: MIUI Optimizations (Advanced)
                    SettingsStep(
                        stepNumber = 5,
                        title = stringResource(R.string.bg_protection_disable_miui),
                        description = stringResource(R.string.settings_protection_step_5),
                        icon = Icons.Default.Code,
                        onClick = { OemBackgroundHelper.openDeveloperOptions(context) }
                    )
                }

                Spacer(modifier = Modifier.height(TempoSpacing.section))

                // Help Link
                OutlinedButton(
                    onClick = { OemBackgroundHelper.openDontKillMyAppPage(context) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_more_help_on_dontkillmyapp_com))
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun SettingsStep(
    stepNumber: Int,
    title: String,
    description: String,
    icon: ImageVector,
    isCompleted: Boolean = false,
    showOpenButton: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val swatch = tempoTileSwatch(SettingsSection.TRACKING.tone)
    TempoSettingsRow(
        title = stringResource(R.string.settings_numbered_step, stepNumber, title),
        subtitle = description,
        onClick = if (showOpenButton) onClick else null,
        leading = { TempoSettingsCookie(icon, swatch.iconContainer, swatch.foreground) },
        trailing = when {
            isCompleted -> (
                {
                    TempoStatusChip(TempoStatus.OK, stringResource(R.string.profile_completed))
                }
                )
            showOpenButton && onClick != null -> (
                {
                    Icon(TempoIcons.externalLink, stringResource(R.string.settings_open))
                }
                )
            else -> null
        }
    )
}
