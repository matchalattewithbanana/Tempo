package me.avinas.tempo.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import me.avinas.tempo.BuildConfig
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoIcons
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.utils.ReviewUtils

@Composable
internal fun AboutSettingsSection(
    state: LazyListState,
    versionName: String,
    onNavigate: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    SettingsSectionList(
        state = state,
        section = SettingsSection.ABOUT,
        subtitle = stringResource(R.string.settings_version_summary, versionName),
        modifier = modifier
    ) {
        item(key = SettingsGroup.ABOUT_CREDITS.itemKey) {
            TempoAboutCredits(modifier = Modifier.fillMaxWidth())
        }
        item(key = SettingsGroup.ABOUT_COMMUNITY.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_community))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title = stringResource(R.string.settings_reddit),
                    subtitle = stringResource(R.string.settings_reddit_sub),
                    trailingIcon = TempoIcons.externalLink,
                    onClick = {
                        context.openSettingsUrl(
                            "https://www.reddit.com/r/TempoStats/",
                            resources.getString(R.string.settings_no_browser)
                        )
                    }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_github),
                    subtitle = stringResource(R.string.settings_github_desc),
                    trailingIcon = TempoIcons.externalLink,
                    onClick = {
                        context.openSettingsUrl(
                            "https://github.com/matchalattewithbanana/Tempo",
                            resources.getString(R.string.settings_no_browser)
                        )
                    }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_contribute),
                    subtitle = stringResource(R.string.settings_contribute_desc),
                    trailingIcon = TempoIcons.externalLink,
                    onClick = {
                        context.openSettingsUrl(
                            "https://github.com/matchalattewithbanana/Tempo/blob/main/CONTRIBUTING.md",
                            resources.getString(R.string.settings_no_browser)
                        )
                    }
                )
            }
        }
        item(key = SettingsGroup.ABOUT_LINKS.itemKey) {
            TempoSettingsHeading(stringResource(R.string.settings_about_resources))
            TempoSettingsGroup {
                TempoSettingsOption(
                    title =
                    stringResource(
                        if (BuildConfig.PLAY_STORE_REVIEWS) {
                            R.string.settings_rate_play_store
                        } else {
                            R.string.settings_report_issue
                        }
                    ),
                    trailingIcon = TempoIcons.externalLink,
                    onClick = {
                        if (BuildConfig.PLAY_STORE_REVIEWS) {
                            ReviewUtils.openPlayStoreListing(context)
                        } else {
                            context.openSettingsUrl(
                                "https://github.com/matchalattewithbanana/Tempo/issues",
                                resources.getString(R.string.settings_no_browser)
                            )
                        }
                    }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_privacy_policy),
                    trailingIcon = TempoIcons.externalLink,
                    onClick = {
                        context.openSettingsUrl(
                            "https://github.com/matchalattewithbanana/Tempo/blob/main/PRIVACY.md",
                            resources.getString(R.string.settings_no_browser)
                        )
                    }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.update_check_now),
                    subtitle = versionName,
                    onClick = { onNavigate(SettingsDestination.UPDATES) }
                )

                TempoSettingsOption(
                    title = stringResource(R.string.settings_version),
                    subtitle = versionName,
                    showArrow = false
                )
            }
        }
    }
}

private fun Context.openSettingsUrl(url: String, noBrowserMessage: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, noBrowserMessage, Toast.LENGTH_SHORT).show()
    }
}
