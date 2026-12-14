package me.avinas.tempo.ui.details

/** Only the current artist request may publish its identity and percentile. */
internal fun ArtistDetailsUiState.beginArtistRequest(): ArtistDetailsUiState = copy(
    isLoading = true,
    artistDetails = null,
    artistPercentile = null,
    error = null,
    isRefreshingImage = false,
    showRenameDialog = false,
    detectedSplitArtists = emptyList(),
    renameSuccess = null,
    showSplitDialog = false,
    metadataEditor = null,
    manualMetadataError = false
)
