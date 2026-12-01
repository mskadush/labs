package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression

/**
 * ERROR is emitted exclusively from ErrorMapping.kt (formerly GlobalExceptionHandler) — per CONVENTIONS.md §7.
 *
 * Every other call site must use WARN. INFO/DEBUG/TRACE are **not** alternatives: §7 sets production
 * levels to WARN and ERROR only. The finding text used to suggest info/debug, which contradicted the
 * convention it enforces and is why 20+ `log.info` calls accumulated in `src/main`.
 */
class NoLogErrorOutsideGlobalExceptionHandler(config: Config) : Rule(
    config,
    "log.error must only be called from the StatusPages handler (ErrorMapping.kt)"
) {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        if (expression.calleeExpression?.text != "error") return
        val dotQualified = expression.parent as? KtDotQualifiedExpression ?: return
        if (dotQualified.receiverExpression.text !in LoggerNames.ALL) return
        if (expression.containingKtFile.name in HANDLER_FILES) return
        report(
            Finding(
                Entity.from(expression),
                "log.error is only permitted in the StatusPages handler (ErrorMapping.kt); use log.warn elsewhere " +
                    "(CONVENTIONS.md §7: production levels are WARN and ERROR only)"
            )
        )
    }

    companion object {
        // the advice's arms moved to ErrorMapping.kt when StatusPages replaced it (plan 144 W4 S4)
        private val HANDLER_FILES = setOf("ErrorMapping.kt")
    }
}
