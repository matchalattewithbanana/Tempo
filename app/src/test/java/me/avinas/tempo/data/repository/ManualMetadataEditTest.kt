package me.avinas.tempo.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class ManualMetadataEditTest {
    @Test fun unchangedDraftPreservesConcurrentMetadata() {
        val original = ManualField("original", false)
        val current = ManualField("new", true)
        assertEquals(current, mergeManualField(current, original, original))
    }

    @Test fun lockingCapturesDisplayedValueAndUnlockingPreservesCurrentValue() {
        val original = ManualField("displayed", false)
        assertEquals(ManualField("displayed", true),
            mergeManualField(ManualField("automatic", false), original, original.copy(locked = true)))
        val locked = original.copy(locked = true)
        assertEquals(ManualField("concurrent", false),
            mergeManualField(ManualField("concurrent", true), locked, locked.copy(locked = false)))
    }

    @Test fun explicitEmptyValueIsNotAnAutomaticGap() {
        val original = ManualField<Long?>(120000L, false)
        assertEquals(ManualField<Long?>(null, true),
            mergeManualField(original, original, ManualField(null, true)))
    }
}
