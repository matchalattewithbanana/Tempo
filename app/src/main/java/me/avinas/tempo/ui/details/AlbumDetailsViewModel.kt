package me.avinas.tempo.ui.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.avinas.tempo.R
import me.avinas.tempo.data.local.dao.AlbumDao
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.repository.AlbumMetadataFields
import me.avinas.tempo.data.repository.AlbumMetadataRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.stats.AlbumDetails
import me.avinas.tempo.data.stats.TrackWithStats

@HiltViewModel
class AlbumDetailsViewModel @Inject constructor(
    private val statsRepository: StatsRepository,
    private val albumMetadata: AlbumMetadataRepository,
    albumDao: AlbumDao,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val albumId: Long = checkNotNull(savedStateHandle["albumId"])

    private val _uiState = MutableStateFlow(AlbumDetailsUiState())
    val uiState: StateFlow<AlbumDetailsUiState> = _uiState.asStateFlow()

    val coverArtwork = albumDao.observeCoverArtwork(albumId).observeWithRetry()
    val releaseMetadata = albumDao.observeReleaseMetadata(albumId).observeWithRetry()

    // ponytail: single debounce job instead of a Flow; the query is a string field
    // in state, so a plain Job is the smallest thing that debounces without a Flow pipeline.
    private var searchJob: Job? = null
    private var detailsJob: Job? = null
    private var metadataLookupJob: Job? = null
    private var metadataLookupVersion = 0L
    private var originalMetadata: AlbumMetadataFields? = null

    init {
        loadAlbumDetails()
    }

    private fun loadAlbumDetails() {
        detailsJob?.cancel()
        detailsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.albumDetails == null, error = null) }
            try {
                val details = statsRepository.getAlbumDetails(albumId)
                currentCoroutineContext().ensureActive()
                // Deduplicate tracks once in ViewModel instead of on every recomposition
                val deduplicatedDetails = details.copy(
                    tracks = details.tracks.distinctBy { it.track.id }
                )

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        albumDetails = deduplicatedDetails
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                _uiState.update {
                    val message = when {
                        it.albumDetails != null -> R.string.listen_refresh_failed
                        failure is NoSuchElementException -> R.string.album_not_found
                        else -> R.string.error_generic
                    }
                    it.copy(isLoading = false, error = message)
                }
            }
        }
    }

    fun refresh() {
        loadAlbumDetails()
    }

    fun toggleEditMode() {
        _uiState.update { it.copy(isEditMode = !it.isEditMode) }
    }

    fun openMetadataEditor(album: Album) {
        if (album.id != albumId || _uiState.value.metadataDraft != null ||
            _uiState.value.metadataBusy
        ) {
            return
        }
        originalMetadata = AlbumMetadataFields(
            album.title,
            album.releaseYear,
            album.releaseType,
            album.releaseYearManuallySet,
            album.releaseTypeManuallySet
        )
        _uiState.update {
            it.copy(
                metadataDraft = AlbumMetadataDraft(
                    album.title,
                    album.releaseYear?.toString().orEmpty(),
                    album.releaseType.orEmpty(),
                    album.releaseYearManuallySet,
                    album.releaseTypeManuallySet
                )
            )
        }
    }

    fun closeMetadataEditor() {
        if (_uiState.value.metadataLookingUp) {
            cancelMetadataLookup()
        } else if (!_uiState.value.metadataSaving) {
            originalMetadata = null
            _uiState.update { it.copy(metadataDraft = null, metadataMessage = null) }
        }
    }

    fun updateMetadataDraft(draft: AlbumMetadataDraft) {
        _uiState.update {
            if (it.metadataBusy) it else it.copy(metadataDraft = draft, metadataMessage = null)
        }
    }

    fun cancelMetadataLookup() {
        if (!_uiState.value.metadataLookingUp) return
        metadataLookupVersion++
        metadataLookupJob?.cancel()
        metadataLookupJob = null
        _uiState.update { it.copy(metadataLookingUp = false, metadataMessage = null) }
    }

    fun fetchAlbumMetadata() {
        val draft = _uiState.value.metadataDraft ?: return
        if (draft.title.isBlank() || _uiState.value.metadataBusy) return
        val version = ++metadataLookupVersion
        _uiState.update { it.copy(metadataLookingUp = true, metadataMessage = null) }
        metadataLookupJob = viewModelScope.launch {
            try {
                val match = albumMetadata.suggest(albumId, draft.title)
                currentCoroutineContext().ensureActive()
                if (version != metadataLookupVersion) return@launch
                _uiState.update {
                    if (match == null) {
                        it.copy(metadataMessage = R.string.album_metadata_no_match)
                    } else {
                        it.copy(
                            metadataDraft = draft.copy(
                                year = if (draft.yearLocked) {
                                    draft.year
                                } else {
                                    match.releaseYear?.toString()
                                        ?: draft.year
                                },
                                type = if (draft.typeLocked) {
                                    draft.type
                                } else {
                                    match.releaseType
                                        ?: draft.type
                                }
                            ),
                            metadataMessage = R.string.album_metadata_review_match
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (version == metadataLookupVersion) {
                    _uiState.update {
                        it.copy(metadataMessage = R.string.album_metadata_fetch_error)
                    }
                }
            } finally {
                if (version == metadataLookupVersion) {
                    _uiState.update { it.copy(metadataLookingUp = false) }
                }
            }
        }
    }

    fun saveAlbumMetadata() {
        val draft = _uiState.value.metadataDraft ?: return
        val original = originalMetadata ?: return
        if (!draft.isValid || _uiState.value.metadataBusy) return
        _uiState.update { it.copy(metadataSaving = true, metadataMessage = null) }
        viewModelScope.launch {
            try {
                val edited =
                    AlbumMetadataFields(
                        draft.title,
                        draft.year.trim().toIntOrNull(),
                        draft.type,
                        draft.yearLocked,
                        draft.typeLocked
                    )
                if (albumMetadata.save(albumId, original, edited)) {
                    _uiState.update { it.copy(metadataDraft = null) }
                    loadAlbumDetails()
                } else {
                    _uiState.update {
                        it.copy(metadataMessage = R.string.album_metadata_title_conflict)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(metadataMessage = R.string.album_metadata_save_error) }
            } finally {
                _uiState.update { it.copy(metadataSaving = false) }
            }
        }
    }

    fun openAddDialog() {
        if (_uiState.value.membershipBusy) return
        _uiState.update { it.copy(addDialogVisible = true) }
        searchCandidates("")
    }

    fun closeAddDialog() {
        if (_uiState.value.membershipBusy) return
        clearAddDialog()
    }

    private fun clearAddDialog() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                addDialogVisible = false,
                addQuery = "",
                addResults = emptyList(),
                isSearching = false,
                addSearchFailed = false
            )
        }
    }

    fun onAddQueryChange(query: String) {
        if (!_uiState.value.membershipBusy &&
            _uiState.value.addQuery != query
        ) {
            searchCandidates(query)
        }
    }

    fun retryAddSearch() {
        if (_uiState.value.addSearchFailed) {
            searchCandidates(
                _uiState.value.addQuery,
                debounce = false
            )
        }
    }

    private fun searchCandidates(query: String, debounce: Boolean = true) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                addQuery = query,
                addResults = emptyList(),
                isSearching = true,
                addSearchFailed = false
            )
        }
        searchJob = viewModelScope.launch {
            if (debounce && query.isNotBlank()) delay(220)
            try {
                val results = statsRepository.getCandidateTracksForAlbum(albumId, query)
                currentCoroutineContext().ensureActive()
                val existingIds = _uiState.value.albumDetails?.tracks?.map {
                    it.track.id
                }?.toSet().orEmpty()
                _uiState.update {
                    it.copy(
                        addResults = results.filter { track ->
                            track.id !in existingIds
                        },
                        isSearching = false
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(isSearching = false, addSearchFailed = true) }
            }
        }
    }

    fun addTrackToAlbum(track: Track) {
        if (_uiState.value.membershipBusy || !_uiState.value.addDialogVisible ||
            _uiState.value.isSearching ||
            _uiState.value.addResults.none { it.id == track.id }
        ) {
            return
        }
        _uiState.update { it.copy(membershipBusy = true, membershipError = null) }
        viewModelScope.launch {
            try {
                statsRepository.addTrackToAlbum(albumId, track.id)
                clearAddDialog()
                loadAlbumDetails()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(membershipError = R.string.album_membership_save_error) }
            } finally {
                _uiState.update { it.copy(membershipBusy = false) }
            }
        }
    }

    fun clearMembershipError() {
        _uiState.update { it.copy(membershipError = null) }
    }

    fun requestRemove(track: TrackWithStats) {
        if (_uiState.value.membershipBusy) return
        _uiState.update { it.copy(pendingRemove = track) }
    }

    fun cancelRemove() {
        if (_uiState.value.membershipBusy) return
        _uiState.update { it.copy(pendingRemove = null) }
    }

    fun confirmRemove() {
        val track = _uiState.value.pendingRemove ?: return
        if (_uiState.value.membershipBusy) return
        _uiState.update { it.copy(membershipBusy = true, membershipError = null) }
        viewModelScope.launch {
            try {
                statsRepository.removeTrackFromAlbum(albumId, track.track.id)
                _uiState.update { it.copy(pendingRemove = null) }
                loadAlbumDetails()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        pendingRemove = null,
                        membershipError = R.string.album_membership_save_error
                    )
                }
            } finally {
                _uiState.update { it.copy(membershipBusy = false) }
            }
        }
    }
}

