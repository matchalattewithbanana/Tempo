package me.avinas.tempo.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import me.avinas.tempo.R
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.stats.ArtistDetails
import me.avinas.tempo.data.stats.GamificationEngine
import me.avinas.tempo.data.stats.TrackDetails
import me.avinas.tempo.ui.profile.BadgeEmblem
import me.avinas.tempo.ui.profile.getCategoryLabel
import me.avinas.tempo.ui.profile.getLevelTierAccent
import me.avinas.tempo.ui.profile.getRarityColor
import me.avinas.tempo.ui.profile.getUniqueBadgeColor
import me.avinas.tempo.ui.theme.DisplayFontFamily
import me.avinas.tempo.ui.theme.TempoDarkBackground

internal enum class ShareDesign { ARTIST, SONG, BADGE, MILESTONE, SNAPSHOT }

@Composable
internal fun ShareCard(
    design: ShareDesign,
    palette: ShareThemePalette,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    backdropBitmap: Bitmap? = null,
    customBackdrop: (@Composable BoxScope.() -> Unit)? = null,
    centerSnapshot: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val snapshot = design == ShareDesign.SNAPSHOT
    ShareCardBackground(
        imageUrl = imageUrl,
        backdropBitmap = backdropBitmap,
        customBackdrop = customBackdrop,
        palette = palette,
        modifier = if (snapshot) modifier.fillMaxSize() else modifier.aspectRatio(9f / 16f)
    ) {
        if (snapshot) {
            Column(
                modifier = Modifier.fillMaxSize().padding(
                    start = 24.dp,
                    end = 24.dp,
                    top = 38.dp,
                    bottom = 70.dp
                ),
                verticalArrangement = if (centerSnapshot) {
                    Arrangement.spacedBy(24.dp, Alignment.CenterVertically)
                } else {
                    Arrangement.spacedBy(12.dp)
                },
                content = content
            )
        } else {
            val award = design == ShareDesign.BADGE || design == ShareDesign.MILESTONE
            FitToHeight(
                modifier = Modifier.fillMaxWidth().padding(
                    top = if (award) 36.dp else 26.dp,
                    bottom = if (award) 68.dp else 64.dp,
                    start = 24.dp,
                    end = 24.dp
                )
            ) {
                val spacing = when (design) {
                    ShareDesign.MILESTONE -> 16.dp
                    ShareDesign.BADGE -> 12.dp
                    else -> 10.dp
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing),
                    content = content
                )
            }
        }
    }
}

/**
 * Common background for share cards. Themed via [ShareThemePalette] so every
 * share surface (stats, song, artist) offers the same theme set and keeps
 * text readable on both dark and light backdrops.
 */
@Composable
fun ShareCardBackground(
    imageUrl: String? = null,
    backdropBitmap: Bitmap? = null,
    customBackdrop: (@Composable BoxScope.() -> Unit)? = null,
    palette: ShareThemePalette,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier =
        modifier
            .background(brush = Brush.verticalGradient(palette.gradient))
    ) {
        // Shared blur base or single custom canvas acting like image.
        // ASCII and FLUTED_GLASS skip this layer because their own backdrops
        // lay the same ShareBlurBase underneath their effect — still one blur
        // per card, never a double overlay.
        // On MINIMUM, DAYLIGHT and GRAIN (warm), they stay untouched as they have no relation with image.
        // On FLUTED_GLASS, the backdropBitmap is refracted via the authentic renderFlutedGlass pass.
        if (
            palette.usesArtwork &&
            palette.backdrop != ShareBackdropStyle.ASCII_ARTWORK &&
            palette.backdrop != ShareBackdropStyle.FLUTED_GLASS
        ) {
            if (!imageUrl.isNullOrBlank()) {
                ShareBlurBase(imageUrl = imageUrl)
                // Contrast gradient overlay
                Box(
                    modifier =
                    Modifier
                        .fillMaxSize()
                        .background(brush = Brush.verticalGradient(palette.overlay))
                )
            } else if (customBackdrop != null) {
                // Single custom canva acting like image!
                customBackdrop()
                // Contrast gradient overlay
                Box(
                    modifier =
                    Modifier
                        .fillMaxSize()
                        .background(brush = Brush.verticalGradient(palette.overlay))
                )
            }
        }

        // Theme-specific backdrop decoration (glow orbs, fluted glass, ascii, rings, sun wash, grain)
        ShareThemeDecorations(
            palette = palette,
            imageUrl = imageUrl,
            backdropBitmap = backdropBitmap
        )

        content()

        // Minimal Branding at Bottom
        Column(
            modifier =
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.share_brand),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Black,
                color = palette.branding,
                letterSpacing = 4.sp
            )
        }
    }
}

/**
 * 9:16 Optimized Share Card for Artists
 */
