package me.avinas.tempo.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineRetryScheduleTest {
    @Test fun emptyQueueDoesNotScheduleTimer() {
        assertNull(OfflineRetrySchedule.waitMillis(null, 100_000L))
    }

    @Test fun dueAndOverdueEventsRetainBatchHeadStart() {
        assertEquals(1_000L, OfflineRetrySchedule.waitMillis(100_000L, 100_000L))
        assertEquals(1_000L, OfflineRetrySchedule.waitMillis(0L, 100_000L))
        assertEquals(1_000L, OfflineRetrySchedule.waitMillis(100_001L, 100_000L))
    }

    @Test fun futureEventsWaitUntilDeadlineWithClockChangeBackstop() {
        assertEquals(8_000L, OfflineRetrySchedule.waitMillis(108_000L, 100_000L))
        assertEquals(60_000L, OfflineRetrySchedule.waitMillis(1_000_000L, 100_000L))
        assertEquals(60_000L, OfflineRetrySchedule.waitMillis(100_000L, 0L))
    }
}
