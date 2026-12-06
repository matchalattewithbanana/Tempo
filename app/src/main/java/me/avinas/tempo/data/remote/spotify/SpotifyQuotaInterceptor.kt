package me.avinas.tempo.data.remote.spotify

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

internal const val SPOTIFY_THROTTLED_HEADER = "X-Tempo-Spotify-Throttled"

internal class SpotifyQuotaInterceptor(private val budget: SpotifyRequestBudget) {
    private class QuotaUnavailable(val waitMs: Long) : IOException("Spotify request deferred by Tempo")

    // A network interceptor also sees HTTP follow-ups, which can otherwise bypass an application interceptor.
    val network = Interceptor { chain ->
        val request = chain.request()
        if (request.url.host != "api.spotify.com") return@Interceptor chain.proceed(request)
        val wait = budget.reserve()
        if (wait > 0L) throw QuotaUnavailable(wait)

        chain.proceed(request).also { response ->
            if (response.code == 429) {
                response.header("Retry-After")?.toLongOrNull()?.let(budget::extendForRetryAfter)
            }
        }
    }

    val localResponse = Interceptor { chain ->
        val request = chain.request()
        if (request.url.host == "api.spotify.com") {
            val wait = budget.remaining()
            if (wait > 0L) return@Interceptor deferred(request, wait)
        }
        try {
            chain.proceed(request)
        } catch (blocked: QuotaUnavailable) {
            deferred(request, blocked.waitMs)
        }
    }

    private fun deferred(request: Request, waitMs: Long): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(429)
            .message("Tempo Spotify request limit")
            .header(SPOTIFY_THROTTLED_HEADER, "true")
            .header("Retry-After", ((waitMs - 1) / 1_000 + 1).toString())
            .body("Tempo allows one Spotify Web API request every 120 minutes.".toResponseBody())
            .build()
}
