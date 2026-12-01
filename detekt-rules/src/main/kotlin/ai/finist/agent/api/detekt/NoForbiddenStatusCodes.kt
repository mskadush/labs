package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression

/**
 * `ModulithException` may only carry a status business logic is allowed to produce.
 *
 * CONVENTIONS.md §8: business logic throws **409** (a rule the caller could act on) or **500**
 * (everything else). `401` / `403` are reachable too, but only from the auth layer.
 *
 * Explicitly banned:
 * - **400** — a malformed body is the framework's business. The `StatusPages` handler maps
 *   `RequestValidationException` / `BadRequestException` before any service runs.
 * - **404** — reserved for a URL that does not route, emitted only by the `StatusPages` handler's
 *   `HttpStatusCode.NotFound` arm. A missing *resource* is a 409: the request was "generate a quote",
 *   not "look up this path", and conflating the two destroys 404 as an operational signal for a bad
 *   deploy or a renamed endpoint.
 * - **502/503/504** — an upstream fault is our 500; the caller cannot act on which hop failed.
 */
class NoForbiddenStatusCodes(config: Config) : Rule(
    config,
    "ModulithException status must be 409 or 500 (401/403 from the auth layer only)"
) {
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        if (expression.calleeExpression?.text != EXCEPTION_NAME) return

        val statusArg = expression.valueArguments.firstOrNull {
            it.getArgumentName()?.asName?.asString() == STATUS_ARG
        } ?: return

        val text = statusArg.getArgumentExpression()?.text ?: return
        val banned = BANNED.firstOrNull { text.endsWith(it) } ?: return

        report(
            Finding(
                Entity.from(statusArg),
                "HttpStatus.$banned is not a business-logic status; use CONFLICT for a rule the " +
                    "caller can act on, or INTERNAL_SERVER_ERROR otherwise (CONVENTIONS.md §8)."
            )
        )
    }

    private companion object {
        const val EXCEPTION_NAME = "ModulithException"
        const val STATUS_ARG = "statusCode"
        val BANNED = listOf(
            "BAD_REQUEST",
            "NOT_FOUND",
            "BAD_GATEWAY",
            "SERVICE_UNAVAILABLE",
            "GATEWAY_TIMEOUT",
        )
    }
}
