package me.avinas.tempo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsToggle
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.components.CachedAsyncImage

@Composable
internal fun GeneralSettingsSection(
    state: LazyListState,
    uiState: SettingsUiState,
    onRemoveProfileImage: () -> Unit,
    onToggleDailySummary: (Boolean) -> Unit,
    onToggleWeeklyRecap: (Boolean) -> Unit,
    onToggleDailyChallenges: (Boolean) -> Unit,
    onToggleAchievements: (Boolean) -> Unit,
    onToggleGamificationEnabled: (Boolean) -> Unit,
    onToggleHideStreaks: (Boolean) -> Unit,
    currentLanguageSubtitle: String,
    onEditName: () -> Unit,
    onPickProfileImage: () -> Unit,
    onSelectLanguage: () -> Unit,
    modifier: Modifier = Modifier,
    profileOnly: Boolean = false
) {
    SettingsSectionList(
        state = state,
        section = SettingsSection.GENERAL,
        showHeader = !profileOnly,
        subtitle = currentLanguageSubtitle,
        modifier = modifier
    ) {
        item(key = SettingsGroup.GENERAL_PROFILE.itemKey) {
            if (!profileOnly) {
                TempoSettingsHeading(
                    stringResource(R.string.settings_profile),
                    first = true
                )
            }
            TempoSettingsGroup {
                Column(
                    modifier = Modifier.background(
                        MaterialTheme.colorScheme.surfaceContainer
                    ).padding(TempoSpacing.large)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(
                                64.dp
                            ).clickable(role = Role.Button, onClick = onPickProfileImage),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(
                                        brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.primaryContainer
                                            )
                                        ),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (uiState.profileImagePath.isNullOrBlank()) {
                                    Text(
                                        text = uiState.userName.firstOrNull()
                                            ?.toString()?.uppercase() ?: "U",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                } else {
                                    CachedAsyncImage(
                                        imageUrl = uiState.profileImagePath,
                                        contentDescription = stringResource(
                                            R.string.settings_profile_photo
                                        ),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                tonalElevation = 0.dp,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(
                                            R.string.settings_change_photo
                                        ),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(
                                    min = TempoSpacing.touchTarget
                                ).clickable(role = Role.Button, onClick = onEditName)
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = uiState.userName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.settings_tap_to_edit),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!uiState.profileImagePath.isNullOrBlank()) {
                        TextButton(
                            onClick = onRemoveProfileImage,
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_remove_photo),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (profileOnly) return@SettingsSectionList

        item(key = SettingsGroup.GENERAL_LANGUAGE.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_language))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_language_title),
                    subtitle = currentLanguageSubtitle,
                    onClick = onSelectLanguage
                )
            }
        }

        item(key = SettingsGroup.GENERAL_NOTIFICATIONS.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_notifications))
            TempoSettingsGroup {
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_daily_summary),
                    subtitle = stringResource(R.string.settings_daily_summary_desc),
                    checked = uiState.dailySummaryEnabled,
                    onCheckedChange = onToggleDailySummary
                )

                TempoSettingsToggle(
                    title = stringResource(R.string.settings_weekly_recap),
                    subtitle = stringResource(R.string.settings_weekly_recap_desc),
                    checked = uiState.weeklyRecapEnabled,
                    onCheckedChange = onToggleWeeklyRecap
                )
                if (uiState.isGamificationEnabled) {
                    TempoSettingsToggle(
                        title = stringResource(R.string.settings_daily_challenges),
                        subtitle = stringResource(R.string.settings_daily_challenges_desc),
                        checked = uiState.dailyChallengesEnabled,
                        onCheckedChange = onToggleDailyChallenges
                    )

                    TempoSettingsToggle(
                        title = stringResource(R.string.settings_achievements),
                        subtitle = stringResource(R.string.settings_achievements_desc),
                        checked = uiState.achievementsEnabled,
                        onCheckedChange = onToggleAchievements
                    )
                }
            }
        }

        item(key = SettingsGroup.GENERAL_PROGRESS.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_listening_goals))
            TempoSettingsGroup {
                TempoSettingsToggle(
                    title = stringResource(R.string.settings_enable_gamification),
                    subtitle = stringResource(R.string.settings_enable_gamification_desc),
                    checked = uiState.isGamificationEnabled,
                    onCheckedChange = onToggleGamificationEnabled
                )

                TempoSettingsToggle(
                    title = stringResource(R.string.settings_hide_streaks),
                    subtitle = stringResource(R.string.settings_hide_streaks_desc),
                    checked = uiState.hideStreaks,
                    onCheckedChange = onToggleHideStreaks
                )
            }
        }
    }
}
