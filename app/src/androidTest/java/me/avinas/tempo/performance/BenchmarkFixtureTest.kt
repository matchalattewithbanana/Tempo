package me.avinas.tempo.performance

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.MainActivity
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.ui.onboarding.dataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BenchmarkFixtureTest {
    @Test
    fun fixturePopulatesProductionHistoryAndRankingQueries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .build()
        withDatabase(inMemoryDatabase) { database ->
            seedBenchmarkLibrary(database, FIXED_ANCHOR)
            assertFixtureQueries(database, FIXED_ANCHOR)

            val history = database.statsDao().getHistory(limit = 50, offset = 0)
            val secondPage = database.statsDao().getHistory(limit = 50, offset = 50)
            assertEquals(50, history.size)
            assertEquals(50, secondPage.size)
            assertTrue(history.last().timestamp > secondPage.first().timestamp)
            assertTrue(history.map { it.id }.intersect(secondPage.map { it.id }.toSet()).isEmpty())
            assertEquals(ALBUM_COUNT, database.albumDao().getAllSync().size)
        }
    }

    @Test
    fun fixturePreservesExistingLibraryWhenPreparationIsRepeated() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inMemoryDatabase = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .build()
        withDatabase(inMemoryDatabase) { database ->
            seedBenchmarkLibrary(database, FIXED_ANCHOR)
            val refusal = runCatching { seedBenchmarkLibrary(database, FIXED_ANCHOR + DAY_MS) }
            assertTrue(refusal.exceptionOrNull() is IllegalStateException)
            assertFixtureQueries(database, FIXED_ANCHOR)
        }
    }

    @Test
    fun prepareFreshEmulatorAndVerifyPrimaryDestinations() {
        assumeTrue(InstrumentationRegistry.getArguments().getString(FIXTURE_ARGUMENT) == "yes")
        check(Build.HARDWARE in setOf("ranchu", "goldfish")) {
            "Tempo performance fixture preparation requires a disposable Android emulator."
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        val onboardingComplete = booleanPreferencesKey("onboarding_completed")
        val anchor = System.currentTimeMillis()
        runBlocking {
            check(context.dataStore.data.first()[onboardingComplete] != true) {
                "Use a fresh Tempo installation for performance fixture preparation."
            }
            val fixtureDatabase = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                "tempo.db"
            ).build()
            withDatabase(fixtureDatabase) { database ->
                seedBenchmarkLibrary(database, anchor)
                assertFixtureQueries(database, anchor)
            }
            context.dataStore.edit {
                it[onboardingComplete] = true
                it[booleanPreferencesKey("analytics_enabled")] = false
                it[booleanPreferencesKey("analytics_notice_dismissed")] = true
                it[intPreferencesKey("share_nudge_dismiss_count")] = 3
            }
        }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Keep the fresh emulator on app navigation, not the permission prompt.
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        val device = UiDevice.getInstance(instrumentation)
        ActivityScenario.launch(MainActivity::class.java).use {
            try {
                device.awaitSelected(0)
                device.openDestination(2)
                device.awaitFixtureTrack()
                device.openDestination(1)
                device.awaitFixtureTrack()
                device.openDestination(0)
            } catch (failure: IllegalStateException) {
                // Capture the actual failing window before ActivityScenario closes it.
                val diagnostics = File(context.filesDir, "benchmark-fixture-diagnostics")
                diagnostics.mkdirs()
                runCatching { device.takeScreenshot(File(diagnostics, "fixture-screen.png")) }
                runCatching { device.dumpWindowHierarchy(File(diagnostics, "fixture-window.xml")) }
                throw failure
            }
        }
    }

    private suspend fun withDatabase(database: AppDatabase, action: suspend (AppDatabase) -> Unit) {
        try {
            action(database)
        } finally {
            database.close()
        }
    }

    private fun UiDevice.awaitSelected(index: Int) {
        check(wait(Until.hasObject(By.res("tempo_nav_$index").selected(true)), 45_000L)) {
            "Tempo destination $index did not open after fixture preparation."
        }
    }

    private fun UiDevice.openDestination(index: Int) {
        val selector = By.res("tempo_nav_$index")
        val destination = checkNotNull(wait(Until.findObject(selector), 15_000L)) {
            "Tempo destination $index is missing after fixture preparation."
        }
        destination.click()
        awaitSelected(index)
    }

    private fun UiDevice.awaitFixtureTrack() {
        val track = By.textContains(TRACK_PREFIX)
        if (wait(Until.hasObject(track), 5_000L)) return
        // On compact windows, the ranking controls can fill the first screen.
        swipe(
            displayWidth / 2,
            displayHeight * 7 / 10,
            displayWidth / 2,
            displayHeight * 3 / 10,
            20
        )
        check(wait(Until.hasObject(track), 10_000L)) {
            "The current destination did not display a synthetic track."
        }
    }

    private suspend fun assertFixtureQueries(database: AppDatabase, anchor: Long) {
        assertEquals(ARTIST_COUNT, database.artistDao().getCount())
        assertEquals(TRACK_COUNT, database.trackDao().getCount())
        assertEquals(DAY_COUNT * PLAYS_PER_DAY, database.listeningEventDao().getCount())
        val ranked = database.statsDao()
            .getTopTracksByPlayCount(anchor - 7L * DAY_MS, anchor, 30, 0)
        assertEquals(30, ranked.size)
        assertTrue(ranked.all { it.title.startsWith(TRACK_PREFIX) })
    }

    private companion object {
        const val FIXTURE_ARGUMENT = "prepareTempoBenchmarkFixture"
        const val TRACK_PREFIX = "Tempo fixture track "
        const val ARTIST_COUNT = 6
        const val TRACK_COUNT = 60
        const val TRACKS_PER_ALBUM = 5
        const val ALBUM_COUNT = TRACK_COUNT / TRACKS_PER_ALBUM
        const val DAY_COUNT = 14
        const val PLAYS_PER_DAY = 48
        const val DAY_MS = 86_400_000L
        const val FIXED_ANCHOR = 1_797_163_200_000L
    }

    private suspend fun seedBenchmarkLibrary(database: AppDatabase, anchor: Long) =
        database.withTransaction {
            val tracks = database.trackDao()
            val events = database.listeningEventDao()
            val emptyLibrary = tracks.getCount() == 0 && events.getCount() == 0 &&
                database.artistDao().getCount() == 0 &&
                database.albumDao().getAllSync().isEmpty()
            check(emptyLibrary) { "Refusing to add the benchmark fixture to an existing library." }

            val artists = List(ARTIST_COUNT) {
                Artist(
                    name = "Tempo fixture artist ${it + 1}",
                    imageUrl = null
                )
            }
            val artistIds = database.artistDao().insertAll(artists)
            val albums = List(ALBUM_COUNT) { index ->
                Album(
                    title = "Tempo fixture album ${index + 1}",
                    artistId = artistIds[index / (ALBUM_COUNT / ARTIST_COUNT)],
                    releaseYear = null,
                    artworkUrl = null
                )
            }
            albums.forEach { database.albumDao().insert(it) }
            val trackIds = tracks.insertAll(
                List(TRACK_COUNT) { index ->
                    val album = albums[index / TRACKS_PER_ALBUM]
                    val artistIndex = index / (TRACK_COUNT / ARTIST_COUNT)
                    Track(
                        title = "$TRACK_PREFIX${index + 1}",
                        artist = artists[artistIndex].name,
                        album = album.title,
                        duration = 180_000L,
                        albumArtUrl = null,
                        spotifyId = null,
                        musicbrainzId = null,
                        primaryArtistId = album.artistId
                    )
                }
            )
            events.insertAllBatched(
                List(DAY_COUNT * PLAYS_PER_DAY) { index ->
                    val day = index / PLAYS_PER_DAY
                    val play = index % PLAYS_PER_DAY
                    val timestamp = anchor - day * DAY_MS - play * 1_200_000L
                    val skipped = (index + 1) % 11 == 0
                    ListeningEvent(
                        track_id = trackIds[(play + day * 17) % trackIds.size],
                        timestamp = timestamp,
                        playDuration = if (skipped) 24_000L else 162_000L,
                        completionPercentage = if (skipped) 13 else 90,
                        source = "tempo.benchmark.fixture",
                        wasSkipped = skipped
                    )
                }
            )
            val fixtureDate = Instant.ofEpochMilli(anchor)
                .atZone(ZoneId.systemDefault()).toLocalDate().toString()
            database.userPreferencesDao().edit {
                it.copy(
                    hasSeenSpotlightTutorial = true,
                    hasSeenStatsSortTutorial = true,
                    hasSeenStatsItemClickTutorial = true,
                    hasSeenHistoryCoachMark = true,
                    lastWeeklyReminderShown = fixtureDate,
                    lastMonthlyReminderShown = fixtureDate,
                    lastYearlyReminderShown = fixtureDate,
                    isGamificationEnabled = false
                )
            }
        }
}
