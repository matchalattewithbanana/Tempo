package me.avinas.tempo.data.importexport

import me.avinas.tempo.data.local.entities.AlbumArtSource
import me.avinas.tempo.data.local.entities.EnrichedMetadata

/** The initial Track write must not destroy a manual cover's legacy mirror. */
internal fun chooseRestoredTrackMirror(
    local: String?,
    incoming: String?,
    source: AlbumArtSource?
): String? = when (source) {
    AlbumArtSource.USER_RESET -> null
    AlbumArtSource.USER_SELECTED -> local
    else -> incoming?.takeIf { it.isNotBlank() } ?: local
}

/**
 * Restore may introduce an explicit backup choice, unlike automatic enrichment.
 * A local choice (including a reset) wins; an unusable incoming selected image
 * cannot pin an unrelated cover. Non-art metadata still follows the restore mode.
 */
internal fun mergeRestoredArtwork(
    local: EnrichedMetadata?,
    incoming: EnrichedMetadata,
    localMirror: String?,
    incomingMirror: String?,
    strategy: ImportConflictStrategy
): EnrichedMetadata {
    val base = if (strategy == ImportConflictStrategy.SKIP && local != null) local else incoming
    fun withArt(art: EnrichedMetadata, mirror: String?): EnrichedMetadata {
        val source = art.albumArtSource
        val url = when (source) {
            AlbumArtSource.USER_RESET -> null
            AlbumArtSource.USER_SELECTED -> art.albumArtUrl?.takeIf { it.isNotBlank() }
                ?: mirror?.takeIf { it.isNotBlank() }
            else -> art.albumArtUrl
        }
        val normalizedSource = if (source == AlbumArtSource.USER_SELECTED && url == null) {
            AlbumArtSource.NONE
        } else {
            source
        }
        return base.copy(
            id = local?.id ?: base.id,
            albumArtSource = normalizedSource,
            albumArtUrl = url,
            albumArtUrlSmall = if (normalizedSource == AlbumArtSource.USER_RESET ||
                (source == AlbumArtSource.USER_SELECTED && url == null)
            ) {
                null
            } else if (source ==
                AlbumArtSource.USER_SELECTED
            ) {
                art.albumArtUrlSmall ?: url
            } else {
                art.albumArtUrlSmall
            },
            albumArtUrlLarge = if (normalizedSource == AlbumArtSource.USER_RESET ||
                (source == AlbumArtSource.USER_SELECTED && url == null)
            ) {
                null
            } else if (source ==
                AlbumArtSource.USER_SELECTED
            ) {
                art.albumArtUrlLarge ?: url
            } else {
                art.albumArtUrlLarge
            }
        )
    }

    if (local?.albumArtSource == AlbumArtSource.USER_RESET ||
        local?.albumArtSource == AlbumArtSource.USER_SELECTED
    ) {
        return withArt(local, localMirror)
    }
    if (incoming.albumArtSource == AlbumArtSource.USER_RESET) return withArt(incoming, null)
    if (incoming.albumArtSource == AlbumArtSource.USER_SELECTED) {
        if (!incoming.albumArtUrl.isNullOrBlank() || !incomingMirror.isNullOrBlank()) {
            return withArt(incoming, incomingMirror)
        }
        // Missing bundled image: don't turn an existing automatic cover into a manual one.
        return if (local != null) withArt(local, null) else withArt(incoming, null)
    }
    if (local != null && (
            strategy == ImportConflictStrategy.SKIP ||
                incoming.albumArtUrl.isNullOrBlank()
            )
    ) {
        return withArt(local, null)
    }
    return withArt(incoming, null)
}
