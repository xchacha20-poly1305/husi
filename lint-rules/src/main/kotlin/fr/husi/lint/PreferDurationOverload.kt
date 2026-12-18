package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.resolveToCall
import org.jetbrains.kotlin.analysis.api.resolution.singleFunctionCallOrNull
import org.jetbrains.kotlin.analysis.api.resolution.symbol
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtCallExpression

/**
 * Flags calls passing a raw `Long` time argument to a function that has a sibling
 * `kotlin.time.Duration` overload (e.g. `delay(1000L)` -> `delay(1000.milliseconds)`).
 */
class PreferDurationOverload(config: Config) :
    Rule(
        config,
        description = "Prefer `kotlin.time.Duration` overloads over raw numeric `Long` time parameters.",
    ),
    RequiresAnalysisApi {

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        if (expression.valueArguments.isEmpty()) return

        analyze(
            expression,
        ) {
            val call = expression.resolveToCall()?.singleFunctionCallOrNull() ?: return@analyze
            val calledSymbol = call.symbol as? KaNamedFunctionSymbol ?: return@analyze

            val params = calledSymbol.valueParameters
            val longParamIndices = params.indices.filter { index ->
                params[index].returnType.classId == KaStandardTypeClassIds.LONG
            }
            if (longParamIndices.isEmpty()) return@analyze

            val candidates = findSiblingFunctions(calledSymbol)
            val hasDurationOverload = candidates.any { candidate ->
                candidate != calledSymbol
                    && candidate.valueParameters.size == params.size
                    && longParamIndices.any { index ->
                    candidate.valueParameters[index].returnType.classId == DURATION_CLASS_ID
                }
            }

            if (hasDurationOverload) {
                report(
                    Finding(
                        entity = Entity.from(expression),
                        message = "Prefer the `kotlin.time.Duration` overload of '${calledSymbol.name.asString()}' over a raw `Long` time value.",
                    ),
                )
            }
        }
    }

    context(session: KaSession)
    private fun findSiblingFunctions(
        symbol: KaNamedFunctionSymbol,
    ): List<KaNamedFunctionSymbol> = with(session) {
        val callableId = symbol.callableId ?: return emptyList()
        val classId = callableId.classId
        return if (classId != null) {
            val ownerClass = findClass(classId) ?: return emptyList()
            ownerClass.memberScope
                .callables(symbol.name)
                .filterIsInstance<KaNamedFunctionSymbol>()
                .toList()
        } else {
            val pkgScope = findPackage(callableId.packageName)?.packageScope ?: return emptyList()
            pkgScope.callables(symbol.name)
                .filterIsInstance<KaNamedFunctionSymbol>()
                .toList()
        }
    }

    private companion object {
        val DURATION_CLASS_ID = ClassId.topLevel(FqName("kotlin.time.Duration"))
    }
}
