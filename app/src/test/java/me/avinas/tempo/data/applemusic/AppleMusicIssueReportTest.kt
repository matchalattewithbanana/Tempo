package me.avinas.tempo.data.applemusic

import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class AppleMusicIssueReportTest {
    @Test
    fun writesOnlyPositionsStableReasonsAndOmittedCount() {
        val output = StringWriter()
        AppleMusicIssueReport.write(
            writer = output,
            issues = listOf(
                AppleMusicRowIssue(1, 4, AppleMusicRowIssue.Reason.MISSING_ARTIST),
                AppleMusicRowIssue(2, 1, AppleMusicRowIssue.Reason.NON_PLAYBACK)
            ),
            omitted = 4
        )
        assertEquals(
            "file_number\trow_number\treason\tcount\n" +
                "1\t4\tmissing_artist\t1\n" +
                "2\t1\tnon_playback\t1\n" +
                "\t\tadditional_rows_omitted\t4\n",
            output.toString()
        )
    }
}
