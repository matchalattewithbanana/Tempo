package me.avinas.tempo.service

import java.text.Normalizer
import me.avinas.tempo.utils.ArtistParser
import me.avinas.tempo.utils.UnicodeUtils

/** Candidate cleanup for YouTube metadata. Version qualifiers remain part of the title. */
internal object YouTubeTrackingMetadata {
    data class Candidate(val title: String, val artist: String)

    private val topicSuffix = Regex("""\s+[-–—]\s+topic\.?$""", RegexOption.IGNORE_CASE)
    private val wrapperText = "(?:official (?:music )?(?:video|audio)|lyrics?(?: video)?|audio|hd)"
    private val videoSuffix = Regex(
        """\s*(?:\($wrapperText\)|\[$wrapperText]|\s+[-–—]\s+$wrapperText)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val titleDivider = Regex("""\s+[-–—]\s+""")
    private val videoPlayers = setOf(
        "com.google.android.apps.youtube.music",
        "com.google.android.apps.youtube",
        "com.google.android.youtube",
        "app.revanced.android.youtube",
        "app.revanced.android.youtube.music",
        "app.revanced.android.apps.youtube.music",
        "com.vanced.android.youtube.music"
    )

    fun preview(source: String, title: String, artist: String): Candidate? {
        if (source !in videoPlayers) return null
        var candidateArtist = topicSuffix.replace(artist.trim(), "").ifBlank { artist }
        var candidateTitle = title.trim()
        while (true) {
            val trimmed = videoSuffix.replace(candidateTitle, "").trimEnd()
            if (trimmed == candidateTitle || trimmed.isEmpty()) break
            candidateTitle = trimmed
        }

        val divider = titleDivider.find(candidateTitle)
        if (divider != null) {
            val prefix = candidateTitle.substring(0, divider.range.first)
            val track = candidateTitle.substring(divider.range.last + 1)
            val artistKey = comparable(candidateArtist)
            val prefixKey = comparable(prefix)
            val isVevoChannel = artistKey == prefixKey + "vevo"
            if (prefixKey.isNotEmpty() &&
                track.isNotBlank() &&
                (
                    artistKey == prefixKey || isVevoChannel ||
                        (
                            candidateTitle != title.trim() && ArtistParser.isUnknownArtist(
                                candidateArtist
                            )
                            )
                    )
            ) {
                candidateTitle = track
                if (isVevoChannel || ArtistParser.isUnknownArtist(candidateArtist)) {
                    candidateArtist = prefix
                }
            }
        }

        return Candidate(candidateTitle, candidateArtist)
            .takeIf { it.title != title || it.artist != artist }
    }

    private fun comparable(text: String): String = Normalizer.normalize(
        UnicodeUtils.stripInvisibleChars(text),
        Normalizer.Form.NFKC
    ).lowercase().trim()
}
