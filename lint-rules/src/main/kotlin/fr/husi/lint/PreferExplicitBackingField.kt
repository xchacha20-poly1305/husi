package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtReturnExpression

/**
 * Flags private `MutableStateFlow` / `MutableSharedFlow` backing properties directly exposed
 * via a public read-only `StateFlow` / `SharedFlow` property (e.g. `= _uiState`,
 * `= _uiState.asStateFlow()`, `get() = _uiState`), preferring Kotlin's explicit backing fields
 * (`field = MutableStateFlow(...)`).
 */
class PreferExplicitBackingField(config: Config) : Rule(
    config,
    description = "Prefer explicit backing fields (`field = MutableStateFlow(...)`) for public StateFlow/SharedFlow properties.",
) {

    override fun visitClassBody(classBody: KtClassBody) {
        super.visitClassBody(classBody)

        val properties = classBody.properties
        if (properties.size < 2) return

        val privateMutableFlows = properties.filter { property ->
            property.hasModifier(KtTokens.PRIVATE_KEYWORD) && isMutableFlowProperty(property)
        }
        if (privateMutableFlows.isEmpty()) return

        val exposedFlowProperties = properties.filter { property ->
            !property.hasModifier(KtTokens.PRIVATE_KEYWORD) && isReadOnlyFlowProperty(property)
        }
        if (exposedFlowProperties.isEmpty()) return

        for (backing in privateMutableFlows) {
            val backingName = backing.name ?: continue
            val isDirectlyExposed = exposedFlowProperties.any { exposed ->
                directlyExposes(exposed, backingName)
            }
            if (isDirectlyExposed) {
                report(
                    Finding(
                        entity = Entity.from(backing),
                        message = "Use an explicit backing field (`field = ...`) on the public Flow property instead of private property '$backingName'.",
                    ),
                )
            }
        }
    }

    private fun isMutableFlowProperty(property: KtProperty): Boolean {
        val typeText = property.typeReference?.text
        if (typeText != null && (typeText.startsWith("MutableStateFlow") || typeText.startsWith("MutableSharedFlow"))) {
            return true
        }
        val initText = property.initializer?.text ?: return false
        return initText.startsWith("MutableStateFlow") || initText.startsWith("MutableSharedFlow")
    }

    private fun isReadOnlyFlowProperty(property: KtProperty): Boolean {
        val typeText = property.typeReference?.text
        if (typeText != null && (typeText.startsWith("StateFlow") || typeText.startsWith("SharedFlow"))) {
            return true
        }
        val bodyText = (property.initializer?.text ?: property.getter?.text).orEmpty()
        return bodyText.contains("asStateFlow()") || bodyText.contains("asSharedFlow()")
    }

    private fun directlyExposes(property: KtProperty, backingName: String): Boolean {
        val expr = property.initializer ?: getterReturnExpression(property) ?: return false
        return isDirectReferenceOrAsFlow(expr, backingName)
    }

    private fun getterReturnExpression(property: KtProperty): KtExpression? {
        val getter = property.getter ?: return null
        getter.bodyExpression?.let { body ->
            if (body !is KtBlockExpression) return body
            val single = body.statements.singleOrNull() as? KtReturnExpression
            return single?.returnedExpression
        }
        return null
    }

    private fun isDirectReferenceOrAsFlow(expression: KtExpression, backingName: String): Boolean {
        if (expression is KtNameReferenceExpression) {
            return expression.getReferencedName() == backingName
        }
        if (expression is KtDotQualifiedExpression) {
            val receiver = expression.receiverExpression as? KtNameReferenceExpression ?: return false
            if (receiver.getReferencedName() != backingName) return false
            val call = expression.selectorExpression as? KtCallExpression ?: return false
            val callee = call.calleeExpression?.text
            return callee == "asStateFlow" || callee == "asSharedFlow"
        }
        return false
    }
}
