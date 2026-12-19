package me.avinas.tempo.data.enrichment

import com.squareup.moshi.Moshi
import me.avinas.tempo.data.remote.musicbrainz.MBArtistCredit
import me.avinas.tempo.data.remote.musicbrainz.MBCoverArtArchive
import me.avinas.tempo.data.remote.musicbrainz.MBRelease
import me.avinas.tempo.data.remote.musicbrainz.MBReleaseGroup
import me.avinas.tempo.data.remote.musicbrainz.ReleaseGroupSearchResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicBrainzCoverSelectionTest {

    @Test
    fun recordingArtistValidationRejectsSubstringAndGuestOnlyMatches() {
        fun credits(vararg names: String) = names.map { MBArtistCredit(name = it) }
        assertFalse(matchesRecordingArtistCredits("Radio", credits("Radiohead")))
        assertFalse(matchesRecordingArtistCredits("John Smith", credits("John Smithson")))
        assertFalse(matchesRecordingArtistCredits("Unknown Artist", credits("Unknown Artist")))
        assertFalse(
            matchesRecordingArtistCredits(
                "Primary Artist feat. Guest Artist",
                credits("Guest Artist")
            )
        )
        assertTrue(
            matchesRecordingArtistCredits(
                "Primary Artist feat. Guest Artist",
                credits("Primary Artist", "Guest Artist")
            )
        )
        assertTrue(matchesRecordingArtistCredits("The Beatles", credits("Beatles")))
        assertTrue(
            matchesRecordingArtistCredits(
                "Fixture Artist & Second Artist",
                listOf(
                    MBArtistCredit(name = "Fixture Artist", joinphrase = " & "),
                    MBArtistCredit(name = "Second Artist")
                )
            )
        )
    }

    @Test
    fun albumSuggestionRequiresAllResultsAndAnExactArtistAndTitle() {
        val response = requireNotNull(
            Moshi.Builder().build().adapter(ReleaseGroupSearchResponse::class.java).fromJson(
                """
                {
                  "count": 1,
                  "offset": 0,
                  "release-groups": [{
                    "id": "album-group",
                    "title": "Example",
                    "first-release-date": "2002-04-02",
                    "primary-type": "Album",
                    "artist-credit": [{"artist": {"id": "artist", "name": "Fixture Artist"}}]
                  }]
                }
                """.trimIndent()
            )
        )
        val group = requireNotNull(selectUniqueAlbumGroup(response, "Example", "Fixture Artist"))
        assertEquals("2002-04-02", group.firstReleaseDate)
        assertEquals("Album", group.primaryType)
        assertNull(selectUniqueAlbumGroup(response.copy(count = 2), "Example", "Fixture Artist"))
        assertNull(selectUniqueAlbumGroup(response.copy(offset = 1), "Example", "Fixture Artist"))
        assertNull(selectUniqueAlbumGroup(response, "Example", "Different Artist"))
        val duplicates = response.copy(
            count = 2,
            releaseGroups = listOf(group, group.copy(id = "other"))
        )
        assertNull(selectUniqueAlbumGroup(duplicates, "Example", "Fixture Artist"))
    }

    @Test
    fun albumSuggestionMatchesAnExactCombinedArtistCreditOnACompleteResultSet() {
        val exact = MBReleaseGroup(
            id = "collaboration",
            title = "Shared Record",
            artistCredit = listOf(
                MBArtistCredit(name = "Fixture Artist", joinphrase = " & "),
                MBArtistCredit(name = "Second Artist")
            )
        )
        val otherResults =
            List(20) { index -> exact.copy(id = "other-$index", title = "Other Record $index") }
        val response = ReleaseGroupSearchResponse(
            count = otherResults.size + 1,
            offset = 0,
            releaseGroups = otherResults + exact
        )

        assertEquals(
            exact,
            selectUniqueAlbumGroup(response, "Shared Record", "Fixture Artist & Second Artist")
        )
        assertNull(
            selectUniqueAlbumGroup(response, "Shared Record", "Fixture Artist & Other Artist")
        )
        assertNull(
            selectUniqueAlbumGroup(
                response.copy(releaseGroups = otherResults),
                "Shared Record",
                "Fixture Artist & Second Artist"
            )
        )
        assertNull(
            selectUniqueAlbumGroup(
                response.copy(
                    count = 22,
                    releaseGroups =
                    response.releaseGroups + exact.copy(id = "another")
                ),
                "Shared Record",
                "Fixture Artist & Second Artist"
            )
        )
    }

    @Test
    fun albumSearchEscapesPhrasesInBothArtistFields() {
        assertEquals(
            """releasegroup:"Live \"Again\"" AND (artistname:"One \&& Two" OR artist:"One \&& Two")""",
            albumMetadataSearchQuery("Live \"Again\"", "One && Two")
        )
    }

    @Test
    fun albumYearRequiresAValidFourDigitYear() {
        assertEquals(2002, musicBrainzAlbumYear("2002-04-02"))
        assertEquals(2002, musicBrainzAlbumYear("2002"))
        assertEquals(2002, musicBrainzAlbumYear("2002-04"))
        assertNull(musicBrainzAlbumYear("0000"))
        assertNull(musicBrainzAlbumYear("20"))
        assertNull(musicBrainzAlbumYear("+2002"))
        assertNull(musicBrainzAlbumYear("2002junk"))
        assertNull(musicBrainzAlbumYear("2002-junk"))
        assertNull(musicBrainzAlbumYear(""))
    }

    @Test
    fun differentEditionsRequireAConfirmedSharedReleaseGroup() {
        assertTrue(isSameAlbumReleaseGroup("same-group", "same-group"))
        assertFalse(isSameAlbumReleaseGroup("other-group", "same-group"))
        assertFalse(isSameAlbumReleaseGroup(null, "same-group"))
        assertFalse(isSameAlbumReleaseGroup("", ""))
    }

    @Test
    fun automaticAlbumMetadataRejectsAnUnrelatedReleaseEvenWhenItHasArt() {
        val compilation = release(id = "compilation", title = "Dance Anthems", front = true)
        val original = release(id = "original", title = "Future Nostalgia", front = false)

        assertEquals(
            original,
            selectMusicBrainzAlbumRelease(listOf(compilation, original), "Future Nostalgia")
        )
        assertEquals(null, selectMusicBrainzAlbumRelease(listOf(compilation), "Future Nostalgia"))
    }

    @Test
    fun automaticAlbumMetadataAcceptsAnExactReleaseGroupTitle() {
        val deluxe =
            release(
                id = "deluxe",
                title = "Future Nostalgia (Deluxe)",
                groupTitle = "Future Nostalgia"
            )
        assertEquals(deluxe, selectMusicBrainzAlbumRelease(listOf(deluxe), "Future Nostalgia"))
    }

    @Test
    fun exactAlbumHintBeatsEarlierCompilationResult() {
        val compilation = release(
            id = "comp",
            title = "Greatest Hits",
            secondaryTypes = listOf("Compilation")
        )
        val expectedAlbum = release(
            id = "album",
            title = "Future Nostalgia"
        )

        val ranked = rankMusicBrainzReleases(
            listOf(compilation, expectedAlbum),
            albumHint = "Future Nostalgia"
        )

        assertEquals("album", ranked.first().id)
    }

    @Test
    fun releaseGroupTitleCanResolveDeluxeEditionToKnownAlbum() {
        val wrong = release(id = "wrong", title = "Dance Collection")
        val deluxe = release(
            id = "deluxe",
            title = "Future Nostalgia (Deluxe Edition)",
            groupTitle = "Future Nostalgia"
        )

        val ranked = rankMusicBrainzReleases(
            listOf(wrong, deluxe),
            albumHint = "Future Nostalgia"
        )

        assertEquals("deluxe", ranked.first().id)
    }

    @Test
    fun frontArtworkAndOfficialStatusWinWhenAlbumIsUnknown() {
        val weak = release(
            id = "weak",
            title = "Song Release",
            status = "Bootleg",
            front = false,
            artwork = false
        )
        val strong = release(
            id = "strong",
            title = "Song Release",
            status = "Official",
            front = true,
            artwork = true
        )

        val ranked = rankMusicBrainzReleases(listOf(weak, strong), albumHint = null)

        assertEquals("strong", ranked.first().id)
    }

    @Test
    fun compilationIsPenalizedWithoutAlbumHint() {
        val compilation = release(
            id = "comp",
            title = "Mega Hits",
            secondaryTypes = listOf("Compilation")
        )
        val album = release(
            id = "album",
            title = "Artist Album"
        )

        val ranked = rankMusicBrainzReleases(listOf(compilation, album), albumHint = null)

        assertEquals("album", ranked.first().id)
    }

    @Test
    fun shortAlbumHintDoesNotMatchBySubstring() {
        val unrelated = release(id = "unrelated", title = "SOS Deluxe Collection")
        val ordinary = release(id = "ordinary", title = "Another Album")

        val ranked = rankMusicBrainzReleases(
            listOf(unrelated, ordinary),
            albumHint = "SOS"
        )

        assertEquals("ordinary", ranked.first().id)
    }

    @Test
    fun exactCompilationHintStillWinsWhenUserAlbumPointsThere() {
        val album = release(id = "album", title = "Artist Album")
        val compilation = release(
            id = "comp",
            title = "Mega Hits",
            secondaryTypes = listOf("Compilation")
        )

        val ranked = rankMusicBrainzReleases(
            listOf(album, compilation),
            albumHint = "Mega Hits"
        )

        assertEquals("comp", ranked.first().id)
    }

    private fun release(
        id: String,
        title: String,
        groupTitle: String = title,
        status: String = "Official",
        secondaryTypes: List<String>? = null,
        front: Boolean = true,
        artwork: Boolean = true
    ) = MBRelease(
        id = id,
        title = title,
        status = status,
        date = "2024-01-01",
        releaseGroup = MBReleaseGroup(
            id = "group-$id",
            title = groupTitle,
            primaryType = "Album",
            secondaryTypes = secondaryTypes,
            firstReleaseDate = "2024-01-01"
        ),
        coverArtArchive = MBCoverArtArchive(
            artwork = artwork,
            count = if (artwork) 1 else 0,
            front = front,
            back = false
        )
    )
}
