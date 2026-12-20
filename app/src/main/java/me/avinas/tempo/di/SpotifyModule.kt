package me.avinas.tempo.di

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.squareup.moshi.Moshi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import me.avinas.tempo.BuildConfig
import me.avinas.tempo.data.remote.spotify.SpotifyApi
import me.avinas.tempo.data.remote.spotify.SpotifyQuotaDeadline
import me.avinas.tempo.data.remote.spotify.SpotifyQuotaInterceptor
import me.avinas.tempo.data.remote.spotify.SpotifyRequestBudget
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object SpotifyModule {

    @Provides
    @Singleton
    @Named("spotify")
    fun provideSpotifyOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val quotaPrefs = context.getSharedPreferences("spotify_web_api_quota", Context.MODE_PRIVATE)
        val quota = SpotifyQuotaInterceptor(
            SpotifyRequestBudget(
                readDeadline = {
                    if (quotaPrefs.contains("next_request_at_ms")) {
                        SpotifyQuotaDeadline(
                            wall = quotaPrefs.getLong("next_request_at_ms", 0L),
                            elapsed = quotaPrefs.getLong("next_request_elapsed_ms", 0L),
                            bootCount = quotaPrefs.getInt("boot_count", -1)
                        )
                    } else {
                        null
                    }
                },
                writeDeadline = { deadline ->
                    quotaPrefs.edit()
                        .putLong("next_request_at_ms", deadline.wall)
                        .putLong("next_request_elapsed_ms", deadline.elapsed)
                        .putInt("boot_count", deadline.bootCount)
                        .commit()
                },
                nowMs = System::currentTimeMillis,
                elapsedMs = SystemClock::elapsedRealtime,
                bootCount = Settings.Global.getInt(
                    context.contentResolver,
                    Settings.Global.BOOT_COUNT,
                    -1
                )
            )
        )
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(quota.localResponse)
            .addInterceptor(logging)
            .addNetworkInterceptor(quota.network)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // Add retry on connection failure
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Retrofit client for Spotify Web API.
     */
    @Provides
    @Singleton
    @Named("spotify")
    fun provideSpotifyRetrofit(
        moshi: Moshi,
        @Named("spotify") okHttpClient: OkHttpClient
    ): Retrofit = Retrofit.Builder()
        .baseUrl(SpotifyApi.BASE_URL)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .client(okHttpClient)
        .build()

    /**
     * Spotify API service.
     */
    @Provides
    @Singleton
    fun provideSpotifyApi(@Named("spotify") retrofit: Retrofit): SpotifyApi =
        retrofit.create(SpotifyApi::class.java)
}
