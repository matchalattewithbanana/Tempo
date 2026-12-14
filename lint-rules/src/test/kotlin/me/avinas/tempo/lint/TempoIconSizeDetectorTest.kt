package me.avinas.tempo.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue

class TempoIconSizeDetectorTest : LintDetectorTest() {
    override fun getDetector(): Detector = TempoIconSizeDetector()

    override fun getIssues(): List<Issue> = listOf(TempoIconSizeDetector.SMALL_ICON_BUTTON)

    private val modifier = kotlin(
        """
        package androidx.compose.ui
        object Modifier
        """
    ).indented()

    private val dp = kotlin(
        """
        package androidx.compose.ui.unit
        class Dp
        val Int.dp: Dp get() = Dp()
        """
    ).indented()

    private val layout = kotlin(
        """
        package androidx.compose.foundation.layout
        import androidx.compose.ui.Modifier
        import androidx.compose.ui.unit.Dp
        fun Modifier.size(size: Dp): Modifier = this
        fun Modifier.size(width: Dp, height: Dp): Modifier = this
        fun Modifier.requiredWidth(width: Dp): Modifier = this
        fun Modifier.padding(all: Dp): Modifier = this
        """
    ).indented()

    private val material = kotlin(
        """
        package androidx.compose.material3
        import androidx.compose.ui.Modifier
        fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: () -> Unit) {}
        fun Icon(modifier: Modifier) {}
        """
    ).indented()

    fun testSmallButtonOverridesAreRejected() {
        lint().files(
            modifier,
            dp,
            layout,
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.foundation.layout.*
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.unit.dp
                fun render() {
                    IconButton({}, Modifier.size(24.dp)) {}
                    IconButton({}, Modifier.size(width = 48.dp, height = 32.dp)) {}
                    IconButton({}, Modifier.requiredWidth(40.dp)) {}
                }
                """
            ).indented()
        ).run().expectErrorCount(3)
    }

    fun testSmallButtonOverridesBeforeOtherModifiersAreRejected() {
        lint().files(
            modifier,
            dp,
            layout,
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.foundation.layout.*
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.unit.dp
                fun render() {
                    IconButton({}, Modifier.size(24.dp).padding(4.dp)) {}
                    IconButton({}, Modifier.padding(4.dp).requiredWidth(40.dp).padding(2.dp)) {}
                    IconButton({}, Modifier.size(48.dp).padding(4.dp)) {}
                }
                """
            ).indented()
        ).run().expectErrorCount(2)
    }

    fun testDefaultAndDecorativeIconSizesAreAllowed() {
        lint().files(
            modifier,
            dp,
            layout,
            material,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.foundation.layout.size
                import androidx.compose.material3.Icon
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.unit.dp
                fun render(modifier: Modifier) {
                    IconButton({}) { Icon(Modifier.size(24.dp)) }
                    IconButton({}, Modifier.size(48.dp)) {}
                    IconButton({}, modifier) {}
                }
                """
            ).indented()
        ).run().expectClean()
    }

    fun testLegacyCallsAreNotReported() {
        lint().files(
            modifier,
            dp,
            layout,
            material,
            kotlin(
                """
                package me.avinas.tempo.ui.legacy
                import androidx.compose.foundation.layout.size
                import androidx.compose.material3.IconButton
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.unit.dp
                fun render() { IconButton({}, Modifier.size(24.dp)) {} }
                """
            ).indented()
        ).run().expectClean()
    }
}
