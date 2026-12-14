package me.avinas.tempo.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue

class TempoClickRoleDetectorTest : LintDetectorTest() {
    override fun getDetector(): Detector = TempoClickRoleDetector()

    override fun getIssues(): List<Issue> = listOf(TempoClickRoleDetector.MISSING_ROLE)

    private val modifier = kotlin(
        """
        package androidx.compose.ui
        class Modifier
        """
    ).indented()

    private val role = kotlin(
        """
        package androidx.compose.ui.semantics
        enum class Role { Button, Checkbox }
        """
    ).indented()

    private val foundation = kotlin(
        """
        package androidx.compose.foundation
        import androidx.compose.ui.Modifier
        import androidx.compose.ui.semantics.Role
        fun Modifier.clickable(role: Role? = null, onClick: () -> Unit): Modifier = this
        fun Modifier.combinedClickable(
            role: Role? = null,
            onLongClick: (() -> Unit)? = null,
            onClick: () -> Unit
        ): Modifier = this
        """
    ).indented()

    fun testMissingAndNullRolesAreRejected() {
        lint().files(
            modifier,
            role,
            foundation,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.foundation.clickable
                import androidx.compose.foundation.combinedClickable
                import androidx.compose.ui.Modifier
                fun render(modifier: Modifier) {
                    modifier.clickable { }
                    modifier.combinedClickable(role = null, onClick = {})
                }
                """
            ).indented()
        ).run().expectErrorCount(2)
    }

    fun testExplicitRolesAndDynamicRolesAreAllowed() {
        lint().files(
            modifier,
            role,
            foundation,
            kotlin(
                """
                package me.avinas.tempo.designsystem
                import androidx.compose.foundation.clickable
                import androidx.compose.foundation.combinedClickable
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.semantics.Role
                fun render(modifier: Modifier, role: Role) {
                    modifier.clickable(role = Role.Button) { }
                    modifier.combinedClickable(role = role, onClick = {})
                }
                """
            ).indented()
        ).run().expectClean()
    }

    fun testLegacyAndUnrelatedClickablesAreNotReported() {
        lint().files(
            modifier,
            role,
            foundation,
            kotlin(
                """
                package me.avinas.tempo.ui.legacy
                import androidx.compose.foundation.clickable
                import androidx.compose.ui.Modifier
                fun render(modifier: Modifier) { modifier.clickable {} }
                """
            ).indented(),
            kotlin(
                """
                package me.avinas.tempo.designsystem
                fun clickable(onClick: () -> Unit) { onClick() }
                fun render() { clickable {} }
                """
            ).indented()
        ).run().expectClean()
    }
}
