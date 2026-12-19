package me.avinas.tempo.data.remote.spotify

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotifyQuotaInterceptorTest {
    @Test
    fun oneReservationCoversRedirectsEndpointsAndAccounts() {
        val address = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress(address, 0), 0)
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            if (exchange.requestURI.path == "/redirect") {
                exchange.responseHeaders.set("Location", "/second")
                exchange.sendResponseHeaders(302, -1)
            } else {
                exchange.sendResponseHeaders(204, -1)
            }
            exchange.close()
        }
        server.start()

        var deadline: SpotifyQuotaDeadline? = null
        val budget = SpotifyRequestBudget(
            readDeadline = { deadline },
            writeDeadline = {
                deadline = it
                true
            },
            nowMs = { 1_000_000_000L },
            elapsedMs = { 30_000L },
            bootCount = 1
        )
        val limiter = SpotifyQuotaInterceptor(budget)
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = listOf(address)
            })
            .addInterceptor(limiter.localResponse)
            .addNetworkInterceptor(limiter.network)
            .build()
        try {
            val port = server.address.port
            client.newCall(
                Request.Builder().url("http://api.spotify.com:$port/redirect").build()
            ).execute().use {
                assertEquals(429, it.code)
                assertEquals("true", it.header(SPOTIFY_THROTTLED_HEADER))
                assertEquals("7200", it.header("Retry-After"))
            }
            assertEquals(1, requests.get())
            client.newCall(
                Request.Builder().url("http://api.spotify.com:$port/another")
                    .header("Authorization", "Bearer different-account").build()
            ).execute().use {
                assertEquals(429, it.code)
                assertEquals("true", it.header(SPOTIFY_THROTTLED_HEADER))
            }
            assertEquals(1, requests.get())
            client.newCall(
                Request.Builder().url("http://accounts.spotify.com:$port/api/token").build()
            ).execute().use {
                assertEquals(204, it.code)
                assertNull(it.header(SPOTIFY_THROTTLED_HEADER))
            }
            assertEquals(2, requests.get())
        } finally {
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }
}
