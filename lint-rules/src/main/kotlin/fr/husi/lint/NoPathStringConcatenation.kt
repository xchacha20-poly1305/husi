package fr.husi.lint

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtStringTemplateEntryWithExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * Flags filesystem path construction via string concatenation or string templates
 * on `File` / `Path` values or their path properties (`absolutePath`, `path`, etc.).
 */
class NoPathStringConcatenation(config: Config) :
    Rule(
        config,
        description = "Use File.resolve(...) or File(parent, child) instead of string concatenation to build filesystem paths.",
    ),
    RequiresAnalysisApi {

    override fun visitBinaryExpression(expression: KtBinaryExpression) {
        super.visitBinaryExpression(expression)

        if (expression.operationToken != KtTokens.PLUS) return
        val left = expression.left ?: return
        val right = expression.right ?: return

        if (!startsWithPathSeparator(right)) return

        analyze(expression) {
            if (isFilePathExpression(left)) {
                report(
                    Finding(
                        entity = Entity.from(expression),
                        message = "Do not build filesystem paths with string concatenation; use `File.resolve(...)` or `File(parent, child)` instead.",
                    ),
                )
            }
        }
    }

    override fun visitStringTemplateExpression(expression: KtStringTemplateExpression) {
        super.visitStringTemplateExpression(expression)

        val entries = expression.entries
        if (entries.size < 2) return

        // Ignore URLs such as "https://$host/path" or "file://$path".
        val firstLiteral = (entries.firstOrNull() as? KtLiteralStringTemplateEntry)?.text
        if (firstLiteral != null && firstLiteral.contains("://")) return

        analyze(expression) {
            for (index in 0 until entries.lastIndex) {
                val current = entries[index] as? KtStringTemplateEntryWithExpression ?: continue
                val next = entries[index + 1] as? KtLiteralStringTemplateEntry ?: continue
                if (!next.text.startsWith("/") && !next.text.startsWith("\\")) continue

                val expr = current.expression ?: continue
                if (isFilePathExpression(expr)) {
                    report(
                        Finding(
                            entity = Entity.from(expression),
                            message = "Do not build filesystem paths with string templates; use `File.resolve(...)` and `invariantPathString()` instead.",
                        ),
                    )
                    return@analyze
                }
            }
        }
    }

    private fun startsWithPathSeparator(expression: KtExpression): Boolean {
        if (expression is KtStringTemplateExpression) {
            val firstText = (expression.entries.firstOrNull() as? KtLiteralStringTemplateEntry)?.text ?: return false
            return firstText.startsWith("/") || firstText.startsWith("\\")
        }
        val text = expression.text
        return text == "File.separator" || text == "File.separatorChar"
    }

    context(session: KaSession)
    private fun isFilePathExpression(expression: KtExpression): Boolean = with(session) {
        val type = expression.expressionType
        if (type != null && (type.classId == JAVA_IO_FILE || type.classId == JAVA_NIO_PATH)) {
            return true
        }
        if (expression is KtDotQualifiedExpression) {
            val selector = expression.selectorExpression?.text?.substringBefore('(')
            if (selector in PATH_PROPERTY_NAMES) {
                val receiverType = expression.receiverExpression.expressionType
                if (receiverType != null && (receiverType.classId == JAVA_IO_FILE || receiverType.classId == JAVA_NIO_PATH)) {
                    return true
                }
            }
        }
        return false
    }

    private companion object {
        val JAVA_IO_FILE = ClassId.topLevel(FqName("java.io.File"))
        val JAVA_NIO_PATH = ClassId.topLevel(FqName("java.nio.file.Path"))
        val PATH_PROPERTY_NAMES = setOf(
            "path",
            "absolutePath",
            "canonicalPath",
            "invariantPathString",
            "invariantSeparatorsPath",
        )
    }
}
