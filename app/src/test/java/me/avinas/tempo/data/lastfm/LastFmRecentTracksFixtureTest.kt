package me.avinas.tempo.data.lastfm

import com.squareup.moshi.Moshi
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.remote.lastfm.LastFmApi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class LastFmRecentTracksFixtureTest {
    @Test
    fun currentTrackAndInvalidDateAreDistinctFromCompletedScrobbles() = runBlocking {
        val payload = recentTracks("recent-tracks.json", 1)
        val history = checkNotNull(payload.recenttracks)
        val tracks = checkNotNull(history.track)
        val paging = checkNotNull(history.attr)

        val actual = tracks.map { track ->
            listOf(
                track.name,
                track.artist?.getArtistName(),
                track.album?.name,
                track.getTimestampMs(),
                track.isNowPlaying()
            )
        }
        assertEquals(
            listOf(
                listOf("Currently Playing", "Művész", null, null, true),
                listOf("Finished Song", "Művész", "Sample Album", 1_700_000_000_000L, false),
                listOf("Invalid Date", "Artist", null, null, false)
            ),
            actual
        )
        assertEquals(1, paging.getCurrentPage())
        assertEquals(2, paging.getTotalPages())
    }

    @Test
    fun emptyPagePastTheEndCarriesEvidenceForRestart() = runBlocking {
        val history = checkNotNull(recentTracks("past-end.json", 9).recenttracks)
        val paging = checkNotNull(history.attr)

        assertTrue(history.track.orEmpty().isEmpty())
        assertTrue(ImportResumePage.isPastEnd(paging.getCurrentPage(), paging.getTotalPages()))
    }

    @Test
    fun successfulHttpResponseCanContainAProviderError() = runBlocking {
        val rateLimited = recentTracks("rate-limited.json", 1)
        val privateProfile = recentTracks("private-profile.json", 1)

        assertEquals(29, rateLimited.error)
        assertEquals(17, privateProfile.error)
        assertNull(rateLimited.recenttracks)
        assertNull(privateProfile.recenttracks)
    }

    private suspend fun recentTracks(resource: String, requestedPage: Int) = checkNotNull(
        apiReturning(resource, requestedPage).getRecentTracks(
            user = "fixture",
            apiKey = "fixture-key",
            page = requestedPage
        ).also { assertEquals(200, it.code()) }.body()
    )

    private fun apiReturning(resource: String, requestedPage: Int): LastFmApi {
        val body = checkNotNull(javaClass.getResource("/import-lab/last-fm/$resource")).readText()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("user.getRecentTracks", request.url.queryParameter("method"))
            assertEquals(requestedPage.toString(), request.url.queryParameter("page"))
            okhttp3.Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return Retrofit.Builder()
            .baseUrl("https://fixture.invalid/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
            .build()
            .create(LastFmApi::class.java)
    }
}
