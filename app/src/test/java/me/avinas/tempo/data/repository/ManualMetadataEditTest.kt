package me.avinas.tempo.data.repository

import kotlinx.coroutines.test.runTest
import me.avinas.tempo.data.local.entities.Artist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualMetadataEditTest {
    @Test fun unchangedDraftPreservesConcurrentMetadata() {
        val original = ManualField("original", false)
        val current = ManualField("new", true)
        assertEquals(current, mergeManualField(current, original, original))
    }

    @Test fun lockingCapturesDisplayedValueAndUnlockingPreservesCurrentValue() {
        val original = ManualField("displayed", false)
        assertEquals(
            ManualField("displayed", true),
            mergeManualField(
                ManualField("automatic", false),
                original,
                original.copy(locked = true)
            )
        )
        val locked = original.copy(locked = true)
        assertEquals(
            ManualField("concurrent", false),
            mergeManualField(ManualField("concurrent", true), locked, locked.copy(locked = false))
        )
    }

    @Test fun explicitArtistCountrySuppressesStaleRankingAndEnrichment() = runTest {
        val current = Artist(name = "Artist", imageUrl = null, countryManuallySet = true)
        assertNull(
            resolveArtistCountry(current, "US") {
                error("Locked null must not query enrichment")
            }
        )
        assertEquals(
            "IN",
            resolveArtistCountry(current.copy(country = "IN"), "US") {
                error("Locked country must not query enrichment")
            }
        )
        assertEquals(
            "GB",
            resolveArtistCountry(current.copy(countryManuallySet = false), "US") {
                "GB"
            }
        )
        assertEquals(
            "US",
            resolveArtistCountry(null, "US") {
                error("Cached unresolved country should be retained")
            }
        )
    }

    @Test fun explicitEmptyValueIsNotAnAutomaticGap() {
        val original = ManualField<Long?>(120000L, false)
        assertEquals(
            ManualField<Long?>(null, true),
            mergeManualField(original, original, ManualField(null, true))
        )
    }
}
