package me.avinas.tempo.data.profile

import java.io.File

private val profileArtworkName = Regex("profile_avatar(?:_[0-9a-fA-F-]{36})?\\.jpg")

/** Only the profile's own generated files may be removed by avatar operations. */
internal fun ownedProfileArtwork(uri: String?, directory: File): File? {
    if (uri == null || !uri.startsWith("file://")) return null
    val path = uri.removePrefix("file://")
    if (!path.startsWith("/")) return null
    return try {
        val candidate = File(path)
        val root = directory.canonicalFile
        val canonical = candidate.canonicalFile
        canonical.takeIf {
            candidate.absoluteFile == canonical && canonical.parentFile == root &&
                profileArtworkName.matches(canonical.name) && canonical.isFile
        }
    } catch (_: Exception) {
        null
    }
}
