package me.avinas.tempo.lint

import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiMethod
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UReferenceExpression
import org.jetbrains.uast.toUElementOfType

class TempoUiLabelDetector :
    Detector(),
    SourceCodeScanner {
    override fun getApplicableMethodNames(): List<String> =
        listOf("Icon", "Image", "Text") + iconButtonNames

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val owner = method.containingClass?.qualifiedName ?: return
        val material = isMaterialMethod(method)
        val packageName = context.uastFile?.packageName.orEmpty()
        val sharedUi = packageName == DESIGN_PACKAGE ||
            packageName.startsWith("$DESIGN_PACKAGE.")
        if (method.name in iconButtonNames) {
            if (material && sharedUi) checkStandaloneIconButton(context, node, method)
            return
        }
        val image = owner.startsWith("androidx.compose.foundation.")
        val parameterName = when (method.name) {
            "Icon" -> if (material) "contentDescription" else return
            "Image" -> if (image) "contentDescription" else return
            "Text" -> if (material) "text" else return
            else -> return
        }
        val argument = context.evaluator.computeArgumentMapping(node, method)
            .entries.firstOrNull { it.value.name == parameterName }?.key ?: return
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

    private fun checkStandaloneIconButton(
        context: JavaContext,
        button: UCallExpression,
        method: PsiMethod
    ) {
        val arguments = context.evaluator.computeArgumentMapping(button, method)
        // An arbitrary modifier can supply the label through the button's semantics.
        val modifier = arguments.entries.firstOrNull { it.value.name == "modifier" }?.key
        if (modifier != null) {
            val resolved = (modifier as? UReferenceExpression)?.resolve() as? PsiClass
            if (resolved?.qualifiedName != "androidx.compose.ui.Modifier.Companion") return
        }
        val call = button.sourcePsi as? KtCallExpression ?: return
        val content = call.lambdaArguments.singleOrNull()?.getLambdaExpression()
            ?: call.valueArguments.firstNotNullOfOrNull { argument ->
                if (argument.getArgumentName()?.asName?.asString() == "content") {
                    argument.getArgumentExpression() as? KtLambdaExpression
                } else {
                    null
                }
            } ?: return
        val wrappedStatement = content.bodyExpression?.statements?.singleOrNull() ?: return
        val statement = KtPsiUtil.deparenthesize(wrappedStatement) ?: return
        val iconCall = if (statement is KtDotQualifiedExpression) {
            statement.selectorExpression
        } else {
            statement
        }
        val icon = iconCall?.toUElementOfType<UCallExpression>() ?: return
        val iconMethod = icon.resolve() ?: return
        if (iconMethod.name != "Icon" || !isMaterialMethod(iconMethod)) return
        val description = context.evaluator.computeArgumentMapping(icon, iconMethod)
            .entries.firstOrNull { it.value.name == "contentDescription" }?.key ?: return
        if (description.asSourceString() != "null") return

        context.report(
            BLANK_DESCRIPTION,
            description,
            context.getLocation(description),
            "Give this icon button a localized accessibility label."
        )
    }

    private fun isMaterialMethod(method: PsiMethod): Boolean {
        val owner = method.containingClass?.qualifiedName ?: return false
        return owner.startsWith("androidx.compose.material3.") ||
            owner.startsWith("androidx.compose.material.")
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
