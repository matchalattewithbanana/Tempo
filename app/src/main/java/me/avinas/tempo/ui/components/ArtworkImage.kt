package me.avinas.tempo.ui.components

import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.avinas.tempo.data.enrichment.MusicBrainzEnrichmentService
import me.avinas.tempo.utils.safeBitmapEdge

private const val TAG = "ArtworkImage"

/**
 * Album art image with tiered fallback resolution:
 * 1. Attempts remote [albumArtUrl].
 * 2. Falls back to [localArtUrl] if remote fails or is unavailable.
 * 3. Triggers [onHotlinkSuccess] to purge the local file once the remote asset loads.
 */
@Composable
fun ArtworkImage(
    albumArtUrl: String?,
    localArtUrl: String? = null,
    contentDescription: String?,
    modifier: Modifier = Modifier.fillMaxSize(),
    contentScale: ContentScale = ContentScale.Crop,
    placeholderEmoji: String = "🎵",
    targetSizePx: Int = 1024,
    onHotlinkSuccess: ((String) -> Unit)? = null,
    onPaletteExtracted: ((Color) -> Unit)? = null,
    onArtworkReady: ((android.graphics.Bitmap, Palette?) -> Unit)? = null,
    onImageLoaded: (() -> Unit)? = null,
    onImageError: ((Throwable?) -> Unit)? = null
) {
    val context = LocalContext.current
    // Get the singleton ImageLoader with our cache configuration
    // This uses the ImageLoaderFactory implementation in TempoApplication
    // which provides the Hilt-injected singleton with 50MB disk cache
    val imageLoader = context.imageLoader

    // State to track if we should try local fallback
    var useLocalFallback by remember(albumArtUrl, localArtUrl) { mutableStateOf(false) }

    // Determine which URL to use - only proceed if we have valid data
    val urlToLoad =
        when {
            !useLocalFallback && !albumArtUrl.isNullOrBlank() -> {
                // Try enriched hotlink first (fix HTTP to HTTPS)
                MusicBrainzEnrichmentService.fixHttpUrl(albumArtUrl)
            }

            !localArtUrl.isNullOrBlank() -> {
                localArtUrl
            }

            else -> {
                null
            }
        }

    // Show placeholder if no valid URL
    if (urlToLoad.isNullOrBlank()) {
        // No URL - show placeholder
        ArtworkPlaceholder(placeholderEmoji, contentDescription, modifier)
    } else {
        val isHotlink = !useLocalFallback && !albumArtUrl.isNullOrBlank()

        // Create a stable cache key that ignores URL parameters and size
        val cacheKey =
            remember(urlToLoad) {
                createCacheKey(urlToLoad)
            }

        // Create a stable, cacheable image request with aggressive caching
        val imageRequest =
            remember(context, urlToLoad, cacheKey, targetSizePx) {
                // Caller-supplied edge, so bound it: an unbounded request would decode (and then
                // hand to this composable's painter) a bitmap of the source's own dimensions.
                val boundedEdge = safeBitmapEdge(targetSizePx)
                ImageRequest
                    .Builder(context)
                    .data(urlToLoad)
                    // Force aggressive caching
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .networkCachePolicy(CachePolicy.ENABLED)
                    // Use smart cache keys that normalize URLs for better cache hits
                    .memoryCacheKey("$cacheKey:$targetSizePx")
                    .diskCacheKey(cacheKey)
                    // EXACT precision with a bounded edge guarantees the decoded bitmap never
                    // exceeds a safe size, preventing Canvas "too large bitmap" crashes on
                    // devices with strict software bitmap limits.
                    .precision(Precision.EXACT)
                    .scale(Scale.FILL)
                    .size(Size(boundedEdge, boundedEdge))
                    .build()
            }

        // Use the singleton ImageLoader with painter
        val painter =
            rememberAsyncImagePainter(
                model = imageRequest,
                imageLoader = imageLoader,
                contentScale = contentScale
            )

        // Coil exposes a StateFlow, not Compose snapshot state. Collect the flow
        // directly so fallback, errors and success callbacks receive real changes.
        val painterState by painter.state.collectAsStateWithLifecycle()
        val latestLoaded by rememberUpdatedState(onImageLoaded)
        val latestError by rememberUpdatedState(onImageError)
        val latestHotlink by rememberUpdatedState(onHotlinkSuccess)
        val latestPalette by rememberUpdatedState(onPaletteExtracted)
        val latestArtwork by rememberUpdatedState(onArtworkReady)
        val hasCanvasCallbacks = onPaletteExtracted != null || onArtworkReady != null

        LaunchedEffect(painterState, imageRequest) {
            when (val state = painterState) {
                is AsyncImagePainter.State.Success -> {
                    if (state.result.request.data != imageRequest.data) return@LaunchedEffect
                    latestLoaded?.invoke()
                    if (isHotlink && !localArtUrl.isNullOrBlank() &&
                        localArtUrl.startsWith("file://")
                    ) {
                        latestHotlink?.invoke(albumArtUrl!!)
                    }
                }
                is AsyncImagePainter.State.Error -> {
                    if (state.result.request.data != imageRequest.data) return@LaunchedEffect
                    latestError?.invoke(state.result.throwable)
                    if (isHotlink && !localArtUrl.isNullOrBlank()) {
                        Log.w(TAG, "Hotlink failed: $urlToLoad, falling back to local")
                        useLocalFallback = true
                    }
                }
                else -> Unit
            }
        }

        // Keep CPU-heavy bitmap copying and palette analysis off the UI thread.
        // A changed request or disposed composable cancels publication of stale colors.
        LaunchedEffect(painterState, imageRequest, hasCanvasCallbacks) {
            val state = painterState as? AsyncImagePainter.State.Success ?: return@LaunchedEffect
            if (!hasCanvasCallbacks ||
                state.result.request.data != imageRequest.data
            ) {
                return@LaunchedEffect
            }
            val bitmap = (state.result.image as? BitmapImage)?.bitmap ?: return@LaunchedEffect
            val result = try {
                withContext(Dispatchers.Default) {
                    val software = if (bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
                        bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    } else {
                        bitmap
                    }
                    val palette = Palette.from(software).generate()
                    Triple(software, palette, palette.dominantSwatch?.rgb ?: averageColor(software))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Could not analyze album artwork", failure)
                return@LaunchedEffect
            }
            latestPalette?.invoke(Color(result.third))
            latestArtwork?.invoke(result.first, result.second)
        }

        if (painterState is AsyncImagePainter.State.Error &&
            (!isHotlink || localArtUrl.isNullOrBlank())
        ) {
            ArtworkPlaceholder(placeholderEmoji, contentDescription, modifier)
        } else {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier
            )
        }
    }
}

/**
 * Grid-average color of a bitmap - cheap fallback when Palette returns no
 * swatches (flat, near-white, or low-saturation artwork).
 */
private fun averageColor(bitmap: android.graphics.Bitmap): Int {
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0L
    val stepX = maxOf(1, bitmap.width / 8)
    val stepY = maxOf(1, bitmap.height / 8)
    var x = 0
    while (x < bitmap.width) {
        var y = 0
        while (y < bitmap.height) {
            val c = bitmap.getPixel(x, y)
            r += android.graphics.Color.red(c)
            g += android.graphics.Color.green(c)
            b += android.graphics.Color.blue(c)
            n++
            y += stepY
        }
        x += stepX
    }
    return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}

/**
 * Placeholder for album art when no image is available.
 */
@Composable
private fun ArtworkPlaceholder(emoji: String, description: String?, modifier: Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji,
            modifier = Modifier.clearAndSetSemantics {
                if (description != null) contentDescription = description
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Extension function to fix HTTP URLs to HTTPS.
 * Can be used in places where ArtworkImage composable isn't suitable.
 */
fun String?.fixAlbumArtUrl(): String? = MusicBrainzEnrichmentService.fixHttpUrl(this)
