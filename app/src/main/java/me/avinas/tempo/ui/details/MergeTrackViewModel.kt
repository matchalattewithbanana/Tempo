package me.avinas.tempo.ui.details

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.repository.TrackAliasRepository
import me.avinas.tempo.data.repository.TrackRepository

data class MergeTrackUiState(
    val query: String = "",
    val searchResults: List<Track> = emptyList(),
    val isSearching: Boolean = false,
    val mergeStatus: MergeStatus = MergeStatus.Idle,
    // For confirmation before merge
    val pendingMergeTarget: Track? = null
)

sealed class MergeStatus {
    object Idle : MergeStatus()
    object Processing : MergeStatus()
    object Success : MergeStatus()
    data class Error(val message: String) : MergeStatus()
}

@HiltViewModel
class MergeTrackViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val trackAliasRepository: TrackAliasRepository
) : ViewModel() {

    companion object {
        private const val TAG = "MergeTrackViewModel"
    }

    private val _uiState = MutableStateFlow(MergeTrackUiState())
    val uiState: StateFlow<MergeTrackUiState> = _uiState.asStateFlow()

    // Store the source track ID
    private var sourceTrackId: Long = -1
    private var searchJob: Job? = null

    /**
     * Set the source track ID (the track to be merged into another).
     * Always resets the UI state for a fresh dialog.
     */
    fun setSourceTrackId(id: Long) {
        cancelSearch()
        // Always reset state when dialog opens - this fixes issue where
        // previous error/success states persisted if same track selected again
        _uiState.value = MergeTrackUiState()
        sourceTrackId = id
    }

    /**
     * Handle search query changes.
     */
    fun onQueryChange(query: String) {
        if (_uiState.value.query == query) return
        searchJob?.cancel()
        val eligible = query.length >= 2
        _uiState.value = _uiState.value.copy(
            query = query,
            searchResults = emptyList(),
            isSearching = eligible
        )
        if (!eligible) return
        val sourceId = sourceTrackId
        searchJob = viewModelScope.launch {
            try {
                delay(200)
                val results = trackRepository.searchTracks(query).filter {
                    it.id != sourceId
                }.take(20)
                currentCoroutineContext().ensureActive()
                _uiState.value = _uiState.value.copy(searchResults = results, isSearching = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.e(TAG, "Search failed: ${e.message}", e)
                _uiState.value = _uiState.value.copy(
                    isSearching = false,
                    mergeStatus = MergeStatus.Error(e.message ?: "Search failed")
                )
            }
        }
    }

    /** Cancel only search work; a confirmed merge is a separate operation. */
    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        _uiState.value = _uiState.value.copy(isSearching = false)
    }

    /**
     * Select a track as the merge target, showing confirmation first.
     * This is the first step - does NOT execute the merge yet.
     *
     * @param targetTrack The track to potentially merge INTO
     */
    fun selectTrackForMerge(targetTrack: Track) {
        _uiState.value = _uiState.value.copy(pendingMergeTarget = targetTrack)
    }

    /**
     * Cancel the pending merge and clear selection.
     */
    fun cancelMerge() {
        _uiState.value = _uiState.value.copy(pendingMergeTarget = null)
    }

    /**
     * Confirm and execute the merge with the pending target.
     * This is the second step - actually performs the merge.
     */
    fun confirmMerge() {
        val targetTrack = _uiState.value.pendingMergeTarget ?: return

        if (sourceTrackId <= 0) {
            _uiState.value = _uiState.value.copy(
                mergeStatus = MergeStatus.Error("Source track not set"),
                pendingMergeTarget = null
            )
            return
        }

        // Prevent merging while already processing
        if (_uiState.value.mergeStatus is MergeStatus.Processing) {
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                mergeStatus = MergeStatus.Processing,
                pendingMergeTarget = null
            )
            try {
                val success = trackAliasRepository.mergeTracks(sourceTrackId, targetTrack.id)

                if (success) {
                    _uiState.value = _uiState.value.copy(mergeStatus = MergeStatus.Success)
                } else {
                    _uiState.value = _uiState.value.copy(
                        mergeStatus = MergeStatus.Error("Merge failed")
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Merge failed: ${e.message}", e)
                _uiState.value = _uiState.value.copy(
                    mergeStatus = MergeStatus.Error(e.message ?: "Merge failed")
                )
            }
        }
    }

    /**
     * Legacy method for direct merge without confirmation.
     * @deprecated Use selectTrackForMerge + confirmMerge instead
     */
    @Deprecated("Use selectTrackForMerge + confirmMerge for confirmation flow")
    fun mergeTracks(targetTrack: Track) {
        selectTrackForMerge(targetTrack)
        confirmMerge()
    }

    /**
     * Reset the merge status to idle.
     */
    fun resetStatus() {
        _uiState.value = _uiState.value.copy(mergeStatus = MergeStatus.Idle)
    }

    /**
     * Reset the entire UI state.
     */
    fun reset() {
        cancelSearch()
        sourceTrackId = -1
        _uiState.value = MergeTrackUiState()
    }
}
