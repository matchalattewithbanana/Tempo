package me.avinas.tempo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.avinas.tempo.R
import me.avinas.tempo.service.SpotifyBroadcastPresence
import me.avinas.tempo.ui.appearance.rememberNowPlayingAccent

internal const val PLAYBACK_FRESH_MS = 120_000L
internal const val PLAYBACK_VISIBLE_MS = 900_000L
internal const val PLAYBACK_VERIFIED_MS = 180_000L

internal fun nextPlaybackLabelChange(now: Long, updated: Long, verified: Long?): Long? =
    listOfNotNull(
        updated,
        updated + PLAYBACK_FRESH_MS,
        updated + PLAYBACK_VISIBLE_MS,
        verified?.plus(PLAYBACK_VERIFIED_MS),
    ).filter { it > now }.minOrNull()

/** Wake only at the timestamps which can change what the playback UI displays. */
@Composable
internal fun rememberPlaybackLabelTime(updated: Long?, verified: Long? = null): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(updated, verified) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, updated, verified) {
        if (updated == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                val next = nextPlaybackLabelChange(now, updated, verified) ?: break
                delay(next - now)
            }
        }
    }
    return now
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LiveNowPlayingCard(
    modifier: Modifier = Modifier,
    hideWhenIdle: Boolean = false,
) {
    val current by SpotifyBroadcastPresence.presence.collectAsStateWithLifecycle()
    val presence = current
    val now = rememberPlaybackLabelTime(presence?.updatedAtMs, presence?.verifiedByApiAtMs)
    val age = presence?.let { (now - it.updatedAtMs).coerceAtLeast(0L) } ?: Long.MAX_VALUE
    val recent = presence != null && presence.title.isNotBlank() && age < PLAYBACK_VISIBLE_MS
    if (!recent && hideWhenIdle) return
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.now_playing_heading),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            if (!recent || presence == null) {
                Text(
                    text = stringResource(R.string.now_playing_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.now_playing_empty_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                val stale = age >= PLAYBACK_FRESH_MS
                val artworkViewModel: NowPlayingArtworkViewModel = hiltViewModel()
                val artwork by artworkViewModel.artwork.collectAsStateWithLifecycle()
                val identity = NowPlayingArtworkIdentity(
                    presence.packageName, presence.title, presence.artist, presence.album,
                )
                val choice = artwork?.takeIf { it.identity == identity }
                val localCover = presence.albumArtUri ?: choice?.localUrl
                val cover = localCover ?: choice?.remoteUrl
                val stateLabel = stringResource(when {
                    stale -> R.string.now_playing_last_detected
                    presence.playing -> R.string.now_playing_playing
                    else -> R.string.now_playing_paused
                })
                val subtitle = remember(presence.artist, presence.album) {
                    listOfNotNull(presence.artist, presence.album).filter { it.isNotBlank() }.joinToString(" · ")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val coverSize = 64.dp
                    val targetPx = with(LocalDensity.current) { coverSize.roundToPx() }
                    if (cover == null) {
                        Surface(
                            modifier = Modifier.size(coverSize),
                            shape = MaterialTheme.shapes.medium,
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null)
                            }
                        }
                    } else {
                        AlbumArtImage(
                            albumArtUrl = cover,
                            localArtUrl = if (localCover != null) choice?.remoteUrl else null,
                            contentDescription = null,
                            placeholderEmoji = "♫",
                            targetSizePx = targetPx,
                            modifier = Modifier.size(coverSize).clip(MaterialTheme.shapes.medium),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(presence.title, style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) {
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = stateLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (presence.playing && !stale) colors.primary else colors.onSurfaceVariant,
                        )
                    }
                }
                if (!stale && (presence.durationMs > 0 || presence.listenedMs != null)) {
                    LivePlaybackProgress(presence, cover)
                }
                val verified = presence.verifiedByApiAtMs
                if (presence.source.isNotBlank()) {
                    Text(
                        text = if (verified != null && now - verified < PLAYBACK_VERIFIED_MS) {
                            stringResource(R.string.now_playing_verified_source, presence.source)
                        } else presence.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Only the timed content ticks, and only while visible and advancing. */
@Composable
private fun LivePlaybackProgress(current: SpotifyBroadcastPresence.Presence, cover: String?) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(current.updatedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, current) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                val age = (now - current.updatedAtMs).coerceAtLeast(0L)
                if (!current.playing || age >= PLAYBACK_FRESH_MS ||
                    current.listenedMs == null && current.positionMs + age >= current.durationMs
                ) break
                delay(1_000L)
            }
        }
    }

    val age = if (current.playing) (now - current.updatedAtMs).coerceAtLeast(0L) else 0L
    if (current.durationMs > 0L) {
        val position = (current.positionMs + age).coerceIn(0L, current.durationMs)
        val accent = rememberNowPlayingAccent(
            "${current.packageName}|${current.title}|${current.artist}|${current.album}", cover,
        )
        LinearProgressIndicator(
            progress = { position.toFloat() / current.durationMs.toFloat() },
            color = accent,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.now_playing_time_pair, playbackTime(position), playbackTime(current.durationMs)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    current.listenedMs?.let {
        Text(
            text = stringResource(R.string.now_playing_live_session, playbackTime((it + age).coerceAtLeast(0L))),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun playbackTime(ms: Long): String =
    "${ms / 60_000}:${(ms / 1_000 % 60).toString().padStart(2, '0')}"
