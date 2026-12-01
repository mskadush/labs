package ai.finist.agent.api.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtThrowExpression

/**
 * Forbidden exception types and functional-routing primitives in src/main.
 * Every domain failure must throw ModulithException; HTTP plumbing goes through the framework route verbs.
 */
class NoForbiddenExceptionTypes(config: Config) : Rule(
    config,
    "Forbidden exception type or routing primitive; use ModulithException + the framework route verbs"
) {
    override fun visitThrowExpression(expression: KtThrowExpression) {
        super.visitThrowExpression(expression)

        // unwrap `throw X(...)` — only the constructor call is the type signal we care about
        val call = expression.thrownExpression as? KtCallExpression ?: return
        val callee = call.calleeExpression?.text ?: return

        // match against the banned exception constructors — these are the stdlib types ModulithException replaces
        if (callee in BANNED_THROW_TYPES) {
            report(
                Finding(
                    Entity.from(expression),
                    "throw $callee is forbidden; use ModulithException with a stable errorCode instead"
                )
            )
        }
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)

        // catch the kotlin stdlib `error("...")` helper — it constructs an IllegalStateException under the hood
        if (expression.calleeExpression?.text == "error" && expression.parent !is org.jetbrains.kotlin.psi.KtDotQualifiedExpression) {
            // skip log.error which is a member call (has a receiver) — that's covered by NoLogErrorOutsideGlobalExceptionHandler
            report(
                Finding(
                    Entity.from(expression),
                    "error(\"...\") is forbidden; use ModulithException with a stable errorCode instead"
                )
            )
        }

        // catch the `coRouter { ... }` builder — functional routing is banned, routes use the framework verbs
        if (expression.calleeExpression?.text == "coRouter") {
            report(
                Finding(
                    Entity.from(expression),
                    "coRouter is forbidden; declare routes with the framework route verbs instead"
                )
            )
        }
    }

    override fun visitReferenceExpression(expression: org.jetbrains.kotlin.psi.KtReferenceExpression) {
        super.visitReferenceExpression(expression)

        // catch usages of the forbidden type names anywhere they appear as identifiers (imports, types, casts)
        val nameRef = expression as? KtNameReferenceExpression ?: return
        val name = nameRef.getReferencedName()
        if (name in BANNED_TYPE_REFERENCES) {
            report(
                Finding(
                    Entity.from(expression),
                    "$name is forbidden in src/main; see CONVENTIONS.md §8 (errors) / §5 (REST adapters)"
                )
            )
        }
    }

    companion object {
        private val BANNED_THROW_TYPES = setOf(
            "IllegalStateException",
            "IllegalArgumentException",
            "RuntimeException",
            "NoSuchElementException"
        )
        private val BANNED_TYPE_REFERENCES = setOf(
            "ResponseStatusException",
            "RouterFunctions",
            "ServerRequest",
            "ServerResponse"
        )
    }
}
