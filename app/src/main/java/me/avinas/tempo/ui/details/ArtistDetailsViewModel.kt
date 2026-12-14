package me.avinas.tempo.ui.details

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.repository.ArtistRenameRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.stats.ArtistDetails
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import me.avinas.tempo.data.repository.ManualMetadataRepository
import me.avinas.tempo.data.repository.ArtistManualFields
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArtistDetailsViewModel @Inject constructor(
    private val statsRepository: StatsRepository,
    private val artistRenameRepository: ArtistRenameRepository,
    private val manualMetadataRepository: ManualMetadataRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    companion object {
        private const val TAG = "ArtistDetailsViewModel"
    }

    // Get artist ID or name from saved state (for deep linking / process death)
    private val savedArtistId: Long = savedStateHandle["artistId"] ?: 0L
    private val savedArtistName: String? = savedStateHandle["artistName"]

    // Current loading identifiers
    private var currentArtistId: Long? = null
    private var currentArtistName: String? = null
    private var artistLoadJob: Job? = null
    private var artistLoadGeneration = 0L

    // Guards on-demand image fetch so it fires once per screen entry, not on every reload
    private var hasTriggeredImageRefresh = false

    private val _uiState = MutableStateFlow(ArtistDetailsUiState())
    val uiState: StateFlow<ArtistDetailsUiState> = _uiState.asStateFlow()

    init {
        // Load from saved state if available
        if (savedArtistId > 0) {
            loadArtistById(savedArtistId)
        } else if (!savedArtistName.isNullOrEmpty()) {
            loadArtistByName(savedArtistName)
        }
        
        // Observe metadata updates from enrichment to refresh artist image
        viewModelScope.launch {
            statsRepository.observeMetadataUpdates().collect {
                // Only reload if we're currently viewing an artist and refreshing
                val artistId = currentArtistId
                if (artistId != null && _uiState.value.isRefreshingImage) {
                    Log.d(TAG, "Metadata updated, reloading artist $artistId")
                    reloadArtistQuietly(artistId)
                }
            }
        }
    }

    fun loadArtistById(artistId: Long) {
        if (artistId <= 0) return
        if (currentArtistId == artistId &&
            (artistLoadJob?.isActive == true || _uiState.value.artistDetails != null)
        ) return

        artistLoadJob?.cancel()
        val generation = ++artistLoadGeneration
        currentArtistId = artistId
        currentArtistName = null
        hasTriggeredImageRefresh = false
        _uiState.update { it.beginArtistRequest() }

        Log.d(TAG, "Loading details for artist ID: $artistId")

        artistLoadJob = viewModelScope.launch {
            try {
                val details = statsRepository.getArtistDetails(artistId)
                if (generation != artistLoadGeneration) return@launch

                Log.d(TAG, "Successfully loaded details for artist ID $artistId: name=${details.artist.name}, playCount=${details.personalPlayCount}, imageUrl=${details.artist.imageUrl}")

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        artistDetails = details,
                        error = null
                    )
                }

                // Fetch percentile
                if (details.personalPlayCount > 0) {
                    publishArtistPercentile(details.personalPlayCount, generation)
                }

                // On-demand artist image: if missing, fetch it now (once per screen entry).
                // refreshArtistImage() does the API lookup + reloads, so the observer isn't needed here.
                if (generation == artistLoadGeneration && !hasTriggeredImageRefresh
                    && details.artist.imageUrl.isNullOrBlank()
                    && details.personalPlayCount > 0) {
                    hasTriggeredImageRefresh = true
                    refreshArtistImage()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: NoSuchElementException) {
                if (generation != artistLoadGeneration) return@launch
                Log.w(TAG, "Artist not found with ID: $artistId")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Artist not found"
                    )
                }
            } catch (e: Exception) {
                if (generation != artistLoadGeneration) return@launch
                Log.e(TAG, "Failed to load artist details for ID $artistId", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load artist details"
                    )
                }
            }
        }
    }

    fun loadArtistByName(artistName: String) {
        if (artistName.isBlank()) return
        if (currentArtistName == artistName &&
            (artistLoadJob?.isActive == true || _uiState.value.artistDetails != null)
        ) return

        artistLoadJob?.cancel()
        val generation = ++artistLoadGeneration
        currentArtistName = artistName
        currentArtistId = null
        hasTriggeredImageRefresh = false
        _uiState.update { it.beginArtistRequest() }

        Log.d(TAG, "Loading details for artist name: '$artistName'")

        artistLoadJob = viewModelScope.launch {
            try {
                val details = statsRepository.getArtistDetailsByName(artistName)
                if (generation != artistLoadGeneration) return@launch

                if (details != null) {
                    Log.d(TAG, "Successfully loaded details for '$artistName': playCount=${details.personalPlayCount}, imageUrl=${details.artist.imageUrl}")
                } else {
                    Log.w(TAG, "No details found for artist: '$artistName'")
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        artistDetails = details,
                        error = if (details == null) "No listening history found for $artistName" else null
                    )
                }

                // Fetch percentile if details loaded successfully
                if (details != null && details.personalPlayCount > 0) {
                    publishArtistPercentile(details.personalPlayCount, generation)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (generation != artistLoadGeneration) return@launch
                Log.e(TAG, "Failed to load artist details for '$artistName'", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load artist details"
                    )
                }
            }
        }
    }

    private suspend fun publishArtistPercentile(playCount: Int, generation: Long) {
        try {
            val percentile = statsRepository.getArtistRankPercentile(
                playCount,
                me.avinas.tempo.data.stats.TimeRange.ALL_TIME
            )
            if (generation == artistLoadGeneration) {
                _uiState.update { it.copy(artistPercentile = percentile) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Could not load optional artist percentile", failure)
        }
    }

    fun retry() {
        when {
            currentArtistId != null && currentArtistId!! > 0 -> loadArtistById(currentArtistId!!)
            !currentArtistName.isNullOrBlank() -> loadArtistByName(currentArtistName!!)
        }
    }

    /**
     * Reload artist details without showing loading state.
     * Used when refreshing after metadata updates from enrichment.
     */
    private suspend fun reloadArtistQuietly(artistId: Long) {
        if (currentArtistId != artistId) return
        val generation = artistLoadGeneration
        try {
            // Don't invalidate entire cache - enrichment already did that
            // Just fetch fresh data for this specific artist
            val details = statsRepository.getArtistDetails(artistId)
            if (generation != artistLoadGeneration) return

            Log.d(TAG, "Quietly reloaded artist $artistId: imageUrl=${details.artist.imageUrl}")
            
            _uiState.update {
                it.copy(
                    artistDetails = details,
                    isRefreshingImage = false // Hide loading state now that we have fresh data
                )
            }
            
            // Update percentile if needed
            if (details.personalPlayCount > 0) {
                publishArtistPercentile(details.personalPlayCount, generation)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Failed to quietly reload artist $artistId", e)
            if (generation == artistLoadGeneration) {
                _uiState.update { it.copy(isRefreshingImage = false) }
            }
        }
    }

    /**
     * Refresh artist image by directly searching for this specific artist via API.
     * This searches for the artist by name (not by track), so it always gets
     * the correct image for THIS artist, not a track's primary artist.
     */
    fun refreshArtistImage() {
        val generation = artistLoadGeneration
        viewModelScope.launch {
            try {
                val artistId = currentArtistId
                if (artistId != null && artistId > 0) {
                    Log.d(TAG, "Refreshing artist image for artist ID: $artistId")
                    _uiState.update { it.copy(isRefreshingImage = true) }

                    // Directly search for this artist's image via API
                    val newImageUrl = statsRepository.refreshArtistImageDirectly(artistId)

                    Log.d(TAG, "Artist image refresh result: ${newImageUrl?.take(80) ?: "null"}")

                    // Reload artist details with the new image
                    val details = statsRepository.getArtistDetails(artistId)
                    if (generation != artistLoadGeneration) return@launch
                    _uiState.update {
                        it.copy(
                            artistDetails = details,
                            isRefreshingImage = false
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh artist image", e)
                if (generation == artistLoadGeneration) {
                    _uiState.update {
                        it.copy(error = "Failed to refresh artist image", isRefreshingImage = false)
                    }
                }
            }
        }
    }

    fun showMetadataEditor() {
        _uiState.update { it.copy(metadataEditor = it.artistDetails?.artist?.takeIf { artist -> artist.id > 0L },
            manualMetadataError = false) }
    }

    fun dismissMetadataEditor() {
        if (!_uiState.value.isSavingManualMetadata) {
            _uiState.update { it.copy(metadataEditor = null, manualMetadataError = false) }
        }
    }

    fun saveMetadataEditor(draft: ArtistManualFields) {
        val original = _uiState.value.metadataEditor ?: return
        if (_uiState.value.isSavingManualMetadata) return
        _uiState.update { it.copy(isSavingManualMetadata = true, manualMetadataError = false) }
        viewModelScope.launch {
            try {
                val saved = manualMetadataRepository.saveArtist(original, draft)
                _uiState.update { state -> state.copy(
                    metadataEditor = null,
                    isSavingManualMetadata = false,
                    artistDetails = state.artistDetails?.takeIf { it.artist.id == saved.id }
                        ?.let { details ->
                            details.copy(
                                artist = saved,
                                topGenres = saved.genres.take(5),
                                country = if (saved.countryManuallySet) saved.country else saved.country ?: details.country,
                            )
                        } ?: state.artistDetails,
                ) }
                if (currentArtistId == saved.id) reloadArtistQuietly(saved.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Manual artist metadata save failed", error)
                _uiState.update { it.copy(isSavingManualMetadata = false, manualMetadataError = true) }
            }
        }
    }

    // Rename Flow

    /** Show the rename dialog. */
    fun showRenameDialog() {
        _uiState.update { it.copy(
            showRenameDialog = true,
            detectedSplitArtists = emptyList(),
            isDetectingSplits = false,
            isRenaming = false,
            renameSuccess = null
        ) }
    }

    /** Hide the rename dialog and reset rename state. */
    fun dismissRenameDialog() {
        _uiState.update { it.copy(
            showRenameDialog = false,
            detectedSplitArtists = emptyList(),
            isDetectingSplits = false,
            isRenaming = false,
            renameSuccess = null
        ) }
    }

    // Split Flow

    /** Show the split-artist dialog. */
    fun showSplitDialog() {
        _uiState.update { it.copy(showSplitDialog = true) }
    }

    /** Hide the split-artist dialog. */
    fun dismissSplitDialog() {
        _uiState.update { it.copy(showSplitDialog = false) }
    }

    /**
     * Detect if the new name matches split fragments of other artists in the DB.
     * If no splits found, immediately performs a simple rename.
     */
    fun detectSplitsAndRename(newName: String) {
        val artistId = currentArtistId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isDetectingSplits = true, renameSuccess = null) }
            try {
                val splits = artistRenameRepository.detectSplitArtists(newName, artistId)
                if (splits.isEmpty()) {
                    // No splits detected — just rename directly
                    _uiState.update { it.copy(isDetectingSplits = false) }
                    performRename(artistId, newName, emptyList())
                } else {
                    // Found split artists — show merge confirmation
                    _uiState.update { it.copy(
                        detectedSplitArtists = splits,
                        isDetectingSplits = false
                    ) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to detect splits", e)
                _uiState.update { it.copy(isDetectingSplits = false, renameSuccess = false) }
            }
        }
    }

    /** Rename and merge the detected split artists. */
    fun confirmRenameAndMerge(newName: String, mergeIds: List<Long>) {
        val artistId = currentArtistId ?: return
        performRename(artistId, newName, mergeIds)
    }

    /** Rename only, without merging any splits. */
    fun confirmRenameOnly(newName: String) {
        val artistId = currentArtistId ?: return
        performRename(artistId, newName, emptyList())
    }

    private fun performRename(artistId: Long, newName: String, mergeIds: List<Long>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRenaming = true, renameSuccess = null) }
            try {
                val resultArtistId = artistRenameRepository.renameAndMerge(artistId, newName, mergeIds)
                _uiState.update { it.copy(isRenaming = false, renameSuccess = resultArtistId != null) }

                if (resultArtistId != null) {
                    Log.i(TAG, "Successfully renamed artist $artistId to '$newName' (result ID: $resultArtistId)")
                    // Force reload to show updated name/stats
                    // Use resultArtistId because a merge may have moved data to a different artist
                    currentArtistId = null // Reset so loadArtistById doesn't skip
                    loadArtistById(resultArtistId)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Rename failed", e)
                _uiState.update { it.copy(isRenaming = false, renameSuccess = false) }
            }
        }
    }
}

@androidx.compose.runtime.Immutable
data class ArtistDetailsUiState(
    val isLoading: Boolean = true,
    val artistDetails: ArtistDetails? = null,
    val artistPercentile: Double? = null,
    val error: String? = null,
    val isRefreshingImage: Boolean = false,
    // Rename state
    val showRenameDialog: Boolean = false,
    val detectedSplitArtists: List<Artist> = emptyList(),
    val isDetectingSplits: Boolean = false,
    val isRenaming: Boolean = false,
    val renameSuccess: Boolean? = null,
    // Split state
    val showSplitDialog: Boolean = false,
    val metadataEditor: Artist? = null,
    val isSavingManualMetadata: Boolean = false,
    val manualMetadataError: Boolean = false,
)
