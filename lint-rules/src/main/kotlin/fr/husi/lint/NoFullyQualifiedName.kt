package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.components.resolveToSymbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaPackageSymbol
import org.jetbrains.kotlin.idea.references.KtReference
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtPackageDirective
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType

/**
 * Disallows fully qualified names in Kotlin code in favor of imports.
 * The only allowed exception is referencing `R` classes from other packages
 * (e.g. `android.R`, `com.google.android.material.R`).
 */
class NoFullyQualifiedName(config: Config) :
    Rule(
        config,
        description = "Use imports instead of fully qualified names (except cross-package R references).",
    ),
    RequiresAnalysisApi {

    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)

        if (expression.getParentOfType<KtImportDirective>(strict = true) != null) return
        if (expression.getParentOfType<KtPackageDirective>(strict = true) != null) return

        val selectorName = expression.selectorExpression?.text?.substringBefore('(')?.trim()
        if (selectorName == "R") return

        analyze(expression) {
            val receiverRef = when (val receiver = expression.receiverExpression) {
                is KtDotQualifiedExpression -> receiver.selectorExpression
                else -> receiver
            } ?: return@analyze

            val targetSymbol = receiverRef.references
                .filterIsInstance<KtReference>()
                .firstOrNull()
                ?.resolveToSymbol()
            if (targetSymbol !is KaPackageSymbol) return@analyze

            val selector = expression.selectorExpression ?: return@analyze
            val selectorRef = when (selector) {
                is KtCallExpression -> selector.calleeExpression
                else -> selector
            }
            val selectorSymbol = selectorRef?.references
                ?.filterIsInstance<KtReference>()
                ?.firstOrNull()
                ?.resolveToSymbol()
            if (selectorSymbol is KaPackageSymbol) return@analyze

            report(
                Finding(
                    entity = Entity.from(expression),
                    message = "Use an import instead of fully qualified name '${expression.text}'.",
                ),
            )
        }
    }

    override fun visitUserType(type: KtUserType) {
        super.visitUserType(type)

        val qualifier = type.qualifier ?: return
        if (type.getParentOfType<KtImportDirective>(strict = true) != null) return
        if (type.getParentOfType<KtPackageDirective>(strict = true) != null) return
        if (type.referencedName == "R") return

        analyze(type) {
            val qualifierSymbol = qualifier.referenceExpression?.references
                ?.filterIsInstance<KtReference>()
                ?.firstOrNull()
                ?.resolveToSymbol()
            if (qualifierSymbol !is KaPackageSymbol) return@analyze

            val selfSymbol = type.referenceExpression?.references
                ?.filterIsInstance<KtReference>()
                ?.firstOrNull()
                ?.resolveToSymbol()
            if (selfSymbol is KaPackageSymbol) return@analyze

            report(
                Finding(
                    entity = Entity.from(type),
                    message = "Use an import instead of fully qualified type '${type.text}'.",
                ),
            )
        }
    }
}
