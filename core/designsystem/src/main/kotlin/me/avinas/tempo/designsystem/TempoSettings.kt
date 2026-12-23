package me.avinas.tempo.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Minimums allow translated labels and accessibility type to increase height. */
object TempoSettingsTokens {
    val maxWidth = 960.dp
    val twoColumns = 600.dp
    val header = 96.dp
    val hero = 152.dp
    val tile = 88.dp
    val wideTile = 120.dp
    val row = 64.dp
    val rowCookie = 40.dp
    val headerCookie = 56.dp
    val tileCookie = 44.dp
    val chip = 28.dp
    val bar = 18.dp
    val seam = 2.dp
}

/** A decorative icon that inherits the category's accessible color pair. */
@Composable
fun TempoSettingsCookie(
    icon: ImageVector,
    container: Color,
    foreground: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(TempoSettingsTokens.rowCookie),
        color = container,
        contentColor = foreground,
        shape = MaterialShapes.Cookie9Sided.toShape()
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.wrapContentSize())
    }
}

/** A scrolling category heading. The optional chip sits below the status line. */
@Composable
fun TempoSettingsHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    container: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    status: @Composable (() -> Unit)? = null
) {
    TempoRow(
        modifier.fillMaxWidth().heightIn(min = TempoSettingsTokens.header)
            .padding(vertical = TempoSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoSpacing.large)
    ) {
        TempoSettingsCookie(
            icon,
            container,
            foreground,
            Modifier.size(TempoSettingsTokens.headerCookie)
        )
        TempoColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TempoSpacing.tiny)
        ) {
            Text(
                title,
                Modifier.semantics {
                    heading()
                },
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            status?.invoke()
        }
    }
}

/** Heading for a group of related actions. */
@Composable
fun TempoSettingsSectionHeader(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier,
    first: Boolean = false
) {
    TempoRow(
        modifier.padding(
            top = if (first) TempoSpacing.small else TempoSpacing.section,
            bottom = TempoSpacing.small
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TempoSpacing.small)
    ) {
        Surface(
            modifier = Modifier.size(TempoSpacing.tiny, TempoSettingsTokens.bar),
            color = accent,
            shape = TempoShapes.pill
        ) {}
        Text(
            title,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** Clipping the visible children keeps the correct outer corners after filtering. */
@Composable
fun TempoSettingsGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    TempoColumn(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge),
        verticalArrangement = Arrangement.spacedBy(TempoSettingsTokens.seam)
    ) { content() }
}

/** One optional navigation action. A trailing switch should instead use TempoSettingsToggle. */
@Composable
fun TempoSettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val action = if (onClick ==
        null
    ) {
        Modifier
    } else {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    val stackTrailing = LocalDensity.current.fontScale >= 1.3f
    Surface(
        modifier = modifier.then(action).fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        TempoRow(
            Modifier.fillMaxWidth().heightIn(min = TempoSettingsTokens.row)
                .padding(horizontal = TempoSpacing.large, vertical = TempoSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TempoSpacing.medium)
        ) {
            leading?.invoke()
            TempoColumn(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    fontWeight = FontWeight.Medium
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (stackTrailing && trailing != null) {
                    trailing()
                }
            }
            if (!stackTrailing) trailing?.invoke()
        }
    }
}

/** The entire row owns the switch action and emits one haptic per change. */
@Composable
fun TempoSettingsToggle(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    TempoSettingsRow(
        title = title,
        subtitle = subtitle,
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch) {
            haptics.performHapticFeedback(
                if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff
            )
            onCheckedChange(it)
        },
        trailing = { TempoSwitch(checked, null, enabled = enabled) }
    )
}

/** Text and icon both encode state, including unknown or idle measurements. */
enum class TempoStatus { OK, INFO, IDLE, WARNING, ERROR, UNKNOWN }

/** Informational status with one localized announcement and no interactive target. */
@Composable
fun TempoStatusChip(status: TempoStatus, label: String, modifier: Modifier = Modifier) {
    val colors = tempoSemanticColors
    val scheme = MaterialTheme.colorScheme
    val (icon, accent) = when (status) {
        TempoStatus.OK -> Icons.Filled.CheckCircle to colors.success
        TempoStatus.INFO -> Icons.Filled.Info to colors.info
        TempoStatus.IDLE -> Icons.Filled.Schedule to colors.info
        TempoStatus.WARNING -> Icons.Filled.Warning to colors.warning
        TempoStatus.ERROR -> Icons.Filled.Error to scheme.error
        TempoStatus.UNKNOWN -> Icons.Filled.HelpOutline to scheme.outline
    }
    val description = stringResource(R.string.tempo_status_description, label)
    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        color = scheme.surface,
        shape = TempoShapes.pill
    ) {
        TempoRow(
            Modifier.heightIn(
                min = TempoSettingsTokens.chip
            ).padding(horizontal = TempoSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(TempoSpacing.tiny),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(TempoSpacing.large)
            )
            Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
        }
    }
}
