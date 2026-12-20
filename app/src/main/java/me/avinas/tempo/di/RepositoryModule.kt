package me.avinas.tempo.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import me.avinas.tempo.data.repository.AlbumRepository
import me.avinas.tempo.data.repository.ArtistRepository
import me.avinas.tempo.data.repository.EnrichedMetadataRepository
import me.avinas.tempo.data.repository.ListeningRepository
import me.avinas.tempo.data.repository.PreferencesRepository
import me.avinas.tempo.data.repository.RoomAlbumRepository
import me.avinas.tempo.data.repository.RoomArtistRepository
import me.avinas.tempo.data.repository.RoomEnrichedMetadataRepository
import me.avinas.tempo.data.repository.RoomListeningRepository
import me.avinas.tempo.data.repository.RoomPreferencesRepository
import me.avinas.tempo.data.repository.RoomSpotifyRepository
import me.avinas.tempo.data.repository.RoomStatsRepository
import me.avinas.tempo.data.repository.RoomTrackRepository
import me.avinas.tempo.data.repository.SpotifyRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackRepository

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    abstract fun bindTrackRepository(impl: RoomTrackRepository): TrackRepository

    @Binds
    abstract fun bindListeningRepository(impl: RoomListeningRepository): ListeningRepository

    @Binds
    abstract fun bindArtistRepository(impl: RoomArtistRepository): ArtistRepository

    @Binds
    abstract fun bindAlbumRepository(impl: RoomAlbumRepository): AlbumRepository

    @Binds
    abstract fun bindEnrichedRepository(
        impl: RoomEnrichedMetadataRepository
    ): EnrichedMetadataRepository

    @Binds
    abstract fun bindPreferencesRepository(impl: RoomPreferencesRepository): PreferencesRepository

    @Binds
    abstract fun bindSpotifyRepository(impl: RoomSpotifyRepository): SpotifyRepository

    @Binds
    @Singleton
    abstract fun bindStatsRepository(impl: RoomStatsRepository): StatsRepository
}
