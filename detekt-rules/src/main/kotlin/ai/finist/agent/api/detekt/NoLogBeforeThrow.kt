package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtThrowExpression

/**
 * The exception will surface in the StatusPages handler which logs it at ERROR.
 * A log call immediately before throw produces a duplicate entry at a different level.
 */
class NoLogBeforeThrow(config: Config) : Rule(
    config,
    "Do not log immediately before throwing; the StatusPages handler will log the exception"
) {
    override fun visitThrowExpression(expression: KtThrowExpression) {
        super.visitThrowExpression(expression)
        val block = expression.parent as? KtBlockExpression ?: return
        val statements = block.statements
        val idx = statements.indexOf(expression)
        if (idx <= 0) return
        val prev = statements[idx - 1]
        if (isLogCall(prev)) {
            report(
                Finding(
                    Entity.from(prev),
                    "Do not log before throwing; the StatusPages handler logs the exception when it is handled"
                )
            )
        }
    }

    private fun isLogCall(expr: KtExpression): Boolean {
        val dot = expr as? KtDotQualifiedExpression ?: return false
        if (dot.receiverExpression.text !in LoggerNames.ALL) return false
        val call = dot.selectorExpression as? KtCallExpression ?: return false
        return call.calleeExpression?.text in LOG_METHODS
    }

    companion object {
        private val LOG_METHODS = setOf("trace", "debug", "info", "warn", "error")
    }
}
