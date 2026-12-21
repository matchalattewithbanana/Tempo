package me.avinas.tempo.data.lastfm

import org.junit.Assert.assertEquals
import org.junit.Test

/** Regression coverage for an API which pages scrobbles newest-first. */
class LastFmSyncCursorTest {
    private val cursorSec = 1_700_000_000L

    @Test
    fun `clean full scan advances to the newest scrobble seen`() {
        val newest = (cursorSec + 500) * 1000
        val result =
            SyncWatermark.nextCursor(
                currentCursor = cursorSec,

                newestProcessedMs = newest,
                fullyScanned = true
            )

        assertEquals(newest / 1000, result)
    }

    @Test
    fun `partial newest-first fetch never excludes unseen older pages`() {
        // A failure on page 4 can hide scrobbles older than any already fetched play.
        val result =
            SyncWatermark.nextCursor(
                currentCursor = cursorSec,

                newestProcessedMs = (cursorSec + 500) * 1000,
                fullyScanned = false
            )

        assertEquals(cursorSec, result)
    }

    @Test
    fun `cursor never moves backwards`() {
        // A stale `from` window can return scrobbles older than the cursor (Last.fm's `from` is
        // inclusive). Rewinding would re-fetch history on every sync.
        val result =
            SyncWatermark.nextCursor(
                currentCursor = cursorSec,

                newestProcessedMs = (cursorSec - 8_000) * 1000,
                fullyScanned = true
            )

        assertEquals(cursorSec, result)
    }

    @Test
    fun `an empty complete window leaves the cursor alone`() {
        assertEquals(cursorSec, SyncWatermark.nextCursor(cursorSec, null, true))
    }

    @Test
    fun `milliseconds truncate down to whole seconds`() {
        val result =
            SyncWatermark.nextCursor(
                currentCursor = cursorSec,

                newestProcessedMs = (cursorSec + 7) * 1000 + 999,
                fullyScanned = true
            )

        assertEquals(cursorSec + 7, result)
    }
}
