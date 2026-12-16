package me.avinas.tempo.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue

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
        fun IconButton(onClick: () -> Unit, modifier: Int = 0, content: () -> Unit) {}
        """
    ).indented()

    fun testBlankAndHardcodedLabelsAreRejected() {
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

    fun testDecorativeAndLocalizedCallerLabelsAreAllowed() {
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

    fun testStandaloneIconButtonMustHaveALabel() {
        lint().files(
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.material3.Icon
                import androidx.compose.material3.IconButton
                fun Render() {
                    IconButton(onClick = {}) { Icon(1, null) }
                }
                """
            ).indented()
        ).run().expectErrorCount(1)
    }

    fun testIconButtonsCanSupplyTheLabelThroughTheirOwnModifier() {
        lint().files(
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.material3.Icon
                import androidx.compose.material3.IconButton
                fun Render(label: String, semanticsModifier: Int) {
                    IconButton(onClick = {}) { Icon(1, label) }
                    IconButton(onClick = {}, modifier = semanticsModifier) { Icon(1, null) }
                }
                """
            ).indented()
        ).run().expectClean()
    }

    fun testEmptyComposeModifierDoesNotLabelIconButtons() {
        lint().files(
            kotlin(
                """
                package androidx.compose.ui
                interface Modifier {
                    companion object : Modifier
                }
                fun Modifier.semantics(): Modifier = this
                """
            ).indented(),
            kotlin(
                """
                package androidx.compose.material3
                import androidx.compose.ui.Modifier
                fun Icon(imageVector: Int, contentDescription: String?) {}
                fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: () -> Unit) {}
                """
            ).indented(),
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.material3.Icon
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.Modifier as EmptyModifier
                import androidx.compose.ui.semantics
                fun Render(modifier: Modifier, label: String) {
                    IconButton(onClick = {}, modifier = Modifier) { Icon(1, null) }
                    IconButton(onClick = {}, modifier = EmptyModifier) { Icon(1, null) }
                    IconButton(onClick = {}, modifier = modifier) { Icon(1, null) }
                    IconButton(onClick = {}, modifier = Modifier.semantics()) { Icon(1, null) }
                    IconButton(onClick = {}, modifier = Modifier) { Icon(1, label) }
                }
                """
            ).indented(),
            kotlin(
                """
                package me.avinas.tempo.designsystem.other
                import androidx.compose.material3.Icon
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier as ComposeModifier
                object Modifier : ComposeModifier
                fun Render() {
                    IconButton(onClick = {}, modifier = Modifier) { Icon(1, null) }
                }
                """
            ).indented()
        ).run().expectErrorCount(2)
    }

    fun testLegacyCopyIsNotSilentlyMadeABuildBlocker() {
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
