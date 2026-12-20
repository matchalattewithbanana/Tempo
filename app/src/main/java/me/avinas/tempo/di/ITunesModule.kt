package me.avinas.tempo.di

import com.squareup.moshi.Moshi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import me.avinas.tempo.BuildConfig
import me.avinas.tempo.data.remote.itunes.ITunesApi
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

/**
 * Provides iTunes Search API client.
 */
@Module
@InstallIn(SingletonComponent::class)
object ITunesModule {

    @Provides
    @Singleton
    @Named("itunes")
    fun provideiTunesOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Retrofit client for iTunes Search API.
     */
    @Provides
    @Singleton
    @Named("itunes")
    fun provideiTunesRetrofit(@Named("itunes") okHttpClient: OkHttpClient, moshi: Moshi): Retrofit =
        Retrofit.Builder()
            .baseUrl(ITunesApi.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

    /**
     * iTunes Search API interface.
     */
    @Provides
    @Singleton
    fun provideiTunesApi(@Named("itunes") retrofit: Retrofit): ITunesApi =
        retrofit.create(ITunesApi::class.java)
}
