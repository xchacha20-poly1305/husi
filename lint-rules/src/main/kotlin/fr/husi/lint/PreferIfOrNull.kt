package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtPsiUtil

class PreferIfOrNull(config: Config) : Rule(
    config,
    description = "Prefer `ifOrNull` when one branch of an if expression is null.",
) {
    override fun visitIfExpression(expression: KtIfExpression) {
        super.visitIfExpression(expression)

        val thenIsNull = expression.then?.isNullBranch() ?: return
        val elseIsNull = expression.`else`?.isNullBranch() ?: return
        if (thenIsNull == elseIsNull) return

        val message = if (thenIsNull) {
            "Use `ifOrNull` with the inverted condition and move the else branch into its lambda."
        } else {
            "Use `ifOrNull` instead of an if expression with a null else branch."
        }
        report(Finding(entity = Entity.from(expression.ifKeyword), message = message))
    }

    private fun KtExpression.isNullBranch(): Boolean {
        val value = if (this is KtBlockExpression) {
            statements.singleOrNull() ?: return false
        } else {
            this
        }
        return KtPsiUtil.isNullConstant(value)
    }
}
