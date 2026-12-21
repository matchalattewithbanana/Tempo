package me.avinas.tempo.data.applemusic

import java.io.Writer

data class AppleMusicRowIssue(val fileNumber: Int, val rowNumber: Int, val reason: Reason) {
    enum class Reason(val code: String) {
        NON_PLAYBACK("non_playback"),
        INVALID_PLAY("invalid_play"),
        BELOW_MINIMUM_DURATION("below_minimum_duration"),
        MISSING_ARTIST("missing_artist")
    }
}

/** A bounded export containing positions and reason codes only. */
internal object AppleMusicIssueReport {
    const val MAX_ISSUES = 512

    fun write(writer: Writer, issues: List<AppleMusicRowIssue>, omitted: Int) {
        writer.write("file_number\trow_number\treason\tcount\n")
        for (issue in issues) {
            writer.write("${issue.fileNumber}\t${issue.rowNumber}\t${issue.reason.code}\t1\n")
        }
        if (omitted > 0) writer.write("\t\tadditional_rows_omitted\t$omitted\n")
    }
}
