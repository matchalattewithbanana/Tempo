package me.avinas.tempo.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue
import org.junit.Test

class TempoUiLabelDetectorTest : LintDetectorTest() {
    override fun getDetector(): Detector = TempoUiLabelDetector()

    override fun getIssues(): List<Issue> = listOf(
        TempoUiLabelDetector.BLANK_DESCRIPTION,
        TempoUiLabelDetector.HARDCODED_LABEL
    )

    private val material = kotlin(
        """
        package androidx.compose.material3
        fun Icon(imageVector: Int, contentDescription: String?) {}
        fun Text(text: String) {}
        """
    ).indented()

    @Test
    fun blankAndHardcodedLabelsAreRejected() {
        lint().files(
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.material3.Icon
                import androidx.compose.material3.Text
                fun Render() {
                    Icon(contentDescription = " ", imageVector = 1)
                    Text("Save")
                }
                """
            ).indented()
        ).run().expectErrorCount(2)
    }

    @Test
    fun decorativeAndLocalizedCallerLabelsAreAllowed() {
        lint().files(
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.material3.Icon
                import androidx.compose.material3.Text
                fun Render(label: String) {
                    Icon(1, null)
                    Icon(2, label)
                    Text(label)
                    Text("—")
                }
                """
            ).indented()
        ).run().expectClean()
    }

    @Test
    fun legacyCopyIsNotSilentlyMadeABuildBlocker() {
        lint().files(
            material,
            kotlin(
                """
                package me.avinas.tempo.ui.legacy
                import androidx.compose.material3.Text
                fun Render() { Text("Legacy label") }
                """
            ).indented()
        ).run().expectClean()
    }
}
