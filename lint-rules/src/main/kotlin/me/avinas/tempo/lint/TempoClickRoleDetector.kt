package me.avinas.tempo.lint

import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMethod
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.ULiteralExpression

class TempoClickRoleDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames(): List<String> = listOf("clickable", "combinedClickable")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val owner = method.containingClass?.qualifiedName ?: return
        if (!owner.startsWith("androidx.compose.foundation.")) return
        if (method.parameterList.parameters.none { it.name == "role" }) return

        // Ratchet shared components first; existing feature code needs a measured baseline.
        val packageName = context.uastFile?.packageName.orEmpty()
        if (packageName != DESIGN_PACKAGE && !packageName.startsWith("$DESIGN_PACKAGE.")) return

        val role = context.evaluator.computeArgumentMapping(node, method)
            .entries.firstOrNull { it.value.name == "role" }?.key
        if (role != null && !(role is ULiteralExpression && role.value == null)) return

        context.report(
            MISSING_ROLE,
            node,
            context.getLocation(node),
            "Specify an accessibility role for this shared clickable control."
        )
    }

    companion object {
        private const val DESIGN_PACKAGE = "me.avinas.tempo.designsystem"

        val MISSING_ROLE: Issue = Issue.create(
            id = "TempoMissingClickRole",
            briefDescription = "Shared clickable control without an explicit role",
            explanation = "Shared clickable controls need a meaningful accessibility role. " +
                "Use the appropriate role or a Material component with built-in semantics. " +
                "If a role is deliberately provided by parent semantics, document a narrow " +
                "suppression. Dynamic roles still require runtime semantics tests.",
            category = Category.A11Y,
            priority = 6,
            severity = Severity.ERROR,
            implementation = Implementation(
                TempoClickRoleDetector::class.java,
                Scope.JAVA_FILE_SCOPE
            )
        )
    }
}
