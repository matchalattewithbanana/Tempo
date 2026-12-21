package me.avinas.tempo.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoActionButton
import me.avinas.tempo.designsystem.TempoActionPriority
import me.avinas.tempo.designsystem.TempoBadge
import me.avinas.tempo.designsystem.TempoCard
import me.avinas.tempo.designsystem.TempoCardVariant
import me.avinas.tempo.designsystem.TempoCircularProgress
import me.avinas.tempo.designsystem.TempoConfirmationDialog
import me.avinas.tempo.designsystem.TempoFilterChip
import me.avinas.tempo.designsystem.TempoIconAction
import me.avinas.tempo.designsystem.TempoLinearProgress
import me.avinas.tempo.designsystem.TempoListItem
import me.avinas.tempo.designsystem.TempoModalSheet
import me.avinas.tempo.designsystem.TempoSearchField
import me.avinas.tempo.designsystem.TempoStatBlock
import me.avinas.tempo.designsystem.TempoSwitch
import me.avinas.tempo.designsystem.TempoSwitchRow
import me.avinas.tempo.designsystem.TempoTextField
import me.avinas.tempo.ui.appearance.AppearancePreset
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.components.ArtworkImage
import me.avinas.tempo.ui.components.ConnectedButtonGroup
import me.avinas.tempo.ui.components.NumberRoll
import me.avinas.tempo.ui.theme.TempoTheme

enum class GalleryPage { ACTIONS, INPUTS, SELECTION, CARDS, FEEDBACK }

internal enum class GalleryOverlay { SHEET, CONFIRM, BUSY }

class GalleryPages : PreviewParameterProvider<GalleryPage> {
    override val values = GalleryPage.entries.asSequence()
}

@Preview(widthDp = 360, showBackground = true)
@Composable
private fun GalleryPreview(@PreviewParameter(GalleryPages::class) page: GalleryPage) {
    DesignSystemGallery(page)
}

@Composable
internal fun DesignSystemGallery(
    page: GalleryPage,
    preset: AppearancePreset = AppearancePreset.ABYSS,
    tone: AppearanceTone = AppearanceTone.DARK,
    fontScale: Float = LocalDensity.current.fontScale,
    overlay: GalleryOverlay? = null
) {
    val density = Density(LocalDensity.current.density, fontScale)
    val settings = AppearanceSettings(preset = preset, tone = tone, reduceMotion = true)
    val policy = remember { AppearanceRuntimePolicy(reduceMotion = true) }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalAppearanceRuntimePolicyOverride provides policy
    ) {
        TempoTheme(appearance = settings, preview = true) {
            Surface {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (page) {
                        GalleryPage.ACTIONS -> GalleryActions()
                        GalleryPage.INPUTS -> GalleryInputs()
                        GalleryPage.SELECTION -> GallerySelection()
                        GalleryPage.CARDS -> GalleryCards()
                        GalleryPage.FEEDBACK -> GalleryFeedback(overlay)
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryActions() {
    val label = stringResource(R.string.common_continue)
    TempoActionPriority.entries.forEach { priority ->
        TempoActionButton(label, {}, priority = priority)
    }
    TempoActionButton(label, {}, enabled = false)
    TempoActionButton(label, {}, busy = true)
    TempoIconAction(Icons.Filled.Check, stringResource(R.string.common_done), {})
}

@Composable
private fun GalleryInputs() {
    val title = stringResource(R.string.gallery_search)
    val clear = stringResource(R.string.stats_search_clear)
    val sample = stringResource(R.string.gallery_artist)
    var query by remember { mutableStateOf(sample) }
    TempoSearchField(query, { query = it }, title, clear)
    TempoSearchField("", {}, title, clear, enabled = false)
    TempoTextField(query, { query = it }, title)
    TempoTextField("", {}, title, errorMessage = stringResource(R.string.gallery_error))
}

@Composable
private fun GallerySelection() {
    var selected by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(true) }
    val labels = listOf(
        stringResource(R.string.home_top_artist),
        stringResource(R.string.home_on_repeat)
    )
    ConnectedButtonGroup(labels.indices.toList(), selected, { selected = it }, { labels[it] })
    TempoFilterChip(labels.first(), checked, { checked = it })
    TempoFilterChip(labels.last(), false, {}, enabled = false)
    TempoSwitchRow(labels.first(), checked, { checked = it })
    TempoSwitchRow(labels.last(), false, {}, enabled = false)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TempoSwitch(checked, { checked = it })
        TempoSwitch(!checked, {}, enabled = false)
    }
}

@Composable
private fun GalleryCards() {
    val title = stringResource(R.string.gallery_song)
    val artist = stringResource(R.string.gallery_artist)
    TempoCardVariant.entries.forEach { variant ->
        TempoCard(variant = variant) { Text(title) }
    }
    TempoBadge(artist)
    TempoListItem(title, artist, 0, 2, {})
    TempoListItem(artist, title, 1, 2, {})
    ArtworkImage(
        albumArtUrl = null,
        contentDescription = stringResource(R.string.gallery_cover),
        modifier = Modifier.size(56.dp)
    )
}

@Composable
private fun GalleryFeedback(initial: GalleryOverlay?) {
    var overlay by remember(initial) { mutableStateOf(initial) }
    var count by remember { mutableIntStateOf(42) }
    val title = stringResource(R.string.gallery_artist)
    TempoStatBlock(
        stringResource(R.string.home_top_artist),
        title,
        stringResource(R.string.gallery_song)
    )
    NumberRoll(count)
    TempoLinearProgress(reduceMotion = true, progress = { 0.6f })
    TempoCircularProgress(reduceMotion = true)
    TempoActionButton(
        label = stringResource(R.string.gallery_sheet),
        onClick = { overlay = GalleryOverlay.SHEET }
    )
    TempoActionButton(
        label = stringResource(R.string.gallery_dialog),
        onClick = { overlay = GalleryOverlay.CONFIRM }
    )
    val active = overlay ?: return
    if (active == GalleryOverlay.SHEET) {
        TempoModalSheet(
            onDismiss = { overlay = null },
            modifier = Modifier.testTag(active.name)
        ) {
            TempoActionButton(
                label = stringResource(R.string.common_done),
                onClick = {
                    count++
                    overlay = null
                }
            )
        }
    } else {
        TempoConfirmationDialog(
            title = stringResource(R.string.gallery_reset),
            message = stringResource(R.string.gallery_caption),
            confirmLabel = stringResource(R.string.common_done),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                count = 42
                overlay = null
            },
            onDismiss = { overlay = null },
            modifier = Modifier.testTag(active.name),
            busy = active == GalleryOverlay.BUSY
        )
    }
}
