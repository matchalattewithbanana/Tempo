package me.avinas.tempo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import me.avinas.tempo.designsystem.TempoSettingsCookie
import me.avinas.tempo.designsystem.TempoSettingsTokens
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.designsystem.TempoStatus
import me.avinas.tempo.designsystem.TempoStatusChip

internal data class TempoSettingsDestination(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val tone: TempoTileTone
)

internal fun settingsBentoColumns(widthDp: Float, fontScale: Float): Int =
    if (widthDp < TempoSettingsTokens.twoColumns.value || fontScale >= 1.3f) 1 else 2

@Composable
internal fun TempoSettingsBento(
    tracking: TempoSettingsDestination,
    status: TempoStatus,
    label: String,
    destinations: List<TempoSettingsDestination>,
    fixLabel: String,
    onFix: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = settingsBentoColumns(maxWidth.value, LocalDensity.current.fontScale)
        Column(
            Modifier.padding(horizontal = TempoSpacing.large),
            verticalArrangement = Arrangement.spacedBy(TempoSpacing.small)
        ) {
            SettingsTile(tracking, wide = false, hero = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TempoStatusChip(status, label, Modifier.weight(1f, fill = false))
                    if (onFix != null) TextButton(onClick = onFix) { Text(fixLabel) }
                }
            }
            for (pair in destinations.chunked(columns)) {
                if (columns == 1) {
                    SettingsTile(pair.first(), wide = false)
                } else {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(TempoSpacing.small)
                    ) {
                        pair.forEach {
                            SettingsTile(
                                it,
                                wide = true,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTile(
    item: TempoSettingsDestination,
    wide: Boolean,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    status: @Composable (() -> Unit)? = null
) {
    val tone = tempoTileSwatch(item.tone)
    val minimum = when {
        hero -> TempoSettingsTokens.hero
        wide -> TempoSettingsTokens.wideTile
        else -> TempoSettingsTokens.tile
    }
    Surface(
        onClick = item.onClick,
        modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.extraLarge,
        color = tone.container,
        contentColor = tone.foreground
    ) {
        Row(
            Modifier.heightIn(
                min = minimum
            ).padding(horizontal = TempoSpacing.large, vertical = TempoSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(TempoSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TempoSettingsCookie(
                item.icon,
                tone.iconContainer,
                tone.foreground,
                Modifier.size(
                    if (hero) TempoSpacing.touchTarget else TempoSettingsTokens.tileCookie
                )
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TempoSpacing.tiny)
            ) {
                Text(
                    item.title,
                    style = if (hero) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    }
                )
                status?.invoke()
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
