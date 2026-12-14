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
import org.jetbrains.uast.UBlockExpression
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.ULambdaExpression
import org.jetbrains.uast.UNamedExpression
import org.jetbrains.uast.UReturnExpression

class TempoUiLabelDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames(): List<String> = listOf("Icon", "Image", "Text")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val owner = method.containingClass?.qualifiedName ?: return
        val material = owner.startsWith("androidx.compose.material3.") ||
            owner.startsWith("androidx.compose.material.")
        val image = owner.startsWith("androidx.compose.foundation.")
        val parameterName = when (method.name) {
            "Icon" -> if (material) "contentDescription" else return
            "Image" -> if (image) "contentDescription" else return
            "Text" -> if (material) "text" else return
            else -> return
        }
        val argument = context.evaluator.computeArgumentMapping(node, method)
            .entries.firstOrNull { it.value.name == parameterName }?.key ?: return
        val packageName = context.uastFile?.packageName.orEmpty()
        val sharedUi = packageName == DESIGN_PACKAGE ||
            packageName.startsWith("$DESIGN_PACKAGE.")
        if (sharedUi && method.name == "Icon" && argument.asSourceString() == "null" &&
            isSingleIconInButtonWithoutModifier(context, node)
        ) {
            context.report(
                BLANK_DESCRIPTION,
                argument,
                context.getLocation(argument),
                "Give this icon button a localized accessibility label."
            )
            return
        }
        val value = argument.evaluate() as? String ?: return
        if (parameterName == "contentDescription" && value.isBlank()) {
            context.report(
                BLANK_DESCRIPTION,
                argument,
                context.getLocation(argument),
                "Use a localized description or null for a genuinely decorative image."
            )
            return
        }

        // Start with the new design-system package rather than baseline all legacy copy.
        if (sharedUi && value.any(Char::isLetter)) {
            context.report(
                HARDCODED_LABEL,
                argument,
                context.getLocation(argument),
                "Supply this user-facing label from a string resource or a localized caller."
            )
        }
    }

    private fun isSingleIconInButtonWithoutModifier(
        context: JavaContext,
        icon: UCallExpression
    ): Boolean {
        val statement = icon.uastParent as? UReturnExpression ?: icon
        val body = statement.uastParent as? UBlockExpression ?: return false
        if (body.expressions.size != 1) return false
        val lambda = body.uastParent as? ULambdaExpression ?: return false
        val argument = lambda.uastParent
        val buttonCall = if (argument is UNamedExpression) argument.uastParent else argument
        val button = buttonCall as? UCallExpression ?: return false
        val method = button.resolve() ?: return false
        val owner = method.containingClass?.qualifiedName ?: return false
        val material = owner.startsWith("androidx.compose.material3.") ||
            owner.startsWith("androidx.compose.material.")
        if (method.name !in iconButtonNames || !material) return false

        // An explicit modifier can supply the label through the button's semantics.
        val arguments = context.evaluator.computeArgumentMapping(button, method)
        return arguments.values.none { it.name == "modifier" }
    }

    companion object {
        private val iconButtonNames = setOf(
            "IconButton",
            "FilledIconButton",
            "FilledTonalIconButton",
            "OutlinedIconButton",
            "IconToggleButton",
            "FilledIconToggleButton",
            "FilledTonalIconToggleButton",
            "OutlinedIconToggleButton"
        )

        private const val DESIGN_PACKAGE = "me.avinas.tempo.designsystem"
        private val implementation =
            Implementation(TempoUiLabelDetector::class.java, Scope.JAVA_FILE_SCOPE)

        val BLANK_DESCRIPTION: Issue = Issue.create(
            id = "TempoBlankDescription",
            briefDescription = "Missing or blank image accessibility label",
            explanation =
            "An informative image or standalone icon action needs a useful localized name. " +
                "Use null for decorative imagery or when its action already supplies a name.",
            category = Category.A11Y,
            priority = 6,
            severity = Severity.ERROR,
            implementation = implementation
        )

        val HARDCODED_LABEL: Issue = Issue.create(
            id = "TempoHardcodedDesignLabel",
            briefDescription = "Hardcoded shared design-system label",
            explanation = "Reusable design-system components must support localization. Pass " +
                "localized text from callers or resolve an Android string resource.",
            category = Category.I18N,
            priority = 6,
            severity = Severity.ERROR,
            implementation = implementation
        )
    }
}
