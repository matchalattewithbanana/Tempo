package me.avinas.tempo.data.remote.spotify

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpotifyAuthRaceIntegrationTest {
    private lateinit var storage: SpotifyTokenStorage
    private lateinit var context: Context
    private lateinit var client: OkHttpClient
    private lateinit var entered: CountDownLatch
    private lateinit var release: CountDownLatch

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        storage = SpotifyTokenStorage(context)
        storage.clearTokens()
        storage.clearPendingAuth()
        storage.setCustomClientId("1".repeat(32))
        entered = CountDownLatch(1)
        release = CountDownLatch(1)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS)) { "Token response barrier timed out" }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(
                    """{"access_token":"late","refresh_token":"late-refresh","expires_in":3600}"""
                        .toResponseBody("application/json".toMediaType())
                ).build()
        }.build()
    }

    @After fun tearDown() {
        release.countDown()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
        storage.clearTokens()
        storage.clearPendingAuth()
        storage.setCustomClientId("")
    }

    @Test fun delayedRefreshCannotReconnectAfterDisconnect() = runBlocking {
        withTimeout(10_000) {
            storage.saveTokens("expired", "refresh", 1L, "scope")
            val manager = SpotifyAuthManager(context, storage, client)
            val pending = async(Dispatchers.IO) { manager.getValidAccessToken() }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                manager.disconnect()
                release.countDown()
                assertNull(pending.await())
                assertNull(storage.getAccessToken())
                assertNull(storage.getRefreshToken())
                assertSame(SpotifyAuthManager.AuthState.NotConnected, manager.authState.value)
            } finally {
                release.countDown()
            }
        }
    }

    @Test
    fun delayedExchangeCannotReconnectOrConsumeNewLoginAfterDisconnect() = runBlocking {
        withTimeout(10_000) {
            val manager = SpotifyAuthManager(context, storage, client)
            val state = manager.startLoginFlow().data!!.getQueryParameter("state")!!
            val callback = Uri.parse("tempo://spotify-callback").buildUpon()
                .appendQueryParameter(
                    "state",
                    state
                ).appendQueryParameter("code", "test-code").build()
            val pending = async(Dispatchers.IO) { manager.handleCallback(callback) }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                manager.disconnect()
                assertFalse(storage.hasPendingAuth())
                manager.startLoginFlow()
                release.countDown()
                assertFalse(pending.await())
                assertFalse(manager.isConnected())
                assertTrue(storage.hasPendingAuth())
                assertSame(SpotifyAuthManager.AuthState.Connecting, manager.authState.value)
            } finally {
                release.countDown()
            }
        }
    }

    @Test fun clientIdChangeInvalidatesAnExchangeAlreadyInFlight() = runBlocking {
        withTimeout(10_000) {
            val manager = SpotifyAuthManager(context, storage, client)
            val state = manager.startLoginFlow().data!!.getQueryParameter("state")!!
            val callback = Uri.parse("tempo://spotify-callback").buildUpon()
                .appendQueryParameter(
                    "state",
                    state
                ).appendQueryParameter("code", "test-code").build()
            val pending = async(Dispatchers.IO) { manager.handleCallback(callback) }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                manager.setClientId("2".repeat(32))
                release.countDown()
                assertFalse(pending.await())
                assertNull(storage.getAccessToken())
                assertEquals("2".repeat(32), storage.getCustomClientId())
                assertSame(SpotifyAuthManager.AuthState.NotConnected, manager.authState.value)
            } finally {
                release.countDown()
            }
        }
    }

    @Test fun staleCallbackCannotOverwriteAnInFlightNewLogin() = runBlocking {
        withTimeout(10_000) {
            val manager = SpotifyAuthManager(context, storage, client)
            val oldState = manager.startLoginFlow().data!!.getQueryParameter("state")!!
            val newState = manager.startLoginFlow().data!!.getQueryParameter("state")!!
            fun callback(state: String) = Uri.parse("tempo://spotify-callback").buildUpon()
                .appendQueryParameter(
                    "state",
                    state
                ).appendQueryParameter("code", "test-code").build()
            val pending = async(Dispatchers.IO) { manager.handleCallback(callback(newState)) }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                assertFalse(manager.handleCallback(callback(oldState)))
                assertSame(SpotifyAuthManager.AuthState.Connecting, manager.authState.value)
                release.countDown()
                assertTrue(pending.await())
                assertEquals("late", storage.getAccessToken())
            } finally {
                release.countDown()
            }
        }
    }

    @Test
    fun reconnectCancelsRunningAndQueuedImportsAndRejectsTheirOldTokenRequests() = runBlocking {
        withTimeout(10_000) {
            storage.saveTokens("first", "refresh", Long.MAX_VALUE, "scope")
            val manager = SpotifyAuthManager(context, storage, client)
            val importLock = Mutex()
            val running = CompletableDeferred<SpotifyAuthManager.ImportSession>()
            val queued = CompletableDeferred<Unit>()
            val activeImport = async {
                manager.withImportSession<Unit> { session ->
                    importLock.withLock {
                        running.complete(session)
                        awaitCancellation()
                    }
                }
            }
            val oldSession = running.await()
            val queuedImport = async {
                manager.withImportSession<Unit> { session ->
                    queued.complete(Unit)
                    importLock.withLock {
                        manager.ensureImportSession(session)
                        error("Obsolete import crossed the lock")
                    }
                }
            }
            queued.await()

            manager.disconnect()
            storage.saveTokens("second", "refresh", Long.MAX_VALUE, "scope")
            assertNull(activeImport.await())
            assertNull(queuedImport.await())
            assertNull(manager.getValidAccessToken(oldSession))
            val newSession = requireNotNull(manager.withImportSession { it })
            assertNotEquals(oldSession.cursorOwner, newSession.cursorOwner)
            assertEquals("second", manager.getValidAccessToken(newSession))

            // Refresh stores new tokens but preserves the identity of this connection.
            storage.saveTokens("refreshed", "refresh", Long.MAX_VALUE, "scope")
            val restoredManager = SpotifyAuthManager(context, SpotifyTokenStorage(context), client)
            assertEquals(
                newSession.cursorOwner,
                restoredManager.withImportSession {
                    it.cursorOwner
                }
            )
        }
    }
}
