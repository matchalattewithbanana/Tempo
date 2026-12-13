package me.avinas.tempo.performance

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.MainActivity
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.ui.onboarding.dataStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BenchmarkFixtureTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun fixturePopulatesProductionHistoryAndRankingQueries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        withDatabase(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()) { database ->
            seedBenchmarkLibrary(database, FIXED_ANCHOR)
            assertFixtureQueries(database, FIXED_ANCHOR)

            val history = database.statsDao().getHistory(limit = 50, offset = 0)
            val secondPage = database.statsDao().getHistory(limit = 50, offset = 50)
            assertEquals(50, history.size)
            assertEquals(50, secondPage.size)
            assertTrue(history.last().timestamp > secondPage.first().timestamp)
            assertTrue(history.map { it.id }.intersect(secondPage.map { it.id }.toSet()).isEmpty())
            assertEquals(12, database.albumDao().getAllSync().size)
        }
    }

    @Test fun fixturePreservesExistingLibraryWhenPreparationIsRepeated() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        withDatabase(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()) { database ->
            seedBenchmarkLibrary(database, FIXED_ANCHOR)
            val refusal = runCatching { seedBenchmarkLibrary(database, FIXED_ANCHOR + DAY_MS) }
            assertTrue(refusal.exceptionOrNull() is IllegalStateException)
            assertFixtureQueries(database, FIXED_ANCHOR)
        }
    }

    @Test fun prepareFreshEmulatorAndVerifyPrimaryDestinations() {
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
            withDatabase(Room.databaseBuilder(context, AppDatabase::class.java, "tempo.db").build()) { database ->
                seedBenchmarkLibrary(database, anchor)
                assertFixtureQueries(database, anchor)
            }
            context.dataStore.edit {
                it[onboardingComplete] = true
                it[booleanPreferencesKey("analytics_enabled")] = false
                it[booleanPreferencesKey("analytics_notice_dismissed")] = true
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            awaitSelected(0)
            compose.onNodeWithTag("tempo_nav_2").performClick()
            awaitSelected(2)
            awaitFixtureTrack()
            compose.onNodeWithTag("tempo_nav_1").performClick()
            awaitSelected(1)
            awaitFixtureTrack()
            compose.onNodeWithTag("tempo_nav_0").performClick()
            awaitSelected(0)
        }
    }

    private suspend fun withDatabase(database: AppDatabase, action: suspend (AppDatabase) -> Unit) {
        try {
            action(database)
        } finally {
            database.close()
        }
    }

    private fun awaitSelected(index: Int) {
        val selectedDestination = hasTestTag("tempo_nav_$index") and isSelected()
        compose.waitUntil(15_000L) {
            compose.onAllNodes(selectedDestination).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(selectedDestination).assertIsDisplayed()
    }

    private fun awaitFixtureTrack() {
        compose.waitUntil(15_000L) {
            compose.onAllNodesWithText(TRACK_PREFIX, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private suspend fun assertFixtureQueries(database: AppDatabase, anchor: Long) {
        assertEquals(ARTIST_COUNT, database.artistDao().getCount())
        assertEquals(TRACK_COUNT, database.trackDao().getCount())
        assertEquals(DAY_COUNT * PLAYS_PER_DAY, database.listeningEventDao().getCount())
        val ranked = database.statsDao().getTopTracksByPlayCount(anchor - 7L * DAY_MS, anchor, 30, 0)
        assertEquals(30, ranked.size)
        assertTrue(ranked.all { it.title.startsWith(TRACK_PREFIX) })
    }

    private companion object {
        const val FIXTURE_ARGUMENT = "prepareTempoBenchmarkFixture"
        const val TRACK_PREFIX = "Tempo fixture track "
        const val ARTIST_COUNT = 6
        const val TRACK_COUNT = 60
        const val DAY_COUNT = 14
        const val PLAYS_PER_DAY = 48
        const val DAY_MS = 86_400_000L
        const val FIXED_ANCHOR = 1_797_163_200_000L
    }

    private suspend fun seedBenchmarkLibrary(database: AppDatabase, anchor: Long) = database.withTransaction {
        val tracks = database.trackDao()
        val events = database.listeningEventDao()
        check(tracks.getCount() == 0 && events.getCount() == 0 &&
            database.artistDao().getCount() == 0 && database.albumDao().getAllSync().isEmpty()
        ) { "Refusing to add the benchmark fixture to an existing library." }

        val artists = List(ARTIST_COUNT) { Artist(name = "Tempo fixture artist ${it + 1}", imageUrl = null) }
        val artistIds = database.artistDao().insertAll(artists)
        val trackIds = tracks.insertAll(List(TRACK_COUNT) { index ->
            val artistIndex = index / (TRACK_COUNT / ARTIST_COUNT)
            Track(
                title = "$TRACK_PREFIX${index + 1}",
                artist = artists[artistIndex].name,
                album = "Tempo fixture album ${index / 5 + 1}",
                duration = 180_000L,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                primaryArtistId = artistIds[artistIndex],
            )
        })
        events.insertAllBatched(List(DAY_COUNT * PLAYS_PER_DAY) { index ->
            val day = index / PLAYS_PER_DAY
            val play = index % PLAYS_PER_DAY
            val timestamp = anchor - day * DAY_MS - (play + 1L) * 1_200_000L
            val skipped = index % 11 == 0
            ListeningEvent(
                track_id = trackIds[(play + day * 17) % trackIds.size],
                timestamp = timestamp,
                playDuration = if (skipped) 24_000L else 162_000L,
                completionPercentage = if (skipped) 13 else 90,
                source = "tempo.benchmark.fixture",
                wasSkipped = skipped,
            )
        })
        database.userPreferencesDao().edit {
            it.copy(
                hasSeenSpotlightTutorial = true,
                hasSeenStatsSortTutorial = true,
                hasSeenStatsItemClickTutorial = true,
                hasSeenHistoryCoachMark = true,
            )
        }
    }
}
