package me.avinas.tempo.ui.details

/** Refresh keeps the loaded album and editor state; initial loading has no content. */
internal fun AlbumDetailsUiState.beginAlbumLoad(): AlbumDetailsUiState = copy(
    isLoading = albumDetails == null,
    isRefreshing = albumDetails != null,
    error = null
)
