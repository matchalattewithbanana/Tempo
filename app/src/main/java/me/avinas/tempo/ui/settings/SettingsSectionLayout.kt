package me.avinas.tempo.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.designsystem.TempoSettingsHeader
import me.avinas.tempo.designsystem.TempoSettingsRow
import me.avinas.tempo.designsystem.TempoSettingsSectionHeader
import me.avinas.tempo.designsystem.TempoSettingsTokens
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.LocalSettingsSectionTone
import me.avinas.tempo.ui.components.tempoTileSwatch

@Composable
internal fun SettingsSectionList(
    state: LazyListState,
    section: SettingsSection,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showHeader: Boolean = true,
    content: LazyListScope.() -> Unit
) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalSettingsSectionTone provides section.tone) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = state,
                modifier = Modifier.widthIn(max = TempoSettingsTokens.maxWidth).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = TempoSpacing.large,
                    end = TempoSpacing.large,
                    bottom = bottom + TempoSpacing.section
                )
            ) {
                if (showHeader) {
                    item(key = "category-heading") {
                        val colors = tempoTileSwatch(section.tone)
                        TempoSettingsHeader(
                            stringResource(section.titleRes),
                            subtitle ?: stringResource(section.descriptionRes),
                            section.icon,
                            colors.iconContainer,
                            colors.foreground
                        )
                    }
                }
                content()
            }
        }
    }
}

@Composable
internal fun TempoSettingsHeading(
    title: String,
    modifier: Modifier = Modifier,
    first: Boolean = false
) {
    val tone = LocalSettingsSectionTone.current
    val accent =
        tone?.let { tempoTileSwatch(it).iconContainer } ?: MaterialTheme.colorScheme.primary
    TempoSettingsSectionHeader(title, accent, modifier = modifier, first = first)
}

@Composable
internal fun TempoSettingsOption(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    showArrow: Boolean = true,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight
) {
    TempoSettingsRow(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        onClick = onClick,
        titleColor = textColor,
        trailing = if (showArrow && onClick != null) {
            {
                Icon(
                    trailingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            null
        }
    )
}
