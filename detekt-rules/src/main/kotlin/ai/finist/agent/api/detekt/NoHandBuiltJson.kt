package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtEscapeStringTemplateEntry
import org.jetbrains.kotlin.psi.KtLiteralStringTemplateEntry
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

/**
 * A JSON object or array assembled from string templates or `+` concatenation.
 *
 * Why: hand-built JSON has no escaping. A value with a quote, a backslash or a newline silently yields invalid JSON, and
 * the key order and the shape live in a string no compiler or schema sees. Build it with `buildJsonObject { put(...) }` /
 * `buildJsonArray` (kotlinx), or encode a `@Serializable` type with the shared `Json`.
 *
 * A constant literal (no `$x`, not joined with `+`) is a fixed fixture and stays allowed.
 */
class NoHandBuiltJson(config: Config) : Rule(
    config,
    "JSON must be built with buildJsonObject / buildJsonArray or a @Serializable type, not string templates"
) {
    override fun visitStringTemplateExpression(expression: KtStringTemplateExpression) {
        super.visitStringTemplateExpression(expression)

        // only a literal that opens a JSON object or array can be a hand-built document
        if (!opensJson(expression)) return

        // a constant fixture is fine; interpolation or concatenation is where escaping goes wrong
        if (!expression.hasInterpolation() && !isPlusOperand(expression)) return

        report(
            Finding(
                Entity.from(expression),
                "JSON assembled from a string template or `+`; escaping is unchecked. " +
                    "Use buildJsonObject { put(...) } / buildJsonArray, or a @Serializable type encoded with the shared Json."
            )
        )
    }

    private fun opensJson(expression: KtStringTemplateExpression): Boolean {
        // the lexer splits a string into literal and escape parts (`{`, `\"`, `id`...), so read them up to the first `$x`
        val head = expression.entries
            .takeWhile { it is KtLiteralStringTemplateEntry || it is KtEscapeStringTemplateEntry }
            .joinToString("") { (it as? KtEscapeStringTemplateEntry)?.unescapedValue ?: it.text }
            .trimStart()
        return OPENERS.any { head.startsWith(it) }
    }

    private fun isPlusOperand(expression: KtStringTemplateExpression): Boolean {
        val parent = expression.parent as? KtBinaryExpression ?: return false
        return parent.operationToken == KtTokens.PLUS
    }

    private companion object {
        val OPENERS = listOf("{\"", "[{", "[\"")
    }
}