@androidx.compose.runtime.Immutable
data class AlbumDetailsUiState(
    val isLoading: Boolean = true,
    val albumDetails: AlbumDetails? = null,
    val error: Int? = null,
    val isEditMode: Boolean = false,
    val addDialogVisible: Boolean = false,
    val addQuery: String = "",
    val addResults: List<Track> = emptyList(),
    val isSearching: Boolean = false,
    val addSearchFailed: Boolean = false,
    val pendingRemove: TrackWithStats? = null,
    val metadataDraft: AlbumMetadataDraft? = null,
    val metadataLookingUp: Boolean = false,
    val metadataSaving: Boolean = false,
    val metadataMessage: Int? = null,
    val membershipError: Int? = null,
    val membershipBusy: Boolean = false
) {
    val metadataBusy: Boolean get() = metadataLookingUp || metadataSaving
}

private fun <T> Flow<T>.observeWithRetry(): Flow<T> =
    distinctUntilChanged().retryWhen { failure, attempt ->
        if (failure !is Exception || failure is CancellationException) return@retryWhen false
        delay(1_000L shl attempt.coerceAtMost(5).toInt())
        true
    }

@androidx.compose.runtime.Immutable
data class AlbumMetadataDraft(
    val title: String,
    val year: String,
    val type: String,
    val yearLocked: Boolean = false,
    val typeLocked: Boolean = false
) {
    val isYearValid: Boolean get() = year.isBlank() ||
        year.trim().toIntOrNull()?.let { it in 1..9999 } == true
    val isValid: Boolean get() = title.isNotBlank() && isYearValid
}
