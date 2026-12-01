package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument

/**
 * `ModulithException(message = ...)` must be a plain string literal, never a template.
 *
 * Why: CONVENTIONS.md §8 requires `message` to be **grep-unique** — you read a line in the logs and
 * grep the source for it. A template defeats exactly that: the emitted text `"token expired: jwt
 * exp=…"` appears nowhere in the source, so the one operation the field exists to support fails.
 *
 * The counter-argument this rule exists to kill: "templating keeps it unique per case." It does, at
 * runtime, in the one place uniqueness does not help. Dynamic context belongs in `metadata`, which
 * the `StatusPages` handler already logs alongside the message.
 */
class NoTemplatedExceptionMessage(config: Config) : Rule(
    config,
    "ModulithException message must be a literal; put dynamic context in metadata"
) {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        // only ModulithException construction carries the §8 message contract
        if (expression.calleeExpression?.text != EXCEPTION_NAME) return

        val messageArg = expression.valueArguments.firstOrNull {
            it.getArgumentName()?.asName?.asString() == MESSAGE_ARG
        } ?: return

        // a template with no entries is just a literal; flag only ones that interpolate
        if (!interpolates(messageArg)) return

        report(
            Finding(
                Entity.from(messageArg),
                "ModulithException message is templated; a `\$value` makes it ungreppable in source. " +
                    "Use a fixed literal and put the dynamic value in metadata (CONVENTIONS.md §8)."
            )
        )
    }

    private fun interpolates(arg: KtValueArgument): Boolean {
        val template = arg.getArgumentExpression() as? KtStringTemplateExpression ?: return false
        return template.hasInterpolation()
    }

    private companion object {
        const val EXCEPTION_NAME = "ModulithException"
        const val MESSAGE_ARG = "message"
    }
}
