package me.avinas.tempo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoLinearProgress
import me.avinas.tempo.designsystem.TempoSpacing
import me.avinas.tempo.service.SpotifyBroadcastPresence
import me.avinas.tempo.ui.appearance.rememberNowPlayingAccent
import me.avinas.tempo.ui.theme.rememberReducedMotion

internal const val PLAYBACK_FRESH_MS = 120_000L
internal const val PLAYBACK_VISIBLE_MS = 900_000L
internal const val PLAYBACK_VERIFIED_MS = 180_000L

internal fun nextPlaybackLabelChange(now: Long, updated: Long, verified: Long?): Long? =
    listOfNotNull(
        updated,
        updated + PLAYBACK_FRESH_MS,
        updated + PLAYBACK_VISIBLE_MS,
        verified?.plus(PLAYBACK_VERIFIED_MS)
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
fun LiveNowPlayingCard(modifier: Modifier = Modifier, hideWhenIdle: Boolean = false) {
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
        border = BorderStroke(0.8.dp, colors.outline.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(TempoSpacing.large),
            verticalArrangement = Arrangement.spacedBy(TempoSpacing.medium)
        ) {
            Text(
                text = stringResource(R.string.now_playing_heading),
                style = MaterialTheme.typography.titleMediumEmphasized
            )
            if (!recent || presence == null) {
                Text(
                    text = stringResource(R.string.now_playing_empty),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.now_playing_empty_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            } else {
                val stale = age >= PLAYBACK_FRESH_MS
                val artworkViewModel: NowPlayingArtworkViewModel = hiltViewModel()
                val artwork by artworkViewModel.artwork.collectAsStateWithLifecycle()
                val identity = NowPlayingArtworkIdentity(
                    presence.packageName,
                    presence.title,
                    presence.artist,
                    presence.album
                )
                val choice = artwork?.takeIf { it.identity == identity }
                val localCover = presence.albumArtUri ?: choice?.localUrl
                val cover = localCover ?: choice?.remoteUrl
                val status = playbackStatus(playing = presence.playing, fresh = !stale)
                val subtitle = remember(presence.artist, presence.album) {
                    listOfNotNull(presence.artist, presence.album)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val coverSize = 64.dp
                    val targetPx = with(LocalDensity.current) { coverSize.roundToPx() }
                    if (cover == null) {
                        Surface(
                            modifier = Modifier.size(coverSize),
                            shape = MaterialTheme.shapes.medium,
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer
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
                            modifier = Modifier.size(coverSize).clip(MaterialTheme.shapes.medium)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            presence.title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlaybackStatusMark(status = status, size = 22.dp)
                            Text(
                                text = stringResource(status.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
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
                        } else {
                            presence.source
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

internal enum class PlaybackStatus(val labelRes: Int) {
    PLAYING(R.string.now_playing_playing),
    PAUSED(R.string.now_playing_paused),
    LAST_DETECTED(R.string.now_playing_last_detected)
}

internal fun playbackStatus(playing: Boolean, fresh: Boolean): PlaybackStatus = when {
    !fresh -> PlaybackStatus.LAST_DETECTED
    playing -> PlaybackStatus.PLAYING
    else -> PlaybackStatus.PAUSED
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaybackStatusMark(status: PlaybackStatus, size: Dp) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(
        targetValue = when (status) {
            PlaybackStatus.PLAYING -> size * 0.5f
            PlaybackStatus.PAUSED -> size * 0.26f
            PlaybackStatus.LAST_DETECTED -> size * 0.14f
        },
        animationSpec = if (reduced) snap() else MaterialTheme.motionScheme.fastSpatialSpec<Dp>(),
        label = "playbackStatusCorners"
    )
    val effects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(corner.coerceIn(0.dp, size * 0.5f)),
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (reduced) {
                PlaybackStatusGlyph(status, size * 0.55f)
            } else {
                AnimatedContent(
                    targetState = status,
                    transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) },
                    label = "playbackStatusGlyph"
                ) { value ->
                    PlaybackStatusGlyph(value, size * 0.55f)
                }
            }
        }
    }
}

@Composable
private fun PlaybackStatusGlyph(status: PlaybackStatus, size: Dp) {
    Icon(
        imageVector = when (status) {
            PlaybackStatus.PLAYING -> Icons.Rounded.GraphicEq
            PlaybackStatus.PAUSED -> Icons.Rounded.Pause
            PlaybackStatus.LAST_DETECTED -> Icons.Rounded.MusicNote
        },
        contentDescription = null,
        modifier = Modifier.size(size)
    )
}

/** Wavy progress is reserved for actively advancing playback. */
internal fun useFlatPlaybackProgress(
    playing: Boolean,
    reduceMotion: Boolean,
    positionMs: Long,
    durationMs: Long
): Boolean = reduceMotion || !playing || durationMs <= 0L || positionMs >= durationMs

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
                ) {
                    break
                }
                delay(1_000L)
            }
        }
    }

    val age = if (current.playing) (now - current.updatedAtMs).coerceAtLeast(0L) else 0L
    if (current.durationMs > 0L) {
        val position = (current.positionMs + age).coerceIn(0L, current.durationMs)
        val accent = rememberNowPlayingAccent(
            "${current.packageName}|${current.title}|${current.artist}|${current.album}",
            cover
        )
        TempoLinearProgress(
            reduceMotion = useFlatPlaybackProgress(
                playing = current.playing,
                reduceMotion = rememberReducedMotion(),
                positionMs = position,
                durationMs = current.durationMs
            ),
            progress = { position.toFloat() / current.durationMs.toFloat() },
            color = accent,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(
                R.string.now_playing_time_pair,
                playbackTime(position),
                playbackTime(current.durationMs)
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    current.listenedMs?.let {
        Text(
            text = stringResource(
                R.string.now_playing_live_session,
                playbackTime((it + age).coerceAtLeast(0L))
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun playbackTime(ms: Long): String =
    "${ms / 60_000}:${(ms / 1_000 % 60).toString().padStart(2, '0')}"
