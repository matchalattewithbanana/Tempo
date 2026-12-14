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
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UQualifiedReferenceExpression

class TempoIconSizeDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames(): List<String> = listOf(
        "IconButton",
        "FilledIconButton",
        "FilledTonalIconButton",
        "OutlinedIconButton",
        "IconToggleButton",
        "FilledIconToggleButton",
        "FilledTonalIconToggleButton",
        "OutlinedIconToggleButton"
    )

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val owner = method.containingClass?.qualifiedName ?: return
        if (!owner.startsWith("androidx.compose.material3.") &&
            !owner.startsWith("androidx.compose.material.")
        ) {
            return
        }

        val packageName = context.uastFile?.packageName.orEmpty()
        if (packageName != DESIGN_PACKAGE && !packageName.startsWith("$DESIGN_PACKAGE.")) return

        val modifier = context.evaluator.computeArgumentMapping(node, method)
            .entries.firstOrNull { it.value.name == "modifier" }?.key ?: return
        for (call in modifierCalls(modifier)) {
            val sizeMethod = call.resolve() ?: continue
            val sizeOwner = sizeMethod.containingClass?.qualifiedName.orEmpty()
            if (!sizeOwner.startsWith("androidx.compose.foundation.layout.")) continue
            if (sizeMethod.name.substringBefore('-') !in SIZE_METHODS) continue

            for (argument in call.valueArguments) {
                val literal = DP_LITERAL.matchEntire(argument.sourcePsi?.text.orEmpty().trim())
                    ?: continue
                val size = literal.groupValues[1].toDoubleOrNull() ?: continue
                if (size >= MINIMUM_DP) continue
                context.report(
                    SMALL_ICON_BUTTON,
                    argument,
                    context.getLocation(argument),
                    "Keep icon button layout dimensions at least 48 dp; size the icon separately."
                )
                return
            }
        }
    }

    // Follow only the receiver chain, never nested calls in arguments or icon content.
    private fun modifierCalls(expression: UExpression): Sequence<UCallExpression> = sequence {
        when (expression) {
            is UQualifiedReferenceExpression -> {
                val selector = expression.selector as? UCallExpression
                if (selector != null) yield(selector)
                yieldAll(modifierCalls(expression.receiver))
            }
            is UCallExpression -> {
                yield(expression)
                val receiver = expression.receiver
                if (receiver != null) yieldAll(modifierCalls(receiver))
            }
            else -> Unit
        }
    }

    companion object {
        private const val DESIGN_PACKAGE = "me.avinas.tempo.designsystem"
        private const val MINIMUM_DP = 48.0
        private val SIZE_METHODS = setOf(
            "size",
            "requiredSize",
            "width",
            "height",
            "requiredWidth",
            "requiredHeight"
        )
        private val DP_LITERAL = Regex(
            """(?:\w+\s*=\s*)?([0-9]+(?:\.[0-9]+)?)[fF]?\s*\.\s*dp"""
        )

        val SMALL_ICON_BUTTON: Issue = Issue.create(
            id = "TempoSmallIconButton",
            briefDescription = "Explicit undersized icon button layout",
            explanation = "Shared icon buttons should reserve at least 48 dp for each " +
                "layout dimension. Size the decorative icon instead of shrinking the button. " +
                "This check covers literal layout overrides in a direct modifier chain, not actual hit bounds.",
            category = Category.A11Y,
            priority = 6,
            severity = Severity.ERROR,
            implementation = Implementation(
                TempoIconSizeDetector::class.java,
                Scope.JAVA_FILE_SCOPE
            )
        )
    }
}
