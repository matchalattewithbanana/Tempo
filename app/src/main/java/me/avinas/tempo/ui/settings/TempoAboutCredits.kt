package me.avinas.tempo.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import me.avinas.tempo.BuildConfig
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoBadge
import me.avinas.tempo.designsystem.TempoCard
import me.avinas.tempo.designsystem.TempoIcons
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.ui.branding.LauncherLogoManager

/** The two people requested in the About UI. Upstream attribution remains in NOTICE.md. */
internal data class TempoCredit(val handle: String, val roleRes: Int, val profileUrl: String)

internal val TEMPO_ABOUT_CREDITS =
    listOf(
        TempoCredit(
            handle = "matchalattewithbanana",
            roleRes = R.string.about_fork_maintainer,
            profileUrl = "https://github.com/matchalattewithbanana"
        ),
        TempoCredit(
            handle = "avinaxhroy",
            roleRes = R.string.about_original_creator,
            profileUrl = "https://github.com/avinaxhroy"
        )
    )

@Composable
fun TempoAboutCredits(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val noBrowserLabel = stringResource(R.string.settings_no_browser)
    Column(modifier = modifier) {
        TempoCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(TempoSpacing.section),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TempoSpacing.medium)
            ) {
                // Launcher assets can be adaptive icons on Android 8+; ImageView
                // renders both adaptive XML and raster variants correctly.
                AndroidView(
                    factory = { androidContext ->
                        ImageView(androidContext).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                    },
                    update = { view ->
                        view.setImageResource(LauncherLogoManager.selected(context).imageRes)
                    },
                    modifier = Modifier.size(78.dp).clip(MaterialTheme.shapes.large)
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                TempoBadge(
                    text = stringResource(R.string.about_version_label, BuildConfig.VERSION_NAME)
                )
                Text(
                    text = stringResource(R.string.about_tempo_description),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        TempoSettingsHeading(stringResource(R.string.about_people_title))
        me.avinas.tempo.designsystem.TempoSettingsGroup {
            TEMPO_ABOUT_CREDITS.forEachIndexed { index, credit ->
                me.avinas.tempo.designsystem.TempoSettingsRow(
                    title = credit.handle,
                    subtitle = stringResource(credit.roleRes),
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(credit.profileUrl))
                            )
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(context, noBrowserLabel, Toast.LENGTH_SHORT).show()
                        }
                    },
                    leading = {
                        val colors = me.avinas.tempo.ui.components.tempoTileSwatch(
                            SettingsSection.ABOUT.tone
                        )
                        me.avinas.tempo.designsystem.TempoSettingsCookie(
                            if (index == 0) Icons.Outlined.Person else Icons.Outlined.Code,
                            colors.iconContainer,
                            colors.foreground
                        )
                    },
                    trailing = {
                        Icon(
                            TempoIcons.externalLink,
                            stringResource(R.string.about_view_github_profile)
                        )
                    }
                )
            }
        }
    }
}
