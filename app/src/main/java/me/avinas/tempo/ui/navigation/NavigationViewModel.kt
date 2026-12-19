package me.avinas.tempo.ui.navigation

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import me.avinas.tempo.data.repository.StatsRepository

@HiltViewModel
class NavigationViewModel @Inject constructor(private val statsRepository: StatsRepository) :
    ViewModel() {

    suspend fun getArtistIdByName(artistName: String): Long? =
        statsRepository.getArtistIdByName(artistName)

    suspend fun getAlbumIdByTitleAndArtist(albumTitle: String, artistName: String): Long? =
        statsRepository.getAlbumIdByTitleAndArtist(albumTitle, artistName)
}
