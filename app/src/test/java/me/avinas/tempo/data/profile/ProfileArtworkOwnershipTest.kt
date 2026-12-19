package me.avinas.tempo.data.profile

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileArtworkOwnershipTest {
    @Test fun onlyGeneratedProfileFilesAreOwned() {
        val root = Files.createTempDirectory("profile-art").toFile()
        try {
            val profile = File(root, "profile").apply { mkdirs() }
            val archive = File(root, "album_art").apply { mkdirs() }
            val legacy = File(profile, "profile_avatar.jpg").apply { writeText("old") }
            val generated = File(
                profile,
                "profile_avatar_12345678-1234-1234-1234-123456789abc.jpg"
            ).apply {
                writeText("new")
            }
            val shared = File(archive, "profile_avatar.jpg").apply { writeText("shared") }
            val unrelated = File(profile, "other.jpg").apply { writeText("other") }
            fun uri(f: File) = "file://${f.absolutePath}"
            assertEquals(legacy.canonicalFile, ownedProfileArtwork(uri(legacy), profile))
            assertEquals(generated.canonicalFile, ownedProfileArtwork(uri(generated), profile))
            assertNull(ownedProfileArtwork(uri(shared), profile))
            assertNull(ownedProfileArtwork(uri(unrelated), profile))
            assertNull(ownedProfileArtwork(shared.absolutePath, profile))
            assertNull(ownedProfileArtwork("file://relative.jpg", profile))
            val alias = File(profile, "profile_avatar_aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.jpg")
            Files.createSymbolicLink(alias.toPath(), shared.toPath())
            assertNull(ownedProfileArtwork(uri(alias), profile))
            assertEquals("shared", shared.readText())
        } finally {
            root.deleteRecursively()
        }
    }
}
