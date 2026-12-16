package me.avinas.tempo.ui.components

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.github.takahirom.roborazzi.captureRoboImage
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.stats.ArtistDetails
import me.avinas.tempo.data.stats.TrackDetails
import me.avinas.tempo.ui.appearance.AppearanceRuntimePolicy
import me.avinas.tempo.ui.appearance.AppearanceSettings
import me.avinas.tempo.ui.appearance.AppearanceShape
import me.avinas.tempo.ui.appearance.AppearanceTone
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicyOverride
import me.avinas.tempo.ui.theme.TempoTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-mdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareCardsScreenshotTest {
    private val artist = ArtistDetails(
        artist = Artist(name = "Juniper Coast", imageUrl = null),
        listenersCount = null,
        personalPlayCount = 432,
        personalTotalTimeMs = 90_720_000L,
        firstDiscovery = null,
        topSongs = emptyList(),
        uniqueAlbumsPlayed = 4,
        uniqueTracksPlayed = 38,
        topGenres = listOf("Indie Pop", "Dream Pop"),
        listeningStreakDays = 14
    )

    private val badge = Badge(
        badgeId = "plays_1000",
        name = "Grand Maestro",
        description = "Master 1,000 tracks",
        iconName = "star",
        category = "MILESTONE",
        earnedAt = 1_736_942_400_000L,
        isEarned = true,
        stars = 3
    )

    private val song = TrackDetails(
        track = Track(
            title = "After the Rain",
            artist = artist.artist.name,
            album = "Coastal Light",
            duration = 210_000L,
            albumArtUrl = null,
            spotifyId = null,
            musicbrainzId = null
        ),
        playCount = 84,
        totalTimeMs = 17_640_000L,
        peakRank = 2,
        firstPlayed = 1_736_942_400_000L,
        lastPlayed = 1_739_620_800_000L,
        isFavorite = true
    )

    @Test
    fun artistDarkSharp() = dark("artist") { ArtistShareCard(artist, percentile = 2.0, theme = it) }

    @Test
    fun artistLightSoft() = light("artist") {
        ArtistShareCard(artist, percentile = 2.0, theme = it)
    }

    @Test
    fun badgeDarkSharp() = dark("badge") { BadgeShareCard(badge, userName = "Alex", theme = it) }

    @Test
    fun badgeLightSoft() = light("badge") { BadgeShareCard(badge, userName = "Alex", theme = it) }

    @Test
    fun songDarkSharp() = dark("song") { SongShareCard(song, theme = it, genre = "Indie Pop") }

    @Test
    fun songLightSoft() = light("song") { SongShareCard(song, theme = it, genre = "Indie Pop") }

    private fun dark(card: String, content: @Composable (ShareTheme) -> Unit) {
        capture("$card-share-card-dark-sharp", AppearanceTone.DARK, AppearanceShape.SHARP) {
            content(ShareTheme.MIDNIGHT)
        }
    }

    private fun light(card: String, content: @Composable (ShareTheme) -> Unit) {
        capture("$card-share-card-light-soft", AppearanceTone.LIGHT, AppearanceShape.SOFT) {
            content(ShareTheme.DAYLIGHT)
        }
    }

    private fun capture(
        name: String,
        tone: AppearanceTone,
        shape: AppearanceShape,
        content: @Composable () -> Unit
    ) {
        captureRoboImage(filePath = "src/test/screenshots/components/$name.png") {
            val settings = AppearanceSettings(tone = tone, shape = shape, reduceMotion = true)
            val policy = AppearanceRuntimePolicy.resolve(
                settings = settings,
                systemAnimationsEnabled = false,
                powerSave = false,
                lowRam = false,
                thermalLimited = false,
                foreground = true
            )
            CompositionLocalProvider(LocalAppearanceRuntimePolicyOverride provides policy) {
                TempoTheme(appearance = settings, preview = true) { content() }
            }
        }
    }
}
